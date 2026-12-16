/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import ai.kumbuka.dispatch.domain.DefinitionFixture;
import ai.kumbuka.dispatch.platform.PlatformFixture;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestIdentityAssociation;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The clauses of the acceptance of the design of the service that no test of the calls
 * held as the clause words them, each held here on the wire.
 *
 * <ul>
 *   <li>In an instance whose control field is written by the start and by the
 *       deliveries of three tasks, the second sent back with {@code rework}
 *       and the first and third accepted, {@code read} answers the value of
 *       the third, and while the second is delivered and not yet judged the
 *       value of the first; after each act the projection holds the value
 *       {@code read} answers, and the value rebuilt from the trace is the
 *       same.</li>
 *   <li>A trigger passed to {@code create} without a parent is answered
 *       unchanged by {@code read} of the instance.</li>
 *   <li>A reference of each kind attached to a running instance is answered
 *       by {@code read} with its kind, selects the instance in {@code query}
 *       for its kind and not for the other, and is gone from both after
 *       {@code reference_detach}, with one act each in {@code read_trace}.</li>
 *   <li>Every act the calls of the step write carries the path {@code
 *       interface} and no authentication level, and no answer of any of those
 *       calls carries {@code self_accepted}.</li>
 *   <li>The title and the input text of a start are answered unchanged, the
 *       title by {@code read}, the text by {@code read_text} to the console and
 *       by {@code read_own_text} to the holder of a task of the instance, and
 *       after every call of the course they still are.</li>
 *   <li>{@code declined} is admitted on a bundle whose every question is
 *       required and admits no text.</li>
 *   <li>A delivery that names a criterion of another commission, or an
 *       outcome label of another activity, is refused (D21).</li>
 * </ul>
 *
 * <p>Every expectation is written here: the values, titles and texts are the
 * ones this test sends, the kinds of the acts are the catalogue's, and the
 * store is read by SQL as it holds the rows, never through the mapping under
 * test.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class StepFiveAcceptanceIT {

    private static final String PREFIX = "dispatch_";
    private static final String RECEIPT = "receipt";
    private static final String FIELDS = InstanceWire.FIELDS;
    private static final String TITLE = "title";
    private static final String TEXT = "text";
    private static final String VALUES = "values";
    private static final String AMOUNT = "amount";
    private static final String KIND = "kind";
    private static final String VALUE = "value";
    private static final String ITEM = "item";
    private static final String REFERENCE = "reference";
    private static final String CRITERIA = "criteria";
    private static final String OUTCOME = "outcome";
    private static final String ACTIVITY = "activity";
    private static final String REVIEW = "review";
    private static final String REMARK = "remark";
    private static final String REASON = "reason";
    private static final String OFFENDERS = "offenders";
    private static final String INVALID = "ARGUMENT_INVALID";
    private static final String PART = "part";
    private static final String INPUT = "input";
    private static final String SELF_ACCEPTED = "self_accepted";

    @Inject TestIdentityAssociation identity;

    /** Every body an answer of the course carried, for the mark of self-acceptance. */
    private final List<String> bodies = new ArrayList<>();

    @BeforeEach
    void stage() {
        ReadWire.stage();
        bodies.clear();
    }

    // -----------------------------------------------------------------------
    // Three deliveries, read and projected
    // -----------------------------------------------------------------------

    @Test
    void read_answers_the_value_of_the_acceptances_and_the_projection_and_the_trace_agree() {
        String selector = ReadWire.plant("acceptance-three");
        SurfaceFixture.asConsole(identity);
        String instance = address(call("start", InstanceWire.startArguments(selector,
            Map.of(TITLE, "three deliveries", VALUES, Map.of(AMOUNT, 1)))));
        holds(instance, "1", "after the start");

        Map<String, Object> first = held(selector, instance, "the first");
        Map<String, Object> second = held(selector, instance, "the second");
        Map<String, Object> third = held(selector, instance, "the third");

        accept(deliver(first, 2));
        holds(instance, "2", "after the first is accepted");

        Map<String, Object> secondDelivered = deliver(second, 3);
        holds(instance, "2", "while the second is delivered and not yet judged");
        SurfaceFixture.asConsole(identity);
        call("rework", TaskWire.on(secondDelivered, Map.of(FIELDS, Map.of(REMARK, "again"))));
        holds(instance, "2", "after the second is sent back");

        accept(deliver(third, 4));
        holds(instance, "4", "after the third is accepted");
    }

    /**
     * Holds the value of {@code amount} in force: {@code read} answers it, the
     * projection holds it, and the fold of the trace gives it.
     */
    private void holds(String instance, String expected, String when) {
        SurfaceFixture.asConsole(identity);
        assertThat(readAmount(instance)).as("read %s", when).isEqualTo(expected);
        assertThat(projected(instance)).as("the projection %s holds what read answers", when)
            .isEqualTo(expected);
        assertThat(folded(instance)).as("the value rebuilt from the trace %s", when)
            .isEqualTo(expected);
    }

    @SuppressWarnings("unchecked")
    private static String readAmount(String instance) {
        List<Map<String, Object>> values = (List<Map<String, Object>>) ReadWire.fields(
            ReadWire.head(instance)).get(VALUES);
        return values.stream().filter(entry -> AMOUNT.equals(entry.get("field")))
            .map(entry -> decimal(entry.get(VALUE))).findFirst().orElse(null);
    }

    private static String projected(String instance) {
        List<Map<String, Object>> rows = InstanceWire.rows("SELECT v.number_value FROM "
            + "dispatch.instance_field_value v JOIN dispatch.control_field f "
            + "ON f.id = v.control_field_id WHERE v.instance_id = ? AND f.name = 'amount'",
            InstanceWire.instanceId(instance));
        return rows.size() == 1 ? decimal(rows.get(0).get("number_value")) : null;
    }

    /**
     * The value of {@code amount} rebuilt from the acts of the instance: the
     * value of the delivery the latest {@code accept} refers to, else the
     * start's.
     */
    private static String folded(String instance) {
        String value = null;
        for (Map<String, Object> act : InstanceWire.rows("SELECT a.kind, a.id, "
                + "a.refers_to_act_id FROM dispatch.act a WHERE a.instance_id = ? "
                + "ORDER BY a.sequence", InstanceWire.instanceId(instance))) {
            Object kind = act.get(KIND);
            if ("start".equals(kind)) {
                value = amountOf(((Number) act.get("id")).longValue());
            } else if ("accept".equals(kind)) {
                value = amountOf(((Number) act.get("refers_to_act_id")).longValue());
            }
        }
        return value;
    }

    private static String amountOf(long act) {
        List<Map<String, Object>> rows = InstanceWire.rows("SELECT v.number_value FROM "
            + "dispatch.field_value v JOIN dispatch.control_field f ON f.id = v.control_field_id "
            + "WHERE v.act_id = ? AND f.name = 'amount'", act);
        return rows.isEmpty() ? null : decimal(rows.get(0).get("number_value"));
    }

    private static String decimal(Object number) {
        return number == null ? null
            : new BigDecimal(number.toString()).stripTrailingZeros().toPlainString();
    }

    // -----------------------------------------------------------------------
    // The trigger of a create, and the references of an instance
    // -----------------------------------------------------------------------

    @Test
    void a_trigger_passed_to_create_without_a_parent_is_answered_unchanged_by_read() {
        TaskWire.Planted planted = TaskWire.plant("acceptance-trigger", REVIEW);
        SurfaceFixture.asConsole(identity);
        String task = address(call("create", TaskWire.create(planted.selector(), null,
            Map.of(TITLE, "the first task", "trigger", "zz-trigger-5101"))));
        String instance = task.substring(0, task.lastIndexOf('.'));

        assertThat(ReadWire.fields(ReadWire.head(instance)))
            .containsEntry("trigger", "zz-trigger-5101").containsEntry(TITLE, "the first task");
    }

    @Test
    void a_reference_of_each_kind_is_read_selects_in_query_and_is_gone_after_its_detach() {
        String selector = ReadWire.plant("acceptance-references");
        SurfaceFixture.asConsole(identity);
        String instance = address(call("start", InstanceWire.startArguments(selector,
            Map.of(TITLE, "references"))));
        call("reference_attach", reference(instance, ITEM, "zz-item-5102"));
        call("reference_attach", reference(instance, REFERENCE, "zz-reference-5102"));

        assertThat(ReadWire.fields(ReadWire.head(instance)).get("references"))
            .as("read answers each reference with its kind")
            .isEqualTo(List.of(Map.of(KIND, ITEM, VALUE, "zz-item-5102"),
                Map.of(KIND, REFERENCE, VALUE, "zz-reference-5102")));
        assertThat(listed(selector, "zz-item-5102", ITEM)).containsExactly(instance);
        assertThat(listed(selector, "zz-item-5102", REFERENCE))
            .as("not for the other kind").isEmpty();
        assertThat(listed(selector, "zz-reference-5102", REFERENCE)).containsExactly(instance);
        assertThat(listed(selector, "zz-reference-5102", ITEM)).isEmpty();

        call("reference_detach", reference(instance, ITEM, "zz-item-5102"));
        call("reference_detach", reference(instance, REFERENCE, "zz-reference-5102"));

        assertThat(ReadWire.fields(ReadWire.head(instance))).as("gone from read")
            .containsEntry("references", List.of());
        assertThat(listed(selector, "zz-item-5102", ITEM)).as("and from query").isEmpty();
        assertThat(listed(selector, "zz-reference-5102", REFERENCE)).isEmpty();
        assertThat(traced(instance)).as("one act each in the trace")
            .containsExactly("start", "refer", "refer", "unrefer", "unrefer");
    }

    private static Map<String, Object> reference(String instance, String kind, String value) {
        return Map.of(InstanceWire.ADDRESS, instance, FIELDS, Map.of(KIND, kind, VALUE, value));
    }

    @SuppressWarnings("unchecked")
    private List<String> listed(String selector, String reference, String kind) {
        Map<String, Object> arguments = new LinkedHashMap<>();
        arguments.put("scope", InstanceWire.SLUG);
        arguments.put("selector", selector);
        arguments.put("object", "instance");
        arguments.put(REFERENCE, reference);
        arguments.put("reference_kind", kind);
        List<Map<String, Object>> objects = (List<Map<String, Object>>) call("query", arguments)
            .get("objects");
        return objects.stream().map(entry -> String.valueOf(entry.get(InstanceWire.ADDRESS)))
            .toList();
    }

    @SuppressWarnings("unchecked")
    private List<String> traced(String instance) {
        List<Map<String, Object>> objects = (List<Map<String, Object>>) call("read_trace",
            Map.of(InstanceWire.ADDRESS, instance)).get("objects");
        return objects.stream().map(act -> String.valueOf(act.get(KIND))).toList();
    }

    // -----------------------------------------------------------------------
    // The course of every writing call
    // -----------------------------------------------------------------------

    @Test
    void every_act_of_the_course_carries_the_path_interface_and_no_answer_a_self_acceptance() {
        String selector = ReadWire.plant("acceptance-course");
        String tag = "acceptance-" + InstanceWire.suffix();
        PlatformFixture.run("INSERT INTO platform.tag (id, tenant_id, scope_id, token, "
            + "created_by) VALUES ('" + UUID.randomUUID() + "', '"
            + SubstrateDatabaseResource.TENANT_ID + "', '" + SubstrateDatabaseResource.SCOPE_ID
            + "', '" + tag + "', 'platform-fixture')");
        SurfaceFixture.asConsole(identity);
        Map<String, Object> started = call("start", InstanceWire.startArguments(selector,
            Map.of(TITLE, "zz-title-5103", INPUT, "zz-input-5103")));
        String instance = address(started);
        call("reference_attach", reference(instance, ITEM, "zz-item-5103"));
        call("reference_detach", reference(instance, ITEM, "zz-item-5103"));

        Map<String, Object> draft = call("create", TaskWire.create(selector, instance,
            Map.of(TITLE, "the worked one", ACTIVITY, REVIEW)));
        draft = call("update", TaskWire.on(draft, Map.of(FIELDS, Map.of(TEXT, "the text"))));
        Map<String, Object> task = call("send", TaskWire.on(draft, Map.of()));
        call("tag_attach", Map.of(InstanceWire.ADDRESS, address(task), FIELDS, Map.of("tag", tag)));
        call("tag_detach", Map.of(InstanceWire.ADDRESS, address(task), FIELDS, Map.of("tag", tag)));

        SurfaceFixture.asExecutor(identity);
        Map<String, Object> claimed = call("claim", Map.of(InstanceWire.ADDRESS, address(task)));
        String receipt = String.valueOf(claimed.get(RECEIPT));
        assertThat(ReadWire.texts(InstanceWire.answer(ReadWire.text(PREFIX + "read_own_text",
                address(task), INPUT))))
            .as("the holder reads the input of the instance under its own permission")
            .extracting(entry -> entry.get(TEXT)).containsExactly("zz-input-5103");
        Map<String, Object> at = holder("renew", claimed, receipt, Map.of());
        at = holder("hold", at, receipt, Map.of(REASON, "dependency"));
        at = holder("resume", at, receipt, Map.of());
        at = holder("ask", at, receipt, Map.of("questions", List.of(question("q1", true)),
            "human_required", true));
        SurfaceFixture.asConsole(identity);
        at = call("annotate", TaskWire.on(at, Map.of(FIELDS, Map.of(PART, "dispatch",
            TEXT, "an addendum"))));
        at = call("answer", TaskWire.on(at, Map.of(FIELDS, Map.of(OUTCOME, "declined"))));
        SurfaceFixture.asExecutor(identity);
        at = holder("deliver", at, receipt, Map.of(TEXT, "the return"));
        SurfaceFixture.asConsole(identity);
        at = call("rework", TaskWire.on(at, Map.of(FIELDS, Map.of(REMARK, "again"))));
        SurfaceFixture.asExecutor(identity);
        at = holder("deliver", at, receipt, Map.of(TEXT, "the return again"));
        SurfaceFixture.asConsole(identity);
        Map<String, Object> accepted = call("accept", TaskWire.on(at, Map.of()));

        Map<String, Object> other = ReadWire.sent(selector, instance, Map.of(TITLE, "another"));
        call("relate", TaskWire.on(ReadWire.head(address(accepted)), Map.of(FIELDS,
            Map.of("curated_in", address(other)))));
        call("unrelate", TaskWire.on(ReadWire.head(address(accepted)), Map.of()));
        SurfaceFixture.asExecutor(identity);
        Map<String, Object> taken = call("claim", Map.of(InstanceWire.ADDRESS, address(other)));
        String otherReceipt = String.valueOf(taken.get(RECEIPT));
        Map<String, Object> released = call("release", Map.of(InstanceWire.ADDRESS,
            address(other), RECEIPT, otherReceipt));
        taken = call("claim", Map.of(InstanceWire.ADDRESS, address(other)));
        holder("defer", taken, String.valueOf(taken.get(RECEIPT)),
            Map.of("not_before", "2001-01-01T00:00:00Z"));
        taken = call("claim", Map.of(InstanceWire.ADDRESS, address(other)));
        holder("fail", taken, String.valueOf(taken.get(RECEIPT)), Map.of(REMARK, "it failed"));

        SurfaceFixture.asConsole(identity);
        Map<String, Object> rejectable = ReadWire.sent(selector, instance, Map.of(TITLE, "x"));
        Map<String, Object> withdrawable = ReadWire.sent(selector, instance, Map.of(TITLE, "y"));
        SurfaceFixture.asExecutor(identity);
        call("reject", TaskWire.on(rejectable, Map.of(FIELDS, Map.of(REMARK, "not mine"))));
        SurfaceFixture.asConsole(identity);
        call("withdraw", TaskWire.on(withdrawable, Map.of()));
        Map<String, Object> head = ReadWire.head(instance);
        call("conclude", Map.of(InstanceWire.ADDRESS, instance, InstanceWire.TOKEN,
            head.get(InstanceWire.TOKEN), FIELDS, Map.of(TEXT, "concluded")));
        Map<String, Object> second = call("start", InstanceWire.startArguments(selector,
            Map.of(TITLE, "the second")));
        call("instance_withdraw", Map.of(InstanceWire.ADDRESS, address(second),
            InstanceWire.TOKEN, second.get(InstanceWire.TOKEN), FIELDS,
            Map.of(TEXT, "withdrawn")));
        assertThat(released).isNotNull();

        assertThat(kinds(instance, address(second)))
            .as("the course wrote an act of every kind a call of the step writes")
            .contains("start", "refer", "unrefer", "send", "tag", "untag", "claim", "renew",
                "hold", "resume", "ask", "annotate", "answer", "deliver", "rework", "accept",
                "relate", "unrelate", "release", "defer", "fail", "reject", "withdraw",
                "conclude");
        assertThat(InstanceWire.rows("SELECT kind, path, authentication_level FROM dispatch.act "
                + "WHERE instance_id IN (?, ?) AND (path <> 'interface' "
                + "OR authentication_level IS NOT NULL)", InstanceWire.instanceId(instance),
                InstanceWire.instanceId(address(second))))
            .as("every act carries the path interface and no authentication level").isEmpty();
        assertThat(bodies).as("the course read every answer").hasSizeGreaterThan(30)
            .noneMatch(body -> body.contains(SELF_ACCEPTED));

        SurfaceFixture.asConsole(identity);
        assertThat(ReadWire.fields(ReadWire.head(instance)))
            .as("the title stands as the start gave it").containsEntry(TITLE, "zz-title-5103");
        assertThat(ReadWire.texts(InstanceWire.answer(ReadWire.text(PREFIX + "read_text",
                instance, INPUT))))
            .as("and the input text").extracting(entry -> entry.get(TEXT))
            .containsExactly("zz-input-5103");
    }

    private static List<String> kinds(String first, String second) {
        return InstanceWire.rows("SELECT DISTINCT kind FROM dispatch.act WHERE instance_id IN "
                + "(?, ?)", InstanceWire.instanceId(first), InstanceWire.instanceId(second))
            .stream().map(row -> String.valueOf(row.get(KIND))).toList();
    }

    /** A holder's call with its receipt and the token of the latest answer, answered. */
    private Map<String, Object> holder(String verb, Map<String, Object> latest, String receipt,
                                       Map<String, Object> fields) {
        Map<String, Object> rest = new LinkedHashMap<>();
        rest.put(RECEIPT, receipt);
        if (!fields.isEmpty()) {
            rest.put(FIELDS, fields);
        }
        Map<String, Object> arguments = TaskWire.on(latest, rest);
        if ("release".equals(verb)) {
            arguments.remove(InstanceWire.TOKEN);
        }
        return call(verb, arguments);
    }

    // -----------------------------------------------------------------------
    // A declined bundle, and the bindings of a delivery
    // -----------------------------------------------------------------------

    @Test
    void declined_is_admitted_on_a_bundle_whose_every_question_is_required_without_text() {
        String selector = ReadWire.plant("acceptance-declined");
        SurfaceFixture.asConsole(identity);
        String instance = address(call("start", InstanceWire.startArguments(selector,
            Map.of(TITLE, "declined"))));
        Map<String, Object> task = ReadWire.sent(selector, instance, Map.of(TITLE, "asked"));
        SurfaceFixture.asExecutor(identity);
        Map<String, Object> claimed = call("claim", Map.of(InstanceWire.ADDRESS, address(task)));
        Map<String, Object> asked = holder("ask", claimed, String.valueOf(claimed.get(RECEIPT)),
            Map.of("questions", List.of(question("q1", true), question("q2", true))));

        SurfaceFixture.asConsole(identity);
        Map<String, Object> empty = InstanceWire.refusal(InstanceWire.mcp(PREFIX + "answer",
            TaskWire.on(asked, Map.of(FIELDS, Map.of(OUTCOME, "answered", "answers",
                List.of())))));
        assertThat(empty.get(REASON))
            .as("RED STATE, observed: the same bundle answered with no entry is refused, so "
                + "every question of it is required")
            .isEqualTo("ARGUMENT_MISSING");
        Map<String, Object> declined = call("answer", TaskWire.on(asked, Map.of(FIELDS,
            Map.of(OUTCOME, "declined"))));
        assertThat(ReadWire.fields(declined)).containsEntry(InstanceWire.STATE, "active");
    }

    /** A required question of selection one, of two options, that admits no text. */
    private static Map<String, Object> question(String id, boolean required) {
        return Map.of("id", id, TEXT, "Which way?", "selection", "one", "required", required,
            "options", List.of(Map.of("id", "left", "label", "Left"),
                Map.of("id", "right", "label", "Right")),
            "free_text", "not_allowed");
    }

    @Test
    void a_delivery_naming_a_criterion_of_another_commission_or_a_label_of_another_activity_is_refused() {
        DefinitionFixture plant = new DefinitionFixture(InstanceWire.TENANT, InstanceWire.SCOPE);
        String selector = "acceptance-bindings-" + InstanceWire.suffix();
        long version = plant.version(plant.selector(selector), 1, "active", true, false, false);
        long review = plant.activity(version, REVIEW, false, false, false, TEXT, false);
        long check = plant.activity(version, "check", false, false, false, TEXT, false);
        plant.activityLabel(review, "zz-own-label", 1);
        plant.activityLabel(check, "zz-other-label", 1);
        SurfaceFixture.asConsole(identity);
        String instance = TaskWire.started(selector);
        Map<String, Object> one = withCriteria(selector, instance, List.of("only one"));
        Map<String, Object> two = withCriteria(selector, instance, List.of("first", "second"));

        SurfaceFixture.asExecutor(identity);
        Map<String, Object> heldOne = call("claim", Map.of(InstanceWire.ADDRESS, address(one)));
        Map<String, Object> foreignCriterion = refusedDelivery(heldOne, Map.of(TEXT, "t",
            CRITERIA, List.of(Map.of("criterion", "c2", "status", "met"))));
        assertThat(foreignCriterion.get(REASON)).as("c2 is a criterion of the other commission")
            .isEqualTo(INVALID);
        assertThat(InstanceWire.data(foreignCriterion).get(OFFENDERS))
            .isEqualTo(List.of("fields.criteria[0].criterion"));
        Map<String, Object> foreignLabel = refusedDelivery(heldOne, Map.of(TEXT, "t",
            OUTCOME, "zz-other-label", "translation_basis", "b"));
        assertThat(foreignLabel.get(REASON)).as("a label of the other activity")
            .isEqualTo(INVALID);
        assertThat(InstanceWire.data(foreignLabel).get(OFFENDERS))
            .isEqualTo(List.of("fields.outcome"));

        Map<String, Object> heldTwo = call("claim", Map.of(InstanceWire.ADDRESS, address(two)));
        assertThat(ReadWire.fields(holder("deliver", heldTwo, String.valueOf(heldTwo.get(RECEIPT)),
                Map.of(TEXT, "t", CRITERIA, List.of(Map.of("criterion", "c2", "status", "met")),
                    OUTCOME, "zz-own-label", "translation_basis", "b"))))
            .as("RED STATE, observed: c2 on its own commission, with the label of its own "
                + "activity, is taken")
            .containsEntry(InstanceWire.STATE, "delivered");
    }

    private Map<String, Object> withCriteria(String selector, String instance,
                                             List<String> criteria) {
        Map<String, Object> draft = call("create", TaskWire.create(selector, instance,
            Map.of(TITLE, "a task", ACTIVITY, REVIEW, CRITERIA, criteria)));
        return call("send", TaskWire.on(draft, Map.of()));
    }

    private Map<String, Object> refusedDelivery(Map<String, Object> held,
                                                Map<String, Object> fields) {
        return InstanceWire.refusal(InstanceWire.mcp(PREFIX + "deliver", TaskWire.on(held,
            Map.of(RECEIPT, held.get(RECEIPT), FIELDS, fields))));
    }

    // -----------------------------------------------------------------------

    /** A task created and sent by the console and claimed by the executor; the claim's answer. */
    private Map<String, Object> held(String selector, String instance, String title) {
        SurfaceFixture.asConsole(identity);
        Map<String, Object> sent = ReadWire.sent(selector, instance, Map.of(TITLE, title));
        SurfaceFixture.asExecutor(identity);
        return call("claim", Map.of(InstanceWire.ADDRESS, address(sent)));
    }

    /** The holder's delivery of the amount given; it answers the delivery. */
    private Map<String, Object> deliver(Map<String, Object> claimed, int amount) {
        SurfaceFixture.asExecutor(identity);
        String receipt = String.valueOf(claimed.get(RECEIPT));
        Map<String, Object> latest = ReadWire.head(address(claimed));
        return holder("deliver", latest, receipt, Map.of(TEXT, "the answer",
            VALUES, Map.of(AMOUNT, amount)));
    }

    private void accept(Map<String, Object> delivered) {
        SurfaceFixture.asConsole(identity);
        call("accept", TaskWire.on(delivered, Map.of()));
    }

    /** One call of the course on the assistant surface, answered; its body kept. */
    private Map<String, Object> call(String verb, Map<String, Object> arguments) {
        Response response = InstanceWire.mcp(PREFIX + verb, arguments);
        bodies.add(response.asString());
        return InstanceWire.answer(response);
    }

    private static String address(Map<String, Object> answer) {
        return String.valueOf(answer.get(InstanceWire.ADDRESS));
    }
}
