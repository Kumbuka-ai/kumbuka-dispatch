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
 * {@code ask} on the verb surface (REA-0010 D25, D34, D35): who may make it on
 * each surface, what the tool list and the declaration say of its bundle, every
 * bound of a bundle refused just beyond it and taken exactly at it, and what
 * the log keeps of it.
 *
 * <p>Every expectation is written here from the order and from D25, D34 and
 * D35: the executor's realm role holds {@code dispatch.task.execute} and the
 * console's does not; the calls are the nineteen of T2 to T6, {@code ask}, and
 * since T8 {@code answer}; a bundle has one to eight questions, a question with a selection two
 * to twelve options, a text 1 to 2,000 and a label 1 to 200 characters counted
 * in code points, an identifier the form {@code [A-Za-z0-9][A-Za-z0-9._-]{0,63}};
 * and no refusal and no log line carries a value the caller sent (DEC-0042,
 * DEC-0051, D23).
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class AskCallsIT {

    private static final String ASK = "dispatch_ask";
    private static final String RECEIPT = "receipt";
    private static final String QUESTIONS = "questions";
    private static final String OFFENDERS = "offenders";
    private static final String INVALID = "ARGUMENT_INVALID";
    private static final String MISSING = "ARGUMENT_MISSING";
    private static final String FIRST = "fields.questions[0]";
    private static final String GRIN = new String(Character.toChars(0x1F600));

    /** A marker every value of a refused bundle carries, which no refusal may repeat. */
    private static final String MARK = "zz-mark-6117";

    private static final String TITLE = "zz-title-6117";
    private static final String ROLE = "zz-role-6117";

    @Inject TestIdentityAssociation identity;

    private TaskWire.Planted planted;
    private String instance;

    @BeforeEach
    void stage() {
        PlatformFixture.grantDirectoryAccess();
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        planted = TaskWire.plant("ask-calls", "review");
        instance = TaskWire.started(planted.selector());
    }

    // -----------------------------------------------------------------------
    // Who may
    // -----------------------------------------------------------------------

    @Test
    void the_executor_asks_on_both_surfaces_and_the_console_is_refused() {
        for (boolean rest : List.of(false, true)) {
            String task = sent("asked");
            Map<String, Object> claimed = claimed(task);
            Map<String, Object> arguments = Map.of(RECEIPT, claimed.get(RECEIPT),
                InstanceWire.FIELDS, Map.of(QUESTIONS, List.of(none("q1", "What now?"))));

            InstanceWire.as(identity, InstanceWire.CONSOLE);
            Response refused = make(task, arguments, InstanceWire.token(claimed), rest);
            if (rest) {
                assertThat(refused.statusCode()).isEqualTo(403);
                assertThat(refused.jsonPath().getString(InstanceWire.REASON))
                    .isEqualTo("ROLE_INSUFFICIENT");
            } else {
                assertThat(InstanceWire.refusal(refused).get(InstanceWire.REASON))
                    .isEqualTo("ROLE_INSUFFICIENT");
            }

            InstanceWire.as(identity, InstanceWire.EXECUTOR);
            Response answered = make(task, arguments, InstanceWire.token(claimed), rest);
            Map<String, Object> fields;
            if (rest) {
                assertThat(answered.statusCode()).as(answered.asString()).isEqualTo(200);
                assertThat(answered.header("ETag"))
                    .contains(answered.jsonPath().getString(InstanceWire.TOKEN));
                fields = InstanceWire.object(answered, InstanceWire.FIELDS);
            } else {
                fields = fields(InstanceWire.answer(answered));
            }
            assertThat(fields).containsEntry(InstanceWire.STATE, "on_hold")
                .containsEntry("hold_reason", "question");
        }
    }

    // -----------------------------------------------------------------------
    // What the surface offers
    // -----------------------------------------------------------------------

    @Test
    @SuppressWarnings("unchecked")
    void the_tool_schema_of_ask_projects_its_questions_as_a_closed_object() {
        List<String> tools = InstanceWire.rpc("tools/list", Map.of()).jsonPath()
            .getList("result.tools.name", String.class);
        assertThat(tools).as("thirty-nine tools since define and activate of REA-0026, ask "
                + "before answer")
            .hasSize(39).containsSubsequence(ASK, "dispatch_answer");

        Map<String, Object> schema = InstanceWire.object(InstanceWire.rpc("tools/list",
            Map.of()), "result.tools.find { it.name == 'dispatch_ask' }.inputSchema");
        assertThat((List<String>) schema.get("required"))
            .contains("address", RECEIPT, InstanceWire.FIELDS);
        Map<String, Object> fields = member(schema, InstanceWire.FIELDS);
        assertThat(member(fields, "human_required")).containsEntry("type", "boolean");
        Map<String, Object> questions = member(fields, QUESTIONS);
        assertThat(questions).containsEntry("type", "array");
        Map<String, Object> question = (Map<String, Object>) questions.get("items");
        assertThat(question).as("a closed object").containsEntry("type", "object")
            .containsEntry("additionalProperties", false);
        assertThat(((Map<String, Object>) question.get("properties")).keySet())
            .containsExactly("id", "text", "selection", "required", "options", "free_text");
        assertThat((List<String>) question.get("required"))
            .containsExactly("id", "text", "selection", "required");
        assertThat((List<String>) member(question, "selection").get("enum"))
            .containsExactly("none", "one", "many");
        assertThat((List<String>) member(question, "free_text").get("enum"))
            .containsExactly("allowed", "not_allowed");
        Map<String, Object> options = member(question, "options");
        assertThat(options).containsEntry("minItems", 2);
        Map<String, Object> option = (Map<String, Object>) options.get("items");
        assertThat(option).containsEntry("additionalProperties", false);
        assertThat((List<String>) option.get("required")).containsExactly("id", "label");
    }

    @Test
    @SuppressWarnings("unchecked")
    void the_declaration_of_ask_names_its_members_values_and_bounds_and_the_nineteen_no_items() {
        Response declaration = given().get("/api/declaration");
        List<Map<String, Object>> calls = declaration.jsonPath().getList("calls");
        assertThat(calls).as("thirty-nine calls since define and activate of REA-0026")
            .hasSize(39);
        Map<String, Object> ask = calls.get(19);
        assertThat(ask).containsEntry("identity", ASK).containsEntry("rest_name", "ask")
            .containsEntry("effect_class", "ITEM_TRANSITION");
        Map<String, Object> questions = ((List<Map<String, Object>>) ask.get("arguments"))
            .stream().filter(a -> QUESTIONS.equals(a.get("name"))).findFirst().orElseThrow();
        List<Map<String, Object>> members = (List<Map<String, Object>>) questions.get("items");
        assertThat(members).extracting(m -> m.get("name"))
            .containsExactly("id", "text", "selection", "required", "options", "free_text");
        Map<String, Object> options = members.get(4);
        assertThat(options).containsEntry("min_items", 2);
        assertThat((List<Map<String, Object>>) options.get("items")).extracting(m -> m.get("name"))
            .containsExactly("id", "label");
        assertThat(members.get(2).get("values")).isEqualTo(List.of("none", "one", "many"));
        assertThat(members.get(5).get("values")).isEqualTo(List.of("allowed", "not_allowed"));

        String described = declaration.jsonPath().getString(
            "calls.find { it.identity == 'dispatch_ask' }");
        for (String bound : List.of("1 to 8", "2 to 12", "1 to 2000", "1 to 200", "1 to 64")) {
            assertThat(described).as("the bound %s stands in a description", bound)
                .contains(bound);
        }

        for (Map<String, Object> call : calls.subList(0, 19)) {
            for (Map<String, Object> argument
                    : (List<Map<String, Object>>) call.get("arguments")) {
                assertThat(List.of("name", "type", "required", "placement", "default",
                        "description", "item_pattern", "values", "value_descriptions"))
                    .as("%s %s declares the members it had before", call.get("identity"),
                        argument.get("name"))
                    .containsAll(argument.keySet());
            }
        }
    }

    // -----------------------------------------------------------------------
    // The bounds of a bundle
    // -----------------------------------------------------------------------

    @Test
    void every_bound_is_refused_just_beyond_it_typed_with_its_path_and_without_the_value() {
        String task = sent("bounds");
        Map<String, Object> claimed = claimed(task);
        String receipt = String.valueOf(claimed.get(RECEIPT));
        String token = InstanceWire.token(claimed);
        Map<String, Long> before = DefinitionFixture.rowCounts();

        List<Map<String, Object>> nine = new ArrayList<>();
        for (int i = 0; i < 9; i++) {
            nine.add(none("q" + i, MARK));
        }
        refused(task, receipt, token, List.of(), INVALID, "fields.questions");
        refused(task, receipt, token, nine, INVALID, "fields.questions");
        refused(task, receipt, token, List.of(choice("q", "one", options(1))), INVALID,
            FIRST + ".options");
        refused(task, receipt, token, List.of(choice("q", "many", options(13))), INVALID,
            FIRST + ".options");
        refused(task, receipt, token, List.of(none("q", GRIN + MARK + "a".repeat(1988))),
            INVALID, FIRST + ".text");
        refused(task, receipt, token, List.of(none("q", "")), INVALID, FIRST + ".text");
        refused(task, receipt, token, List.of(choice("q", "one", List.of(
                option("a", MARK + "x".repeat(189)), option("b", "b")))),
            INVALID, FIRST + ".options[0].label");
        refused(task, receipt, token, List.of(choice("q", "one", List.of(option("a", ""),
            option("b", "b")))), INVALID, FIRST + ".options[0].label");
        refused(task, receipt, token, List.of(none("q", MARK), none("q", MARK)), INVALID,
            "fields.questions[1].id");
        refused(task, receipt, token, List.of(choice("q", "one", List.of(option("a", "x"),
            option("a", "y")))), INVALID, FIRST + ".options[1].id");
        refused(task, receipt, token, List.of(choice("q", "one", List.of(option("a", MARK),
            option("b", MARK)))), INVALID, FIRST + ".options[1].label");
        for (String id : List.of("-a", "", "a".repeat(65))) {
            refused(task, receipt, token, List.of(none(id, MARK)), INVALID, FIRST + ".id");
        }
        refused(task, receipt, token, List.of(with(none("q", MARK), "selection", "two")),
            INVALID, FIRST + ".selection");
        refused(task, receipt, token, List.of(with(none("q", MARK), "options", options(2))),
            INVALID, FIRST + ".options");
        refused(task, receipt, token, List.of(with(none("q", MARK), "free_text", "not_allowed")),
            INVALID, FIRST + ".free_text");
        refused(task, receipt, token, List.of(without(choice("q", "one", options(2)),
            "free_text")), MISSING, FIRST + ".free_text");
        refused(task, receipt, token, List.of(without(choice("q", "one", options(2)),
            "required")), MISSING, FIRST + ".required");

        Map<String, Object> unknown = InstanceWire.refusal(InstanceWire.mcp(ASK, Map.of(
            InstanceWire.ADDRESS, task, RECEIPT, receipt, InstanceWire.TOKEN, token,
            InstanceWire.FIELDS, Map.of(QUESTIONS, List.of(with(none("q", "t"), MARK, "x"))))));
        assertThat(unknown.get(InstanceWire.REASON)).isEqualTo("ARGUMENT_UNKNOWN");
        assertThat(InstanceWire.data(unknown).get("accepts")).as("the members a question takes")
            .isEqualTo(List.of(FIRST + ".id", FIRST + ".text", FIRST + ".selection",
                FIRST + ".required", FIRST + ".options", FIRST + ".free_text"));
        assertThat(unknown.toString()).doesNotContain(MARK);

        Map<String, Object> noReceipt = InstanceWire.refusal(InstanceWire.mcp(ASK, Map.of(
            InstanceWire.ADDRESS, task, InstanceWire.TOKEN, token,
            InstanceWire.FIELDS, Map.of(QUESTIONS, List.of(none("q", "t"))))));
        assertThat(noReceipt.get(InstanceWire.REASON)).isEqualTo(MISSING);
        assertThat(InstanceWire.data(noReceipt).get(OFFENDERS)).isEqualTo(List.of(RECEIPT));

        Response overRest = given().contentType(ContentType.JSON)
            .header("If-Match", "\"" + token + "\"")
            .body(Map.of(RECEIPT, receipt, InstanceWire.FIELDS, Map.of(QUESTIONS, List.of())))
            .post(InstanceWire.path(task) + ":ask");
        assertThat(overRest.statusCode()).as("the same refusal on REST").isEqualTo(400);
        assertThat(overRest.jsonPath().getList("data.offenders"))
            .isEqualTo(List.of("fields.questions"));

        assertThat(DefinitionFixture.rowCounts()).as("no refusal wrote anything")
            .isEqualTo(before);
        assertThat(InstanceWire.rows("SELECT state FROM dispatch.task WHERE id = ?",
                TaskWire.taskId(task)))
            .as("RED STATE, observed: the task stays active, where a bundle in its form is "
                + "taken (below)").containsExactly(Map.of(InstanceWire.STATE, "active"));
    }

    @Test
    void a_bundle_exactly_at_every_bound_is_taken() {
        String one = sent("at-the-bounds-one");
        Map<String, Object> claimedOne = claimed(one);
        assertThat(fields(InstanceWire.answer(InstanceWire.mcp(ASK, Map.of(
                InstanceWire.ADDRESS, one, RECEIPT, claimedOne.get(RECEIPT),
                InstanceWire.TOKEN, InstanceWire.token(claimedOne), InstanceWire.FIELDS,
                Map.of(QUESTIONS, List.of(none("q", "t"))))))))
            .as("one question").containsEntry(InstanceWire.STATE, "on_hold");

        String eight = sent("at-the-bounds-eight");
        Map<String, Object> claimedEight = claimed(eight);
        String longest = GRIN + "a".repeat(1999);
        assertThat(longest.length()).as("RED STATE, observed: counted in UTF-16 units, the "
            + "text at its bound would be over it").isEqualTo(2001);
        List<Map<String, Object>> bundle = new ArrayList<>();
        bundle.add(none("a".repeat(64), longest));
        bundle.add(choice("two", "one", options(2)));
        bundle.add(choice("twelve", "many", options(12)));
        bundle.add(choice("label", "one", List.of(option("a", "l".repeat(200)),
            option("b", GRIN.repeat(200)))));
        bundle.add(with(none("free", "t"), "free_text", "allowed"));
        for (int i = 0; bundle.size() < 8; i++) {
            bundle.add(none("rest." + i, "t"));
        }
        Map<String, Object> asked = fields(InstanceWire.answer(InstanceWire.mcp(ASK, Map.of(
            InstanceWire.ADDRESS, eight, RECEIPT, claimedEight.get(RECEIPT),
            InstanceWire.TOKEN, InstanceWire.token(claimedEight), InstanceWire.FIELDS,
            Map.of(QUESTIONS, bundle, "human_required", true)))));
        assertThat(asked).containsEntry(InstanceWire.STATE, "on_hold");
        assertThat(InstanceWire.single("SELECT count(*) FROM dispatch.elicitation_question q "
                + "JOIN dispatch.act a ON a.id = q.ask_act_id WHERE a.task_id = ?",
                TaskWire.taskId(eight))).as("eight questions").isEqualTo(8);
        assertThat(InstanceWire.single("SELECT count(*) FROM dispatch.elicitation_option o "
                + "JOIN dispatch.elicitation_question q ON q.id = o.question_id "
                + "JOIN dispatch.act a ON a.id = q.ask_act_id WHERE a.task_id = ?",
                TaskWire.taskId(eight))).as("two, twelve and two options").isEqualTo(16);
    }

    // -----------------------------------------------------------------------
    // What the log keeps
    // -----------------------------------------------------------------------

    @Test
    void no_log_line_carries_a_receipt_a_question_text_a_label_an_identifier_a_title_or_a_role() {
        List<String> receipts = new ArrayList<>();
        List<LogRecord> lines = LogLines.of(PlatformLog.class, () -> {
            InstanceWire.as(identity, InstanceWire.CONSOLE, InstanceWire.EXECUTOR);
            Map<String, Object> draft = InstanceWire.answer(InstanceWire.mcp(TaskWire.CREATE,
                TaskWire.create(planted.selector(), instance,
                    Map.of("title", TITLE, "apparatus", ROLE))));
            String task = String.valueOf(InstanceWire.answer(InstanceWire.mcp(TaskWire.SEND,
                TaskWire.on(draft, Map.of()))).get(InstanceWire.ADDRESS));
            Map<String, Object> claimed = InstanceWire.answer(InstanceWire.mcp("dispatch_claim",
                Map.of(InstanceWire.ADDRESS, task)));
            receipts.add(String.valueOf(claimed.get(RECEIPT)));
            InstanceWire.refusal(InstanceWire.mcp(ASK, Map.of(InstanceWire.ADDRESS, task,
                RECEIPT, receipts.get(0), InstanceWire.TOKEN, InstanceWire.token(claimed),
                InstanceWire.FIELDS, Map.of(QUESTIONS, List.of(choice(MARK + "-q", "one",
                    List.of(option(MARK + "-o", MARK + "-label"),
                        option(MARK + "-p", MARK + "-label"))))))));
            InstanceWire.answer(InstanceWire.mcp(ASK, Map.of(InstanceWire.ADDRESS, task,
                RECEIPT, receipts.get(0), InstanceWire.TOKEN, InstanceWire.token(claimed),
                InstanceWire.FIELDS, Map.of(QUESTIONS, List.of(choice(MARK + "-q", "one",
                    List.of(option(MARK + "-o", MARK + "-label"),
                        option(MARK + "-p", MARK + "-other")))), "human_required", true))));
        });

        assertThat(lines).extracting(LogLines::text)
            .as("RED STATE, observed: the capture sees the lines of the writes, one per call, "
                + "so its emptiness below is no capture that saw nothing")
            .filteredOn(line -> line.startsWith("written: "))
            .hasSize(4);
        assertThat(lines).extracting(LogLines::text)
            .as("no line carries a receipt, a text, a label, an identifier, a title or a role")
            .noneMatch(line -> line.contains(receipts.get(0)) || line.contains(MARK)
                || line.contains("Which") || line.contains(TITLE) || line.contains(ROLE));
        assertThat(given().get("/q/metrics").statusCode())
            .as("the service keeps no metric, so no metric can carry any of them")
            .isEqualTo(404);
    }

    // -----------------------------------------------------------------------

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

    /** An ask over MCP refused with a code, naming one offender and repeating no value. */
    private static void refused(String task, String receipt, String token,
                                List<Map<String, Object>> questions, String code,
                                String offender) {
        Response answer = InstanceWire.mcp(ASK, Map.of(InstanceWire.ADDRESS, task,
            RECEIPT, receipt, InstanceWire.TOKEN, token,
            InstanceWire.FIELDS, Map.of(QUESTIONS, questions)));
        Map<String, Object> refusal = InstanceWire.refusal(answer);
        assertThat(refusal.get(InstanceWire.REASON)).as(offender).isEqualTo(code);
        assertThat(InstanceWire.data(refusal).get(OFFENDERS)).as(offender)
            .isEqualTo(List.of(offender));
        assertThat(answer.asString()).as("%s repeats no value", offender)
            .doesNotContain(MARK).doesNotContain(receipt);
    }

    private static Response make(String task, Map<String, Object> arguments, String token,
                                 boolean rest) {
        if (rest) {
            return given().contentType(ContentType.JSON).header("If-Match", "\"" + token + "\"")
                .body(arguments).post(InstanceWire.path(task) + ":ask");
        }
        Map<String, Object> withAddress = new LinkedHashMap<>(arguments);
        withAddress.put(InstanceWire.ADDRESS, task);
        withAddress.put(InstanceWire.TOKEN, token);
        return InstanceWire.mcp(ASK, withAddress);
    }

    /** A question answered in free text alone; {@code AnswerCallsIT} asks it too. */
    static Map<String, Object> none(String id, String text) {
        Map<String, Object> question = new LinkedHashMap<>();
        question.put("id", id);
        question.put("text", text);
        question.put("selection", "none");
        question.put("required", true);
        return question;
    }

    /** A question with a selection and its options, free text not allowed. */
    static Map<String, Object> choice(String id, String selection,
                                              List<Map<String, Object>> options) {
        Map<String, Object> question = new LinkedHashMap<>();
        question.put("id", id);
        question.put("text", "Which one?");
        question.put("selection", selection);
        question.put("required", false);
        question.put("options", options);
        question.put("free_text", "not_allowed");
        return question;
    }

    private static List<Map<String, Object>> options(int count) {
        List<Map<String, Object>> options = new ArrayList<>();
        for (int i = 1; i <= count; i++) {
            options.add(option("o" + i, "option " + i));
        }
        return options;
    }

    static Map<String, Object> option(String id, String label) {
        return Map.of("id", id, "label", label);
    }

    static Map<String, Object> with(Map<String, Object> question, String key,
                                            Object value) {
        Map<String, Object> changed = new LinkedHashMap<>(question);
        changed.put(key, value);
        return changed;
    }

    static Map<String, Object> without(Map<String, Object> question, String key) {
        Map<String, Object> changed = new LinkedHashMap<>(question);
        changed.remove(key);
        return changed;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> member(Map<String, Object> schema, String name) {
        return (Map<String, Object>) ((Map<String, Object>) schema.get("properties")).get(name);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> fields(Map<String, Object> answer) {
        return (Map<String, Object>) answer.get(InstanceWire.FIELDS);
    }
}
