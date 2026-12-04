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
 * {@code annotate} on both surfaces (REA-0010 D17, D30, D37, D40, D42;
 * TAR-0004 2.5): an addendum to the commission in force, to one of its
 * criteria, and to the commissioner's own answer, with a text and without one,
 * where it supplements the text of the question the answer answered.
 *
 * <p>Each addendum is read back through {@code read_text}, part {@code
 * addenda}, with the type of what it supplements, its suffix a, b and so on
 * per supplemented text, and its text; and listed by type and suffix among the
 * texts of {@code read}. The call is refused for another console identity, for
 * the holder, whose role holds no permission to commission, for a commissioner
 * who did not give the answer, in open, delivered and closed, with a stale
 * token and without one, for a part, a criterion or a question the task does
 * not have, for a commission without a text, and for a member beside the part
 * it does not belong to; a refused call writes nothing. A key spent on the
 * same arguments answers the task and attaches nothing second; on other
 * arguments it is refused. The task keeps its state and its token moves on.
 *
 * <p>Every expectation is written here from the order: the codes, the paths,
 * the types and suffixes. Every addendum carries the marker {@code zz-}, and no
 * log line may carry one.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class AnnotateCallsIT {

    private static final String ANNOTATE = "dispatch_annotate";
    private static final String CLAIM = "dispatch_claim";
    private static final String KEY = "idempotency_key";
    private static final String PART = "part";
    private static final String DISPATCH = "dispatch";
    private static final String ANSWER = "answer";
    private static final String ADDENDA = "addenda";
    private static final String TEXT = "text";
    private static final String TYPE = "type";
    private static final String SUFFIX = "suffix";
    private static final String CRITERION = "criterion";
    private static final String QUESTION = "question";
    private static final String RECEIPT = "receipt";
    private static final String OFFENDERS = "offenders";
    private static final String INVALID = "ARGUMENT_INVALID";
    private static final String ROLE_INSUFFICIENT = "ROLE_INSUFFICIENT";
    private static final String MARK = "zz-";
    private static final String COMMISSION = "zz-the-commission";
    private static final String QUESTION_TEXT = "zz-the-question";
    private static final String ANSWER_TEXT = "zz-the-answer";

    @Inject TestIdentityAssociation identity;

    private String selector;
    private String instance;

    @BeforeEach
    void stage() {
        ReadWire.stage();
        SurfaceFixture.asConsole(identity);
        selector = ReadWire.plant("annotate");
        instance = String.valueOf(ReadWire.started(selector, Map.of("title", "an instance"))
            .get(InstanceWire.ADDRESS));
    }

    // -----------------------------------------------------------------------
    // The commission and its criteria
    // -----------------------------------------------------------------------

    @Test
    void addenda_to_the_commission_and_to_a_criterion_are_read_by_type_and_suffix() {
        Map<String, Object> working = working(COMMISSION);
        String task = address(working);
        Map<String, Object> head = ReadWire.head(task);

        Map<String, Object> first = annotate(head, dispatch(null, "zz-first"));
        assertThat(first.get(InstanceWire.TOKEN)).as("the token moves on with an addendum")
            .isNotEqualTo(head.get(InstanceWire.TOKEN));
        assertThat(ReadWire.fields(first)).as("the task keeps its state")
            .containsEntry(InstanceWire.STATE, "active");
        Map<String, Object> second = annotate(first, dispatch("c2", "zz-second"));
        annotate(second, dispatch(null, "zz-third"));

        assertThat(entries(read(ReadWire.READ_TEXT, task, ADDENDA))).as("every addendum in the "
                + "order of its act, typed and lettered per text it supplements")
            .containsExactly(
                entry(DISPATCH, "a", "zz-first", null, null),
                entry(CRITERION, "a", "zz-second", "c2", null),
                entry(DISPATCH, "b", "zz-third", null, null));
        assertThat(ReadWire.fields(ReadWire.head(task)).get("texts"))
            .as("read lists each by its type and suffix, after the texts of the commission")
            .isEqualTo(List.of(Map.of(TYPE, DISPATCH), Map.of(TYPE, CRITERION),
                Map.of(TYPE, CRITERION), Map.of(TYPE, DISPATCH, SUFFIX, "a"),
                Map.of(TYPE, CRITERION, SUFFIX, "a"), Map.of(TYPE, DISPATCH, SUFFIX, "b")));
        assertThat(read(ReadWire.READ_TEXT, task, DISPATCH).get(ADDENDA))
            .as("the commission's read counts the three").isEqualTo(3);
        assertThat(InstanceWire.single("SELECT count(*) FROM dispatch.act WHERE task_id = ? "
                + "AND kind = 'annotate' AND to_state = 'active'", TaskWire.taskId(task)))
            .as("one act each, leaving the task active").isEqualTo(3);

        SurfaceFixture.asExecutor(identity);
        assertThat(entries(read(ReadWire.READ_OWN_TEXT, task, ADDENDA)))
            .as("the holder reads them in its own text").hasSize(3);
    }

    // -----------------------------------------------------------------------
    // An answer
    // -----------------------------------------------------------------------

    @Test
    void an_addendum_to_an_answer_supplements_its_text_or_without_one_its_question() {
        Map<String, Object> answered = answered(working(COMMISSION));
        String task = address(answered);

        Map<String, Object> withText = annotate(answered, answering("q2", "zz-to-the-answer"));
        annotate(withText, answering("q1", "zz-to-the-question"));

        assertThat(entries(read(ReadWire.READ_TEXT, task, ADDENDA)))
            .as("an answer with a text takes the addendum; one by its options alone takes it on "
                + "its question's text")
            .containsExactly(
                entry(ANSWER, "a", "zz-to-the-answer", null, "q2"),
                entry(QUESTION, "a", "zz-to-the-question", null, "q1"));
        assertThat(read(ReadWire.READ_TEXT, task, "thread").get(ADDENDA))
            .as("both supplement texts of the thread").isEqualTo(2);
        assertThat(InstanceWire.single("SELECT count(*) FROM dispatch.elicitation_content e "
                + "JOIN dispatch.act a ON a.id = e.act_id WHERE a.task_id = ? "
                + "AND e.kind = 'addendum'", TaskWire.taskId(task)))
            .as("written beside the answers they supplement").isEqualTo(2);
    }

    // -----------------------------------------------------------------------
    // Who
    // -----------------------------------------------------------------------

    @Test
    void another_console_the_holder_and_a_commissioner_who_did_not_answer_are_refused() {
        Map<String, Object> working = working(COMMISSION);
        Map<String, Object> head = ReadWire.head(address(working));
        Map<String, Long> before = DefinitionFixture.rowCounts();

        SurfaceFixture.asOtherConsole(identity);
        refused(head, dispatch(null, "zz-by-another"), ROLE_INSUFFICIENT);
        SurfaceFixture.asExecutor(identity);
        refused(head, dispatch(null, "zz-by-the-holder"), ROLE_INSUFFICIENT);
        Response overRest = TaskWire.rest("POST", address(head), "annotate",
            Map.of(InstanceWire.FIELDS, dispatch(null, "zz-by-the-holder")),
            String.valueOf(head.get(InstanceWire.TOKEN)));
        assertThat(overRest.statusCode()).as(overRest.asString()).isEqualTo(403);
        assertThat(DefinitionFixture.rowCounts()).as("nothing was written").isEqualTo(before);

        Map<String, Object> answeredByAnother = answered(working(COMMISSION),
            () -> SurfaceFixture.asOtherConsole(identity));
        SurfaceFixture.asConsole(identity);
        Map<String, Long> beforeAnswer = DefinitionFixture.rowCounts();
        refused(answeredByAnother, answering("q2", "zz-not-mine"), ROLE_INSUFFICIENT);
        assertThat(DefinitionFixture.rowCounts()).as("nor by the commissioner on another's "
            + "answer").isEqualTo(beforeAnswer);
        assertThat(annotate(answeredByAnother, dispatch(null, "zz-mine")))
            .as("RED STATE: the commissioner's addendum to its own commission is taken")
            .containsEntry(InstanceWire.ADDRESS, address(answeredByAnother));
    }

    // -----------------------------------------------------------------------
    // Where the task stands
    // -----------------------------------------------------------------------

    @Test
    void an_addendum_is_taken_while_the_work_runs_and_refused_in_open_delivered_and_closed() {
        Map<String, Object> open = ReadWire.sent(selector, instance,
            Map.of("title", "open", TEXT, COMMISSION));
        refusedByState(open, "open");

        Map<String, Object> working = working(COMMISSION);
        SurfaceFixture.asExecutor(identity);
        Map<String, Object> asked = ReadWire.on("dispatch_ask", working, Map.of(RECEIPT,
            working.get(RECEIPT), InstanceWire.FIELDS, Map.of("questions", bundle())));
        SurfaceFixture.asConsole(identity);
        assertThat(ReadWire.fields(annotate(asked, dispatch(null, "zz-on-hold"))))
            .as("on hold, the work runs").containsEntry(InstanceWire.STATE, "on_hold");

        Map<String, Object> delivering = working(COMMISSION);
        SurfaceFixture.asExecutor(identity);
        Map<String, Object> delivered = ReadWire.on("dispatch_deliver", delivering, Map.of(
            RECEIPT, delivering.get(RECEIPT), InstanceWire.FIELDS, Map.of(TEXT, "the return")));
        SurfaceFixture.asConsole(identity);
        Map<String, Object> afterDelivery = refusedByState(delivered, "delivered");
        assertThat(String.valueOf(afterDelivery.get("message")))
            .as("the refusal names the rework that sends the answer back")
            .contains("dispatch_rework");

        Map<String, Object> closed = ReadWire.on("dispatch_withdraw",
            ReadWire.sent(selector, instance, Map.of("title", "closed", TEXT, COMMISSION)),
            Map.of());
        refusedByState(closed, "closed");
    }

    // -----------------------------------------------------------------------
    // The token, the target and the form
    // -----------------------------------------------------------------------

    @Test
    void a_stale_or_missing_token_and_a_text_the_task_lacks_are_refused_naming_their_path() {
        Map<String, Object> working = working(COMMISSION);
        Map<String, Object> older = ReadWire.head(address(working));
        Map<String, Object> head = annotate(older, dispatch(null, "zz-first"));
        Map<String, Long> before = DefinitionFixture.rowCounts();

        refused(older, dispatch(null, "zz-stale"), "CONFLICT_TOKEN_STALE");
        Map<String, Object> missing = new LinkedHashMap<>(onTheTask(head,
            dispatch(null, "zz-missing")));
        missing.remove(InstanceWire.TOKEN);
        assertThat(InstanceWire.refusal(InstanceWire.mcp(ANNOTATE, missing))
            .get(InstanceWire.REASON)).isEqualTo("CONFLICT_TOKEN_MISSING");

        refusedAt(head, dispatch("c9", "zz-no-criterion"), INVALID, "fields.criterion");
        refusedAt(head, answering("q1", "zz-no-answer"), INVALID, "fields.part");
        refusedAt(head, Map.of(PART, DISPATCH, QUESTION, "q1", TEXT, "zz-stray"), INVALID,
            "fields.question");
        refusedAt(head, Map.of(PART, ANSWER, CRITERION, "c1", QUESTION, "q1", TEXT, "zz-stray"),
            INVALID, "fields.criterion");
        refusedAt(head, Map.of(PART, ANSWER, TEXT, "zz-no-question"), "ARGUMENT_MISSING",
            "fields.question");
        refusedAt(head, Map.of(PART, "zz-part", TEXT, "zz-no-part"), INVALID, "fields.part");
        refusedAt(head, Map.of(PART, DISPATCH), "ARGUMENT_MISSING", "fields.text");
        assertThat(DefinitionFixture.rowCounts()).as("nothing was written").isEqualTo(before);

        Map<String, Object> textless = ReadWire.head(address(working(null)));
        Map<String, Long> beforeTextless = DefinitionFixture.rowCounts();
        refusedAt(textless, dispatch(null, "zz-to-nothing"), INVALID, "fields.part");
        assertThat(DefinitionFixture.rowCounts()).as("a commission without a text takes no "
            + "addendum to it").isEqualTo(beforeTextless);

        Map<String, Object> answered = answered(working(COMMISSION));
        refusedAt(answered, answering("q9", "zz-no-question"), INVALID, "fields.question");
    }

    // -----------------------------------------------------------------------
    // The key, and REST
    // -----------------------------------------------------------------------

    @Test
    void a_key_spent_on_the_same_addendum_attaches_once_and_rest_takes_the_call_alike() {
        Map<String, Object> head = ReadWire.head(address(working(COMMISSION)));
        String key = "annotate-" + InstanceWire.suffix();
        Map<String, Object> keyed = new LinkedHashMap<>(onTheTask(head,
            dispatch(null, "zz-keyed")));
        keyed.put(KEY, key);
        Map<String, Object> first = InstanceWire.answer(InstanceWire.mcp(ANNOTATE, keyed));
        Map<String, Long> before = DefinitionFixture.rowCounts();

        Map<String, Object> again = InstanceWire.answer(InstanceWire.mcp(ANNOTATE, keyed));
        assertThat(again.get(InstanceWire.TOKEN)).isEqualTo(first.get(InstanceWire.TOKEN));
        assertThat(DefinitionFixture.rowCounts()).as("the repeat attaches nothing second")
            .isEqualTo(before);
        Map<String, Object> other = new LinkedHashMap<>(keyed);
        other.put(InstanceWire.TOKEN, first.get(InstanceWire.TOKEN));
        other.put(InstanceWire.FIELDS, dispatch(null, "zz-other"));
        Response reused = InstanceWire.mcp(ANNOTATE, other);
        assertThat(InstanceWire.refusal(reused).get(InstanceWire.REASON))
            .isEqualTo("IDEMPOTENCY_KEY_REUSED");
        assertThat(reused.asString()).doesNotContain("zz-other").doesNotContain(key);
        assertThat(DefinitionFixture.rowCounts()).isEqualTo(before);

        Response overRest = given().contentType("application/json")
            .header("If-Match", "\"" + first.get(InstanceWire.TOKEN) + "\"")
            .header("Idempotency-Key", "annotate-rest-" + InstanceWire.suffix())
            .body(Map.of(InstanceWire.FIELDS, dispatch(null, "zz-over-rest")))
            .post(InstanceWire.path(address(head)) + ":annotate");
        assertThat(overRest.statusCode()).as(overRest.asString()).isEqualTo(200);
        assertThat(overRest.header("ETag")).as("the token moved on, as the entity tag")
            .doesNotContain(String.valueOf(first.get(InstanceWire.TOKEN)));
        assertThat(entries(read(ReadWire.READ_TEXT, address(head), ADDENDA)))
            .extracting(text -> text.get(TEXT))
            .containsExactly("zz-keyed", "zz-over-rest");
    }

    // -----------------------------------------------------------------------
    // What the log keeps
    // -----------------------------------------------------------------------

    @Test
    void no_log_line_carries_an_addendum() {
        List<LogRecord> lines = LogLines.of(PlatformLog.class, () -> {
            Map<String, Object> answered = answered(working(COMMISSION));
            Map<String, Object> annotated = annotate(answered, dispatch(null, "zz-logged"));
            annotate(annotated, answering("q2", "zz-logged-answer"));
            InstanceWire.refusal(InstanceWire.mcp(ANNOTATE, onTheTask(annotated,
                dispatch("c9", "zz-logged-refusal"))));
        });

        assertThat(lines).extracting(LogLines::text)
            .as("RED STATE: the capture sees the lines of the writes, so its emptiness below is "
                + "no capture that saw nothing")
            .anyMatch(line -> line.startsWith("written: ") && line.contains(ANNOTATE));
        assertThat(lines).extracting(LogLines::text).as("no line carries a text of the task")
            .noneMatch(line -> line.contains(MARK));
    }

    // -----------------------------------------------------------------------

    /**
     * A task the console sends with its commission -- the text given, or none
     * -- and two criteria, claimed by the executor; answers the claim, the
     * console the caller after.
     */
    private Map<String, Object> working(@Nullable String commission) {
        SurfaceFixture.asConsole(identity);
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("title", "a task whose work runs");
        if (commission != null) {
            fields.put(TEXT, commission);
        }
        fields.put("criteria", List.of("zz-criterion-one", "zz-criterion-two"));
        String task = address(ReadWire.sent(selector, instance, fields));
        SurfaceFixture.asExecutor(identity);
        Map<String, Object> claimed = InstanceWire.answer(InstanceWire.mcp(CLAIM,
            Map.of(InstanceWire.ADDRESS, task)));
        SurfaceFixture.asConsole(identity);
        return claimed;
    }

    /** The task asked by its holder and answered by the console; answers the answer. */
    private Map<String, Object> answered(Map<String, Object> claimed) {
        return answered(claimed, () -> SurfaceFixture.asConsole(identity));
    }

    /**
     * The task asked by its holder -- a question answered by its options
     * alone, and one in free text -- and answered by the identity given;
     * answers the answer, the console the caller after.
     */
    private Map<String, Object> answered(Map<String, Object> claimed, Runnable answerer) {
        SurfaceFixture.asExecutor(identity);
        Map<String, Object> asked = ReadWire.on("dispatch_ask", claimed, Map.of(RECEIPT,
            claimed.get(RECEIPT), InstanceWire.FIELDS, Map.of("questions", bundle())));
        answerer.run();
        Map<String, Object> answer = ReadWire.on("dispatch_answer", asked, Map.of(
            InstanceWire.FIELDS, Map.of("outcome", "answered", "answers", List.of(
                Map.of(QUESTION, "q1", "options", List.of("o1")),
                Map.of(QUESTION, "q2", TEXT, ANSWER_TEXT)))));
        SurfaceFixture.asConsole(identity);
        return answer;
    }

    private static List<Map<String, Object>> bundle() {
        return List.of(
            AskCallsIT.choice("q1", "one", List.of(AskCallsIT.option("o1", "left"),
                AskCallsIT.option("o2", "right"))),
            AskCallsIT.none("q2", QUESTION_TEXT));
    }

    /** The fields of an addendum to the commission, or to the criterion named. */
    private static Map<String, Object> dispatch(@Nullable String criterion, String text) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put(PART, DISPATCH);
        if (criterion != null) {
            fields.put(CRITERION, criterion);
        }
        fields.put(TEXT, text);
        return fields;
    }

    /** The fields of an addendum to the answer of the question named. */
    private static Map<String, Object> answering(String question, String text) {
        return Map.of(PART, ANSWER, QUESTION, question, TEXT, text);
    }

    private static Map<String, Object> onTheTask(Map<String, Object> answer,
                                                 Map<String, Object> fields) {
        return TaskWire.on(answer, Map.of(InstanceWire.FIELDS, fields));
    }

    /** An addendum on the assistant surface, under the token of the answer given; answered. */
    private static Map<String, Object> annotate(Map<String, Object> answer,
                                                Map<String, Object> fields) {
        return InstanceWire.answer(InstanceWire.mcp(ANNOTATE, onTheTask(answer, fields)));
    }

    /** An addendum refused with the code given, repeating none of its text. */
    private static Map<String, Object> refused(Map<String, Object> answer,
                                               Map<String, Object> fields, String code) {
        Response response = InstanceWire.mcp(ANNOTATE, onTheTask(answer, fields));
        Map<String, Object> refusal = InstanceWire.refusal(response);
        assertThat(refusal.get(InstanceWire.REASON)).as("%s", fields).isEqualTo(code);
        assertThat(response.asString()).as("the refusal repeats no text").doesNotContain(MARK);
        return refusal;
    }

    /** An addendum refused with the code given, naming the one path given. */
    private static void refusedAt(Map<String, Object> answer, Map<String, Object> fields,
                                  String code, String path) {
        assertThat(InstanceWire.data(refused(answer, fields, code)).get(OFFENDERS))
            .as("%s", fields).isEqualTo(List.of(path));
    }

    /** An addendum refused by the state the task stands in; answers the refusal. */
    private static Map<String, Object> refusedByState(Map<String, Object> answer, String state) {
        Map<String, Long> before = DefinitionFixture.rowCounts();
        Map<String, Object> refusal = refused(answer, dispatch(null, "zz-in-" + state),
            InstanceWire.TRANSITION_REFUSED);
        assertThat(InstanceWire.data(refusal)).as(state).containsEntry(InstanceWire.STATE, state);
        assertThat(DefinitionFixture.rowCounts()).as("nothing was written in %s", state)
            .isEqualTo(before);
        return refusal;
    }

    /** One part of the texts of a task, read on the assistant surface. */
    private static Map<String, Object> read(String tool, String task, String part) {
        return InstanceWire.answer(ReadWire.text(tool, task, part));
    }

    /** The texts of a read, each by the members this test compares. */
    private static List<Map<String, Object>> entries(Map<String, Object> read) {
        List<Map<String, Object>> compared = new ArrayList<>();
        for (Map<String, Object> text : ReadWire.texts(read)) {
            Map<String, Object> kept = new LinkedHashMap<>();
            for (String member : List.of(TYPE, SUFFIX, TEXT, CRITERION, QUESTION)) {
                if (text.get(member) != null) {
                    kept.put(member, text.get(member));
                }
            }
            compared.add(kept);
        }
        return compared;
    }

    /** One text as {@link #entries} keeps it. */
    private static Map<String, Object> entry(String type, String suffix, String text,
                                             @Nullable String criterion,
                                             @Nullable String question) {
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put(TYPE, type);
        entry.put(SUFFIX, suffix);
        entry.put(TEXT, text);
        if (criterion != null) {
            entry.put(CRITERION, criterion);
        }
        if (question != null) {
            entry.put(QUESTION, question);
        }
        return entry;
    }

    private static String address(Map<String, Object> answer) {
        return String.valueOf(answer.get(InstanceWire.ADDRESS));
    }
}
