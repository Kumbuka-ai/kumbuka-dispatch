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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * V9 of the store line on a database that stands in the state V1 to V8 left,
 * filled with the rows an image before V9 writes: a version with a control
 * field of every type of V3, an instance with a value of each, a sent task and
 * a draft, in two tenants.
 *
 * <p>Every expectation is written here, from the order of V9 and the design of the service:
 * the migration runs over those rows and leaves each valid and as it was (N-1);
 * the type {@code ref} joins the types of a control field and of a field value,
 * its value stands in {@code text_value} and a ref without one is refused; the
 * column {@code due_date} of a task is a date, nullable and without a default,
 * empty on every row the store held, with the index of the two filters and the
 * grant of UPDATE; a row the image before V9 inserts after it stands with no
 * due date; and under a bound tenant the due dates of another stay out of
 * sight. The status of a criterion is not widened by V9: {@code not_assessed}
 * is no part of this order. Each check holds its red state, observed on every
 * build.
 */
class StoreLineV9IT {

    private static final String MIGRATOR = "store_v9_migrator";
    private static final String MIGRATOR_PASSWORD = "test-only-store-v9-password";
    private static final String LINE = "classpath:db/store";
    private static final String SERVICE_ROLE = "kumbuka_dispatch";
    private static final String SERVICE_PASSWORD = "change-me-kumbuka-dispatch";
    private static final String CHECK_VIOLATION = "23514";
    private static final String INSUFFICIENT_PRIVILEGE = "42501";

    /** The tenant the migration callback binds, and a second one beside it. */
    private static final UUID TENANT = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID OTHER_TENANT =
        UUID.fromString("00000000-0000-0000-0000-00000000d902");
    private static final UUID SCOPE = UUID.fromString("00000000-0000-0000-0000-00000000d9a1");

    /** The five types of V3, in the order of their check. */
    private static final List<String> TYPES_OF_V3 = List.of("boolean", "number", "date", "text",
        "choice");

    private static MigrationHarness harness;
    private static String url;
    private static Planted planted;
    private static List<String> rowsBefore;

    /** What the fill before V9 planted, by its surrogates. */
    private record Planted(long version, long instance, long start, long draftTask) {
    }

    @BeforeAll
    static void standAtV8FillAndMigrate() throws SQLException {
        harness = MigrationHarness.start();
        harness.createMigrator(MIGRATOR, MIGRATOR_PASSWORD, "CREATEROLE NOSUPERUSER NOBYPASSRLS");
        url = harness.freshDatabase("store_line_v9", MIGRATOR);
        harness.migrateLineTo(url, MIGRATOR, MIGRATOR_PASSWORD, LINE, "8",
            new TenantMigrationCallback());
        try (Connection c = harness.adminConnection(url)) {
            assertThat(columnsOf(c)).as("the state before V9: no due date on a task")
                .doesNotContain("due_date");
            planted = fill(c, TENANT);
            fill(c, OTHER_TENANT);
            rowsBefore = rows(c);
        }
        // To V9 and no further: what is observed is V9 over the rows of V8;
        // V10 over the rows of V9 is StoreLineV10IT's.
        harness.migrateLineTo(url, MIGRATOR, MIGRATOR_PASSWORD, LINE, "9",
            new TenantMigrationCallback());
    }

    @AfterAll
    static void stop() {
        if (harness != null) {
            harness.close();
        }
    }

    // -----------------------------------------------------------------------
    // N-1: the rows of V8 and the image before V9
    // -----------------------------------------------------------------------

    @Test
    void v9_runs_over_the_rows_of_v8_and_leaves_each_as_it_was() throws SQLException {
        try (Connection c = harness.adminConnection(url)) {
            assertThat(scalar(c, "SELECT version FROM dispatch.flyway_schema_history "
                + "WHERE success ORDER BY installed_rank DESC LIMIT 1"))
                .as("the line stands at V9").isEqualTo("9");
            assertThat(rows(c)).as("every row of the field values, the fields and the tasks "
                + "as V8 left it").isEqualTo(rowsBefore);
            assertThat(scalar(c, "SELECT count(*) FROM dispatch.task WHERE due_date IS NOT NULL"))
                .as("and no task the store held carries a due date").isEqualTo("0");
            assertThat(scalar(c, "SELECT count(*) FROM pg_constraint WHERE conrelid IN "
                    + "('dispatch.control_field'::regclass, 'dispatch.field_value'::regclass, "
                    + "'dispatch.task'::regclass) AND contype = 'c' AND NOT convalidated"))
                .as("every check of the three tables is validated against every row")
                .isEqualTo("0");
        }
    }

    @Test
    void a_row_the_image_before_v9_inserts_stands_with_no_due_date() throws SQLException {
        try (Connection c = service()) {
            bind(c, TENANT);
            long task = id(c, "INSERT INTO dispatch.task (tenant_id, scope_id, instance_id, sub) "
                + "SELECT tenant_id, scope_id, id, 9 FROM dispatch.instance WHERE id = "
                + planted.instance() + " RETURNING id");
            assertThat(scalar(c, "SELECT due_date IS NULL FROM dispatch.task WHERE id = " + task))
                .as("a task the image before V9 writes names no due date and carries none")
                .isEqualTo("t");
            id(c, "INSERT INTO dispatch.field_value (tenant_id, scope_id, act_id, "
                + "control_field_id, value_type, text_value) VALUES ('" + TENANT + "', '"
                + SCOPE + "', " + planted.start() + ", " + id(c, "INSERT INTO "
                + "dispatch.control_field (tenant_id, scope_id, definition_version_id, name, "
                + "type) VALUES ('" + TENANT + "', '" + SCOPE + "', " + planted.version()
                + ", 'later_text', 'text') RETURNING id") + ", 'text', 'as before') RETURNING id");
            c.rollback();
        }
    }

    // -----------------------------------------------------------------------
    // The type ref
    // -----------------------------------------------------------------------

    @Test
    void the_checks_of_a_type_take_ref_beside_every_type_of_v3_and_nothing_else()
            throws SQLException {
        try (Connection c = harness.adminConnection(url)) {
            for (String check : List.of("ck_control_field_type", "ck_field_value_value_type")) {
                String definition = definition(c, check);
                for (String type : TYPES_OF_V3) {
                    assertThat(definition).as("%s keeps %s", check, type)
                        .contains("'" + type + "'::text");
                }
                assertThat(definition).as("%s takes ref", check).contains("'ref'::text");
            }
        }
        try (Connection c = service()) {
            bind(c, TENANT);
            long ref = controlField(c, "a_ref", "ref");
            assertThat(ref).as("a field of the type ref").isPositive();
            assertThatThrownBy(() -> controlField(c, "a_reference", "reference"))
                .as("RED STATE, observed: a type the line does not name is refused by the same "
                    + "check, so the field above stands by its type")
                .isInstanceOfSatisfying(SQLException.class, refused -> {
                    assertThat(refused.getSQLState()).isEqualTo(CHECK_VIOLATION);
                    assertThat(refused.getMessage()).contains("ck_control_field_type");
                });
            c.rollback();
        }
    }

    @Test
    void a_ref_stands_in_text_value_and_a_ref_without_one_is_refused() throws SQLException {
        try (Connection c = harness.adminConnection(url)) {
            c.setAutoCommit(false);
            bind(c, TENANT);
            long ref = controlField(c, "released", "ref");
            exec(c, "SAVEPOINT taken");
            assertThat(insertRef(c, ref, "text_value", "'worklist://probe/item/12'"))
                .as("a ref in text_value").isPositive();
            exec(c, "ROLLBACK TO SAVEPOINT taken");

            assertThatThrownBy(() -> insertRef(c, ref, "number_value", "12"))
                .as("a ref whose set column is not text_value")
                .isInstanceOfSatisfying(SQLException.class, refused -> {
                    assertThat(refused.getSQLState()).isEqualTo(CHECK_VIOLATION);
                    assertThat(refused.getMessage()).contains("ck_field_value_typed_value");
                });
            exec(c, "ROLLBACK TO SAVEPOINT taken");

            exec(c, "ALTER TABLE dispatch.field_value DROP CONSTRAINT ck_field_value_typed_value");
            assertThat(insertRef(c, ref, "number_value", "12"))
                .as("RED STATE, observed: without the check the same row is taken, so the "
                    + "branch of ref is what refuses it").isPositive();
            c.rollback();
        }
    }

    // -----------------------------------------------------------------------
    // The due date
    // -----------------------------------------------------------------------

    @Test
    void the_due_date_is_a_date_nullable_without_a_default_with_the_index_of_the_filters()
            throws SQLException {
        try (Connection c = harness.adminConnection(url)) {
            assertThat(scalar(c, "SELECT data_type || ' ' || is_nullable || ' ' || "
                    + "coalesce(column_default, 'none') FROM information_schema.columns "
                    + "WHERE table_schema = 'dispatch' AND table_name = 'task' "
                    + "AND column_name = 'due_date'"))
                .isEqualTo("date YES none");
            assertThat(scalar(c, "SELECT indexdef FROM pg_indexes WHERE schemaname = 'dispatch' "
                    + "AND indexname = 'idx_task_listing_due_date'"))
                .as("the tenant, the scope, the selector, the due date, the address")
                .endsWith("(tenant_id, scope_id, selector_id, due_date, instance_number, sub)");
        }
    }

    @Test
    void the_service_role_reads_writes_and_changes_the_due_date_and_no_other_new_right()
            throws SQLException {
        try (Connection c = service()) {
            bind(c, TENANT);
            assertThat(count(c, "UPDATE dispatch.task SET due_date = DATE '2031-03-04' "
                + "WHERE id = " + planted.draftTask())).as("an update of the draft sets it")
                .isEqualTo(1);
            assertThat(count(c, "UPDATE dispatch.task SET due_date = NULL WHERE id = "
                + planted.draftTask())).as("and empties it").isEqualTo(1);
            c.rollback();
            bind(c, TENANT);
            assertThatThrownBy(() -> count(c, "UPDATE dispatch.task SET created_at = now() "
                    + "WHERE id = " + planted.draftTask()))
                .as("RED STATE, observed: a column of the same table without the grant is "
                    + "refused, so the update above stands by the grant of V9")
                .isInstanceOfSatisfying(SQLException.class, refused ->
                    assertThat(refused.getSQLState()).isEqualTo(INSUFFICIENT_PRIVILEGE));
            c.rollback();
        }
        try (Connection c = harness.adminConnection(url)) {
            for (String privilege : List.of("SELECT", "INSERT", "UPDATE")) {
                assertThat(scalar(c, "SELECT has_column_privilege('" + SERVICE_ROLE
                        + "', 'dispatch.task', 'due_date', '" + privilege + "')"))
                    .as("the service role holds %s on due_date", privilege).isEqualTo("t");
            }
        }
    }

    @Test
    void under_a_bound_tenant_the_due_dates_of_another_stay_out_of_sight() throws SQLException {
        String filter = "SELECT DISTINCT tenant_id::text FROM dispatch.task "
            + "WHERE due_date <= DATE '2031-03-04' AND state <> 'closed' ORDER BY 1";
        try (Connection c = harness.adminConnection(url)) {
            c.setAutoCommit(false);
            try {
                exec(c, "UPDATE dispatch.task SET due_date = DATE '2031-03-01' WHERE scope_id = '"
                    + SCOPE + "'");
                exec(c, "SET ROLE " + SERVICE_ROLE);
                bind(c, TENANT);
                assertThat(strings(c, filter))
                    .as("the service role, tenant bound, finds the due tasks of its tenant alone")
                    .containsExactly(TENANT.toString());
                exec(c, "RESET ROLE");
                exec(c, "SET ROLE " + MIGRATOR);
                assertThat(strings(c, filter)).as("the owner too, while the policy is forced")
                    .containsExactly(TENANT.toString());
                exec(c, "ALTER TABLE dispatch.task NO FORCE ROW LEVEL SECURITY");
                assertThat(strings(c, filter))
                    .as("RED STATE, observed: without FORCE the owner finds the other tenant's "
                        + "due tasks, so the checks above read the policy and not an empty table")
                    .containsExactly(TENANT.toString(), OTHER_TENANT.toString());
            } finally {
                c.rollback();
            }
        }
    }

    // -----------------------------------------------------------------------
    // What V9 does not widen
    // -----------------------------------------------------------------------

    @Test
    void the_status_of_a_criterion_stays_as_v1_wrote_it() throws SQLException {
        try (Connection c = harness.adminConnection(url)) {
            String definition = definition(c, "ck_delivery_criterion_status");
            assertThat(definition).as("met, not_met and not_applicable")
                .contains("'met'::text", "'not_met'::text", "'not_applicable'::text")
                .doesNotContain("not_assessed");
        }
    }

    // -----------------------------------------------------------------------

    /**
     * The rows an image before V9 writes, in one tenant: a selector with a
     * version, an enumeration and a field of every type of V3; an instance
     * started with a value of each; a sent task and a draft.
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
        long high = id(c, "INSERT INTO dispatch.enumeration_value (tenant_id, scope_id, "
            + "enumeration_id, value, ordinal) VALUES (" + at + ", " + levels + ", 'high', 1) "
            + "RETURNING id");
        long instance = id(c, "INSERT INTO dispatch.instance (tenant_id, scope_id, selector_id, "
            + "number, definition_version_id, title) VALUES (" + at + ", " + selector + ", 1, "
            + version + ", 'an instance') RETURNING id");
        long start = id(c, "INSERT INTO dispatch.act (tenant_id, scope_id, instance_id, "
            + "sequence, kind, actor_subject, at, to_state) VALUES (" + at + ", " + instance
            + ", 1, 'start', 'probe-subject', now(), 'running') RETURNING id");
        for (String type : TYPES_OF_V3) {
            boolean choice = "choice".equals(type);
            long field = id(c, "INSERT INTO dispatch.control_field (tenant_id, scope_id, "
                + "definition_version_id, name, type, enumeration_id) VALUES (" + at + ", "
                + version + ", '" + type + "_field', '" + type + "', "
                + (choice ? String.valueOf(levels) : "NULL") + ") RETURNING id");
            String column = switch (type) {
                case "boolean" -> "boolean_value";
                case "number" -> "number_value";
                case "date" -> "date_value";
                case "text" -> "text_value";
                default -> "choice_value_id";
            };
            String value = switch (type) {
                case "boolean" -> "true";
                case "number" -> "3";
                case "date" -> "DATE '2031-03-04'";
                case "text" -> "'a text'";
                default -> String.valueOf(high);
            };
            id(c, "INSERT INTO dispatch.field_value (tenant_id, scope_id, act_id, "
                + "control_field_id, value_type, enumeration_id, " + column + ") VALUES (" + at
                + ", " + start + ", " + field + ", '" + type + "', "
                + (choice ? String.valueOf(levels) : "NULL") + ", " + value + ") RETURNING id");
        }
        id(c, "INSERT INTO dispatch.task (tenant_id, scope_id, instance_id, sub, "
            + "state, selector_id, instance_number) VALUES (" + at + ", " + instance + ", 1, "
            + "'open', " + selector + ", 1) RETURNING id");
        long draftTask = id(c, "INSERT INTO dispatch.task (tenant_id, scope_id, instance_id, "
            + "sub, selector_id, instance_number) VALUES (" + at + ", " + instance + ", 2, "
            + selector + ", 1) RETURNING id");
        return new Planted(version, instance, start, draftTask);
    }

    /** Every row of the tables V9 touches, one line per row, in a fixed order. */
    private static List<String> rows(Connection c) throws SQLException {
        List<String> rows = new ArrayList<>();
        rows.addAll(strings(c, "SELECT concat_ws(' ', id, tenant_id, type, enumeration_id) "
            + "FROM dispatch.control_field ORDER BY id"));
        rows.addAll(strings(c, "SELECT concat_ws(' ', id, tenant_id, value_type, boolean_value, "
            + "number_value, date_value, text_value, choice_value_id) FROM dispatch.field_value "
            + "ORDER BY id"));
        rows.addAll(strings(c, "SELECT concat_ws(' ', id, tenant_id, state, sub, selector_id, "
            + "instance_number, created_at) FROM dispatch.task ORDER BY id"));
        return rows;
    }

    private static long controlField(Connection c, String name, String type) throws SQLException {
        return id(c, "INSERT INTO dispatch.control_field (tenant_id, scope_id, "
            + "definition_version_id, name, type) VALUES ('" + TENANT + "', '" + SCOPE + "', "
            + planted.version() + ", '" + name + "', '" + type + "') RETURNING id");
    }

    private static long insertRef(Connection c, long field, String column, String value)
            throws SQLException {
        return id(c, "INSERT INTO dispatch.field_value (tenant_id, scope_id, act_id, "
            + "control_field_id, value_type, " + column + ") VALUES ('" + TENANT + "', '" + SCOPE
            + "', " + planted.start() + ", " + field + ", 'ref', " + value + ") RETURNING id");
    }

    /** The definition of a check as the catalogue of the migrated store holds it. */
    private static String definition(Connection c, String check) throws SQLException {
        return scalar(c, "SELECT pg_get_constraintdef(oid) FROM pg_constraint WHERE conname = '"
            + check + "' AND connamespace = 'dispatch'::regnamespace");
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

    private static List<String> columnsOf(Connection c) throws SQLException {
        return strings(c, "SELECT column_name FROM information_schema.columns WHERE "
            + "table_schema = 'dispatch' AND table_name = 'task' ORDER BY ordinal_position");
    }

    private static List<String> strings(Connection c, String sql) throws SQLException {
        List<String> out = new ArrayList<>();
        try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            while (rs.next()) {
                out.add(rs.getString(1));
            }
        }
        return out;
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
}
