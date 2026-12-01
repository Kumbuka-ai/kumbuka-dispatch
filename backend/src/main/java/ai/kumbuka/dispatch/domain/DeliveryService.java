/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.repository.ActRepository;
import ai.kumbuka.dispatch.repository.DefinitionRepository;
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
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
 * ends its hold and puts the values of the delivery in force for its instance.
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
    private final InstanceService instances;
    private final Clock clock;
    private final TaskStanding standing;

    @Inject
    DeliveryService(TaskRepository tasks, InstanceRepository instanceRows,
                    HoldingRepository holdings, ActRepository actRows, ActService acts,
                    InstanceService instances, Clock clock) {
        this.tasks = tasks;
        this.acts = acts;
        this.instances = instances;
        this.clock = clock;
        this.standing = new TaskStanding(tasks, instanceRows, holdings, actRows);
    }

    /**
     * What a delivery hands in.
     *
     * @param receipt       the receipt the holder presents
     * @param conflictToken the token of the caller's last answer; absent where
     *                      none arrived, which is refused
     * @param returned      the return, in the form the surface read it
     */
    public record Deliver(String receipt, @Nullable String conflictToken, Returned returned) {
    }

    /**
     * The return of a delivery, in the form the surface read it: the parts the
     * kernel holds against the result contract of the activity once the
     * state, the holder and the token let the call through.
     *
     * @param text             the return, of at least one character
     * @param verdict          the verdict; absent where none is given
     * @param outcome          the outcome label; absent where none is given
     * @param translationBasis the translation basis of the label; absent where none is given
     * @param criteria         the check of the criteria the return reports
     *                         against the commission in force
     * @param values           the values of control fields, by field name; a
     *                         value of {@code null} is a value not sent (C7.4)
     * @param freeFields       the free fields of the return; absent where none arrived
     */
    public record Returned(String text, @Nullable String verdict, @Nullable String outcome,
                           @Nullable String translationBasis, Criteria criteria,
                           Map<String, Object> values, @Nullable Map<String, Object> freeFields) {

        public Returned {
            values = Collections.unmodifiableMap(new LinkedHashMap<>(values));
        }
    }

    /**
     * A criterion of the commission in force, as a delivery reports on it.
     *
     * @param id         its surrogate
     * @param identifier the identifier the service gave it: {@code c1}, {@code c2} and so on
     * @param place      its place in the commission, from 1
     */
    public record Commissioned(long id, String identifier, int place) {
    }

    /**
     * What a delivery reports for one criterion of the commission in force.
     *
     * @param criterion the criterion
     * @param status    its status: {@code met}, {@code not_met} or {@code not_applicable}
     * @param evidence  the evidence; absent where none was given
     */
    public record Reported(Commissioned criterion, String status, @Nullable String evidence) {
    }

    /**
     * The check of the criteria a return reports against the commission in
     * force, made under the task's lock once the state, the holder and the
     * token let the call through (D21, I15).
     */
    @FunctionalInterface
    public interface Criteria {

        /**
         * The reports, each resolved to its criterion, or the typed refusal of
         * the first that breaks a rule.
         *
         * @param commission the criteria of the commission in force, in their order
         * @param required   whether the activity requires a report on every one
         */
        List<Reported> against(List<Commissioned> commission, boolean required);
    }

    /**
     * What a rework hands in.
     *
     * @param conflictToken the token of the caller's last answer; absent where
     *                      none arrived, which is refused
     * @param remark        what to change, kept as content of the act
     */
    public record Rework(@Nullable String conflictToken, String remark) {
    }

    /**
     * What an acceptance hands in.
     *
     * @param conflictToken the token of the caller's last answer; absent where
     *                      none arrived, which is refused
     */
    public record Accept(@Nullable String conflictToken) {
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
    public TaskView deliver(Actor actor, TaskAddress address, UUID scopeId, Deliver deliver,
                            Provenance provenance) {
        Decided call = decide(scopeId, address);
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

        Returned returned = deliver.returned();
        DefinitionRepository.Declared declared = instances.declared(scopeId,
            call.locked().instance());
        Activity activity = task.activityId()
            .flatMap(id -> declared.activities().stream().filter(a -> a.id().equals(id))
                .findFirst())
            .orElse(null);
        ContractCheck.Return checked = ContractCheck.delivery(declared, activity,
            returned.verdict(), returned.outcome(), returned.translationBasis());
        List<Reported> reported = returned.criteria().against(commissioned(scopeId, task),
            activity != null && activity.criteriaRequired());
        List<ContractCheck.Checked> values = ContractCheck.resultValues(declared, activity,
            returned.values());

        Act act = acts.write(scopeId, call.instanceId(), Act.Kind.DELIVER, Act.State.DELIVERED,
            task.id(), provenance);
        Delivery delivery = tasks.insert(new Delivery(scopeId, act.id(), checked.verdict(),
            checked.outcomeLabelId()));
        tasks.insert(new Content(scopeId, act.id(), Content.Kind.RETURN, returned.text()));
        if (returned.translationBasis() != null) {
            tasks.insert(new Content(scopeId, act.id(), Content.Kind.TRANSLATION_BASIS,
                returned.translationBasis()));
        }
        for (Reported report : reported) {
            DeliveryCriterion row = tasks.insert(new DeliveryCriterion(scopeId, delivery.id(),
                report.criterion().id(), report.status()));
            if (report.evidence() != null) {
                tasks.insert(Content.evidence(scopeId, act.id(), row.id(), report.evidence()));
            }
        }
        for (ContractCheck.Checked value : values) {
            tasks.insert(new FieldValue(scopeId, act.id(), value.field(), value.value()));
        }
        if (returned.freeFields() != null) {
            tasks.insert(new FreeFields(scopeId, act.id(), returned.freeFields()));
        }
        task.deliver();
        return answer(actor, scopeId, address, call);
    }

    /** The criteria of the commission in force on a task, as a delivery reports on them. */
    private List<Commissioned> commissioned(UUID scopeId, Task task) {
        return tasks.commissionCriteria(scopeId, task.id()).stream()
            .map(row -> new Commissioned(row.id(), row.identifier(), row.ordinal()))
            .toList();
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
    public TaskView rework(Actor actor, TaskAddress address, UUID scopeId, Rework rework,
                           Provenance provenance) {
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
     * Accepts the delivery that waits for its judgement: the act {@code
     * accept}, referring to that delivery; the task closed as accepted, which
     * ends the hold that stands (D27); and in the same transaction every value
     * of that delivery put in force for the task's instance, as {@code start}
     * puts its values in force (D18).
     *
     * @throws DispatchException {@code NOT_FOUND}, {@code
     *         TRANSITION_NOT_PERMITTED}, {@code CONFLICT_TOKEN_MISSING} or {@code
     *         CONFLICT_TOKEN_STALE}
     */
    @Transactional
    public TaskView accept(Actor actor, TaskAddress address, UUID scopeId, Accept accept,
                           Provenance provenance) {
        Decided call = delivered(actor, scopeId, address, accept.conflictToken());
        Task task = call.task();
        Act accepted = pending(scopeId, task);

        Act act = acts.write(scopeId, call.instanceId(), Act.Kind.ACCEPT, Act.State.CLOSED,
            task.id(), provenance, accepted.id());
        standing.close(scopeId, task, call.at(), act, Task.ACCEPTED, null);
        for (FieldValue written : tasks.writtenBy(scopeId, accepted.id())) {
            instances.project(scopeId, call.instanceId(), written, act);
        }
        return answer(actor, scopeId, address, call);
    }

    /**
     * The rows of a delivered task, locked, once its state as it stands and
     * the token let a judgement of its delivery through.
     */
    private Decided delivered(Actor actor, UUID scopeId, TaskAddress address,
                              @Nullable String conflictToken) {
        Decided call = decide(scopeId, address);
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
    private Decided decide(UUID scopeId, TaskAddress address) {
        TaskStanding.Locked locked = standing.lock(scopeId, address);
        return new Decided(locked, standing.situation(scopeId, locked.task(), clock.instant()));
    }

    /** The task as it stands after the act, to the caller. */
    private TaskView answer(Actor actor, UUID scopeId, TaskAddress address, Decided call) {
        tasks.flush();
        return standing.view(actor, scopeId, address, call.task(),
            standing.situation(scopeId, call.task(), call.now()), call.now(), null);
    }
}
