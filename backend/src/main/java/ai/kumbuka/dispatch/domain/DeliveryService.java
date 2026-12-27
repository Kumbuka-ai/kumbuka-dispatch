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
import ai.kumbuka.dispatch.tenancy.TenantBound;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import org.jspecify.annotations.Nullable;

import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * The delivery of a task and its judgement (REA-0010, catalogue "Transitions
 * of a task", D9, D13, D18, D27, D38; data model A.5 "Delivery and return",
 * "Holding" and A.11; TAR-0004 2.4): {@code deliver} hands the return of an
 * active task in, checked against the result contract of the activity of its
 * commission; {@code rework} sends the delivery back to the same holder with a
 * remark and a fresh lease; and {@code accept} closes the task as accepted,
 * ends its hold and puts the values of the delivery in force for its instance
 * where the part a build replaces ({@link ValuesInForceOnAccept}) answers yes.
 * What the three hand in is {@link DeliveryCall}'s; the check of a return and
 * the rows of a delivery and of its acceptance are {@link DeliveryRows}'.
 *
 * <p><strong>Every call decides under the lock of the task's row</strong>,
 * taken after the lock of its instance's row and refreshed under it (C11.1),
 * on the task as it stands ({@link EffectiveState}), in one transaction, and
 * writes exactly one act through the writer of acts, keeping the projection of
 * {@code task} and {@code holding} equal to the fold of the acts (I1). A
 * refusal writes nothing. The lock, where the task stands, its holder, the
 * receipt, the token, the lease of a task handed back and the closing are
 * {@link TaskStanding}'s, as they are for every other call on a task.
 *
 * <p>The order of the checks is the one of every call on a task: the state,
 * the holder and its receipt for {@code deliver}, then the conflict token, the
 * time of the task's last act (DEC-0041 C1, D29), and only then the return
 * against the contract. A task that is not active as it stands is refused as
 * a transition, whatever its return carries; one its lapse opened answers with
 * the refusals of a holder's call, as {@code ask} does.
 *
 * <p>{@code deliver} writes no lease and ends none: the holding stays open
 * with its holder and its receipt (D27), and a lease runs only while the task
 * is active (I5), so an end of a lease that passes while the task is delivered
 * is no lapse. {@code rework} and {@code accept} refer to the delivery that
 * waits for its judgement, the youngest {@code deliver} of the task to which
 * no {@code rework} refers (I7), and check nothing about their caller beyond
 * the permission the call checked before it was made (ADR-0053/C10): the
 * identity that delivered accepts as any other does, and no answer marks it
 * (D13).
 *
 * <p>Logs nothing (DEC-0051, C4).
 */
@ApplicationScoped
@TenantBound
public class DeliveryService {

    /** The one state a delivery takes. */
    private static final Set<String> ACTIVE = Set.of(Task.ACTIVE);

    private final TaskRepository tasks;
    private final ActService acts;
    private final Clock clock;
    private final TaskStanding standing;
    private final DeliveryRows rows;
    private final ValuesInForceOnAccept inForce;

    /**
     * The part that decides whether a caller sees a task, asked by every call
     * of this class before any other check (REA-0029 D12 (1)); the community
     * default where the service is built by hand.
     */
    @Inject TaskVisibility visibility = new CommunityTaskVisibility();

    @Inject
    DeliveryService(TaskRepository tasks, InstanceRepository instanceRows,
                    HoldingRepository holdings, ActRepository actRows, ActService acts,
                    InstanceService instances, Clock clock, ControlFieldTypeCheck typeCheck,
                    ControlFieldAdditionalStorage storage, ValuesInForceOnAccept inForce) {
        this.tasks = tasks;
        this.acts = acts;
        this.clock = clock;
        this.inForce = inForce;
        this.standing = new TaskStanding(tasks, instanceRows, holdings, actRows,
            new TaskSight(() -> visibility));
        this.rows = new DeliveryRows(tasks, instances, typeCheck, storage);
    }

    /** The rows a call decides on, locked, and where the task stood when the call began. */
    private record Decided(TaskStanding.Locked locked, TaskStanding.Situation at) {

        Task task() {
            return locked.task();
        }

        long instanceId() {
            return locked.instance().id;
        }

        Instant now() {
            return at.now();
        }
    }

    // ======================================================================
    // deliver
    // ======================================================================

    /**
     * Delivers the holder's active task: the act {@code deliver}, referring to
     * no act; under it one row {@code delivery} with the verdict and the label,
     * per criterion reported one row {@code delivery_criterion} with its
     * status and its evidence as content of the kind {@code
     * criterion_evidence}; the return and the translation basis as content of
     * their kinds; per value one row {@code field_value} on the act, and
     * nothing in force for the instance until an acceptance; the free fields
     * on the act; and the task delivered. The holding stays open with its
     * holder and its receipt, and no lease is written or ended.
     *
     * @throws DispatchException {@code NOT_FOUND}, {@code
     *         TRANSITION_NOT_PERMITTED}, the refusals of a holder's call, {@code
     *         CONFLICT_TOKEN_MISSING}, {@code CONFLICT_TOKEN_STALE}, or a refusal
     *         of the return against the result contract; the refusals of the
     *         criteria against the commission are their check's
     */
    @Transactional
    public TaskView deliver(Actor actor, TaskAddress address, UUID scopeId,
                            DeliveryCall.Deliver deliver, Provenance provenance) {
        Decided call = decide(actor, scopeId, address);
        Task task = call.task();
        EffectiveState state = call.at().state();
        boolean lapsedOpen = Task.OPEN.equals(state.state())
            && state.youngest() == EffectiveState.Youngest.LAPSED;
        if (!Task.ACTIVE.equals(state.state()) && !lapsedOpen) {
            throw standing.refused(actor, scopeId, address, task, call.at(), call.now());
        }
        standing.holderOf(actor, scopeId, address, task, call.at(), deliver.receipt(), ACTIVE);
        standing.requireToken(actor, scopeId, address, task, call.at(), call.now(),
            deliver.conflictToken());

        DeliveryRows.Checked checked = rows.check(scopeId, call.locked().instance(), task,
            deliver.returned());
        Act act = acts.write(scopeId, call.instanceId(), Act.Kind.DELIVER, Act.State.DELIVERED,
            task.id(), provenance);
        rows.write(scopeId, act, checked);
        task.deliver();
        return answer(actor, scopeId, address, call);
    }

    // ======================================================================
    // rework, accept
    // ======================================================================

    /**
     * Sends the delivery that waits for its judgement back to the task's
     * holder: the act {@code rework}, referring to that delivery, with the
     * remark as its content; a lease of {@link HoldingService#HANDBACK_LEASE}
     * on the holding that stands, whatever the claim named; and the task
     * active. The holding stays open with its holder and its receipt; no
     * receipt is handed out and no holding opened, so the holder works on and
     * delivers again under the receipt it holds.
     *
     * @throws DispatchException {@code NOT_FOUND}, {@code
     *         TRANSITION_NOT_PERMITTED}, {@code CONFLICT_TOKEN_MISSING} or {@code
     *         CONFLICT_TOKEN_STALE}
     */
    @Transactional
    public TaskView rework(Actor actor, TaskAddress address, UUID scopeId,
                           DeliveryCall.Rework rework, Provenance provenance) {
        Decided call = delivered(actor, scopeId, address, rework.conflictToken());
        Task task = call.task();
        Holding holding = Objects.requireNonNull(call.at().youngest(),
            "a delivered task keeps its holding");

        Act act = acts.write(scopeId, call.instanceId(), Act.Kind.REWORK, Act.State.ACTIVE,
            task.id(), provenance, pending(scopeId, task).id());
        standing.lease(scopeId, holding, act, HoldingService.HANDBACK_LEASE);
        task.rework();
        standing.remark(scopeId, act, rework.remark());
        return answer(actor, scopeId, address, call);
    }

    /**
     * Accepts the delivery that waits for its judgement: {@link
     * ValuesInForceOnAccept} asked once, for the task and the activity of its
     * commission, before anything is written; the act {@code accept},
     * referring to that delivery and carrying the answer in its column {@code
     * values_in_force} (REA-0029 D17 (2)); the task closed as accepted, which
     * ends the hold that stands (D27); and in the same transaction, where the
     * part answered yes, every value of that delivery put in force for the
     * task's instance, as {@code start} puts its values in force (D18). Where
     * it answered no, nothing is put in force, the values stay those of the
     * delivery, and the read of the lists in force does not count the
     * delivery, since its act carries false (REA-0029 D11, D17 (3)); the
     * closing is the same.
     *
     * @throws DispatchException {@code NOT_FOUND}, {@code
     *         TRANSITION_NOT_PERMITTED}, {@code CONFLICT_TOKEN_MISSING} or {@code
     *         CONFLICT_TOKEN_STALE}
     */
    @Transactional
    public TaskView accept(Actor actor, TaskAddress address, UUID scopeId,
                           DeliveryCall.Accept accept, Provenance provenance) {
        Decided call = delivered(actor, scopeId, address, accept.conflictToken());
        Task task = call.task();
        Act accepted = pending(scopeId, task);

        boolean putsInForce = inForce.putsInForce(new AcceptedDelivery(scopeId, address,
            task.activityId().orElse(null)));
        Act act = acts.writeAccept(scopeId, call.instanceId(), task.id(), accepted.id(),
            putsInForce, provenance);
        standing.close(scopeId, task, call.at(), act, Task.ACCEPTED, null);
        if (putsInForce) {
            rows.putInForce(scopeId, call.instanceId(), accepted, act);
        }
        return answer(actor, scopeId, address, call);
    }

    /**
     * The rows of a delivered task, locked, once its state as it stands and
     * the token let a judgement of its delivery through.
     */
    private Decided delivered(Actor actor, UUID scopeId, TaskAddress address,
                              @Nullable String conflictToken) {
        Decided call = decide(actor, scopeId, address);
        Task task = call.task();
        if (!Task.DELIVERED.equals(call.at().state().state())) {
            throw standing.refused(actor, scopeId, address, task, call.at(), call.now());
        }
        standing.requireToken(actor, scopeId, address, task, call.at(), call.now(),
            conflictToken);
        return call;
    }

    /** The delivery of a delivered task that waits for its judgement (I7). */
    private Act pending(UUID scopeId, Task task) {
        return tasks.pendingDelivery(scopeId, task.id()).orElseThrow(() ->
            new IllegalStateException("a delivered task carries the delivery it waits on"));
    }

    // ======================================================================

    /** The rows of the task an address names, locked, and where it stands now. */
    private Decided decide(Actor actor, UUID scopeId, TaskAddress address) {
        TaskStanding.Locked locked = standing.lock(actor, scopeId, address);
        return new Decided(locked, standing.situation(scopeId, locked.task(), clock.instant()));
    }

    /** The task as it stands after the act, to the caller. */
    private TaskView answer(Actor actor, UUID scopeId, TaskAddress address, Decided call) {
        tasks.flush();
        return standing.view(actor, scopeId, address, call.task(),
            standing.situation(scopeId, call.task(), call.now()), call.now(), null);
    }
}
