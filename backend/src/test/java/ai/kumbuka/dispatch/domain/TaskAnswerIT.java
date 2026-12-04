/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.repository.ElicitationRepository;
import ai.kumbuka.dispatch.surface.InstanceWire;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.sql.Timestamp;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static ai.kumbuka.dispatch.domain.HoldingFixture.EXECUTOR;
import static ai.kumbuka.dispatch.domain.HoldingFixture.WITHDRAWER;
import static ai.kumbuka.dispatch.domain.HoldingFixture.executing;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@code answer} against a running database under the service role (REA-0010
 * D25, D26, D36, D37; data model A.5 "Question and answer" and A.11;
 * catalogue "Transitions of a task"): what it writes into the act trail, the
 * elicitation complex and the lease, every refusal by the state and the token,
 * which writes nothing and lets no answer be checked, the second round of
 * questions, and the mark {@code human_required}, which it keeps.
 *
 * <p>Every expectation is written here from the order: the rows are read by
 * SQL as the store holds them, never through the mapping under test. The
 * answer is handed in as the kernel takes it, a check of its bundle; the
 * typed refusals of that check against the bundle are the surface's and are
 * held by {@code AnswerCallsIT}. The keys of the store the check keeps an
 * answer away from are seen failing here, past the check, as the red state of
 * those refusals.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class TaskAnswerIT {

    /** A caller who answers questions, and holds no other permission of a task. */
    static final Actor DECIDER = new Actor("decider-one", DispatchPermission.TASK_DECIDE);

    private static final String STALE = "2001-01-01T00:00:00Z";
    private static final String STATE = "state";
    private static final String ANSWERED = "answered";
    private static final String NONE = "q-none";
    private static final String ONE = "q-one";
    private static final String MANY = "q-many";

    @Inject HoldingService holdings;
    @Inject TransitionService transitions;
    @Inject TaskService tasks;
    @Inject InstanceService instances;
    @Inject ElicitationRepository elicitations;

    // -----------------------------------------------------------------------
    // What an answer writes
    // -----------------------------------------------------------------------

    @Test
    void answered_three_questions_writes_one_act_its_rows_and_a_lease_of_thirty_minutes() {
        Asked asked = asked("answer-three", false, three());

        TaskView answered = answer(asked, picks(
            pick(NONE, List.of(), "zz-free-text"),
            pick(ONE, List.of("yes"), "zz-why-yes"),
            pick(MANY, List.of("o1", "o2", "o3"), null)));

        long act = HoldingFixture.actOf(asked.task(), "answer");
        assertThat(InstanceWire.rows("SELECT answer_outcome, refers_to_act_id, to_state, "
                + "permission, actor_subject FROM dispatch.act WHERE id = ?", act).get(0))
            .as("one act answer, with its outcome and no act it refers to")
            .containsEntry("answer_outcome", ANSWERED).containsEntry("refers_to_act_id", null)
            .containsEntry("to_state", "active").containsEntry("permission", "dispatch.task.decide")
            .containsEntry("actor_subject", "decider-one");
        assertThat(InstanceWire.rows("SELECT q.identifier FROM dispatch.elicitation_answer a "
                + "JOIN dispatch.elicitation_question q ON q.id = a.question_id "
                + "WHERE a.answer_act_id = ? ORDER BY q.ordinal", act))
            .extracting(row -> row.get("identifier")).as("three answers on the act answer")
            .containsExactly(NONE, ONE, MANY);
        assertThat(InstanceWire.rows("SELECT q.identifier AS question, o.identifier AS option "
                + "FROM dispatch.elicitation_answer_option c "
                + "JOIN dispatch.elicitation_answer a ON a.id = c.answer_id "
                + "JOIN dispatch.elicitation_option o ON o.id = c.option_id "
                + "JOIN dispatch.elicitation_question q ON q.id = c.question_id "
                + "WHERE a.answer_act_id = ? ORDER BY q.ordinal, o.ordinal", act))
            .as("four options chosen, each on the question of its answer")
            .containsExactly(Map.of("question", ONE, "option", "yes"),
                Map.of("question", MANY, "option", "o1"), Map.of("question", MANY, "option", "o2"),
                Map.of("question", MANY, "option", "o3"));
        assertThat(InstanceWire.rows("SELECT c.kind, c.media_type, c.body, q.identifier "
                + "FROM dispatch.elicitation_content c "
                + "JOIN dispatch.elicitation_answer a ON a.id = c.answer_id "
                + "JOIN dispatch.elicitation_question q ON q.id = a.question_id "
                + "WHERE c.act_id = ? ORDER BY q.ordinal", act))
            .as("two answer texts on the act and their answers; none for the answer without text")
            .containsExactly(
                Map.of("kind", "answer", "media_type", "text/plain", "body", "zz-free-text",
                    "identifier", NONE),
                Map.of("kind", "answer", "media_type", "text/plain", "body", "zz-why-yes",
                    "identifier", ONE));
        assertThat(InstanceWire.single("SELECT count(*) FROM dispatch.content WHERE act_id = ?",
            act)).as("no text of the answer in content").isZero();
        assertHandedBack(asked, act);
        assertThat(answered.standing().receipt()).as("an answer hands out no receipt").isNull();
        assertThat(answered.state()).isEqualTo("active");
    }

    @Test
    void declined_on_a_bundle_with_required_questions_writes_its_act_alone() {
        Asked asked = asked("answer-declined", false, three());

        transitions.answer(DECIDER, asked.task(), InstanceWire.SCOPE,
            new TransitionService.Answer(asked.token(), declined()), deciding());

        long act = HoldingFixture.actOf(asked.task(), "answer");
        assertThat(InstanceWire.rows("SELECT answer_outcome FROM dispatch.act WHERE id = ?", act))
            .containsExactly(Map.of("answer_outcome", "declined"));
        assertThat(List.of(
                InstanceWire.single("SELECT count(*) FROM dispatch.elicitation_answer "
                    + "WHERE answer_act_id = ?", act),
                InstanceWire.single("SELECT count(*) FROM dispatch.elicitation_content "
                    + "WHERE act_id = ?", act),
                InstanceWire.single("SELECT count(*) FROM dispatch.content WHERE act_id = ?",
                    act)))
            .as("no row under the act").containsOnly(0L);
        assertHandedBack(asked, act);
    }

    // -----------------------------------------------------------------------
    // Refusals
    // -----------------------------------------------------------------------

    @Test
    void answer_is_refused_on_every_state_but_on_hold_for_a_question_before_its_check_runs() {
        TaskAddress open = HoldingFixture.sent(instances, tasks, "answer-open");
        TaskAddress active = HoldingFixture.sent(instances, tasks, "answer-active");
        HoldingFixture.claim(holdings, EXECUTOR, active);
        TaskAddress dependency = HoldingFixture.sent(instances, tasks, "answer-dependency");
        TaskView held = HoldingFixture.claim(holdings, EXECUTOR, dependency);
        transitions.hold(EXECUTOR, dependency, InstanceWire.SCOPE, new TransitionService.Hold(
            held.standing().receipt(), held.conflictToken(), "dependency", null),
            executing(EXECUTOR));
        TaskAddress closed = HoldingFixture.sent(instances, tasks, "answer-closed");
        transitions.withdraw(WITHDRAWER, closed, InstanceWire.SCOPE,
            new TransitionService.Withdraw(HoldingFixture.token(holdings, closed), null),
            HoldingFixture.provenance(WITHDRAWER, DispatchPermission.TASK_WITHDRAW));
        Asked concluded = asked("answer-concluded", false, List.of(TaskAskIT.freeText("q")));
        TaskAskIT.close(instances, concluded.task(), Instance.Resolution.CONCLUDED);
        Asked twice = asked("answer-twice", false, List.of(TaskAskIT.freeText("q")));
        answer(twice, picks(pick("q", List.of(), "first")));
        Map<String, Long> before = DefinitionFixture.rowCounts();

        for (TaskAddress task : List.of(open, active, dependency, closed, concluded.task(),
                twice.task())) {
            assertRefused(() -> transitions.answer(DECIDER, task, InstanceWire.SCOPE,
                    new TransitionService.Answer(HoldingFixture.token(holdings, task),
                        TaskAnswerIT::unreached), deciding()),
                DispatchException.Reason.TRANSITION_NOT_PERMITTED);
        }

        assertThat(DefinitionFixture.rowCounts()).as("no refusal wrote anything")
            .isEqualTo(before);
        assertThat(HoldingFixture.taskRow(twice.task()).get(STATE))
            .as("RED STATE, observed: the same task took the first answer from on_hold")
            .isEqualTo("active");
    }

    @Test
    void answer_is_refused_without_its_token_and_under_a_stale_one_before_its_check_runs() {
        Asked asked = asked("answer-token", false, List.of(TaskAskIT.freeText("q")));
        Map<String, Long> before = DefinitionFixture.rowCounts();

        assertRefused(() -> transitions.answer(DECIDER, asked.task(), InstanceWire.SCOPE,
                new TransitionService.Answer(null, TaskAnswerIT::unreached), deciding()),
            DispatchException.Reason.CONFLICT_TOKEN_MISSING);
        assertRefused(() -> transitions.answer(DECIDER, asked.task(), InstanceWire.SCOPE,
                new TransitionService.Answer(STALE, TaskAnswerIT::unreached), deciding()),
            DispatchException.Reason.CONFLICT_TOKEN_STALE);

        assertThat(DefinitionFixture.rowCounts()).as("neither refusal wrote anything")
            .isEqualTo(before);
        assertThat(answer(asked, picks(pick("q", List.of(), "now"))).state())
            .as("RED STATE, observed: with its token the same answer is taken")
            .isEqualTo("active");
    }

    // -----------------------------------------------------------------------
    // The next question is a new bundle
    // -----------------------------------------------------------------------

    @Test
    void a_second_ask_is_a_new_bundle_and_the_next_answer_answers_it_alone() {
        Asked first = asked("answer-rounds", false, List.of(TaskAskIT.freeText("first-q")));
        TaskView answered = answer(first, picks(pick("first-q", List.of(), "round one")));
        TaskView again = transitions.ask(EXECUTOR, first.task(), InstanceWire.SCOPE,
            new TransitionService.Ask(first.receipt(), answered.conflictToken(), false,
                List.of(TaskAskIT.freeText("second-q"))), executing(EXECUTOR));
        assertThat(again.state()).as("the holder asks again on the active task")
            .isEqualTo("on_hold");

        List<List<String>> seen = new ArrayList<>();
        transitions.answer(DECIDER, first.task(), InstanceWire.SCOPE,
            new TransitionService.Answer(again.conflictToken(), bundle -> {
                seen.add(bundle.stream().map(Reply.Asked::identifier).toList());
                return picks(pick("second-q", List.of(), "round two")).against(bundle);
            }), deciding());

        assertThat(seen).as("the second answer is held to the second bundle alone")
            .containsExactly(List.of("second-q"));
        assertThat(InstanceWire.rows("SELECT q.identifier, ask.sequence AS asked, "
                + "ans.sequence AS answered FROM dispatch.elicitation_answer a "
                + "JOIN dispatch.elicitation_question q ON q.id = a.question_id "
                + "JOIN dispatch.act ask ON ask.id = q.ask_act_id "
                + "JOIN dispatch.act ans ON ans.id = a.answer_act_id "
                + "WHERE ask.task_id = ? AND ans.task_id = ask.task_id ORDER BY ans.sequence",
                HoldingFixture.taskId(first.task())))
            .extracting(row -> row.get("identifier"))
            .as("each answer row on its question of its own ask, under its own answer")
            .containsExactly("first-q", "second-q");
        assertThat(InstanceWire.single("SELECT count(*) FROM dispatch.elicitation_answer a "
                + "JOIN dispatch.elicitation_question q ON q.id = a.question_id "
                + "JOIN dispatch.act ask ON ask.id = q.ask_act_id "
                + "JOIN dispatch.act ans ON ans.id = a.answer_act_id "
                + "WHERE ask.task_id = ? AND ans.sequence < ask.sequence",
                HoldingFixture.taskId(first.task())))
            .as("and no answer answers a bundle asked after it").isZero();
    }

    // -----------------------------------------------------------------------
    // human_required, kept
    // -----------------------------------------------------------------------

    @Test
    void an_answer_to_a_bundle_marked_human_required_is_taken_and_the_mark_stays() {
        Asked asked = asked("answer-marked", true, List.of(TaskAskIT.freeText("q")));

        assertThat(answer(asked, picks(pick("q", List.of(), "by any caller"))).state())
            .isEqualTo("active");

        assertThat(InstanceWire.rows("SELECT human_required FROM dispatch.act WHERE id = ?",
                HoldingFixture.actOf(asked.task(), "ask")))
            .as("the mark of the ask stays true").containsExactly(Map.of("human_required", true));
        assertThat(InstanceWire.single("SELECT count(*) FROM dispatch.act WHERE task_id = ? "
                + "AND kind = 'answer' AND human_required IS NOT NULL",
                HoldingFixture.taskId(asked.task())))
            .as("and the act answer carries none").isZero();
    }

    // -----------------------------------------------------------------------
    // The keys of the store, past the check
    // -----------------------------------------------------------------------

    @Test
    void past_the_check_a_repeated_option_a_repeated_question_and_a_foreign_option_fail_unexpectedly() {
        Asked asked = asked("answer-keys", false, three());
        answer(asked, picks(pick(NONE, List.of(), "t"), pick(ONE, List.of("yes"), null),
            pick(MANY, List.of("o1"), null)));
        long act = HoldingFixture.actOf(asked.task(), "answer");
        ElicitationAnswer one = answerRow(act, ONE);
        ElicitationAnswer many = answerRow(act, MANY);
        long yes = optionOf(ONE, "yes", asked);
        long o2 = optionOf(MANY, "o2", asked);
        Map<String, Long> before = DefinitionFixture.rowCounts();

        assertUnexpected(() -> elicitations.insertChoices(List.of(
                new ElicitationAnswerOption(InstanceWire.SCOPE, one, yes))),
            "uq_elicitation_answer_option_option",
            "RED STATE, observed: without the check of the service an option named twice in an "
                + "entry fails unexpectedly");
        assertUnexpected(() -> elicitations.insertAnswer(
                new ElicitationAnswer(InstanceWire.SCOPE, act, many.questionId())),
            "uq_elicitation_answer_act_question",
            "RED STATE, observed: without the check of the service a question answered twice "
                + "fails unexpectedly");
        assertUnexpected(() -> elicitations.insertChoices(List.of(
                new ElicitationAnswerOption(InstanceWire.SCOPE, one, o2))),
            "fk_elicitation_answer_option_elicitation_option",
            "RED STATE, observed: without the check of the service an option of another question "
                + "of the bundle fails unexpectedly");

        assertThat(DefinitionFixture.rowCounts()).as("and none of them wrote anything")
            .isEqualTo(before);
    }

    // -----------------------------------------------------------------------

    /** A task asked a bundle by its holder, and what its holder and the answer need of it. */
    record Asked(TaskAddress task, String receipt, String token) {
    }

    /** One question answered: the identifiers of its options, and its text where one is given. */
    record Pick(String question, List<String> options, @Nullable String text) {
    }

    /** A task sent, claimed by the executor with the default lease, and asked the bundle given. */
    private Asked asked(String prefix, boolean humanRequired, List<Question> bundle) {
        TaskAddress task = HoldingFixture.sent(instances, tasks, prefix);
        TaskView claimed = HoldingFixture.claim(holdings, EXECUTOR, task);
        return asked(transitions, task, claimed, humanRequired, bundle);
    }

    /** The task the holder claimed, asked the bundle given. */
    static Asked asked(TransitionService transitions, TaskAddress task, TaskView claimed,
                       boolean humanRequired, List<Question> bundle) {
        String receipt = claimed.standing().receipt();
        TaskView asked = transitions.ask(EXECUTOR, task, InstanceWire.SCOPE,
            new TransitionService.Ask(receipt, claimed.conflictToken(), humanRequired, bundle),
            executing(EXECUTOR));
        return new Asked(task, receipt, asked.conflictToken());
    }

    private TaskView answer(Asked asked, Reply.Check reply) {
        return transitions.answer(DECIDER, asked.task(), InstanceWire.SCOPE,
            new TransitionService.Answer(asked.token(), reply), deciding());
    }

    /** Where the acts of the decider come from. */
    static Provenance deciding() {
        return HoldingFixture.provenance(DECIDER, DispatchPermission.TASK_DECIDE);
    }

    /** A declined answer. */
    static Reply.Check declined() {
        return bundle -> new Reply(Reply.Outcome.DECLINED, List.of());
    }

    static Pick pick(String question, List<String> options, @Nullable String text) {
        return new Pick(question, options, text);
    }

    /**
     * An answered bundle: each question picked, with the options of its own
     * named by their identifiers and the text given. The rules of D25 are the
     * surface's, so this takes the picks as they are.
     */
    static Reply.Check picks(Pick... picked) {
        return bundle -> {
            List<Reply.Entry> entries = new ArrayList<>();
            for (Pick pick : picked) {
                Reply.Asked question = bundle.stream()
                    .filter(asked -> asked.identifier().equals(pick.question()))
                    .findFirst().orElseThrow();
                entries.add(new Reply.Entry(question, question.options().stream()
                    .filter(option -> pick.options().contains(option.identifier()))
                    .toList(), pick.text()));
            }
            return new Reply(Reply.Outcome.ANSWERED, entries);
        };
    }

    /** A check the kernel never reaches on a refused call. */
    private static Reply unreached(List<Reply.Asked> bundle) {
        throw new AssertionError("the answer was checked against a bundle of "
            + bundle.size() + " before the state and the token let the call through");
    }

    /**
     * The bundle of the order: a required question answered in free text
     * alone; one of yes and no with free text admitted; and many of four
     * options without free text, required.
     */
    private static List<Question> three() {
        return List.of(
            new Question(NONE, "What do you need?", Question.Selection.NONE, true, true,
                List.of()),
            new Question(ONE, "Which one?", Question.Selection.ONE, false, true, List.of(
                new Question.Option("yes", "yes"), new Question.Option("no", "no"))),
            new Question(MANY, "Which ones?", Question.Selection.MANY, true, false, List.of(
                new Question.Option("o1", "option 1"), new Question.Option("o2", "option 2"),
                new Question.Option("o3", "option 3"), new Question.Option("o4", "option 4"))));
    }

    /**
     * The task is active again, its hold reason emptied, with its one holding
     * open under the executor that claimed it and a lease ending thirty minutes
     * after the act answer.
     */
    private static void assertHandedBack(Asked asked, long act) {
        assertThat(HoldingFixture.taskRow(asked.task())).containsEntry(STATE, "active")
            .containsEntry("hold_reason", null);
        assertThat(InstanceWire.rows("SELECT a.actor_subject, h.ended_by_act_id IS NULL AS open "
                + "FROM dispatch.holding h JOIN dispatch.act a ON a.id = h.claim_act_id "
                + "WHERE h.task_id = ?", HoldingFixture.taskId(asked.task())))
            .as("one holding, still open, the executor's")
            .containsExactly(Map.of("actor_subject", "executor-one", "open", true));
        Map<String, Object> lease = InstanceWire.rows("SELECT a.at, l.expires_at "
            + "FROM dispatch.lease l JOIN dispatch.act a ON a.id = l.act_id WHERE l.act_id = ?",
            act).get(0);
        assertThat(Duration.between(((Timestamp) lease.get("at")).toInstant(),
                ((Timestamp) lease.get("expires_at")).toInstant()))
            .as("a lease on that holding, thirty minutes after the act")
            .isEqualTo(Duration.ofMinutes(30));
    }

    /** The answer row of an act to the question of an identifier, as the mapping would carry it. */
    private static ElicitationAnswer answerRow(long act, String question) {
        Map<String, Object> row = InstanceWire.rows("SELECT a.id, a.question_id "
            + "FROM dispatch.elicitation_answer a JOIN dispatch.elicitation_question q "
            + "ON q.id = a.question_id WHERE a.answer_act_id = ? AND q.identifier = ?",
            act, question).get(0);
        ElicitationAnswer answer = new ElicitationAnswer(InstanceWire.SCOPE, act,
            ((Number) row.get("question_id")).longValue());
        try {
            Field id = RuntimeRow.class.getDeclaredField("id");
            id.setAccessible(true);
            id.set(answer, ((Number) row.get("id")).longValue());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
        return answer;
    }

    /** The surrogate of an option of a question of the task's bundle. */
    private static long optionOf(String question, String option, Asked asked) {
        return InstanceWire.single("SELECT o.id FROM dispatch.elicitation_option o "
            + "JOIN dispatch.elicitation_question q ON q.id = o.question_id "
            + "WHERE q.ask_act_id = ? AND q.identifier = ? AND o.identifier = ?",
            HoldingFixture.actOf(asked.task(), "ask"), question, option);
    }

    private static void assertUnexpected(Runnable write, String key, String redState) {
        assertThatThrownBy(write::run).as(redState)
            .isNotInstanceOf(DispatchException.class)
            .satisfies(failure -> assertThat(TaskAskIT.causes(failure))
                .anyMatch(text -> text.contains(key)));
    }

    private static void assertRefused(Runnable call, DispatchException.Reason reason) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(DispatchException.class,
            refused -> assertThat(refused.reason()).isEqualTo(reason));
    }
}
