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

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * V7 of the store line on a database that stands in the state V1 to V6 left,
 * filled with the rows an image before V7 and the copy of the cut-over write:
 * an instance with its start, one the copy imported, a sent task with its
 * acts, a draft without an act, and a value in force of a number and of a
 * choice.
 *
 * <p>Every expectation is written here, from the order of V7 and REA-0010 D41
 * and D42: the time of creation of an instance is the time of its first act,
 * whatever its kind; of a task the time of its first act, of a draft without
 * one the time of its draft's last change; the copies of the selector, the
 * number, the name of the field and the place of a choice come from the rows
 * they copy. A row the image before V7 inserts after it stands, with the
 * default time and no copy; the fill run a second time changes no row it
 * filled; the new columns take the table's SELECT and INSERT and, but for the
 * place of a choice, no UPDATE; and under a bound tenant the rows of another
 * stay out of sight. Each check holds its red state, observed on every build.
 *
 * <p>That the service writes the columns itself is held by {@code
 * StoreLineV7WrittenIT}, against the running service.
 */
class StoreLineV7IT {

    private static final String MIGRATOR = "store_v7_migrator";
    private static final String MIGRATOR_PASSWORD = "test-only-store-v7-password";
    private static final String LINE = "classpath:db/store";
    private static final String SERVICE_ROLE = "kumbuka_dispatch";
    private static final String SERVICE_PASSWORD = "change-me-kumbuka-dispatch";

    /**
     * The tenant of the deployment: {@code TenantMigrationCallback} binds it
     * before every migration, as the test configuration names it, so the
     * fill of V7 passes the policies for its rows and for no other tenant's.
     */
    private static final UUID TENANT = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID OTHER_TENANT =
        UUID.fromString("00000000-0000-0000-0000-00000000d702");
    private static final UUID SCOPE = UUID.fromString("00000000-0000-0000-0000-00000000d7a1");

    /** The times of the acts and of the draft, in the order they happened. */
    private static final OffsetDateTime STARTED = at("2026-01-05T09:00:00Z");
    private static final OffsetDateTime SENT = at("2026-01-05T09:05:00Z");
    private static final OffsetDateTime CLAIMED = at("2026-01-05T09:10:00Z");
    private static final OffsetDateTime DRAFT_CHANGED = at("2026-01-06T12:00:00Z");
    private static final OffsetDateTime IMPORTED = at("2025-11-30T08:00:00Z");
    private static final OffsetDateTime IMPORTED_TASK_SENT = at("2025-12-01T08:00:00Z");

    /** The columns V7 adds, table by table, in their order. */
    private static final Map<String, List<String>> NEW_COLUMNS = Map.of(
        "instance", List.of("created_at"),
        "task", List.of("created_at", "selector_id", "instance_number"),
        "instance_field_value", List.of("selector_id", "instance_number", "field_name",
            "choice_ordinal"));

    private static MigrationHarness harness;
    private static String url;
    private static Planted planted;
    private static Planted otherPlanted;

    /** What the fill before V7 planted, by its surrogates. */
    private record Planted(long selector, long started, long imported, long sentTask,
                           long draftTask, long importedTask, long numberValue,
                           long choiceValue) {
    }

    @BeforeAll
    static void standAtV6FillAndMigrate() throws SQLException {
        harness = MigrationHarness.start();
        harness.createMigrator(MIGRATOR, MIGRATOR_PASSWORD, "CREATEROLE NOSUPERUSER NOBYPASSRLS");
        url = harness.freshDatabase("store_line_v7", MIGRATOR);
        harness.migrateLineTo(url, MIGRATOR, MIGRATOR_PASSWORD, LINE, "6",
            new TenantMigrationCallback());
        try (Connection c = harness.adminConnection(url)) {
            assertThat(columnsOf(c, "task")).as("the state before V7: none of its columns")
                .doesNotContain("created_at", "selector_id", "instance_number");
            planted = fill(c, TENANT);
            otherPlanted = fill(c, OTHER_TENANT);
        }
        harness.migrateLine(url, MIGRATOR, MIGRATOR_PASSWORD, LINE, new TenantMigrationCallback());
    }

    @AfterAll
    static void stop() {
        if (harness != null) {
            harness.close();
        }
    }

    // -----------------------------------------------------------------------
    // The columns and the fill
    // -----------------------------------------------------------------------

    @Test
    void v7_adds_its_columns_nullable_the_time_of_creation_with_the_store_time_by_default()
            throws SQLException {
        try (Connection c = harness.adminConnection(url)) {
            assertThat(scalar(c, "SELECT string_agg(version, ',' ORDER BY installed_rank) "
                    + "FROM dispatch.flyway_schema_history WHERE success AND version IS NOT NULL"))
                .isEqualTo("1,2,3,4,5,6,7,8,9,10,11,12,13,14,15,16");
            assertThat(column(c, "instance", "created_at"))
                .isEqualTo("timestamp with time zone YES now()");
            assertThat(column(c, "task", "created_at"))
                .isEqualTo("timestamp with time zone YES now()");
            assertThat(column(c, "task", "selector_id")).isEqualTo("bigint YES null");
            assertThat(column(c, "task", "instance_number")).isEqualTo("bigint YES null");
            assertThat(column(c, "instance_field_value", "selector_id"))
                .isEqualTo("bigint YES null");
            assertThat(column(c, "instance_field_value", "instance_number"))
                .isEqualTo("bigint YES null");
            assertThat(column(c, "instance_field_value", "field_name")).isEqualTo("text YES null");
            assertThat(column(c, "instance_field_value", "choice_ordinal"))
                .isEqualTo("integer YES null");
            assertThat(scalar(c, "SELECT count(*) FROM pg_trigger t JOIN pg_class r "
                    + "ON r.oid = t.tgrelid JOIN pg_namespace n ON n.oid = r.relnamespace "
                    + "WHERE n.nspname = 'dispatch' AND NOT t.tgisinternal "
                    + "AND r.relname IN ('instance', 'task', 'instance_field_value')"))
                .as("and no trigger fills them").isEqualTo("0");
        }
    }

    @Test
    void the_fill_gives_each_row_the_value_its_source_holds() throws SQLException {
        try (Connection c = harness.adminConnection(url)) {
            assertThat(instant(c, "SELECT created_at FROM dispatch.instance WHERE id = ?",
                    planted.started()))
                .as("an instance: the time of its start").isEqualTo(STARTED.toInstant());
            assertThat(instant(c, "SELECT created_at FROM dispatch.instance WHERE id = ?",
                    planted.imported()))
                .as("an instance the copy imported: the time of its import")
                .isEqualTo(IMPORTED.toInstant());
            assertThat(instant(c, "SELECT created_at FROM dispatch.task WHERE id = ?",
                    planted.sentTask()))
                .as("a sent task: the time of its first act, its send, and not its claim")
                .isEqualTo(SENT.toInstant());
            assertThat(instant(c, "SELECT created_at FROM dispatch.task WHERE id = ?",
                    planted.importedTask()))
                .isEqualTo(IMPORTED_TASK_SENT.toInstant());
            assertThat(instant(c, "SELECT created_at FROM dispatch.task WHERE id = ?",
                    planted.draftTask()))
                .as("a draft without an act: the last change of its draft")
                .isEqualTo(DRAFT_CHANGED.toInstant());

            assertThat(row(c, "SELECT selector_id, instance_number FROM dispatch.task "
                    + "WHERE id = ?", planted.sentTask()))
                .as("a task's copies of its instance's selector and number")
                .containsExactly(planted.selector(), 1L);
            assertThat(row(c, "SELECT selector_id, instance_number FROM dispatch.task "
                    + "WHERE id = ?", planted.importedTask()))
                .containsExactly(planted.selector(), 2L);
            assertThat(row(c, "SELECT selector_id, instance_number, field_name, choice_ordinal "
                    + "FROM dispatch.instance_field_value WHERE id = ?", planted.numberValue()))
                .as("a number in force: its copies, and no place")
                .containsExactly(planted.selector(), 1L, "estimate", null);
            assertThat(row(c, "SELECT selector_id, instance_number, field_name, choice_ordinal "
                    + "FROM dispatch.instance_field_value WHERE id = ?", planted.choiceValue()))
                .as("a choice in force: its copies, and the place of high, the second value")
                .containsExactly(planted.selector(), 1L, "priority", 2);

            assertThat(row(c, "SELECT created_at, selector_id, instance_number FROM dispatch.task "
                    + "WHERE id = ?", otherPlanted.sentTask()))
                .as("the rows of another tenant stay as they were: the migration passes the "
                    + "policies for the tenant it binds alone")
                .containsExactly(null, null, null);
        }
    }

    @Test
    void the_fill_run_a_second_time_changes_no_row_it_filled() throws SQLException {
        List<String> fill = fillStatements();
        assertThat(fill).as("the seven statements of section 2 of V7").hasSize(7);
        try (Connection c = harness.adminConnection(url)) {
            c.setAutoCommit(false);
            try {
                // As the migration runs: the owner, the policies forced, the tenant bound.
                exec(c, "SET ROLE " + MIGRATOR);
                bind(c, TENANT);
                List<String> before = snapshot(c);
                for (String statement : fill) {
                    exec(c, statement);
                }
                assertThat(snapshot(c)).as("a row with a value keeps it").isEqualTo(before);

                exec(c, "UPDATE dispatch.task SET created_at = NULL, selector_id = NULL "
                    + "WHERE id = " + planted.sentTask());
                List<String> emptied = snapshot(c);
                for (String statement : fill) {
                    exec(c, statement);
                }
                assertThat(snapshot(c))
                    .as("RED STATE, observed: a row the fill finds without a value is filled, "
                        + "so the comparison above would report a row it changed")
                    .isNotEqualTo(emptied).isEqualTo(before);
            } finally {
                c.rollback();
            }
        }
    }

    // -----------------------------------------------------------------------
    // N-1: the image before V7
    // -----------------------------------------------------------------------

    @Test
    void a_row_the_image_before_v7_inserts_stands_with_the_default_time_and_no_copy()
            throws SQLException {
        try (Connection c = service()) {
            bind(c, TENANT);
            long instance = id(c, "INSERT INTO dispatch.instance (tenant_id, scope_id, "
                + "selector_id, number, definition_version_id, title) SELECT tenant_id, scope_id, "
                + "selector_id, 9, definition_version_id, 'n-1' FROM dispatch.instance "
                + "WHERE id = " + planted.started() + " RETURNING id");
            long task = id(c, "INSERT INTO dispatch.task (tenant_id, scope_id, instance_id, sub) "
                + "SELECT tenant_id, scope_id, id, 1 FROM dispatch.instance WHERE id = "
                + instance + " RETURNING id");

            assertThat(scalar(c, "SELECT created_at IS NOT NULL FROM dispatch.instance "
                    + "WHERE id = " + instance))
                .as("the instance takes the store's time").isEqualTo("t");
            assertThat(row(c, "SELECT created_at IS NOT NULL, selector_id, instance_number "
                    + "FROM dispatch.task WHERE id = ?", task))
                .as("the task takes the store's time and no copy until the fill runs again")
                .containsExactly(true, null, null);
            c.rollback();
        }
    }

    // -----------------------------------------------------------------------
    // The privileges and the tenancy of the new columns
    // -----------------------------------------------------------------------

    @Test
    void the_new_columns_take_select_and_insert_and_update_only_the_place_of_a_choice()
            throws SQLException {
        try (Connection c = harness.adminConnection(url)) {
            assertThat(columnDefects(c)).as("SELECT and INSERT on every column of V7, UPDATE on "
                + "choice_ordinal alone").isEmpty();
        }
        try (Connection c = service()) {
            bind(c, TENANT);
            assertThat(count(c, "UPDATE dispatch.instance_field_value SET choice_ordinal = 1 "
                + "WHERE id = " + planted.choiceValue())).as("the place of a choice is carried "
                + "forward").isEqualTo(1);
            c.rollback();
            for (String statement : List.of(
                    "UPDATE dispatch.task SET created_at = now() WHERE id = " + planted.sentTask(),
                    "UPDATE dispatch.task SET selector_id = 0 WHERE id = " + planted.sentTask(),
                    "UPDATE dispatch.task SET instance_number = 0 WHERE id = "
                        + planted.sentTask(),
                    "UPDATE dispatch.instance SET created_at = now() WHERE id = "
                        + planted.started(),
                    "UPDATE dispatch.instance_field_value SET field_name = 'x' WHERE id = "
                        + planted.numberValue())) {
                bind(c, TENANT);
                assertThatThrownBy(() -> count(c, statement)).as(statement)
                    .isInstanceOfSatisfying(SQLException.class, refused ->
                        assertThat(refused.getSQLState()).isEqualTo("42501"));
                c.rollback();
            }
        }
    }

    @Test
    void the_check_of_the_privileges_reports_an_update_too_many_and_a_select_missing()
            throws SQLException {
        try (Connection c = harness.adminConnection(url)) {
            c.setAutoCommit(false);
            try {
                exec(c, "GRANT UPDATE (created_at) ON dispatch.task TO " + SERVICE_ROLE);
                exec(c, "REVOKE UPDATE (choice_ordinal) ON dispatch.instance_field_value FROM "
                    + SERVICE_ROLE);
                exec(c, "REVOKE SELECT ON dispatch.instance FROM " + SERVICE_ROLE);
                assertThat(columnDefects(c))
                    .as("RED STATE, observed: each deviation is reported")
                    .contains("task.created_at: holds UPDATE",
                        "instance_field_value.choice_ordinal: lacks UPDATE",
                        "instance.created_at: lacks SELECT");
            } finally {
                c.rollback();
            }
        }
    }

    @Test
    void under_a_bound_tenant_the_rows_of_another_stay_out_of_sight() throws SQLException {
        try (Connection c = service()) {
            bind(c, TENANT);
            assertThat(tenantsSeen(c)).as("the service role, tenant bound, sees its tenant alone")
                .containsExactly(TENANT.toString());
            c.rollback();
        }
        try (Connection c = harness.adminConnection(url)) {
            c.setAutoCommit(false);
            try {
                exec(c, "SET ROLE " + MIGRATOR);
                bind(c, TENANT);
                assertThat(tenantsSeen(c)).as("the owner too, while the policy is forced")
                    .containsExactly(TENANT.toString());
                exec(c, "ALTER TABLE dispatch.task NO FORCE ROW LEVEL SECURITY");
                assertThat(tenantsSeen(c))
                    .as("RED STATE, observed: without FORCE the owner reads the other tenant's "
                        + "rows, so the check above reads the policy and not an empty table")
                    .contains(TENANT.toString(), OTHER_TENANT.toString());
            } finally {
                c.rollback();
            }
        }
    }

    // -----------------------------------------------------------------------

    /**
     * The rows an image before V7 and the copy write, with the columns they
     * name, in one tenant: a selector with a version, an enumeration and two
     * fields; an instance started with a sent task, a draft and two values in
     * force; and an instance the copy imported with a task.
     */
    private static Planted fill(Connection c, UUID tenant) throws SQLException {
        String at = "'" + tenant + "', '" + SCOPE + "'";
        long selector = id(c, "INSERT INTO dispatch.selector (tenant_id, scope_id, name) "
            + "VALUES (" + at + ", 'sprint') RETURNING id");
        long version = id(c, "INSERT INTO dispatch.definition_version (tenant_id, scope_id, "
            + "selector_id, version, verdict_required, outcome_required, state) VALUES (" + at
            + ", " + selector + ", 1, false, false, 'active') RETURNING id");
        long levels = id(c, "INSERT INTO dispatch.enumeration (tenant_id, scope_id, "
            + "definition_version_id, name) VALUES (" + at + ", " + version + ", 'level') "
            + "RETURNING id");
        id(c, "INSERT INTO dispatch.enumeration_value (tenant_id, scope_id, enumeration_id, "
            + "value, ordinal) VALUES (" + at + ", " + levels + ", 'low', 1) RETURNING id");
        long high = id(c, "INSERT INTO dispatch.enumeration_value (tenant_id, scope_id, "
            + "enumeration_id, value, ordinal) VALUES (" + at + ", " + levels + ", 'high', 2) "
            + "RETURNING id");
        long estimate = id(c, "INSERT INTO dispatch.control_field (tenant_id, scope_id, "
            + "definition_version_id, name, type) VALUES (" + at + ", " + version
            + ", 'estimate', 'number') RETURNING id");
        long priority = id(c, "INSERT INTO dispatch.control_field (tenant_id, scope_id, "
            + "definition_version_id, name, type, enumeration_id) VALUES (" + at + ", " + version
            + ", 'priority', 'choice', " + levels + ") RETURNING id");

        long started = instance(c, at, selector, version, 1);
        long start = act(c, at, started, 1, null, "start", STARTED, "running");
        long sentTask = id(c, "INSERT INTO dispatch.task (tenant_id, scope_id, instance_id, sub, "
            + "state) VALUES (" + at + ", " + started + ", 1, 'open') RETURNING id");
        act(c, at, started, 2, sentTask, "send", SENT, "open");
        act(c, at, started, 3, sentTask, "claim", CLAIMED, "active");
        long draftTask = id(c, "INSERT INTO dispatch.task (tenant_id, scope_id, instance_id, "
            + "sub) VALUES (" + at + ", " + started + ", 2) RETURNING id");
        try (PreparedStatement st = c.prepareStatement("INSERT INTO dispatch.draft (tenant_id, "
                + "scope_id, task_id, title, changed_at) VALUES (?, ?, ?, 'a draft', ?)")) {
            st.setObject(1, tenant);
            st.setObject(2, SCOPE);
            st.setLong(3, draftTask);
            st.setObject(4, DRAFT_CHANGED);
            st.executeUpdate();
        }
        long number = id(c, "INSERT INTO dispatch.field_value (tenant_id, scope_id, act_id, "
            + "control_field_id, value_type, number_value) VALUES (" + at + ", " + start + ", "
            + estimate + ", 'number', 3) RETURNING id");
        long choice = id(c, "INSERT INTO dispatch.field_value (tenant_id, scope_id, act_id, "
            + "control_field_id, value_type, enumeration_id, choice_value_id) VALUES (" + at
            + ", " + start + ", " + priority + ", 'choice', " + levels + ", " + high
            + ") RETURNING id");
        long numberValue = id(c, "INSERT INTO dispatch.instance_field_value (tenant_id, "
            + "scope_id, instance_id, control_field_id, field_value_id, number_value) VALUES ("
            + at + ", " + started + ", " + estimate + ", " + number + ", 3) RETURNING id");
        long choiceValue = id(c, "INSERT INTO dispatch.instance_field_value (tenant_id, "
            + "scope_id, instance_id, control_field_id, field_value_id, choice_value_id) VALUES ("
            + at + ", " + started + ", " + priority + ", " + choice + ", " + high
            + ") RETURNING id");

        long imported = instance(c, at, selector, version, 2);
        act(c, at, imported, 1, null, "import", IMPORTED, "running");
        long importedTask = id(c, "INSERT INTO dispatch.task (tenant_id, scope_id, instance_id, "
            + "sub, state) VALUES (" + at + ", " + imported + ", 1, 'open') RETURNING id");
        act(c, at, imported, 2, importedTask, "send", IMPORTED_TASK_SENT, "open");
        return new Planted(selector, started, imported, sentTask, draftTask, importedTask,
            numberValue, choiceValue);
    }

    private static long instance(Connection c, String at, long selector, long version,
                                 long number) throws SQLException {
        return id(c, "INSERT INTO dispatch.instance (tenant_id, scope_id, selector_id, number, "
            + "definition_version_id, title) VALUES (" + at + ", " + selector + ", " + number
            + ", " + version + ", 'an instance') RETURNING id");
    }

    private static long act(Connection c, String at, long instance, int sequence, Long task,
                            String kind, OffsetDateTime when, String toState) throws SQLException {
        try (PreparedStatement st = c.prepareStatement("INSERT INTO dispatch.act (tenant_id, "
                + "scope_id, instance_id, sequence, task_id, kind, actor_subject, at, to_state) "
                + "VALUES (" + at + ", " + instance + ", " + sequence + ", "
                + (task == null ? "NULL" : String.valueOf(task)) + ", '" + kind
                + "', 'probe-subject', ?, '" + toState + "') RETURNING id")) {
            st.setObject(1, when);
            try (ResultSet rs = st.executeQuery()) {
                rs.next();
                return rs.getLong(1);
            }
        }
    }

    /**
     * The statements of section 2 of V7, as the migration file holds them:
     * between the heading of the fill and the heading of the defaults, each
     * ending on a semicolon.
     */
    private static List<String> fillStatements() {
        String file;
        try (InputStream in = StoreLineV7IT.class.getClassLoader()
                .getResourceAsStream("db/store/V7__creation_time_and_listing_keys.sql")) {
            file = new String(Objects.requireNonNull(in, "V7 is on the classpath")
                .readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException unreadable) {
            throw new IllegalStateException(unreadable);
        }
        int from = file.indexOf("-- 2. The fill");
        int to = file.indexOf("-- 3. The defaults");
        assertThat(from).as("the heading of the fill").isPositive();
        assertThat(to).as("the heading of the defaults").isGreaterThan(from);
        List<String> statements = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String line : file.substring(from, to).split("\n")) {
            if (line.strip().startsWith("--")) {
                continue;
            }
            current.append(line).append('\n');
            if (line.strip().endsWith(";")) {
                statements.add(current.toString().strip());
                current.setLength(0);
            }
        }
        return statements;
    }

    /** The new columns of every row of the three tables, one line per row, in a fixed order. */
    private static List<String> snapshot(Connection c) throws SQLException {
        List<String> lines = new ArrayList<>();
        for (Map.Entry<String, List<String>> table : new TreeMap<>(NEW_COLUMNS)
                .entrySet()) {
            String columns = String.join(", ", table.getValue());
            try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery(
                    "SELECT id, " + columns + " FROM dispatch." + table.getKey()
                        + " ORDER BY id")) {
                while (rs.next()) {
                    StringBuilder line = new StringBuilder(table.getKey()).append(' ')
                        .append(rs.getLong(1));
                    for (int i = 0; i < table.getValue().size(); i++) {
                        line.append(' ').append(rs.getString(i + 2));
                    }
                    lines.add(line.toString());
                }
            }
        }
        return lines;
    }

    /**
     * Every deviation of the privileges of the runtime role on the columns of
     * V7: SELECT and INSERT on each, and UPDATE on choice_ordinal alone.
     */
    private static List<String> columnDefects(Connection c) throws SQLException {
        List<String> defects = new ArrayList<>();
        for (Map.Entry<String, List<String>> table : new TreeMap<>(NEW_COLUMNS)
                .entrySet()) {
            for (String column : table.getValue()) {
                for (String privilege : List.of("SELECT", "INSERT", "UPDATE")) {
                    boolean expected = !"UPDATE".equals(privilege)
                        || "choice_ordinal".equals(column);
                    boolean held = "t".equals(scalar(c, "SELECT has_column_privilege('"
                        + SERVICE_ROLE + "', 'dispatch." + table.getKey() + "', '" + column
                        + "', '" + privilege + "')"));
                    if (held != expected) {
                        defects.add(table.getKey() + "." + column + ": "
                            + (held ? "holds " : "lacks ") + privilege);
                    }
                }
            }
        }
        return defects;
    }

    /**
     * The tenants whose tasks the connection reads, by a statement that names
     * the columns of V7, so that it reads them under the table's policy.
     */
    private static List<String> tenantsSeen(Connection c) throws SQLException {
        List<String> seen = new ArrayList<>();
        try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery(
                "SELECT DISTINCT tenant_id::text, count(created_at), count(instance_number) "
                    + "FROM dispatch.task GROUP BY tenant_id ORDER BY 1")) {
            while (rs.next()) {
                seen.add(rs.getString(1));
            }
        }
        return seen;
    }

    private static Connection service() throws SQLException {
        Connection c = DriverManager.getConnection(url, SERVICE_ROLE, SERVICE_PASSWORD);
        c.setAutoCommit(false);
        return c;
    }

    private static void bind(Connection c, UUID tenant) throws SQLException {
        try (PreparedStatement st = c.prepareStatement(
                "SELECT set_config('app.tenant_id', ?, true)")) {
            st.setString(1, tenant.toString());
            st.execute();
        }
    }

    private static List<String> columnsOf(Connection c, String table) throws SQLException {
        List<String> out = new ArrayList<>();
        try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery(
                "SELECT column_name FROM information_schema.columns WHERE table_schema = "
                    + "'dispatch' AND table_name = '" + table + "' ORDER BY ordinal_position")) {
            while (rs.next()) {
                out.add(rs.getString(1));
            }
        }
        return out;
    }

    /** Type, nullability and default of a column. */
    private static String column(Connection c, String table, String column) throws SQLException {
        return scalar(c, "SELECT data_type || ' ' || is_nullable || ' ' || "
            + "coalesce(column_default, 'null') FROM information_schema.columns "
            + "WHERE table_schema = 'dispatch' AND table_name = '" + table
            + "' AND column_name = '" + column + "'");
    }

    private static Instant instant(Connection c, String sql, long id) throws SQLException {
        try (PreparedStatement st = c.prepareStatement(sql)) {
            st.setLong(1, id);
            try (ResultSet rs = st.executeQuery()) {
                assertThat(rs.next()).isTrue();
                OffsetDateTime value = rs.getObject(1, OffsetDateTime.class);
                return value == null ? null : value.toInstant();
            }
        }
    }

    /** The columns of one row, each as JDBC reads it, a whole number as a long. */
    private static List<Object> row(Connection c, String sql, long id) throws SQLException {
        try (PreparedStatement st = c.prepareStatement(sql)) {
            st.setLong(1, id);
            try (ResultSet rs = st.executeQuery()) {
                assertThat(rs.next()).isTrue();
                Object[] values = new Object[rs.getMetaData().getColumnCount()];
                for (int i = 0; i < values.length; i++) {
                    values[i] = rs.getObject(i + 1);
                }
                return Arrays.asList(values);
            }
        }
    }

    private static long id(Connection c, String sql) throws SQLException {
        try (Statement s = c.createStatement(); ResultSet rs = s.executeQuery(sql)) {
            rs.next();
            return rs.getLong(1);
        }
    }

    private static String scalar(Connection c, String sql) throws SQLException {
        try (Statement s = c.createStatement(); ResultSet rs = s.executeQuery(sql)) {
            rs.next();
            return rs.getString(1);
        }
    }

    private static int count(Connection c, String sql) throws SQLException {
        try (Statement s = c.createStatement()) {
            return s.executeUpdate(sql);
        }
    }

    private static void exec(Connection c, String sql) throws SQLException {
        try (Statement s = c.createStatement()) {
            s.execute(sql);
        }
    }

    private static OffsetDateTime at(String instant) {
        return OffsetDateTime.ofInstant(Instant.parse(instant), ZoneOffset.UTC);
    }
}
