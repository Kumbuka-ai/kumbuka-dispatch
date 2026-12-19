/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.tenancy;

import ai.kumbuka.dispatch.domain.Draft;
import ai.kumbuka.dispatch.domain.TaskService;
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
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The ORM filter isolates on its own, with the database policy switched off.
 *
 * <p>Both enforcement layers are on at once in normal operation, so an
 * ordinary assertion cannot say which one did the work, and a layer that is
 * quietly doing nothing is a layer that will not be there when the other one
 * is removed. The policy's half -- an unbound session sees nothing, a bound
 * one exactly its tenant's rows, raw SQL included -- is measured on every
 * tenant-bound table by the conformance kit ({@code FailClosedProbe},
 * {@code RowLevelSecurityProbe}). The ORM's half is this service's
 * construction and stays here: the tasks are written through the kernel, so
 * both layers are on the path that wrote them, and read in a scope of this
 * test's own.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class OrmTenantFilterIT {

    /**
     * A fresh pair of tenants and a fresh scope per test method — the tests
     * share one database, and a count under a fixed tenant would include
     * whatever an earlier test planted there.
     */
    private UUID tenantA;
    private UUID tenantB;
    private UUID scope;

    @Inject TaskService tasks;
    @Inject TenantContext tenantContext;
    @Inject EntityManager em;

    @BeforeEach
    void freshTenants() {
        tenantA = UUID.randomUUID();
        tenantB = UUID.randomUUID();
        scope = UUID.randomUUID();
    }

    /**
     * Layer 1 alone: the ORM filter, with the database policy switched off.
     *
     * <p>Hibernate rewrites every statement it routes with the tenant
     * predicate. That holds without any help from the database, and this is
     * where it is seen holding: the policy is disabled for the length of the
     * assertion, so nothing but the filter is left to do the work.
     */
    @Test
    void the_orm_filter_isolates_on_its_own_when_the_policy_is_off() throws Exception {
        plantOneTaskPerTenant();

        try (Connection c = Db.asService()) {
            try {
                // Switched by the table's OWNER — the migrator. The service
                // role owns nothing and may not reconfigure a policy; the
                // measurement below is still its own, which is the half that
                // matters.
                Db.switchPolicyAsOwner(c, "ALTER TABLE dispatch.draft DISABLE ROW LEVEL SECURITY");

                try (AutoCloseable ignored = tenantContext.bind(tenantA)) {
                    assertThat(draftTitles())
                        .as("with the policy disabled, the ORM filter is the only thing "
                            + "scoping this read — and it must still scope it")
                        .containsExactly("layers-a");
                }
                // The other side of the same observation: raw SQL, which the
                // ORM never rewrote, now sees both. That is precisely the gap
                // layer 2 exists to close, and it is visible here.
                Db.bindTenant(c, tenantA);
                assertThat(draftsInScope(c))
                    .as("RED STATE, observed: with the policy off, raw SQL under tenant A "
                        + "reads tenant B's draft too. The ORM filter cannot reach a statement "
                        + "it did not build, which is the whole reason for a second layer")
                    .isEqualTo(2);
                c.rollback();
            } finally {
                Db.switchPolicyAsOwner(c, "ALTER TABLE dispatch.draft ENABLE ROW LEVEL SECURITY");
            }
        }
    }

    /** One task in draft per tenant, written through the kernel so both layers are on the path. */
    private void plantOneTaskPerTenant() throws Exception {
        for (UUID tenant : List.of(tenantA, tenantB)) {
            TenantTasks.plant(tenant, scope);
            try (AutoCloseable ignored = tenantContext.bind(tenant)) {
                tasks.create(TenantTasks.ACTOR, "probe", scope, TenantTasks.SELECTOR,
                    TenantTasks.create(tenant.equals(tenantA) ? "layers-a" : "layers-b", null),
                    TenantTasks.PROVENANCE);
            }
        }
    }

    /** The titles of the drafts of this test's scope the ORM reads under the bound tenant. */
    private List<String> draftTitles() {
        return QuarkusTransaction.requiringNew().call(() -> em.createQuery(
                "SELECT d FROM Draft d WHERE d.scopeId = :scope", Draft.class)
            .setParameter("scope", scope)
            .getResultList()
            .stream()
            .map(Draft::title)
            .toList());
    }

    /** The drafts of this test's scope the session sees, past the ORM. */
    private long draftsInScope(Connection c) throws SQLException {
        try (PreparedStatement st = c.prepareStatement(
                "SELECT count(*) FROM dispatch.draft WHERE scope_id = ?")) {
            st.setObject(1, scope);
            try (ResultSet rs = st.executeQuery()) {
                rs.next();
                return rs.getLong(1);
            }
        }
    }
}
