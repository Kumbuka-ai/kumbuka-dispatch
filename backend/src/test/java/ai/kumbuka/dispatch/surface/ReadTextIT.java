/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import ai.kumbuka.dispatch.platform.PlatformFixture;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestIdentityAssociation;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code read_text} on both surfaces (REA-0010 D39): each part of a task --
 * dispatch, return, thread, addenda, input -- and each part of an instance --
 * input and return -- read with its texts in their order, and the parts and
 * values a read does not take refused on {@code part}.
 *
 * <p>Every expectation is written here from the order: a text carries its
 * type, its text and the time of the act that wrote it, and beside them only
 * the members that apply -- the suffix of an addendum, the criterion of a
 * criterion's text, the question of a question's or an answer's text, the
 * kind of the act in the thread -- and leaves every other out; {@code
 * addenda} counts the addenda that supplement the texts the part returned.
 * The draft's commission stands at the time of its last change, a sent
 * commission at its send, a return at its deliver, an input at its start and
 * the return of an instance at its conclude, each read back by SQL. No call
 * writes an addendum yet, so the addenda are planted by SQL as acts {@code
 * annotate} with their rows. A refusal names the argument concerned and never
 * the value: every value a refusal must not repeat is marked {@code zz-}.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class ReadTextIT {

    private static final String PREFIX = "dispatch_";
    private static final String TEXT_VERB = "read_text";
    private static final String ASK = "ask";
    private static final String ANSWER = "answer";
    private static final String DELIVER = "deliver";
    private static final String REWORK = "rework";
    private static final String CONCLUDE = "conclude";

    private static final String PART = "part";
    private static final String DISPATCH = "dispatch";
    private static final String RETURN = "return";
    private static final String THREAD = "thread";
    private static final String ADDENDA = "addenda";
    private static final String INPUT = "input";

    private static final String TYPE = "type";
    private static final String TEXT = "text";
    private static final String CREATED_AT = "created_at";
    private static final String SUFFIX = "suffix";
    private static final String CRITERION = "criterion";
    private static final String QUESTION = "question";
    private static final String ACT = "act";
    private static final String BASIS = "translation_basis";
    private static final String EVIDENCE = "criterion_evidence";
    private static final String REMARK = "remark";

    private static final String TITLE = "title";
    private static final String CRITERIA = "criteria";
    private static final String RECEIPT = "receipt";
    private static final String OUTCOME = "outcome";
    private static final String OPTIONS = "options";
    private static final String OFFENDERS = "offenders";
    private static final String INVALID = "ARGUMENT_INVALID";
    private static final String CONTENT = "content";
    private static final String ELICITATION_CONTENT = "elicitation_content";

    private static final String AN_INSTANCE = "an instance";
    private static final String COMMISSION = "the commission";
    private static final String FIRST_CRITERION = "the first criterion";
    private static final String SECOND_CRITERION = "the second criterion";
    private static final String FIRST_QUESTION = "the first question";
    private static final String SECOND_QUESTION = "the second question";
    private static final String C1 = "c1";
    private static final String C2 = "c2";
    private static final String Q1 = "q1";
    private static final String Q2 = "q2";
    private static final String Q3 = "q3";
    private static final String Q4 = "q4";
    private static final String O1 = "o1";

    private static final String MARK = "zz-";
    private static final String INPUT_TEXT = "zz-input-7301";
    private static final String UNKNOWN_PART = "zz-part-7301";

    @Inject TestIdentityAssociation identity;

    private String selector;

    @BeforeEach
    void stage() {
        PlatformFixture.grantDirectoryAccess();
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        selector = ReadWire.plant("read-text");
    }

    // -----------------------------------------------------------------------
    // dispatch
    // -----------------------------------------------------------------------

    @Test
    void dispatch_of_a_draft_is_its_commission_then_each_criterion_at_its_last_change() {
        Map<String, Object> draft = ReadWire.drafted(selector, instance(),
            commission(List.of(FIRST_CRITERION, SECOND_CRITERION)));
        String task = address(draft);

        Map<String, Object> read = read(task, DISPATCH);

        assertTexts(read, task, DISPATCH, List.of(entry(DISPATCH, COMMISSION),
            entry(CRITERION, FIRST_CRITERION, CRITERION, C1),
            entry(CRITERION, SECOND_CRITERION, CRITERION, C2)));
        assertThat(createdAt(read)).as("each at the draft's last change")
            .containsOnly(at(InstanceWire.rows("SELECT changed_at AS at FROM dispatch.draft "
                + "WHERE task_id = ?", TaskWire.taskId(task))));
        assertThat(createdAt(read)).as("which is the draft's conflict token")
            .containsOnly(Instant.parse(InstanceWire.token(draft)));
        assertThat(read.get(ADDENDA)).isEqualTo(0);
    }

    @Test
    void dispatch_of_a_sent_task_is_the_commission_of_its_send_and_counts_its_addenda() {
        String task = address(ReadWire.sent(selector, instance(),
            commission(List.of(FIRST_CRITERION, SECOND_CRITERION))));
        List<Map<String, Object>> expected = List.of(entry(DISPATCH, COMMISSION),
            entry(CRITERION, FIRST_CRITERION, CRITERION, C1),
            entry(CRITERION, SECOND_CRITERION, CRITERION, C2));

        Map<String, Object> read = read(task, DISPATCH);
        assertTexts(read, task, DISPATCH, expected);
        assertThat(createdAt(read)).as("each at the time of the send act")
            .containsOnly(actAt(task, "send"));
        assertThat(read.get(ADDENDA)).as("no addendum yet").isEqualTo(0);

        long supplemented = commissionContent(task);
        addendum(task, CONTENT, supplemented, "the first addendum");
        addendum(task, CONTENT, supplemented, "the second addendum");

        Map<String, Object> again = read(task, DISPATCH);
        assertTexts(again, task, DISPATCH, expected);
        assertThat(again.get(ADDENDA)).as("two addenda supplement the commission read")
            .isEqualTo(2);
    }

    // -----------------------------------------------------------------------
    // thread
    // -----------------------------------------------------------------------

    @Test
    void thread_is_two_rounds_of_questions_and_answers_the_return_sent_back_and_the_remark() {
        String task = address(ReadWire.sent(selector, instance(), commission(List.of())));
        Map<String, Object> held = claimed(task);
        String receipt = String.valueOf(held.get(RECEIPT));

        Map<String, Object> latest = asked(held, receipt,
            List.of(question(Q1, FIRST_QUESTION), question(Q2, SECOND_QUESTION)));
        latest = answered(latest, Q1, "the first answer", Q2);
        latest = asked(latest, receipt,
            List.of(question(Q3, "the third question"), question(Q4, "the fourth question")));
        latest = answered(latest, Q3, "the second answer", Q4);
        latest = act(InstanceWire.EXECUTOR, DELIVER, latest, Map.of(RECEIPT, receipt,
            InstanceWire.FIELDS, Map.of(TEXT, "the earlier return")));
        act(InstanceWire.CONSOLE, REWORK, latest, Map.of(InstanceWire.FIELDS,
            Map.of(REMARK, "the rework remark")));

        assertTexts(read(task, THREAD), task, THREAD, List.of(
            entry(QUESTION, FIRST_QUESTION, QUESTION, Q1, ACT, ASK),
            entry(QUESTION, SECOND_QUESTION, QUESTION, Q2, ACT, ASK),
            entry(ANSWER, "the first answer", QUESTION, Q1, ACT, ANSWER),
            entry(QUESTION, "the third question", QUESTION, Q3, ACT, ASK),
            entry(QUESTION, "the fourth question", QUESTION, Q4, ACT, ASK),
            entry(ANSWER, "the second answer", QUESTION, Q3, ACT, ANSWER),
            entry(RETURN, "the earlier return", ACT, DELIVER),
            entry(REMARK, "the rework remark", ACT, REWORK)));
    }

    // -----------------------------------------------------------------------
    // addenda
    // -----------------------------------------------------------------------

    @Test
    void addenda_are_every_addendum_in_act_order_typed_and_lettered_per_supplemented_text() {
        String task = address(ReadWire.sent(selector, instance(), commission(List.of())));
        Map<String, Object> held = claimed(task);
        asked(held, String.valueOf(held.get(RECEIPT)),
            List.of(question(Q1, FIRST_QUESTION), question(Q2, SECOND_QUESTION)));
        long supplemented = commissionContent(task);
        long questionText = InstanceWire.single("SELECT e.id FROM dispatch.elicitation_content e "
            + "JOIN dispatch.elicitation_question q ON q.id = e.question_id "
            + "JOIN dispatch.act a ON a.id = e.act_id "
            + "WHERE a.task_id = ? AND e.kind = 'question' AND q.identifier = ?",
            TaskWire.taskId(task), Q2);

        addendum(task, CONTENT, supplemented, "the first addendum to the commission");
        addendum(task, ELICITATION_CONTENT, questionText, "the addendum to the question");
        addendum(task, CONTENT, supplemented, "the second addendum to the commission");

        assertTexts(read(task, ADDENDA), task, ADDENDA, List.of(
            entry(DISPATCH, "the first addendum to the commission", SUFFIX, "a"),
            entry(QUESTION, "the addendum to the question", SUFFIX, "a", QUESTION, Q2),
            entry(DISPATCH, "the second addendum to the commission", SUFFIX, "b")));
        assertThat(read(task, DISPATCH).get(ADDENDA))
            .as("two addenda supplement the commission").isEqualTo(2);
        assertThat(read(task, THREAD).get(ADDENDA))
            .as("one supplements a question text of the thread").isEqualTo(1);
    }

    // -----------------------------------------------------------------------
    // return
    // -----------------------------------------------------------------------

    @Test
    void return_is_the_pending_delivery_none_after_a_rework_and_then_the_accepted_one() {
        String task = address(ReadWire.sent(selector, instance(),
            commission(List.of(FIRST_CRITERION))));
        Map<String, Object> held = claimed(task);
        String receipt = String.valueOf(held.get(RECEIPT));

        Map<String, Object> first = act(InstanceWire.EXECUTOR, DELIVER, held,
            Map.of(RECEIPT, receipt, InstanceWire.FIELDS, Map.of(TEXT, "the first return",
                BASIS, "the first basis", OUTCOME, ReadWire.LABEL,
                CRITERIA, List.of(report("the first evidence")))));
        Map<String, Object> pending = read(task, RETURN);
        assertTexts(pending, task, RETURN, List.of(entry(RETURN, "the first return"),
            entry(BASIS, "the first basis"),
            entry(EVIDENCE, "the first evidence", CRITERION, C1)));
        assertThat(createdAt(pending)).as("each at the time of the deliver act")
            .containsOnly(actAt(task, DELIVER));

        Map<String, Object> reworked = act(InstanceWire.CONSOLE, REWORK, first,
            Map.of(InstanceWire.FIELDS, Map.of(REMARK, "again")));
        assertTexts(read(task, RETURN), task, RETURN, List.of());

        Map<String, Object> second = act(InstanceWire.EXECUTOR, DELIVER, reworked,
            Map.of(RECEIPT, receipt, InstanceWire.FIELDS, Map.of(TEXT, "the second return",
                CRITERIA, List.of(report("the second evidence")))));
        act(InstanceWire.CONSOLE, "accept", second, Map.of());
        assertTexts(read(task, RETURN), task, RETURN, List.of(entry(RETURN, "the second return"),
            entry(EVIDENCE, "the second evidence", CRITERION, C1)));
    }

    // -----------------------------------------------------------------------
    // input, and the return of an instance
    // -----------------------------------------------------------------------

    @Test
    void input_is_the_input_of_the_instance_read_on_its_task_and_on_the_instance() {
        String instance = address(ReadWire.started(selector,
            Map.of(TITLE, AN_INSTANCE, INPUT, INPUT_TEXT)));
        String task = address(ReadWire.sent(selector, instance, commission(List.of())));
        Instant started = instanceActAt(instance, "start");

        for (String object : List.of(task, instance)) {
            Map<String, Object> read = read(object, INPUT);
            assertTexts(read, object, INPUT, List.of(entry(INPUT, INPUT_TEXT)));
            assertThat(createdAt(read)).as("at the time of the start act")
                .containsExactly(started);
        }
        Response overRest = ReadWire.rest(task, TEXT_VERB, Map.of(PART, INPUT));
        assertThat(overRest.statusCode()).as(overRest.asString()).isEqualTo(200);
        assertThat(overRest.jsonPath().getList("texts.text", String.class))
            .containsExactly(INPUT_TEXT);
    }

    @Test
    void return_of_an_instance_is_the_return_of_its_conclude_then_its_basis() {
        Map<String, Object> started = ReadWire.started(selector, Map.of(TITLE, AN_INSTANCE));
        String instance = address(started);
        InstanceWire.answer(InstanceWire.mcp(PREFIX + CONCLUDE, Map.of(InstanceWire.ADDRESS,
            instance, InstanceWire.TOKEN, InstanceWire.token(started), InstanceWire.FIELDS,
            Map.of(TEXT, "the instance return", OUTCOME, ReadWire.LABEL,
                BASIS, "the instance basis"))));

        Map<String, Object> read = read(instance, RETURN);

        assertTexts(read, instance, RETURN, List.of(entry(RETURN, "the instance return"),
            entry(BASIS, "the instance basis")));
        assertThat(createdAt(read)).as("each at the time of the conclude act")
            .containsOnly(instanceActAt(instance, CONCLUDE));
    }

    // -----------------------------------------------------------------------
    // Refusals of the part
    // -----------------------------------------------------------------------

    @Test
    void a_part_an_instance_does_not_carry_is_refused_on_part_without_naming_it() {
        String instance = address(ReadWire.started(selector,
            Map.of(TITLE, AN_INSTANCE, INPUT, INPUT_TEXT)));

        for (String part : List.of(THREAD, DISPATCH, ADDENDA)) {
            Map<String, Object> refusal = InstanceWire.refusal(
                ReadWire.text(ReadWire.READ_TEXT, instance, part));
            assertThat(refusal.get(InstanceWire.REASON)).as(part).isEqualTo(INVALID);
            assertThat(InstanceWire.data(refusal).get(OFFENDERS)).as(part)
                .isEqualTo(List.of(PART));
            assertThat(String.valueOf(refusal.get("message")))
                .as("the message does not name %s back", part)
                .doesNotContainPattern("\\b" + part + "\\b");
            assertThat(InstanceWire.data(refusal).values()).as(part).doesNotContain(part);
        }
        Response overRest = ReadWire.rest(instance, TEXT_VERB, Map.of(PART, THREAD));
        assertThat(overRest.statusCode()).isEqualTo(400);
        assertThat(overRest.jsonPath().getString(InstanceWire.REASON)).isEqualTo(INVALID);
        assertThat(overRest.jsonPath().getList("data.offenders", String.class))
            .containsExactly(PART);
        assertThat(overRest.asString()).doesNotContain(THREAD).doesNotContain(INPUT_TEXT);

        assertThat(ReadWire.texts(read(instance, INPUT))).extracting(text -> text.get(TEXT))
            .as("RED STATE, observed: a part the instance carries is read at the same address")
            .containsExactly(INPUT_TEXT);
    }

    @Test
    void an_unknown_or_missing_part_is_refused_on_part_on_both_surfaces_without_the_value() {
        String task = address(ReadWire.sent(selector, instance(), commission(List.of())));

        Response overMcp = ReadWire.text(ReadWire.READ_TEXT, task, UNKNOWN_PART);
        Map<String, Object> refusal = InstanceWire.refusal(overMcp);
        assertThat(refusal.get(InstanceWire.REASON)).isEqualTo(INVALID);
        assertThat(InstanceWire.data(refusal).get(OFFENDERS)).isEqualTo(List.of(PART));
        assertThat(overMcp.asString()).as("the value is not repeated").doesNotContain(MARK);

        Response overRest = ReadWire.rest(task, TEXT_VERB, Map.of(PART, UNKNOWN_PART));
        assertThat(overRest.statusCode()).isEqualTo(400);
        assertThat(overRest.jsonPath().getString(InstanceWire.REASON)).isEqualTo(INVALID);
        assertThat(overRest.jsonPath().getList("data.offenders", String.class))
            .containsExactly(PART);
        assertThat(overRest.asString()).as("the value is not repeated").doesNotContain(MARK);

        Map<String, Object> missing = InstanceWire.refusal(InstanceWire.mcp(ReadWire.READ_TEXT,
            Map.of(InstanceWire.ADDRESS, task)));
        assertThat(missing.get(InstanceWire.REASON)).isEqualTo("ARGUMENT_MISSING");
        assertThat(InstanceWire.data(missing).get(OFFENDERS)).isEqualTo(List.of(PART));

        assertThat(ReadWire.texts(read(task, DISPATCH))).extracting(text -> text.get(TEXT))
            .as("RED STATE, observed: a part of the values is read on the same task")
            .containsExactly(COMMISSION);
    }

    // -----------------------------------------------------------------------

    /** An instance of the planted selector, started by the console; answers its address. */
    private String instance() {
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        return address(ReadWire.started(selector, Map.of(TITLE, AN_INSTANCE)));
    }

    /** The fields of a task's commission: its title, its text and the criteria given. */
    private static Map<String, Object> commission(List<String> criteria) {
        return Map.of(TITLE, "a task", TEXT, COMMISSION, CRITERIA, criteria);
    }

    /** The task claimed by the executor; answers the claim's answer. */
    private Map<String, Object> claimed(String task) {
        InstanceWire.as(identity, InstanceWire.EXECUTOR);
        return InstanceWire.answer(InstanceWire.mcp(PREFIX + "claim",
            Map.of(InstanceWire.ADDRESS, task)));
    }

    /** One call on the task of the latest answer, by the role given, under that answer's token. */
    private Map<String, Object> act(String role, String verb, Map<String, Object> latest,
                                    Map<String, Object> rest) {
        InstanceWire.as(identity, role);
        return ReadWire.on(PREFIX + verb, latest, rest);
    }

    /** The holder asks the questions given; answers the ask's answer. */
    private Map<String, Object> asked(Map<String, Object> latest, String receipt,
                                      List<Map<String, Object>> questions) {
        return act(InstanceWire.EXECUTOR, ASK, latest, Map.of(RECEIPT, receipt,
            InstanceWire.FIELDS, Map.of("questions", questions, "human_required", false)));
    }

    /**
     * The console answers the two questions of a round: the one named first
     * with an option and the text given, the other with an option alone.
     */
    private Map<String, Object> answered(Map<String, Object> latest, String withText,
                                         String text, String withoutText) {
        return act(InstanceWire.CONSOLE, ANSWER, latest, Map.of(InstanceWire.FIELDS,
            Map.of(OUTCOME, "answered", "answers", List.of(
                Map.of(QUESTION, withText, OPTIONS, List.of(O1), TEXT, text),
                Map.of(QUESTION, withoutText, OPTIONS, List.of(O1))))));
    }

    /** A required question of one of two options, free text allowed, with the text given. */
    private static Map<String, Object> question(String id, String text) {
        Map<String, Object> question = AskCallsIT.with(AskCallsIT.choice(id, "one", List.of(
            AskCallsIT.option(O1, "the first option"), AskCallsIT.option("o2",
                "the second option"))), TEXT, text);
        question.put("required", true);
        question.put("free_text", "allowed");
        return question;
    }

    /** A report on the criterion c1, met, with the evidence given. */
    private static Map<String, Object> report(String evidence) {
        return Map.of(CRITERION, C1, "status", "met", "evidence", evidence);
    }

    /** {@code read_text} of one part by the console, answered. */
    private Map<String, Object> read(String address, String part) {
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        return InstanceWire.answer(ReadWire.text(ReadWire.READ_TEXT, address, part));
    }

    /**
     * An answer of {@code read_text} of the object and the part given, its
     * texts exactly the ones expected in their order: each with the members
     * expected and none other, beside the time it carries.
     */
    private static void assertTexts(Map<String, Object> read, String address, String part,
                                    List<Map<String, Object>> expected) {
        assertThat(read).containsEntry(InstanceWire.ADDRESS, address).containsEntry(PART, part);
        List<Map<String, Object>> texts = ReadWire.texts(read);
        assertThat(texts).as("every text carries the time of the act that wrote it")
            .allSatisfy(text -> assertThat(text).containsKey(CREATED_AT));
        assertThat(texts.stream().map(ReadTextIT::withoutTime).toList())
            .as("the texts of %s in their order, each with its members alone", part)
            .containsExactlyElementsOf(expected);
    }

    private static Map<String, Object> withoutTime(Map<String, Object> text) {
        Map<String, Object> members = new LinkedHashMap<>(text);
        members.remove(CREATED_AT);
        return members;
    }

    /** An expected text: its type, its text, and the further members given as name, value. */
    private static Map<String, Object> entry(String type, String text, String... members) {
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put(TYPE, type);
        entry.put(TEXT, text);
        for (int i = 0; i < members.length; i += 2) {
            entry.put(members[i], members[i + 1]);
        }
        return entry;
    }

    /** The times the texts of an answer carry, in their order. */
    private static List<Instant> createdAt(Map<String, Object> read) {
        return ReadWire.texts(read).stream()
            .map(text -> Instant.parse(String.valueOf(text.get(CREATED_AT))))
            .toList();
    }

    /** The time of the youngest act of the kind given on a task, read by SQL. */
    private static Instant actAt(String task, String kind) {
        return at(InstanceWire.rows("SELECT max(at) AS at FROM dispatch.act "
            + "WHERE task_id = ? AND kind = ?", TaskWire.taskId(task), kind));
    }

    /** The time of the youngest act of the kind given on an instance itself, read by SQL. */
    private static Instant instanceActAt(String instance, String kind) {
        return at(InstanceWire.rows("SELECT max(at) AS at FROM dispatch.act "
            + "WHERE instance_id = ? AND task_id IS NULL AND kind = ?",
            InstanceWire.instanceId(instance), kind));
    }

    private static Instant at(List<Map<String, Object>> rows) {
        return ((Timestamp) rows.get(0).get("at")).toInstant();
    }

    /** The surrogate of the commission text a task's send wrote. */
    private static long commissionContent(String task) {
        return InstanceWire.single("SELECT c.id FROM dispatch.content c JOIN dispatch.act a "
            + "ON a.id = c.act_id WHERE a.task_id = ? AND c.kind = 'commission'",
            TaskWire.taskId(task));
    }

    /**
     * An addendum planted by SQL, as no call writes one yet: an act {@code
     * annotate} on the task after its last act, in the task's state, and a row
     * of the table given that supplements the text given.
     */
    private static void addendum(String task, String table, long supplements, String body) {
        long annotate = InstanceWire.single("INSERT INTO dispatch.act (tenant_id, scope_id, "
            + "instance_id, sequence, task_id, kind, actor_subject, permission, path, at, "
            + "to_state) SELECT tenant_id, scope_id, instance_id, (SELECT max(a.sequence) + 1 "
            + "FROM dispatch.act a WHERE a.instance_id = t.instance_id), id, 'annotate', "
            + "'zz-annotator', 'dispatch.task.commission', 'interface', clock_timestamp(), state "
            + "FROM dispatch.task t WHERE id = ? RETURNING id", TaskWire.taskId(task));
        InstanceWire.single("INSERT INTO dispatch." + table + " (tenant_id, scope_id, act_id, "
            + "kind, supplements_content_id, media_type, body) SELECT tenant_id, scope_id, id, "
            + "'addendum', ?, 'text/plain', ? FROM dispatch.act WHERE id = ? RETURNING id",
            supplements, body, annotate);
    }

    private static String address(Map<String, Object> answer) {
        return String.valueOf(answer.get(InstanceWire.ADDRESS));
    }
}
