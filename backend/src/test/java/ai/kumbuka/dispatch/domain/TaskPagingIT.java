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
import ai.kumbuka.dispatch.surface.ReadWire;
import ai.kumbuka.dispatch.surface.SurfaceFixture;
import ai.kumbuka.dispatch.surface.TaskWire;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestIdentityAssociation;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code query} pages by keyset, on both surfaces, against a running database
 * under the service role (ADR-0049; D40, D41): a walk over every page hands
 * out every task and every instance once, in the order asked for, across page
 * boundaries, ties, an insert and a state filter; and a cursor continues only
 * the listing that handed it out.
 *
 * <p>Every expectation is built here from what the test made: the order by
 * the address from the numbers and subs of the addresses the calls answered,
 * compared as numbers; the order by creation from the instants the test
 * writes into the rows by SQL, ties broken by the address; the states from
 * the calls the test made on each task.
 *
 * <p>Every walk is bounded. A listing whose keyset bound did not hold would
 * hand out its first page again and again; the bound turns that into a red
 * assertion instead of a test that never ends.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class TaskPagingIT {

    private static final String QUERY = "dispatch_query";
    private static final String OBJECTS = "objects";
    private static final String NEXT_CURSOR = "next_cursor";
    private static final String OFFENDERS = "offenders";
    private static final String PAGE_SIZE = "page_size";
    private static final String AFTER = "after";
    private static final String SORT = "sort";
    private static final String DIRECTION = "direction";
    private static final String OBJECT = "object";
    private static final String STATE = "state";
    private static final String TITLE = "title";
    private static final String ID = "id";
    private static final String CREATED_AT = "created_at";
    private static final String ASC = "asc";
    private static final String DESC = "desc";
    private static final String TASK = "task";
    private static final String INSTANCE = "instance";
    private static final String CURSOR_FOREIGN = "CURSOR_FOREIGN";
    private static final String MARK = "zz-";
    private static final int PAGES = 50;

    @Inject TestIdentityAssociation identity;

    private String selector;

    /** The instances of the selector, by their address, in the order they were started. */
    private final List<String> instances = new ArrayList<>();

    /** The tasks of the selector, by their address, in the order they were sent. */
    private final List<String> tasks = new ArrayList<>();

    /**
     * A selector of three instances: eleven tasks in the first, so that a sub
     * of two digits stands beside one of one, two in the second and one in the
     * third, every task sent; and two instances without a task.
     */
    @BeforeEach
    void stage() {
        ReadWire.stage();
        SurfaceFixture.asConsole(identity);
        selector = ReadWire.plant("paging");
        for (int i = 0; i < 5; i++) {
            instances.add(String.valueOf(ReadWire.started(selector, Map.of(TITLE, "instance " + i))
                .get(InstanceWire.ADDRESS)));
        }
        for (int[] spread : new int[][] {{0, 11}, {1, 2}, {2, 1}}) {
            for (int t = 0; t < spread[1]; t++) {
                tasks.add(sent(instances.get(spread[0]), "task " + tasks.size()));
            }
        }
    }

    // -----------------------------------------------------------------------
    // The walks
    // -----------------------------------------------------------------------

    @Test
    void the_address_order_is_numeric_across_every_page_boundary() {
        List<String> ascending = byAddress(tasks);
        assertThat(ascending.indexOf(instances.get(0) + ".10"))
            .as("the expectation itself: 1.10 after 1.9, not after 1.1")
            .isGreaterThan(ascending.indexOf(instances.get(0) + ".9"));
        for (boolean rest : List.of(false, true)) {
            assertThat(walk(listing(TASK, ID, ASC), rest)).as("ascending, rest %s", rest)
                .containsExactlyElementsOf(ascending);
            assertThat(walk(listing(TASK, ID, DESC), rest)).as("descending, rest %s", rest)
                .containsExactlyElementsOf(ascending.reversed());
        }
    }

    @Test
    void the_creation_order_walks_the_instants_written_and_breaks_their_ties_by_the_address() {
        Map<String, Integer> minutes = new HashMap<>();
        List<String> ascending = byAddress(tasks);
        for (int k = 0; k < ascending.size(); k++) {
            minutes.put(ascending.get(k), (k * 5) % 7);
            created("task", TaskWire.taskId(ascending.get(k)), (k * 5) % 7);
        }
        List<String> expected = new ArrayList<>(ascending);
        expected.sort(Comparator.comparing(minutes::get));
        assertThat(expected).as("the expectation itself holds ties").isNotEqualTo(ascending);

        for (boolean rest : List.of(false, true)) {
            assertThat(walk(listing(TASK, CREATED_AT, ASC), rest)).as("ascending, rest %s", rest)
                .containsExactlyElementsOf(expected);
            assertThat(walk(listing(TASK, CREATED_AT, DESC), rest)).as("descending, rest %s", rest)
                .containsExactlyElementsOf(expected.reversed());
        }
    }

    @Test
    void a_tie_on_the_instant_of_creation_is_broken_by_the_address() {
        for (String task : tasks) {
            created("task", TaskWire.taskId(task), 0);
        }
        for (String instance : instances) {
            created(INSTANCE, InstanceWire.instanceId(instance), 0);
        }
        for (boolean rest : List.of(false, true)) {
            assertThat(walk(listing(TASK, CREATED_AT, ASC), rest)).as("tasks, rest %s", rest)
                .containsExactlyElementsOf(byAddress(tasks));
            assertThat(walk(listing(TASK, CREATED_AT, DESC), rest)).as("tasks, rest %s", rest)
                .containsExactlyElementsOf(byAddress(tasks).reversed());
            assertThat(walk(listing(INSTANCE, CREATED_AT, ASC), rest)).as("instances, rest %s", rest)
                .containsExactlyElementsOf(instances);
            assertThat(walk(listing(INSTANCE, CREATED_AT, DESC), rest))
                .as("instances, rest %s", rest).containsExactlyElementsOf(instances.reversed());
        }
    }

    @Test
    void the_instances_walk_by_their_address_and_by_creation_in_both_directions() {
        Map<String, Integer> minutes = new HashMap<>();
        for (int k = 0; k < instances.size(); k++) {
            minutes.put(instances.get(k), (k * 3) % 4);
            created(INSTANCE, InstanceWire.instanceId(instances.get(k)), (k * 3) % 4);
        }
        List<String> byCreation = new ArrayList<>(instances);
        byCreation.sort(Comparator.comparing(minutes::get));

        for (boolean rest : List.of(false, true)) {
            assertThat(walk(listing(INSTANCE, ID, ASC), rest)).as("by address, rest %s", rest)
                .containsExactlyElementsOf(instances);
            assertThat(walk(listing(INSTANCE, ID, DESC), rest)).as("by address, rest %s", rest)
                .containsExactlyElementsOf(instances.reversed());
            assertThat(walk(listing(INSTANCE, CREATED_AT, ASC), rest))
                .as("by creation, rest %s", rest).containsExactlyElementsOf(byCreation);
            assertThat(walk(listing(INSTANCE, CREATED_AT, DESC), rest))
                .as("by creation, rest %s", rest).containsExactlyElementsOf(byCreation.reversed());
        }
    }

    @Test
    void a_task_inserted_during_a_walk_shifts_nothing_already_handed_out() {
        Map<String, Object> query = listing(TASK, ID, DESC);
        Map<String, Object> first = page(query, null, false);
        List<String> handedOut = new ArrayList<>(addresses(first));
        assertThat(first).as("a first page of two of fourteen").containsKey(NEXT_CURSOR);

        String inserted = sent(instances.get(0), "inserted during the walk");
        String after = String.valueOf(first.get(NEXT_CURSOR));
        for (int pages = 0; pages < PAGES && after != null; pages++) {
            Map<String, Object> next = page(query, after, false);
            handedOut.addAll(addresses(next));
            after = next.containsKey(NEXT_CURSOR) ? String.valueOf(next.get(NEXT_CURSOR)) : null;
        }
        assertThat(after).as("the walk ended within its bound").isNull();

        List<String> all = new ArrayList<>(tasks);
        all.add(inserted);
        assertThat(handedOut).as("each task once, the inserted one at its place ahead of the "
                + "cursor, and nothing handed out before it shifted")
            .doesNotHaveDuplicates()
            .containsExactlyElementsOf(byAddress(all).reversed());
    }

    @Test
    void the_state_filter_holds_on_every_page_and_misses_nothing() {
        List<String> open = new ArrayList<>();
        for (int k = 0; k < tasks.size(); k++) {
            String task = tasks.get(k);
            switch (k % 4) {
                case 0 -> open.add(task);
                case 1 -> {
                    SurfaceFixture.asExecutor(identity);
                    claim(task);
                }
                case 2 -> ReadWire.on("dispatch_withdraw", ReadWire.head(task), Map.of());
                default -> {
                    SurfaceFixture.asExecutor(identity);
                    claim(task);
                    lapse(task);
                    open.add(task);
                }
            }
            SurfaceFixture.asConsole(identity);
        }
        ReadWire.drafted(selector, instances.get(3), Map.of(TITLE, "a draft"));
        assertThat(open).as("the expectation itself: open tasks, and active ones between them")
            .hasSizeGreaterThan(4).hasSizeLessThan(tasks.size());

        for (boolean rest : List.of(false, true)) {
            Map<String, Object> query = listing(TASK, ID, ASC);
            query.put(STATE, "open");
            List<Map<String, Object>> entries = entries(query, rest);
            assertThat(entries).as("every entry of every page is open, rest %s", rest)
                .allSatisfy(entry -> assertThat(fields(entry)).containsEntry(STATE, "open"));
            assertThat(entries).extracting(entry -> String.valueOf(entry.get(
                    InstanceWire.ADDRESS)))
                .as("each open task once, the lapsed ones among them, rest %s", rest)
                .containsExactlyElementsOf(byAddress(open));
        }
    }

    // -----------------------------------------------------------------------
    // The cursor
    // -----------------------------------------------------------------------

    @Test
    void a_cursor_of_another_listing_is_refused_as_foreign_naming_what_differs() {
        Map<String, Object> query = listing(TASK, ID, ASC);
        String cursor = String.valueOf(page(query, null, false).get(NEXT_CURSOR));

        Map<String, Object> instanceListing = listing(INSTANCE, ID, ASC);
        assertThat(message(foreign(instanceListing, cursor))).as("another object")
            .contains(OBJECT);
        Map<String, Object> filtered = listing(TASK, ID, ASC);
        filtered.put(STATE, "open");
        assertThat(message(foreign(filtered, cursor))).as("another filter").contains(STATE);
        assertThat(message(foreign(listing(TASK, ID, DESC), cursor))).as("another direction")
            .contains(DIRECTION).doesNotContain(STATE).doesNotContain(SORT);
        assertThat(message(foreign(listing(TASK, CREATED_AT, ASC), cursor))).as("another sort")
            .contains(SORT).doesNotContain(STATE).doesNotContain(DIRECTION);

        Response overRest = rest(listing(TASK, ID, DESC), cursor);
        assertThat(overRest.statusCode()).as(overRest.asString()).isEqualTo(400);
        assertThat(overRest.jsonPath().getString(InstanceWire.REASON)).isEqualTo(CURSOR_FOREIGN);
        assertThat(overRest.jsonPath().getList("data." + OFFENDERS, String.class))
            .containsExactly(AFTER);
        assertThat(overRest.asString()).as("the cursor is not repeated").doesNotContain(cursor);

        assertThat(addresses(page(query, cursor, false)))
            .as("RED STATE, observed: the cursor continues the listing that handed it out")
            .isNotEmpty();
    }

    @Test
    void a_cursor_this_service_did_not_hand_out_is_refused_as_malformed() {
        refused(listing(TASK, ID, ASC), Map.of(AFTER, "zz-not-a-cursor"), "CURSOR_MALFORMED",
            AFTER, MARK);
        Response overRest = rest(listing(INSTANCE, ID, ASC), "zz-not-a-cursor");
        assertThat(overRest.statusCode()).isEqualTo(400);
        assertThat(overRest.jsonPath().getString(InstanceWire.REASON))
            .isEqualTo("CURSOR_MALFORMED");
        assertThat(overRest.asString()).doesNotContain(MARK);
    }

    @Test
    void a_page_size_outside_one_to_two_hundred_or_no_whole_number_is_refused() {
        for (Object size : List.of(0, 201, 1.5)) {
            String sent = "\"page_size\":" + size;
            refused(listing(TASK, ID, ASC), Map.of(PAGE_SIZE, size), "PAGE_SIZE_REJECTED",
                PAGE_SIZE, sent);
            refused(listing(INSTANCE, ID, ASC), Map.of(PAGE_SIZE, size), "PAGE_SIZE_REJECTED",
                PAGE_SIZE, sent);
        }
        for (String size : List.of("0", "201", "1.5")) {
            Map<String, Object> query = listing(TASK, ID, ASC);
            query.put(PAGE_SIZE, size);
            Response overRest = rest(query, null);
            assertThat(overRest.statusCode()).as("page_size %s over REST", size).isEqualTo(400);
            assertThat(overRest.jsonPath().getString(InstanceWire.REASON))
                .isEqualTo("PAGE_SIZE_REJECTED");
            assertThat(overRest.jsonPath().getList("data." + OFFENDERS, String.class))
                .containsExactly(PAGE_SIZE);
        }
        Map<String, Object> largest = listing(TASK, ID, ASC);
        largest.put(PAGE_SIZE, 200);
        assertThat(InstanceWire.answer(InstanceWire.mcp(QUERY, largest)))
            .as("RED STATE, observed: the largest page size is taken").containsKey(OBJECTS);
    }

    // -----------------------------------------------------------------------

    /** A task of the activity review in the instance given, created and sent; answers its address. */
    private String sent(String instance, String title) {
        return String.valueOf(ReadWire.sent(selector, instance, Map.of(TITLE, title))
            .get(InstanceWire.ADDRESS));
    }

    private static void claim(String task) {
        InstanceWire.answer(InstanceWire.mcp("dispatch_claim",
            Map.of(InstanceWire.ADDRESS, task)));
    }

    /** Ends the hold on a task before now, as a lapse leaves it. */
    private static void lapse(String task) {
        PlatformFixture.run("UPDATE dispatch.lease SET expires_at = now() - interval '1 minute' "
            + "WHERE holding_id IN (SELECT id FROM dispatch.holding WHERE task_id = "
            + TaskWire.taskId(task) + ")");
    }

    /** Writes the instant of creation of a row: a minute count after a fixed instant. */
    private static void created(String table, long id, int minutes) {
        PlatformFixture.run("UPDATE dispatch." + table + " SET created_at = timestamptz "
            + "'2026-02-01 00:00:00+00' + interval '" + minutes + " minutes' WHERE id = " + id);
    }

    /**
     * The addresses given in the order of the address: the number of the
     * instance, then the sub, each compared as a number.
     */
    private static List<String> byAddress(List<String> addresses) {
        List<String> sorted = new ArrayList<>(addresses);
        sorted.sort(Comparator.comparingLong(TaskPagingIT::numberOf)
            .thenComparingInt(TaskPagingIT::subOf));
        return sorted;
    }

    private static long numberOf(String address) {
        String id = address.substring(address.lastIndexOf('/') + 1);
        int dot = id.indexOf('.');
        return Long.parseLong(dot < 0 ? id : id.substring(0, dot));
    }

    private static int subOf(String address) {
        String id = address.substring(address.lastIndexOf('/') + 1);
        int dot = id.indexOf('.');
        return dot < 0 ? 0 : Integer.parseInt(id.substring(dot + 1));
    }

    /** The arguments of a listing of the selector: its object, sort and direction, pages of two. */
    private Map<String, Object> listing(String object, String sort, String direction) {
        Map<String, Object> query = new LinkedHashMap<>();
        query.put("scope", InstanceWire.SLUG);
        query.put("selector", selector);
        query.put(OBJECT, object);
        query.put(SORT, sort);
        query.put(DIRECTION, direction);
        query.put(PAGE_SIZE, 2);
        return query;
    }

    /** The addresses a walk of every page hands out, in order. */
    private static List<String> walk(Map<String, Object> query, boolean rest) {
        return entries(query, rest).stream()
            .map(entry -> String.valueOf(entry.get(InstanceWire.ADDRESS)))
            .toList();
    }

    /** Every entry of every page of a listing, each page at most its size, the walk bounded. */
    private static List<Map<String, Object>> entries(Map<String, Object> query, boolean rest) {
        List<Map<String, Object>> entries = new ArrayList<>();
        String after = null;
        for (int pages = 0; pages < PAGES; pages++) {
            Map<String, Object> page = page(query, after, rest);
            assertThat(page.keySet()).as("a page of the two members").contains(OBJECTS)
                .isSubsetOf(OBJECTS, NEXT_CURSOR);
            List<Map<String, Object>> objects = objects(page);
            assertThat(objects).as("at most the page size").hasSizeLessThanOrEqualTo(2);
            entries.addAll(objects);
            if (!page.containsKey(NEXT_CURSOR)) {
                return entries;
            }
            after = String.valueOf(page.get(NEXT_CURSOR));
        }
        throw new AssertionError("the pages of " + query + " did not end within " + PAGES);
    }

    /** One page of a listing on the surface named, after the cursor given. */
    private static Map<String, Object> page(Map<String, Object> query, @Nullable String after,
                                            boolean rest) {
        if (rest) {
            Response answer = rest(query, after);
            assertThat(answer.statusCode()).as(answer.asString()).isEqualTo(200);
            return InstanceWire.object(answer, "$");
        }
        Map<String, Object> arguments = new LinkedHashMap<>(query);
        if (after != null) {
            arguments.put(AFTER, after);
        }
        return InstanceWire.answer(InstanceWire.mcp(QUERY, arguments));
    }

    /** A listing over REST: a GET on the selector, every argument but the place a query parameter. */
    private static Response rest(Map<String, Object> query, @Nullable String after) {
        RequestSpecification request = given();
        for (Map.Entry<String, Object> argument : query.entrySet()) {
            if (!argument.getKey().equals("scope") && !argument.getKey().equals("selector")) {
                request = request.queryParam(argument.getKey(), argument.getValue());
            }
        }
        if (after != null) {
            request = request.queryParam(AFTER, after);
        }
        return request.get("/api/" + query.get("scope") + "/" + query.get("selector"));
    }

    /**
     * A listing on the assistant surface refused with the code and the one
     * offender given, the answer repeating nothing of what the call sent.
     */
    private static Map<String, Object> refused(Map<String, Object> query, Map<String, Object> rest,
                                               String code, String offender, String withheld) {
        Map<String, Object> arguments = new LinkedHashMap<>(query);
        arguments.putAll(rest);
        Response answer = InstanceWire.mcp(QUERY, arguments);
        Map<String, Object> refusal = InstanceWire.refusal(answer);
        assertThat(refusal.get(InstanceWire.REASON)).as("%s", rest).isEqualTo(code);
        assertThat(InstanceWire.data(refusal).get(OFFENDERS)).as("%s", rest)
            .isEqualTo(List.of(offender));
        assertThat(answer.asString()).as("%s: the value sent is not repeated", rest)
            .doesNotContain(withheld);
        return refusal;
    }

    /** A listing refused for the cursor of another; the cursor is not repeated. */
    private static Map<String, Object> foreign(Map<String, Object> query, String cursor) {
        return refused(query, Map.of(AFTER, cursor), CURSOR_FOREIGN, AFTER, cursor);
    }

    private static String message(Map<String, Object> refusal) {
        return String.valueOf(refusal.get("message"));
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> objects(Map<String, Object> page) {
        return (List<Map<String, Object>>) page.get(OBJECTS);
    }

    private static List<String> addresses(Map<String, Object> page) {
        return objects(page).stream()
            .map(entry -> String.valueOf(entry.get(InstanceWire.ADDRESS)))
            .toList();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> fields(Map<String, Object> entry) {
        return (Map<String, Object>) entry.get(InstanceWire.FIELDS);
    }
}
