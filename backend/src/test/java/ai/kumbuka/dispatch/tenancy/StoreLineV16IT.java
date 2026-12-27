/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.tenancy;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * V16 of the store line on a database that stands in the state V1 to V15
 * left, filled with acts of five kinds, and on an empty one (REA-0029 D17
 * (2)): the column {@code act.values_in_force}, a boolean, not null, with the
 * default true, which every act V15 left takes without being rewritten.
 *
 * <p>Every expectation is written here, never read from the migration: the
 * acts of V15 stand in their columns as they were and carry true; the column
 * is a boolean, not null, default true; an insert in the form of the image
 * before V16, which names no new column, is still taken and carries true
 * (N-1); an insert that names it takes false; and the runtime role still
 * holds no {@code UPDATE} on {@code act}. The behaviour probes run under the
 * runtime role {@code kumbuka_dispatch}, bound to the tenant; the migration
 * runs as a migrator {@code NOSUPERUSER NOBYPASSRLS}; the admin writes the
 * acts of V15 and reads the catalogue.
 */
class StoreLineV16IT {

    private static final String MIGRATOR = "store_v16_migrator";
    private static final String MIGRATOR_PASSWORD = "test-only-store-v16-password";
    private static final String LINE = "classpath:db/store";
    private static final String SERVICE_ROLE = "kumbuka_dispatch";
    private static final String SERVICE_PASSWORD = "change-me-kumbuka-dispatch";
    private static final UUID TENANT = UUID.fromString("00000000-0000-0000-0000-000000000001");

    private static final String ACTS = "SELECT id, tenant_id, scope_id, instance_id, sequence, "
        + "task_id, kind, actor_subject, actor_owner_subject, permission, path, "
        + "authentication_level, at, to_state, refers_to_act_id, hold_reason, not_before, "
        + "human_required, answer_outcome, refusal_reason, call_name FROM dispatch.act "
        + "ORDER BY id";

    private static MigrationHarness harness;
    private static String url;
    private static List<String> actsBefore;
    private static long task;
    private static long instance;
    private static UUID scope;

    @BeforeAll
    static void standAtV15FillAndMigrate() throws SQLException {
        harness = MigrationHarness.start();
        harness.createMigrator(MIGRATOR, MIGRATOR_PASSWORD, "CREATEROLE NOSUPERUSER NOBYPASSRLS");
        url = harness.freshDatabase("store_line_v16", MIGRATOR);
        harness.migrateLineTo(url, MIGRATOR, MIGRATOR_PASSWORD, LINE, "15",
            new TenantMigrationCallback());
        try (Connection c = harness.adminConnection(url)) {
            assertThat(columns(c)).as("the state before V16: no column values_in_force")
                .doesNotContain("values_in_force");
            task = Db.insertTask(c, TENANT, "v16-probe");
            try (Statement s = c.createStatement(); ResultSet rs = s.executeQuery(
                    "SELECT instance_id, scope_id FROM dispatch.task WHERE id = " + task)) {
                rs.next();
                instance = rs.getLong(1);
                scope = rs.getObject(2, UUID.class);
            }
            insertAct(c, 1, "start", null, null);
            insertAct(c, 2, "claim", task, null);
            insertAct(c, 3, "deliver", task, null);
            insertAct(c, 4, "accept", task, null);
            insertAct(c, 5, "added_call", null, null);
            actsBefore = rows(c, ACTS);
        }
        harness.migrateLineTo(url, MIGRATOR, MIGRATOR_PASSWORD, LINE, "16",
            new TenantMigrationCallback());
    }

    @AfterAll
    static void stop() {
        if (harness != null) {
            harness.close();
        }
    }

    @Test
    void v16_applies_to_an_empty_database() throws SQLException {
        String empty = harness.freshDatabase("store_line_v16_empty", MIGRATOR);
        harness.migrateLineTo(empty, MIGRATOR, MIGRATOR_PASSWORD, LINE, "16",
            new TenantMigrationCallback());
        try (Connection c = harness.adminConnection(empty)) {
            assertThat(scalar(c, "SELECT string_agg(version, ',' ORDER BY installed_rank) FROM "
                    + "dispatch.flyway_schema_history WHERE success AND version IS NOT NULL"))
                .as("the sixteen migrations of the line, in their order")
                .isEqualTo("1,2,3,4,5,6,7,8,9,10,11,12,13,14,15,16");
            assertThat(scalar(c, "SELECT data_type || ' ' || is_nullable || ' ' "
                    + "|| column_default FROM information_schema.columns "
                    + "WHERE table_schema = 'dispatch' AND table_name = 'act' "
                    + "AND column_name = 'values_in_force'"))
                .as("a boolean, not null, default true").isEqualTo("boolean NO true");
            assertThat(scalar(c, "SELECT count(*) FROM dispatch.act")).as("V16 writes no act")
                .isEqualTo("0");
        }
    }

    @Test
    void v16_runs_over_the_acts_of_v15_and_every_act_carries_true() throws SQLException {
        try (Connection c = harness.adminConnection(url)) {
            assertThat(scalar(c, "SELECT version FROM dispatch.flyway_schema_history "
                    + "WHERE success ORDER BY installed_rank DESC LIMIT 1"))
                .as("the line stands at V16").isEqualTo("16");
            assertThat(rows(c, ACTS)).as("every act of V15 in its columns of V15, as it was")
                .isEqualTo(actsBefore);
            assertThat(rows(c, "SELECT kind || ' ' || values_in_force::text FROM dispatch.act "
                    + "ORDER BY sequence"))
                .as("and each carries true")
                .containsExactly("start true", "claim true", "deliver true", "accept true",
                    "added_call true");
            assertThat(scalar(c, "SELECT has_table_privilege('kumbuka_dispatch', 'dispatch.act', "
                    + "'UPDATE')")).as("the runtime role still holds no UPDATE on act")
                .isEqualTo("f");
        }
    }

    /**
     * N-1: under the runtime role an act in the form of the image before
     * V16, naming no new column, is taken and carries true; an act that names
     * the column takes the value given.
     */
    @Test
    void the_image_before_v16_still_writes_its_acts_and_the_column_takes_false()
            throws SQLException {
        try (Connection c = service()) {
            bind(c);
            int before = nextSequence(c);
            insertAct(c, before, "accept", task, null);
            int naming = nextSequence(c);
            insertAct(c, naming, "accept", task, Boolean.FALSE);
            assertThat(rows(c, "SELECT sequence || ' ' || values_in_force::text FROM "
                    + "dispatch.act WHERE instance_id = " + instance + " AND sequence >= "
                    + before + " ORDER BY sequence"))
                .as("the act of the image before takes the default, the other the value given")
                .containsExactly(before + " true", naming + " false");
            c.rollback();
        }
    }

    // -----------------------------------------------------------------------

    private static int nextSequence(Connection c) throws SQLException {
        return Integer.parseInt(scalar(c, "SELECT max(sequence) + 1 FROM dispatch.act WHERE "
            + "instance_id = " + instance));
    }

    /**
     * One act of the kind given on the planted instance, on the task given or
     * on none, with the call name an {@code added_call} demands; with the mark
     * given where it is present, which names the column of V16, and in the
     * form of V15 otherwise.
     */
    private static void insertAct(Connection c, int sequence, String kind, Long taskId,
                                  Boolean valuesInForce) throws SQLException {
        boolean naming = valuesInForce != null;
        String columns = "tenant_id, scope_id, instance_id, sequence, task_id, kind, "
            + "actor_subject, permission, path, at, to_state, call_name"
            + (naming ? ", values_in_force" : "");
        String values = "?, ?, ?, ?, ?, ?, 'probe', 'example.figures.record', 'interface', "
            + "now(), 'running', ?" + (naming ? ", ?" : "");
        try (PreparedStatement st = c.prepareStatement("INSERT INTO dispatch.act (" + columns
                + ") VALUES (" + values + ")")) {
            st.setObject(1, TENANT);
            st.setObject(2, scope);
            st.setLong(3, instance);
            st.setInt(4, sequence);
            if (taskId == null) {
                st.setNull(5, java.sql.Types.BIGINT);
            } else {
                st.setLong(5, taskId);
            }
            st.setString(6, kind);
            st.setString(7, "added_call".equals(kind) ? "record_figures" : null);
            if (naming) {
                st.setBoolean(8, valuesInForce);
            }
            st.executeUpdate();
        }
    }

    private static Connection service() throws SQLException {
        Connection c = DriverManager.getConnection(url, SERVICE_ROLE, SERVICE_PASSWORD);
        c.setAutoCommit(false);
        return c;
    }

    private static void bind(Connection c) throws SQLException {
        try (PreparedStatement st = c.prepareStatement(
                "SELECT set_config('app.tenant_id', ?, true)")) {
            st.setString(1, TENANT.toString());
            st.execute();
        }
    }

    private static List<String> columns(Connection c) throws SQLException {
        return rows(c, "SELECT column_name FROM information_schema.columns WHERE "
            + "table_schema = 'dispatch' AND table_name = 'act' ORDER BY 1");
    }

    private static List<String> rows(Connection c, String sql) throws SQLException {
        List<String> rows = new ArrayList<>();
        try (Statement s = c.createStatement(); ResultSet rs = s.executeQuery(sql)) {
            int width = rs.getMetaData().getColumnCount();
            while (rs.next()) {
                StringBuilder row = new StringBuilder();
                for (int i = 1; i <= width; i++) {
                    row.append(i == 1 ? "" : " | ").append(rs.getString(i));
                }
                rows.add(row.toString());
            }
        }
        return rows;
    }

    private static String scalar(Connection c, String sql) throws SQLException {
        try (Statement s = c.createStatement(); ResultSet rs = s.executeQuery(sql)) {
            rs.next();
            return rs.getString(1);
        }
    }
}
