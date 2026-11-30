/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.repository.ActRepository;
import ai.kumbuka.dispatch.repository.ElicitationRepository;
import ai.kumbuka.dispatch.repository.HoldingRepository;
import ai.kumbuka.dispatch.repository.InstanceRepository;
import ai.kumbuka.dispatch.repository.TaskRepository;
import ai.kumbuka.dispatch.tenancy.TenantBound;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import org.jspecify.annotations.Nullable;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Interrupting and closing a task (REA-0010, catalogue "Transitions of a
 * task"; data model A.5, "Lapses" and A.11; TAR-0004 2.5 and 2.8; D27, D29):
 * {@code hold} puts an active task on hold while it waits on a dependency or
 * on something external, and {@code resume} continues it with a fresh lease;
 * {@code ask} puts an active task on hold for a bundle of questions (D25, D26,
 * D34); {@code fail} closes it as failed; {@code reject} declines an open
 * task; and {@code withdraw} closes a task as withdrawn, the one way out of a
 * parked hold besides a repair.
 *
 * <p><strong>Every call decides under the lock of the task's row</strong>,
 * taken after the lock of its instance's row and refreshed under it (C11.1),
 * on the task as it stands ({@link EffectiveState}, never the stored state
 * alone), in one transaction, and writes exactly one act through the writer
 * of acts, keeping the projection of {@code task} and {@code holding} equal to
 * the fold of the acts (I1). A refusal writes nothing. What the six decide on
 * in common -- the lock, where the task stands, its holder, the receipt, the
 * token and the closing -- is {@link TaskStanding}'s.
 *
 * <p>{@code hold}, {@code ask}, {@code resume} and {@code fail} are the
 * holder's calls, refused as {@code renew} is where the caller does not hold
 * the task; {@code reject} and {@code withdraw} need no hold. Each of the six
 * carries the conflict token, the time of the task's last act (DEC-0041 C1,
 * D29). A task
 * on hold keeps its holder and its holding, and runs no lease, so no lapse
 * reaches it; {@code resume} gives it a lease from its act on. A closing ends
 * the hold that stands (D27), and a holding that lapsed keeps its empty {@code
 * ended_by_act_id}. {@code withdraw} checks nothing about its caller beyond
 * the permission the call checked before it was made (ADR-0053/C10).
 *
 * <p>Logs nothing (DEC-0051, C4).
 */
@ApplicationScoped
@TenantBound
public class TransitionService {

    private static final Set<String> ACTIVE = Set.of(Task.ACTIVE);
    private static final Set<String> ON_HOLD = Set.of(Task.ON_HOLD);
    private static final Set<String> FAILABLE = Set.of(Task.ACTIVE, Task.ON_HOLD);
    private static final Set<String> WITHDRAWABLE = Set.of(Task.OPEN, Task.ACTIVE, Task.ON_HOLD,
        Task.DELIVERED);

    private final TaskRepository tasks;
    private final HoldingRepository holdings;
    private final ElicitationRepository elicitations;
    private final ActService acts;
    private final Clock clock;
    private final TaskStanding standing;

    @Inject
    TransitionService(TaskRepository tasks, InstanceRepository instances,
                      HoldingRepository holdings, ActRepository actRows,
                      ElicitationRepository elicitations, ActService acts, Clock clock) {
        this.tasks = tasks;
        this.holdings = holdings;
        this.elicitations = elicitations;
        this.acts = acts;
        this.clock = clock;
        this.standing = new TaskStanding(tasks, instances, holdings, actRows);
    }

    /**
     * What a hold hands in.
     *
     * @param receipt       the receipt the holder presents
     * @param conflictToken the token of the caller's last answer; absent where
     *                      none arrived, which is refused
     * @param reason        why the task waits: {@code dependency} or {@code external}
     * @param remark        a remark kept as content of the act; absent where none arrived
     */
    public record Hold(String receipt, @Nullable String conflictToken, String reason,
                       @Nullable String remark) {
    }

    /**
     * What an ask hands in: its bundle, in the form and within the bounds of
     * D25 and D34, which the form check of the surface held before.
     *
     * @param receipt       the receipt the holder presents
     * @param conflictToken the token of the caller's last answer; absent where
     *                      none arrived, which is refused
     * @param humanRequired whether the bundle needs a person's answer (D26)
     * @param questions     the questions of the bundle, in their order
     */
    public record Ask(String receipt, @Nullable String conflictToken, boolean humanRequired,
                      List<Question> questions) {

        public Ask {
            questions = List.copyOf(questions);
        }
    }

    /**
     * What a resume hands in.
     *
     * @param receipt       the receipt the holder presents
     * @param conflictToken the token of the caller's last answer; absent where
     *                      none arrived, which is refused
     * @param duration      how long the fresh lease lasts from the act on;
     *                      absent for thirty minutes
     */
    public record Resume(String receipt, @Nullable String conflictToken,
                         @Nullable Duration duration) {
    }

    /**
     * What a fail hands in.
     *
     * @param receipt       the receipt the holder presents
     * @param conflictToken the token of the caller's last answer; absent where
     *                      none arrived, which is refused
     * @param remark        why the task failed, kept as content of the act
     */
    public record Fail(String receipt, @Nullable String conflictToken, String remark) {
    }

    /**
     * What a reject hands in.
     *
     * @param conflictToken the token of the caller's last answer; absent where
     *                      none arrived, which is refused
     * @param remark        why the commission is declined, kept as content of the act
     */
    public record Reject(@Nullable String conflictToken, String remark) {
    }

    /**
     * What a withdraw of a task hands in.
     *
     * @param conflictToken the token of the caller's last answer; absent where
     *                      none arrived, which is refused
     * @param remark        a remark kept as content of the act; absent where none arrived
     */
    public record Withdraw(@Nullable String conflictToken, @Nullable String remark) {
    }

    /** The rows a call decides on, locked, and where the task stood when the call began. */
    private record Decided(TaskStanding.Locked locked, Instant now, TaskStanding.Situation at) {

        Task task() {
            return locked.task();
        }

        long instanceId() {
            return locked.instance().id;
        }
    }

    // ======================================================================
    // hold, resume
    // ======================================================================

    /**
     * Puts the holder's active task on hold: the act {@code hold} with its
     * reason, and the task on hold for it. The holding stays open, and no
     * lease is written: a lease runs only while the task is active.
     *
     * @throws DispatchException {@code NOT_FOUND}, the refusals of a holder's
     *         call, {@code CONFLICT_TOKEN_MISSING} or {@code CONFLICT_TOKEN_STALE}
     */
    @Transactional
    public TaskView hold(Actor actor, TaskAddress address, UUID scopeId, Hold hold,
                         Provenance provenance) {
        Decided call = decide(scopeId, address);
        Task task = call.task();
        standing.holderOf(actor, scopeId, address, task, call.at(), hold.receipt(), ACTIVE);
        standing.requireToken(actor, scopeId, address, task, call.at(), call.now(),
            hold.conflictToken());

        Act act = acts.writeHold(scopeId, call.instanceId(), task.id(), hold.reason(),
            provenance);
        task.hold(hold.reason());
        standing.remark(scopeId, act, hold.remark());
        return answer(actor, scopeId, address, call);
    }

    /**
     * Continues the holder's task on hold for a dependency or something
     * external: the act {@code resume}, which refers to the task's youngest
     * act {@code hold}, a lease on the holding from the act on, and the task
     * active. A task on hold for a question continues with {@code answer}, and
     * a parked one has no holder; both are refused as a transition.
     *
     * @throws DispatchException {@code NOT_FOUND}, {@code
     *         TRANSITION_NOT_PERMITTED}, the refusals of a holder's call, {@code
     *         CONFLICT_TOKEN_MISSING}, {@code CONFLICT_TOKEN_STALE} or {@code
     *         LEASE_END_INVALID}
     */
    @Transactional
    public TaskView resume(Actor actor, TaskAddress address, UUID scopeId, Resume resume,
                           Provenance provenance) {
        Decided call = decide(scopeId, address);
        Task task = call.task();
        EffectiveState state = call.at().state();
        if (Task.ON_HOLD.equals(state.state())
                && (state.parked() || TaskCall.QUESTION.equals(state.holdReason()))) {
            throw standing.refused(actor, scopeId, address, task, call.at(), call.now());
        }
        Holding holding = standing.holderOf(actor, scopeId, address, task, call.at(),
            resume.receipt(), ON_HOLD);
        standing.requireToken(actor, scopeId, address, task, call.at(), call.now(),
            resume.conflictToken());
        Act held = holdings.youngestHold(scopeId, task.id()).orElseThrow(() ->
            new IllegalStateException("a task on hold for a dependency carries its act hold"));

        Act act = acts.write(scopeId, call.instanceId(), Act.Kind.RESUME, Act.State.ACTIVE,
            task.id(), provenance, held.id());
        tasks.insert(new Lease(scopeId, holding.id(), act.id(),
            HoldingService.leaseEnd(act.at(), resume.duration())));
        task.resume();
        return answer(actor, scopeId, address, call);
    }

    // ======================================================================
    // ask
    // ======================================================================

    /**
     * Puts the holder's active task on hold for a question: the act {@code
     * ask} with the mark of its bundle and no hold reason, the questions of
     * the bundle under it -- each with its options and its text, the text in
     * the elicitation complex and never in {@code content} -- and the task on
     * hold for {@code question}. The holding stays open, and no lease is
     * written: a lease runs only while the task is active, so no lapse
     * reaches the task while it waits.
     *
     * <p>A task that is not active as it stands is refused as a transition,
     * before its holder is asked for: open, on hold for any reason, parked,
     * delivered, closed or a draft. One exception keeps the refusals of a
     * holder's call where they mean something: a task its lapse opened
     * answers as {@code hold} does, the lapsed holder with its own lapse and
     * any other caller with a hold nobody has.
     *
     * @throws DispatchException {@code NOT_FOUND}, {@code
     *         TRANSITION_NOT_PERMITTED}, the refusals of a holder's call, {@code
     *         CONFLICT_TOKEN_MISSING} or {@code CONFLICT_TOKEN_STALE}
     */
    @Transactional
    public TaskView ask(Actor actor, TaskAddress address, UUID scopeId, Ask ask,
                        Provenance provenance) {
        Decided call = decide(scopeId, address);
        Task task = call.task();
        if (!askable(call.at().state())) {
            throw standing.refused(actor, scopeId, address, task, call.at(), call.now());
        }
        standing.holderOf(actor, scopeId, address, task, call.at(), ask.receipt(), ACTIVE);
        standing.requireToken(actor, scopeId, address, task, call.at(), call.now(),
            ask.conflictToken());

        Act act = acts.writeAsk(scopeId, call.instanceId(), task.id(), ask.humanRequired(),
            provenance);
        task.hold(TaskCall.QUESTION);
        int place = 0;
        for (Question question : ask.questions()) {
            place++;
            ElicitationQuestion asked = elicitations.insert(
                new ElicitationQuestion(scopeId, act.id(), place, question));
            List<ElicitationOption> options = new ArrayList<>();
            for (Question.Option option : question.options()) {
                options.add(new ElicitationOption(scopeId, asked.id(), options.size() + 1,
                    option));
            }
            elicitations.insert(options,
                ElicitationContent.question(scopeId, act.id(), asked.id(), question.text()));
        }
        return answer(actor, scopeId, address, call);
    }

    /**
     * Whether a task as it stands is one an {@code ask} decides on further:
     * active, or open by a lapse, which the refusals of a holder's call name.
     */
    private static boolean askable(EffectiveState state) {
        boolean lapsedOpen = Task.OPEN.equals(state.state())
            && state.youngest() == EffectiveState.Youngest.LAPSED;
        return Task.ACTIVE.equals(state.state()) || lapsedOpen;
    }

    // ======================================================================
    // fail, reject, withdraw
    // ======================================================================

    /**
     * Closes the holder's active or held task as failed: the act {@code fail}
     * with the remark as its content, which ends the holding (D27).
     *
     * @throws DispatchException {@code NOT_FOUND}, the refusals of a holder's
     *         call, {@code CONFLICT_TOKEN_MISSING} or {@code CONFLICT_TOKEN_STALE}
     */
    @Transactional
    public TaskView fail(Actor actor, TaskAddress address, UUID scopeId, Fail fail,
                         Provenance provenance) {
        Decided call = decide(scopeId, address);
        Task task = call.task();
        standing.holderOf(actor, scopeId, address, task, call.at(), fail.receipt(), FAILABLE);
        standing.requireToken(actor, scopeId, address, task, call.at(), call.now(),
            fail.conflictToken());

        Act act = acts.write(scopeId, call.instanceId(), Act.Kind.FAIL, Act.State.CLOSED,
            task.id(), provenance);
        standing.close(scopeId, task, call.at(), act, Task.FAILED, fail.remark());
        return answer(actor, scopeId, address, call);
    }

    /**
     * Declines an open task, one its lapses opened and one deferred included:
     * the act {@code reject} with the remark as its content, and the task
     * closed as rejected. A task another holds is not open.
     *
     * @throws DispatchException {@code NOT_FOUND}, {@code
     *         TRANSITION_NOT_PERMITTED}, {@code CONFLICT_TOKEN_MISSING} or {@code
     *         CONFLICT_TOKEN_STALE}
     */
    @Transactional
    public TaskView reject(Actor actor, TaskAddress address, UUID scopeId, Reject reject,
                           Provenance provenance) {
        Decided call = decide(scopeId, address);
        Task task = call.task();
        requireState(actor, scopeId, address, call, Set.of(Task.OPEN));
        standing.requireToken(actor, scopeId, address, task, call.at(), call.now(),
            reject.conflictToken());

        Act act = acts.write(scopeId, call.instanceId(), Act.Kind.REJECT, Act.State.CLOSED,
            task.id(), provenance);
        standing.close(scopeId, task, call.at(), act, Task.REJECTED, reject.remark());
        return answer(actor, scopeId, address, call);
    }

    /**
     * Withdraws a task that is open, active, on hold -- parked included -- or
     * delivered: the act {@code withdraw}, referring to no act, with the
     * remark as its content; the hold that stands ends with it (D27), and the
     * task is closed as withdrawn.
     *
     * @throws DispatchException {@code NOT_FOUND}, {@code
     *         TRANSITION_NOT_PERMITTED}, {@code CONFLICT_TOKEN_MISSING} or {@code
     *         CONFLICT_TOKEN_STALE}
     */
    @Transactional
    public TaskView withdraw(Actor actor, TaskAddress address, UUID scopeId, Withdraw withdraw,
                             Provenance provenance) {
        Decided call = decide(scopeId, address);
        Task task = call.task();
        requireState(actor, scopeId, address, call, WITHDRAWABLE);
        standing.requireToken(actor, scopeId, address, task, call.at(), call.now(),
            withdraw.conflictToken());

        Act act = acts.write(scopeId, call.instanceId(), Act.Kind.WITHDRAW, Act.State.CLOSED,
            task.id(), provenance);
        standing.close(scopeId, task, call.at(), act, Task.WITHDRAWN, withdraw.remark());
        return answer(actor, scopeId, address, call);
    }

    /**
     * Ends the hold that stands on a task by the {@code withdraw} a closing of
     * its instance cascades, before the task is closed (D27): as a {@code
     * withdraw} of the task ends it, and a lapsed holding keeps its empty
     * ending act. Called under the locks the closing holds.
     */
    @Transactional
    public void endHold(UUID scopeId, Task task, long cascadedActId) {
        standing.endHold(standing.situation(scopeId, task, clock.instant()), cascadedActId);
    }

    // ======================================================================

    /** The rows of the task an address names, locked, and where it stands now. */
    private Decided decide(UUID scopeId, TaskAddress address) {
        TaskStanding.Locked locked = standing.lock(scopeId, address);
        Instant now = clock.instant();
        return new Decided(locked, now, standing.situation(scopeId, locked.task(), now));
    }

    /** Refuses a call the task's state as it stands does not take. */
    private void requireState(Actor actor, UUID scopeId, TaskAddress address, Decided call,
                              Set<String> states) {
        if (!states.contains(call.at().state().state())) {
            throw standing.refused(actor, scopeId, address, call.task(), call.at(), call.now());
        }
    }

    /** The task as it stands after the act, to the caller. */
    private TaskView answer(Actor actor, UUID scopeId, TaskAddress address, Decided call) {
        tasks.flush();
        return standing.view(actor, scopeId, address, call.task(),
            standing.situation(scopeId, call.task(), call.now()), call.now(), null);
    }
}
