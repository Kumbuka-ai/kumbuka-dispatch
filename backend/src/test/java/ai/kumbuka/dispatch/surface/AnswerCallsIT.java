/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import ai.kumbuka.dispatch.domain.DefinitionFixture;
import ai.kumbuka.dispatch.fixture.LogLines;
import ai.kumbuka.dispatch.platform.PlatformFixture;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestIdentityAssociation;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.LogRecord;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code answer} on the verb surface (REA-0010 D25, D35, D36, D37): who may
 * make it on each surface, what the tool list and the declaration say of it,
 * every rule of an answer against its bundle refused typed and the answer that
 * keeps it taken, the order of the state before the answer, the second round
 * of questions, and what the log keeps of it.
 *
 * <p>Every expectation is written here from the order and from D25, D35 and
 * D36: the console's realm role holds {@code dispatch.task.decide} and the
 * executor's does not, whether or not it holds the task; {@code answer} is the
 * twenty-first call, after the twenty of T2 to T7; an answer is {@code answered}
 * or {@code declined}, its entries at most eight, each with {@code question},
 * {@code options} and {@code text}; and no refusal and no log line carries a
 * value the caller sent: no identifier of a question or an option, no label,
 * no text (DEC-0042, DEC-0051, D23). The bundles are asked with the helpers of
 * {@code AskCallsIT}; every identifier, label and text of them carries a
 * marker no refusal may repeat.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class AnswerCallsIT {

    private static final String ANSWER = "dispatch_answer";
    private static final String RECEIPT = "receipt";
    private static final String OUTCOME = "outcome";
    private static final String ANSWERS = "answers";
    private static final String QUESTION = "question";
    private static final String OPTIONS = "options";
    private static final String TEXT = "text";
    private static final String ANSWERED = "answered";
    private static final String DECLINED = "declined";
    private static final String OFFENDERS = "offenders";
    private static final String INVALID = "ARGUMENT_INVALID";
    private static final String MISSING = "ARGUMENT_MISSING";
    private static final String UNOFFERED = "OPTION_UNOFFERED";
    private static final String ACTIVE = "active";
    private static final String FIRST = "fields.answers[0]";

    /** A marker every identifier, label and text of a bundle carries, which no refusal may repeat. */
    private static final String MARK = "zz-mark-6118";

    private static final String PICK_ONE = MARK + "-one";
    private static final String PICK_MANY = MARK + "-many";
    private static final String FREE = MARK + "-free";
    private static final String A = MARK + "-a";
    private static final String B = MARK + "-b";
    private static final String C = MARK + "-c";
    private static final String D = MARK + "-d";
    private static final String LABEL_A = MARK + "-label-a";
    private static final String SAID = MARK + "-said";
    private static final String TITLE = "zz-title-6118";
    private static final String ROLE = "zz-role-6118";

    @Inject TestIdentityAssociation identity;

    private TaskWire.Planted planted;
    private String instance;

    @BeforeEach
    void stage() {
        PlatformFixture.grantDirectoryAccess();
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        planted = TaskWire.plant("answer-calls", "review");
        instance = TaskWire.started(planted.selector());
    }

    // -----------------------------------------------------------------------
    // Who may
    // -----------------------------------------------------------------------

    @Test
    void the_console_answers_on_both_surfaces_and_the_executor_is_refused_holding_the_task() {
        for (boolean rest : List.of(false, true)) {
            Asked asked = asked(bundle());
            Map<String, Object> arguments = fields(answered(entry(PICK_MANY, List.of(C), null)));

            InstanceWire.as(identity, InstanceWire.EXECUTOR);
            Response refused = make(asked, arguments, rest);
            assertThat(reasonOf(refused, rest)).as("the holder holds no dispatch.task.decide")
                .isEqualTo("ROLE_INSUFFICIENT");

            InstanceWire.as(identity, InstanceWire.CONSOLE);
            Response taken = make(asked, arguments, rest);
            Map<String, Object> answer = rest ? taken.jsonPath().getMap("$")
                : InstanceWire.answer(taken);
            assertThat(fieldsOf(answer)).as("rest %s", rest)
                .containsEntry(InstanceWire.STATE, ACTIVE).doesNotContainKey("hold_reason");
            assertThat(answer).as("no receipt is handed out").doesNotContainKey(RECEIPT);
        }
    }

    @Test
    void a_task_on_hold_for_a_question_names_answer_in_next_for_the_console_alone() {
        Asked asked = asked(bundle());
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        Map<String, Object> refusal = InstanceWire.refusal(InstanceWire.mcp(ANSWER, Map.of(
            InstanceWire.ADDRESS, asked.task(), InstanceWire.TOKEN, "2001-01-01T00:00:00Z",
            InstanceWire.FIELDS, Map.of(OUTCOME, DECLINED))));
        assertThat(calls(InstanceWire.data(refusal))).as("the console may answer or withdraw, "
                + "and as the commissioner add an addendum, an appendix (T14) or a tag beside "
                + "the work (T11)")
            .containsExactly(ANSWER, "dispatch_withdraw", "dispatch_annotate",
                "dispatch_appendix_attach", "dispatch_tag_attach");

        InstanceWire.as(identity, InstanceWire.CONSOLE);
        Map<String, Object> answered = InstanceWire.answer(InstanceWire.mcp(ANSWER, Map.of(
            InstanceWire.ADDRESS, asked.task(), InstanceWire.TOKEN, asked.token(),
            InstanceWire.FIELDS, Map.of(OUTCOME, DECLINED))));
        assertThat(calls(answered)).as("on the active task the console may withdraw, and add "
                + "an addendum, an appendix (T14) or a tag beside the work (T11)")
            .containsExactly("dispatch_withdraw", "dispatch_annotate", "dispatch_appendix_attach",
                "dispatch_tag_attach");
    }

    // -----------------------------------------------------------------------
    // What the surface offers
    // -----------------------------------------------------------------------

    @Test
    @SuppressWarnings("unchecked")
    void the_tool_schema_of_answer_projects_its_outcome_and_its_entries_as_a_closed_object() {
        Map<String, Object> schema = InstanceWire.object(InstanceWire.rpc("tools/list",
            Map.of()), "result.tools.find { it.name == 'dispatch_answer' }.inputSchema");
        assertThat((List<String>) schema.get("required")).as("no receipt: no holder's call")
            .contains(InstanceWire.ADDRESS, InstanceWire.FIELDS).doesNotContain(RECEIPT);
        Map<String, Object> fields = member(schema, InstanceWire.FIELDS);
        assertThat((List<String>) member(fields, OUTCOME).get("enum"))
            .containsExactly(ANSWERED, DECLINED);
        assertThat((List<String>) fields.get("required")).containsExactly(OUTCOME);
        Map<String, Object> answers = member(fields, ANSWERS);
        assertThat(answers).containsEntry("type", "array").doesNotContainKey("minItems");
        Map<String, Object> entry = (Map<String, Object>) answers.get("items");
        assertThat(entry).as("a closed object").containsEntry("type", "object")
            .containsEntry("additionalProperties", false);
        assertThat(((Map<String, Object>) entry.get("properties")).keySet())
            .containsExactly(QUESTION, OPTIONS, TEXT);
        assertThat((List<String>) entry.get("required")).containsExactly(QUESTION);
        assertThat(member(entry, OPTIONS)).containsEntry("type", "array");
    }

    @Test
    @SuppressWarnings("unchecked")
    void the_declaration_names_twenty_one_calls_and_answer_with_its_values_members_and_bounds() {
        Response declaration = given().get("/api/declaration");
        List<Map<String, Object>> calls = declaration.jsonPath().getList("calls");
        assertThat(calls).extracting(call -> call.get("identity"))
            .as("answer joins the twenty as the twenty-first; T9 adds three after it, T10 five, "
                + "T11 six, T14 two, and REA-0026 define and activate")
            .hasSize(39).element(20).isEqualTo(ANSWER);
        Map<String, Object> answer = calls.get(20);
        assertThat(answer).containsEntry("rest_name", "answer")
            .containsEntry("effect_class", "ITEM_TRANSITION");
        List<Map<String, Object>> arguments = (List<Map<String, Object>>) answer.get("arguments");
        assertThat(arguments).extracting(argument -> argument.get("name"))
            .containsExactly(InstanceWire.ADDRESS, InstanceWire.TOKEN, OUTCOME, ANSWERS);
        assertThat(arguments.get(2)).containsEntry("values", List.of(ANSWERED, DECLINED))
            .containsKey("value_descriptions");
        assertThat((List<Map<String, Object>>) arguments.get(3).get("items"))
            .extracting(member -> member.get("name")).containsExactly(QUESTION, OPTIONS, TEXT);
        String described = declaration.jsonPath().getString(
            "calls.find { it.identity == 'dispatch_answer' }");
        for (String bound : List.of("at most 8", "1 or more characters")) {
            assertThat(described).as("the bound %s stands in a description", bound)
                .contains(bound);
        }
        assertThat(described).as("the description names no answerer and no read of a thread")
            .doesNotContain("commissioner").doesNotContain("thread");
    }

    // -----------------------------------------------------------------------
    // The form of an answer
    // -----------------------------------------------------------------------

    @Test
    void every_departure_of_the_form_is_refused_typed_with_its_path_and_without_a_value() {
        Asked asked = asked(bundle());
        Map<String, Long> before = DefinitionFixture.rowCounts();
        List<Map<String, Object>> nine = new ArrayList<>();
        for (int i = 0; i < 9; i++) {
            nine.add(entry(MARK + "-" + i, List.of(), SAID));
        }

        refused(asked, Map.of(ANSWERS, List.of()), MISSING, "fields.outcome");
        refused(asked, Map.of(OUTCOME, "cancel"), INVALID, "fields.outcome");
        refused(asked, Map.of(OUTCOME, ANSWERED, ANSWERS, nine), INVALID, "fields.answers");
        refused(asked, answered(entry(FREE, List.of(), "")), INVALID, FIRST + ".text");
        refused(asked, answered(entry(null, List.of(A), SAID)), MISSING, FIRST + ".question");
        refused(asked, Map.of(OUTCOME, ANSWERED, ANSWERS, List.of(MARK)), INVALID, FIRST);
        refused(asked, answered(Map.of(QUESTION, PICK_ONE, OPTIONS, A)), INVALID,
            FIRST + ".options");

        Map<String, Object> unknown = InstanceWire.refusal(answerOver(asked,
            answered(Map.of(QUESTION, PICK_ONE, MARK, SAID))));
        assertThat(unknown.get(InstanceWire.REASON)).isEqualTo("ARGUMENT_UNKNOWN");
        assertThat(InstanceWire.data(unknown).get("accepts")).as("the members an entry takes")
            .isEqualTo(List.of(FIRST + ".question", FIRST + ".options", FIRST + ".text"));
        assertThat(unknown.toString()).doesNotContain(MARK);

        assertThat(DefinitionFixture.rowCounts()).as("no refusal wrote anything")
            .isEqualTo(before);
        assertStillAsked(asked);
    }

    // -----------------------------------------------------------------------
    // The rules of an answer against its bundle
    // -----------------------------------------------------------------------

    @Test
    void the_rules_of_the_selection_are_refused_typed_and_an_answer_that_keeps_them_is_taken() {
        Asked asked = asked(bundle());
        Map<String, Long> before = DefinitionFixture.rowCounts();

        refused(asked, answered(entry(PICK_ONE, List.of(), null), many()), INVALID,
            FIRST + ".options");
        refused(asked, answered(entry(PICK_ONE, List.of(A, B), null), many()), INVALID,
            FIRST + ".options");
        refused(asked, answered(entry(PICK_MANY, null, null)), MISSING, FIRST + ".options");
        refused(asked, answered(entry(PICK_MANY, List.of(), null)), INVALID, FIRST + ".options");
        refused(asked, answered(entry(FREE, List.of(A), SAID), many()), INVALID,
            FIRST + ".options");
        refused(asked, answered(entry(FREE, null, null), many()), MISSING, FIRST + ".text");
        refused(asked, answered(entry(PICK_MANY, List.of(C, C), null)), INVALID,
            FIRST + ".options[1]");

        assertThat(DefinitionFixture.rowCounts()).as("no refusal wrote anything")
            .isEqualTo(before);
        assertTaken(asked(bundle()), answered(entry(PICK_ONE, List.of(A), SAID),
            entry(PICK_MANY, List.of(C, D), null), entry(FREE, List.of(), SAID)));
        assertTaken(asked(bundle()), answered(entry(FREE, null, SAID), many()));
    }

    @Test
    void the_rules_of_the_questions_are_refused_typed_and_an_answer_that_keeps_them_is_taken() {
        Asked asked = asked(bundle());
        Map<String, Long> before = DefinitionFixture.rowCounts();

        refused(asked, answered(many(), many()), INVALID, "fields.answers[1].question");
        refused(asked, answered(entry(MARK + "-asked-never", List.of(), SAID), many()), INVALID,
            FIRST + ".question");
        Response missing = refused(asked, answered(entry(PICK_ONE, List.of(A), null)), MISSING,
            "fields.answers");
        assertThat(InstanceWire.refusal(missing).get("message").toString())
            .as("the required question named by its place in the bundle")
            .contains("fields.questions[1]");
        refused(asked, Map.of(OUTCOME, ANSWERED), MISSING, "fields.answers");
        refused(asked, Map.of(OUTCOME, DECLINED, ANSWERS, List.of()), INVALID, "fields.answers");
        refused(asked, declinedWith(many()), INVALID, "fields.answers");

        assertThat(DefinitionFixture.rowCounts()).as("no refusal wrote anything")
            .isEqualTo(before);
        assertTaken(asked(bundle()), answered(many()));
        assertTaken(asked(bundle()), Map.of(OUTCOME, DECLINED));
        assertTaken(asked(List.of(AskCallsIT.with(AskCallsIT.none(FREE, MARK), "required",
            false))), Map.of(OUTCOME, ANSWERED, ANSWERS, List.of()));
    }

    @Test
    void an_option_or_a_text_the_question_does_not_offer_is_refused_as_unoffered() {
        Asked asked = asked(bundle());
        Map<String, Long> before = DefinitionFixture.rowCounts();

        refused(asked, answered(entry(PICK_ONE, List.of(C), null), many()), UNOFFERED,
            FIRST + ".options[0]");
        refused(asked, answered(entry(PICK_ONE, List.of(LABEL_A), null), many()), UNOFFERED,
            FIRST + ".options[0]");
        refused(asked, answered(entry(PICK_MANY, List.of(C), SAID)), UNOFFERED, FIRST + ".text");

        assertThat(DefinitionFixture.rowCounts()).as("no refusal wrote anything")
            .isEqualTo(before);
        assertTaken(asked, answered(entry(PICK_ONE, List.of(A), SAID), many()));
    }

    // -----------------------------------------------------------------------
    // The state before the answer, and the next round
    // -----------------------------------------------------------------------

    @Test
    void a_faulty_answer_on_a_task_in_another_state_is_refused_by_the_state() {
        String task = sent("answer-state");
        Map<String, Object> claimed = claimed(task);
        Map<String, Long> before = DefinitionFixture.rowCounts();
        InstanceWire.as(identity, InstanceWire.CONSOLE);

        Map<String, Object> refusal = InstanceWire.refusal(InstanceWire.mcp(ANSWER, Map.of(
            InstanceWire.ADDRESS, task, InstanceWire.TOKEN, InstanceWire.token(claimed),
            InstanceWire.FIELDS, answered(entry(MARK + "-asked-never", List.of(), SAID)))));

        assertThat(refusal.get(InstanceWire.REASON)).as("the state decides before the answer")
            .isEqualTo(InstanceWire.TRANSITION_REFUSED);
        assertThat(InstanceWire.data(refusal).get(InstanceWire.STATE)).isEqualTo(ACTIVE);
        assertThat(refusal.toString()).doesNotContain(MARK);
        assertThat(DefinitionFixture.rowCounts()).isEqualTo(before);
    }

    @Test
    void the_second_round_answers_the_youngest_bundle_alone() {
        Asked first = asked(List.of(AskCallsIT.none(MARK + "-first", MARK)));
        Map<String, Object> firstRound = taken(first,
            answered(entry(MARK + "-first", null, SAID)));
        InstanceWire.as(identity, InstanceWire.EXECUTOR);
        Map<String, Object> again = InstanceWire.answer(InstanceWire.mcp("dispatch_ask",
            Map.of(InstanceWire.ADDRESS, first.task(), RECEIPT, first.receipt(),
                InstanceWire.TOKEN, InstanceWire.token(firstRound), InstanceWire.FIELDS,
                Map.of("questions", List.of(AskCallsIT.none(MARK + "-second", MARK))))));
        Asked second = new Asked(first.task(), first.receipt(), InstanceWire.token(again));

        refused(second, answered(entry(MARK + "-first", null, SAID)), INVALID,
            FIRST + ".question");
        assertTaken(second, answered(entry(MARK + "-second", null, SAID)));
    }

    // -----------------------------------------------------------------------
    // What the log keeps
    // -----------------------------------------------------------------------

    @Test
    void no_log_line_carries_a_text_a_label_an_identifier_a_title_or_a_role() {
        List<LogRecord> lines = LogLines.of(PlatformLog.class, () -> {
            InstanceWire.as(identity, InstanceWire.CONSOLE, InstanceWire.EXECUTOR);
            Map<String, Object> draft = InstanceWire.answer(InstanceWire.mcp(TaskWire.CREATE,
                TaskWire.create(planted.selector(), instance,
                    Map.of("title", TITLE, "apparatus", ROLE))));
            String task = String.valueOf(InstanceWire.answer(InstanceWire.mcp(TaskWire.SEND,
                TaskWire.on(draft, Map.of()))).get(InstanceWire.ADDRESS));
            Map<String, Object> claimed = InstanceWire.answer(InstanceWire.mcp("dispatch_claim",
                Map.of(InstanceWire.ADDRESS, task)));
            Map<String, Object> asked = InstanceWire.answer(InstanceWire.mcp("dispatch_ask",
                Map.of(InstanceWire.ADDRESS, task, RECEIPT, claimed.get(RECEIPT),
                    InstanceWire.TOKEN, InstanceWire.token(claimed), InstanceWire.FIELDS,
                    Map.of("questions", bundle()))));
            Asked open = new Asked(task, String.valueOf(claimed.get(RECEIPT)),
                InstanceWire.token(asked));
            InstanceWire.refusal(answerOver(open, answered(entry(PICK_ONE, List.of(LABEL_A),
                SAID), many())));
            InstanceWire.answer(answerOver(open, answered(entry(PICK_ONE, List.of(A), SAID),
                many())));
        });

        assertThat(lines).extracting(LogLines::text)
            .as("RED STATE, observed: the capture sees the lines of the writes, one per call, "
                + "so its emptiness below is no capture that saw nothing")
            .filteredOn(line -> line.startsWith("written: "))
            .hasSize(5);
        assertThat(lines).extracting(LogLines::text)
            .as("no line carries a text, a label, an identifier, a title or a role")
            .noneMatch(line -> line.contains(MARK) || line.contains(TITLE)
                || line.contains(ROLE));
        assertThat(given().get("/q/metrics").statusCode())
            .as("the service keeps no metric, so no metric can carry any of them")
            .isEqualTo(404);
    }

    // -----------------------------------------------------------------------

    /** A task asked a bundle by its holder: its address, the holder's receipt, its token. */
    private record Asked(String task, String receipt, String token) {
    }

    /**
     * The bundle the rules are held to: one of two options with free text
     * allowed, optional; many of three without free text, required; and one
     * answered in free text alone, optional. Every identifier, label and text
     * carries the marker.
     */
    private static List<Map<String, Object>> bundle() {
        return List.of(
            AskCallsIT.with(AskCallsIT.choice(PICK_ONE, "one", List.of(
                AskCallsIT.option(A, LABEL_A), AskCallsIT.option(B, MARK + "-label-b"))),
                "free_text", "allowed"),
            AskCallsIT.with(AskCallsIT.choice(PICK_MANY, "many", List.of(
                AskCallsIT.option(C, MARK + "-label-c"), AskCallsIT.option(D, MARK + "-label-d"),
                AskCallsIT.option(MARK + "-e", MARK + "-label-e"))), "required", true),
            AskCallsIT.with(AskCallsIT.none(FREE, MARK), "required", false));
    }

    /** A task created and sent by the console, claimed by the executor and asked the bundle. */
    private Asked asked(List<Map<String, Object>> bundle) {
        String task = sent("answered");
        Map<String, Object> claimed = claimed(task);
        Map<String, Object> asked = InstanceWire.answer(InstanceWire.mcp("dispatch_ask",
            Map.of(InstanceWire.ADDRESS, task, RECEIPT, claimed.get(RECEIPT),
                InstanceWire.TOKEN, InstanceWire.token(claimed), InstanceWire.FIELDS,
                Map.of("questions", bundle))));
        return new Asked(task, String.valueOf(claimed.get(RECEIPT)), InstanceWire.token(asked));
    }

    /** A task created and sent by the console; answers its address. */
    private String sent(String title) {
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        Map<String, Object> draft = InstanceWire.answer(InstanceWire.mcp(TaskWire.CREATE,
            TaskWire.create(planted.selector(), instance, Map.of("title", title))));
        return String.valueOf(InstanceWire.answer(InstanceWire.mcp(TaskWire.SEND,
            TaskWire.on(draft, Map.of()))).get(InstanceWire.ADDRESS));
    }

    /** The task claimed by the executor; answers the claim's answer. */
    private Map<String, Object> claimed(String task) {
        InstanceWire.as(identity, InstanceWire.EXECUTOR);
        return InstanceWire.answer(InstanceWire.mcp("dispatch_claim",
            Map.of(InstanceWire.ADDRESS, task)));
    }

    /** An answer over MCP by the console. */
    private Response answerOver(Asked asked, Map<String, Object> fields) {
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        return InstanceWire.mcp(ANSWER, Map.of(InstanceWire.ADDRESS, asked.task(),
            InstanceWire.TOKEN, asked.token(), InstanceWire.FIELDS, fields));
    }

    /**
     * An answer refused with a code, naming one offender, repeating no value
     * it sent -- in its message and its data alike -- and leaving the task on
     * hold for its question.
     */
    private Response refused(Asked asked, Map<String, Object> fields, String code,
                             String offender) {
        Response answer = answerOver(asked, fields);
        Map<String, Object> refusal = InstanceWire.refusal(answer);
        assertThat(refusal.get(InstanceWire.REASON)).as(offender).isEqualTo(code);
        assertThat(InstanceWire.data(refusal).get(OFFENDERS)).as(offender)
            .isEqualTo(List.of(offender));
        assertThat(answer.asString()).as("%s repeats no value", offender)
            .doesNotContain(MARK).doesNotContain(asked.receipt());
        return answer;
    }

    /** An answer taken: the task is active again, back with its holder. */
    private Map<String, Object> taken(Asked asked, Map<String, Object> fields) {
        Map<String, Object> answer = InstanceWire.answer(answerOver(asked, fields));
        assertThat(fieldsOf(answer)).as("taken: %s", fields)
            .containsEntry(InstanceWire.STATE, ACTIVE);
        return answer;
    }

    private void assertTaken(Asked asked, Map<String, Object> fields) {
        taken(asked, fields);
    }

    private static void assertStillAsked(Asked asked) {
        assertThat(InstanceWire.rows("SELECT state, hold_reason FROM dispatch.task WHERE id = ?",
                TaskWire.taskId(asked.task())))
            .as("RED STATE, observed: the task waits on its question, where an answer in its "
                + "form and its rules is taken (below)")
            .containsExactly(Map.of(InstanceWire.STATE, "on_hold", "hold_reason", "question"));
    }

    private static Response make(Asked asked, Map<String, Object> arguments, boolean rest) {
        if (rest) {
            return given().contentType(ContentType.JSON)
                .header("If-Match", "\"" + asked.token() + "\"")
                .body(arguments).post(InstanceWire.path(asked.task()) + ":answer");
        }
        Map<String, Object> withAddress = new LinkedHashMap<>(arguments);
        withAddress.put(InstanceWire.ADDRESS, asked.task());
        withAddress.put(InstanceWire.TOKEN, asked.token());
        return InstanceWire.mcp(ANSWER, withAddress);
    }

    private static String reasonOf(Response refused, boolean rest) {
        if (rest) {
            assertThat(refused.statusCode()).isEqualTo(403);
            return refused.jsonPath().getString(InstanceWire.REASON);
        }
        return String.valueOf(InstanceWire.refusal(refused).get(InstanceWire.REASON));
    }

    /** The arguments of a call carrying these fields. */
    private static Map<String, Object> fields(Map<String, Object> fields) {
        return Map.of(InstanceWire.FIELDS, fields);
    }

    /** An answered bundle with its entries. */
    @SafeVarargs
    private static Map<String, Object> answered(Map<String, Object>... entries) {
        return Map.of(OUTCOME, ANSWERED, ANSWERS, List.of(entries));
    }

    /** A declined bundle that carries entries all the same. */
    private static Map<String, Object> declinedWith(Map<String, Object> entry) {
        return Map.of(OUTCOME, DECLINED, ANSWERS, List.of(entry));
    }

    /** The entry that answers the required question of {@link #bundle}. */
    private static Map<String, Object> many() {
        return entry(PICK_MANY, List.of(C), null);
    }

    /** One entry; a part given as null is left out. */
    private static Map<String, Object> entry(@Nullable String question,
                                             @Nullable List<String> options,
                                             @Nullable String text) {
        Map<String, Object> entry = new LinkedHashMap<>();
        if (question != null) {
            entry.put(QUESTION, question);
        }
        if (options != null) {
            entry.put(OPTIONS, options);
        }
        if (text != null) {
            entry.put(TEXT, text);
        }
        return entry;
    }

    @SuppressWarnings("unchecked")
    private static List<String> calls(Map<String, Object> carrier) {
        return ((List<Map<String, Object>>) carrier.get(InstanceWire.NEXT)).stream()
            .map(step -> String.valueOf(step.get("call"))).toList();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> member(Map<String, Object> schema, String name) {
        return (Map<String, Object>) ((Map<String, Object>) schema.get("properties")).get(name);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> fieldsOf(Map<String, Object> answer) {
        return (Map<String, Object>) answer.get(InstanceWire.FIELDS);
    }
}
