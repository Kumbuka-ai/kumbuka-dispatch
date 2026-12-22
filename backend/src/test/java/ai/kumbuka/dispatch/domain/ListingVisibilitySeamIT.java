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
        Map<String, Object> query = new LinkedHashMap<>();
        query.put("scope", InstanceWire.SLUG);
        query.put("selector", selector);
        query.put("object", "task");
        query.put(PAGE_SIZE, 2);
        if (after != null) {
            query.put(AFTER, after);
        }
        return query;
    }

    /** Every page of the listing of the planted selector's tasks, by their addresses. */
    @SuppressWarnings("unchecked")
    private List<List<String>> queryAll(boolean rest) {
        List<List<String>> pages = new ArrayList<>();
        String after = null;
        for (int page = 0; page < 10; page++) {
            Map<String, Object> answer;
            if (rest) {
                Map<String, Object> query = query(after);
                query.remove("scope");
                query.remove("selector");
                Response read = request(query).get("/api/" + InstanceWire.SLUG + "/" + selector);
                assertThat(read.statusCode()).as(read.asString()).isEqualTo(200);
                answer = read.jsonPath().getMap("");
            } else {
                answer = InstanceWire.answer(InstanceWire.mcp("dispatch_query", query(after)));
            }
            assertThat(answer.keySet()).as("a page of its two members, and no other")
                .contains(OBJECTS).isSubsetOf(OBJECTS, NEXT_CURSOR);
            pages.add(((List<Map<String, Object>>) answer.get(OBJECTS)).stream()
                .map(entry -> String.valueOf(entry.get(InstanceWire.ADDRESS))).toList());
            after = (String) answer.get(NEXT_CURSOR);
            if (after == null) {
                return pages;
            }
        }
        throw new AssertionError("the listing did not end in ten pages: " + pages);
    }

    /** Every entry of the trace of the instance, a page of two at a time; the bodies beside. */
    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> traceAll(boolean rest, List<String> bodies) {
        List<Map<String, Object>> entries = new ArrayList<>();
        String after = null;
        for (int page = 0; page < 20; page++) {
            Map<String, Object> query = new LinkedHashMap<>();
            query.put(PAGE_SIZE, 2);
            if (after != null) {
                query.put(AFTER, after);
            }
            Map<String, Object> answer;
            if (rest) {
                Response read = request(query).get(InstanceWire.path(instance) + ":read_trace");
                assertThat(read.statusCode()).as(read.asString()).isEqualTo(200);
                bodies.add(read.asString());
                answer = read.jsonPath().getMap("");
            } else {
                Map<String, Object> arguments = new LinkedHashMap<>(query);
                arguments.put(InstanceWire.ADDRESS, instance);
                Response read = InstanceWire.mcp(ReadWire.READ_TRACE, arguments);
                bodies.add(read.asString());
                answer = InstanceWire.answer(read);
            }
            List<Map<String, Object>> objects = (List<Map<String, Object>>) answer.get(OBJECTS);
            assertThat(objects).as("at most the page size").hasSizeLessThanOrEqualTo(2);
            entries.addAll(objects);
            after = (String) answer.get(NEXT_CURSOR);
            if (after == null) {
                return entries;
            }
        }
        throw new AssertionError("the trace did not end in twenty pages: " + entries);
    }

    private static RequestSpecification request(Map<String, Object> query) {
        RequestSpecification request = given();
        for (Map.Entry<String, Object> parameter : query.entrySet()) {
            request = request.queryParam(parameter.getKey(), parameter.getValue());
        }
        return request;
    }
}
