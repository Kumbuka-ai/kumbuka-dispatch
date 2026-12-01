/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.platform.PlatformFixture;
import ai.kumbuka.dispatch.surface.InstanceWire;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static ai.kumbuka.dispatch.domain.HoldingFixture.EXECUTOR;
import static ai.kumbuka.dispatch.domain.HoldingFixture.OTHER;
import static ai.kumbuka.dispatch.domain.HoldingFixture.WITHDRAWER;
import static ai.kumbuka.dispatch.domain.HoldingFixture.executing;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@code ask} against a running database under the service role (REA-0010
 * D25, D26, D34; data model A.5 and A.11; catalogue "Transitions of a task"):
 * what it writes into the act trail and the elicitation complex, every
 * refusal of a holder's call and of a state, which writes nothing, a task
 * that waits on a question past the end of its last lease, and the mark
 * {@code human_required}, which no other call changes.
 *
 * <p>Every expectation is written here from the order: the rows are read by
 * SQL as the store holds them, never through the mapping under test; a lapse
 * is a lease end written into the past by the administrator, and a state no
 * call of this service writes yet -- delivered -- is set up by SQL.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class TaskAskIT {

    private static final String STALE = "2001-01-01T00:00:00Z";
    private static final String STATE = "state";
    private static final String ENDED = "ended_by_act_id";

    @Inject HoldingService holdings;
    @Inject TransitionService transitions;
    @Inject TaskService tasks;
    @Inject InstanceService instances;

    // -----------------------------------------------------------------------
    // What an ask writes
    // -----------------------------------------------------------------------

    @Test
    void ask_with_three_questions_writes_one_act_and_its_bundle_and_puts_the_task_on_hold() {
        TaskAddress task = HoldingFixture.sent(instances, tasks, "ask-three");
        TaskView claimed = HoldingFixture.claim(holdings, EXECUTOR, task);

        TaskView asked = ask(task, claimed.standing().receipt(), claimed.conflictToken(), false,
            three());

        long act = HoldingFixture.actOf(task, "ask");
        Map<String, Object> written = InstanceWire.rows("SELECT human_required, hold_reason, "
            + "to_state, refers_to_act_id, permission FROM dispatch.act WHERE id = ?", act).get(0);
        assertThat(written.get("human_required")).as("left out, false").isEqualTo(false);
        assertThat(written.get("hold_reason")).as("the store binds a hold reason to hold")
            .isNull();
        assertThat(written.get("refers_to_act_id")).isNull();
        assertThat(written).containsEntry("to_state", "on_hold")
            .containsEntry("permission", "dispatch.task.execute");
        assertThat(InstanceWire.single("SELECT count(*) FROM dispatch.act WHERE task_id = ? "
                + "AND kind = 'ask'", HoldingFixture.taskId(task))).as("exactly one act ask")
            .isEqualTo(1);

        assertThat(InstanceWire.rows("SELECT ordinal, identifier, selection, "
                + "free_text_admitted, required FROM dispatch.elicitation_question "
                + "WHERE ask_act_id = ? ORDER BY ordinal", act))
            .containsExactly(
                Map.of("ordinal", 1, "identifier", "q-none", "selection", "none",
                    "free_text_admitted", true, "required", true),
                Map.of("ordinal", 2, "identifier", "q-one", "selection", "one",
                    "free_text_admitted", false, "required", false),
                Map.of("ordinal", 3, "identifier", "q-many", "selection", "many",
                    "free_text_admitted", true, "required", true));
        List<Map<String, Object>> options = InstanceWire.rows("SELECT q.ordinal AS question, "
            + "o.ordinal AS place, o.identifier, o.label FROM dispatch.elicitation_option o "
            + "JOIN dispatch.elicitation_question q ON q.id = o.question_id "
            + "WHERE q.ask_act_id = ? ORDER BY q.ordinal, o.ordinal", act);
        assertThat(options).as("two options and twelve").hasSize(14);
        assertThat(options).filteredOn(row -> row.get("question").equals(2))
            .extracting(row -> row.get("place")).containsExactly(1, 2);
        assertThat(options).filteredOn(row -> row.get("question").equals(3))
            .extracting(row -> row.get("place"))
            .containsExactly(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12);
        assertThat(InstanceWire.rows("SELECT c.kind, c.media_type, c.body, q.ordinal "
                + "FROM dispatch.elicitation_content c JOIN dispatch.elicitation_question q "
                + "ON q.id = c.question_id WHERE c.act_id = ? ORDER BY q.ordinal", act))
            .as("one question text per question, on the act ask and its question")
            .containsExactly(
                Map.of("kind", "question", "media_type", "text/plain",
                    "body", "What do you need?", "ordinal", 1),
                Map.of("kind", "question", "media_type", "text/plain",
                    "body", "Which one?", "ordinal", 2),
                Map.of("kind", "question", "media_type", "text/plain",
                    "body", "Which ones?", "ordinal", 3));
        assertThat(InstanceWire.single("SELECT count(*) FROM dispatch.content WHERE act_id = ?",
            act)).as("no text of the bundle in content").isZero();

        assertThat(HoldingFixture.taskRow(task)).containsEntry(STATE, "on_hold")
            .containsEntry("hold_reason", "question");
        assertThat(HoldingFixture.holdingRows(task)).extracting(row -> row.get(ENDED))
            .as("the holding stays open").containsExactly((Object) null);
        assertThat(HoldingFixture.rows("lease", task)).as("no lease beside the claim's")
            .isEqualTo(1);
        assertThat(List.of(asked.state(), String.valueOf(asked.standing().holdReason())))
            .containsExactly("on_hold", "question");

        TaskAddress marked = HoldingFixture.sent(instances, tasks, "ask-marked");
        TaskView taken = HoldingFixture.claim(holdings, EXECUTOR, marked);
        ask(marked, taken.standing().receipt(), taken.conflictToken(), true,
            List.of(freeText("q")));
        assertThat(InstanceWire.rows("SELECT human_required FROM dispatch.act WHERE id = ?",
                HoldingFixture.actOf(marked, "ask")))
            .containsExactly(Map.of("human_required", true));
    }

    @Test
    void a_text_counts_code_points_and_labels_that_repeat_meet_the_store_without_the_check() {
        String grin = new String(Character.toChars(0x1F600));
        TaskAddress task = HoldingFixture.sent(instances, tasks, "ask-length");
        TaskView claimed = HoldingFixture.claim(holdings, EXECUTOR, task);
        String longest = grin + "a".repeat(1999);
        assertThat(longest.length()).as("RED STATE, observed: counted in UTF-16 units the text "
            + "at the bound of 2,000 characters would be over it").isEqualTo(2001);

        ask(task, claimed.standing().receipt(), claimed.conflictToken(), false,
            List.of(new Question("q", longest, Question.Selection.NONE, true, true, List.of())));
        assertThat(InstanceWire.single("SELECT char_length(body) FROM dispatch"
                + ".elicitation_content WHERE act_id = ?", HoldingFixture.actOf(task, "ask")))
            .as("the store takes it at its bound").isEqualTo(2000);

        TaskAddress twice = HoldingFixture.sent(instances, tasks, "ask-labels");
        TaskView taken = HoldingFixture.claim(holdings, EXECUTOR, twice);
        Map<String, Long> before = DefinitionFixture.rowCounts();
        Question repeated = new Question("q", "Which one?", Question.Selection.ONE, true, false,
            List.of(new Question.Option("a", "same"), new Question.Option("b", "same")));
        assertThatThrownBy(() -> ask(twice, taken.standing().receipt(), taken.conflictToken(),
                false, List.of(repeated)))
            .as("RED STATE, observed: without the check of the surface, two labels alike meet "
                + "uq_elicitation_option_label and fail unexpectedly, as no typed refusal")
            .isNotInstanceOf(DispatchException.class)
            .satisfies(failure -> assertThat(causes(failure))
                .anyMatch(text -> text.contains("uq_elicitation_option_label")));
        assertThat(DefinitionFixture.rowCounts()).as("and the transaction wrote nothing")
            .isEqualTo(before);
    }

    // -----------------------------------------------------------------------
    // Refusals
    // -----------------------------------------------------------------------

    @Test
    void ask_is_refused_as_a_holders_call_and_by_the_task_state_and_writes_nothing() {
        TaskAddress active = HoldingFixture.sent(instances, tasks, "ask-refused-active");
        TaskView claimed = HoldingFixture.claim(holdings, EXECUTOR, active);
        String receipt = claimed.standing().receipt();
        String token = claimed.conflictToken();
        TaskAddress lapsed = HoldingFixture.sent(instances, tasks, "ask-refused-lapsed");
        TaskView lapsing = HoldingFixture.claim(holdings, EXECUTOR, lapsed);
        HoldingFixture.lapse(lapsed);
        String lapsedToken = HoldingFixture.token(holdings, lapsed);
        Map<String, Long> before = DefinitionFixture.rowCounts();

        assertRefused(() -> transitions.ask(OTHER, active, InstanceWire.SCOPE,
                new TransitionService.Ask(receipt, token, false, List.of(freeText("q"))),
                executing(OTHER)), DispatchException.Reason.CLAIM_HELD);
        assertRefused(() -> ask(active, "zz-another-receipt", token, false,
            List.of(freeText("q"))), DispatchException.Reason.RECEIPT_MISMATCH);
        assertRefused(() -> ask(active, receipt, STALE, false, List.of(freeText("q"))),
            DispatchException.Reason.CONFLICT_TOKEN_STALE);
        assertRefused(() -> ask(active, receipt, null, false, List.of(freeText("q"))),
            DispatchException.Reason.CONFLICT_TOKEN_MISSING);
        assertRefused(() -> ask(lapsed, lapsing.standing().receipt(), lapsedToken, false,
            List.of(freeText("q"))), DispatchException.Reason.LEASE_LAPSED);
        assertRefused(() -> transitions.ask(OTHER, lapsed, InstanceWire.SCOPE,
                new TransitionService.Ask(lapsing.standing().receipt(), lapsedToken, false,
                    List.of(freeText("q"))), executing(OTHER)),
            DispatchException.Reason.CLAIM_REQUIRED);

        assertThat(DefinitionFixture.rowCounts()).as("no refusal wrote anything")
            .isEqualTo(before);
        assertThat(ask(active, receipt, token, false, List.of(freeText("q"))).state())
            .as("RED STATE, observed: the holder's ask with its receipt and token is taken")
            .isEqualTo("on_hold");
    }

    @Test
    void ask_is_refused_on_every_state_but_active_and_writes_nothing() {
        TaskAddress dependency = HoldingFixture.sent(instances, tasks, "ask-dependency");
        TaskView held = HoldingFixture.claim(holdings, EXECUTOR, dependency);
        TaskView waiting = transitions.hold(EXECUTOR, dependency, InstanceWire.SCOPE,
            new TransitionService.Hold(held.standing().receipt(), held.conflictToken(),
                "dependency", null), executing(EXECUTOR));
        TaskAddress question = HoldingFixture.sent(instances, tasks, "ask-question");
        TaskView asking = HoldingFixture.claim(holdings, EXECUTOR, question);
        TaskView asked = ask(question, asking.standing().receipt(), asking.conflictToken(),
            false, List.of(freeText("q")));
        TaskAddress parked = HoldingFixture.sent(instances, tasks, "ask-parked");
        String lastReceipt = park(holdings, parked);
        TaskAddress open = HoldingFixture.sent(instances, tasks, "ask-open");
        TaskAddress closed = HoldingFixture.sent(instances, tasks, "ask-closed");
        transitions.withdraw(WITHDRAWER, closed, InstanceWire.SCOPE,
            new TransitionService.Withdraw(HoldingFixture.token(holdings, closed), null),
            HoldingFixture.provenance(WITHDRAWER, DispatchPermission.TASK_WITHDRAW));
        TaskAddress delivered = HoldingFixture.sent(instances, tasks, "ask-delivered");
        TaskView delivering = HoldingFixture.claim(holdings, EXECUTOR, delivered);
        PlatformFixture.run("UPDATE dispatch.task SET state = 'delivered' WHERE id = "
            + HoldingFixture.taskId(delivered));
        TaskView draft = HoldingFixture.drafted(instances, tasks, "ask-draft");
        TaskAddress concluded = HoldingFixture.sent(instances, tasks, "ask-concluded");
        TaskView before0 = HoldingFixture.claim(holdings, EXECUTOR, concluded);
        close(instances, concluded, Instance.Resolution.CONCLUDED);
        Map<String, Long> before = DefinitionFixture.rowCounts();

        DispatchException.Reason refused = DispatchException.Reason.TRANSITION_NOT_PERMITTED;
        assertRefused(() -> ask(dependency, held.standing().receipt(), waiting.conflictToken(),
            false, List.of(freeText("q"))), refused);
        assertRefused(() -> ask(question, asking.standing().receipt(), asked.conflictToken(),
            false, List.of(freeText("again"))), refused);
        assertRefused(() -> ask(parked, lastReceipt, HoldingFixture.token(holdings, parked),
            false, List.of(freeText("q"))), refused);
        assertRefused(() -> ask(open, "zz-no-receipt", HoldingFixture.token(holdings, open),
            false, List.of(freeText("q"))), refused);
        assertRefused(() -> ask(closed, "zz-no-receipt", HoldingFixture.token(holdings, closed),
            false, List.of(freeText("q"))), refused);
        assertRefused(() -> ask(delivered, delivering.standing().receipt(),
            HoldingFixture.token(holdings, delivered), false, List.of(freeText("q"))), refused);
        assertRefused(() -> ask(draft.address(), "zz-no-receipt", draft.conflictToken(), false,
            List.of(freeText("q"))), refused);
        assertRefused(() -> ask(concluded, before0.standing().receipt(),
            HoldingFixture.token(holdings, concluded), false, List.of(freeText("q"))), refused);

        assertThat(DefinitionFixture.rowCounts()).as("no refusal wrote anything")
            .isEqualTo(before);
        assertThat(waiting.state()).as("RED STATE, observed: the same task was active before "
            + "its hold, where an ask is taken").isEqualTo("on_hold");
    }

    // -----------------------------------------------------------------------
    // A question past the end of the last lease
    // -----------------------------------------------------------------------

    @Test
    void a_question_past_its_last_lease_end_keeps_its_holder_and_lapses_nothing() {
        TaskAddress failed = HoldingFixture.sent(instances, tasks, "ask-lapse-fail");
        TaskView claimed = HoldingFixture.claim(holdings, EXECUTOR, failed);
        TaskView asked = ask(failed, claimed.standing().receipt(), claimed.conflictToken(),
            false, List.of(freeText("q")));
        HoldingFixture.lapse(failed);

        TaskView read = holdings.standing(EXECUTOR, failed, InstanceWire.SCOPE).orElseThrow();
        assertThat(List.of(read.state(), String.valueOf(read.standing().holdReason()),
                String.valueOf(read.standing().parked())))
            .as("still on hold for its question, not parked").containsExactly("on_hold",
                "question", "false");
        assertThat(read.open()).as("its holder keeps its call").containsExactly(TaskCall.FAIL);
        assertRefused(() -> HoldingFixture.claim(holdings, OTHER, failed),
            DispatchException.Reason.CLAIM_HELD);
        assertRefused(() -> transitions.resume(EXECUTOR, failed, InstanceWire.SCOPE,
                new TransitionService.Resume(claimed.standing().receipt(), asked.conflictToken(),
                    null), executing(EXECUTOR)),
            DispatchException.Reason.TRANSITION_NOT_PERMITTED);
        assertThat(HoldingFixture.holdingRows(failed)).extracting(row -> row.get(ENDED))
            .as("one holding, still open: no lapse is counted").containsExactly((Object) null);
        Instant at = Instant.parse("2026-12-01T10:00:00Z");
        assertThat(EffectiveState.of("active", null, false,
                List.of(new EffectiveState.Line(false, at.minusSeconds(60))), at).state())
            .as("RED STATE, observed: a derivation that ignored the stored state would lapse "
                + "the same holding and open the task")
            .isEqualTo("open");

        transitions.fail(EXECUTOR, failed, InstanceWire.SCOPE,
            new TransitionService.Fail(claimed.standing().receipt(), asked.conflictToken(),
                "it broke"), executing(EXECUTOR));
        assertThat(HoldingFixture.closingRow(failed)).containsEntry(STATE, "closed")
            .containsEntry("resolution", "failed").containsEntry("hold_reason", null);
        assertThat(HoldingFixture.holdingRows(failed)).extracting(row -> row.get(ENDED))
            .as("the fail ended the hold (D27)")
            .containsExactly(HoldingFixture.actOf(failed, "fail"));

        TaskAddress withdrawn = HoldingFixture.sent(instances, tasks, "ask-lapse-withdraw");
        TaskView taken = HoldingFixture.claim(holdings, EXECUTOR, withdrawn);
        ask(withdrawn, taken.standing().receipt(), taken.conflictToken(), false,
            List.of(freeText("q")));
        HoldingFixture.lapse(withdrawn);
        transitions.withdraw(WITHDRAWER, withdrawn, InstanceWire.SCOPE,
            new TransitionService.Withdraw(HoldingFixture.token(holdings, withdrawn), null),
            HoldingFixture.provenance(WITHDRAWER, DispatchPermission.TASK_WITHDRAW));
        assertThat(HoldingFixture.closingRow(withdrawn)).containsEntry(STATE, "closed")
            .containsEntry("resolution", "withdrawn");
        assertThat(HoldingFixture.holdingRows(withdrawn)).extracting(row -> row.get(ENDED))
            .as("the withdraw ended the hold (D27)")
            .containsExactly(HoldingFixture.actOf(withdrawn, "withdraw"));
    }

    // -----------------------------------------------------------------------
    // human_required, never lowered
    // -----------------------------------------------------------------------

    @Test
    void no_call_changes_the_mark_of_an_ask_fail_withdraw_and_the_cascade_of_conclude() {
        List<TaskAddress> marked = new ArrayList<>();
        List<String> tokens = new ArrayList<>();
        List<String> receipts = new ArrayList<>();
        for (String prefix : List.of("mark-fail", "mark-withdraw", "mark-conclude")) {
            TaskAddress task = HoldingFixture.sent(instances, tasks, prefix);
            TaskView claimed = HoldingFixture.claim(holdings, EXECUTOR, task);
            tokens.add(ask(task, claimed.standing().receipt(), claimed.conflictToken(), true,
                List.of(freeText("q"))).conflictToken());
            receipts.add(claimed.standing().receipt());
            marked.add(task);
        }
        assertThat(marks(marked)).as("RED STATE, observed: each ask set the mark, so its "
            + "staying below is no default of the store").containsOnly(true);

        transitions.fail(EXECUTOR, marked.get(0), InstanceWire.SCOPE,
            new TransitionService.Fail(receipts.get(0), tokens.get(0), "it broke"),
            executing(EXECUTOR));
        transitions.withdraw(WITHDRAWER, marked.get(1), InstanceWire.SCOPE,
            new TransitionService.Withdraw(tokens.get(1), null),
            HoldingFixture.provenance(WITHDRAWER, DispatchPermission.TASK_WITHDRAW));
        close(instances, marked.get(2), Instance.Resolution.CONCLUDED);

        assertThat(marks(marked)).as("each ask keeps its mark").containsExactly(true, true,
            true);
        assertThat(InstanceWire.single("SELECT count(*) FROM dispatch.act WHERE kind <> 'ask' "
                + "AND human_required IS NOT NULL")).as("and no other act carries one")
            .isZero();
    }

    // -----------------------------------------------------------------------

    private TaskView ask(TaskAddress task, String receipt, @Nullable String token,
                         boolean humanRequired, List<Question> questions) {
        return transitions.ask(EXECUTOR, task, InstanceWire.SCOPE,
            new TransitionService.Ask(receipt, token, humanRequired, questions),
            executing(EXECUTOR));
    }

    /** The bundle of the order: none, one with two options, many with twelve. */
    private static List<Question> three() {
        List<Question.Option> twelve = new ArrayList<>();
        for (int i = 1; i <= 12; i++) {
            twelve.add(new Question.Option("o" + i, "option " + i));
        }
        return List.of(
            new Question("q-none", "What do you need?", Question.Selection.NONE, true, true,
                List.of()),
            new Question("q-one", "Which one?", Question.Selection.ONE, false, false, List.of(
                new Question.Option("yes", "yes"), new Question.Option("no", "no"))),
            new Question("q-many", "Which ones?", Question.Selection.MANY, true, true, twelve));
    }

    /** A required question answered in free text alone; {@code TaskAnswerIT} asks it too. */
    static Question freeText(String id) {
        return new Question(id, "What do you need?", Question.Selection.NONE, true, true,
            List.of());
    }

    /** The mark of the act ask of each task, as the store holds it. */
    private static List<Object> marks(List<TaskAddress> tasks) {
        return tasks.stream().map(task -> InstanceWire.rows("SELECT human_required FROM "
                + "dispatch.act WHERE id = ?", HoldingFixture.actOf(task, "ask")).get(0)
            .get("human_required")).toList();
    }

    /** Three claims, each lapsed: the task is parked. Answers the receipt of the third. */
    static String park(HoldingService holdings, TaskAddress task) {
        String receipt = null;
        for (Actor executor : List.of(OTHER, OTHER, EXECUTOR)) {
            receipt = HoldingFixture.claim(holdings, executor, task).standing().receipt();
            HoldingFixture.lapse(task);
        }
        return receipt;
    }

    /** Closes the instance of a task, confirming its unfinished task as the refusal asks. */
    static void close(InstanceService instances, TaskAddress task, Instance.Resolution how) {
        String token = ((Timestamp) InstanceWire.rows("SELECT max(at) AS at FROM dispatch.act "
            + "WHERE instance_id = ? AND task_id IS NULL",
            InstanceWire.instanceId(task.instance().complete())).get(0).get("at"))
            .toInstant().toString();
        DispatchPermission permission = how == Instance.Resolution.CONCLUDED
            ? DispatchPermission.INSTANCE_CONCLUDE : DispatchPermission.INSTANCE_WITHDRAW;
        Actor closer = new Actor(InstanceWire.SUBJECT, permission);
        Provenance closing = HoldingFixture.provenance(closer, permission);
        String confirmation = null;
        try {
            instances.close(closer, task.instance(), InstanceWire.SCOPE, how,
                new InstanceService.Closing(token, null, "the return", null, null, null), closing);
        } catch (DispatchException refused) {
            confirmation = refused.confirmation().orElseThrow();
        }
        instances.close(closer, task.instance(), InstanceWire.SCOPE, how,
            new InstanceService.Closing(token, confirmation, "the return", null, null, null),
            closing);
    }

    /** The messages of a failure and of every cause under it. */
    static List<String> causes(Throwable failure) {
        List<String> texts = new ArrayList<>();
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            texts.add(String.valueOf(cause.getMessage()));
        }
        return texts;
    }

    private static void assertRefused(Runnable call, DispatchException.Reason reason) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(DispatchException.class,
            refused -> assertThat(refused.reason()).isEqualTo(reason));
    }
}
