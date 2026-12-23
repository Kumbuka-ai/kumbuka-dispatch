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
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * V14 of the store line on a database that stands in the state V1 to V13
 * left, filled with one act of every kind V13 admits, and on an empty one
 * (REA-0029 D12 (3), D15 (1)): the kind {@code added_call} joins the check of
 * the kinds of an act, last, after every kind of V13 in its order; an act of
 * it is about the instance alone and carries the declared name of its call in
 * the new, nullable column {@code call_name}, which no act of another kind
 * carries. An act {@code added_call} is an entry of the audit: the store
 * refuses one whose call name or permission is empty or holds no character
 * outside the class {@code [:space:]}, or that names no path (D15 (1)); the
 * acts of every other kind keep their rules.
 *
 * <p>Every expectation is written here, never read from the migration: the
 * acts of V13 stand as they were and satisfy the widened checks and the new
 * one, every check of {@code act} is validated against every row, the object
 * of every other kind is held as before, and an insert in the form of the
 * image before V14, which names no new column, is still taken (N-1). The
 * behaviour probes run under the runtime role {@code kumbuka_dispatch}, bound
 * to the tenant; the migration runs as a migrator {@code NOSUPERUSER
 * NOBYPASSRLS}; the admin writes the acts of V13 and reads the catalogue.
 */
class StoreLineV14IT {

    private static final String MIGRATOR = "store_v14_migrator";
    private static final String MIGRATOR_PASSWORD = "test-only-store-v14-password";
    private static final String LINE = "classpath:db/store";
    private static final String SERVICE_ROLE = "kumbuka_dispatch";
    private static final String SERVICE_PASSWORD = "change-me-kumbuka-dispatch";
    private static final UUID TENANT = UUID.fromString("00000000-0000-0000-0000-000000000001");

    private static final String CALL_NAME = "record_figures";
    private static final String PERMISSION = "example.figures.record";

    /** The kinds of an act V13 admits, in the order of its check. */
    private static final List<String> KINDS_OF_V13 = List.of("start", "send", "recall", "claim",
        "renew", "release", "defer", "ask", "answer", "hold", "resume", "deliver", "rework",
        "accept", "reject", "fail", "withdraw", "conclude", "annotate", "tag", "untag", "refer",
        "unrefer", "relate", "unrelate", "import", "appendix_attach", "take_up_refused");

    /** The kinds of V13 that are about the instance alone. */
    private static final List<String> ON_THE_INSTANCE = List.of("start", "conclude", "refer",
        "unrefer", "import");

    private static final String ACTS = "SELECT id, tenant_id, scope_id, instance_id, sequence, "
        + "task_id, kind, actor_subject, actor_owner_subject, permission, path, "
        + "authentication_level, at, to_state, refers_to_act_id, hold_reason, not_before, "
        + "human_required, answer_outcome, refusal_reason FROM dispatch.act ORDER BY id";

    private static MigrationHarness harness;
    private static String url;
    private static List<String> actsBefore;
    private static long task;
    private static long instance;
    private static UUID scope;

    @BeforeAll
    static void standAtV13FillAndMigrate() throws SQLException {
        harness = MigrationHarness.start();
        harness.createMigrator(MIGRATOR, MIGRATOR_PASSWORD, "CREATEROLE NOSUPERUSER NOBYPASSRLS");
        url = harness.freshDatabase("store_line_v14", MIGRATOR);
        harness.migrateLineTo(url, MIGRATOR, MIGRATOR_PASSWORD, LINE, "13",
            new TenantMigrationCallback());
        try (Connection c = harness.adminConnection(url)) {
            assertThat(columns(c)).as("the state before V14: no column call_name")
                .doesNotContain("call_name");
            task = Db.insertTask(c, TENANT, "v14-probe");
            try (Statement s = c.createStatement(); ResultSet rs = s.executeQuery(
                    "SELECT instance_id, scope_id FROM dispatch.task WHERE id = " + task)) {
                rs.next();
                instance = rs.getLong(1);
                scope = rs.getObject(2, UUID.class);
            }
            int sequence = 1;
            for (String kind : KINDS_OF_V13) {
                insertAct(c, sequence++, kind, ON_THE_INSTANCE.contains(kind) ? null : task,
                    null, false);
            }
            actsBefore = rows(c, ACTS);
        }
        harness.migrateLineTo(url, MIGRATOR, MIGRATOR_PASSWORD, LINE, "14",
            new TenantMigrationCallback());
    }

    @AfterAll
    static void stop() {
        if (harness != null) {
            harness.close();
        }
    }

    @Test
    void v14_applies_to_an_empty_database() throws SQLException {
        String empty = harness.freshDatabase("store_line_v14_empty", MIGRATOR);
        harness.migrateLineTo(empty, MIGRATOR, MIGRATOR_PASSWORD, LINE, "14",
            new TenantMigrationCallback());
        try (Connection c = harness.adminConnection(empty)) {
            assertThat(scalar(c, "SELECT string_agg(version, ',' ORDER BY installed_rank) FROM "
                    + "dispatch.flyway_schema_history WHERE success AND version IS NOT NULL"))
                .as("the fourteen migrations of the line, in their order")
                .isEqualTo("1,2,3,4,5,6,7,8,9,10,11,12,13,14");
            assertThat(scalar(c, "SELECT data_type || ' ' || is_nullable FROM "
                    + "information_schema.columns WHERE table_schema = 'dispatch' "
                    + "AND table_name = 'act' AND column_name = 'call_name'"))
                .as("the name of the call is a nullable text").isEqualTo("text YES");
            assertThat(scalar(c, "SELECT count(*) FROM dispatch.act")).as("V14 writes no act")
                .isEqualTo("0");
        }
    }

    @Test
    void v14_runs_over_the_acts_of_v13_and_every_act_satisfies_the_changed_checks()
            throws SQLException {
        try (Connection c = harness.adminConnection(url)) {
            assertThat(scalar(c, "SELECT version FROM dispatch.flyway_schema_history "
                    + "WHERE success ORDER BY installed_rank DESC LIMIT 1"))
                .as("the line stands at V14").isEqualTo("14");
            assertThat(rows(c, ACTS)).as("every act of V13 in its columns of V13, as it was")
                .isEqualTo(actsBefore);
            assertThat(scalar(c, "SELECT count(*) FROM dispatch.act WHERE call_name IS NOT NULL"))
                .as("and without the name of a call").isEqualTo("0");
            assertThat(scalar(c, "SELECT count(*) FROM pg_constraint WHERE conrelid = "
                    + "'dispatch.act'::regclass AND contype IN ('c', 'f') AND NOT convalidated"))
                .as("every check and key of act is validated against every act").isEqualTo("0");
            String check = scalar(c, "SELECT pg_get_constraintdef(oid) FROM pg_constraint "
                + "WHERE conrelid = 'dispatch.act'::regclass AND conname = 'ck_act_kind'");
            List<String> named = new ArrayList<>();
            Matcher kind = Pattern.compile("'([a-z_]+)'").matcher(check);
            while (kind.find()) {
                named.add(kind.group(1));
            }
            List<String> expected = new ArrayList<>(KINDS_OF_V13);
            expected.add("added_call");
            assertThat(named).as("the check under its name: the kinds of V13 in their order, "
                + "and added_call last").isEqualTo(expected);
            assertThat(scalar(c, "SELECT has_table_privilege('kumbuka_dispatch', 'dispatch.act', "
                    + "'UPDATE')")).as("the runtime role still holds no UPDATE on act")
                .isEqualTo("f");
        }
    }

    /**
     * R1: under the runtime role an act {@code added_call} on the instance
     * alone with the name of its call is taken; one with a task, one without
     * a name and an act of another kind with a name are refused by the
     * store, each naming its check.
     */
    @Test
    void the_runtime_role_writes_an_added_call_with_its_name_and_no_act_out_of_form()
            throws SQLException {
        assertTaken("added_call", null, CALL_NAME);
        assertRefused("added_call", task, CALL_NAME, "ck_act_object");
        assertRefused("added_call", null, null, "ck_act_call_name_kind");
        assertRefused("start", null, CALL_NAME, "ck_act_call_name_kind");
        assertRefused("claim", task, CALL_NAME, "ck_act_call_name_kind");
        assertRefused("added_call_x", task, null, "ck_act_kind");
    }

    /** The object of every other kind is held as V13 held it. */
    @Test
    void the_object_of_every_other_kind_stands_as_before() throws SQLException {
        assertRefused("start", task, null, "ck_act_object");
        assertRefused("claim", null, null, "ck_act_object");
        assertTaken("tag", null, null);
        assertTaken("tag", task, null);
    }

    /**
     * R9: an act {@code added_call} whose call name is empty, or holds
     * nothing but spaces, is refused by the store under the runtime role, and
     * no row of it stays.
     */
    @Test
    void the_runtime_role_cannot_write_an_added_call_with_an_empty_name() throws SQLException {
        assertAuditRefused("", PERMISSION, "interface", "ck_act_call_name_kind");
        assertAuditRefused("   ", PERMISSION, "interface", "ck_act_call_name_kind");
    }

    /**
     * R10: an act {@code added_call} without a permission, with an empty
     * permission or one of spaces alone, without a path, or with an empty
     * path is refused by the store under the runtime role, and no row of it
     * stays: the act is an entry of the audit. The empty path is refused by
     * the check of the paths V1 laid down.
     */
    @Test
    void the_runtime_role_cannot_write_an_added_call_without_permission_or_path()
            throws SQLException {
        assertAuditRefused(CALL_NAME, null, "interface", "ck_act_added_call_audit");
        assertAuditRefused(CALL_NAME, "", "interface", "ck_act_added_call_audit");
        assertAuditRefused(CALL_NAME, "   ", "interface", "ck_act_added_call_audit");
        assertAuditRefused(CALL_NAME, PERMISSION, null, "ck_act_added_call_audit");
        assertAuditRefused(CALL_NAME, PERMISSION, "", "ck_act_path");
    }

    /**
     * R11, the counter probe: an act of a kind of V13, in the form of V13,
     * without a permission and without a path, as an imported act stands, is
     * still taken; the rule of the audit binds added_call alone.
     */
    @Test
    void an_act_of_another_kind_still_needs_no_permission_and_no_path() throws SQLException {
        try (Connection c = service()) {
            bind(c);
            int sequence = nextSequence(c);
            insertBare(c, sequence, "claim", task, null, null, null, false);
            assertThat(scalar(c, "SELECT kind || ' ' || coalesce(permission, '-') || ' ' "
                    + "|| coalesce(path, '-') FROM dispatch.act WHERE instance_id = "
                    + instance + " AND sequence = " + sequence))
                .as("a claim without permission and path is taken").isEqualTo("claim - -");
            c.rollback();
        }
    }

    @Test
    void the_image_before_v14_still_writes_its_acts() throws SQLException {
        try (Connection c = service()) {
            bind(c);
            insertAct(c, nextSequence(c), "claim", task, null, false);
            insertAct(c, nextSequence(c), "refer", null, null, false);
            assertThat(scalar(c, "SELECT count(*) FROM dispatch.act WHERE instance_id = "
                + instance + " AND kind IN ('claim', 'refer')"))
                .as("acts in the form of V13, naming no new column, are taken").isEqualTo("4");
            c.rollback();
        }
    }

    // -----------------------------------------------------------------------

    private static void assertTaken(String kind, Long taskId, String callName)
            throws SQLException {
        try (Connection c = service()) {
            bind(c);
            int sequence = nextSequence(c);
            insertAct(c, sequence, kind, taskId, callName, true);
            assertThat(scalar(c, "SELECT kind || ' ' || coalesce(task_id::text, '-') || ' ' "
                    + "|| coalesce(call_name, '-') FROM dispatch.act WHERE instance_id = "
                    + instance + " AND sequence = " + sequence))
                .isEqualTo(kind + " " + (taskId == null ? "-" : taskId) + " "
                    + (callName == null ? "-" : callName));
            c.rollback();
        }
    }

    private static void assertRefused(String kind, Long taskId, String callName,
                                      String constraint) throws SQLException {
        try (Connection c = service()) {
            bind(c);
            try {
                insertAct(c, nextSequence(c), kind, taskId, callName, true);
                throw new AssertionError("the store took an act " + constraint + " refuses");
            } catch (SQLException expected) {
                assertThat(expected.getMessage()).as(constraint).contains(constraint);
            } finally {
                c.rollback();
            }
        }
    }

    /**
     * Refuses an act {@code added_call} on the instance alone with the call
     * name, the permission and the path given, naming the check, and holds
     * that no act of the kind stays on the instance.
     */
    private static void assertAuditRefused(String callName, String permission, String path,
                                           String constraint) throws SQLException {
        try (Connection c = service()) {
            bind(c);
            try {
                insertBare(c, nextSequence(c), "added_call", null, callName, permission, path,
                    true);
                throw new AssertionError("the store took an act " + constraint + " refuses");
            } catch (SQLException expected) {
                assertThat(expected.getMessage()).as(constraint).contains(constraint);
            } finally {
                c.rollback();
            }
        }
        try (Connection c = service()) {
            bind(c);
            assertThat(scalar(c, "SELECT count(*) FROM dispatch.act WHERE instance_id = "
                    + instance + " AND kind = 'added_call'"))
                .as("no act added_call stays").isEqualTo("0");
            c.rollback();
        }
    }

    /**
     * One act of a kind without a payload column on the planted instance,
     * with the permission and the path given; with the call name given where
     * {@code withName}, and in the form of V13 otherwise.
     */
    private static void insertBare(Connection c, int sequence, String kind, Long taskId,
                                   String callName, String permission, String path,
                                   boolean withName) throws SQLException {
        String columns = "tenant_id, scope_id, instance_id, sequence, task_id, kind, "
            + "actor_subject, permission, path, at, to_state" + (withName ? ", call_name" : "");
        String values = "?, ?, ?, ?, ?, ?, 'probe', ?, ?, now(), 'running'"
            + (withName ? ", ?" : "");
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
            st.setString(7, permission);
            st.setString(8, path);
            if (withName) {
                st.setString(9, callName);
            }
            st.executeUpdate();
        }
    }

    private static int nextSequence(Connection c) throws SQLException {
        return Integer.parseInt(scalar(c, "SELECT max(sequence) + 1 FROM dispatch.act WHERE "
            + "instance_id = " + instance));
    }

    /**
     * One act of the kind given on the planted instance, on the task given or
     * on none, with the payload its kind demands; with the name given where
     * {@code withName}, which names the column of V14, and in the form of V13
     * otherwise.
     */
    private static void insertAct(Connection c, int sequence, String kind, Long taskId,
                                  String callName, boolean withName) throws SQLException {
        String columns = "tenant_id, scope_id, instance_id, sequence, task_id, kind, "
            + "actor_subject, permission, path, at, to_state, hold_reason, human_required, "
            + "answer_outcome, refusal_reason" + (withName ? ", call_name" : "");
        String values = "?, ?, ?, ?, ?, ?, 'probe', 'example.figures.record', 'interface', "
            + "now(), 'running', ?, ?, ?, ?" + (withName ? ", ?" : "");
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
            st.setString(7, "hold".equals(kind) ? "external" : null);
            st.setObject(8, "ask".equals(kind) ? Boolean.FALSE : null, java.sql.Types.BOOLEAN);
            st.setString(9, "answer".equals(kind) ? "answered" : null);
            st.setString(10, "take_up_refused".equals(kind) ? "a reason" : null);
            if (withName) {
                st.setString(11, callName);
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
