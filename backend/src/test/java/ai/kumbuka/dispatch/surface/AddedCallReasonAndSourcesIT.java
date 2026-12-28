/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import ai.kumbuka.dispatch.contract.Contract;
import ai.kumbuka.dispatch.domain.ReplacedTaskVisibility;
import ai.kumbuka.dispatch.domain.ValueSource;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.security.runtime.QuarkusPrincipal;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.test.security.TestIdentityAssociation;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.smallrye.mutiny.Uni;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * A call a part added refused with a reason of the part's, and the sources a
 * part names for the acts {@code added_call} in the trace (REA-0029 D19 (2),
 * (3), step S4a-3), on REST and on the assistant surface: the double {@link
 * ReplacedAddedCalls} adds {@value ReplacedAddedCalls#CALL}, refuses it on
 * demand with a reason after it wrote, and names on demand the sources a
 * supplier makes for every act of a page; the double {@link
 * ReplacedTaskVisibility} hides a task on demand.
 *
 * <ul>
 *   <li><b>R1</b> The refusal with the reason {@code probe reason 7f3a} is
 *       {@code ROLE_INSUFFICIENT} 403, its message names the call and the
 *       reason, worded as the contract copy words {@code roleAddedCall}, {@code next} the calls open on the instance; nothing stays
 *       written, no key either, and the same key is refused again.</li>
 *   <li><b>R2</b> A reason of 501 characters, or with a line break, is an
 *       unexpected failure, and the answer does not carry it.</li>
 *   <li><b>R3</b> The source {@code probe_field}, task 1, {@code probe
 *       detail 2c9e} stands under {@code value_sources} of the entry of the
 *       act {@code added_call}, the task as its complete address; no other
 *       entry carries the member.</li>
 *   <li><b>R4</b> The same, the task hidden: {@code field} and {@code
 *       detail}, no {@code task}; the pages of the trace and their order are
 *       those without sources.</li>
 *   <li><b>R5</b> A sub-number the instance has no task of, and a detail of
 *       201 characters, are an unexpected failure of the read of the
 *       trace.</li>
 *   <li><b>R7</b> A reason {@code probe {call} {0} 9b1d} stands in the message
 *       as given, its placeholders not filled, the call at its own place as
 *       in R1; a reason of exactly 500 code points, one of them outside the
 *       Basic Multilingual Plane, is {@code ROLE_INSUFFICIENT} with the reason
 *       in the message, not an unexpected failure.</li>
 * </ul>
 *
 * <p>Every expectation is a literal of the order or of this test, never read
 * from the service. Runs against a real PostgreSQL under the service's runtime
 * role; nothing a refused call would have written is looked for in one table
 * alone, but in every row of every table of the schema ({@link ProbeStore}).
 */
@QuarkusTest
@TestProfile(AddedCallReasonAndSourcesIT.AddingACallAndHidingATask.class)
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class AddedCallReasonAndSourcesIT {

    /** The profile that enables the double of the added calls and the double of the visibility. */
    public static class AddingACallAndHidingATask implements QuarkusTestProfile {

        @Override
        public Set<Class<?>> getEnabledAlternatives() {
            return Set.of(ReplacedAddedCalls.class, ReplacedTaskVisibility.class);
        }
    }

    private static final String CALL = "set_summary";
    private static final String TOOL = "dispatch_set_summary";
    private static final String PERMISSION = "example.summary.set";
    private static final String FIELD = "summary";
    private static final String REASON_TEXT = "probe reason 7f3a";
    private static final String SOURCE_FIELD = "probe_field";
    private static final String SOURCE_DETAIL = "probe detail 2c9e";
    private static final String VALUE_SOURCES = "value_sources";
    private static final String OBJECTS = "objects";
    private static final String ADDRESS = "address";
    private static final String FIELDS = "fields";
    private static final String KEY = "idempotency_key";
    private static final String REASON = "reason";
    private static final String ROLE_INSUFFICIENT = "ROLE_INSUFFICIENT";
    private static final String UNEXPECTED_FAILURE = "UNEXPECTED_FAILURE";
    private static final String PAGE_SIZE = "page_size";

    /** The calls open to the console caller holding the permission on a running instance. */
    private static final List<String> OPEN = List.of("dispatch_conclude",
        "dispatch_instance_withdraw", "dispatch_reference_attach", "dispatch_reference_detach",
        TOOL);

    @Inject TestIdentityAssociation identity;
    @Inject ReplacedAddedCalls part;
    @Inject ReplacedTaskVisibility visibility;

    @BeforeEach
    void stage() {
        ReadWire.stage();
        holding();
        part.reset();
        visibility.reset();
    }

    // =======================================================================
    // R1: the refusal with a reason
    // =======================================================================

    /**
     * R1: the part refuses after it wrote, with {@code probe reason 7f3a}: on
     * both surfaces {@code ROLE_INSUFFICIENT}, over REST with 403, the message
     * naming the call as the surface names it and the reason, {@code next}
     * the calls open on the instance; the instance carries no new act and no
     * value, no key is written, and the call repeated under the same key is
     * refused again and handed to the part again.
     */
    @Test
    void a_refusal_with_a_reason_is_role_insufficient_and_writes_nothing() {
        String address = started();
        part.refuseWith(REASON_TEXT);
        Map<String, String> before = ProbeStore.fingerprint();

        for (boolean overRest : List.of(false, true)) {
            String key = "zz-key-reason-" + InstanceWire.suffix();
            String call = overRest ? CALL : TOOL;
            for (int attempt = 1; attempt <= 2; attempt++) {
                Response refused = added(address, "zz-refused-value", key, overRest);
                Map<String, Object> refusal = envelope(refused, overRest);
                String which = (overRest ? "REST" : "MCP") + " attempt " + attempt;
                assertThat(refusal.get(REASON)).as(which).isEqualTo(ROLE_INSUFFICIENT);
                if (overRest) {
                    assertThat(refused.statusCode()).as(which).isEqualTo(403);
                }
                assertThat(String.valueOf(refusal.get("message"))).as(which)
                    .contains(REASON_TEXT).contains(call);
                assertThat(refusal.get("message")).as(which + ": the message of the contract copy")
                    .isEqualTo(Contract.messages().get("roleAddedCall")[1]
                        .replace("{call}", call).replace("{reason}", REASON_TEXT));
                assertThat(InstanceWire.data(refusal).get("attempted")).as(which).isEqualTo(call);
                assertThat(steps(InstanceWire.data(refusal))).as(which
                        + ": the calls open on the instance")
                    .isEqualTo(overRest ? restNames(OPEN) : OPEN);
                assertThat(refused.asString()).as(which).doesNotContain("zz-refused-value");
            }
            assertThat(ProbeStore.fingerprint()).as("no act, no value and no key stay written")
                .isEqualTo(before);
        }
        assertThat(acts(address)).containsExactly("start");
        assertThat(part.made()).as("every attempt, the repeats among them, reached the part")
            .hasSize(4);
    }

    // =======================================================================
    // R2: a reason outside its form
    // =======================================================================

    /**
     * R2: a reason of 501 characters, and one with a line break, are a defect
     * of the part: on both surfaces {@code UNEXPECTED_FAILURE}, the answer
     * carries no part of the reason, and nothing stays written.
     */
    @Test
    void a_reason_outside_its_form_is_an_unexpected_failure_without_the_reason() {
        String address = started();
        String tooLong = "zz-long-reason-" + "x".repeat(486);
        assertThat(tooLong).hasSize(501);
        String broken = "zz-first-line\nzz-second-line";
        Map<String, String> before = ProbeStore.fingerprint();

        for (String reason : List.of(tooLong, broken)) {
            part.reset();
            part.refuseWith(reason);
            for (boolean overRest : List.of(false, true)) {
                Response refused = added(address, "zz-value", null, overRest);
                String which = (overRest ? "REST " : "MCP ") + reason.length();
                assertThat(envelope(refused, overRest).get(REASON)).as(which)
                    .isEqualTo(UNEXPECTED_FAILURE);
                assertThat(refused.asString()).as(which)
                    .doesNotContain("zz-long-reason").doesNotContain("zz-first-line")
                    .doesNotContain("zz-second-line");
            }
        }
        assertThat(ProbeStore.fingerprint()).isEqualTo(before);
        assertThat(acts(address)).containsExactly("start");
    }

    // =======================================================================
    // R3, R4: the sources in the trace
    // =======================================================================

    /**
     * R3: the part names for the act {@code added_call} the source {@code
     * probe_field}, task 1, {@code probe detail 2c9e}: the entry of the act
     * carries exactly it under {@code value_sources}, the task as the complete
     * address of task 1 of the instance; no other entry carries the member.
     * On both surfaces; the part is asked once for each page, and the task the
     * source names is put to the visibility in one call more for the page,
     * where a source names none in no call more.
     */
    @Test
    void the_trace_names_the_sources_of_an_added_call() {
        String instance = startedWithATask();
        part.nameSources(() -> List.of(new ValueSource(SOURCE_FIELD, 1, SOURCE_DETAIL)));

        for (boolean overRest : List.of(false, true)) {
            List<Map<String, Object>> entries = objects(trace(instance, Map.of(), overRest),
                overRest);
            Map<String, Object> source = new LinkedHashMap<>();
            source.put("field", SOURCE_FIELD);
            source.put("task", instance + ".1");
            source.put("detail", SOURCE_DETAIL);
            assertThat(added(entries).get(VALUE_SOURCES)).as(overRest ? "REST" : "MCP")
                .isEqualTo(List.of(source));
            assertThat(entries).filteredOn(entry -> !"added_call".equals(entry.get("kind")))
                .as("no other entry carries the member").isNotEmpty()
                .noneMatch(entry -> entry.containsKey(VALUE_SOURCES));
        }
        assertThat(part.asked()).as("asked once for each of the two pages, about the one act")
            .hasSize(2).allMatch(page -> page.size() == 1);

        part.nameSources(List::of);
        visibility.reset();
        trace(instance, Map.of(), false);
        int without = visibility.calls().size();
        part.nameSources(() -> List.of(new ValueSource(SOURCE_FIELD, 1, SOURCE_DETAIL)));
        visibility.reset();
        trace(instance, Map.of(), false);
        assertThat(visibility.calls()).as("the task a source names is asked once more for the "
                + "page, and alone").hasSize(without + 1)
            .last().extracting(ReplacedTaskVisibility.Call::asked)
            .isEqualTo(List.of(instance + ".1"));
    }

    /**
     * R4: as R3, task 1 hidden from the reader: the entry carries {@code
     * field} and {@code detail} and no {@code task}. The pages of the trace,
     * read two acts at a time, and the order of their acts are the same as
     * with no source named. On both surfaces.
     */
    @Test
    void a_hidden_task_is_left_out_of_its_source_and_the_pages_stay() {
        String instance = startedWithATask();
        visibility.hide(instance + ".1");

        for (boolean overRest : List.of(false, true)) {
            part.nameSources(List::of);
            List<List<String>> without = pages(instance, overRest);
            part.nameSources(() -> List.of(new ValueSource(SOURCE_FIELD, 1, SOURCE_DETAIL)));
            List<List<String>> with = pages(instance, overRest);
            assertThat(with).as("the pages and their order with sources, as without")
                .isEqualTo(without);
            assertThat(with.stream().flatMap(List::stream).toList())
                .as("the acts the reader sees: the task's are hidden")
                .containsExactly("start", "added_call");

            List<Map<String, Object>> entries = objects(trace(instance, Map.of(), overRest),
                overRest);
            Map<String, Object> source = new LinkedHashMap<>();
            source.put("field", SOURCE_FIELD);
            source.put("detail", SOURCE_DETAIL);
            assertThat(added(entries).get(VALUE_SOURCES)).as(overRest ? "REST" : "MCP")
                .isEqualTo(List.of(source));
        }
    }

    // =======================================================================
    // R5: a source outside its form
    // =======================================================================

    /**
     * R5: a sub-number the instance has no task of, and a detail of 201
     * characters, are a defect of the part: the read of the trace is an
     * unexpected failure on both surfaces, and its answer carries no part of
     * the detail.
     */
    @Test
    void a_source_outside_its_form_fails_the_read_of_the_trace() {
        String instance = startedWithATask();
        String tooLong = "zz-long-detail-" + "y".repeat(186);
        assertThat(tooLong).hasSize(201);

        for (boolean overRest : List.of(false, true)) {
            part.nameSources(() -> List.of(new ValueSource(SOURCE_FIELD, 99, SOURCE_DETAIL)));
            Response absent = trace(instance, Map.of(), overRest);
            assertThat(envelope(absent, overRest).get(REASON))
                .as("a task the instance does not have").isEqualTo(UNEXPECTED_FAILURE);

            part.nameSources(() -> List.of(new ValueSource(SOURCE_FIELD, null, tooLong)));
            Response long201 = trace(instance, Map.of(), overRest);
            assertThat(envelope(long201, overRest).get(REASON))
                .as("a detail of 201 characters").isEqualTo(UNEXPECTED_FAILURE);
            assertThat(long201.asString()).doesNotContain("zz-long-detail");
        }
    }

    // =======================================================================
    // R7: the reason as given, and at the edge of its form
    // =======================================================================

    /**
     * R7: (a) the part refuses with {@code probe {call} {0} 9b1d}: on both
     * surfaces the message carries the reason word for word, {@code {call}}
     * and {@code {0}} not filled, and the call stands at its own place as in
     * R1; (b) a reason of exactly 500 code points, one of them U+1F600, is
     * {@code ROLE_INSUFFICIENT} with the reason in the message, not {@code
     * UNEXPECTED_FAILURE}. The messages are literals of this test.
     */
    @Test
    void a_reason_stands_as_given_and_500_code_points_are_within_its_form() {
        String address = started();
        String placeholders = "probe {call} {0} 9b1d";
        String edge = "zz-edge-\uD83D\uDE00" + "w".repeat(491);
        assertThat(edge.codePointCount(0, edge.length())).as("500 code points").isEqualTo(500);
        assertThat(edge).as("one of them outside the BMP, so 501 UTF-16 units").hasSize(501);

        for (String reason : List.of(placeholders, edge)) {
            part.reset();
            part.refuseWith(reason);
            for (boolean overRest : List.of(false, true)) {
                Response refused = added(address, "zz-value", null, overRest);
                Map<String, Object> refusal = envelope(refused, overRest);
                String which = (overRest ? "REST " : "MCP ") + reason.length();
                assertThat(refusal.get(REASON)).as(which).isEqualTo(ROLE_INSUFFICIENT);
                if (overRest) {
                    assertThat(refused.statusCode()).as(which).isEqualTo(403);
                }
                String call = overRest ? "set_summary" : "dispatch_set_summary";
                assertThat(refusal.get("message")).as(which)
                    .isEqualTo(call + " on this instance is not permitted to the identity of "
                        + "this call, for the reason the build gives: " + reason);
            }
        }
        assertThat(acts(address)).containsExactly("start");
    }

    // -----------------------------------------------------------------------

    /** A running instance of a planted selector, without a task; its address. */
    private static String started() {
        return InstanceWire.started(InstanceWire.plant("added-reason").selector());
    }

    /**
     * A running instance with a draft as task 1 and an act {@code added_call}
     * after it, written by the double; the instance's address.
     */
    private String startedWithATask() {
        String selector = TaskWire.plant("added-sources", "review").selector();
        String instance = TaskWire.started(selector);
        String task = String.valueOf(TaskWire.drafted(selector, instance, "a task")
            .get(ADDRESS));
        assertThat(task).as("the first task of the instance").isEqualTo(instance + ".1");
        InstanceWire.answer(InstanceWire.mcp(TOOL, Map.of(ADDRESS, instance,
            FIELDS, Map.of(FIELD, "zz-summary"))));
        return instance;
    }

    /** The added call with the summary given, over either surface, with the key where one is given. */
    private static Response added(String address, String summary, @Nullable String key,
                                  boolean overRest) {
        if (overRest) {
            var request = given().contentType(ContentType.JSON)
                .body(Map.of(FIELDS, Map.of(FIELD, summary)));
            if (key != null) {
                request = request.header("Idempotency-Key", key);
            }
            return request.post(InstanceWire.path(address) + ":" + CALL);
        }
        Map<String, Object> arguments = new LinkedHashMap<>();
        arguments.put(ADDRESS, address);
        if (key != null) {
            arguments.put(KEY, key);
        }
        arguments.put(FIELDS, Map.of(FIELD, summary));
        return InstanceWire.mcp(TOOL, arguments);
    }

    /** A read of the trace with the query given, over either surface. */
    private static Response trace(String address, Map<String, Object> query, boolean overRest) {
        if (overRest) {
            return ReadWire.rest(address, "read_trace", query);
        }
        Map<String, Object> arguments = new LinkedHashMap<>(query);
        arguments.put(ADDRESS, address);
        return InstanceWire.mcp(ReadWire.READ_TRACE, arguments);
    }

    /** Every page of the trace read two acts at a time, each as the kinds of its acts in order. */
    private static List<List<String>> pages(String address, boolean overRest) {
        List<List<String>> pages = new ArrayList<>();
        @Nullable String after = null;
        do {
            Map<String, Object> query = new LinkedHashMap<>();
            query.put(PAGE_SIZE, 2);
            if (after != null) {
                query.put("after", after);
            }
            Response page = trace(address, query, overRest);
            Map<String, Object> answer = envelope(page, overRest);
            pages.add(objects(page, overRest).stream()
                .map(entry -> String.valueOf(entry.get("kind"))).toList());
            after = (String) answer.get("next_cursor");
        } while (after != null);
        return pages;
    }

    /** The answer, or the refusal's envelope, of a call over either surface. */
    private static Map<String, Object> envelope(Response response, boolean overRest) {
        return InstanceWire.object(response, overRest ? "$" : "result.structuredContent");
    }

    /** The entries of a page of the trace. */
    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> objects(Response page, boolean overRest) {
        Map<String, Object> answer = envelope(page, overRest);
        assertThat(answer).as(page.asString()).containsKey(OBJECTS);
        return (List<Map<String, Object>>) answer.get(OBJECTS);
    }

    /** The one entry of the act {@code added_call} among the entries given. */
    private static Map<String, Object> added(List<Map<String, Object>> entries) {
        List<Map<String, Object>> added = entries.stream()
            .filter(entry -> "added_call".equals(entry.get("kind"))).toList();
        assertThat(added).as("one act added_call").hasSize(1);
        return added.get(0);
    }

    /** The calls of the steps of a refusal's {@code data.next}. */
    @SuppressWarnings("unchecked")
    private static List<String> steps(Map<String, Object> data) {
        return ((List<Map<String, Object>>) data.get("next")).stream()
            .map(step -> String.valueOf(step.get("call"))).toList();
    }

    private static List<String> restNames(List<String> tools) {
        return tools.stream().map(tool -> tool.substring("dispatch_".length())).toList();
    }

    /** The kinds of the acts of the instance, as the store holds them, in their order. */
    private static List<String> acts(String address) {
        return InstanceWire.rows("SELECT kind FROM dispatch.act WHERE instance_id = ? "
                + "ORDER BY sequence", InstanceWire.instanceId(address))
            .stream().map(act -> String.valueOf(act.get("kind"))).toList();
    }

    /**
     * Calls as the probing member under the console role, holding the
     * permission of the added call over the probing scope, granted by a
     * checker of the test's; no realm role carries it.
     */
    private void holding() {
        SecurityIdentity caller = InterimRolePermissions.withPermissions(
            QuarkusSecurityIdentity.builder()
                .setPrincipal(new QuarkusPrincipal(InstanceWire.SUBJECT))
                .addRole(InstanceWire.CONSOLE)
                .build());
        identity.setTestIdentity(QuarkusSecurityIdentity.builder(caller)
            .addPermissionChecker(required -> Uni.createFrom().item(
                required instanceof ai.kumbuka.dispatch.domain.ScopePermission scoped
                    && PERMISSION.equals(scoped.getName())
                    && InstanceWire.SLUG.equals(scoped.scope())))
            .build());
    }
}
