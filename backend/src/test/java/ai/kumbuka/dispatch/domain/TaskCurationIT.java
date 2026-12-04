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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code relate} and {@code unrelate} on a closed task, and the rendering of
 * {@code curated_in} in its head (REA-0010 D40; ADR-0053; C6.5).
 *
 * <p>A relate sets the curation of a closed task to the complete address of
 * another task, in any scope and selector the caller can see, and ends the one
 * that held before, so exactly one runs; the same target once more writes
 * nothing. An unrelate ends it; on a task without a curation it writes
 * nothing. The head of {@code read} names the target as {@code curated_in},
 * and only to a caller whose directory shows the target's scope: the address
 * would tell the scope's name. A query entry is the lean head of a call and
 * names no curation.
 *
 * <p>Every expectation is written here from the order: the codes, the paths,
 * the rows of {@code external_reference} read by SQL as the store holds them.
 * The scope a caller cannot see is planted as the platform would publish it:
 * a project scope while the relate is made, then made private to the one
 * console identity, so that the same curation is seen by one caller and not
 * by another.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class TaskCurationIT {

    private static final String RELATE = "dispatch_relate";
    private static final String UNRELATE = "dispatch_unrelate";
    private static final String WITHDRAW = "dispatch_withdraw";
    private static final String CURATED_IN = "curated_in";
    private static final String OFFENDERS = "offenders";

    @Inject TestIdentityAssociation identity;

    private String selector;
    private String instance;

    @BeforeEach
    void stage() {
        ReadWire.stage();
        SurfaceFixture.asConsole(identity);
        selector = ReadWire.plant("curation");
        instance = String.valueOf(ReadWire.started(selector, Map.of("title", "an instance"))
            .get(InstanceWire.ADDRESS));
    }

    @Test
    void a_curation_target_is_named_to_a_caller_who_sees_its_scope_and_to_no_other() {
        Map<String, Object> closed = closedTask("curated");
        String task = address(closed);
        String first = address(ReadWire.sent(selector, instance, Map.of("title", "first target")));
        String inTheGlobalScope = targetIn(
            UUID.fromString(SubstrateDatabaseResource.GLOBAL_SCOPE_ID),
            SubstrateDatabaseResource.GLOBAL_SCOPE_SLUG);

        Map<String, Object> related = relate(closed, first);
        assertThat(ReadWire.fields(related).get(InstanceWire.STATE)).as("the task stays closed")
            .isEqualTo("closed");
        assertThat(ReadWire.fields(read(task))).containsEntry(CURATED_IN, first);
        assertThat(curations(task)).as("one curation runs").containsExactly(first);

        Map<String, Long> before = DefinitionFixture.rowCounts();
        Map<String, Object> again = relate(related, first);
        assertThat(DefinitionFixture.rowCounts()).as("the same target once more writes nothing")
            .isEqualTo(before);

        Map<String, Object> replaced = relate(again, inTheGlobalScope);
        assertThat(curations(task)).as("a relate to a new target ends the one before")
            .containsExactly(inTheGlobalScope);
        assertThat(InstanceWire.single("SELECT count(*) FROM dispatch.external_reference r "
                + "JOIN dispatch.act a ON a.id = r.ended_by_act_id WHERE r.task_id = ? "
                + "AND r.kind = 'curation' AND r.value = ? AND a.kind = 'relate'",
                TaskWire.taskId(task), first))
            .as("the first curation is ended by the act of the relate that replaced it")
            .isEqualTo(1);
        assertThat(ReadWire.fields(read(task))).as("a target in another scope the caller sees")
            .containsEntry(CURATED_IN, inTheGlobalScope);
        SurfaceFixture.asOtherConsole(identity);
        assertThat(ReadWire.fields(read(task))).as("and every caller who sees the global scope")
            .containsEntry(CURATED_IN, inTheGlobalScope);

        SurfaceFixture.asConsole(identity);
        String slug = "probe-curation-" + InstanceWire.suffix();
        UUID hiddenScope = UUID.randomUUID();
        PlatformFixture.run("INSERT INTO public.scope (id, tenant_id, slug, kind) VALUES ('"
            + hiddenScope + "', '" + SubstrateDatabaseResource.TENANT_ID + "', '" + slug
            + "', 'project')");
        String hidden = targetIn(hiddenScope, slug);
        Map<String, Object> intoHidden = relate(replaced, hidden);
        PlatformFixture.run("UPDATE public.scope SET kind = 'private', created_by = '"
            + SurfaceFixture.CONSOLE + "' WHERE id = '" + hiddenScope + "'");

        assertThat(ReadWire.fields(read(task)))
            .as("RED STATE: the console identity the scope is private to sees it named, so the "
                + "absence below is the directory's and no curation lost")
            .containsEntry(CURATED_IN, hidden);
        SurfaceFixture.asOtherConsole(identity);
        Map<String, Object> toAnother = ReadWire.fields(read(task));
        assertThat(toAnother).as("another caller, whose directory hides the scope, is told no "
            + "curation").doesNotContainKey(CURATED_IN);
        assertThat(String.valueOf(toAnother)).doesNotContain(slug);
        SurfaceFixture.asExecutor(identity);
        assertThat(ReadWire.fields(read(task))).as("nor is an executor")
            .doesNotContainKey(CURATED_IN);

        SurfaceFixture.asOtherConsole(identity);
        Map<String, Object> refused = InstanceWire.refusal(InstanceWire.mcp(RELATE,
            relating(intoHidden, hidden)));
        assertThat(refused.get(InstanceWire.REASON))
            .as("a target in a scope the caller cannot see is not found").isEqualTo("NOT_FOUND");
        assertThat(InstanceWire.refusal(InstanceWire.mcp(RELATE, relating(intoHidden,
                "dispatch://no-such-scope/" + selector + "/1.1"))).get(InstanceWire.REASON))
            .isEqualTo("NOT_FOUND");
        assertThat(curations(task)).as("the curation stands").containsExactly(hidden);
    }

    @Test
    void unrelate_ends_the_curation_and_on_a_task_without_one_writes_nothing() {
        Map<String, Object> closed = closedTask("unrelated");
        String task = address(closed);
        String target = address(ReadWire.sent(selector, instance, Map.of("title", "a target")));

        Map<String, Long> before = DefinitionFixture.rowCounts();
        Map<String, Object> nothingToEnd = ReadWire.on(UNRELATE, closed, Map.of());
        assertThat(DefinitionFixture.rowCounts())
            .as("an unrelate without a curation writes nothing").isEqualTo(before);

        Map<String, Object> related = relate(nothingToEnd, target);
        Map<String, Object> ended = ReadWire.on(UNRELATE, related, Map.of());
        assertThat(ReadWire.fields(ended).get(InstanceWire.STATE)).isEqualTo("closed");
        assertThat(curations(task)).as("no curation runs").isEmpty();
        assertThat(InstanceWire.single("SELECT count(*) FROM dispatch.external_reference r "
                + "JOIN dispatch.act a ON a.id = r.ended_by_act_id WHERE r.task_id = ? "
                + "AND r.kind = 'curation' AND a.kind = 'unrelate'", TaskWire.taskId(task)))
            .as("the ended curation stays on record with the act that ended it").isEqualTo(1);
        assertThat(ReadWire.fields(read(task))).doesNotContainKey(CURATED_IN);
        assertThat(kinds(task)).as("the trace records the relate and the unrelate")
            .containsSubsequence("withdraw", "relate", "unrelate");
    }

    @Test
    void a_relate_is_refused_on_itself_outside_closed_without_a_token_and_to_an_executor() {
        Map<String, Object> closed = closedTask("refused");
        String task = address(closed);
        Map<String, Object> open = ReadWire.sent(selector, instance, Map.of("title", "open"));
        Map<String, Long> before = DefinitionFixture.rowCounts();

        Map<String, Object> self = InstanceWire.refusal(InstanceWire.mcp(RELATE,
            relating(closed, task)));
        assertThat(self.get(InstanceWire.REASON)).isEqualTo("ARGUMENT_INVALID");
        assertThat(InstanceWire.data(self).get(OFFENDERS)).isEqualTo(List.of("fields.curated_in"));

        for (String call : List.of(RELATE, UNRELATE)) {
            Map<String, Object> arguments = RELATE.equals(call) ? relating(open, task)
                : TaskWire.on(open, Map.of());
            assertThat(InstanceWire.refusal(InstanceWire.mcp(call, arguments))
                    .get(InstanceWire.REASON))
                .as("%s on an open task", call).isEqualTo(InstanceWire.TRANSITION_REFUSED);
        }

        Map<String, Object> untokened = relating(closed, address(open));
        untokened.remove(InstanceWire.TOKEN);
        assertThat(InstanceWire.refusal(InstanceWire.mcp(RELATE, untokened))
            .get(InstanceWire.REASON)).isEqualTo("CONFLICT_TOKEN_MISSING");

        SurfaceFixture.asExecutor(identity);
        for (String call : List.of(RELATE, UNRELATE)) {
            Map<String, Object> arguments = RELATE.equals(call) ? relating(closed, address(open))
                : TaskWire.on(closed, Map.of());
            assertThat(InstanceWire.refusal(InstanceWire.mcp(call, arguments))
                    .get(InstanceWire.REASON))
                .as("%s by an executor, who holds no permission to commission", call)
                .isEqualTo("ROLE_INSUFFICIENT");
        }
        assertThat(DefinitionFixture.rowCounts()).as("no refused call wrote anything")
            .isEqualTo(before);
        SurfaceFixture.asConsole(identity);
        assertThat(InstanceWire.answer(InstanceWire.mcp(RELATE, relating(closed, address(open)))))
            .as("RED STATE: the same relate by the console, with its token, on the closed task, "
                + "is taken")
            .containsEntry(InstanceWire.ADDRESS, task);
    }

    @Test
    void a_listing_entry_names_no_curation_target_the_read_names_it() {
        Map<String, Object> closed = closedTask("listed");
        String task = address(closed);
        String target = address(ReadWire.sent(selector, instance, Map.of("title", "a target")));
        relate(closed, target);

        assertThat(ReadWire.fields(read(task))).containsEntry(CURATED_IN, target);
        Map<String, Object> query = new LinkedHashMap<>();
        query.put("scope", InstanceWire.SLUG);
        query.put("selector", selector);
        query.put("address", task);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> objects = (List<Map<String, Object>>) InstanceWire.answer(
            InstanceWire.mcp("dispatch_query", query)).get("objects");
        assertThat(objects).extracting(entry -> entry.get(InstanceWire.ADDRESS))
            .containsExactly(task);
        assertThat(ReadWire.fields(objects.get(0))).as("an entry is the lean head of a call")
            .doesNotContainKey(CURATED_IN);
    }

    // -----------------------------------------------------------------------

    /** A task sent by the console and withdrawn, closed; answers the withdraw's answer. */
    private Map<String, Object> closedTask(String title) {
        return ReadWire.on(WITHDRAW, ReadWire.sent(selector, instance, Map.of("title", title)),
            Map.of());
    }

    /**
     * A target task in another scope: a selector planted there with an active
     * version, and a draft created in it on the wire; answers its address.
     */
    private static String targetIn(UUID scopeId, String slug) {
        DefinitionFixture plant = new DefinitionFixture(InstanceWire.TENANT, scopeId);
        String name = "curation-target-" + InstanceWire.suffix();
        long version = plant.version(plant.selector(name), 1, "active", true, false, false);
        plant.activity(version, "review", false, false, false, "text", false);
        Map<String, Object> create = new LinkedHashMap<>();
        create.put("scope", slug);
        create.put("selector", name);
        create.put(InstanceWire.FIELDS, Map.of("title", "a target elsewhere",
            "activity", "review"));
        return address(InstanceWire.answer(InstanceWire.mcp("dispatch_create", create)));
    }

    private static Map<String, Object> relate(Map<String, Object> answer, String target) {
        return InstanceWire.answer(InstanceWire.mcp(RELATE, relating(answer, target)));
    }

    /** The arguments of a relate: the task and its token of the answer given, and the target. */
    private static Map<String, Object> relating(Map<String, Object> answer, String target) {
        return TaskWire.on(answer, Map.of(InstanceWire.FIELDS, Map.of(CURATED_IN, target)));
    }

    private static Map<String, Object> read(String address) {
        return ReadWire.head(address);
    }

    /** The values of the curations of a task that run, read by SQL. */
    private static List<Object> curations(String task) {
        return InstanceWire.rows("SELECT value FROM dispatch.external_reference "
                + "WHERE task_id = ? AND kind = 'curation' AND ended_by_act_id IS NULL",
                TaskWire.taskId(task)).stream()
            .map(row -> row.get("value")).toList();
    }

    /** The kinds of the acts on a task, in their order, read by SQL. */
    private static List<Object> kinds(String task) {
        return InstanceWire.rows("SELECT kind FROM dispatch.act WHERE task_id = ? "
                + "ORDER BY sequence", TaskWire.taskId(task)).stream()
            .map(row -> row.get("kind")).toList();
    }

    private static String address(Map<String, Object> answer) {
        return String.valueOf(answer.get(InstanceWire.ADDRESS));
    }
}
