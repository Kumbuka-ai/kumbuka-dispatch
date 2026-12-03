/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import org.junit.jupiter.api.Test;

import java.util.List;

import static ai.kumbuka.dispatch.domain.MatrixSituations.C;
import static ai.kumbuka.dispatch.domain.MatrixSituations.D;
import static ai.kumbuka.dispatch.domain.MatrixSituations.H;
import static ai.kumbuka.dispatch.domain.MatrixSituations.K;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The order in which what a call decides on withholds it: the state of the
 * task as a reader is told it first, then the condition of the state -- a
 * deferral that runs, the reason of a hold, a park -- then the caller's
 * relation to the task, its holding, and the permission last; and the
 * acceptance by the identity that delivered (REA-0010, catalogue "Transitions
 * of a task"; TAR-0004 2.5; D13, D27).
 *
 * <p>A plain test of the two pure classes that decide which calls the kernel
 * offers ({@link EffectiveState}, {@link TaskCall}), over the situations of
 * {@link MatrixSituations}. Each case is a caller for whom two of these speak
 * against a call, or one speaks for it and an earlier one against, and the
 * call is withheld; every expectation is written here from the catalogue and
 * the decisions named, never read from the kernel.
 *
 * <p>Which reason a call that breaks two checks is refused with -- the state,
 * then the condition, then the caller's relation, then the receipt, then the
 * conflict token, then the payload -- is decided by the services under the
 * lock of the task's row and needs the database: {@link
 * TaskLifecycleIT#a_call_that_breaks_two_checks_is_refused_by_the_earlier_one}
 * holds it, pair by pair. The methods of the former class that had their
 * subject in the decision of the old kernel are held there or elsewhere, or
 * have no subject any more:
 * <ul>
 *   <li>{@code state_before_condition}, {@code condition_before_relation},
 *       {@code relation_before_proof}: decided by the services, with the
 *       database; held by {@link
 *       TaskLifecycleIT#a_call_that_breaks_two_checks_is_refused_by_the_earlier_one}.</li>
 *   <li>{@code proof_before_confirmation}, {@code confirmation_before_payload}:
 *       dropped. No call on a task takes a confirmation in the new kernel; the
 *       confirmation is the closing of an instance's ({@code conclude}, {@code
 *       instance_withdraw}) with unfinished tasks, held by {@code TaskBracketIT
 *       #closing_an_instance_with_unfinished_tasks_needs_a_confirmation_and_then_withdraws_them}.
 *       The proof before the payload is held by
 *       {@link TaskLifecycleIT#a_call_that_breaks_two_checks_is_refused_by_the_earlier_one}.</li>
 *   <li>{@code the_order_has_no_check_for_the_mark_on_acceptance}: dropped; the
 *       kernel marks no acceptance (D13), and no answer carries the field
 *       {@code self_accepted}: {@code DualCapacityIT}.</li>
 *   <li>{@code a_write_of_the_holder_without_its_receipt_is_refused}: the
 *       receipt is an argument a holder's call declares, so its absence is
 *       refused by the form check from the message bundles of the running
 *       service: {@code HoldingCallsIT
 *       #a_holders_call_without_its_receipt_is_refused_as_missing_and_an_instant_out_of_form};
 *       a receipt that is not the youngest: {@code TaskHoldingIT
 *       #a_renew_without_its_receipt_by_another_after_the_lapse_or_under_a_stale_token_is_refused}.</li>
 *   <li>{@code an_answer_names_an_option_or_free_text_where_admitted}: the
 *       answer is a bundle answer now (D36), held by {@code AnswerCallsIT
 *       #an_option_or_a_text_the_question_does_not_offer_is_refused_as_unoffered}.</li>
 *   <li>{@code a_lease_is_positive}: a form of the argument {@code duration},
 *       refused from the message bundles: {@code HoldingCallsIT
 *       #a_duration_that_is_no_positive_iso_8601_duration_is_refused_on_both_surfaces}
 *       and {@code TransitionCallsIT
 *       #a_resume_duration_that_is_no_positive_iso_8601_duration_is_refused_on_both_surfaces}.</li>
 *   <li>{@code a_recall_is_refused_once_taken_up_and_on_a_root_with_a_task_under_it},
 *       {@code a_recall_takes_the_commissioner_and_the_current_token}: dropped;
 *       {@code recall} left the surface and a task has no children.</li>
 * </ul>
 */
class CheckOrderTest {

    /** The calls of the holder of an active task, from the catalogue. */
    private static final List<String> HOLDERS_CALLS = List.of("release", "defer", "renew",
        "ask", "hold", "deliver");

    @Test
    void the_state_decides_before_the_holder() {
        for (String situation : List.of("asked", "waiting", "blocked", "delivered")) {
            assertThat(MatrixSituations.offered(situation, H))
                .as("H holds the task %s, and the state takes none of the calls of an "
                    + "active task from it", situation)
                .doesNotContainAnyElementsOf(HOLDERS_CALLS);
        }
        assertThat(MatrixSituations.offered("delivered", H))
            .as("a delivered task, which its holder holds on (D27), takes no call of the "
                + "holder at all")
            .doesNotContain("fail", "resume", "claim");
        assertThat(MatrixSituations.offered("active", H))
            .as("and in the state that takes them, the holder is offered them")
            .containsAll(HOLDERS_CALLS);
    }

    @Test
    void the_condition_decides_before_the_caller() {
        for (Actor executor : List.of(H, K, D)) {
            assertThat(MatrixSituations.offered("deferred", executor))
                .as("a deferral that runs withholds claim from every executor, and reject, "
                    + "which no deferral conditions, stays")
                .doesNotContain("claim").contains("reject");
        }
        assertThat(MatrixSituations.offered("asked", D))
            .as("a hold for a question withholds resume from its holder, who may answer it "
                + "holding task.decide")
            .doesNotContain("resume").contains("answer", "fail");
        assertThat(MatrixSituations.offered("waiting", D))
            .as("a hold for a dependency withholds answer from a caller holding task.decide")
            .doesNotContain("answer").contains("resume", "fail");
        assertThat(MatrixSituations.offered("parked", H))
            .as("the park after the third lapse leaves the task without a holder: the former "
                + "holder is offered neither resume nor fail, and no claim")
            .doesNotContain("resume", "fail", "claim");
    }

    @Test
    void the_holding_decides_before_the_permission() {
        Actor everything = new Actor("executor-z", DispatchPermission.TASK_EXECUTE,
            DispatchPermission.TASK_COMMISSION, DispatchPermission.TASK_DECIDE,
            DispatchPermission.TASK_CONFIRM, DispatchPermission.TASK_WITHDRAW);
        for (String situation : List.of("active", "waiting", "blocked")) {
            assertThat(MatrixSituations.offered(situation, everything))
                .as("an identity holding every permission but not the task is offered no "
                    + "call of its holder in %s", situation)
                .containsExactly("withdraw");
            assertThat(MatrixSituations.offered(situation, K))
                .as("nor is another executor").isEmpty();
        }
        assertThat(MatrixSituations.offered("active", D))
            .as("H's identity holding both roles holds the task as H does")
            .containsAll(HOLDERS_CALLS).contains("fail", "withdraw");
        assertThat(MatrixSituations.offered("active", C))
            .as("and the holding is no permission: the commissioner is offered the withdraw "
                + "alone")
            .containsExactly("withdraw");
    }

    @Test
    void the_identity_that_delivered_accepts_holding_both_permissions_and_alone_never() {
        assertThat(MatrixSituations.offered("delivered", D))
            .as("the deliverer holding both roles judges its own delivery as any other "
                + "confirmer does, and nothing marks it (D13)")
            .containsExactly("rework", "accept", "withdraw");
        assertThat(MatrixSituations.offered("delivered", H))
            .as("the deliverer holding the executing permission alone never judges it")
            .contains("accept");
        assertThat(MatrixSituations.offered("delivered", C))
            .as("another confirmer judges it").containsExactly("rework", "accept", "withdraw");
    }
}
