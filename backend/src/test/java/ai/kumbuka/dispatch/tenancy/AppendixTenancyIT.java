/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.tenancy;

import ai.kumbuka.dispatch.domain.Actor;
import ai.kumbuka.dispatch.domain.Appended;
import ai.kumbuka.dispatch.domain.AppendixService;
import ai.kumbuka.dispatch.domain.AppendixView;
import ai.kumbuka.dispatch.domain.DispatchException;
import ai.kumbuka.dispatch.domain.DispatchPermission;
import ai.kumbuka.dispatch.domain.IdempotencyKey;
import ai.kumbuka.dispatch.domain.InstanceAddress;
import ai.kumbuka.dispatch.domain.InstanceService;
import ai.kumbuka.dispatch.domain.Page;
import ai.kumbuka.dispatch.domain.PageRequest;
import ai.kumbuka.dispatch.domain.Provenance;
import ai.kumbuka.dispatch.domain.ReadService;
import ai.kumbuka.dispatch.domain.TaskAddress;
import ai.kumbuka.dispatch.domain.TaskService;
import ai.kumbuka.dispatch.domain.TaskView;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The appendices of a task and their act {@code appendix_attach} are the
 * caller's tenant's alone (REA-0010 D46): an appendix of another tenant is
 * neither counted for the next ordinal, nor read, nor counted by the read of
 * the task, nor written, by each of the two layers on its own, each with its
 * red state observed on every build (the form of {@code ListingTenancyIT}).
 *
 * <p>Both tenants start instance 1 under the same scope id and the same
 * selector name, send task 1.1 in it, and append to it -- tenant A one
 * appendix, tenant B two; tenant B alone starts instance 2 with task 2.1
 * besides. Nothing but the tenant keeps the two apart.
 *
 * <ul>
 *   <li><b>The discriminator.</b> With the row-level security of every table
 *       the calls read taken out of force, the calls bound to tenant A append
 *       at A's next ordinal, read A's appendices alone, count them alone,
 *       refuse the task only B holds as not found, and write no row of B's.
 *       The red state: in the same state, a statement past the discriminator,
 *       under the service role bound to A, reads B's appendices and acts.</li>
 *   <li><b>The row-level security, with the discriminator bypassed.</b> Raw
 *       JDBC under the service role bound to A reads A's appendices and acts
 *       and none of B's. The red state: with their security taken out of
 *       force, the same statements read B's rows.</li>
 * </ul>
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class AppendixTenancyIT {

    /** Every table the two calls read or write rows of a task in. */
    private static final List<String> TABLES = List.of("instance", "task", "act", "appendix");

    /** What a row counted in a table must be beside its tenant and scope: the act is the new one. */
    private static final Map<String, String> ONLY = Map.of("act", " AND kind = 'appendix_attach'");

    private static final String SCOPE_NAME = "probe";
    private static final String MARK_A = "zz-appendix-a";
    private static final String MARK_B = "zz-appendix-b";

    private static final InstanceAddress INSTANCE = new InstanceAddress(SCOPE_NAME,
        TenantTasks.SELECTOR, 1);
    private static final TaskAddress TASK = new TaskAddress(INSTANCE, 1);
    private static final InstanceAddress ONLY_B = new InstanceAddress(SCOPE_NAME,
        TenantTasks.SELECTOR, 2);
    private static final TaskAddress ONLY_B_TASK = new TaskAddress(ONLY_B, 1);

    /** The commissioner of the probes' tasks, who appends and reads. */
    private static final Actor CALLER = new Actor(TenantTasks.ACTOR.subject(),
        DispatchPermission.TASK_APPENDIX_ATTACH, DispatchPermission.INSTANCE_READ,
        DispatchPermission.INSTANCE_READ_TEXT);
    private static final Provenance APPEND = new Provenance(TenantTasks.ACTOR.subject(), null,
        DispatchPermission.TASK_APPENDIX_ATTACH, Provenance.Path.INTERFACE, null);

    @Inject InstanceService instances;
    @Inject TaskService tasks;
    @Inject AppendixService appendices;
    @Inject ReadService reads;
    @Inject TenantContext tenantContext;
    @Inject ScopeAccessRepository directory;

    private final UUID scope = UUID.randomUUID();
    private UUID tenantA;
    private UUID tenantB;

    @BeforeEach
    void plant() throws Exception {
        PlatformFixture.grantDirectoryAccess();
        tenantA = UUID.randomUUID();
        tenantB = UUID.randomUUID();
        String run = "t" + UUID.randomUUID().toString().substring(0, 8);
        directoryOf(tenantA, scope, run + "-a");
        directoryOf(tenantB, UUID.randomUUID(), run + "-b");
        sent(tenantA, MARK_A, INSTANCE);
        sent(tenantB, MARK_B, INSTANCE);
        sent(tenantB, MARK_B, ONLY_B);
        appended(tenantA, MARK_A + "-1");
        appended(tenantB, MARK_B + "-1");
        appended(tenantB, MARK_B + "-2");
    }

    @Test
    void the_discriminator_alone_appends_reads_and_counts_the_tenants_own_appendices()
            throws Exception {
        try (Connection c = Db.asService()) {
            try {
                security(c, false);
                callsOfA();

                Db.bindTenant(c, tenantA);
                eachTable(c, tenantB, true, "RED STATE, observed: in the same state, a statement "
                    + "past the discriminator under the service role bound to A reads B's rows "
                    + "of %s, so the answers above were the discriminator's");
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
    void the_row_level_security_alone_keeps_another_tenants_appendices_unread_and_unwritten()
            throws SQLException {
        try (Connection c = Db.asService()) {
            Db.bindTenant(c, tenantA);
            eachTable(c, tenantA, true, "A reads its own rows of %s past the discriminator");
            eachTable(c, tenantB, false, "and none of B's rows of %s");
            c.rollback();

            try {
                security(c, false);
                Db.bindTenant(c, tenantA);
                eachTable(c, tenantB, true, "RED STATE, observed: with the security of %s out "
                    + "of force, the service role bound to A reads B's rows");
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
    void with_both_layers_in_force_every_call_answers_the_tenants_own_appendices()
            throws Exception {
        callsOfA();
    }

    // -----------------------------------------------------------------------

    /**
     * Every call bound to tenant A: the append takes A's next ordinal, the
     * read answers A's appendices alone, the read of the task counts them
     * alone, the task only B holds is not found, and no row of B's is written.
     */
    private void callsOfA() throws Exception {
        Map<String, Long> before = rowsOf(tenantB);

        Appended appended = asA(() -> appendices.attach(CALLER, TASK, scope,
            new AppendixService.Attach(IdempotencyKey.NONE, MARK_A + "-2", "a body"), APPEND));
        assertThat(appended.ordinal())
            .as("A's second appendix takes A's next ordinal; B's two at the same address count "
                + "for nothing")
            .isEqualTo(2L);
        Page<AppendixView> read = asA(() -> appendices.read(CALLER, TASK, scope,
            PageRequest.first()));
        assertThat(read.objects()).extracting(AppendixView::title)
            .as("the read answers A's appendices alone").containsExactly(MARK_A + "-1",
                MARK_A + "-2");
        assertThat(asA(() -> reads.task(CALLER, TASK, scope)).fields().get("appendices"))
            .as("and the read of the task counts them alone").isEqualTo(2L);

        refused("appendix_attach on the task only B holds", () -> appendices.attach(CALLER,
            ONLY_B_TASK, scope, new AppendixService.Attach(IdempotencyKey.NONE, MARK_A, "b"),
            APPEND));
        refused("read_appendices of the task only B holds", () -> appendices.read(CALLER,
            ONLY_B_TASK, scope, PageRequest.first()));

        assertThat(rowsOf(tenantB)).as("no row of B's was written").isEqualTo(before);
    }

    private void refused(String call, Callable<?> made) {
        assertThatThrownBy(() -> asA(made)).as("%s, bound to A", call)
            .satisfies(thrown -> assertThat(refusal(thrown).reason())
                .isEqualTo(DispatchException.Reason.NOT_FOUND));
    }

    /**
     * A call bound to tenant A and to the caller's subject, in a transaction
     * of its own, as the surface binds both before it reaches the kernel.
     */
    private <T> T asA(Callable<T> call) throws Exception {
        return as(tenantA, call);
    }

    private <T> T as(UUID tenant, Callable<T> call) throws Exception {
        try (AutoCloseable ignored = tenantContext.bind(tenant)) {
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
     * title, and its first task created and sent; answers the send.
     */
    private TaskView sent(UUID tenant, String mark, InstanceAddress at) throws Exception {
        if (INSTANCE.equals(at)) {
            TenantTasks.plant(tenant, scope);
        }
        try (AutoCloseable ignored = tenantContext.bind(tenant)) {
            InstanceAddress started = instances.start(TenantTasks.ACTOR, SCOPE_NAME, scope,
                TenantTasks.SELECTOR, new InstanceService.Start(mark, null, null, List.of(),
                    List.of(), Map.of()), TenantTasks.PROVENANCE).address();
            assertThat(started).isEqualTo(at);
            TaskView draft = tasks.create(TenantTasks.ACTOR, SCOPE_NAME, scope,
                TenantTasks.SELECTOR, new TaskService.Create(at, new TaskService.Drafting(mark,
                    null, "review", null, List.of(), null, null), null, List.of(),
                    IdempotencyKey.NONE), TenantTasks.PROVENANCE);
            return tasks.send(TenantTasks.ACTOR, draft.address(), scope, draft.conflictToken(),
                TenantTasks.PROVENANCE);
        }
    }

    /** An appendix to the tenant's task 1.1, by its commissioner, titled as given. */
    private void appended(UUID tenant, String title) throws Exception {
        as(tenant, () -> appendices.attach(CALLER, TASK, scope,
            new AppendixService.Attach(IdempotencyKey.NONE, title, "a body"), APPEND));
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
        }
        return rows;
    }

    /** The rows of one tenant in a table of this test's scope that the session sees. */
    private long count(Connection c, String table, UUID tenant) throws SQLException {
        try (PreparedStatement st = c.prepareStatement("SELECT count(*) FROM dispatch." + table
                + " WHERE tenant_id = ? AND scope_id = ?" + ONLY.getOrDefault(table, ""))) {
            st.setObject(1, tenant);
            st.setObject(2, scope);
            try (ResultSet rs = st.executeQuery()) {
                rs.next();
                return rs.getLong(1);
            }
        }
    }
}
