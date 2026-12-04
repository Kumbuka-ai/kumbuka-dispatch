/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.tenancy;

import ai.kumbuka.dispatch.domain.Actor;
import ai.kumbuka.dispatch.domain.DispatchException;
import ai.kumbuka.dispatch.domain.DispatchPermission;
import ai.kumbuka.dispatch.domain.IdempotencyKey;
import ai.kumbuka.dispatch.domain.InstanceAddress;
import ai.kumbuka.dispatch.domain.InstanceService;
import ai.kumbuka.dispatch.domain.Listing;
import ai.kumbuka.dispatch.domain.Page;
import ai.kumbuka.dispatch.domain.PageRequest;
import ai.kumbuka.dispatch.domain.QueryService;
import ai.kumbuka.dispatch.domain.TaskAddress;
import ai.kumbuka.dispatch.domain.TaskService;
import ai.kumbuka.dispatch.domain.TaskView;
import ai.kumbuka.dispatch.domain.TransitionService;
import ai.kumbuka.dispatch.platform.PlatformFixture;
import ai.kumbuka.dispatch.repository.ScopeAccessRepository;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.assertj.core.api.AbstractLongAssert;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The six calls of T11 -- {@code query}, {@code tag_attach}, {@code
 * tag_detach}, {@code annotate}, {@code relate} and {@code unrelate} --
 * answer and write the objects of the caller's tenant alone: an object, a tag
 * or a curation of another tenant is neither listed nor counted nor written,
 * by each of the two layers on its own, each with its red state observed on
 * every build (the form of {@code ReadTenancyIT}).
 *
 * <p>Both tenants start instance 1 under the same scope id and the same
 * selector name, and send task 1.1 in it; tenant B alone starts instance 2
 * with task 2.1 besides, and attaches to its task 1.1 a tag of its own
 * vocabulary. Tenant A declares a tag of the same scope in its own. Nothing
 * but the tenant keeps the two apart.
 *
 * <ul>
 *   <li><b>The discriminator.</b> With the row-level security of every table
 *       the calls read taken out of force, the calls bound to tenant A list
 *       A's task and instance and nothing of B's, find no tag of B's, refuse
 *       the address only B holds as not found, and write no row of B's. The
 *       red state: in the same state, a statement past the discriminator,
 *       under the service role bound to A, reads B's rows.</li>
 *   <li><b>The row-level security, with the discriminator bypassed.</b> Raw
 *       JDBC under the service role bound to A reads A's rows of those tables
 *       and none of B's. The red state: with their security taken out of
 *       force, the same statements read B's rows.</li>
 * </ul>
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class ListingTenancyIT {

    /** Every table the six calls read or write rows of a task or an instance in. */
    private static final List<String> TABLES = List.of("instance", "task", "act",
        "external_reference", "commission", "content");

    private static final String SCOPE_NAME = "probe";
    private static final String MARK_A = "zz-listing-a";
    private static final String MARK_B = "zz-listing-b";

    private static final InstanceAddress INSTANCE = new InstanceAddress(SCOPE_NAME,
        TenantTasks.SELECTOR, 1);
    private static final TaskAddress TASK = new TaskAddress(INSTANCE, 1);
    private static final InstanceAddress ONLY_B = new InstanceAddress(SCOPE_NAME,
        TenantTasks.SELECTOR, 2);
    private static final TaskAddress ONLY_B_TASK = new TaskAddress(ONLY_B, 1);

    /** The day every task of both tenants is due, past, so that each is overdue (V9). */
    private static final LocalDate DUE = LocalDate.of(2026, 1, 10);

    /** A caller that lists, tags, annotates and curates; the probes are about tenancy. */
    private static final Actor CALLER = new Actor(TenantTasks.ACTOR.subject(),
        DispatchPermission.INSTANCE_READ, DispatchPermission.TASK_TAG,
        DispatchPermission.TASK_COMMISSION);

    @Inject InstanceService instances;
    @Inject TaskService tasks;
    @Inject TransitionService transitions;
    @Inject QueryService queries;
    @Inject TenantContext tenantContext;
    @Inject ScopeAccessRepository directory;

    private final UUID scope = UUID.randomUUID();
    private UUID tenantA;
    private UUID tenantB;
    private String tagA;
    private String tagB;
    private String tokenA;

    @BeforeEach
    void plant() throws Exception {
        // The service role reads the platform's views, as a deployment grants it.
        PlatformFixture.grantDirectoryAccess();
        tenantA = UUID.randomUUID();
        tenantB = UUID.randomUUID();
        String run = "t" + UUID.randomUUID().toString().substring(0, 8);
        tagA = run + "-a";
        tagB = run + "-b";
        // The platform's side: A's scope with the caller a member of it, so the
        // vocabulary of the scope answers A; B's tag in a scope of B's own, since
        // a scope of the platform belongs to one tenant.
        UUID scopeOfB = UUID.randomUUID();
        directoryOf(tenantA, scope, run + "-a");
        directoryOf(tenantB, scopeOfB, run + "-b");
        declare(tenantA, scope, tagA);
        UUID tagOfB = declare(tenantB, scopeOfB, tagB);
        tokenA = sent(tenantA, MARK_A, INSTANCE).conflictToken();
        sent(tenantB, MARK_B, INSTANCE);
        sent(tenantB, MARK_B, ONLY_B);
        // B's task 1.1 carries B's tag, written as the copy and a tag act write
        // a reference of a task: kind tag, the platform's identifier as its value.
        PlatformFixture.run("INSERT INTO dispatch.external_reference (tenant_id, scope_id, "
            + "task_id, kind, value, set_by_act_id) SELECT t.tenant_id, t.scope_id, t.id, "
            + "'tag', '" + tagOfB + "', a.id FROM dispatch.task t JOIN dispatch.instance i "
            + "ON i.id = t.instance_id JOIN dispatch.act a ON a.tenant_id = t.tenant_id "
            + "AND a.scope_id = t.scope_id AND a.instance_id = t.instance_id "
            + "AND a.sequence = 1 WHERE t.tenant_id = '" + tenantB + "' AND t.scope_id = '"
            + scope + "' AND i.number = 1 AND t.sub = 1");
    }

    @Test
    void the_discriminator_alone_lists_tags_and_writes_the_tenants_own_objects()
            throws Exception {
        try (Connection c = Db.asService()) {
            try {
                security(c, false);
                callsOfA();

                Db.bindTenant(c, tenantA);
                eachTable(c, tenantB, true, "RED STATE, observed: in the same state, a statement "
                    + "past the discriminator under the service role bound to A reads B's rows "
                    + "of %s, so the answers above were the discriminator's");
                assertThat(due(c, tenantB)).as("RED STATE, observed: and B's due tasks, so the "
                    + "listing by the due date above was the discriminator's").isEqualTo(2);
                c.rollback();
            } finally {
                security(c, true);
            }
            Db.bindTenant(c, tenantA);
            eachTable(c, tenantB, false,
                "and restored: past the discriminator, the security of %s holds again");
            c.rollback();
        }
    }

    @Test
    void the_row_level_security_alone_keeps_another_tenants_rows_unlisted_and_unwritten()
            throws SQLException {
        try (Connection c = Db.asService()) {
            Db.bindTenant(c, tenantA);
            eachTable(c, tenantA, true, "A reads its own rows of %s past the discriminator");
            eachTable(c, tenantB, false, "and none of B's rows of %s");
            assertThat(due(c, tenantA)).as("A finds its own due task past the discriminator")
                .isEqualTo(1);
            assertThat(due(c, tenantB)).as("and none of B's").isZero();
            c.rollback();

            try {
                security(c, false);
                Db.bindTenant(c, tenantA);
                eachTable(c, tenantB, true, "RED STATE, observed: with the security of %s out "
                    + "of force, the service role bound to A reads B's rows");
                assertThat(due(c, tenantB)).as("RED STATE, observed: and finds B's due tasks")
                    .isEqualTo(2);
                c.rollback();
            } finally {
                security(c, true);
            }
            Db.bindTenant(c, tenantA);
            eachTable(c, tenantB, false, "and restored: the isolation of %s is back");
            c.rollback();
        }
    }

    @Test
    void with_both_layers_in_force_every_call_answers_the_tenants_own_objects()
            throws Exception {
        callsOfA();
    }

    // -----------------------------------------------------------------------

    /**
     * Every call bound to tenant A: the listings answer A's objects alone,
     * and count them; a tag of B's is no tag of A's scope; the address only B
     * holds is not found; and no row of B's is written.
     */
    private void callsOfA() throws Exception {
        Map<String, Long> before = rowsOf(tenantB);

        Page<Listing.Entry> listedTasks = asA(() -> queries.query(CALLER, SCOPE_NAME, scope,
            TenantTasks.SELECTOR, query(Listing.Listed.TASK, Listing.TaskFilter.none())));
        assertThat(listedTasks.objects()).extracting(entry -> entry.task().address())
            .as("query of the tasks lists A's task 1.1 alone, and not B's 2.1")
            .containsExactly(TASK);
        assertThat(listedTasks.objects().get(0).tags())
            .as("and B's tag on B's task at the same address is not A's").isEmpty();
        Page<Listing.Entry> listedInstances = asA(() -> queries.query(CALLER, SCOPE_NAME, scope,
            TenantTasks.SELECTOR, query(Listing.Listed.INSTANCE, Listing.TaskFilter.none())));
        assertThat(listedInstances.objects()).extracting(entry -> entry.instance().address())
            .as("query of the instances lists A's instance 1 alone").containsExactly(INSTANCE);
        assertThat(listedInstances.objects().get(0).instance().title())
            .as("with A's title").isEqualTo(MARK_A);
        assertThat(asA(() -> queries.query(CALLER, SCOPE_NAME, scope, TenantTasks.SELECTOR,
                query(Listing.Listed.TASK, new Listing.TaskFilter(List.of(), List.of(),
                    List.of(), List.of(), tagB, null, null, null, null, false)))).objects())
            .as("B's tag lists nothing in A, though B's task 1.1 carries it").isEmpty();
        assertThat(asA(() -> queries.query(CALLER, SCOPE_NAME, scope, TenantTasks.SELECTOR,
                query(Listing.Listed.TASK, new Listing.TaskFilter(List.of(), List.of(),
                    List.of(), List.of(), null, null, null, null, DUE, true)))).objects())
            .extracting(entry -> entry.task().address())
            .as("due_until and overdue list A's task 1.1 alone, though B's 1.1 and 2.1 are due "
                + "on the same day (V9)")
            .containsExactly(TASK);

        refused("tag_attach of B's tag", () -> tasks.tagAttach(CALLER, TASK, scope, tagB,
            TenantTasks.PROVENANCE), DispatchException.Reason.TAG_UNKNOWN);
        refused("tag_detach of B's tag", () -> tasks.tagDetach(CALLER, TASK, scope, tagB,
            TenantTasks.PROVENANCE), DispatchException.Reason.TAG_UNKNOWN);
        refused("tag_attach on the task only B holds", () -> tasks.tagAttach(CALLER,
            ONLY_B_TASK, scope, tagA, TenantTasks.PROVENANCE), DispatchException.Reason.NOT_FOUND);
        refused("annotate on the task only B holds", () -> tasks.annotate(CALLER, ONLY_B_TASK,
            scope, new TaskService.Annotate("any", IdempotencyKey.NONE, new TaskService.Addendum(
                TaskService.Part.DISPATCH, null, null, "an addendum")), TenantTasks.PROVENANCE),
            DispatchException.Reason.NOT_FOUND);
        refused("unrelate on the task only B holds", () -> tasks.unrelate(CALLER, ONLY_B_TASK,
            scope, "any", TenantTasks.PROVENANCE), DispatchException.Reason.NOT_FOUND);

        String closed = asA(() -> transitions.withdraw(CALLER, TASK, scope,
            new TransitionService.Withdraw(tokenA, null), TenantTasks.PROVENANCE))
            .conflictToken();
        refused("relate to the task only B holds", () -> tasks.relate(CALLER, TASK, scope,
                new TaskService.Relate(closed, ONLY_B_TASK, scope), TenantTasks.PROVENANCE),
            DispatchException.Reason.NOT_FOUND);
        TaskView tagged = asA(() -> tasks.tagAttach(CALLER, TASK, scope, tagA,
            TenantTasks.PROVENANCE));
        assertThat(tagged.address()).isEqualTo(TASK);
        assertThat(asA(() -> queries.query(CALLER, SCOPE_NAME, scope, TenantTasks.SELECTOR,
                query(Listing.Listed.TASK, Listing.TaskFilter.none()))).objects().get(0).tags())
            .as("A's own tag is A's").containsExactly(tagA);

        assertThat(rowsOf(tenantB)).as("no row of B's was written").isEqualTo(before);
    }

    private static Listing.Query query(Listing.Listed object, Listing.TaskFilter filter) {
        return new Listing.Query(object, filter, Listing.InstanceFilter.none(),
            PageRequest.first(), null);
    }

    private void refused(String call, Callable<?> made, DispatchException.Reason reason) {
        assertThatThrownBy(() -> asA(made)).as("%s, bound to A", call)
            .satisfies(thrown -> assertThat(refusal(thrown).reason()).isEqualTo(reason));
    }

    /**
     * A call bound to tenant A and to the caller's subject, in a transaction
     * of its own, as the surface binds both before it reaches the kernel.
     */
    private <T> T asA(Callable<T> call) throws Exception {
        try (AutoCloseable ignored = tenantContext.bind(tenantA)) {
            return QuarkusTransaction.requiringNew().call(() -> {
                directory.bindSubject(TenantTasks.ACTOR.subject());
                return call.call();
            });
        }
    }

    /** The refusal of the domain a call threw, however the transaction carried it. */
    private static DispatchException refusal(Throwable thrown) {
        Throwable cause = thrown;
        while (cause != null && !(cause instanceof DispatchException)) {
            cause = cause.getCause();
        }
        assertThat(cause).as("a refusal of the domain").isInstanceOf(DispatchException.class);
        return (DispatchException) cause;
    }

    /**
     * Under the tenant: the version planted with the first instance, the
     * instance at the address given started with the tenant's mark as its
     * title and a trigger, and its first task created and sent; answers the send.
     */
    private TaskView sent(UUID tenant, String mark, InstanceAddress at) throws Exception {
        if (INSTANCE.equals(at)) {
            TenantTasks.plant(tenant, scope);
        }
        try (AutoCloseable ignored = tenantContext.bind(tenant)) {
            InstanceAddress started = instances.start(TenantTasks.ACTOR, SCOPE_NAME, scope,
                TenantTasks.SELECTOR, new InstanceService.Start(mark, null, mark + " trigger",
                    List.of(), List.of(), Map.of()), TenantTasks.PROVENANCE).address();
            assertThat(started).isEqualTo(at);
            TaskView draft = tasks.create(TenantTasks.ACTOR, SCOPE_NAME, scope,
                TenantTasks.SELECTOR, new TaskService.Create(at, new TaskService.Drafting(mark,
                    null, "review", null, List.of(), null, mark + " commission"), null,
                    List.of(), IdempotencyKey.NONE, DUE), TenantTasks.PROVENANCE);
            return tasks.send(TenantTasks.ACTOR, draft.address(), scope, draft.conflictToken(),
                TenantTasks.PROVENANCE);
        }
    }

    /**
     * A project scope of the tenant on the platform, and the caller an active
     * member of the tenant, as the directory publishes them.
     */
    private static void directoryOf(UUID tenant, UUID scopeId, String slug) {
        PlatformFixture.run("INSERT INTO public.scope (id, tenant_id, slug, kind) VALUES ('"
            + scopeId + "', '" + tenant + "', '" + slug + "', 'project')");
        PlatformFixture.run("INSERT INTO public.user_account (tenant_id, subject) VALUES ('"
            + tenant + "', '" + TenantTasks.ACTOR.subject() + "')");
    }

    /** Declares a tag of a scope in the tenant's vocabulary, as the platform does; its id. */
    private static UUID declare(UUID tenant, UUID scopeId, String token) {
        UUID id = UUID.randomUUID();
        PlatformFixture.run("INSERT INTO platform.tag (id, tenant_id, scope_id, token, "
            + "created_by) VALUES ('" + id + "', '" + tenant + "', '" + scopeId
            + "', '" + token + "', 'platform-fixture')");
        return id;
    }

    /** Puts the row-level security of every table the calls read in force, or takes it out. */
    private static void security(Connection measuring, boolean inForce) throws SQLException {
        String how = inForce ? "ENABLE" : "DISABLE";
        for (String table : TABLES) {
            Db.switchPolicyAsOwner(measuring,
                "ALTER TABLE dispatch." + table + " " + how + " ROW LEVEL SECURITY");
        }
    }

    /** For every table: the session sees rows of the tenant, or sees none. */
    private void eachTable(Connection c, UUID tenant, boolean seen, String why)
            throws SQLException {
        for (String table : TABLES) {
            AbstractLongAssert<?> rows = assertThat(count(c, table, tenant)).as(why, table);
            if (seen) {
                rows.isPositive();
            } else {
                rows.isZero();
            }
        }
    }

    /** The rows of a tenant in every table of this test's scope, as the store holds them. */
    private Map<String, Long> rowsOf(UUID tenant) throws SQLException {
        Map<String, Long> rows = new LinkedHashMap<>();
        try (Connection c = Db.asAdmin()) {
            for (String table : TABLES) {
                rows.put(table, count(c, table, tenant));
            }
            rows.put("ended references", counted(c.prepareStatement("SELECT count(*) FROM "
                + "dispatch.external_reference WHERE tenant_id = ? AND scope_id = ? "
                + "AND ended_by_act_id IS NOT NULL"), tenant));
        }
        return rows;
    }

    /**
     * The tasks of one tenant in this test's scope the session finds by the
     * condition the listing narrows by: due on or before the day, not closed.
     */
    private long due(Connection c, UUID tenant) throws SQLException {
        return counted(c.prepareStatement("SELECT count(*) FROM dispatch.task WHERE tenant_id = ? "
            + "AND scope_id = ? AND due_date <= DATE '2026-01-10' AND state <> 'closed'"), tenant);
    }

    /** The rows of one tenant in a table of this test's scope that the session sees. */
    private long count(Connection c, String table, UUID tenant) throws SQLException {
        return counted(c.prepareStatement("SELECT count(*) FROM dispatch." + table
            + " WHERE tenant_id = ? AND scope_id = ?"), tenant);
    }

    private long counted(PreparedStatement st, UUID tenant) throws SQLException {
        try (st) {
            st.setObject(1, tenant);
            st.setObject(2, scope);
            try (ResultSet rs = st.executeQuery()) {
                rs.next();
                return rs.getLong(1);
            }
        }
    }
}
