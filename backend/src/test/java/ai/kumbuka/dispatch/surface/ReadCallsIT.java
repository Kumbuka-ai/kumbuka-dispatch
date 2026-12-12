/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import ai.kumbuka.dispatch.fixture.LogLines;
import ai.kumbuka.dispatch.platform.PlatformFixture;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestIdentityAssociation;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.LogRecord;
import java.util.regex.Pattern;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code read} on both surfaces, and what the five reads share (REA-0010 D39;
 * TAR-0004 2.9; C6.1, C6.5; DEC-0042, DEC-0051, D23): the head of a task in
 * each of its states and of an instance running and closed, member by member;
 * who may make each read; the read {@code next} names after a claim and on a
 * delivered task; what the tool list and the declaration name; how a read of
 * a form out of its place is refused; a scope the caller cannot see; and what
 * the log keeps.
 *
 * <p>Every expectation is written here from the order: the members of the
 * head and their values, the roles and the permissions of the interim mapping
 * of REA-0010, the thirty-seven calls, the sentence of the contract's section 4.
 * Every text, free field and reference the calls send carries the marker
 * {@code zz-}, and no answer of a read but {@code read_text}'s may carry one,
 * nor a uuid, a subject or a mark of self-acceptance.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class ReadCallsIT {

    private static final String MARK = "zz-";
    private static final String COMMISSION = "zz-commission-4711";
    private static final String CRITERION_ONE = "zz-criterion-one";
    private static final String CRITERION_TWO = "zz-criterion-two";
    private static final String QUESTION = "zz-question-text";
    private static final String ANSWER = "zz-answer-text";
    private static final String RETURNED = "zz-return-text";
    private static final String BASIS = "zz-basis-text";
    private static final String EVIDENCE = "zz-evidence-text";
    private static final String FREE = "zz-free-value";
    private static final String INPUT = "zz-input-text";
    private static final String TRIGGER = "zz-trigger";
    private static final String ITEM = "zz-item";
    private static final String REFERENCE = "zz-reference";
    private static final String TITLE = "the head of a task";
    private static final String ROLE = "code";
    private static final String HOLDER = "holder";
    private static final String STATE = "state";
    private static final String RECEIPT = "receipt";
    private static final String PART = "part";
    private static final String DISPATCH = "dispatch";
    private static final String TEXTS = "texts";
    private static final String TYPE = "type";
    private static final String OFFENDERS = "offenders";
    private static final String NOBODY = "nobody";
    private static final String LEASE_END = "lease_expires_at";
    private static final String CLAIM = "dispatch_claim";
    private static final String NOT_FOUND = "NOT_FOUND";
    private static final String INVALID = "ARGUMENT_INVALID";
    private static final String ROLE_INSUFFICIENT = "ROLE_INSUFFICIENT";
    private static final Pattern UUID_SHAPE = Pattern.compile(
        "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");

    /** The subjects of the probing identities, which no answer may name. */
    private static final List<String> SUBJECTS = List.of(SurfaceFixture.CONSOLE,
        SurfaceFixture.EXECUTOR, SurfaceFixture.OTHER_EXECUTOR, SurfaceFixture.BOTH);

    /**
     * The thirty-nine calls, in their order: the twenty-nine of T10, the six of T11, the
     * two of T14, then define and activate of REA-0026 (D28).
     */
    private static final List<String> TOOLS = List.of("dispatch_read_definition",
        "dispatch_start", "dispatch_conclude", "dispatch_instance_withdraw",
        "dispatch_reference_attach", "dispatch_reference_detach", "dispatch_create",
        "dispatch_update", "dispatch_delete", "dispatch_send", CLAIM, "dispatch_renew",
        "dispatch_release", "dispatch_defer", "dispatch_hold", "dispatch_resume", "dispatch_fail",
        "dispatch_reject", "dispatch_withdraw", "dispatch_ask", "dispatch_answer",
        "dispatch_deliver", "dispatch_rework", "dispatch_accept", ReadWire.READ,
        ReadWire.READ_TEXT, ReadWire.READ_OWN_TEXT, ReadWire.READ_FREE_FIELDS,
        ReadWire.READ_TRACE, "dispatch_query", "dispatch_annotate", "dispatch_relate",
        "dispatch_unrelate", "dispatch_tag_attach", "dispatch_tag_detach",
        "dispatch_appendix_attach", "dispatch_read_appendices", "dispatch_define",
        "dispatch_activate");

    /** The sentence of the first step after a claim, the contract's section 4 word for word. */
    private static final String READ_THE_COMMISSION = "Reads the commission: the task's text, "
        + "the work this claim takes on. Call it next, before you start the work.";

    @Inject TestIdentityAssociation identity;

    private String selector;
    private String instance;

    @BeforeEach
    void stage() {
        PlatformFixture.grantDirectoryAccess();
        ReadWire.stage();
        SurfaceFixture.asConsole(identity);
        selector = ReadWire.plant("read-calls");
        instance = String.valueOf(ReadWire.started(selector, Map.of("title", "an instance"))
            .get(InstanceWire.ADDRESS));
    }

    // -----------------------------------------------------------------------
    // The head of a task, state by state
    // -----------------------------------------------------------------------

    @Test
    void read_answers_a_draft_and_an_open_task_with_their_control_and_their_texts_by_type() {
        Map<String, Object> draft = ReadWire.drafted(selector, instance, drafting());
        String task = String.valueOf(draft.get(InstanceWire.ADDRESS));

        Map<String, Object> drafted = read(task);
        assertThat(ReadWire.fields(drafted)).containsEntry(STATE, "draft")
            .containsEntry("title", TITLE).containsEntry("apparatus", ROLE)
            .containsEntry("activity", "review").containsEntry(HOLDER, NOBODY)
            .containsEntry("lapse_count", 0).containsEntry("parked", false)
            .containsEntry("criteria", List.of("c1", "c2"))
            .doesNotContainKeys("bundle", "delivery", LEASE_END, "resolution");
        assertThat(ReadWire.fields(drafted).get(TEXTS)).as("its texts by type, never their content")
            .isEqualTo(List.of(Map.of(TYPE, DISPATCH), Map.of(TYPE, "criterion"),
                Map.of(TYPE, "criterion")));
        assertThat(drafted.get(InstanceWire.TOKEN)).as("a draft answers the token of its change")
            .isEqualTo(draft.get(InstanceWire.TOKEN));
        assertThat(ReadWire.steps(drafted)).containsExactly("dispatch_update", "dispatch_delete",
            "dispatch_send");

        Map<String, Object> open = read(String.valueOf(ReadWire.on(TaskWire.SEND, draft,
            Map.of()).get(InstanceWire.ADDRESS)));
        assertThat(ReadWire.fields(open)).containsEntry(STATE, "open")
            .containsEntry(HOLDER, NOBODY).containsEntry("criteria", List.of("c1", "c2"));
        assertThat(ReadWire.fields(open).get(TEXTS)).isEqualTo(List.of(Map.of(TYPE, DISPATCH),
            Map.of(TYPE, "criterion"), Map.of(TYPE, "criterion")));
    }

    @Test
    void read_answers_an_active_task_to_its_holder_and_to_another_and_a_task_on_hold() {
        String task = sentTask();
        SurfaceFixture.asExecutor(identity);
        Map<String, Object> claimed = InstanceWire.answer(InstanceWire.mcp(CLAIM,
            Map.of(InstanceWire.ADDRESS, task)));

        assertThat(ReadWire.fields(read(task))).as("the holder").containsEntry(HOLDER, "self")
            .containsEntry(STATE, "active").containsKey(LEASE_END);
        SurfaceFixture.asOtherExecutor(identity);
        assertThat(ReadWire.fields(read(task))).as("another executor")
            .containsEntry(HOLDER, "other").doesNotContainKey(LEASE_END);
        SurfaceFixture.asConsole(identity);
        assertThat(ReadWire.fields(read(task))).as("the console")
            .containsEntry(HOLDER, "other").doesNotContainKey(LEASE_END);

        SurfaceFixture.asExecutor(identity);
        Map<String, Object> asked = ReadWire.on("dispatch_ask", claimed, Map.of(RECEIPT,
            claimed.get(RECEIPT), InstanceWire.FIELDS, Map.of("human_required", true,
                "questions", bundle())));
        SurfaceFixture.asConsole(identity);
        Map<String, Object> onHold = ReadWire.fields(read(task));
        assertThat(onHold).containsEntry(STATE, "on_hold").containsEntry("hold_reason", "question")
            .containsEntry(HOLDER, "other");
        assertThat(onHold.get("bundle")).as("the control of the open bundle, never its text")
            .isEqualTo(Map.of("human_required", true, "questions", List.of(
                Map.of("id", "q1", "selection", "one", "free_text", "allowed",
                    "required", true, "options", List.of(Map.of("id", "o1", "label", "left"),
                        Map.of("id", "o2", "label", "right"))),
                Map.of("id", "q2", "selection", "none", "free_text", "allowed",
                    "required", false, "options", List.of()))));

        Map<String, Object> answered = ReadWire.on("dispatch_answer", asked, Map.of(
            InstanceWire.FIELDS, Map.of("outcome", "answered", "answers", List.of(
                Map.of("question", "q1", "options", List.of("o1")),
                Map.of("question", "q2", "text", ANSWER)))));
        SurfaceFixture.asExecutor(identity);
        ReadWire.on("dispatch_hold", answered, Map.of(RECEIPT, claimed.get(RECEIPT),
            InstanceWire.FIELDS, Map.of("reason", "dependency")));
        Map<String, Object> held = ReadWire.fields(read(task));
        assertThat(held).containsEntry(STATE, "on_hold").containsEntry("hold_reason", "dependency")
            .containsEntry(HOLDER, "self").doesNotContainKey("bundle")
            .doesNotContainKey(LEASE_END);
    }

    @Test
    void read_answers_a_delivered_an_accepted_and_a_withdrawn_task_and_never_self_accepted() {
        String task = sentTask();
        SurfaceFixture.asBoth(identity);
        Map<String, Object> claimed = InstanceWire.answer(InstanceWire.mcp(CLAIM,
            Map.of(InstanceWire.ADDRESS, task)));
        Map<String, Object> delivered = ReadWire.on("dispatch_deliver", claimed, Map.of(RECEIPT,
            claimed.get(RECEIPT), InstanceWire.FIELDS, delivery()));

        Map<String, Object> expected = Map.of("verdict", "green", "outcome", ReadWire.LABEL,
            "criteria", List.of(Map.of("criterion", "c1", "status", "met"),
                Map.of("criterion", "c2", "status", "not_applicable")),
            "values", Map.of("amount", 5, "priority", "high"));
        Map<String, Object> waiting = read(task);
        assertThat(ReadWire.fields(waiting)).containsEntry(STATE, "delivered")
            .containsEntry("delivery", expected).containsEntry(HOLDER, "self");
        assertThat(ReadWire.steps(waiting))
            .as("the read of the answer before the judgement, for whoever may confirm")
            .containsSequence(ReadWire.READ_TEXT, "dispatch_rework", "dispatch_accept");

        ReadWire.on("dispatch_accept", delivered, Map.of());
        Map<String, Object> accepted = read(task);
        assertThat(ReadWire.fields(accepted)).containsEntry(STATE, "closed")
            .containsEntry("resolution", "accepted").containsEntry("delivery", expected)
            .containsEntry(HOLDER, NOBODY).doesNotContainKey("self_accepted");
        assertThat(accepted).doesNotContainKey("waiting_for");

        SurfaceFixture.asConsole(identity);
        Map<String, Object> other = ReadWire.sent(selector, instance, Map.of("title", "withdrawn"));
        ReadWire.on("dispatch_withdraw", other, Map.of());
        assertThat(ReadWire.fields(read(String.valueOf(other.get(InstanceWire.ADDRESS)))))
            .containsEntry(STATE, "closed").containsEntry("resolution", "withdrawn")
            .doesNotContainKey("delivery");
    }

    @Test
    void read_answers_a_task_parked_after_its_third_lapse_with_nobody_holding_it() {
        String task = sentTask();
        SurfaceFixture.asExecutor(identity);
        for (int lapse = 0; lapse < 3; lapse++) {
            InstanceWire.answer(InstanceWire.mcp(CLAIM, Map.of(InstanceWire.ADDRESS, task)));
            PlatformFixture.run("UPDATE dispatch.lease SET expires_at = now() - interval "
                + "'1 minute' WHERE holding_id IN (SELECT id FROM dispatch.holding WHERE task_id = "
                + TaskWire.taskId(task) + ")");
        }

        Map<String, Object> parked = ReadWire.fields(read(task));

        assertThat(parked).containsEntry(STATE, "on_hold").containsEntry("hold_reason", "external")
            .containsEntry("parked", true).containsEntry("lapse_count", 3)
            .containsEntry(HOLDER, NOBODY).doesNotContainKey(LEASE_END);
    }

    // -----------------------------------------------------------------------
    // The head of an instance
    // -----------------------------------------------------------------------

    @Test
    void read_answers_an_instance_with_its_trigger_references_and_values_running_and_closed() {
        Map<String, Object> started = ReadWire.started(selector, Map.of("title", "with values",
            "input", INPUT, "trigger", TRIGGER, "items", List.of(ITEM),
            "references", List.of(REFERENCE), "values", Map.of("amount", 3, "priority", "low")));
        String address = String.valueOf(started.get(InstanceWire.ADDRESS));

        Map<String, Object> running = read(address);
        Map<String, Object> fields = ReadWire.fields(running);
        assertThat(fields).containsEntry(STATE, "running").containsEntry("title", "with values")
            .containsEntry("trigger", TRIGGER).containsEntry("references", List.of(
                Map.of("kind", "item", "value", ITEM),
                Map.of("kind", "reference", "value", REFERENCE)))
            .containsEntry(TEXTS, List.of(Map.of(TYPE, "input"))).doesNotContainKey("outcome");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> values = (List<Map<String, Object>>) fields.get("values");
        assertThat(values).extracting(value -> value.get("field"), value -> value.get("value"))
            .containsExactlyInAnyOrder(org.assertj.core.groups.Tuple.tuple("amount", 3),
                org.assertj.core.groups.Tuple.tuple("priority", "low"));
        assertThat(values).as("a value the start wrote carries its time, and no acceptance")
            .allSatisfy(value -> assertThat(value).containsKey("written_at")
                .doesNotContainKey("accepted_at"));
        SurfaceFixture.asExecutor(identity);
        Map<String, Object> toTheExecutor = read(address);
        assertThat(ReadWire.steps(toTheExecutor)).isEmpty();
        assertThat(toTheExecutor.get("waiting_for")).as("an unfinished instance waits")
            .isNotNull();

        SurfaceFixture.asConsole(identity);
        InstanceWire.answer(InstanceWire.mcp("dispatch_conclude", Map.of(InstanceWire.ADDRESS,
            address, InstanceWire.TOKEN, InstanceWire.token(started), InstanceWire.FIELDS,
            Map.of("text", RETURNED, "outcome", ReadWire.LABEL, "translation_basis", BASIS))));
        Map<String, Object> closed = read(address);
        assertThat(ReadWire.fields(closed)).containsEntry(STATE, "closed")
            .containsEntry("resolution", "concluded").containsEntry("outcome", ReadWire.LABEL)
            .containsEntry(TEXTS, List.of(Map.of(TYPE, "input"), Map.of(TYPE, "return")));
        assertThat(ReadWire.steps(closed)).isEmpty();
        assertThat(closed).doesNotContainKey("waiting_for");
    }

    // -----------------------------------------------------------------------
    // Who may
    // -----------------------------------------------------------------------

    @Test
    void read_read_free_fields_and_read_trace_admit_both_roles_and_no_identity_without_one() {
        String task = sentTask();
        for (boolean rest : List.of(false, true)) {
            for (Runnable as : List.<Runnable>of(() -> SurfaceFixture.asConsole(identity),
                    () -> SurfaceFixture.asExecutor(identity))) {
                as.run();
                assertAnswered(make(ReadWire.READ, task, Map.of(), rest), rest);
                assertAnswered(make(ReadWire.READ_FREE_FIELDS, task, Map.of(), rest), rest);
                assertAnswered(make(ReadWire.READ_TRACE, instance, Map.of(), rest), rest);
            }
            SurfaceFixture.asCapacitylessToken(identity);
            for (String read : List.of(ReadWire.READ, ReadWire.READ_FREE_FIELDS)) {
                assertRefused(make(read, task, Map.of(), rest), rest, NOT_FOUND, 404);
            }
            assertRefused(make(ReadWire.READ_TRACE, instance, Map.of(), rest), rest, NOT_FOUND,
                404);
        }
    }

    @Test
    void read_text_admits_the_console_and_read_own_text_the_holding_executor_alone() {
        String task = sentTask();
        SurfaceFixture.asExecutor(identity);
        InstanceWire.answer(InstanceWire.mcp(CLAIM, Map.of(InstanceWire.ADDRESS, task)));
        for (boolean rest : List.of(false, true)) {
            SurfaceFixture.asConsole(identity);
            assertAnswered(make(ReadWire.READ_TEXT, task, Map.of(PART, DISPATCH), rest), rest);
            assertRefused(make(ReadWire.READ_OWN_TEXT, task, Map.of(PART, DISPATCH), rest), rest,
                ROLE_INSUFFICIENT, 403);
            SurfaceFixture.asExecutor(identity);
            assertAnswered(make(ReadWire.READ_OWN_TEXT, task, Map.of(PART, DISPATCH), rest),
                rest);
            assertRefused(make(ReadWire.READ_TEXT, task, Map.of(PART, DISPATCH), rest), rest,
                ROLE_INSUFFICIENT, 403);
        }
    }

    // -----------------------------------------------------------------------
    // next
    // -----------------------------------------------------------------------

    @Test
    void after_a_claim_next_names_first_the_read_of_the_commission_the_holder_may_make() {
        List<String> tools = InstanceWire.rpc("tools/list", Map.of()).jsonPath()
            .getList("result.tools.name", String.class);
        String byTheExecutor = sentTask();
        SurfaceFixture.asExecutor(identity);
        Map<String, Object> executor = InstanceWire.answer(InstanceWire.mcp(CLAIM,
            Map.of(InstanceWire.ADDRESS, byTheExecutor)));
        assertThat(firstStep(executor)).as("the executor reads its own text")
            .isEqualTo(Map.of("call", ReadWire.READ_OWN_TEXT, "does", READ_THE_COMMISSION));

        SurfaceFixture.asConsole(identity);
        String byBoth = sentTask();
        SurfaceFixture.asBoth(identity);
        Map<String, Object> both = InstanceWire.answer(InstanceWire.mcp(CLAIM,
            Map.of(InstanceWire.ADDRESS, byBoth)));
        assertThat(firstStep(both)).as("an identity of both roles reads every text")
            .isEqualTo(Map.of("call", ReadWire.READ_TEXT, "does", READ_THE_COMMISSION));

        SurfaceFixture.asConsole(identity);
        String overRest = sentTask();
        SurfaceFixture.asExecutor(identity);
        Response claimedOverRest = given().contentType("application/json").body(Map.of())
            .post(InstanceWire.path(overRest) + ":claim");
        assertThat(claimedOverRest.jsonPath().getString("next[0].call"))
            .as("on REST in its names").isEqualTo("read_own_text");

        for (Map<String, Object> answer : List.of(executor, both)) {
            assertThat(ReadWire.steps(answer)).as("every call next names is offered")
                .allSatisfy(call -> assertThat(tools).contains(call));
        }
    }

    // -----------------------------------------------------------------------
    // What the surface offers
    // -----------------------------------------------------------------------

    @Test
    @SuppressWarnings("unchecked")
    void the_tool_list_and_the_declaration_name_the_thirty_nine_calls_and_the_reads_values() {
        Response list = InstanceWire.rpc("tools/list", Map.of());
        assertThat(list.jsonPath().getList("result.tools.name", String.class))
            .containsExactlyElementsOf(TOOLS);
        assertThat(given().get("/api/declaration").jsonPath().getList("calls.identity",
            String.class)).containsExactlyElementsOf(TOOLS);

        Map<String, Object> text = InstanceWire.object(list,
            "result.tools.find { it.name == 'dispatch_read_text' }.inputSchema");
        Map<String, Object> properties = (Map<String, Object>) text.get("properties");
        assertThat((List<String>) ((Map<String, Object>) properties.get(PART)).get("enum"))
            .containsExactly(DISPATCH, "return", "thread", "addenda", "input");
        assertThat((List<String>) text.get("required")).containsExactly(InstanceWire.ADDRESS, PART);
        Map<String, Object> trace = (Map<String, Object>) InstanceWire.object(list,
            "result.tools.find { it.name == 'dispatch_read_trace' }.inputSchema").get("properties");
        assertThat((List<String>) ((Map<String, Object>) trace.get("sort")).get("enum"))
            .containsExactly("id", "created_at");
        assertThat((List<String>) ((Map<String, Object>) trace.get("direction")).get("enum"))
            .containsExactly("asc", "desc");
        assertThat(((Map<String, Object>) trace.get("page_size")).get(TYPE)).isEqualTo("integer");
    }

    // -----------------------------------------------------------------------
    // The form of a read, and a scope the caller cannot see
    // -----------------------------------------------------------------------

    @Test
    void a_read_out_of_its_form_is_refused_by_its_path_and_repeats_no_value() {
        String task = sentTask();
        refusedForm(ReadWire.READ, Map.of(InstanceWire.ADDRESS, "zz-no-address"),
            "ADDRESS_MALFORMED", InstanceWire.ADDRESS);
        refusedForm(ReadWire.READ_TEXT, Map.of(InstanceWire.ADDRESS, task, PART, "zz-part"),
            INVALID, PART);
        refusedForm(ReadWire.READ_TEXT, Map.of(InstanceWire.ADDRESS, instance, PART, "thread"),
            INVALID, PART);
        refusedForm(ReadWire.READ_TEXT, Map.of(InstanceWire.ADDRESS, task), "ARGUMENT_MISSING",
            PART);
        refusedForm(ReadWire.READ_OWN_TEXT, Map.of(InstanceWire.ADDRESS, instance, PART,
            DISPATCH), INVALID, InstanceWire.ADDRESS);
        refusedForm(ReadWire.READ_TRACE, Map.of(InstanceWire.ADDRESS, task), INVALID,
            InstanceWire.ADDRESS);
        Map<String, Object> unknown = InstanceWire.refusal(InstanceWire.mcp(ReadWire.READ,
            Map.of(InstanceWire.ADDRESS, task, "zz-extra", "zz-value")));
        assertThat(unknown.get(InstanceWire.REASON)).isEqualTo("ARGUMENT_UNKNOWN");
        assertThat(InstanceWire.data(unknown).get("accepts")).isEqualTo(List.of(
            InstanceWire.ADDRESS));

        Response overRest = ReadWire.rest(instance, "read_text", Map.of(PART, "dispatch"));
        assertThat(overRest.statusCode()).as("a part an instance lacks, over REST").isEqualTo(400);
        assertThat(overRest.jsonPath().getList("data.offenders")).containsExactly(PART);
    }

    @Test
    void a_read_in_a_scope_the_caller_cannot_see_is_not_found_and_in_a_private_scope_unsupported() {
        for (String verb : List.of("read_text", "read_own_text")) {
            Response hidden = given().queryParam(PART, DISPATCH)
                .get("/api/no-such-scope/" + selector + "/1.1:" + verb);
            assertThat(hidden.statusCode()).as(verb).isEqualTo(404);
            assertThat(hidden.jsonPath().getString(InstanceWire.REASON)).isEqualTo(NOT_FOUND);
        }
        assertThat(given().get("/api/no-such-scope/" + selector + "/1.1:read_free_fields")
            .statusCode()).isEqualTo(404);
        assertThat(given().get("/api/no-such-scope/" + selector + "/1.1").statusCode())
            .isEqualTo(404);
        assertThat(given().get("/api/no-such-scope/" + selector + "/1:read_trace").statusCode())
            .isEqualTo(404);
        assertThat(given().get("/api/" + SurfaceFixture.PRIVATE_SCOPE + "/" + selector + "/1.1")
            .jsonPath().getString(InstanceWire.REASON)).isEqualTo("SCOPE_KIND_UNSUPPORTED");
    }

    // -----------------------------------------------------------------------
    // What the log keeps
    // -----------------------------------------------------------------------

    @Test
    void no_log_line_carries_a_text_a_free_field_a_title_a_label_a_value_a_reference_or_a_subject() {
        List<LogRecord> lines = LogLines.of(PlatformLog.class, () -> {
            String task = sentTask();
            SurfaceFixture.asExecutor(identity);
            InstanceWire.answer(InstanceWire.mcp(CLAIM, Map.of(InstanceWire.ADDRESS, task)));
            read(task);
            InstanceWire.answer(ReadWire.text(ReadWire.READ_OWN_TEXT, task, DISPATCH));
            InstanceWire.answer(InstanceWire.mcp(ReadWire.READ_FREE_FIELDS,
                Map.of(InstanceWire.ADDRESS, task)));
            InstanceWire.answer(InstanceWire.mcp(ReadWire.READ_TRACE,
                Map.of(InstanceWire.ADDRESS, instance)));
            InstanceWire.refusal(ReadWire.text(ReadWire.READ_OWN_TEXT, task, "zz-part"));
            SurfaceFixture.asConsole(identity);
            InstanceWire.answer(ReadWire.text(ReadWire.READ_TEXT, task, DISPATCH));
            read(instance);
        });

        assertThat(lines).extracting(LogLines::text)
            .as("RED STATE, observed: the capture sees the lines of the writes around the reads, "
                + "so its emptiness below is no capture that saw nothing")
            .filteredOn(line -> line.startsWith("written: "))
            .isNotEmpty();
        assertThat(lines).extracting(LogLines::text)
            .as("no line carries a text, a free field, a title, a label, a value, a reference or "
                + "a subject (DEC-0051, D23)")
            .noneMatch(line -> line.contains(MARK) || line.contains(TITLE)
                || SUBJECTS.stream().anyMatch(line::contains));
        assertThat(given().get("/q/metrics").statusCode())
            .as("the service keeps no metric, so no metric can carry any of them")
            .isEqualTo(404);
    }

    // -----------------------------------------------------------------------

    /** The fields of the draft of a task: its title and role, its text, criteria and free fields. */
    private static Map<String, Object> drafting() {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("title", TITLE);
        fields.put("apparatus", ROLE);
        fields.put("text", COMMISSION);
        fields.put("criteria", List.of(CRITERION_ONE, CRITERION_TWO));
        fields.put("free_fields", Map.of("note", FREE));
        return fields;
    }

    /** A task created and sent by the console; answers its address. */
    private String sentTask() {
        SurfaceFixture.asConsole(identity);
        return String.valueOf(ReadWire.sent(selector, instance, drafting())
            .get(InstanceWire.ADDRESS));
    }

    /** The return of a delivery: every part, two reports, two values and free fields. */
    private static Map<String, Object> delivery() {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("text", RETURNED);
        fields.put("verdict", "green");
        fields.put("outcome", ReadWire.LABEL);
        fields.put("translation_basis", BASIS);
        fields.put("criteria", List.of(Map.of("criterion", "c1", "status", "met",
            "evidence", EVIDENCE), Map.of("criterion", "c2", "status", "not_applicable")));
        fields.put("values", Map.of("amount", 5, "priority", "high"));
        fields.put("free_fields", Map.of("note", FREE));
        return fields;
    }

    /** A bundle of two questions: one of two options, required; one in free text, optional. */
    private static List<Map<String, Object>> bundle() {
        return List.of(
            AskCallsIT.with(AskCallsIT.with(AskCallsIT.choice("q1", "one", List.of(
                    AskCallsIT.option("o1", "left"), AskCallsIT.option("o2", "right"))),
                "free_text", "allowed"), "required", true),
            AskCallsIT.with(AskCallsIT.with(AskCallsIT.none("q2", QUESTION), "required", false),
                "text", QUESTION));
    }

    /**
     * The answer of {@code dispatch_read} of an object, on both surfaces: the
     * two answers alike, and neither carrying a text, a free field, a uuid, a
     * subject or a mark of self-acceptance. Answers the assistant's.
     */
    private Map<String, Object> read(String address) {
        Response overMcp = InstanceWire.mcp(ReadWire.READ, Map.of(InstanceWire.ADDRESS, address));
        Response overRest = ReadWire.rest(address, null, Map.of());
        assertThat(overRest.statusCode()).as("read over REST: %s", overRest.asString())
            .isEqualTo(200);
        assertThat(overRest.header("ETag")).as("its token as the entity tag")
            .contains(overRest.jsonPath().getString(InstanceWire.TOKEN));
        for (String body : List.of(overMcp.asString(), overRest.asString())) {
            assertThat(body).as("a read carries no text, free field, reference value or subject")
                .doesNotContain(MARK + "commission").doesNotContain(MARK + "criterion")
                .doesNotContain(MARK + "question").doesNotContain(MARK + "answer")
                .doesNotContain(MARK + "return").doesNotContain(MARK + "basis")
                .doesNotContain(MARK + "evidence").doesNotContain(FREE).doesNotContain(INPUT)
                .doesNotContain("self_accepted").doesNotContain("\"identity\"");
            assertThat(SUBJECTS).as("no subject").noneMatch(body::contains);
            assertThat(UUID_SHAPE.matcher(body).find()).as("no uuid: %s", body).isFalse();
        }
        Map<String, Object> answer = InstanceWire.answer(overMcp);
        assertThat(ReadWire.fields(answer)).as("both surfaces answer the same fields")
            .isEqualTo(overRest.jsonPath().getMap(InstanceWire.FIELDS));
        return answer;
    }

    /** A read on one surface, the address named and the rest of the arguments given. */
    private static Response make(String tool, String address, Map<String, Object> rest,
                                 boolean overRest) {
        if (overRest) {
            String verb = tool.substring("dispatch_".length());
            return ReadWire.rest(address, ReadWire.READ.equals(tool) ? null : verb, rest);
        }
        Map<String, Object> arguments = new LinkedHashMap<>(rest);
        arguments.put(InstanceWire.ADDRESS, address);
        return InstanceWire.mcp(tool, arguments);
    }

    private static void assertAnswered(Response answer, boolean overRest) {
        if (overRest) {
            assertThat(answer.statusCode()).as(answer.asString()).isEqualTo(200);
        } else {
            InstanceWire.answer(answer);
        }
    }

    private static void assertRefused(Response answer, boolean overRest, String code,
                                      int status) {
        if (overRest) {
            assertThat(answer.statusCode()).as(answer.asString()).isEqualTo(status);
            assertThat(answer.jsonPath().getString(InstanceWire.REASON)).isEqualTo(code);
        } else {
            assertThat(InstanceWire.refusal(answer).get(InstanceWire.REASON)).isEqualTo(code);
        }
    }

    /** A read refused for its form on the assistant surface: its code, its path, no value. */
    private static void refusedForm(String tool, Map<String, Object> arguments, String code,
                                    String offender) {
        Response answer = InstanceWire.mcp(tool, arguments);
        Map<String, Object> refusal = InstanceWire.refusal(answer);
        assertThat(refusal.get(InstanceWire.REASON)).as("%s %s", tool, arguments.keySet())
            .isEqualTo(code);
        assertThat(InstanceWire.data(refusal).get(OFFENDERS)).isEqualTo(List.of(offender));
        assertThat(answer.asString()).as("no value the call sent").doesNotContain(MARK);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> firstStep(Map<String, Object> answer) {
        List<Map<String, Object>> next = new ArrayList<>(
            (List<Map<String, Object>>) answer.get(InstanceWire.NEXT));
        return next.get(0);
    }
}
