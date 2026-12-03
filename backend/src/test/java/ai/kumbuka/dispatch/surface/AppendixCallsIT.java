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
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestIdentityAssociation;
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
 * {@code appendix_attach} and {@code read_appendices} on both surfaces
 * (REA-0010 D46): a titled text the commissioner or the holder appends to a
 * task from {@code open} to {@code delivered}, at the next ordinal of the
 * task, without moving its state or its conflict token; and the read of the
 * appendices a page at a time in the order of their ordinal.
 *
 * <p>Every row a call writes is counted by SQL in the store, beside what the
 * answer says. The call is refused in {@code draft} and in {@code closed}, for
 * an identity that neither sent the commission in force nor holds the task,
 * for a title or a body out of form, and for a key spent on other arguments;
 * a refused call writes nothing and repeats no value it was sent. The read is
 * refused on a draft and for a caller without its permission.
 *
 * <p>Every expectation is written here from the order: the states, the
 * ordinals, the codes and the paths. Every title and body carries the marker
 * {@code zz-}, and no log line may carry one.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class AppendixCallsIT {

    private static final String ATTACH = "dispatch_appendix_attach";
    private static final String READ = "dispatch_read_appendices";
    private static final String CLAIM = "dispatch_claim";
    private static final String KEY = "idempotency_key";
    private static final String TITLE = "title";
    private static final String BODY = "body";
    private static final String TEXT = "text";
    private static final String RECEIPT = "receipt";
    private static final String ORDINAL = "ordinal";
    private static final String OBJECTS = "objects";
    private static final String NEXT_CURSOR = "next_cursor";
    private static final String PAGE_SIZE = "page_size";
    private static final String AFTER = "after";
    private static final String OFFENDERS = "offenders";
    private static final String MESSAGE = "message";
    private static final String APPENDICES = "appendices";
    private static final String ROLE_INSUFFICIENT = "ROLE_INSUFFICIENT";
    private static final String MARK = "zz-";
    private static final String JSON = "application/json";
    private static final String ATTACH_VERB = ":appendix_attach";
    private static final String SOME_BODY = "zz-body";
    private static final String A_BODY = "zz-a-body";
    private static final String TITLE_PATH = "fields.title";
    private static final String NOTHING_WRITTEN = "nothing was written";
    private static final String READ_VERB = "read_appendices";
    private static final String INVALID = "ARGUMENT_INVALID";
    private static final String ACTIVE = "active";
    private static final String OVER_REST = "zz-over-rest";
    private static final String TITLE_MARK = "zz-title-";
    private static final String ACTS_OF_THE_TASK =
        "SELECT count(*) FROM dispatch.act WHERE task_id = ?";
    private static final String APPENDICES_OF_THE_TASK =
        "SELECT count(*) FROM dispatch.appendix WHERE task_id = ?";

    @Inject TestIdentityAssociation identity;

    private String selector;
    private String instance;

    @BeforeEach
    void stage() {
        ReadWire.stage();
        SurfaceFixture.asConsole(identity);
        selector = ReadWire.plant("appendix");
        instance = String.valueOf(ReadWire.started(selector, Map.of(TITLE, "an instance"))
            .get(InstanceWire.ADDRESS));
    }

    // -----------------------------------------------------------------------
    // Where the task stands
    // -----------------------------------------------------------------------

    @Test
    void an_appendix_is_one_act_and_one_row_in_each_state_that_takes_it_and_the_token_stays() {
        Map<String, Map<String, Object>> staged = new LinkedHashMap<>();
        staged.put("open", sent("open"));
        staged.put(ACTIVE, claimed(sent(ACTIVE)));
        Map<String, Object> holding = claimed(sent("on hold"));
        SurfaceFixture.asExecutor(identity);
        staged.put("on_hold", ReadWire.on("dispatch_hold", holding, Map.of(RECEIPT,
            holding.get(RECEIPT), InstanceWire.FIELDS, Map.of("reason", "dependency"))));
        Map<String, Object> delivering = claimed(sent("delivered"));
        SurfaceFixture.asExecutor(identity);
        staged.put("delivered", ReadWire.on("dispatch_deliver", delivering, Map.of(RECEIPT,
            delivering.get(RECEIPT), InstanceWire.FIELDS, Map.of(TEXT, "the return"))));
        SurfaceFixture.asConsole(identity);

        staged.forEach(AppendixCallsIT::appendsOnceKeepingStateAndToken);

        Map<String, Object> active = ReadWire.head(address(staged.get(ACTIVE)));
        Map<String, Object> annotated = ReadWire.on("dispatch_annotate", active, Map.of(
            InstanceWire.FIELDS, Map.of("part", "dispatch", TEXT, "zz-an-addendum")));
        assertThat(annotated.get(InstanceWire.TOKEN))
            .as("RED STATE, observed: an act that moves the token, the addendum, is seen moving "
                + "it by the same comparison")
            .isNotEqualTo(active.get(InstanceWire.TOKEN));
    }

    @Test
    void a_draft_and_a_closed_task_take_no_appendix_and_nothing_is_written() {
        Map<String, Object> draft = ReadWire.drafted(selector, instance, Map.of(TITLE, "draft"));
        Map<String, Object> closed = ReadWire.on("dispatch_withdraw", sent("closed"), Map.of());
        for (Map<String, Object> task : List.of(draft, closed)) {
            String state = String.valueOf(ReadWire.fields(task).get(InstanceWire.STATE));
            long acts = InstanceWire.single(ACTS_OF_THE_TASK, TaskWire.taskId(address(task)));
            long rows = InstanceWire.single("SELECT count(*) FROM dispatch.appendix");
            Map<String, Long> before = DefinitionFixture.rowCounts();

            Map<String, Object> refusal = refused(attaching(address(task),
                "zz-in-" + state, SOME_BODY), InstanceWire.TRANSITION_REFUSED);

            assertThat(InstanceWire.data(refusal)).as(state)
                .containsEntry(InstanceWire.STATE, state);
            assertThat(InstanceWire.single(ACTS_OF_THE_TASK, TaskWire.taskId(address(task))))
                .as("%s: no act", state).isEqualTo(acts);
            assertThat(InstanceWire.single("SELECT count(*) FROM dispatch.appendix"))
                .as("%s: no row", state).isEqualTo(rows);
            assertThat(DefinitionFixture.rowCounts()).as("%s: nothing at all", state)
                .isEqualTo(before);
        }

        Map<String, Object> onTheDraft = InstanceWire.refusal(InstanceWire.mcp(READ,
            Map.of(InstanceWire.ADDRESS, address(draft))));
        assertThat(onTheDraft.get(InstanceWire.REASON)).as("nor is a draft read")
            .isEqualTo(InstanceWire.TRANSITION_REFUSED);
        assertThat(InstanceWire.data(onTheDraft)).containsEntry(InstanceWire.STATE, "draft");
        assertThat(page(address(closed), null, null).get(OBJECTS))
            .as("RED STATE, observed: the closed task is read, with no appendix").isEqualTo(
                List.of());
    }

    // -----------------------------------------------------------------------
    // Who
    // -----------------------------------------------------------------------

    @Test
    void the_commissioner_and_the_holder_append_and_a_third_identity_is_refused() {
        String task = address(claimed(sent("who")));
        long id = TaskWire.taskId(task);

        SurfaceFixture.asConsole(identity);
        assertThat(attach(task, "zz-by-the-commissioner", SOME_BODY).get(ORDINAL))
            .as("the commissioner of the commission in force").isEqualTo(1);
        SurfaceFixture.asExecutor(identity);
        assertThat(attach(task, "zz-by-the-holder", SOME_BODY).get(ORDINAL))
            .as("the holder, who sent nothing").isEqualTo(2);

        Map<String, Long> before = DefinitionFixture.rowCounts();
        SurfaceFixture.asOtherConsole(identity);
        Map<String, Object> byAnother = refused(attaching(task, "zz-by-another", SOME_BODY),
            ROLE_INSUFFICIENT);
        assertThat(String.valueOf(byAnother.get(MESSAGE)))
            .as("the message says whose call it is")
            .contains("the identity that sent the commission in force, or of the task's holder");
        assertThat(InstanceWire.data(byAnother)).as("with the calls open to the caller")
            .containsKey(InstanceWire.NEXT);
        SurfaceFixture.asOtherExecutor(identity);
        refused(attaching(task, "zz-by-another-executor", SOME_BODY), ROLE_INSUFFICIENT);
        Response overRest = given().contentType(JSON)
            .body(Map.of(InstanceWire.FIELDS, Map.of(TITLE, OVER_REST, BODY, SOME_BODY)))
            .post(InstanceWire.path(task) + ATTACH_VERB);
        assertThat(overRest.statusCode()).as(overRest.asString()).isEqualTo(403);
        assertThat(overRest.asString()).doesNotContain(MARK);
        assertThat(DefinitionFixture.rowCounts()).as(NOTHING_WRITTEN).isEqualTo(before);
        assertThat(InstanceWire.single(APPENDICES_OF_THE_TASK, id)).isEqualTo(2L);
    }

    @Test
    void each_call_admits_and_refuses_by_its_permission_on_both_surfaces() {
        String task = address(sent("permission"));

        SurfaceFixture.asConsole(identity);
        assertThat(attach(task, "zz-over-mcp", SOME_BODY).get(ORDINAL)).isEqualTo(1);
        Response attachedOverRest = given().contentType(JSON)
            .body(Map.of(InstanceWire.FIELDS, Map.of(TITLE, OVER_REST, BODY, SOME_BODY)))
            .post(InstanceWire.path(task) + ATTACH_VERB);
        assertThat(attachedOverRest.statusCode()).as(attachedOverRest.asString()).isEqualTo(200);
        assertThat(attachedOverRest.jsonPath().getLong(ORDINAL)).isEqualTo(2L);
        assertThat(attachedOverRest.header("ETag")).as("the token, unmoved, as the entity tag")
            .contains(String.valueOf(ReadWire.head(task).get(InstanceWire.TOKEN)));
        assertThat(objects(page(task, null, null))).hasSize(2);
        Response readOverRest = ReadWire.rest(task, READ_VERB, Map.of());
        assertThat(readOverRest.statusCode()).as(readOverRest.asString()).isEqualTo(200);
        assertThat(ordinals(readOverRest)).containsExactly(1L, 2L);

        Map<String, Long> before = DefinitionFixture.rowCounts();
        SurfaceFixture.asExecutor(identity);
        assertThat(InstanceWire.refusal(InstanceWire.mcp(READ,
                Map.of(InstanceWire.ADDRESS, task))).get(InstanceWire.REASON))
            .as("the executor's role holds no permission to read every text")
            .isEqualTo(ROLE_INSUFFICIENT);
        assertThat(ReadWire.rest(task, READ_VERB, Map.of()).statusCode())
            .isEqualTo(403);
        SurfaceFixture.asCapacitylessToken(identity);
        assertThat(InstanceWire.refusal(InstanceWire.mcp(ATTACH,
                attaching(task, "zz-without-a-role", SOME_BODY))).get(InstanceWire.REASON))
            .as("a token without a role of this service sees no scope of it")
            .isEqualTo("NOT_FOUND");
        Response withoutARole = given().contentType(JSON)
            .body(Map.of(InstanceWire.FIELDS, Map.of(TITLE, "zz-without-a-role", BODY, "b")))
            .post(InstanceWire.path(task) + ATTACH_VERB);
        assertThat(withoutARole.statusCode()).as(withoutARole.asString()).isEqualTo(404);
        assertThat(DefinitionFixture.rowCounts()).as(NOTHING_WRITTEN).isEqualTo(before);
    }

    // -----------------------------------------------------------------------
    // The form
    // -----------------------------------------------------------------------

    @Test
    void a_title_or_a_body_out_of_form_is_refused_on_its_path_and_never_echoed() {
        String task = address(sent("form"));
        String tooLong = "zz-" + "t".repeat(198);
        assertThat(tooLong).hasSize(201);
        Map<String, Long> before = DefinitionFixture.rowCounts();

        refusedAt(task, fieldsWithout(TITLE, A_BODY), "ARGUMENT_MISSING", TITLE_PATH);
        Map<String, Object> empty = refusedAt(task, Map.of(TITLE, "", BODY, A_BODY),
            INVALID, TITLE_PATH);
        assertThat(String.valueOf(empty.get(MESSAGE)))
            .contains("a title has 1 to 200 characters");
        refusedAt(task, Map.of(TITLE, tooLong, BODY, A_BODY), INVALID,
            TITLE_PATH);
        refusedAt(task, fieldsWithout(BODY, "zz-a-title"), "ARGUMENT_MISSING", "fields.body");
        refusedAt(task, Map.of(TITLE, "zz-a-title", BODY, ""), INVALID,
            "fields.body");
        Response overRest = given().contentType(JSON)
            .body(Map.of(InstanceWire.FIELDS, Map.of(TITLE, tooLong, BODY, A_BODY)))
            .post(InstanceWire.path(task) + ATTACH_VERB);
        assertThat(overRest.statusCode()).as(overRest.asString()).isEqualTo(400);
        assertThat(overRest.jsonPath().getList("data.offenders", String.class))
            .containsExactly(TITLE_PATH);
        assertThat(overRest.asString()).doesNotContain(MARK);
        assertThat(DefinitionFixture.rowCounts()).as(NOTHING_WRITTEN).isEqualTo(before);

        assertThat(attach(task, "zz-" + "t".repeat(197), "zz-b").get(ORDINAL))
            .as("RED STATE, observed: a title of 200 characters is taken").isEqualTo(1);
    }

    // -----------------------------------------------------------------------
    // Many appendices, and their read
    // -----------------------------------------------------------------------

    @Test
    void thirty_appendices_take_the_ordinals_one_to_thirty_and_are_read_in_that_order() {
        String task = address(claimed(sent("thirty")));
        long id = TaskWire.taskId(task);
        List<Long> answered = new ArrayList<>();
        for (int i = 1; i <= 30; i++) {
            answered.add(((Number) attach(task, TITLE_MARK + i, "zz-body-" + i).get(ORDINAL))
                .longValue());
        }
        List<Long> one2thirty = new ArrayList<>();
        for (long i = 1; i <= 30; i++) {
            one2thirty.add(i);
        }
        assertThat(answered).as("each answer its own ordinal, rising without a gap")
            .isEqualTo(one2thirty);
        assertThat(InstanceWire.rows("SELECT ordinal FROM dispatch.appendix WHERE task_id = ? "
                + "ORDER BY ordinal", id).stream().map(row -> (Long) row.get(ORDINAL)).toList())
            .as("past the twenty-six letters of an addendum, as the store holds them")
            .isEqualTo(one2thirty);

        List<Map<String, Object>> read = new ArrayList<>();
        int pages = 0;
        String after = null;
        do {
            Map<String, Object> page = page(task, 7, after);
            read.addAll(objects(page));
            after = page.get(NEXT_CURSOR) == null ? null : String.valueOf(page.get(NEXT_CURSOR));
            pages++;
        } while (after != null && pages < 10);
        assertThat(pages).as("seven a page: five pages").isEqualTo(5);
        assertThat(read).extracting(entry -> ((Number) entry.get(ORDINAL)).longValue())
            .as("every appendix once, in the order of its ordinal").isEqualTo(one2thirty);
        assertThat(read.get(26)).containsEntry(TITLE, "zz-title-27")
            .containsEntry(BODY, "zz-body-27").containsEntry("media_type", "text/markdown")
            .containsEntry("actor", SurfaceFixture.CONSOLE).containsKey("at");

        Response whole = ReadWire.rest(task, READ_VERB, Map.of(PAGE_SIZE, 30));
        assertThat(whole.statusCode()).as(whole.asString()).isEqualTo(200);
        assertThat(ordinals(whole)).isEqualTo(one2thirty);
        assertThat(whole.jsonPath().getMap("$")).as("the last page names no cursor")
            .doesNotContainKey(NEXT_CURSOR);

        String foreign = String.valueOf(page(task, 7, null).get(NEXT_CURSOR));
        String other = address(sent("other"));
        Map<String, Object> refusal = InstanceWire.refusal(InstanceWire.mcp(READ, Map.of(
            InstanceWire.ADDRESS, other, AFTER, foreign)));
        assertThat(refusal.get(InstanceWire.REASON)).as("a cursor continues its own task alone")
            .isEqualTo("CURSOR_FOREIGN");
        assertThat(InstanceWire.refusal(InstanceWire.mcp(READ, Map.of(InstanceWire.ADDRESS, task,
                PAGE_SIZE, 201))).get(InstanceWire.REASON))
            .isEqualTo("PAGE_SIZE_REJECTED");
    }

    @Test
    void the_read_of_a_task_names_the_number_of_its_appendices() {
        String task = address(sent("counted"));
        assertThat(ReadWire.fields(ReadWire.head(task))).as("absent where it has none")
            .doesNotContainKey(APPENDICES);

        attach(task, "zz-one", SOME_BODY);
        attach(task, "zz-two", SOME_BODY);

        assertThat(((Number) ReadWire.fields(ReadWire.head(task)).get(APPENDICES)).longValue())
            .as("the number of its appendices").isEqualTo(2L);
        Response overRest = ReadWire.rest(task, null, Map.of());
        assertThat(overRest.jsonPath().getInt("fields.appendices")).isEqualTo(2);
        assertThat(overRest.asString()).as("the read names no title and no body")
            .doesNotContain(MARK);
    }

    // -----------------------------------------------------------------------
    // The key
    // -----------------------------------------------------------------------

    @Test
    void the_same_key_twice_appends_one_appendix_and_another_use_of_it_is_refused() {
        String task = address(sent("keyed"));
        long id = TaskWire.taskId(task);
        String key = "appendix-" + InstanceWire.suffix();
        Map<String, Object> keyed = new LinkedHashMap<>(attaching(task, "zz-keyed", SOME_BODY));
        keyed.put(KEY, key);

        Map<String, Object> first = InstanceWire.answer(InstanceWire.mcp(ATTACH, keyed));
        Map<String, Long> before = DefinitionFixture.rowCounts();
        Map<String, Object> again = InstanceWire.answer(InstanceWire.mcp(ATTACH, keyed));

        assertThat(again.get(ORDINAL)).as("the repeat answers the first appendix")
            .isEqualTo(first.get(ORDINAL));
        assertThat(DefinitionFixture.rowCounts()).as("and appends nothing second")
            .isEqualTo(before);
        assertThat(InstanceWire.single(APPENDICES_OF_THE_TASK, id)).isEqualTo(1L);

        Map<String, Object> other = new LinkedHashMap<>(attaching(task, "zz-other", SOME_BODY));
        other.put(KEY, key);
        Response reused = InstanceWire.mcp(ATTACH, other);
        assertThat(InstanceWire.refusal(reused).get(InstanceWire.REASON))
            .isEqualTo("IDEMPOTENCY_KEY_REUSED");
        assertThat(reused.asString()).doesNotContain("zz-other").doesNotContain(key);
        assertThat(DefinitionFixture.rowCounts()).isEqualTo(before);

        String restKey = "appendix-rest-" + InstanceWire.suffix();
        for (int i = 0; i < 2; i++) {
            Response overRest = given().contentType(JSON)
                .header("Idempotency-Key", restKey)
                .body(Map.of(InstanceWire.FIELDS, Map.of(TITLE, OVER_REST, BODY, "b")))
                .post(InstanceWire.path(task) + ATTACH_VERB);
            assertThat(overRest.statusCode()).as(overRest.asString()).isEqualTo(200);
            assertThat(overRest.jsonPath().getLong(ORDINAL)).isEqualTo(2L);
        }
        assertThat(InstanceWire.single(APPENDICES_OF_THE_TASK, id))
            .as("RED STATE, observed: another key appends, once").isEqualTo(2L);
    }

    // -----------------------------------------------------------------------
    // What the surface offers, and what the log keeps
    // -----------------------------------------------------------------------

    @Test
    void the_tool_list_and_the_declaration_name_both_calls() {
        assertThat(InstanceWire.rpc("tools/list", Map.of()).jsonPath()
                .getList("result.tools.name", String.class))
            .contains(ATTACH, READ);
        Response declaration = given().get("/api/declaration");
        Map<String, String> effects = new LinkedHashMap<>();
        List<Map<String, Object>> calls = declaration.jsonPath().getList("calls");
        for (Map<String, Object> call : calls) {
            effects.put(String.valueOf(call.get("identity")),
                String.valueOf(call.get("effect_class")));
        }
        assertThat(effects).containsEntry(ATTACH, "ITEM_TRANSITION")
            .containsEntry(READ, "ITEM_READ_CALL");
    }

    @Test
    void no_log_line_and_no_metric_carries_a_title_or_a_body() {
        String task = address(sent("logged"));
        List<LogRecord> lines = LogLines.of(PlatformLog.class, () -> {
            attach(task, "zz-logged-title", "zz-logged-body");
            InstanceWire.refusal(InstanceWire.mcp(ATTACH, attaching(task, "zz-logged-refused",
                "")));
            page(task, null, null);
            SurfaceFixture.asOtherConsole(identity);
            InstanceWire.refusal(InstanceWire.mcp(ATTACH, attaching(task, "zz-logged-another",
                "zz-logged-body")));
            SurfaceFixture.asConsole(identity);
        });

        assertThat(lines).extracting(LogLines::text)
            .as("RED STATE: the capture sees the lines of the writes, so its emptiness below is "
                + "no capture that saw nothing")
            .anyMatch(line -> line.startsWith("written: ") && line.contains(ATTACH));
        assertThat(lines).extracting(LogLines::text).as("no line carries a title or a body")
            .noneMatch(line -> line.contains(MARK));
        assertThat(given().get("/q/metrics").statusCode())
            .as("the service keeps no metric, so no metric can carry either").isEqualTo(404);
    }

    // -----------------------------------------------------------------------

    /**
     * One appendix to a task in the state given: one act and one row at the
     * first ordinal, the state and the token as they were, the call still open.
     */
    private static void appendsOnceKeepingStateAndToken(String state, Map<String, Object> task) {
        String address = address(task);
        long id = TaskWire.taskId(address);
        Map<String, Object> before = ReadWire.head(address);
        long acts = InstanceWire.single(ACTS_OF_THE_TASK, id);

        Map<String, Object> appended = attach(address, TITLE_MARK + state, SOME_BODY);

        assertThat(((Number) appended.get(ORDINAL)).longValue()).as(state).isEqualTo(1L);
        assertThat(ReadWire.fields(appended)).as("%s: the task keeps its state", state)
            .containsEntry(InstanceWire.STATE, state);
        assertThat(appended.get(InstanceWire.TOKEN)).as("%s: and its token", state)
            .isEqualTo(before.get(InstanceWire.TOKEN));
        assertThat(ReadWire.head(address).get(InstanceWire.TOKEN))
            .as("%s: as a read finds it after the call", state)
            .isEqualTo(before.get(InstanceWire.TOKEN));
        assertThat(InstanceWire.single(ACTS_OF_THE_TASK, id)).as("%s: exactly one act", state)
            .isEqualTo(acts + 1);
        assertThat(InstanceWire.single("SELECT count(*) FROM dispatch.act WHERE task_id = ? "
                + "AND kind = 'appendix_attach' AND to_state = ?", id, state))
            .as("%s: the act appendix_attach, leading to the state the task stood in", state)
            .isEqualTo(1L);
        assertThat(InstanceWire.rows("SELECT ordinal, title, body, media_type "
                + "FROM dispatch.appendix WHERE task_id = ?", id))
            .as("%s: exactly one row, at the first ordinal of the task", state)
            .containsExactly(Map.of(ORDINAL, 1L, TITLE, TITLE_MARK + state, BODY,
                SOME_BODY, "media_type", "text/markdown"));
        assertThat(InstanceWire.single("SELECT count(*) FROM dispatch.appendix p "
                + "JOIN dispatch.act a ON a.id = p.act_id AND a.task_id = p.task_id "
                + "WHERE p.task_id = ? AND a.kind = 'appendix_attach'", id))
            .as("%s: the row is anchored to the act", state).isEqualTo(1L);
        assertThat(ReadWire.steps(appended)).as("%s: the commissioner may append again, "
                + "and the read of the appendices is no step", state)
            .contains(ATTACH).doesNotContain(READ);
    }

    /** A task the console sends with a text; answers the send, the console the caller after. */
    private Map<String, Object> sent(String title) {
        SurfaceFixture.asConsole(identity);
        return ReadWire.sent(selector, instance, Map.of(TITLE, "a task " + title, TEXT,
            "the commission"));
    }

    /** The task claimed by the executor; answers the claim, the console the caller after. */
    private Map<String, Object> claimed(Map<String, Object> sent) {
        SurfaceFixture.asExecutor(identity);
        Map<String, Object> claimed = InstanceWire.answer(InstanceWire.mcp(CLAIM,
            Map.of(InstanceWire.ADDRESS, address(sent))));
        SurfaceFixture.asConsole(identity);
        return claimed;
    }

    /** The arguments of an appendix on the assistant surface: the task, a title and a body. */
    private static Map<String, Object> attaching(String task, String title, String body) {
        return Map.of(InstanceWire.ADDRESS, task, InstanceWire.FIELDS,
            Map.of(TITLE, title, BODY, body));
    }

    /** An appendix on the assistant surface, by the current caller; answered. */
    private static Map<String, Object> attach(String task, String title, String body) {
        return InstanceWire.answer(InstanceWire.mcp(ATTACH, attaching(task, title, body)));
    }

    /** The fields of an appendix with one of the two left out, the other given. */
    private static Map<String, Object> fieldsWithout(String left, String other) {
        return Map.of(TITLE.equals(left) ? BODY : TITLE, other);
    }

    /** A call refused with the code given, repeating no title and no body. */
    private static Map<String, Object> refused(Map<String, Object> arguments, String code) {
        Response response = InstanceWire.mcp(ATTACH, arguments);
        Map<String, Object> refusal = InstanceWire.refusal(response);
        assertThat(refusal.get(InstanceWire.REASON)).as("%s", arguments).isEqualTo(code);
        assertThat(response.asString()).as("the refusal repeats no value").doesNotContain(MARK);
        return refusal;
    }

    /** An appendix with the fields given refused with the code given, naming the one path. */
    private static Map<String, Object> refusedAt(String task, Map<String, Object> fields,
                                                 String code, String path) {
        Map<String, Object> refusal = refused(Map.of(InstanceWire.ADDRESS, task,
            InstanceWire.FIELDS, fields), code);
        assertThat(InstanceWire.data(refusal).get(OFFENDERS)).as("%s", fields)
            .isEqualTo(List.of(path));
        return refusal;
    }

    /** One page of the appendices of a task on the assistant surface. */
    private static Map<String, Object> page(String task, @Nullable Integer size,
                                            @Nullable String after) {
        Map<String, Object> arguments = new LinkedHashMap<>();
        arguments.put(InstanceWire.ADDRESS, task);
        if (size != null) {
            arguments.put(PAGE_SIZE, size);
        }
        if (after != null) {
            arguments.put(AFTER, after);
        }
        return InstanceWire.answer(InstanceWire.mcp(READ, arguments));
    }

    /** The ordinals of a page the REST surface answered, in their order. */
    private static List<Long> ordinals(Response page) {
        List<Object> read = page.jsonPath().getList("objects.ordinal");
        return read.stream().map(ordinal -> ((Number) ordinal).longValue()).toList();
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> objects(Map<String, Object> page) {
        return (List<Map<String, Object>>) page.get(OBJECTS);
    }

    private static String address(Map<String, Object> answer) {
        return String.valueOf(answer.get(InstanceWire.ADDRESS));
    }
}
