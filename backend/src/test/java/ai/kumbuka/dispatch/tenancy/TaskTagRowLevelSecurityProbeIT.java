/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.tenancy;

import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The tenant isolation of the tags of a task, with both lines it rests on
 * removed in the run and watched to break: FORCE ROW LEVEL SECURITY, and the
 * policy itself.
 *
 * <p>On the store line a tag a task carries is a reference of the kind {@code
 * tag} of the task in {@code dispatch.external_reference}, its value the
 * platform's identifier of the tag, set by an act; the table is isolated by
 * the policy {@code external_reference_tenant_isolation} of V1, which this
 * probe holds.
 *
 * <p>The tenant test is the first method: under a bound tenant a session sees
 * the tenant's own tag reference and only that, in both directions. The two
 * red halves follow {@link RowLevelSecurityProbeIT}: each removes one line
 * against the running database, observes the tenant test's statement fail,
 * and puts the line back in a {@code finally}, so the red state is observed on
 * every build and the green state after it shows the removal was the cause.
 *
 * <p>Raw JDBC on purpose: the ORM's tenant filter would hide what the policy
 * does on its own.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class TaskTagRowLevelSecurityProbeIT {

    private static final String TABLE = "dispatch.external_reference";
    private static final String POLICY = "external_reference_tenant_isolation";

    private static final String CREATE_POLICY = "CREATE POLICY " + POLICY + " ON " + TABLE
        + " USING      (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)"
        + " WITH CHECK (tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid)";

    private UUID tenantA;
    private UUID tenantB;
    private UUID tagA;
    private UUID tagB;
    private Planted taskB;

    /** A task planted for a probe: its surrogate, its scope, and the act a reference hangs on. */
    private record Planted(long task, UUID scope, long act) {
    }

    /** Fresh tenants, tasks and tags per method, so no count depends on another test. */
    @BeforeEach
    void plant() throws SQLException {
        tenantA = UUID.randomUUID();
        tenantB = UUID.randomUUID();
        tagA = UUID.randomUUID();
        tagB = UUID.randomUUID();
        try (Connection c = Db.asService()) {
            Db.bindTenant(c, tenantA);
            Planted taskA = plantTask(c, tenantA, "tag-probe-a");
            tag(c, tenantA, taskA, tagA);
            Db.bindTenant(c, tenantB);
            taskB = plantTask(c, tenantB, "tag-probe-b");
            tag(c, tenantB, taskB, tagB);
            c.commit();
        }
    }

    /** The tenant test: a bound tenant sees its own tag reference and only that. */
    @Test
    void a_bound_tenant_sees_its_own_tags_and_only_those() throws SQLException {
        try (Connection c = Db.asService()) {
            Db.bindTenant(c, tenantA);
            assertThat(visible(c, tagA)).as("A sees A's tag reference").isEqualTo(1);
            assertThat(visible(c, tagB)).as("and not B's").isZero();
            Db.bindTenant(c, tenantB);
            assertThat(visible(c, tagB)).as("B sees B's tag reference").isEqualTo(1);
            assertThat(visible(c, tagA)).as("and not A's").isZero();
            Db.bindTenant(c, null);
            assertThat(visible(c, tagA) + visible(c, tagB))
                .as("and a session bound to no tenant sees neither").isZero();
        }
    }

    /**
     * Red half one: without FORCE the owner -- the migrator -- reads the other
     * tenant's tag reference under A's binding. With FORCE it is bound by the
     * policy like every other role.
     */
    @Test
    void without_force_the_owner_reads_the_other_tenants_tags() throws SQLException {
        try (Connection c = Db.asMigrator()) {
            Db.bindTenant(c, tenantA);
            assertThat(visible(c, tagB))
                .as("green state: with FORCE, the owner under A sees nothing of B").isZero();
            c.commit();
            try {
                Db.switchPolicyAsOwner(c, "ALTER TABLE " + TABLE + " NO FORCE ROW LEVEL SECURITY");
                Db.bindTenant(c, tenantA);
                assertThat(visible(c, tagB))
                    .as("RED STATE: with FORCE removed from external_reference, the owner bound "
                        + "to tenant A reads tenant B's tag reference; the tenant test's 'and "
                        + "not B's' fails for the owner")
                    .isEqualTo(1);
                c.commit();
            } finally {
                Db.switchPolicyAsOwner(c, "ALTER TABLE " + TABLE + " FORCE ROW LEVEL SECURITY");
            }
            Db.bindTenant(c, tenantA);
            assertThat(visible(c, tagB))
                .as("and restored: the isolation is back, so the red state was the removal")
                .isZero();
        }
        a_bound_tenant_sees_its_own_tags_and_only_those();
    }

    /**
     * Red half two: without the policy the table answers no tenant the way the
     * tenant test says it must. Row-level security stays enabled and forced,
     * so with no policy left it admits no row at all: the service role bound to
     * A no longer sees A's own tag reference, and the tenant test fails on its
     * first statement.
     */
    @Test
    void without_the_policy_the_tenant_test_fails() throws SQLException {
        try (Connection c = Db.asService()) {
            Db.bindTenant(c, tenantA);
            assertThat(visible(c, tagA)).as("green state: A sees its own tag reference")
                .isEqualTo(1);
            try {
                Db.switchPolicyAsOwner(c, "DROP POLICY " + POLICY + " ON " + TABLE);
                Db.bindTenant(c, tenantA);
                assertThat(visible(c, tagA))
                    .as("RED STATE: with the policy of external_reference removed, A no longer "
                        + "sees its own tag reference; the tenant test's 'A sees A's tag "
                        + "reference' fails")
                    .isZero();
            } finally {
                Db.switchPolicyAsOwner(c, CREATE_POLICY);
            }
            Db.bindTenant(c, tenantA);
            assertThat(visible(c, tagA)).as("and restored: A sees its own tag reference again")
                .isEqualTo(1);
            assertThat(visible(c, tagB)).as("and not B's").isZero();
        }
        a_bound_tenant_sees_its_own_tags_and_only_those();
    }

    /** The write half: a session bound to A cannot set a tag on B's task. */
    @Test
    void a_tag_reference_under_a_foreign_tenant_is_refused_by_the_policy() throws SQLException {
        try (Connection c = Db.asService()) {
            Db.bindTenant(c, tenantA);
            try {
                tag(c, tenantB, taskB, UUID.randomUUID());
                throw new AssertionError("a session bound to tenant A wrote a tag reference of "
                    + "tenant B: WITH CHECK is missing from the policy of external_reference");
            } catch (SQLException expected) {
                assertThat(expected.getMessage())
                    .as("the refusal comes from the policy").contains("row-level security");
            } finally {
                c.rollback();
            }
        }
    }

    // -----------------------------------------------------------------------

    /**
     * A task under the tenant bound, with the chain it hangs on, and an act on
     * its instance for a reference to be set by, as the copy of the cut-over
     * sets the tags of a task it brings over.
     */
    private static Planted plantTask(Connection c, UUID tenant, String title)
            throws SQLException {
        long task = Db.insertTask(c, tenant, title);
        long instance;
        UUID scope;
        try (var st = c.prepareStatement(
                "SELECT instance_id, scope_id FROM dispatch.task WHERE id = ?")) {
            st.setLong(1, task);
            try (ResultSet rs = st.executeQuery()) {
                rs.next();
                instance = rs.getLong(1);
                scope = rs.getObject(2, UUID.class);
            }
        }
        try (var st = c.prepareStatement("INSERT INTO dispatch.act (tenant_id, scope_id, "
                + "instance_id, sequence, kind, actor_subject, path, at, to_state) "
                + "VALUES (?, ?, ?, 1, 'import', 'probe', 'interface', now(), 'running') "
                + "RETURNING id")) {
            st.setObject(1, tenant);
            st.setObject(2, scope);
            st.setLong(3, instance);
            try (ResultSet rs = st.executeQuery()) {
                rs.next();
                return new Planted(task, scope, rs.getLong(1));
            }
        }
    }

    /** A tag reference of the task, under the tenant named, set by the planted act. */
    private static void tag(Connection c, UUID tenant, Planted task, UUID tag)
            throws SQLException {
        try (var st = c.prepareStatement("INSERT INTO " + TABLE + " (tenant_id, scope_id, "
                + "task_id, kind, value, set_by_act_id) VALUES (?, ?, ?, 'tag', ?, ?)")) {
            st.setObject(1, tenant);
            st.setObject(2, task.scope());
            st.setLong(3, task.task());
            st.setString(4, tag.toString());
            st.setLong(5, task.act());
            st.executeUpdate();
        }
    }

    /** The tag references naming one tag, as the current session sees them. */
    private static long visible(Connection c, UUID tag) throws SQLException {
        try (var st = c.prepareStatement("SELECT count(*) FROM " + TABLE
                + " WHERE kind = 'tag' AND value = ?")) {
            st.setString(1, tag.toString());
            try (ResultSet rs = st.executeQuery()) {
                rs.next();
                return rs.getLong(1);
            }
        }
    }
}
