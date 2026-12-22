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
import ai.kumbuka.dispatch.surface.TaskWire;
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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The build test of the part that decides whether a caller sees a task, at
 * the two listings (REA-0029 D12 (1), step S5a; REA-0026 D26): the part
 * replaced by {@link ReplacedTaskVisibility}, and {@code query} and {@code
 * read_trace} read a page of two at a time on both surfaces.
 *
 * <ul>
 *   <li><b>R2</b> {@code query} of nine tasks, the first, the fifth and the
 *       ninth hidden: every page is full but the last, the six tasks the
 *       caller sees come once each and in their order over the cursors, and
 *       the part is asked once for every block of rows read, with the rows of
 *       that block.</li>
 *   <li><b>R3</b> {@code read_trace} of an instance whose acts are about a
 *       hidden and a seen task in turn: the acts of the hidden task are left
 *       out, page by page, and no entry and no page names its address.</li>
 *   <li><b>P1</b> {@code query} with hidden rows directly after the last task
 *       a page shows, without and with a filter by {@code state}: the cursor
 *       of each page, decoded, names the last task that page showed, and the
 *       pages hold every seen task once.</li>
 *   <li><b>P2</b> {@code read_trace} with acts of a hidden task directly
 *       after the last act a page shows: the cursor names the sequence and
 *       the time of that act.</li>
 *   <li><b>P5</b> A page every block of which is hidden, of {@code query} and
 *       of {@code read_trace}: empty, and without a cursor.</li>
 * </ul>
 *
 * <p>Nothing in an answer shows that a row was left out: the pages carry
 * their objects and their cursor, as every page does. Runs against a real
 * PostgreSQL under the runtime role; every expectation is written here.
 */
@QuarkusTest
@TestProfile(TaskSeamProfile.class)
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class ListingVisibilitySeamIT {

    private static final String OBJECTS = "objects";
    private static final String NEXT_CURSOR = "next_cursor";
    private static final String PAGE_SIZE = "page_size";
    private static final String AFTER = "after";
    private static final String TITLE = "title";

    @Inject TestIdentityAssociation identity;
    @Inject ReplacedTaskVisibility part;

    private String selector;
    private String instance;

    @BeforeEach
    void stage() {
        PlatformFixture.grantDirectoryAccess();
        ReadWire.stage();
        part.reset();
        InstanceWire.as(identity, InstanceWire.CONSOLE, InstanceWire.EXECUTOR);
        selector = TaskWire.plant("seam-listing", "review").selector();
        instance = TaskWire.started(selector);
    }

    // -----------------------------------------------------------------------
    // R2: query
    // -----------------------------------------------------------------------

    @Test
    void query_fills_its_pages_from_the_rows_that_follow_hidden_ones_on_both_surfaces() {
        List<String> tasks = new ArrayList<>();
        for (int i = 1; i <= 9; i++) {
            tasks.add(String.valueOf(TaskWire.drafted(selector, instance, "task " + i)
                .get(InstanceWire.ADDRESS)));
        }
        part.hide(tasks.get(0), tasks.get(4), tasks.get(8));

        for (boolean rest : List.of(false, true)) {
            List<List<String>> pages = queryAll(rest);
            assertThat(pages)
                .as("RED STATE, expected before the seam: the hidden tasks are listed. On %s "
                    + "three full pages but the last, the six seen tasks once each in their "
                    + "order", rest ? "REST" : "MCP")
                .containsExactly(List.of(tasks.get(1), tasks.get(2)),
                    List.of(tasks.get(3), tasks.get(5)),
                    List.of(tasks.get(6), tasks.get(7)));
        }
    }

    @Test
    void query_asks_the_part_once_for_every_block_of_rows_it_reads() {
        List<String> tasks = new ArrayList<>();
        for (int i = 1; i <= 9; i++) {
            tasks.add(String.valueOf(TaskWire.drafted(selector, instance, "task " + i)
                .get(InstanceWire.ADDRESS)));
        }
        part.hide(tasks.get(0), tasks.get(4), tasks.get(8));
        List<String> cursors = new ArrayList<>();
        List<List<List<String>>> asked = new ArrayList<>();
        String after = null;
        for (int page = 0; page < 4; page++) {
            int before = part.calls().size();
            Map<String, Object> answer = InstanceWire.answer(InstanceWire.mcp("dispatch_query",
                query(after)));
            asked.add(part.calls().subList(before, part.calls().size()).stream()
                .map(ReplacedTaskVisibility.Call::asked).toList());
            after = (String) answer.get(NEXT_CURSOR);
            if (after == null) {
                break;
            }
            cursors.add(after);
        }

        assertThat(asked)
            .as("RED STATE, expected before the seam: nobody asks. Each page asks once for "
                + "each block of three rows it reads: the first reads past its two seen tasks "
                + "into the block that proves a next page; the last reads the empty block "
                + "after the ninth row without asking")
            .containsExactly(
                List.of(tasks.subList(0, 3), tasks.subList(3, 6)),
                List.of(tasks.subList(3, 6), tasks.subList(6, 9)),
                List.of(tasks.subList(6, 9)));
        assertThat(cursors).as("two cursors, one after each full page that is not the last")
            .hasSize(2);
    }

    // -----------------------------------------------------------------------
    // R3: read_trace
    // -----------------------------------------------------------------------

    @Test
    void the_trace_leaves_out_the_acts_of_a_hidden_task_page_by_page_on_both_surfaces() {
        Map<String, Object> hidden = ReadWire.drafted(selector, instance, Map.of(TITLE, "hidden"));
        Map<String, Object> seen = ReadWire.drafted(selector, instance, Map.of(TITLE, "seen"));
        hidden = ReadWire.on(TaskWire.SEND, hidden, Map.of());
        seen = ReadWire.on(TaskWire.SEND, seen, Map.of());
        String hiddenAddress = String.valueOf(hidden.get(InstanceWire.ADDRESS));
        String seenAddress = String.valueOf(seen.get(InstanceWire.ADDRESS));
        String hiddenReceipt = claim(hiddenAddress);
        String seenReceipt = claim(seenAddress);
        release(hiddenAddress, hiddenReceipt);
        release(seenAddress, seenReceipt);

        List<Map<String, Object>> whole = traceAll(false, new ArrayList<>());
        assertThat(whole).extracting(entry -> entry.get("kind") + " " + entry.get("task"))
            .as("the trace as a caller who sees both tasks reads it")
            .containsExactly("start null", "send " + hiddenAddress, "send " + seenAddress,
                "claim " + hiddenAddress, "claim " + seenAddress, "release " + hiddenAddress,
                "release " + seenAddress);

        part.hide(hiddenAddress);
        for (boolean rest : List.of(false, true)) {
            List<String> bodies = new ArrayList<>();
            List<Map<String, Object>> read = traceAll(rest, bodies);
            assertThat(read).extracting(entry -> entry.get("kind") + " " + entry.get("task"))
                .as("RED STATE, expected before the seam: the acts of the hidden task are "
                    + "read. On %s the acts of the seen task and of the instance, each once, "
                    + "in their order", rest ? "REST" : "MCP")
                .containsExactly("start null", "send " + seenAddress, "claim " + seenAddress,
                    "release " + seenAddress);
            assertThat(bodies).as("no page names the hidden task")
                .noneMatch(body -> body.contains(hiddenAddress));
            assertThat(bodies.subList(0, bodies.size() - 1))
                .as("every page but the last is full").allSatisfy(body ->
                    assertThat(body).contains(seenAddress));
        }
    }

    // -----------------------------------------------------------------------
    // P1: the cursor of query names a task the page showed
    // -----------------------------------------------------------------------

    /**
     * Hidden rows directly after the last task a page shows: the cursor of
     * the page names that task, not a hidden row the page read past, and the
     * next page reads the hidden rows again and leaves them out again.
     */
    @Test
    void the_cursor_of_query_names_the_last_task_shown_on_both_surfaces() {
        List<String> tasks = new ArrayList<>();
        for (int i = 1; i <= 6; i++) {
            tasks.add(String.valueOf(TaskWire.drafted(selector, instance, "task " + i)
                .get(InstanceWire.ADDRESS)));
        }
        part.hide(tasks.get(2), tasks.get(3));

        for (boolean rest : List.of(false, true)) {
            List<String> cursors = new ArrayList<>();
            List<List<String>> pages = queryAll(rest, Map.of(), cursors);
            assertThat(pages).as("on %s two full pages, the four seen tasks once each in their "
                    + "order", rest ? "REST" : "MCP")
                .containsExactly(List.of(tasks.get(0), tasks.get(1)),
                    List.of(tasks.get(4), tasks.get(5)));
            assertThat(cursors).as("one cursor, after the first page").hasSize(1);
            assertThat(named(cursors.get(0)))
                .as("RED STATE, expected before the fix: the cursor names %s, the hidden row "
                    + "the page read last. On %s it names the last task the page showed",
                    tasks.get(3), rest ? "REST" : "MCP")
                .isEqualTo(position(tasks.get(1)));
        }
    }

    /**
     * The same with a filter by {@code state}: drafts hidden directly after
     * the last draft a page shows, and a task sent between them, which the
     * filter does not list.
     */
    @Test
    void the_cursor_of_query_filtered_by_state_names_the_last_task_shown_on_both_surfaces() {
        List<String> drafts = new ArrayList<>();
        for (int i = 1; i <= 4; i++) {
            drafts.add(String.valueOf(TaskWire.drafted(selector, instance, "draft " + i)
                .get(InstanceWire.ADDRESS)));
        }
        String sent = String.valueOf(ReadWire.sent(selector, instance, Map.of(TITLE, "sent"))
            .get(InstanceWire.ADDRESS));
        for (int i = 5; i <= 7; i++) {
            drafts.add(String.valueOf(TaskWire.drafted(selector, instance, "draft " + i)
                .get(InstanceWire.ADDRESS)));
        }
        part.hide(drafts.get(2), drafts.get(3));

        for (boolean rest : List.of(false, true)) {
            List<String> cursors = new ArrayList<>();
            List<List<String>> pages = queryAll(rest, Map.of(InstanceWire.STATE, "draft"),
                cursors);
            assertThat(pages).as("on %s the five seen drafts once each in their order, and "
                    + "neither the hidden drafts nor the task sent", rest ? "REST" : "MCP")
                .containsExactly(List.of(drafts.get(0), drafts.get(1)),
                    List.of(drafts.get(4), drafts.get(5)), List.of(drafts.get(6)));
            assertThat(pages).flatMap(page -> page).doesNotContain(sent);
            assertThat(cursors.stream().map(ListingVisibilitySeamIT::named).toList())
                .as("RED STATE, expected before the fix: the first cursor names %s, the hidden "
                    + "row the page read last. On %s each cursor names the last task its page "
                    + "showed", drafts.get(3), rest ? "REST" : "MCP")
                .containsExactly(position(drafts.get(1)), position(drafts.get(5)));
        }
    }

    // -----------------------------------------------------------------------
    // P2: the cursor of read_trace names an act the page showed
    // -----------------------------------------------------------------------

    /**
     * Acts of a hidden task directly after the last act a page of the trace
     * shows: the cursor names the sequence and the time of that act, not of a
     * hidden one the page read past.
     */
    @Test
    void the_cursor_of_the_trace_names_the_last_act_shown_on_both_surfaces() {
        Map<String, Object> seen = ReadWire.drafted(selector, instance, Map.of(TITLE, "seen"));
        Map<String, Object> hidden = ReadWire.drafted(selector, instance, Map.of(TITLE, "hidden"));
        seen = ReadWire.on(TaskWire.SEND, seen, Map.of());
        hidden = ReadWire.on(TaskWire.SEND, hidden, Map.of());
        String seenAddress = String.valueOf(seen.get(InstanceWire.ADDRESS));
        String hiddenAddress = String.valueOf(hidden.get(InstanceWire.ADDRESS));
        claim(hiddenAddress);
        String seenReceipt = claim(seenAddress);
        release(seenAddress, seenReceipt);
        part.hide(hiddenAddress);

        for (boolean rest : List.of(false, true)) {
            List<List<Map<String, Object>>> pages = new ArrayList<>();
            List<String> cursors = new ArrayList<>();
            List<Map<String, Object>> read = traceAll(rest, new ArrayList<>(), pages, cursors);
            assertThat(read).extracting(entry -> entry.get("kind") + " " + entry.get("task"))
                .as("on %s the acts of the seen task and of the instance, each once, in their "
                    + "order", rest ? "REST" : "MCP")
                .containsExactly("start null", "send " + seenAddress, "claim " + seenAddress,
                    "release " + seenAddress);
            assertThat(cursors).as("a cursor after each full page that is followed")
                .hasSize(pages.size() - 1);
            for (int page = 0; page < cursors.size(); page++) {
                Map<String, Object> last = pages.get(page).get(pages.get(page).size() - 1);
                PageCursor.Position named = PageCursor.decode(cursors.get(page)).position();
                assertThat(named).as("a cursor of the trace carries a position").isNotNull();
                assertThat(List.of(named.number(), named.createdAt()))
                    .as("RED STATE, expected before the fix: the first cursor names the claim "
                        + "of the hidden task, the act the page read last. On %s the cursor of "
                        + "page %s names the sequence and the time of the last act it showed",
                        rest ? "REST" : "MCP", page + 1)
                    .containsExactly(((Number) last.get("sequence")).longValue(),
                        java.time.Instant.parse(String.valueOf(last.get("at"))));
            }
        }
    }

    // -----------------------------------------------------------------------
    // P5: a page whose blocks are all hidden
    // -----------------------------------------------------------------------

    /**
     * A page every row of which is hidden ends empty and without a cursor:
     * {@code query} where every task is hidden, and the page a cursor leads
     * to after the tasks behind it were hidden.
     */
    @Test
    void query_over_hidden_rows_alone_ends_with_an_empty_page_without_a_cursor() {
        List<String> tasks = new ArrayList<>();
        for (int i = 1; i <= 7; i++) {
            tasks.add(String.valueOf(TaskWire.drafted(selector, instance, "task " + i)
                .get(InstanceWire.ADDRESS)));
        }
        String cursor = String.valueOf(InstanceWire.answer(InstanceWire.mcp("dispatch_query",
            query(null, Map.of()))).get(NEXT_CURSOR));
        part.hide(tasks.toArray(String[]::new));

        for (boolean rest : List.of(false, true)) {
            List<String> cursors = new ArrayList<>();
            assertThat(queryAll(rest, Map.of(), cursors))
                .as("on %s every task hidden: one empty page", rest ? "REST" : "MCP")
                .containsExactly(List.of());
            assertThat(cursors).as("and no cursor").isEmpty();
            Map<String, Object> after = page(rest, query(cursor, Map.of()));
            assertThat(after.get(OBJECTS)).as("on %s the page after a cursor, every task behind "
                + "it hidden, is empty", rest ? "REST" : "MCP").asList().isEmpty();
            assertThat(after.get(NEXT_CURSOR)).as("and carries no cursor").isNull();
        }
    }

    /**
     * A page of the trace every act of which is about a hidden task ends
     * empty and without a cursor.
     */
    @Test
    void the_trace_over_hidden_acts_alone_ends_with_an_empty_page_without_a_cursor() {
        List<String> tasks = new ArrayList<>();
        for (int i = 1; i <= 4; i++) {
            Map<String, Object> drafted = ReadWire.drafted(selector, instance,
                Map.of(TITLE, "task " + i));
            tasks.add(String.valueOf(ReadWire.on(TaskWire.SEND, drafted, Map.of())
                .get(InstanceWire.ADDRESS)));
        }
        Map<String, Object> query = new LinkedHashMap<>();
        query.put(PAGE_SIZE, 1);
        String cursor = String.valueOf(trace(false, query, new ArrayList<>()).get(NEXT_CURSOR));
        part.hide(tasks.toArray(String[]::new));

        for (boolean rest : List.of(false, true)) {
            Map<String, Object> first = trace(rest, query, new ArrayList<>());
            assertThat(first.get(OBJECTS)).as("on %s the first page shows the start of the "
                    + "instance and no act of a hidden task", rest ? "REST" : "MCP").asList()
                .hasSize(1);
            assertThat(first.get(NEXT_CURSOR)).as("and, every act after it hidden, no cursor")
                .isNull();
            Map<String, Object> continued = new LinkedHashMap<>(query);
            continued.put(AFTER, cursor);
            Map<String, Object> after = trace(rest, continued, new ArrayList<>());
            assertThat(after.get(OBJECTS)).as("on %s the page after the start, every act behind "
                + "it hidden, is empty", rest ? "REST" : "MCP").asList().isEmpty();
            assertThat(after.get(NEXT_CURSOR)).as("and carries no cursor").isNull();
        }
    }

    // -----------------------------------------------------------------------

    /** The position a cursor of a listing of tasks names: the number and the sub of a task. */
    private static List<Long> named(String cursor) {
        PageCursor.Position at = PageCursor.decode(cursor).position();
        assertThat(at).as("a cursor of a listing of tasks carries a position").isNotNull();
        return List.of(at.number(), (long) at.sub());
    }

    /** The number and the sub of a complete task address. */
    private static List<Long> position(String task) {
        String last = task.substring(task.lastIndexOf('/') + 1);
        int dot = last.indexOf('.');
        return List.of(Long.parseLong(last.substring(0, dot)),
            Long.parseLong(last.substring(dot + 1)));
    }

    /** Claims the task as the caller; answers the receipt. */
    private static String claim(String task) {
        return String.valueOf(InstanceWire.answer(InstanceWire.mcp("dispatch_claim",
            Map.of(InstanceWire.ADDRESS, task))).get("receipt"));
    }

    private static void release(String task, String receipt) {
        InstanceWire.answer(InstanceWire.mcp("dispatch_release",
            Map.of(InstanceWire.ADDRESS, task, "receipt", receipt)));
    }

    private Map<String, Object> query(@Nullable String after) {
        return query(after, Map.of());
    }

    private Map<String, Object> query(@Nullable String after, Map<String, Object> filter) {
        Map<String, Object> query = new LinkedHashMap<>();
        query.put("scope", InstanceWire.SLUG);
        query.put("selector", selector);
        query.put("object", "task");
        query.putAll(filter);
        query.put(PAGE_SIZE, 2);
        if (after != null) {
            query.put(AFTER, after);
        }
        return query;
    }

    /** Every page of the listing of the planted selector's tasks, by their addresses. */
    private List<List<String>> queryAll(boolean rest) {
        return queryAll(rest, Map.of(), new ArrayList<>());
    }

    /**
     * Every page of the listing of the planted selector's tasks under the
     * filter given, by their addresses; the cursors handed out beside.
     */
    @SuppressWarnings("unchecked")
    private List<List<String>> queryAll(boolean rest, Map<String, Object> filter,
                                        List<String> cursors) {
        List<List<String>> pages = new ArrayList<>();
        String after = null;
        for (int page = 0; page < 10; page++) {
            Map<String, Object> answer = page(rest, query(after, filter));
            assertThat(answer.keySet()).as("a page of its two members, and no other")
                .contains(OBJECTS).isSubsetOf(OBJECTS, NEXT_CURSOR);
            pages.add(((List<Map<String, Object>>) answer.get(OBJECTS)).stream()
                .map(entry -> String.valueOf(entry.get(InstanceWire.ADDRESS))).toList());
            after = (String) answer.get(NEXT_CURSOR);
            if (after == null) {
                return pages;
            }
            cursors.add(after);
        }
        throw new AssertionError("the listing did not end in ten pages: " + pages);
    }

    /** One page of the listing of tasks, on the surface given. */
    private Map<String, Object> page(boolean rest, Map<String, Object> arguments) {
        if (rest) {
            Map<String, Object> query = new LinkedHashMap<>(arguments);
            query.remove("scope");
            query.remove("selector");
            Response read = request(query).get("/api/" + InstanceWire.SLUG + "/" + selector);
            assertThat(read.statusCode()).as(read.asString()).isEqualTo(200);
            return read.jsonPath().getMap("");
        }
        return InstanceWire.answer(InstanceWire.mcp("dispatch_query", arguments));
    }

    /** Every entry of the trace of the instance, a page of two at a time; the bodies beside. */
    private List<Map<String, Object>> traceAll(boolean rest, List<String> bodies) {
        return traceAll(rest, bodies, new ArrayList<>(), new ArrayList<>());
    }

    /**
     * Every entry of the trace of the instance, a page of two at a time; the
     * bodies, the pages and the cursors handed out beside.
     */
    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> traceAll(boolean rest, List<String> bodies,
                                               List<List<Map<String, Object>>> pages,
                                               List<String> cursors) {
        List<Map<String, Object>> entries = new ArrayList<>();
        String after = null;
        for (int page = 0; page < 20; page++) {
            Map<String, Object> query = new LinkedHashMap<>();
            query.put(PAGE_SIZE, 2);
            if (after != null) {
                query.put(AFTER, after);
            }
            Map<String, Object> answer = trace(rest, query, bodies);
            List<Map<String, Object>> objects = (List<Map<String, Object>>) answer.get(OBJECTS);
            assertThat(objects).as("at most the page size").hasSizeLessThanOrEqualTo(2);
            entries.addAll(objects);
            pages.add(objects);
            after = (String) answer.get(NEXT_CURSOR);
            if (after == null) {
                return entries;
            }
            cursors.add(after);
        }
        throw new AssertionError("the trace did not end in twenty pages: " + entries);
    }

    /** One page of the trace of the instance, on the surface given; its body beside. */
    private Map<String, Object> trace(boolean rest, Map<String, Object> query,
                                      List<String> bodies) {
        if (rest) {
            Response read = request(query).get(InstanceWire.path(instance) + ":read_trace");
            assertThat(read.statusCode()).as(read.asString()).isEqualTo(200);
            bodies.add(read.asString());
            return read.jsonPath().getMap("");
        }
        Map<String, Object> arguments = new LinkedHashMap<>(query);
        arguments.put(InstanceWire.ADDRESS, instance);
        Response read = InstanceWire.mcp(ReadWire.READ_TRACE, arguments);
        bodies.add(read.asString());
        return InstanceWire.answer(read);
    }

    private static RequestSpecification request(Map<String, Object> query) {
        RequestSpecification request = given();
        for (Map.Entry<String, Object> parameter : query.entrySet()) {
            request = request.queryParam(parameter.getKey(), parameter.getValue());
        }
        return request;
    }
}
