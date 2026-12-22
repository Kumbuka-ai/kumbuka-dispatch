/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.repository.ActRepository;
import ai.kumbuka.dispatch.repository.HoldingRepository;
import ai.kumbuka.dispatch.repository.InstanceRepository;
import ai.kumbuka.dispatch.repository.TaskRepository;
import org.jspecify.annotations.Nullable;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * What every call on a sent task decides on, written once for all of them:
 * the lock of its rows, where the task stands, who holds it, the receipt and
 * the conflict token its caller presents, the answer, and the closing of a
 * task (C11.1, D27, D29, data model A.5 and A.11).
 *
 * <p>A plain object of the domain, made by each service that calls on a task
 * from the repositories it holds, so that it runs in that service's
 * transaction and under its tenant binding. It writes nothing but what a
 * closing writes and the lease an act starts on the hold that stands, and it
 * logs nothing (DEC-0051, C4).
 *
 * <p><strong>Where a task stands is derived, never written</strong> ({@link
 * EffectiveState}): from its stored projection, its holdings and the youngest
 * lease of the youngest open one, at the instant the call began. A hold
 * stands while the task is active under a running lease, on hold and not
 * parked, or delivered (I5); a task on hold keeps its holder, and no lease
 * runs on it, so no lapse reaches it. The holder is the identity that wrote
 * the act {@code claim} of the holding that stands (D17).
 */
final class TaskStanding {

    private final TaskRepository tasks;
    private final InstanceRepository instances;
    private final HoldingRepository holdings;
    private final ActRepository actRows;
    private final TaskSight sight;

    TaskStanding(TaskRepository tasks, InstanceRepository instances, HoldingRepository holdings,
                 ActRepository actRows, TaskSight sight) {
        this.tasks = tasks;
        this.instances = instances;
        this.holdings = holdings;
        this.actRows = actRows;
        this.sight = sight;
    }

    /** The rows a call decides on, locked: the task's instance, then the task. */
    record Locked(Instance instance, Task task) {
    }

    /**
     * Where a task stands at the instant of a check.
     *
     * @param state    its state as a reader is told it
     * @param youngest its youngest holding no act ended; absent where none stands
     * @param claimant the identity that claimed that holding; absent with it
     * @param leaseEnd the end of that holding's youngest lease; absent where it
     *                 has none, or no such holding stands
     * @param now      the instant of the check
     */
    record Situation(EffectiveState state, @Nullable Holding youngest,
                     @Nullable String claimant, @Nullable Instant leaseEnd, Instant now) {

        /**
         * Whether a hold stands on the task: its youngest open holding runs
         * under its lease, or the task is on hold and not parked, or delivered
         * (I5). A lapsed holding is no hold, and a parked task has no holder.
         */
        boolean holdStands() {
            if (youngest == null) {
                return false;
            }
            String now = state.state();
            return state.held() || (Task.ON_HOLD.equals(now) && !state.parked())
                || Task.DELIVERED.equals(now);
        }

        /** Whether the actor holds the task: a hold stands, and it is the actor's. */
        boolean heldBy(Actor actor) {
            return holdStands() && actor.subject().equals(claimant);
        }

        /** Whether the actor's own holding is the one that lapsed last. */
        boolean lapsedFor(Actor actor) {
            return state.youngest() == EffectiveState.Youngest.LAPSED
                && actor.subject().equals(claimant);
        }
    }

    /**
     * The instance and the task an address names, locked in that order and
     * refreshed under the lock (C11.1), once the caller is found to see the
     * task: asked before every other check of the call, so a task the caller
     * does not see is refused as one the scope does not hold, whatever a later
     * check would have answered (REA-0029 D12 (1)).
     *
     * @throws DispatchException {@code NOT_FOUND} where the scope holds no such
     *         task, or the caller does not see it
     */
    Locked lock(Actor actor, UUID scopeId, TaskAddress address) {
        Locked locked = locked(scopeId, address).orElseThrow(TaskStanding::absent);
        sight.require(actor, scopeId, address, locked.task().id());
        return locked;
    }

    /**
     * The instance and the task an address names, locked in that order and
     * refreshed under the lock (C11.1), whoever calls; empty where the scope
     * holds no such task. Raises no refusal: the write that records a refusal
     * already decided fails on an empty answer as an unexpected failure.
     */
    Optional<Locked> locked(UUID scopeId, TaskAddress address) {
        InstanceAddress at = address.instance();
        return instances.lockInstance(scopeId, at.selector(), at.number())
            .flatMap(instance -> tasks.lockTask(scopeId, instance.id, address.sub())
                .map(task -> new Locked(instance, task)));
    }

    /** Where a task stands at an instant: its effective state and its youngest open holding. */
    Situation situation(UUID scopeId, Task task, Instant now) {
        List<Holding> all = holdings.holdings(scopeId, task.id());
        Holding youngest = null;
        for (Holding holding : all) {
            if (holding.open()) {
                youngest = holding;
            }
        }
        Instant leaseEnd = null;
        String claimant = null;
        if (youngest != null) {
            leaseEnd = holdings.youngestLease(scopeId, youngest.id()).map(Lease::expiresAt)
                .orElse(null);
            claimant = actRows.find(scopeId, youngest.claimActId()).map(Act::actorSubject)
                .orElse(null);
        }
        List<EffectiveState.Line> lines = new ArrayList<>();
        for (Holding holding : all) {
            lines.add(new EffectiveState.Line(!holding.open(), holding == youngest ? leaseEnd
                : null));
        }
        EffectiveState state = EffectiveState.of(task.state(), task.holdReason().orElse(null),
            task.parked(), lines, now);
        return new Situation(state, youngest, claimant, leaseEnd, now);
    }

    /**
     * The holding by which the caller holds the task, in one of the states a
     * holder's call takes, once the receipt it presents is the youngest of
     * that holding. The answer of a refusal names the task as it stood at the
     * instant of the situation.
     *
     * @param states the states, as a reader is told them, the call takes
     * @throws DispatchException {@code CLAIM_HELD}, {@code LEASE_LAPSED},
     *         {@code CLAIM_REQUIRED}, {@code TRANSITION_NOT_PERMITTED} or
     *         {@code RECEIPT_MISMATCH}
     */
    Holding holderOf(Actor actor, UUID scopeId, TaskAddress address, Task task, Situation at,
                     String receipt, Set<String> states) {
        Instant now = at.now();
        Holding youngest = at.youngest();
        if (!at.heldBy(actor) || youngest == null) {
            throw unheld(actor, scopeId, address, task, at, now);
        }
        if (!states.contains(at.state().state())) {
            throw refused(actor, scopeId, address, task, at, now);
        }
        boolean matches = holdings.youngestReceipt(scopeId, youngest.id())
            .filter(issued -> issued.matches(receipt))
            .isPresent();
        if (!matches) {
            throw new DispatchException(DispatchException.Reason.RECEIPT_MISMATCH,
                view(actor, scopeId, address, task, at, now, null));
        }
        return youngest;
    }

    /**
     * The refusal of a holder's call by a caller who does not hold the task:
     * another holds it, the caller's own lease lapsed, or nobody holds it.
     */
    DispatchException unheld(Actor actor, UUID scopeId, TaskAddress address, Task task,
                             Situation at, Instant now) {
        TaskView standing = view(actor, scopeId, address, task, at, now, null);
        if (at.holdStands()) {
            return new DispatchException(DispatchException.Reason.CLAIM_HELD, standing);
        }
        if (at.lapsedFor(actor)) {
            return new DispatchException(DispatchException.Reason.LEASE_LAPSED, standing);
        }
        return new DispatchException(DispatchException.Reason.CLAIM_REQUIRED, standing);
    }

    /** The refusal of a call the task's state as it stands does not take. */
    DispatchException refused(Actor actor, UUID scopeId, TaskAddress address, Task task,
                              Situation at, Instant now) {
        return new DispatchException(DispatchException.Reason.TRANSITION_NOT_PERMITTED,
            view(actor, scopeId, address, task, at, now, null));
    }

    /** Refuses a missing token, and one that is not the time of the task's last act (D29). */
    void requireToken(Actor actor, UUID scopeId, TaskAddress address, Task task, Situation at,
                      Instant now, @Nullable String presented) {
        if (presented == null) {
            throw new DispatchException(DispatchException.Reason.CONFLICT_TOKEN_MISSING);
        }
        if (!token(scopeId, task).equals(presented)) {
            throw new DispatchException(DispatchException.Reason.CONFLICT_TOKEN_STALE,
                view(actor, scopeId, address, task, at, now, null));
        }
    }

    /**
     * Ends the hold that stands on a task by the act that closes it (D27). A
     * holding that lapsed keeps its empty {@code ended_by_act_id}: a lapsed
     * hold keeps no ending act (data model "Lapses").
     *
     * @param at where the task stood before the act
     */
    void endHold(Situation at, long actId) {
        Holding youngest = at.youngest();
        if (youngest != null && at.holdStands()) {
            youngest.end(actId);
        }
    }

    /**
     * Closes a task by its act: the hold that stands ends with it, the task
     * takes the resolution, and a remark is kept as content of the act.
     *
     * @param at where the task stood before the act
     */
    void close(UUID scopeId, Task task, Situation at, Act act, String resolution,
               @Nullable String remark) {
        endHold(at, act.id());
        task.close(resolution);
        remark(scopeId, act, remark);
    }

    /**
     * Starts a lease on the holding that stands, from the time of the act on:
     * the one way a task that waited goes back to its holder, by {@code
     * resume} and {@code answer}. No new holding and no new receipt: the
     * holder works on under the receipt it holds.
     *
     * @param duration how long the lease lasts; absent for thirty minutes
     * @throws DispatchException {@code LEASE_END_INVALID} where it would reach
     *         the year 294276
     */
    void lease(UUID scopeId, Holding holding, Act act, @Nullable Duration duration) {
        tasks.insert(new Lease(scopeId, holding.id(), act.id(),
            HoldingService.leaseEnd(act.at(), duration)));
    }

    /** Keeps a remark as content of its act; nothing where none arrived. */
    void remark(UUID scopeId, Act act, @Nullable String remark) {
        if (remark != null) {
            tasks.insert(new Content(scopeId, act.id(), Content.Kind.REMARK, remark));
        }
    }

    /**
     * The task as a reader is told it, with its token, the calls open to the
     * actor, the attributes of its state, and for the holder the end of the
     * lease that runs. The answer of a claim, the one that hands out a receipt,
     * names the read of the commission first (D39).
     *
     * @param receipt the receipt handed out now; absent on every answer but a claim's
     */
    TaskView view(Actor actor, UUID scopeId, TaskAddress address, Task task, Situation at,
                  Instant now, @Nullable String receipt) {
        EffectiveState state = at.state();
        boolean holder = at.heldBy(actor);
        Instant notBefore = Task.OPEN.equals(state.state()) ? task.notBefore().orElse(null) : null;
        boolean pending = notBefore != null && now.isBefore(notBefore);
        TaskView.Standing standing = new TaskView.Standing(state.holdReason(), state.parked(),
            notBefore, pending, holder && state.held() ? at.leaseEnd() : null, receipt);
        List<TaskCall> open = TaskCall.openTo(actor, state.state(), state.holdReason(),
            new TaskCall.Part(holder, commissioner(actor, scopeId, task, state),
                appender(actor, scopeId, task, at)), pending);
        return new TaskView(task.id(), address, state.state(), task.resolution().orElse(null),
            token(scopeId, task), receipt == null ? open : TaskCall.afterClaim(actor, open),
            standing);
    }

    /**
     * Whether the actor sent the commission in force on a task whose work
     * runs, the one condition of {@code annotate} beside its permission (D17):
     * asked only where the answer opens a call, so a task in another state, or
     * an actor without the permission, reads no act for it.
     */
    private boolean commissioner(Actor actor, UUID scopeId, Task task, EffectiveState state) {
        boolean running = Task.ACTIVE.equals(state.state()) || Task.ON_HOLD.equals(state.state());
        return running && actor.holds(DispatchPermission.TASK_COMMISSION)
            && commissionedBy(actor, scopeId, task);
    }

    /**
     * Whether the actor may append an appendix to the task as it stands, the
     * one condition of {@code appendix_attach} beside its permission and its
     * state (D46): asked only where the answer opens the call, so a task in
     * another state, or an actor without the permission, reads no act for it.
     */
    private boolean appender(Actor actor, UUID scopeId, Task task, Situation at) {
        return takesAnAppendix(at.state().state())
            && actor.holds(DispatchPermission.TASK_APPENDIX_ATTACH)
            && commissionerOrHolder(actor, scopeId, task, at);
    }

    /**
     * Whether a task in this state, as a reader is told it, takes an
     * appendix: from {@code open} to {@code delivered}, and neither as a
     * draft nor once closed (D46).
     */
    static boolean takesAnAppendix(String state) {
        return Task.OPEN.equals(state) || Task.ACTIVE.equals(state)
            || Task.ON_HOLD.equals(state) || Task.DELIVERED.equals(state);
    }

    /**
     * Whether the actor sent the commission in force or holds the task, by
     * the subject compared (D17): the identities an appendix is open to
     * (D46). The holder is the one the derivation of where the task stands
     * names, so a lapsed or a parked holding holds nothing.
     */
    boolean commissionerOrHolder(Actor actor, UUID scopeId, Task task, Situation at) {
        return at.heldBy(actor) || commissionedBy(actor, scopeId, task);
    }

    /** Whether the actor wrote the act {@code send} of the commission in force (D17). */
    boolean commissionedBy(Actor actor, UUID scopeId, Task task) {
        return tasks.youngestOfKind(scopeId, task.id(), Act.Kind.SEND.wireName())
            .map(Act::actorSubject)
            .filter(actor.subject()::equals)
            .isPresent();
    }

    /**
     * The task's conflict token: the time of its last act but a {@code tag},
     * an {@code untag}, an {@code appendix_attach} or a {@code
     * take_up_refused} (D29, D46; REA-0029 D12 (2)).
     */
    String token(UUID scopeId, Task task) {
        return actRows.lastTaskAt(scopeId, task.id()).map(Object::toString).orElse("");
    }

    private static DispatchException absent() {
        return new DispatchException(DispatchException.Reason.NOT_FOUND);
    }
}
