/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.surface.InstanceWire;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static ai.kumbuka.dispatch.domain.DeliveryFixture.AMOUNT;
import static ai.kumbuka.dispatch.domain.DeliveryFixture.values;
import static ai.kumbuka.dispatch.domain.HoldingFixture.EXECUTOR;
import static ai.kumbuka.dispatch.domain.HoldingFixture.OTHER;
import static ai.kumbuka.dispatch.domain.HoldingFixture.WITHDRAWER;
import static ai.kumbuka.dispatch.domain.HoldingFixture.executing;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@code rework} and {@code accept} against a running database under the
 * service role, and every refusal of the three calls of a delivery by the
 * state, the holder and the token (REA-0010 D27, D29, D38; data model A.5 and
 * A.11, I5 and I7): what each judgement writes, the order of the checks, which
 * lets no return be checked on a task in the wrong state, and the calls on a
 * delivered task, which take none but the judgement and the withdraw.
 *
 * <p>Every expectation is written here from the order: the rows are read by
 * SQL as the store holds them, never through the mapping under test, and a
 * refusal is held to write nothing by the rows of every table counted before
 * and after it.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class TaskJudgementIT {

    private static final String STALE = "2001-01-01T00:00:00Z";
    private static final String STATE = "state";

    @Inject HoldingService holdings;
    @Inject TransitionService transitions;
    @Inject TaskService tasks;
    @Inject InstanceService instances;
    @Inject DeliveryService deliveries;

    // -----------------------------------------------------------------------
    // What a judgement writes
    // -----------------------------------------------------------------------

    @Test
    void rework_refers_to_the_delivery_keeps_the_hold_and_writes_a_lease_and_its_remark() {
        DeliveryFixture.Held held = held("rework-rows");
        TaskView delivered = DeliveryFixture.deliver(deliveries, held, held.token(),
            DeliveryFixture.textOnly("first"));

        TaskView reworked = DeliveryFixture.rework(deliveries, held.task(),
            delivered.conflictToken());

        long deliver = HoldingFixture.actOf(held.task(), "deliver");
        long rework = HoldingFixture.actOf(held.task(), "rework");
        assertThat(InstanceWire.rows("SELECT refers_to_act_id, to_state, permission, "
                + "actor_subject FROM dispatch.act WHERE id = ?", rework).get(0))
            .as("one act rework on the delivery, under confirm")
            .containsEntry("refers_to_act_id", deliver).containsEntry("to_state", "active")
            .containsEntry("permission", "dispatch.task.confirm")
            .containsEntry("actor_subject", "confirmer-one");
        assertThat(InstanceWire.rows("SELECT kind, body FROM dispatch.content WHERE act_id = ?",
                rework))
            .containsExactly(Map.of("kind", "remark", "body", "zz-change-this"));
        assertThat(HoldingFixture.taskRow(held.task()).get(STATE)).isEqualTo("active");
        assertThat(HoldingFixture.holdingRows(held.task()))
            .as("the one holding stays open").hasSize(1)
            .extracting(row -> row.get("ended_by_act_id")).containsOnlyNulls();
        assertThat(InstanceWire.single("SELECT count(*) FROM dispatch.lease WHERE act_id = ?",
            rework)).as("a lease from the act rework").isEqualTo(1);
        assertThat(List.of(HoldingFixture.rows("receipt", held.task()),
                HoldingFixture.rows("holding", held.task())))
            .as("no receipt and no holding more").containsExactly(1L, 1L);
        assertThat(reworked.standing().receipt()).as("rework hands out no receipt").isNull();
        assertThat(reworked.open()).as("the confirmer has no holder's call").isEmpty();
    }

    @Test
    void accept_refers_to_the_delivery_closes_the_task_and_ends_its_hold() {
        DeliveryFixture.Held held = held("accept-rows");
        TaskView delivered = DeliveryFixture.deliver(deliveries, held, held.token(),
            DeliveryFixture.textOnly("the answer"));

        TaskView accepted = DeliveryFixture.accept(deliveries, held.task(),
            delivered.conflictToken());

        long deliver = HoldingFixture.actOf(held.task(), "deliver");
        long accept = HoldingFixture.actOf(held.task(), "accept");
        assertThat(InstanceWire.rows("SELECT refers_to_act_id, to_state FROM dispatch.act "
                + "WHERE id = ?", accept))
            .containsExactly(Map.of("refers_to_act_id", deliver, "to_state", "closed"));
        assertThat(HoldingFixture.closingRow(held.task()))
            .containsEntry(STATE, "closed").containsEntry("resolution", "accepted");
        assertThat(HoldingFixture.holdingRows(held.task()))
            .extracting(row -> row.get("ended_by_act_id"))
            .as("the act accept ended the holding").containsExactly(accept);
        assertThat(List.of(accepted.state(), String.valueOf(accepted.resolution())))
            .containsExactly("closed", "accepted");
        assertThat(accepted.open()).as("nothing is open on the closed task").isEmpty();
    }

    // -----------------------------------------------------------------------
    // deliver, refused by the state, the holder and the token
    // -----------------------------------------------------------------------

    @Test
    void deliver_is_refused_on_every_state_but_active_before_its_return_is_checked() {
        DeliveryFixture.Planted planted = DeliveryFixture.plant("deliver-states", true, true,
            true);
        TaskAddress open = DeliveryFixture.sent(tasks, planted, started(planted), List.of("c"));
        DeliveryFixture.Held question = DeliveryFixture.held(holdings, tasks, planted,
            started(planted), List.of("c"), null);
        TaskView asked = transitions.ask(EXECUTOR, question.task(), InstanceWire.SCOPE,
            new TransitionService.Ask(question.receipt(), question.token(), false,
                List.of(TaskAskIT.freeText("q"))), executing(EXECUTOR));
        DeliveryFixture.Held dependency = DeliveryFixture.held(holdings, tasks, planted,
            started(planted), List.of("c"), null);
        transitions.hold(EXECUTOR, dependency.task(), InstanceWire.SCOPE,
            new TransitionService.Hold(dependency.receipt(), dependency.token(), "dependency",
                null), executing(EXECUTOR));
        DeliveryFixture.Held delivered = DeliveryFixture.held(holdings, tasks, planted,
            started(planted), List.of("c"), null);
        DeliveryFixture.deliver(deliveries, delivered, delivered.token(),
            DeliveryFixture.full("green", "approved", "b", "met", values(AMOUNT, 1), Map.of()));
        DeliveryFixture.Held withdrawn = DeliveryFixture.held(holdings, tasks, planted,
            started(planted), List.of("c"), null);
        withdraw(withdrawn.task());
        DeliveryFixture.Held concluded = DeliveryFixture.held(holdings, tasks, planted,
            started(planted), List.of("c"), null);
        TaskAskIT.close(instances, concluded.task(), Instance.Resolution.CONCLUDED);
        Map<String, Long> before = DefinitionFixture.rowCounts();

        String anyReceipt = question.receipt();
        assertRefused(() -> deliverUnchecked(open, anyReceipt), DispatchException.Reason
            .TRANSITION_NOT_PERMITTED);
        assertThat(asked.state()).isEqualTo("on_hold");
        for (DeliveryFixture.Held task : List.of(question, dependency, delivered, withdrawn,
                concluded)) {
            assertRefused(() -> deliverUnchecked(task.task(), task.receipt()),
                DispatchException.Reason.TRANSITION_NOT_PERMITTED);
        }

        assertThat(DefinitionFixture.rowCounts()).as("no refusal wrote anything")
            .isEqualTo(before);
    }

    @Test
    void deliver_by_another_with_a_wrong_receipt_after_the_lapse_or_without_its_token_is_refused() {
        DeliveryFixture.Held held = held("deliver-holder");
        Map<String, Long> before = DefinitionFixture.rowCounts();

        assertRefused(() -> deliveries.deliver(OTHER, held.task(), InstanceWire.SCOPE,
                new DeliveryService.Deliver(held.receipt(), held.token(),
                    DeliveryFixture.textOnly("t")), executing(OTHER)),
            DispatchException.Reason.CLAIM_HELD);
        assertRefused(() -> deliveries.deliver(EXECUTOR, held.task(), InstanceWire.SCOPE,
                new DeliveryService.Deliver("zz-a-receipt-of-nobody", held.token(),
                    DeliveryFixture.textOnly("t")), executing(EXECUTOR)),
            DispatchException.Reason.RECEIPT_MISMATCH);
        assertRefused(() -> DeliveryFixture.deliver(deliveries, held, null,
                DeliveryFixture.textOnly("t")),
            DispatchException.Reason.CONFLICT_TOKEN_MISSING);
        assertRefused(() -> DeliveryFixture.deliver(deliveries, held, STALE,
                DeliveryFixture.textOnly("t")),
            DispatchException.Reason.CONFLICT_TOKEN_STALE);
        HoldingFixture.lapse(held.task());
        Map<String, Long> lapsed = DefinitionFixture.rowCounts();
        assertRefused(() -> DeliveryFixture.deliver(deliveries, held, held.token(),
                DeliveryFixture.textOnly("t")),
            DispatchException.Reason.LEASE_LAPSED);

        assertThat(lapsed).as("no refusal wrote anything").isEqualTo(before)
            .isEqualTo(DefinitionFixture.rowCounts());
    }

    // -----------------------------------------------------------------------
    // rework and accept, refused by the state and the token
    // -----------------------------------------------------------------------

    @Test
    void rework_and_accept_are_refused_on_every_state_but_delivered() {
        TaskAddress open = HoldingFixture.sent(instances, tasks, "judge-open");
        TaskAddress active = HoldingFixture.sent(instances, tasks, "judge-active");
        TaskView claimed = HoldingFixture.claim(holdings, EXECUTOR, active);
        TaskAddress onHold = HoldingFixture.sent(instances, tasks, "judge-held");
        TaskView held = HoldingFixture.claim(holdings, EXECUTOR, onHold);
        transitions.hold(EXECUTOR, onHold, InstanceWire.SCOPE, new TransitionService.Hold(
            held.standing().receipt(), held.conflictToken(), "external", null),
            executing(EXECUTOR));
        TaskAddress closed = HoldingFixture.sent(instances, tasks, "judge-closed");
        withdraw(closed);
        Map<String, Long> before = DefinitionFixture.rowCounts();

        assertThat(claimed.state()).isEqualTo("active");
        for (TaskAddress task : List.of(open, active, onHold, closed)) {
            String token = HoldingFixture.token(holdings, task);
            assertRefused(() -> DeliveryFixture.rework(deliveries, task, token),
                DispatchException.Reason.TRANSITION_NOT_PERMITTED);
            assertRefused(() -> DeliveryFixture.accept(deliveries, task, token),
                DispatchException.Reason.TRANSITION_NOT_PERMITTED);
        }

        assertThat(DefinitionFixture.rowCounts()).as("no refusal wrote anything")
            .isEqualTo(before);
    }

    @Test
    void rework_and_accept_are_refused_without_their_token_and_under_a_stale_one() {
        DeliveryFixture.Held held = held("judge-token");
        TaskView delivered = DeliveryFixture.deliver(deliveries, held, held.token(),
            DeliveryFixture.textOnly("t"));
        Map<String, Long> before = DefinitionFixture.rowCounts();

        for (String token : new String[] {null, STALE, held.token()}) {
            DispatchException.Reason reason = token == null
                ? DispatchException.Reason.CONFLICT_TOKEN_MISSING
                : DispatchException.Reason.CONFLICT_TOKEN_STALE;
            assertRefused(() -> DeliveryFixture.rework(deliveries, held.task(), token), reason);
            assertRefused(() -> DeliveryFixture.accept(deliveries, held.task(), token), reason);
        }

        assertThat(DefinitionFixture.rowCounts()).as("no refusal wrote anything")
            .isEqualTo(before);
        assertThat(DeliveryFixture.accept(deliveries, held.task(), delivered.conflictToken())
                .state())
            .as("RED STATE, observed: with its token the same acceptance is taken")
            .isEqualTo("closed");
    }

    // -----------------------------------------------------------------------
    // The other calls on a delivered task
    // -----------------------------------------------------------------------

    @Test
    void a_delivered_task_takes_no_call_of_its_holder_no_answer_and_no_claim() {
        DeliveryFixture.Held held = held("delivered-calls");
        TaskView delivered = DeliveryFixture.deliver(deliveries, held, held.token(),
            DeliveryFixture.textOnly("t"));
        String token = delivered.conflictToken();
        String receipt = held.receipt();
        TaskAddress task = held.task();
        Map<String, Long> before = DefinitionFixture.rowCounts();

        assertRefused(() -> HoldingFixture.claim(holdings, EXECUTOR, task),
            DispatchException.Reason.TRANSITION_NOT_PERMITTED);
        assertRefused(() -> HoldingFixture.claim(holdings, OTHER, task),
            DispatchException.Reason.CLAIM_HELD);
        assertRefused(() -> holdings.renew(EXECUTOR, task, InstanceWire.SCOPE,
            new HoldingService.Renew(receipt, token, null), executing(EXECUTOR)),
            DispatchException.Reason.TRANSITION_NOT_PERMITTED);
        assertRefused(() -> holdings.release(EXECUTOR, task, InstanceWire.SCOPE,
            new HoldingService.Release(receipt, null), executing(EXECUTOR)),
            DispatchException.Reason.TRANSITION_NOT_PERMITTED);
        assertRefused(() -> holdings.defer(EXECUTOR, task, InstanceWire.SCOPE,
            new HoldingService.Defer(receipt, token, Instant.parse("2099-01-01T00:00:00Z"), null),
            executing(EXECUTOR)), DispatchException.Reason.TRANSITION_NOT_PERMITTED);
        assertRefused(() -> transitions.ask(EXECUTOR, task, InstanceWire.SCOPE,
            new TransitionService.Ask(receipt, token, false, List.of(TaskAskIT.freeText("q"))),
            executing(EXECUTOR)), DispatchException.Reason.TRANSITION_NOT_PERMITTED);
        assertRefused(() -> transitions.answer(TaskAnswerIT.DECIDER, task, InstanceWire.SCOPE,
            new TransitionService.Answer(token, TaskAnswerIT.declined()),
            TaskAnswerIT.deciding()), DispatchException.Reason.TRANSITION_NOT_PERMITTED);
        assertRefused(() -> transitions.hold(EXECUTOR, task, InstanceWire.SCOPE,
            new TransitionService.Hold(receipt, token, "dependency", null), executing(EXECUTOR)),
            DispatchException.Reason.TRANSITION_NOT_PERMITTED);
        assertRefused(() -> transitions.resume(EXECUTOR, task, InstanceWire.SCOPE,
            new TransitionService.Resume(receipt, token, null), executing(EXECUTOR)),
            DispatchException.Reason.TRANSITION_NOT_PERMITTED);
        assertRefused(() -> transitions.fail(EXECUTOR, task, InstanceWire.SCOPE,
            new TransitionService.Fail(receipt, token, "zz-a-remark"), executing(EXECUTOR)),
            DispatchException.Reason.TRANSITION_NOT_PERMITTED);
        assertRefused(() -> DeliveryFixture.deliver(deliveries, held, token,
            DeliveryFixture.textOnly("again")), DispatchException.Reason.TRANSITION_NOT_PERMITTED);
        assertThat(DefinitionFixture.rowCounts()).as("no refusal wrote anything")
            .isEqualTo(before);

        TaskView withdrawn = transitions.withdraw(WITHDRAWER, task, InstanceWire.SCOPE,
            new TransitionService.Withdraw(token, null),
            HoldingFixture.provenance(WITHDRAWER, DispatchPermission.TASK_WITHDRAW));
        assertThat(List.of(withdrawn.state(), String.valueOf(withdrawn.resolution())))
            .as("the withdraw takes the delivered task").containsExactly("closed", "withdrawn");
        assertThat(HoldingFixture.holdingRows(task))
            .extracting(row -> row.get("ended_by_act_id"))
            .as("and ends its hold").containsExactly(HoldingFixture.actOf(task, "withdraw"));
    }

    // -----------------------------------------------------------------------

    /** A task of the plain activity review, without criteria, sent and claimed. */
    private DeliveryFixture.Held held(String prefix) {
        DeliveryFixture.Planted planted = DeliveryFixture.plant(prefix, false, false, false);
        return DeliveryFixture.held(holdings, tasks, planted, started(planted), List.of(), null);
    }

    private InstanceAddress started(DeliveryFixture.Planted planted) {
        return DeliveryFixture.started(instances, planted, Map.of());
    }

    /**
     * A delivery of a return that breaks every rule of the activity, with a
     * check of its reports the kernel must never reach.
     */
    private TaskView deliverUnchecked(TaskAddress task, String receipt) {
        return deliveries.deliver(EXECUTOR, task, InstanceWire.SCOPE, new DeliveryService.Deliver(
            receipt, HoldingFixture.token(holdings, task), new DeliveryService.Returned(
                "t", null, "zz-never-declared", null, (commission, required) -> {
                    throw new AssertionError("the reports were checked before the state");
                }, values("zz-undeclared", 1), null)), executing(EXECUTOR));
    }

    private void withdraw(TaskAddress task) {
        transitions.withdraw(WITHDRAWER, task, InstanceWire.SCOPE,
            new TransitionService.Withdraw(HoldingFixture.token(holdings, task), null),
            HoldingFixture.provenance(WITHDRAWER, DispatchPermission.TASK_WITHDRAW));
    }

    private static void assertRefused(Runnable call, DispatchException.Reason reason) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(DispatchException.class,
            refused -> assertThat(refused.reason()).isEqualTo(reason));
    }
}
