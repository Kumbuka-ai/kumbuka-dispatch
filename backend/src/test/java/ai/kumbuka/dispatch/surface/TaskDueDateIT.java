/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import ai.kumbuka.dispatch.domain.SettableClock;
import ai.kumbuka.dispatch.platform.PlatformFixture;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.test.security.TestIdentityAssociation;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The due date of a task on the wire (REQ-0223, REA-0010 D47 N2, N3): a
 * calendar day {@code YYYY-MM-DD} a create names under {@code fields} and an
 * update changes or empties while the task is a draft; {@code read} and the
 * entries of {@code query} answer it, and leave it out where none is set; the
 * service derives none. {@code query} of tasks narrows by {@code due_until},
 * the tasks due on or before a day, and by {@code overdue=true}, the tasks not
 * closed that are due before the current day in UTC by the service's clock,
 * which this test sets.
 *
 * <p>Every expectation is written here from the order: the days, the clock,
 * and which task each filter admits, in the order of the address. A value out
 * of form is refused as {@code ARGUMENT_INVALID} naming the argument and never
 * the value, and nothing is written.
 */
@QuarkusTest
@TestProfile(SettableClock.Profile.class)
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class TaskDueDateIT {

    private static final String DUE_DATE = "due_date";
    private static final String DUE_UNTIL = "due_until";
    private static final String OVERDUE = "overdue";
    private static final String REVIEW = "review";
    private static final String QUERY = "dispatch_query";
    private static final String REASON = "reason";
    private static final String OFFENDERS = "offenders";
    private static final String ARGUMENT_INVALID = "ARGUMENT_INVALID";
    private static final String DUE_DATE_PATH = "fields.due_date";
    private static final String DAY_BEFORE = "2031-03-03";
    private static final String TODAY = "2031-03-04";
    private static final String DAY_AFTER = "2031-03-05";

    /**
     * The wrong values no refusal could carry by chance, so that their absence
     * from it says the value was not given back; true, false and yes are words
     * an envelope may carry of its own.
     */
    private static final List<String> ECHOABLE = List.of("2026-02-30", "heute");

    /** The service's clock: the fourth of March 2031, early in the morning in UTC. */
    private static final Instant MORNING = Instant.parse("2031-03-04T05:06:07Z");

    @Inject TestIdentityAssociation identity;
    @Inject SettableClock clock;

    private String selector;
    private String instance;

    @BeforeEach
    void stage() {
        PlatformFixture.grantDirectoryAccess();
        clock.set(MORNING);
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        selector = TaskWire.plant("due-date", REVIEW).selector();
        instance = TaskWire.started(selector);
    }

    // -----------------------------------------------------------------------
    // create, update, read
    // -----------------------------------------------------------------------

    @Test
    void a_create_with_a_due_date_carries_exactly_it_and_one_without_carries_none() {
        Map<String, Object> dated = drafted("2031-04-01");
        assertThat(head(dated)).as("the read answers the day the create named")
            .containsEntry(DUE_DATE, "2031-04-01");
        assertThat(stored(dated)).as("as the store holds it").isEqualTo("2031-04-01");

        Map<String, Object> undated = drafted(null);
        assertThat(head(undated)).as("a task whose create names none carries none")
            .doesNotContainKey(DUE_DATE);
        assertThat(stored(undated)).as("and the service derives none").isNull();
    }

    @Test
    void an_update_of_the_draft_sets_and_empties_it_and_outside_the_draft_is_refused() {
        Map<String, Object> draft = drafted(null);
        Map<String, Object> set = update(draft, Map.of(InstanceWire.FIELDS,
            Map.of(DUE_DATE, DAY_AFTER)));
        assertThat(head(set)).containsEntry(DUE_DATE, DAY_AFTER);
        assertThat(set.get(InstanceWire.TOKEN)).as("the change moves the token on")
            .isNotEqualTo(draft.get(InstanceWire.TOKEN));

        Map<String, Object> changed = update(set, Map.of(InstanceWire.FIELDS,
            Map.of(DUE_DATE, TODAY)));
        assertThat(head(changed)).containsEntry(DUE_DATE, TODAY);

        Map<String, Object> cleared = update(changed, Map.of("clear", List.of(DUE_DATE_PATH)));
        assertThat(head(cleared)).as("cleared by the clear of C7.7").doesNotContainKey(DUE_DATE);
        assertThat(stored(cleared)).isNull();

        Response both = InstanceWire.mcp(TaskWire.UPDATE, TaskWire.on(cleared, Map.of(
            "clear", List.of(DUE_DATE_PATH), InstanceWire.FIELDS, Map.of(DUE_DATE, TODAY))));
        assertRefused(both, ARGUMENT_INVALID, DUE_DATE_PATH);

        Map<String, Object> dated = update(cleared, Map.of(InstanceWire.FIELDS,
            Map.of(DUE_DATE, DAY_BEFORE)));
        Map<String, Object> sent = InstanceWire.answer(InstanceWire.mcp(TaskWire.SEND,
            TaskWire.on(dated, Map.of())));
        assertThat(head(sent)).as("the sent task keeps its day").containsEntry(DUE_DATE,
            DAY_BEFORE);
        Response late = InstanceWire.mcp(TaskWire.UPDATE, TaskWire.on(sent, Map.of(
            InstanceWire.FIELDS, Map.of(DUE_DATE, DAY_AFTER))));
        assertThat(InstanceWire.refusal(late).get(REASON)).as("an update outside the draft")
            .isEqualTo(InstanceWire.TRANSITION_REFUSED);
        assertThat(stored(sent)).as("and the day stays").isEqualTo(DAY_BEFORE);
    }

    @Test
    void a_due_date_out_of_form_is_refused_on_create_and_update_naming_the_field() {
        long tasks = tasksOfTheInstance();
        for (String value : List.of("2026-02-30", "heute", "2026-2-3", "20260203",
                "2026-02-03T00:00:00Z", "0000-01-01")) {
            Map<String, Object> fields = new LinkedHashMap<>();
            fields.put("title", "a task");
            fields.put(DUE_DATE, value);
            Response refused = InstanceWire.mcp(TaskWire.CREATE,
                TaskWire.create(selector, instance, fields));
            assertRefused(refused, ARGUMENT_INVALID, DUE_DATE_PATH);
            assertThat(refused.asString()).as("[%s]: never the value", value)
                .doesNotContain(value);
            assertThat(tasksOfTheInstance()).as("[%s]: no task is created", value)
                .isEqualTo(tasks);
        }
        Response number = InstanceWire.mcp(TaskWire.CREATE, TaskWire.create(selector, instance,
            Map.of("title", "a task", DUE_DATE, 20260203)));
        assertRefused(number, ARGUMENT_INVALID, DUE_DATE_PATH);

        Map<String, Object> draft = drafted(TODAY);
        Response update = InstanceWire.mcp(TaskWire.UPDATE, TaskWire.on(draft, Map.of(
            InstanceWire.FIELDS, Map.of(DUE_DATE, "2026-02-30"))));
        assertRefused(update, ARGUMENT_INVALID, DUE_DATE_PATH);
        assertThat(stored(draft)).as("the refused update changes nothing").isEqualTo(TODAY);
        assertThat(tasksOfTheInstance())
            .as("RED STATE, observed: the same create with a day in form is taken")
            .isEqualTo(tasks + 1);
    }

    // -----------------------------------------------------------------------
    // query
    // -----------------------------------------------------------------------

    @Test
    void due_until_admits_exactly_the_tasks_due_on_or_before_the_day_the_day_included() {
        String before = address(drafted(DAY_BEFORE));
        String today = address(drafted(TODAY));
        String after = address(drafted(DAY_AFTER));
        drafted(null);
        String sentToday = address(sent(TODAY));

        assertThat(listed(Map.of(DUE_UNTIL, TODAY)))
            .as("the day before and the day itself, never the day after or a task without one")
            .containsExactly(before, today, sentToday);
        assertThat(listed(Map.of(DUE_UNTIL, DAY_BEFORE))).containsExactly(before);
        assertThat(listed(Map.of(DUE_UNTIL, "2031-03-02"))).isEmpty();
        assertThat(listed(Map.of(DUE_UNTIL, DAY_AFTER)))
            .containsExactly(before, today, after, sentToday);
        assertThat(listed(Map.of(DUE_UNTIL, TODAY, "state", "open")))
            .as("combined with a filter of D40").containsExactly(sentToday);
    }

    @Test
    void overdue_admits_the_unclosed_tasks_due_before_the_current_day_in_utc() {
        String overdueOpen = address(sent(DAY_BEFORE));
        String dueToday = address(sent(TODAY));
        Map<String, Object> closedLate = sent("2031-03-01");
        InstanceWire.answer(InstanceWire.mcp("dispatch_withdraw", TaskWire.on(closedLate,
            Map.of())));
        sent(null);
        String overdueDraft = address(drafted("2031-03-02"));

        Map<String, Object> overdue = Map.of(OVERDUE, "true");
        assertThat(listed(overdue))
            .as("not closed and due before %s; the task due today and the closed one stay out",
                TODAY)
            .containsExactly(overdueOpen, overdueDraft);

        clock.set(Instant.parse("2031-03-04T23:59:59Z"));
        assertThat(listed(overdue)).as("the day is the day in UTC, until its last second")
            .containsExactly(overdueOpen, overdueDraft);

        clock.set(Instant.parse("2031-03-05T00:00:00Z"));
        assertThat(listed(overdue))
            .as("RED STATE, observed: on the next day by the service's clock the task due "
                + "today is overdue as well, so the filter reads that clock")
            .containsExactly(overdueOpen, dueToday, overdueDraft);
        assertThat(listed(Map.of(OVERDUE, "true", DUE_UNTIL, "2031-03-02")))
            .as("combined with due_until").containsExactly(overdueDraft);
    }

    @Test
    void an_entry_of_query_carries_the_due_date_and_leaves_it_out_where_none_is_set() {
        String dated = address(sent(TODAY));
        String undated = address(sent(null));
        Map<String, Object> page = InstanceWire.answer(InstanceWire.mcp(QUERY,
            arguments(Map.of())));
        assertThat(ReadWire.fields(entry(page, dated))).containsEntry(DUE_DATE, TODAY);
        assertThat(ReadWire.fields(entry(page, undated))).doesNotContainKey(DUE_DATE);
    }

    @Test
    void a_filter_value_out_of_form_is_refused_on_both_surfaces_naming_the_filter() {
        for (Map.Entry<String, String> wrong : List.of(Map.entry(DUE_UNTIL, "2026-02-30"),
                Map.entry(DUE_UNTIL, "heute"), Map.entry(OVERDUE, "yes"),
                Map.entry(OVERDUE, "false"))) {
            Map<String, Object> narrowed = Map.of(wrong.getKey(), wrong.getValue());
            Response overMcp = InstanceWire.mcp(QUERY, arguments(narrowed));
            assertRefused(overMcp, ARGUMENT_INVALID, wrong.getKey());
            Response overRest = rest(narrowed);
            assertThat(overRest.statusCode()).as("%s over REST", wrong).isEqualTo(400);
            assertThat(overRest.jsonPath().getString(REASON)).isEqualTo(ARGUMENT_INVALID);
            assertThat(overRest.jsonPath().getList("data.offenders"))
                .containsExactly(wrong.getKey());
            if (ECHOABLE.contains(wrong.getValue())) {
                assertThat(overMcp.asString()).as("%s: never the value", wrong)
                    .doesNotContain(wrong.getValue());
                assertThat(overRest.asString()).doesNotContain(wrong.getValue());
            }
        }
        Response ofInstances = InstanceWire.mcp(QUERY, arguments(Map.of("object", "instance",
            DUE_UNTIL, TODAY)));
        assertRefused(ofInstances, ARGUMENT_INVALID, DUE_UNTIL);
        assertThat(rest(Map.of(DUE_UNTIL, TODAY, OVERDUE, "true")).statusCode())
            .as("RED STATE, observed: the two filters in form are taken").isEqualTo(200);
    }

    // -----------------------------------------------------------------------

    /** A draft of review in the instance, with the due date given or none; answers it. */
    private Map<String, Object> drafted(@Nullable String dueDate) {
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("title", "a task with a day");
        fields.put("activity", REVIEW);
        if (dueDate != null) {
            fields.put(DUE_DATE, dueDate);
        }
        return InstanceWire.answer(InstanceWire.mcp(TaskWire.CREATE,
            TaskWire.create(selector, instance, fields)));
    }

    /** A task drafted with the due date given and sent; answers the send. */
    private Map<String, Object> sent(@Nullable String dueDate) {
        return InstanceWire.answer(InstanceWire.mcp(TaskWire.SEND,
            TaskWire.on(drafted(dueDate), Map.of())));
    }

    private Map<String, Object> update(Map<String, Object> draft, Map<String, Object> rest) {
        return InstanceWire.answer(InstanceWire.mcp(TaskWire.UPDATE, TaskWire.on(draft, rest)));
    }

    /** The fields {@code dispatch_read} answers for the task of an answer. */
    private static Map<String, Object> head(Map<String, Object> answer) {
        return ReadWire.fields(ReadWire.head(address(answer)));
    }

    /** The due date of the task of an answer as the store holds it, as text; absent where none. */
    private static @Nullable Object stored(Map<String, Object> answer) {
        return InstanceWire.rows("SELECT due_date::text AS due FROM dispatch.task WHERE id = ?",
            TaskWire.taskId(address(answer))).get(0).get("due");
    }

    private long tasksOfTheInstance() {
        return InstanceWire.single("SELECT count(*) FROM dispatch.task WHERE instance_id = ?",
            InstanceWire.instanceId(instance));
    }

    private static void assertRefused(Response response, String code, String offender) {
        Map<String, Object> refusal = InstanceWire.refusal(response);
        assertThat(refusal.get(REASON)).as(response.asString()).isEqualTo(code);
        assertThat(InstanceWire.data(refusal).get(OFFENDERS)).as(response.asString())
            .isEqualTo(List.of(offender));
    }

    /**
     * The addresses a listing of the planted selector answers on both
     * surfaces, the two alike, in their order.
     */
    @SuppressWarnings("unchecked")
    private List<String> listed(Map<String, Object> narrowed) {
        Map<String, Object> page = InstanceWire.answer(InstanceWire.mcp(QUERY,
            arguments(narrowed)));
        List<String> addresses = ((List<Map<String, Object>>) page.get("objects")).stream()
            .map(TaskDueDateIT::address).toList();
        Response overRest = rest(narrowed);
        assertThat(overRest.statusCode()).as("REST %s: %s", narrowed, overRest.asString())
            .isEqualTo(200);
        assertThat(overRest.jsonPath().getList("objects.address", String.class))
            .as("both surfaces list the same tasks for %s", narrowed).isEqualTo(addresses);
        return addresses;
    }

    private Map<String, Object> arguments(Map<String, Object> narrowed) {
        Map<String, Object> arguments = new LinkedHashMap<>();
        arguments.put("scope", InstanceWire.SLUG);
        arguments.put("selector", selector);
        arguments.putAll(narrowed);
        return arguments;
    }

    private Response rest(Map<String, Object> narrowed) {
        RequestSpecification request = given();
        for (Map.Entry<String, Object> argument : narrowed.entrySet()) {
            request = request.queryParam(argument.getKey(), argument.getValue());
        }
        return request.get("/api/" + InstanceWire.SLUG + "/" + selector);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> entry(Map<String, Object> page, String address) {
        return ((List<Map<String, Object>>) page.get("objects")).stream()
            .filter(object -> address.equals(object.get(InstanceWire.ADDRESS)))
            .findFirst()
            .orElseThrow(() -> new AssertionError("no entry " + address));
    }

    private static String address(Map<String, Object> answer) {
        return String.valueOf(answer.get(InstanceWire.ADDRESS));
    }
}
