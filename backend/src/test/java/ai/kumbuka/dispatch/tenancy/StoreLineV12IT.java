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
 * V12 of the store line on a database that stands in the state V1 to V11
 * left, filled with one act of every kind V11 admits, and on an empty one
 * (REA-0029 D12 (2)): the kind {@code take_up_refused} joins the check of the
 * kinds of an act, last, after every kind of V11 in its order, and an act of
 * it carries its reason in the new, nullable column {@code refusal_reason}, of
 * 1 to 500 characters, which no act of another kind carries.
 *
 * <p>Every expectation is written here, never read from the migration: the
 * acts of V11 stand as they were and satisfy the widened check and the two new
 * ones, every check of {@code act} is validated against every row, and an
 * insert in the form of the image before V12, which names no new column, is
 * still taken (N-1). The behaviour probes run under the runtime role {@code
 * kumbuka_dispatch}, bound to the tenant; the migration runs as a migrator
 * {@code NOSUPERUSER NOBYPASSRLS}; the admin writes the acts of V11 and reads
 * the catalogue and the stock.
 */
class StoreLineV12IT {

    private static final String MIGRATOR = "store_v12_migrator";
    private static final String MIGRATOR_PASSWORD = "test-only-store-v12-password";
    private static final String LINE = "classpath:db/store";
    private static final String SERVICE_ROLE = "kumbuka_dispatch";
    private static final String SERVICE_PASSWORD = "change-me-kumbuka-dispatch";
    private static final UUID TENANT = UUID.fromString("00000000-0000-0000-0000-000000000001");

    /** The kinds of an act V11 admits, in the order of its check. */
    private static final List<String> KINDS_OF_V11 = List.of("start", "send", "recall", "claim",
        "renew", "release", "defer", "ask", "answer", "hold", "resume", "deliver", "rework",
        "accept", "reject", "fail", "withdraw", "conclude", "annotate", "tag", "untag", "refer",
        "unrefer", "relate", "unrelate", "import", "appendix_attach");

    /** The kinds of V11 that are about the instance alone. */
    private static final List<String> ON_THE_INSTANCE = List.of("start", "conclude", "refer",
        "unrefer", "import");

    private static final String ACTS = "SELECT id, tenant_id, scope_id, instance_id, sequence, "
        + "task_id, kind, actor_subject, actor_owner_subject, permission, path, "
        + "authentication_level, at, to_state, refers_to_act_id, hold_reason, not_before, "
        + "human_required, answer_outcome FROM dispatch.act ORDER BY id";

    private static MigrationHarness harness;
    private static String url;
    private static List<String> actsBefore;
    private static long task;
    private static long instance;
    private static UUID scope;

    @BeforeAll
    static void standAtV11FillAndMigrate() throws SQLException {
        harness = MigrationHarness.start();
        harness.createMigrator(MIGRATOR, MIGRATOR_PASSWORD, "CREATEROLE NOSUPERUSER NOBYPASSRLS");
        url = harness.freshDatabase("store_line_v12", MIGRATOR);
        harness.migrateLineTo(url, MIGRATOR, MIGRATOR_PASSWORD, LINE, "11",
            new TenantMigrationCallback());
        try (Connection c = harness.adminConnection(url)) {
            assertThat(columns(c)).as("the state before V12: no column refusal_reason")
                .doesNotContain("refusal_reason");
            task = Db.insertTask(c, TENANT, "v12-probe");
            try (Statement s = c.createStatement(); ResultSet rs = s.executeQuery(
                    "SELECT instance_id, scope_id FROM dispatch.task WHERE id = " + task)) {
                rs.next();
                instance = rs.getLong(1);
                scope = rs.getObject(2, UUID.class);
            }
            int sequence = 1;
            for (String kind : KINDS_OF_V11) {
                insertAct(c, sequence++, kind, null, false);
            }
            actsBefore = rows(c, ACTS);
        }
        // Up to V12 and no further, as the state after V12 is what this class
        // holds. What V13 changes is held by StoreLineV13IT.
        harness.migrateLineTo(url, MIGRATOR, MIGRATOR_PASSWORD, LINE, "12",
            new TenantMigrationCallback());
    }

    @AfterAll
    static void stop() {
        if (harness != null) {
            harness.close();
        }
    }

    @Test
    void v12_applies_to_an_empty_database() throws SQLException {
        String empty = harness.freshDatabase("store_line_v12_empty", MIGRATOR);
        harness.migrateLineTo(empty, MIGRATOR, MIGRATOR_PASSWORD, LINE, "12",
            new TenantMigrationCallback());
        try (Connection c = harness.adminConnection(empty)) {
            assertThat(scalar(c, "SELECT string_agg(version, ',' ORDER BY installed_rank) FROM "
                    + "dispatch.flyway_schema_history WHERE success AND version IS NOT NULL"))
                .as("the twelve migrations of the line, in their order")
                .isEqualTo("1,2,3,4,5,6,7,8,9,10,11,12");
            assertThat(scalar(c, "SELECT data_type || ' ' || is_nullable FROM "
                    + "information_schema.columns WHERE table_schema = 'dispatch' "
                    + "AND table_name = 'act' AND column_name = 'refusal_reason'"))
                .as("the reason is a nullable text").isEqualTo("text YES");
            assertThat(scalar(c, "SELECT count(*) FROM dispatch.act")).as("V12 writes no act")
                .isEqualTo("0");
        }
    }

    @Test
    void v12_runs_over_the_acts_of_v11_and_every_act_satisfies_the_changed_checks()
            throws SQLException {
        try (Connection c = harness.adminConnection(url)) {
            assertThat(scalar(c, "SELECT version FROM dispatch.flyway_schema_history "
                    + "WHERE success ORDER BY installed_rank DESC LIMIT 1"))
                .as("the line stands at V12").isEqualTo("12");
            assertThat(rows(c, ACTS)).as("every act of V11 in its columns of V11, as it was")
                .isEqualTo(actsBefore);
            assertThat(scalar(c, "SELECT count(*) FROM dispatch.act WHERE refusal_reason "
                    + "IS NOT NULL")).as("and without a reason").isEqualTo("0");
            assertThat(scalar(c, "SELECT count(*) FROM pg_constraint WHERE conrelid = "
                    + "'dispatch.act'::regclass AND contype IN ('c', 'f') AND NOT convalidated"))
                .as("every check and key of act is validated against every act").isEqualTo("0");
            String check = scalar(c, "SELECT pg_get_constraintdef(oid) FROM pg_constraint "
                + "WHERE conrelid = 'dispatch.act'::regclass AND conname = 'ck_act_kind'");
            List<String> named = new ArrayList<>();
            java.util.regex.Matcher kind = java.util.regex.Pattern.compile("'([a-z_]+)'")
                .matcher(check);
            while (kind.find()) {
                named.add(kind.group(1));
            }
            List<String> expected = new ArrayList<>(KINDS_OF_V11);
            expected.add("take_up_refused");
            assertThat(named).as("the check under its name: the kinds of V11 in their order, "
                + "and take_up_refused last").isEqualTo(expected);
        }
    }

    @Test
    void the_runtime_role_writes_a_take_up_refused_with_its_reason_and_no_act_out_of_form()
            throws SQLException {
        assertTaken("take_up_refused", "r".repeat(500));
        assertTaken("take_up_refused", "r");
        assertRefused("take_up_refused", "r".repeat(501), "ck_act_refusal_reason");
        assertRefused("take_up_refused", "", "ck_act_refusal_reason");
        assertRefused("take_up_refused", null, "ck_act_refusal_reason_kind");
        assertRefused("claim", "a reason on another kind", "ck_act_refusal_reason_kind");
        assertRefused("take_up", null, "ck_act_kind");
    }

    @Test
    void the_image_before_v12_still_writes_its_acts() throws SQLException {
        try (Connection c = service()) {
            bind(c);
            insertAct(c, nextSequence(c), "claim", null, false);
            assertThat(scalar(c, "SELECT count(*) FROM dispatch.act WHERE task_id = " + task
                + " AND kind = 'claim'")).as("an act in the form of V11, naming no new column, "
                + "is taken").isEqualTo("2");
            c.rollback();
        }
    }

    // -----------------------------------------------------------------------

    private static void assertTaken(String kind, String reason) throws SQLException {
        try (Connection c = service()) {
            bind(c);
            insertAct(c, nextSequence(c), kind, reason, true);
            assertThat(scalar(c, "SELECT refusal_reason FROM dispatch.act WHERE task_id = "
                + task + " AND kind = '" + kind + "'")).isEqualTo(reason);
            c.rollback();
        }
    }

    private static void assertRefused(String kind, String reason, String constraint)
            throws SQLException {
        try (Connection c = service()) {
            bind(c);
            try {
                insertAct(c, nextSequence(c), kind, reason, true);
                throw new AssertionError("the store took an act " + constraint + " refuses");
            } catch (SQLException expected) {
                assertThat(expected.getMessage()).as(constraint).contains(constraint);
            } finally {
                c.rollback();
            }
        }
    }

    private static int nextSequence(Connection c) throws SQLException {
        return Integer.parseInt(scalar(c, "SELECT max(sequence) + 1 FROM dispatch.act WHERE "
            + "instance_id = " + instance));
    }

    /**
     * One act of the kind given on the planted task, or on its instance alone
     * for a kind about the instance, with the payload its kind demands; with
     * the reason given where {@code withReason}, which names the column of
     * V12, and in the form of V11 otherwise.
     */
    private static void insertAct(Connection c, int sequence, String kind, String reason,
                                  boolean withReason) throws SQLException {
        String columns = "tenant_id, scope_id, instance_id, sequence, task_id, kind, "
            + "actor_subject, path, at, to_state, hold_reason, human_required, answer_outcome"
            + (withReason ? ", refusal_reason" : "");
        String values = "?, ?, ?, ?, ?, ?, 'probe', 'interface', now(), 'open', ?, ?, ?"
            + (withReason ? ", ?" : "");
        try (PreparedStatement st = c.prepareStatement("INSERT INTO dispatch.act (" + columns
                + ") VALUES (" + values + ")")) {
            st.setObject(1, TENANT);
            st.setObject(2, scope);
            st.setLong(3, instance);
            st.setInt(4, sequence);
            if (ON_THE_INSTANCE.contains(kind)) {
                st.setNull(5, java.sql.Types.BIGINT);
            } else {
                st.setLong(5, task);
            }
            st.setString(6, kind);
            st.setString(7, "hold".equals(kind) ? "external" : null);
            st.setObject(8, "ask".equals(kind) ? Boolean.FALSE : null, java.sql.Types.BOOLEAN);
            st.setString(9, "answer".equals(kind) ? "answered" : null);
            if (withReason) {
                st.setString(10, reason);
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
