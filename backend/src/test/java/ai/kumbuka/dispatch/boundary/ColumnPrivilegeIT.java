/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.boundary;

import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import org.eclipse.microprofile.config.ConfigProvider;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Which columns of each relation of its own schema the runtime role may
 * UPDATE, column by column, read from {@code has_column_privilege} and from
 * nothing else.
 *
 * <p>The table privileges -- exactly the enumerated set on every relation of
 * the schema, nothing on the migration history, grants rather than ownership,
 * USAGE and no CREATE on the schema -- are measured by the conformance kit
 * ({@code ServiceRolePrivilegeProbe}, {@code ServiceRoleConformanceProbe},
 * {@code MigratorAttributeProbe}) against the probe fixture's
 * {@code database.grants}. The kit holds no column grants: which columns the
 * runtime role may change is this service's fact, and it is held here.
 *
 * <p>The expectation is written out, relation by relation, and deliberately
 * NOT derived from the running catalog: a probe that reads its expectation out
 * of the thing it is probing checks that two copies agree, never that either
 * is right. Every relation of the schema is read, so a column added by a later
 * migration with an UPDATE grant nobody wrote down is a failure here.
 *
 * <p>The schema and the role come from {@code quarkus.flyway.default-schema}
 * and {@code quarkus.datasource.username}, the two settings the application
 * itself runs on.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class ColumnPrivilegeIT {

    /**
     * The columns the runtime role may UPDATE, relation by relation, as V1 to
     * V7 grant them: the projections, the counters and the draft workspace.
     * A relation not named here takes no UPDATE on any column. V7 adds the
     * place of a choice in force in its enumeration, carried forward with the
     * value; its time of creation and its copies take none. V9 adds the due
     * date of a task, which an update of its draft changes. V10 adds the two
     * marks of activation of a version (REA-0026 D17). V15 adds the three
     * columns of the time types of the projection of values in force
     * (REA-0026 D27).
     */
    private static final Map<String, Set<String>> UPDATE_COLUMNS = Map.ofEntries(
        Map.entry("selector", Set.of("next_number")),
        Map.entry("definition_version", Set.of("state", "activated_at", "left_force_at")),
        Map.entry("instance", Set.of("next_sub", "definition_version_id", "state",
            "resolution")),
        Map.entry("task", Set.of("title", "activity_id", "concerns_task_id", "state",
            "hold_reason", "resolution", "not_before", "parked", "addressed_role", "due_date")),
        Map.entry("holding", Set.of("ended_by_act_id")),
        Map.entry("external_reference", Set.of("ended_by_act_id")),
        // V6 adds changed_at, the conflict token of a draft (D29).
        Map.entry("draft", Set.of("title", "activity_id", "concerns_task_id", "bound_task_id",
            "addressed_role", "changed_at")),
        Map.entry("draft_criterion", Set.of("identifier", "ordinal")),
        Map.entry("draft_free_fields", Set.of("document")),
        Map.entry("draft_text", Set.of("media_type", "body")),
        // V7 adds choice_ordinal, the place of the choice in force in its enumeration;
        // V15 the three columns of the time types (REA-0026 D27).
        Map.entry("instance_field_value", Set.of("field_value_id", "accepted_by_act_id",
            "boolean_value", "number_value", "date_value", "text_value", "choice_value_id",
            "choice_ordinal", "datetime_value", "time_value", "duration_value")));

    private static String schema() {
        return ConfigProvider.getConfig().getValue("quarkus.flyway.default-schema", String.class);
    }

    private static String role() {
        return ConfigProvider.getConfig().getValue("quarkus.datasource.username", String.class);
    }

    @Test
    void the_runtime_role_updates_exactly_the_enumerated_columns() throws SQLException {
        try (Connection c = admin()) {
            assertThat(updateColumnDefects(c))
                .as("UPDATE on exactly the columns V1 to V7 name: a projection, a counter, "
                    + "the draft workspace, since V6 the token of a draft, and since V7 the "
                    + "place of a choice in force, since V15 the time columns of the "
                    + "projection")
                .isEmpty();
        }
    }

    /**
     * A column-level UPDATE missing, or one too many. Without this direction a
     * migration that forgot the grant of a new column -- the token of a draft
     * -- would pass the probe of the whole tables and fail on the first update
     * of a draft.
     */
    @Test
    void the_probe_reports_an_update_column_that_is_missing_or_held_too_many() throws SQLException {
        String draft = schema() + ".draft";
        try (Connection c = admin()) {
            try {
                exec(c, "REVOKE UPDATE (changed_at) ON " + draft + " FROM " + role());
                exec(c, "GRANT UPDATE (task_id) ON " + draft + " TO " + role());

                assertThat(updateColumnDefects(c))
                    .as("RED STATE, observed: the token of a draft without its grant, and a "
                        + "column the role must not change with one, are each reported")
                    .anySatisfy(defect -> assertThat(defect).contains("draft.changed_at")
                        .contains("lacks"))
                    .anySatisfy(defect -> assertThat(defect).contains("draft.task_id")
                        .contains("holds"));
            } finally {
                exec(c, "REVOKE UPDATE (task_id) ON " + draft + " FROM " + role());
                exec(c, "GRANT UPDATE (changed_at) ON " + draft + " TO " + role());
            }

            assertThat(updateColumnDefects(c)).as("and restored").isEmpty();
        }
    }

    /**
     * Every column of every table of the schema whose UPDATE privilege for the
     * runtime role differs from {@link #UPDATE_COLUMNS}, read from the catalog
     * with {@code has_column_privilege} over the administrator's connection.
     *
     * <p>This reads what the catalog grants; it makes no statement under the
     * runtime role, so it does not show that the role reaches what it is
     * granted.
     */
    private static List<String> updateColumnDefects(Connection c) throws SQLException {
        List<String> defects = new ArrayList<>();
        for (String relation : tablesOf(c)) {
            Set<String> permitted = UPDATE_COLUMNS.getOrDefault(relation, Set.of());
            for (String column : columnsOf(c, relation)) {
                boolean held = holdsOnColumn(c, relation, column);
                boolean expected = permitted.contains(column);
                if (held && !expected) {
                    defects.add(relation + "." + column + ": holds UPDATE and must not");
                } else if (!held && expected) {
                    defects.add(relation + "." + column + ": lacks UPDATE and must hold it");
                }
            }
        }
        return defects;
    }

    private static List<String> columnsOf(Connection c, String relation) throws SQLException {
        List<String> out = new ArrayList<>();
        try (var st = c.prepareStatement("""
                SELECT a.attname FROM pg_attribute a
                WHERE a.attrelid = (? || '.' || ?)::regclass AND a.attnum > 0
                  AND NOT a.attisdropped
                ORDER BY a.attnum
                """)) {
            st.setString(1, schema());
            st.setString(2, relation);
            try (ResultSet rs = st.executeQuery()) {
                while (rs.next()) {
                    out.add(rs.getString(1));
                }
            }
        }
        return out;
    }

    private static boolean holdsOnColumn(Connection c, String relation, String column)
            throws SQLException {
        try (var st = c.prepareStatement("SELECT has_column_privilege(?, ?, ?, 'UPDATE')")) {
            st.setString(1, role());
            st.setString(2, schema() + "." + relation);
            st.setString(3, column);
            try (ResultSet rs = st.executeQuery()) {
                rs.next();
                return rs.getBoolean(1);
            }
        }
    }

    /** The tables of the schema, the migration history among them. */
    private static List<String> tablesOf(Connection c) throws SQLException {
        List<String> out = new ArrayList<>();
        try (var st = c.prepareStatement("""
                SELECT cl.relname
                FROM pg_class cl
                JOIN pg_namespace n ON n.oid = cl.relnamespace
                WHERE n.nspname = ?
                  AND cl.relkind IN ('r','p')
                ORDER BY cl.relname
                """)) {
            st.setString(1, schema());
            try (ResultSet rs = st.executeQuery()) {
                while (rs.next()) {
                    out.add(rs.getString(1));
                }
            }
        }
        return out;
    }

    private static void exec(Connection c, String sql) throws SQLException {
        try (Statement s = c.createStatement()) {
            s.execute(sql);
        }
    }

    private static Connection admin() throws SQLException {
        return DriverManager.getConnection(config("test.db.url"),
            config("test.db.admin.username"), config("test.db.admin.password"));
    }

    private static String config(String key) {
        return ConfigProvider.getConfig().getValue(key, String.class);
    }
}
