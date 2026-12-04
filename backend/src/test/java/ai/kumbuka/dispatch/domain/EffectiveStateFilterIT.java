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
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The state filter of {@code query} and the read of a task give the same
 * answer for every situation a task can stand in, against a running database
 * (D40; TAR-0004 2.9).
 *
 * <p>The listing narrows by the states the store may hold a task in and then
 * holds every row it read to the state the kernel derives; a read answers the
 * state through the same derivation. Two paths to one answer drift apart
 * silently unless something compares them, and this is that comparison: a
 * task of every situation -- a draft, open, active, on hold for a dependency
 * and for a question, delivered, closed, and active with a hold that lapsed
 * once, twice and a third time, which parks it -- is filtered by each of the
 * six states, and must be listed under exactly the state a read of it reports.
 *
 * <p>The expectation is the read, never the listing. The situations the test
 * stages are checked against the read first, so a staging that went astray
 * shows as such and not as a disagreement of the two paths.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class EffectiveStateFilterIT {

    private static final String QUERY = "dispatch_query";
    private static final String STATE = "state";
    private static final String TITLE = "title";
    private static final String RECEIPT = "receipt";
    private static final String NEXT_CURSOR = "next_cursor";
    private static final List<String> STATES = List.of("draft", "open", "active", "on_hold",
        "delivered", "closed");

    @Inject TestIdentityAssociation identity;

    private String selector;
    private String instance;

    @BeforeEach
    void stage() {
        ReadWire.stage();
        SurfaceFixture.asConsole(identity);
        selector = ReadWire.plant("state-filter");
        instance = String.valueOf(ReadWire.started(selector, Map.of(TITLE, "an instance"))
            .get(InstanceWire.ADDRESS));
    }

    @Test
    void every_task_is_listed_under_exactly_the_state_a_read_reports() {
        Map<String, String> staged = staged();

        Map<String, String> read = new LinkedHashMap<>();
        for (String task : staged.keySet()) {
            read.put(task, String.valueOf(ReadWire.fields(ReadWire.head(task)).get(STATE)));
        }
        assertThat(read).as("each situation stands as the read reports it")
            .isEqualTo(staged);

        Set<String> listedOnce = new TreeSet<>();
        for (String state : STATES) {
            Set<String> listed = listed(state);
            Set<String> expected = new TreeSet<>();
            read.forEach((task, reported) -> {
                if (reported.equals(state)) {
                    expected.add(task);
                }
            });
            assertThat(listed).as("the tasks listed under %s are those a read reports %s",
                state, state).isEqualTo(expected);
            for (String task : listed) {
                assertThat(listedOnce.add(task)).as("%s is listed under one state alone", task)
                    .isTrue();
            }
        }
        assertThat(listedOnce).as("every task is listed under some state")
            .isEqualTo(new TreeSet<>(read.keySet()));
    }

    @Test
    void two_states_as_alternatives_list_the_tasks_of_either_and_a_draft_alone_the_drafts() {
        Map<String, String> staged = staged();
        Set<String> openOrActive = new TreeSet<>();
        Set<String> drafts = new TreeSet<>();
        for (String task : staged.keySet()) {
            String reported = String.valueOf(ReadWire.fields(ReadWire.head(task)).get(STATE));
            if (reported.equals("open") || reported.equals("active")) {
                openOrActive.add(task);
            }
            if (reported.equals("draft")) {
                drafts.add(task);
            }
        }
        assertThat(openOrActive).as("the expectation itself holds both").hasSizeGreaterThan(2);

        assertThat(listed("open,active")).isEqualTo(openOrActive);
        assertThat(listed("draft")).isEqualTo(drafts);
    }

    // -----------------------------------------------------------------------

    /**
     * A task of every situation in the one instance, each made by the calls
     * that lead there; answers the address of each with the state the test
     * means it to stand in.
     */
    private Map<String, String> staged() {
        Map<String, String> staged = new LinkedHashMap<>();
        SurfaceFixture.asConsole(identity);
        staged.put(String.valueOf(ReadWire.drafted(selector, instance, Map.of(TITLE, "a draft"))
            .get(InstanceWire.ADDRESS)), "draft");
        staged.put(sent("open"), "open");
        String withdrawn = sent("withdrawn");
        ReadWire.on("dispatch_withdraw", ReadWire.head(withdrawn), Map.of());
        staged.put(withdrawn, "closed");

        String active = sent("active");
        String dependency = sent("on hold for a dependency");
        String question = sent("on hold for a question");
        String delivered = sent("delivered");
        String once = sent("lapsed once");
        String twice = sent("lapsed twice");
        String parked = sent("parked");

        SurfaceFixture.asExecutor(identity);
        claim(active);
        staged.put(active, "active");
        Map<String, Object> claimed = claim(dependency);
        ReadWire.on("dispatch_hold", claimed, Map.of(RECEIPT, claimed.get(RECEIPT),
            InstanceWire.FIELDS, Map.of("reason", "dependency")));
        staged.put(dependency, "on_hold");
        claimed = claim(question);
        ReadWire.on("dispatch_ask", claimed, Map.of(RECEIPT, claimed.get(RECEIPT),
            InstanceWire.FIELDS, Map.of("questions", List.of(question()))));
        staged.put(question, "on_hold");
        claimed = claim(delivered);
        ReadWire.on("dispatch_deliver", claimed, Map.of(RECEIPT, claimed.get(RECEIPT),
            InstanceWire.FIELDS, Map.of("text", "the answer", "verdict", "green",
                "outcome", ReadWire.LABEL, "translation_basis", "the basis")));
        staged.put(delivered, "delivered");
        lapses(once, 1);
        staged.put(once, "open");
        lapses(twice, 2);
        staged.put(twice, "open");
        lapses(parked, 3);
        staged.put(parked, "on_hold");
        SurfaceFixture.asConsole(identity);
        return staged;
    }

    /** A task of the activity review, created and sent by the console; answers its address. */
    private String sent(String title) {
        return String.valueOf(ReadWire.sent(selector, instance, Map.of(TITLE, title))
            .get(InstanceWire.ADDRESS));
    }

    private static Map<String, Object> claim(String task) {
        return InstanceWire.answer(InstanceWire.mcp("dispatch_claim",
            Map.of(InstanceWire.ADDRESS, task)));
    }

    /** Claims a task and lets its hold lapse, as often as given. */
    private static void lapses(String task, int count) {
        for (int lapse = 0; lapse < count; lapse++) {
            claim(task);
            PlatformFixture.run("UPDATE dispatch.lease SET expires_at = now() - interval "
                + "'1 minute' WHERE holding_id IN (SELECT id FROM dispatch.holding "
                + "WHERE task_id = " + TaskWire.taskId(task) + ")");
        }
    }

    /** One question in free text, required. */
    private static Map<String, Object> question() {
        Map<String, Object> question = new LinkedHashMap<>();
        question.put("id", "q1");
        question.put("text", "Which way?");
        question.put("selection", "none");
        question.put("required", true);
        return question;
    }

    /** The addresses of the tasks of the selector a listing under the state filter given lists. */
    private Set<String> listed(String states) {
        Set<String> listed = new TreeSet<>();
        String after = null;
        for (int pages = 0; pages < 20; pages++) {
            Map<String, Object> arguments = new LinkedHashMap<>();
            arguments.put("scope", InstanceWire.SLUG);
            arguments.put("selector", selector);
            arguments.put(STATE, states);
            arguments.put("page_size", 3);
            putAfter(arguments, after);
            Map<String, Object> page = InstanceWire.answer(InstanceWire.mcp(QUERY, arguments));
            for (Map<String, Object> entry : objects(page)) {
                listed.add(String.valueOf(entry.get(InstanceWire.ADDRESS)));
            }
            if (!page.containsKey(NEXT_CURSOR)) {
                return listed;
            }
            after = String.valueOf(page.get(NEXT_CURSOR));
        }
        throw new AssertionError("the pages under " + states + " did not end");
    }

    private static void putAfter(Map<String, Object> arguments, @Nullable String after) {
        if (after != null) {
            arguments.put("after", after);
        }
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> objects(Map<String, Object> page) {
        return new ArrayList<>((List<Map<String, Object>>) page.get("objects"));
    }
}
