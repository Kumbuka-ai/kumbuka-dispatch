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

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The tags of a task (ADR-0054; REA-0010 D5, D22, D29, D40): {@code
 * tag_attach}, {@code tag_detach}, the member {@code tags} of a read and of an
 * entry of {@code query}, and the filter {@code tag}.
 *
 * <p>The vocabulary is declared in {@code platform.tag} as the platform
 * declares it, and the service reads it through {@code platform.tag_access}
 * alone. That a task carries a tag is a reference of the kind {@code tag} of
 * the task, its value the platform's identifier of the tag, set by an act
 * {@code tag} and ended by an act {@code untag}; the tests read both rows by
 * SQL as the store holds them. Every token is fresh per test, so no test reads
 * what another declared or attached.
 *
 * <p>A tag is no change of the task's work: the tests hold its conflict token
 * to that, and show the calls taken from the first send on, in an open and a
 * closed task, by both roles, and refused on a draft. The tags of a task the
 * copy of the cut-over brought over are planted by SQL as the copy writes them
 * and answered unchanged; the tags of another tenant are planted by the
 * administrator and seen nowhere.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class TaskTagIT {

    private static final String ATTACH = "dispatch_tag_attach";
    private static final String DETACH = "dispatch_tag_detach";
    private static final String TAGS = "tags";
    private static final String OFFENDERS = "offenders";
    private static final String INVALID = "ARGUMENT_INVALID";

    @Inject TestIdentityAssociation identity;

    /** A fresh prefix per test, so every token this test declares is its own. */
    private String run;
    private String selector;
    private String instance;

    @BeforeEach
    void stage() {
        ReadWire.stage();
        SurfaceFixture.asConsole(identity);
        run = "it" + InstanceWire.suffix();
        selector = ReadWire.plant("tags");
        instance = String.valueOf(ReadWire.started(selector, Map.of("title", "an instance"))
            .get(InstanceWire.ADDRESS));
    }

    // =======================================================================
    // Attach, read, filter, detach
    // =======================================================================

    @Test
    void attach_read_filter_and_detach_each_with_its_act_in_the_trace() {
        String task = sent("tagged");
        String untagged = sent("untagged");
        String router = declare("component:router");
        String alpha = declare("alpha");
        assertThat(ReadWire.fields(ReadWire.head(task))).as("without a tag, no member tags")
            .doesNotContainKey(TAGS);

        Map<String, Object> attached = InstanceWire.answer(attach(task, router));
        assertThat(attached.get(InstanceWire.ADDRESS)).isEqualTo(task);
        InstanceWire.answer(attach(task, alpha));
        assertThat(tags(ReadWire.head(task))).as("a read lists them in the order of their "
            + "characters").containsExactly(alpha, router);

        List<Map<String, Object>> listed = objects(query(Map.of("tag", router)));
        assertThat(listed).extracting(entry -> entry.get(InstanceWire.ADDRESS))
            .as("the filter lists the task that carries the tag").containsExactly(task);
        assertThat(tags(listed.get(0))).as("and its entry lists its tags in the same order")
            .containsExactly(alpha, router);
        Map<String, Object> plain = objects(query(Map.of())).stream()
            .filter(entry -> untagged.equals(entry.get(InstanceWire.ADDRESS)))
            .findFirst().orElseThrow();
        assertThat(ReadWire.fields(plain)).as("an entry without a tag has no member tags")
            .doesNotContainKey(TAGS);

        InstanceWire.answer(detach(task, router));
        assertThat(tags(ReadWire.head(task))).containsExactly(alpha);
        assertThat(objects(query(Map.of("tag", router)))).as("a detached tag lists nothing")
            .isEmpty();
        assertThat(InstanceWire.rows("SELECT value FROM dispatch.external_reference "
                + "WHERE task_id = ? AND kind = 'tag' AND ended_by_act_id IS NOT NULL",
                TaskWire.taskId(task)))
            .as("the ended reference stays on record").hasSize(1);
        assertThat(traceKinds(task)).as("the trace records each act on the task")
            .containsSubsequence("tag", "tag", "untag");
    }

    @Test
    void attaching_twice_writes_one_reference_and_detaching_a_tag_the_task_lacks_writes_nothing() {
        String task = sent("once");
        String tag = declare("component:once");
        String never = declare("component:never");
        InstanceWire.answer(attach(task, tag));
        Map<String, Long> before = DefinitionFixture.rowCounts();

        InstanceWire.answer(attach(task, tag));
        assertThat(DefinitionFixture.rowCounts()).as("a second attachment writes nothing")
            .isEqualTo(before);
        assertThat(InstanceWire.single("SELECT count(*) FROM dispatch.external_reference "
                + "WHERE task_id = ? AND kind = 'tag'", TaskWire.taskId(task)))
            .as("one reference").isEqualTo(1);
        assertThat(InstanceWire.single("SELECT count(*) FROM dispatch.act WHERE task_id = ? "
                + "AND kind = 'tag'", TaskWire.taskId(task)))
            .as("and one act").isEqualTo(1);

        InstanceWire.answer(detach(task, never));
        assertThat(DefinitionFixture.rowCounts()).as("detaching a tag the task lacks writes "
            + "nothing").isEqualTo(before);
        assertThat(tags(ReadWire.head(task))).containsExactly(tag);
    }

    @Test
    void attach_and_detach_leave_the_conflict_token_of_the_task_as_it_is() {
        String task = sent("untouched");
        String tag = declare("component:token");
        Object before = ReadWire.head(task).get(InstanceWire.TOKEN);

        Map<String, Object> attached = InstanceWire.answer(attach(task, tag));
        assertThat(attached.get(InstanceWire.TOKEN)).as("the token the answer carries")
            .isEqualTo(before);
        assertThat(ReadWire.head(task).get(InstanceWire.TOKEN)).as("the token a read gives")
            .isEqualTo(before);
        InstanceWire.answer(detach(task, tag));
        assertThat(ReadWire.head(task).get(InstanceWire.TOKEN)).as("and after a detach")
            .isEqualTo(before);
    }

    @Test
    void a_closed_task_takes_a_tag_and_keeps_its_state() {
        Map<String, Object> closing = ReadWire.sent(selector, instance, Map.of("title", "closed"));
        ReadWire.on("dispatch_withdraw", closing, Map.of());
        String task = String.valueOf(closing.get(InstanceWire.ADDRESS));
        String tag = declare("phase:closed");

        InstanceWire.answer(attach(task, tag));

        Map<String, Object> fields = ReadWire.fields(ReadWire.head(task));
        assertThat(fields).containsEntry(InstanceWire.STATE, "closed")
            .containsEntry(TAGS, List.of(tag));
        assertThat(InstanceWire.single("SELECT count(*) FROM dispatch.act WHERE task_id = ? "
                + "AND kind = 'tag' AND to_state = 'closed'", TaskWire.taskId(task)))
            .as("the act leaves the task in the state it stands in").isEqualTo(1);
    }

    @Test
    void both_roles_attach_and_detach_whatever_part_they_take() {
        String task = sent("by an executor");
        String tag = declare("component:anyone");

        SurfaceFixture.asExecutor(identity);
        InstanceWire.answer(attach(task, tag));
        assertThat(tags(ReadWire.head(task)))
            .as("an executor that neither commissioned nor holds the task attaches")
            .containsExactly(tag);
        InstanceWire.answer(detach(task, tag));
        assertThat(ReadWire.fields(ReadWire.head(task))).doesNotContainKey(TAGS);

        SurfaceFixture.asConsole(identity);
        InstanceWire.answer(attach(task, tag));
        assertThat(tags(ReadWire.head(task))).as("and so does the console").containsExactly(tag);

        SurfaceFixture.asCapacitylessToken(identity);
        assertThat(InstanceWire.refusal(detach(task, tag)).get(InstanceWire.REASON))
            .as("a token without either role sees no scope of the service")
            .isEqualTo("NOT_FOUND");
        SurfaceFixture.asConsole(identity);
        assertThat(tags(ReadWire.head(task))).as("and the tag stays").containsExactly(tag);
    }

    // =======================================================================
    // Refusals
    // =======================================================================

    @Test
    void a_draft_takes_no_tag_and_nothing_is_written() {
        String draft = String.valueOf(ReadWire.drafted(selector, instance,
            Map.of("title", "a draft")).get(InstanceWire.ADDRESS));
        String tag = declare("component:draft");
        Map<String, Long> before = DefinitionFixture.rowCounts();

        for (Response refused : List.of(attach(draft, tag), detach(draft, tag))) {
            Map<String, Object> refusal = InstanceWire.refusal(refused);
            assertThat(refusal.get(InstanceWire.REASON)).isEqualTo(InstanceWire.TRANSITION_REFUSED);
            assertThat(InstanceWire.data(refusal)).containsEntry(InstanceWire.STATE, "draft");
        }
        assertThat(DefinitionFixture.rowCounts()).as("nothing was written").isEqualTo(before);
    }

    @Test
    void an_unknown_token_is_refused_naming_the_tag_and_never_the_token() {
        String task = sent("unknown");
        String token = run + "-undeclared";
        Map<String, Long> before = DefinitionFixture.rowCounts();

        for (String call : List.of(ATTACH, DETACH)) {
            Response refused = InstanceWire.mcp(call, arguments(task, token));
            Map<String, Object> refusal = InstanceWire.refusal(refused);
            assertThat(refusal.get(InstanceWire.REASON)).as(call).isEqualTo(INVALID);
            assertThat(InstanceWire.data(refusal).get(OFFENDERS)).as(call)
                .isEqualTo(List.of("fields.tag"));
            assertThat(refused.asString()).as("%s names no token", call).doesNotContain(token);
        }
        assertThat(DefinitionFixture.rowCounts()).as("nothing was written").isEqualTo(before);
    }

    @Test
    void a_withdrawn_tag_is_refused_on_attach_and_detaches_from_a_task_that_carries_it() {
        String task = sent("withdrawn");
        String other = sent("withdrawn other");
        String tag = declare("component:retiring");
        InstanceWire.answer(attach(task, tag));
        PlatformFixture.run("UPDATE platform.tag SET status = 'withdrawn', withdrawn_at = now() "
            + "WHERE token = '" + tag + "'");

        assertThat(tags(ReadWire.head(task))).as("a withdrawn tag stays readable")
            .containsExactly(tag);
        Response refused = attach(other, tag);
        Map<String, Object> refusal = InstanceWire.refusal(refused);
        assertThat(refusal.get(InstanceWire.REASON)).isEqualTo(INVALID);
        assertThat(InstanceWire.data(refusal).get(OFFENDERS)).isEqualTo(List.of("fields.tag"));
        assertThat(refused.asString()).doesNotContain(tag);
        assertThat(ReadWire.fields(ReadWire.head(other))).doesNotContainKey(TAGS);

        InstanceWire.answer(detach(task, tag));
        assertThat(ReadWire.fields(ReadWire.head(task))).as("detaching it is open")
            .doesNotContainKey(TAGS);
    }

    // =======================================================================
    // The copy, and another tenant
    // =======================================================================

    @Test
    void the_tags_of_a_copied_task_are_answered_unchanged_by_read_and_by_the_filter() {
        String task = sent("copied");
        String tag = declare("component:copied");
        String tagId = tagId(tag);
        long id = TaskWire.taskId(task);
        // As section 12 of the cut-over copy writes it: a reference of the
        // task, the platform's identifier as text, set by the first act of
        // the instance.
        PlatformFixture.run("INSERT INTO dispatch.external_reference (tenant_id, scope_id, "
            + "task_id, kind, value, set_by_act_id) SELECT t.tenant_id, t.scope_id, t.id, "
            + "'tag', '" + tagId + "', a.id FROM dispatch.task t JOIN dispatch.act a "
            + "ON a.tenant_id = t.tenant_id AND a.scope_id = t.scope_id "
            + "AND a.instance_id = t.instance_id AND a.sequence = 1 WHERE t.id = " + id);

        assertThat(tags(ReadWire.head(task))).containsExactly(tag);
        assertThat(objects(query(Map.of("tag", tag))))
            .extracting(entry -> entry.get(InstanceWire.ADDRESS)).containsExactly(task);
        InstanceWire.answer(detach(task, tag));
        assertThat(ReadWire.fields(ReadWire.head(task))).as("and detached as any other")
            .doesNotContainKey(TAGS);
    }

    @Test
    void the_tags_of_another_tenant_are_seen_neither_in_a_read_nor_through_the_filter() {
        String task = sent("tenant a");
        String own = declare("tenant:own");
        InstanceWire.answer(attach(task, own));

        // Tenant B: the same scope, the same selector, a task at the same
        // address, a tag of its own attached to it, and A's tag as well.
        // Planted by the administrator, as another deployment would.
        String tenantB = UUID.randomUUID().toString();
        String foreign = run + "-tenant-b";
        String foreignId = declareIn(tenantB, foreign);
        long number = InstanceWire.number(instance);
        String sub = task.substring(task.lastIndexOf('.') + 1);
        String tenant = "CAST('" + tenantB + "' AS uuid), CAST('"
            + SubstrateDatabaseResource.SCOPE_ID + "' AS uuid)";
        PlatformFixture.run("WITH s AS (INSERT INTO dispatch.selector (tenant_id, scope_id, name) "
            + "VALUES (" + tenant + ", '" + selector + "') RETURNING id), "
            + "v AS (INSERT INTO dispatch.definition_version (tenant_id, scope_id, selector_id, "
            + "version, verdict_required, outcome_required, state) SELECT " + tenant
            + ", s.id, 1, false, false, 'active' FROM s RETURNING id, selector_id), "
            + "i AS (INSERT INTO dispatch.instance (tenant_id, scope_id, selector_id, number, "
            + "definition_version_id) SELECT " + tenant + ", v.selector_id, " + number
            + ", v.id FROM v RETURNING id), "
            + "a AS (INSERT INTO dispatch.act (tenant_id, scope_id, instance_id, sequence, kind, "
            + "actor_subject, path, at, to_state) SELECT " + tenant + ", i.id, 1, 'import', "
            + "'tenant-b', 'interface', now(), 'running' FROM i RETURNING id, instance_id), "
            + "t AS (INSERT INTO dispatch.task (tenant_id, scope_id, instance_id, sub, title, "
            + "state) SELECT " + tenant + ", a.instance_id, " + sub + ", 'tenant b', 'open' "
            + "FROM a RETURNING id) "
            + "INSERT INTO dispatch.external_reference (tenant_id, scope_id, task_id, kind, value, "
            + "set_by_act_id) SELECT " + tenant + ", t.id, 'tag', x.value, a.id "
            + "FROM t, a, (VALUES ('" + foreignId + "'), ('" + tagId(own) + "')) AS x (value)");

        assertThat(tags(ReadWire.head(task))).as("the read of A's task at the same address")
            .containsExactly(own);
        assertThat(objects(query(Map.of("tag", foreign)))).as("B's token lists nothing in A")
            .isEmpty();
        assertThat(objects(query(Map.of("tag", own))))
            .extracting(entry -> entry.get(InstanceWire.ADDRESS))
            .as("A's token lists A's task once, and nothing of B").containsExactly(task);
        assertThat(InstanceWire.refusal(attach(task, foreign)).get(InstanceWire.REASON))
            .as("B's token is no token of A's scope").isEqualTo(INVALID);
    }

    // -----------------------------------------------------------------------

    /** A task created and sent by the console in the instance of the test; answers its address. */
    private String sent(String title) {
        return String.valueOf(ReadWire.sent(selector, instance, Map.of("title", title))
            .get(InstanceWire.ADDRESS));
    }

    /** Declares a tag in the probe's own scope and tenant; answers its token. */
    private String declare(String name) {
        String token = run + "-" + name;
        declareIn(SubstrateDatabaseResource.TENANT_ID, token);
        return token;
    }

    /** Declares a tag of the probe's scope as the platform does, as the administrator. */
    private static String declareIn(String tenant, String token) {
        String id = UUID.randomUUID().toString();
        PlatformFixture.run("INSERT INTO platform.tag (id, tenant_id, scope_id, token, "
            + "created_by) VALUES ('" + id + "', '" + tenant + "', '"
            + SubstrateDatabaseResource.SCOPE_ID + "', '" + token + "', 'platform-fixture')");
        return id;
    }

    /** The platform's identifier of a tag of the probe's tenant, by its token. */
    private static String tagId(String token) {
        return String.valueOf(InstanceWire.rows("SELECT id::text AS id FROM platform.tag "
            + "WHERE token = ? AND tenant_id = ?::uuid", token, SubstrateDatabaseResource.TENANT_ID)
            .get(0).get("id"));
    }

    private static Map<String, Object> arguments(String address, String token) {
        return Map.of(InstanceWire.ADDRESS, address, InstanceWire.FIELDS, Map.of("tag", token));
    }

    private static Response attach(String address, String token) {
        return InstanceWire.mcp(ATTACH, arguments(address, token));
    }

    private static Response detach(String address, String token) {
        return InstanceWire.mcp(DETACH, arguments(address, token));
    }

    /** {@code query} of the tasks of the selector of the test, with the filters given. */
    private Map<String, Object> query(Map<String, Object> filters) {
        Map<String, Object> call = new LinkedHashMap<>();
        call.put("scope", InstanceWire.SLUG);
        call.put("selector", selector);
        call.put("page_size", 200);
        call.putAll(filters);
        return InstanceWire.answer(InstanceWire.mcp("dispatch_query", call));
    }

    /** The kinds of the acts on a task, as {@code read_trace} of its instance answers them. */
    private List<Object> traceKinds(String task) {
        return objects(InstanceWire.answer(InstanceWire.mcp(ReadWire.READ_TRACE,
                Map.of(InstanceWire.ADDRESS, instance, "page_size", 200)))).stream()
            .filter(entry -> task.equals(entry.get("task")))
            .map(entry -> entry.get("kind"))
            .toList();
    }

    @SuppressWarnings("unchecked")
    private static List<String> tags(Map<String, Object> answer) {
        return (List<String>) ReadWire.fields(answer).get(TAGS);
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> objects(Map<String, Object> listing) {
        return (List<Map<String, Object>>) listing.get("objects");
    }
}
