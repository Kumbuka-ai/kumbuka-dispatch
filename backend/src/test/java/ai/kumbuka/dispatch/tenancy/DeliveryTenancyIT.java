/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.tenancy;

import ai.kumbuka.dispatch.domain.Actor;
import ai.kumbuka.dispatch.domain.DefinitionFixture;
import ai.kumbuka.dispatch.domain.DeliveryCall;
import ai.kumbuka.dispatch.domain.DeliveryService;
import ai.kumbuka.dispatch.domain.DispatchPermission;
import ai.kumbuka.dispatch.domain.HoldingService;
import ai.kumbuka.dispatch.domain.IdempotencyKey;
import ai.kumbuka.dispatch.domain.Provenance;
import ai.kumbuka.dispatch.domain.TaskService;
import ai.kumbuka.dispatch.domain.TaskView;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The rows {@code deliver}, {@code rework} and {@code accept} write are not
 * readable across tenants, by each of the two layers on its own, each with the
 * red state observed on every build (the form of {@code AnswerTenancyIT}).
 *
 * <p>Both tenants create and send a task under the same scope id and the same
 * selector name, through the kernel, of an activity with a result contract of
 * one number; an executor claims it and delivers it with a report on its
 * criterion with evidence, a value and free fields, a confirmer sends it back,
 * the executor delivers again, and the confirmer accepts. So every table the
 * three write holds rows of each: {@code act}, {@code delivery}, {@code
 * delivery_criterion}, {@code content}, {@code field_value}, {@code
 * free_fields}, {@code instance_field_value}, {@code holding}, {@code lease}
 * and {@code task}. Nothing but the tenant keeps the two apart.
 *
 * <ul>
 *   <li><b>The discriminator.</b> With the row-level security of the ten
 *       tables taken out of force, the ORM bound to tenant A reads A's rows
 *       of each and none of B's. The red state: in the same state, a statement
 *       past the ORM, under the service role bound to A, reads B's rows in
 *       every one of them.</li>
 *   <li><b>The row-level security, with the discriminator bypassed.</b> Raw
 *       JDBC under the service role bound to A reads none of B's rows in any
 *       of them. The red state: with their security taken out of force, the
 *       same statements read B's rows.</li>
 * </ul>
 *
 * <p>Every removal is made by the tables' owner and put back in a {@code
 * finally}, and the green state after it shows the removal was the cause.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class DeliveryTenancyIT {

    /** Every table the three calls write, by the entity that maps it. */
    private static final Map<String, String> WRITTEN = new LinkedHashMap<>();

    static {
        WRITTEN.put("act", "Act");
        WRITTEN.put("delivery", "Delivery");
        WRITTEN.put("delivery_criterion", "DeliveryCriterion");
        WRITTEN.put("content", "Content");
        WRITTEN.put("field_value", "FieldValue");
        WRITTEN.put("free_fields", "FreeFields");
        WRITTEN.put("instance_field_value", "InstanceFieldValue");
        WRITTEN.put("holding", "Holding");
        WRITTEN.put("lease", "Lease");
        WRITTEN.put("task", "Task");
    }

    private static final Actor EXECUTOR = new Actor("tenancy-holder",
        DispatchPermission.TASK_EXECUTE);
    private static final Provenance EXECUTING = new Provenance("tenancy-holder", null,
        DispatchPermission.TASK_EXECUTE, Provenance.Path.INTERFACE, null);
    private static final Actor CONFIRMER = new Actor("tenancy-confirmer",
        DispatchPermission.TASK_CONFIRM);
    private static final Provenance CONFIRMING = new Provenance("tenancy-confirmer", null,
        DispatchPermission.TASK_CONFIRM, Provenance.Path.INTERFACE, null);

    @Inject TaskService tasks;
    @Inject HoldingService holdings;
    @Inject DeliveryService deliveries;
    @Inject TenantContext tenantContext;
    @Inject EntityManager em;

    private final UUID scope = UUID.randomUUID();
    private UUID tenantA;
    private UUID tenantB;

    /** Fresh tenants, so no count depends on another test. */
    @BeforeEach
    void plant() throws Exception {
        tenantA = UUID.randomUUID();
        tenantB = UUID.randomUUID();
        accepted(tenantA);
        accepted(tenantB);
    }

    @Test
    void the_discriminator_alone_keeps_another_tenants_rows_of_a_delivery_unread()
            throws Exception {
        try (Connection c = Db.asService()) {
            try {
                security(c, "DISABLE");
                try (AutoCloseable ignored = tenantContext.bind(tenantA)) {
                    for (Map.Entry<String, String> table : WRITTEN.entrySet()) {
                        assertThat(throughTheOrm(table.getValue()))
                            .as("with no row-level security on %s, the ORM bound to A reads A's "
                                + "rows and none of B's", table.getKey())
                            .isEqualTo(rowsOf(table.getKey(), tenantA))
                            .isPositive();
                    }
                }

                Db.bindTenant(c, tenantA);
                for (String table : WRITTEN.keySet()) {
                    assertThat(count(c, table, tenantB))
                        .as("RED STATE, observed: in the same state, a statement past the "
                            + "discriminator under the service role bound to A reads B's rows "
                            + "of %s, so the count above was the discriminator", table)
                        .isPositive();
                }
                c.rollback();
            } finally {
                security(c, "ENABLE");
            }
            Db.bindTenant(c, tenantA);
            assertThat(count(c, "delivery", tenantB))
                .as("and restored: past the discriminator, the security holds again").isZero();
        }
    }

    @Test
    void the_row_level_security_alone_keeps_another_tenants_rows_of_a_delivery_unread()
            throws SQLException {
        try (Connection c = Db.asService()) {
            Db.bindTenant(c, tenantA);
            for (String table : WRITTEN.keySet()) {
                assertThat(count(c, table, tenantA))
                    .as("A reads its own rows of %s past the ORM", table).isPositive();
                assertThat(count(c, table, tenantB)).as("and none of B's").isZero();
            }
            c.rollback();

            try {
                security(c, "DISABLE");
                Db.bindTenant(c, tenantA);
                for (String table : WRITTEN.keySet()) {
                    assertThat(count(c, table, tenantB))
                        .as("RED STATE, observed: with the security of %s out of force, the "
                            + "service role bound to A reads B's rows", table)
                        .isPositive();
                }
                c.rollback();
            } finally {
                security(c, "ENABLE");
            }
            Db.bindTenant(c, tenantA);
            for (String table : WRITTEN.keySet()) {
                assertThat(count(c, table, tenantB))
                    .as("and restored: the isolation of %s is back", table).isZero();
            }
        }
    }

    // -----------------------------------------------------------------------

    /**
     * Under the tenant: a version whose activity names a result contract of
     * one number, and a task of it created, sent, claimed, delivered, sent
     * back, delivered again and accepted.
     */
    private void accepted(UUID tenant) throws Exception {
        DefinitionFixture plant = new DefinitionFixture(tenant, scope);
        long version = plant.version(plant.selector(TenantTasks.SELECTOR), 1, "active", true,
            false, false);
        long amount = plant.field(version, "amount", "number", null);
        long review = plant.activity(version, "review", false, false, false, "text", false);
        plant.resultField(version, review, amount, false);
        try (AutoCloseable ignored = tenantContext.bind(tenant)) {
            TaskView draft = tasks.create(TenantTasks.ACTOR, "probe", scope, TenantTasks.SELECTOR,
                TenantTasks.create("delivered", null), TenantTasks.PROVENANCE);
            TaskView sent = tasks.send(TenantTasks.ACTOR, draft.address(), scope,
                draft.conflictToken(), TenantTasks.PROVENANCE);
            TaskView claimed = holdings.claim(EXECUTOR, sent.address(), scope,
                new HoldingService.Claim(null, IdempotencyKey.NONE), EXECUTING);
            String receipt = claimed.standing().receipt();
            TaskView delivered = deliver(claimed, receipt, claimed.conflictToken());
            TaskView reworked = deliveries.rework(CONFIRMER, claimed.address(), scope,
                new DeliveryCall.Rework(delivered.conflictToken(), "again"), CONFIRMING);
            TaskView again = deliver(claimed, receipt, reworked.conflictToken());
            deliveries.accept(CONFIRMER, claimed.address(), scope,
                new DeliveryCall.Accept(again.conflictToken()), CONFIRMING);
        }
    }

    /** A delivery with a report and its evidence on every criterion, a value and free fields. */
    private TaskView deliver(TaskView task, String receipt, String token) {
        return deliveries.deliver(EXECUTOR, task.address(), scope, new DeliveryCall.Deliver(
            receipt, token, new DeliveryCall.Returned("the return", null, null, null,
                (commission, required) -> commission.stream()
                    .map(criterion -> new DeliveryCall.Reported(criterion, "met", "shown"))
                    .toList(),
                Map.of("amount", 3), Map.of("k", "v"))), EXECUTING);
    }

    /** The rows of an entity in this test's scope the ORM reads under the bound tenant. */
    private long throughTheOrm(String entity) {
        return QuarkusTransaction.requiringNew().call(() -> em.createQuery(
                "SELECT count(x) FROM " + entity + " x WHERE x.scopeId = :scope", Long.class)
            .setParameter("scope", scope)
            .getSingleResult());
    }

    private static void security(Connection measuring, String how) throws SQLException {
        for (String table : WRITTEN.keySet()) {
            Db.switchPolicyAsOwner(measuring,
                "ALTER TABLE dispatch." + table + " " + how + " ROW LEVEL SECURITY");
        }
    }

    /** The rows of one tenant in a table of this test's scope, as the store holds them. */
    private long rowsOf(String table, UUID tenant) throws SQLException {
        try (Connection c = Db.asAdmin()) {
            return count(c, table, tenant);
        }
    }

    /** The rows of one tenant in a table of this test's scope that the session sees. */
    private long count(Connection c, String table, UUID tenant) throws SQLException {
        try (PreparedStatement st = c.prepareStatement("SELECT count(*) FROM dispatch." + table
                + " WHERE tenant_id = ? AND scope_id = ?")) {
            st.setObject(1, tenant);
            st.setObject(2, scope);
            try (ResultSet rs = st.executeQuery()) {
                rs.next();
                return rs.getLong(1);
            }
        }
    }
}
