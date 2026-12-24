/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.tenancy;

import ai.kumbuka.dispatch.domain.CommunityControlFieldTypeCheck;
import ai.kumbuka.dispatch.domain.DefinitionRefusal;
import ai.kumbuka.dispatch.domain.DefinitionService;
import ai.kumbuka.dispatch.domain.DefinitionView;
import ai.kumbuka.dispatch.domain.FieldRefusal;
import org.assertj.core.api.ThrowingConsumer;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * V15 of the store line on a database that stands in the state V1 to V14
 * left, filled with a stock that holds, in each of the six tables V15
 * changes, every type that table takes at V14, and on an empty one
 * (REA-0026 S7, D27, D31, annex A6; DEC-0060/C1, C7): the store holds
 * values of the time types {@code datetime}, {@code time} and
 * {@code duration} in the new, nullable columns {@code datetime_value}
 * ({@code TIMESTAMPTZ}), {@code time_value} ({@code TIME(3)}) and
 * {@code duration_value} ({@code BIGINT}, whole milliseconds) of
 * {@code field_value}, {@code field_list_element},
 * {@code instance_field_value} and {@code instance_field_member}, bounds them
 * to the millisecond, the years 1 to 9999 in UTC, a time of day up to
 * 23:59:59.999 and a length that is not negative, and finds them by six
 * indexes of their own. Since step S8 the community type check admits them
 * at {@code define} (R8).
 *
 * <p>Every expectation is written here, from the order and REA-0026, never
 * read from the migration: the types of each check as the literal lists of
 * V14 with the three time types last, the columns, names and keys of the
 * checks and indexes as literals, the bounds as instants with an explicit
 * offset. The behaviour probes run under the runtime role
 * {@code kumbuka_dispatch}, bound to the tenant, in a transaction they roll
 * back; the migration runs as a migrator {@code NOSUPERUSER NOBYPASSRLS};
 * the admin writes the rows of V14, reads the stock, and runs the counter-run
 * of the bounds without their checks in a transaction it rolls back.
 *
 * <p>R4 is an observation, not a rule: what the store does with a fraction
 * finer than a millisecond handed to it directly is held here as it was seen
 * on PostgreSQL 16, column by column, so that a change of it is seen.
 */
class StoreLineV15IT {

    private static final String MIGRATOR = "store_v15_migrator";
    private static final String MIGRATOR_PASSWORD = "test-only-store-v15-password";
    private static final String LINE = "classpath:db/store";
    private static final String SERVICE_ROLE = "kumbuka_dispatch";
    private static final String SERVICE_PASSWORD = "change-me-kumbuka-dispatch";
    private static final String CHECK_VIOLATION = "23514";
    private static final String INVALID_TEXT = "22P02";
    private static final UUID TENANT = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID OTHER_TENANT =
        UUID.fromString("00000000-0000-0000-0000-00000000df02");
    private static final UUID SCOPE = UUID.fromString("00000000-0000-0000-0000-00000000df15");

    /** The three time types, each with its column. */
    private static final Map<String, String> TIME_TYPES = new LinkedHashMap<>();

    static {
        TIME_TYPES.put("datetime", "datetime_value");
        TIME_TYPES.put("time", "time_value");
        TIME_TYPES.put("duration", "duration_value");
    }

    /** The six tables V15 changes. */
    private static final List<String> TABLES = List.of("control_field", "field_value",
        "field_list", "field_list_element", "instance_field_value", "instance_field_member");

    /** The four tables that carry the typed values. */
    private static final List<String> VALUE_TABLES = List.of("field_value",
        "field_list_element", "instance_field_value", "instance_field_member");

    /** The three tables whose rows carry exactly one typed value of their type. */
    private static final List<String> ONE_VALUE_TABLES = List.of("field_value",
        "field_list_element", "instance_field_member");

    /** The types of a control field, a list and an element at V14, in the order of the checks. */
    private static final List<String> TYPES_WITH_RECORD = List.of("boolean", "number", "date",
        "text", "choice", "ref", "secret_ref", "record", "versioned_ref");

    /** The types of a field value at V14, in the order of its check. */
    private static final List<String> FIELD_VALUE_TYPES = List.of("boolean", "number", "date",
        "text", "choice", "ref", "secret_ref", "versioned_ref");

    /** The types of a member at V14, in the order of its check: no versioned_ref. */
    private static final List<String> MEMBER_TYPES = List.of("boolean", "number", "date",
        "text", "choice", "ref", "secret_ref");

    /** The type checks V15 widens: table, then name, then the types of V14. */
    private static final Map<String, List<String>> TYPE_CHECKS = new LinkedHashMap<>();

    static {
        TYPE_CHECKS.put("control_field ck_control_field_type", TYPES_WITH_RECORD);
        TYPE_CHECKS.put("field_value ck_field_value_value_type", FIELD_VALUE_TYPES);
        TYPE_CHECKS.put("field_list ck_field_list_value_type", TYPES_WITH_RECORD);
        TYPE_CHECKS.put("field_list_element ck_field_list_element_value_type",
            TYPES_WITH_RECORD);
        TYPE_CHECKS.put("instance_field_member ck_instance_field_member_value_type",
            MEMBER_TYPES);
    }

    /** The column of each type a typed value check maps at V14, in its order. */
    private static final Map<String, String> TYPED_COLUMNS_OF_V14 = new LinkedHashMap<>();

    static {
        TYPED_COLUMNS_OF_V14.put("boolean", "boolean_value");
        TYPED_COLUMNS_OF_V14.put("number", "number_value");
        TYPED_COLUMNS_OF_V14.put("date", "date_value");
        TYPED_COLUMNS_OF_V14.put("text", "text_value");
        TYPED_COLUMNS_OF_V14.put("choice", "choice_value_id");
        TYPED_COLUMNS_OF_V14.put("ref", "text_value");
        TYPED_COLUMNS_OF_V14.put("secret_ref", "text_value");
        TYPED_COLUMNS_OF_V14.put("versioned_ref", "text_value");
    }

    /** The columns an UPDATE of the runtime role may name on the projection, V4 and V7. */
    private static final List<String> PROJECTION_UPDATE_OF_V14 = List.of("field_value_id",
        "accepted_by_act_id", "boolean_value", "number_value", "date_value", "text_value",
        "choice_value_id", "choice_ordinal");

    /** A valid value of each time type, as SQL. */
    private static final Map<String, String> SOME_VALUE = Map.of(
        "datetime", "TIMESTAMPTZ '2026-12-24 00:00:00+00'",
        "time", "TIME '12:00:00'",
        "duration", "1");

    /** Renders a time column so that its text does not depend on the session. */
    private static final Map<String, String> RENDERED = Map.of(
        "datetime_value", "to_char(datetime_value AT TIME ZONE 'UTC', "
            + "'YYYY-MM-DD\"T\"HH24:MI:SS.MS\"Z\"')",
        "time_value", "time_value::text",
        "duration_value", "duration_value::text");

    private static MigrationHarness harness;
    private static String url;
    private static Planted planted;
    private static Map<String, List<String>> columnsOfV14;
    private static Map<String, List<String>> rowsBefore;
    private static Map<String, List<String>> typesOfV14;
    private static int counter;

    /**
     * What the fill planted: the selector and the version; the instance whose
     * rows were written at V14 and the instance the probes write on, each
     * with its start act; the enumeration level with its value high.
     */
    private record Planted(long selector, long version, long stockInstance, long stockAct,
                           long probeInstance, long probeAct, long levels, long high) {
    }

    @BeforeAll
    static void standAtV14FillAndMigrate() throws SQLException {
        harness = MigrationHarness.start();
        harness.createMigrator(MIGRATOR, MIGRATOR_PASSWORD, "CREATEROLE NOSUPERUSER NOBYPASSRLS");
        url = harness.freshDatabase("store_line_v15", MIGRATOR);
        harness.migrateLineTo(url, MIGRATOR, MIGRATOR_PASSWORD, LINE, "14",
            new TenantMigrationCallback());
        try (Connection c = harness.adminConnection(url)) {
            planted = fill(c);
            columnsOfV14 = new TreeMap<>();
            rowsBefore = new TreeMap<>();
            typesOfV14 = typesOfV14(c);
            for (String table : TABLES) {
                columnsOfV14.put(table, strings(c, "SELECT column_name FROM "
                    + "information_schema.columns WHERE table_schema = 'dispatch' AND "
                    + "table_name = '" + table + "' ORDER BY ordinal_position"));
                rowsBefore.put(table, rowsOfV14(c, table));
            }
        }
        // The whole line, which ends on V15 here; the state after V15 is what
        // this class holds.
        harness.migrateLine(url, MIGRATOR, MIGRATOR_PASSWORD, LINE, new TenantMigrationCallback());
    }

    @AfterAll
    static void stop() {
        if (harness != null) {
            harness.close();
        }
    }

    // -----------------------------------------------------------------------
    // R1: every table with a type takes each time type, with its value
    // -----------------------------------------------------------------------

    /** R1: a control field and a list of each time type are taken. */
    @Test
    void a_control_field_and_a_list_of_each_time_type_are_taken() throws SQLException {
        try (Connection c = service()) {
            for (String type : TIME_TYPES.keySet()) {
                long field = declare(c, type, true, null);
                long list = list(c, field, type);
                assertThat(scalar(c, "SELECT f.type || ' ' || l.value_type FROM "
                        + "dispatch.control_field f JOIN dispatch.field_list l ON l.id = " + list
                        + " WHERE f.id = " + field))
                    .as("a field and a list of the type %s", type).isEqualTo(type + " " + type);
            }
            c.rollback();
        }
    }

    /**
     * R1: a field value, an element and a member of each time type with
     * exactly its value are taken and read back with that value; a datetime
     * given with another offset is the same instant.
     */
    @Test
    void each_table_with_a_type_takes_each_time_type_with_its_value() throws SQLException {
        Map<String, String> given = Map.of(
            "datetime", "TIMESTAMPTZ '2026-12-24 12:36:14.123+01'",
            "time", "TIME '13:45:30.125'",
            "duration", "5400000");
        Map<String, String> read = Map.of(
            "datetime", "2026-12-24T11:36:14.123Z",
            "time", "13:45:30.125",
            "duration", "5400000");
        try (Connection c = service()) {
            for (String table : ONE_VALUE_TABLES) {
                for (Map.Entry<String, String> type : TIME_TYPES.entrySet()) {
                    long id = insert(c, table, type.getKey(),
                        Map.of(type.getValue(), given.get(type.getKey())));
                    assertThat(rendered(c, table, type.getValue(), id))
                        .as("%s of the type %s", table, type.getKey())
                        .isEqualTo(read.get(type.getKey()));
                    assertThat(scalar(c, "SELECT value_type || ' ' || num_nonnulls(boolean_value, "
                            + "number_value, date_value, text_value, choice_value_id) FROM "
                            + "dispatch." + table + " WHERE id = " + id))
                        .as("its type, and no column of V14 set").isEqualTo(type.getKey() + " 0");
                }
            }
            c.rollback();
        }
    }

    /**
     * R1: the projection takes each time column by an INSERT of the runtime
     * role and by its UPDATE, and reads back the value written last.
     */
    @Test
    void the_projection_takes_each_time_column_by_insert_and_by_update() throws SQLException {
        Map<String, String> inserted = Map.of(
            "datetime_value", "TIMESTAMPTZ '2026-12-24 11:36:14.123+00'",
            "time_value", "TIME '13:45:30.125'",
            "duration_value", "5400000");
        Map<String, String> updated = Map.of(
            "datetime_value", "TIMESTAMPTZ '2027-01-02 03:04:05.006+00'",
            "time_value", "TIME '06:07:08.009'",
            "duration_value", "1");
        Map<String, List<String>> read = Map.of(
            "datetime_value", List.of("2026-12-24T11:36:14.123Z", "2027-01-02T03:04:05.006Z"),
            "time_value", List.of("13:45:30.125", "06:07:08.009"),
            "duration_value", List.of("5400000", "1"));
        try (Connection c = service()) {
            for (Map.Entry<String, String> type : TIME_TYPES.entrySet()) {
                String column = type.getValue();
                long id = insert(c, "instance_field_value", type.getKey(),
                    Map.of(column, inserted.get(column)));
                assertThat(rendered(c, "instance_field_value", column, id))
                    .as("%s by INSERT", column).isEqualTo(read.get(column).get(0));
                assertThat(update(c, "UPDATE dispatch.instance_field_value SET " + column + " = "
                    + updated.get(column) + " WHERE id = " + id)).as("one row updated")
                    .isEqualTo(1);
                assertThat(rendered(c, "instance_field_value", column, id))
                    .as("%s by UPDATE", column).isEqualTo(read.get(column).get(1));
            }
            c.rollback();
        }
    }

    // -----------------------------------------------------------------------
    // R2: one value, in the column of its type
    // -----------------------------------------------------------------------

    /**
     * R2: on each table with a check of one value a row of a time type with
     * two typed values is refused, and so is a time type with its value in
     * the column of another type.
     */
    @Test
    void two_values_or_a_value_in_the_column_of_another_type_are_refused() throws SQLException {
        List<String> columns = new ArrayList<>(TIME_TYPES.values());
        try (Connection c = service()) {
            for (String table : ONE_VALUE_TABLES) {
                int i = 0;
                for (Map.Entry<String, String> type : TIME_TYPES.entrySet()) {
                    String other = columns.get((i + 1) % columns.size());
                    String otherType = new ArrayList<>(TIME_TYPES.keySet())
                        .get((i + 1) % columns.size());
                    Map<String, String> two = new LinkedHashMap<>();
                    two.put(type.getValue(), SOME_VALUE.get(type.getKey()));
                    two.put(other, SOME_VALUE.get(otherType));
                    assertRefused(c, () -> insert(c, table, type.getKey(), two),
                        "ck_" + table + "_one_value");
                    assertRefused(c, () -> insert(c, table, type.getKey(),
                            Map.of("number_value", "1", type.getValue(),
                                SOME_VALUE.get(type.getKey()))),
                        "ck_" + table + "_one_value");
                    assertRefused(c, () -> insert(c, table, type.getKey(),
                            Map.of(other, SOME_VALUE.get(otherType))),
                        "ck_" + table + "_typed_value");
                    i++;
                }
            }
            c.rollback();
        }
    }

    /**
     * R2: an element of kind record, and an element of kind list of a member
     * of a time type, carries no value; with a time value it is refused.
     */
    @Test
    void an_element_of_kind_record_or_list_with_a_time_value_is_refused() throws SQLException {
        try (Connection c = service()) {
            long issue = declare(c, "record", false, null);
            long list = list(c, issue, "record");
            long issueNode = element(c, list, issue, 0, null, null, "record", "record", Map.of());
            int ordinal = 0;
            for (Map.Entry<String, String> type : TIME_TYPES.entrySet()) {
                ordinal++;
                int at = ordinal;
                long member = declare(c, type.getKey(), true, issue);
                assertRefused(c, () -> element(c, list, issue, at, issueNode, member, "list",
                        type.getKey(), Map.of(type.getValue(), SOME_VALUE.get(type.getKey()))),
                    "ck_field_list_element_one_value");
                assertRefused(c, () -> element(c, list, issue, at, null, null, "record",
                        "record", Map.of(type.getValue(), SOME_VALUE.get(type.getKey()))),
                    "ck_field_list_element_one_value");
                assertThat(element(c, list, issue, at, issueNode, member, "list",
                        type.getKey(), Map.of()))
                    .as("RED STATE, observed: the same list element of %s without a value is "
                        + "taken", type.getKey()).isPositive();
            }
            c.rollback();
        }
    }

    // -----------------------------------------------------------------------
    // R3: the bounds
    // -----------------------------------------------------------------------

    /** The values each bound refuses, by column, with the name of the check after the table. */
    private static final List<String[]> REFUSED = List.of(
        new String[] {"datetime_value",
            "TIMESTAMPTZ '0001-01-01 00:00:00+00' - INTERVAL '1 millisecond'",
            "datetime_value_range"},
        new String[] {"datetime_value",
            "TIMESTAMPTZ '9999-12-31 23:59:59.999+00' + INTERVAL '1 millisecond'",
            "datetime_value_range"},
        new String[] {"datetime_value", "TIMESTAMPTZ 'infinity'", "datetime_value_range"},
        new String[] {"datetime_value", "TIMESTAMPTZ '-infinity'", "datetime_value_range"},
        new String[] {"time_value", "TIME '24:00:00'", "time_value_range"},
        new String[] {"duration_value", "-1", "duration_value_range"});

    /** The values at the edges each bound takes, by column, with the value read back. */
    private static final List<String[]> TAKEN = List.of(
        new String[] {"datetime_value", "TIMESTAMPTZ '0001-01-01 00:00:00+00'",
            "0001-01-01T00:00:00.000Z"},
        new String[] {"datetime_value", "TIMESTAMPTZ '9999-12-31 23:59:59.999+00'",
            "9999-12-31T23:59:59.999Z"},
        new String[] {"time_value", "TIME '00:00:00'", "00:00:00"},
        new String[] {"time_value", "TIME '23:59:59.999'", "23:59:59.999"},
        new String[] {"duration_value", "0", "0"},
        new String[] {"duration_value", "9223372036854775807", "9223372036854775807"});

    /**
     * R3: on each of the four tables a datetime before the year 1 and one
     * from the year 10000 (UTC), infinity and -infinity, the time 24:00:00 and
     * a negative duration are refused, each naming its check.
     */
    @Test
    void each_table_refuses_a_value_out_of_its_bounds_by_the_name_of_the_check()
            throws SQLException {
        try (Connection c = service()) {
            for (String table : VALUE_TABLES) {
                for (String[] refused : REFUSED) {
                    assertRefused(c, () -> insert(c, table, typeOf(refused[0]),
                        Map.of(refused[0], refused[1])), "ck_" + table + "_" + refused[2]);
                }
            }
            c.rollback();
        }
    }

    /** R3: on each of the four tables the values at the edges are taken as they were given. */
    @Test
    void each_table_takes_the_values_at_the_edges_of_its_bounds() throws SQLException {
        try (Connection c = service()) {
            for (String table : VALUE_TABLES) {
                for (String[] taken : TAKEN) {
                    long id = insert(c, table, typeOf(taken[0]), Map.of(taken[0], taken[1]));
                    assertThat(rendered(c, table, taken[0], id))
                        .as("%s takes %s", table, taken[1]).isEqualTo(taken[2]);
                }
            }
            c.rollback();
        }
    }

    /**
     * R3, the counter-run: without its bound checks, which the admin drops
     * in a transaction it rolls back, each table takes every value they
     * refuse. The refusals above come from the bounds and from nothing else.
     */
    @Test
    void without_the_bound_checks_each_value_out_of_bounds_is_taken() throws SQLException {
        try (Connection c = harness.adminConnection(url)) {
            c.setAutoCommit(false);
            try {
                bind(c, TENANT);
                for (String table : VALUE_TABLES) {
                    for (String suffix : List.of("datetime_value_precision",
                            "datetime_value_range", "time_value_range", "duration_value_range")) {
                        exec(c, "ALTER TABLE dispatch." + table + " DROP CONSTRAINT ck_" + table
                            + "_" + suffix);
                    }
                    for (String[] refused : REFUSED) {
                        assertThat(insert(c, table, typeOf(refused[0]),
                                Map.of(refused[0], refused[1])))
                            .as("RED STATE, observed: %s without its bounds takes %s", table,
                                refused[1]).isPositive();
                    }
                }
            } finally {
                c.rollback();
            }
        }
    }

    // -----------------------------------------------------------------------
    // R4: a fraction finer than a millisecond, observed
    // -----------------------------------------------------------------------

    /**
     * R4, observed: a datetime with a fraction finer than a millisecond is
     * refused by the check of its precision; a TIME(3) rounds a finer
     * fraction to the nearest millisecond, so that 23:59:59.9996 becomes
     * 24:00:00 and is refused by the check of its range; a duration given as
     * a decimal number is rounded to a whole millisecond by the assignment to
     * BIGINT, and given as a text with a fraction is refused by the input of
     * BIGINT.
     */
    @Test
    void a_fraction_finer_than_a_millisecond_is_refused_or_rounded_by_column() throws SQLException {
        try (Connection c = service()) {
            for (String table : VALUE_TABLES) {
                assertRefused(c, () -> insert(c, table, "datetime",
                        Map.of("datetime_value", "TIMESTAMPTZ '2026-12-24 11:36:14.1234+00'")),
                    "ck_" + table + "_datetime_value_precision");
                assertThat(rendered(c, table, "time_value", insert(c, table, "time",
                        Map.of("time_value", "TIME '12:00:00.0004'"))))
                    .as("%s rounds 12:00:00.0004 down", table).isEqualTo("12:00:00");
                assertThat(rendered(c, table, "time_value", insert(c, table, "time",
                        Map.of("time_value", "TIME '12:00:00.0006'"))))
                    .as("%s rounds 12:00:00.0006 up", table).isEqualTo("12:00:00.001");
                assertRefused(c, () -> insert(c, table, "time",
                        Map.of("time_value", "TIME '23:59:59.9996'")),
                    "ck_" + table + "_time_value_range");
                assertThat(rendered(c, table, "duration_value", insert(c, table, "duration",
                        Map.of("duration_value", "1.4"))))
                    .as("%s rounds the number 1.4 down", table).isEqualTo("1");
                assertThat(rendered(c, table, "duration_value", insert(c, table, "duration",
                        Map.of("duration_value", "1.6"))))
                    .as("%s rounds the number 1.6 up", table).isEqualTo("2");
                exec(c, "SAVEPOINT before");
                assertThatThrownBy(() -> insert(c, table, "duration",
                        Map.of("duration_value", "'1.4'")))
                    .as("%s refuses the text 1.4 by the input of BIGINT", table)
                    .satisfies(thrown -> assertThat(((SQLException) thrown).getSQLState())
                        .isEqualTo(INVALID_TEXT));
                exec(c, "ROLLBACK TO SAVEPOINT before");
            }
            c.rollback();
        }
    }

    // -----------------------------------------------------------------------
    // R5: the rows of V14 stand, and the line runs on an empty database
    // -----------------------------------------------------------------------

    /**
     * R5: the rows written at V14 in the six tables, which hold in each table
     * every type it takes at V14 (the probe below), stand after V15 in their columns of V14 as they were, and every check
     * and key of the six tables is validated against every row.
     */
    @Test
    void the_rows_of_v14_stand_unchanged_and_satisfy_the_widened_checks() throws SQLException {
        try (Connection c = harness.adminConnection(url)) {
            for (String table : TABLES) {
                assertThat(rowsOfV14(c, table)).as("the rows of %s in their columns of V14", table)
                    .isEqualTo(rowsBefore.get(table)).isNotEmpty();
            }
            assertThat(scalar(c, "SELECT count(*) FROM pg_constraint WHERE conrelid IN ("
                    + regclasses() + ") AND contype IN ('c', 'f') AND NOT convalidated"))
                .as("every check and key of the six tables is validated against every row")
                .isEqualTo("0");
            assertThat(scalar(c, "SELECT count(*) FROM dispatch.flyway_schema_history WHERE "
                + "NOT success")).as("no migration of the line failed").isEqualTo("0");
        }
    }

    /**
     * R5: the stock written at V14, read at V14 before V15 ran, holds in
     * each of the six tables every type that table takes at V14: a control
     * field, a list and an element every type of their checks, record
     * included; a field value every type of its check; the projection the
     * same types, read through the field value it names, since it carries no
     * type of its own; a member every type of its check, which has no
     * versioned_ref.
     */
    @Test
    void the_stock_of_v14_holds_every_type_each_table_takes_at_v14() {
        List<String> withRecord = List.of("boolean", "number", "date", "text", "choice", "ref",
            "secret_ref", "record", "versioned_ref");
        List<String> ofAFieldValue = List.of("boolean", "number", "date", "text", "choice",
            "ref", "secret_ref", "versioned_ref");
        List<String> ofAMember = List.of("boolean", "number", "date", "text", "choice", "ref",
            "secret_ref");
        Map<String, List<String>> expected = new TreeMap<>();
        expected.put("control_field", withRecord);
        expected.put("field_list", withRecord);
        expected.put("field_list_element", withRecord);
        expected.put("field_value", ofAFieldValue);
        expected.put("instance_field_value", ofAFieldValue);
        expected.put("instance_field_member", ofAMember);
        assertThat(typesOfV14.keySet()).as("the six tables").containsExactlyInAnyOrderElementsOf(
            expected.keySet());
        for (Map.Entry<String, List<String>> table : expected.entrySet()) {
            assertThat(typesOfV14.get(table.getKey()))
                .as("the types of the stock of V14 in %s", table.getKey())
                .containsExactlyInAnyOrderElementsOf(table.getValue());
        }
    }

    /** R5: V15 runs on an empty database and writes no row in the six tables. */
    @Test
    void v15_applies_to_an_empty_database() throws SQLException {
        String empty = harness.freshDatabase("store_line_v15_empty", MIGRATOR);
        harness.migrateLine(empty, MIGRATOR, MIGRATOR_PASSWORD, LINE,
            new TenantMigrationCallback());
        try (Connection c = harness.adminConnection(empty)) {
            assertThat(scalar(c, "SELECT string_agg(version, ',' ORDER BY installed_rank) FROM "
                    + "dispatch.flyway_schema_history WHERE success AND version IS NOT NULL"))
                .as("the fifteen migrations of the line, in their order")
                .isEqualTo("1,2,3,4,5,6,7,8,9,10,11,12,13,14,15");
            for (String table : TABLES) {
                assertThat(scalar(c, "SELECT count(*) FROM dispatch." + table))
                    .as("V15 writes no row in %s", table).isEqualTo("0");
            }
        }
    }

    // -----------------------------------------------------------------------
    // R6: the catalogue under the runtime role
    // -----------------------------------------------------------------------

    /** R6: the three columns on the four tables, with their types, nullable, without a default. */
    @Test
    void the_runtime_role_sees_the_three_columns_on_the_four_tables() throws SQLException {
        try (Connection c = harness.adminConnection(url)) {
            assertThat(scalar(c, "SELECT version FROM dispatch.flyway_schema_history "
                    + "WHERE success ORDER BY installed_rank DESC LIMIT 1"))
                .as("the line stands at V15").isEqualTo("15");
        }
        try (Connection c = service()) {
            assertThat(scalar(c, "SELECT current_user")).isEqualTo(SERVICE_ROLE);
            for (String table : VALUE_TABLES) {
                assertThat(strings(c, "SELECT column_name || ' ' || data_type || ' ' || "
                        + "coalesce(datetime_precision::text, '-') || ' ' || is_nullable || ' ' "
                        + "|| coalesce(column_default, '-') FROM information_schema.columns "
                        + "WHERE table_schema = 'dispatch' AND table_name = '" + table
                        + "' AND column_name IN ('datetime_value', 'time_value', "
                        + "'duration_value') ORDER BY column_name COLLATE \"C\""))
                    .as("the time columns of %s", table)
                    .containsExactly("datetime_value timestamp with time zone 6 YES -",
                        "duration_value bigint - YES -",
                        "time_value time without time zone 3 YES -");
            }
            assertThat(strings(c, "SELECT r.relname FROM pg_attribute a JOIN pg_class r "
                    + "ON r.oid = a.attrelid WHERE r.relnamespace = 'dispatch'::regnamespace "
                    + "AND r.relkind = 'r' AND NOT a.attisdropped AND a.attname IN "
                    + "('datetime_value', 'time_value', 'duration_value') "
                    + "GROUP BY r.relname ORDER BY r.relname COLLATE \"C\""))
                .as("and no other table carries them")
                .containsExactly("field_list_element", "field_value", "instance_field_member",
                    "instance_field_value");
            c.rollback();
        }
        try (Connection c = harness.adminConnection(url)) {
            for (String table : VALUE_TABLES) {
                assertThat(scalar(c, "SELECT count(*) FROM dispatch." + table + " WHERE "
                        + "num_nonnulls(datetime_value, time_value, duration_value) > 0"))
                    .as("no row of V14 in %s holds a time value", table).isEqualTo("0");
            }
        }
    }

    /**
     * R6: each widened type check names the types of V14 in their order and
     * the three time types last; each check of the typed value maps the
     * types of V14 to their columns and each time type to its own; each
     * check of one value counts the three columns.
     */
    @Test
    void the_runtime_role_sees_the_widened_checks() throws SQLException {
        try (Connection c = service()) {
            for (Map.Entry<String, List<String>> check : TYPE_CHECKS.entrySet()) {
                String[] at = check.getKey().split(" ");
                List<String> expected = new ArrayList<>(check.getValue());
                expected.addAll(TIME_TYPES.keySet());
                assertThat(literals(definition(c, at[0], at[1])))
                    .as("%s: the types of V14 in their order, then datetime, time, duration",
                        check.getKey())
                    .isEqualTo(expected);
            }
            for (String table : ONE_VALUE_TABLES) {
                Map<String, String> expected = new LinkedHashMap<>(TYPED_COLUMNS_OF_V14);
                if ("instance_field_member".equals(table)) {
                    expected.remove("versioned_ref");
                }
                expected.putAll(TIME_TYPES);
                assertThat(typedColumns(definition(c, table, "ck_" + table + "_typed_value")))
                    .as("ck_%s_typed_value: each type in its column", table)
                    .isEqualTo(expected);
                String oneValue = definition(c, table, "ck_" + table + "_one_value");
                assertThat(countedColumns(oneValue))
                    .as("ck_%s_one_value counts the columns of V14 and the three", table)
                    .containsExactly("boolean_value", "number_value", "date_value", "text_value",
                        "choice_value_id", "datetime_value", "time_value", "duration_value");
                if ("field_list_element".equals(table)) {
                    assertThat(oneValue).as("in the form of V11: one value for kind value alone")
                        .contains("node_kind = 'value'");
                }
            }
            c.rollback();
        }
    }

    /**
     * R6: the four bounds on each of the four tables, validated; the
     * projection carries no check of a type or of one value.
     */
    @Test
    void the_runtime_role_sees_the_bounds_on_the_four_tables() throws SQLException {
        try (Connection c = service()) {
            for (String table : VALUE_TABLES) {
                assertThat(strings(c, "SELECT conname || ' ' || contype::text || ' ' || "
                        + "convalidated FROM pg_constraint WHERE conrelid = 'dispatch." + table
                        + "'::regclass "
                        + "AND conname IN ('ck_" + table + "_datetime_value_precision', 'ck_"
                        + table + "_datetime_value_range', 'ck_" + table + "_time_value_range', "
                        + "'ck_" + table + "_duration_value_range') "
                        + "ORDER BY conname COLLATE \"C\""))
                    .as("the bounds of %s", table)
                    .containsExactly("ck_" + table + "_datetime_value_precision c true",
                        "ck_" + table + "_datetime_value_range c true",
                        "ck_" + table + "_duration_value_range c true",
                        "ck_" + table + "_time_value_range c true");
            }
            assertThat(strings(c, "SELECT conname FROM pg_constraint WHERE conrelid = "
                    + "'dispatch.instance_field_value'::regclass AND contype = 'c' "
                    + "ORDER BY conname COLLATE \"C\""))
                .as("the projection: the check of its text of V4 and the four bounds, no check "
                    + "of a type or of one value")
                .containsExactly("ck_instance_field_value_datetime_value_precision",
                    "ck_instance_field_value_datetime_value_range",
                    "ck_instance_field_value_duration_value_range",
                    "ck_instance_field_value_text_value",
                    "ck_instance_field_value_time_value_range");
            c.rollback();
        }
    }

    /** R6: the six indexes with their keys and predicates. */
    @Test
    void the_runtime_role_sees_the_six_indexes() throws SQLException {
        Map<String, String> expected = new LinkedHashMap<>();
        for (Map.Entry<String, String> type : TIME_TYPES.entrySet()) {
            expected.put("idx_instance_field_value_listing_" + type.getKey(),
                "instance_field_value plain tenant_id,scope_id,selector_id,field_name,"
                    + type.getValue() + ",instance_number -");
            expected.put("idx_instance_field_member_" + type.getKey(),
                "instance_field_member plain tenant_id,scope_id,selector_id,field_name,"
                    + type.getValue() + ",instance_number (value_type = '" + type.getKey()
                    + "'::text)");
        }
        try (Connection c = service()) {
            Map<String, String> held = new LinkedHashMap<>();
            for (String name : expected.keySet()) {
                held.put(name, scalarOrAbsent(c, "SELECT t.relname || ' ' || CASE WHEN "
                    + "x.indisunique THEN 'unique' ELSE 'plain' END || ' ' || "
                    + "(SELECT string_agg(coalesce("
                    + "a.attname, '<expression>'), ',' ORDER BY k.n) FROM unnest(x.indkey) WITH "
                    + "ORDINALITY AS k(attnum, n) LEFT JOIN pg_attribute a ON a.attrelid = "
                    + "x.indrelid AND a.attnum = k.attnum) || ' ' || coalesce(pg_get_expr("
                    + "x.indpred, x.indrelid), '-') FROM pg_index x JOIN pg_class i ON i.oid = "
                    + "x.indexrelid JOIN pg_class t ON t.oid = x.indrelid WHERE i.relname = '"
                    + name + "' AND i.relnamespace = 'dispatch'::regnamespace"));
            }
            assertThat(held).as("each index on tenant and scope first, the value itself, the "
                + "instance number last; the members partial on their type").isEqualTo(expected);
            c.rollback();
        }
    }

    /**
     * R6: the runtime role updates the three columns of the projection beside
     * those of V14, and no time column of another table; it inserts them on
     * all four.
     */
    @Test
    void the_runtime_role_holds_the_update_of_the_three_columns_of_the_projection()
            throws SQLException {
        List<String> expected = new ArrayList<>(PROJECTION_UPDATE_OF_V14);
        expected.addAll(TIME_TYPES.values());
        expected.sort(null);
        try (Connection c = service()) {
            assertThat(strings(c, "SELECT a.attname FROM pg_attribute a WHERE a.attrelid = "
                    + "'dispatch.instance_field_value'::regclass AND a.attnum > 0 AND NOT "
                    + "a.attisdropped AND has_column_privilege('dispatch.instance_field_value', "
                    + "a.attname, 'UPDATE') ORDER BY a.attname COLLATE \"C\""))
                .as("UPDATE on the columns of V4 and V7 and the three time columns")
                .isEqualTo(expected);
            for (String table : VALUE_TABLES) {
                for (String column : TIME_TYPES.values()) {
                    assertThat(scalar(c, "SELECT has_column_privilege('dispatch." + table + "', '"
                            + column + "', 'INSERT') || ' ' || has_column_privilege('dispatch."
                            + table + "', '" + column + "', 'UPDATE')"))
                        .as("%s.%s: INSERT, and UPDATE on the projection alone", table, column)
                        .isEqualTo("instance_field_value".equals(table) ? "true true"
                            : "true false");
                }
            }
            c.rollback();
        }
    }

    /**
     * R6: row level security stays enabled and forced on the six tables with
     * their policy, and a row with a time value is invisible to another
     * tenant.
     */
    @Test
    void row_level_security_holds_and_a_time_value_is_invisible_to_another_tenant()
            throws SQLException {
        try (Connection c = service()) {
            assertThat(strings(c, "SELECT relname || ' ' || relrowsecurity || ' ' || "
                    + "relforcerowsecurity FROM pg_class WHERE oid IN (" + regclasses()
                    + ") ORDER BY relname COLLATE \"C\""))
                .as("enabled and forced on the six tables")
                .containsExactly("control_field true true", "field_list true true",
                    "field_list_element true true", "field_value true true",
                    "instance_field_member true true", "instance_field_value true true");
            assertThat(strings(c, "SELECT tablename || ' ' || policyname FROM pg_policies WHERE "
                    + "schemaname = 'dispatch' AND tablename IN ('" + String.join("', '", TABLES)
                    + "') ORDER BY tablename COLLATE \"C\""))
                .as("each with its policy of the tenant")
                .containsExactly("control_field control_field_tenant_isolation",
                    "field_list field_list_tenant_isolation",
                    "field_list_element field_list_element_tenant_isolation",
                    "field_value field_value_tenant_isolation",
                    "instance_field_member instance_field_member_tenant_isolation",
                    "instance_field_value instance_field_value_tenant_isolation");
            for (String table : VALUE_TABLES) {
                for (Map.Entry<String, String> type : TIME_TYPES.entrySet()) {
                    long id = insert(c, table, type.getKey(),
                        Map.of(type.getValue(), SOME_VALUE.get(type.getKey())));
                    bind(c, OTHER_TENANT);
                    assertThat(scalar(c, "SELECT count(*) FROM dispatch." + table + " WHERE id = "
                        + id)).as("%s of %s for another tenant", table, type.getKey())
                        .isEqualTo("0");
                    bind(c, TENANT);
                    assertThat(scalar(c, "SELECT count(*) FROM dispatch." + table + " WHERE id = "
                        + id)).as("RED STATE, observed: and for its own").isEqualTo("1");
                }
            }
            c.rollback();
        }
    }

    // -----------------------------------------------------------------------
    // R7: the image before V15 writes its rows (N-1)
    // -----------------------------------------------------------------------

    /**
     * R7: an INSERT and an UPDATE in the form of the image before V15, which
     * names no time column, are still taken under the runtime role.
     */
    @Test
    void the_image_before_v15_still_inserts_and_updates_its_rows() throws SQLException {
        try (Connection c = service()) {
            String at = at();
            long field = declare(c, "number", false, null);
            long value = id(c, "INSERT INTO dispatch.field_value (tenant_id, scope_id, act_id, "
                + "control_field_id, value_type, enumeration_id, boolean_value, number_value, "
                + "date_value, text_value, choice_value_id) VALUES (" + at + ", "
                + planted.probeAct() + ", " + field + ", 'number', NULL, NULL, 42.5, NULL, NULL, "
                + "NULL) RETURNING id");
            long projection = id(c, "INSERT INTO dispatch.instance_field_value (tenant_id, "
                + "scope_id, instance_id, control_field_id, field_value_id, accepted_by_act_id, "
                + "boolean_value, number_value, date_value, text_value, choice_value_id, "
                + "selector_id, instance_number, field_name, choice_ordinal) VALUES (" + at + ", "
                + planted.probeInstance() + ", " + field + ", " + value + ", NULL, NULL, 42.5, "
                + "NULL, NULL, NULL, " + planted.selector() + ", 2, 'f" + counter
                + "', NULL) RETURNING id");
            assertThat(update(c, "UPDATE dispatch.instance_field_value SET field_value_id = "
                + value + ", accepted_by_act_id = NULL, boolean_value = NULL, number_value = 43, "
                + "date_value = NULL, text_value = NULL, choice_value_id = NULL, choice_ordinal = "
                + "NULL WHERE id = " + projection)).as("the update of the projection of V14")
                .isEqualTo(1);
            long many = declare(c, "text", true, null);
            long list = id(c, "INSERT INTO dispatch.field_list (tenant_id, scope_id, act_id, "
                + "control_field_id, value_type) VALUES (" + at + ", " + planted.probeAct() + ", "
                + many + ", 'text') RETURNING id");
            assertThat(id(c, "INSERT INTO dispatch.field_list_element (tenant_id, scope_id, "
                + "field_list_id, control_field_id, ordinal, value_type, text_value) VALUES ("
                + at + ", " + list + ", " + many + ", 0, 'text', 'a text') RETURNING id"))
                .as("an element in the form of V14").isPositive();
            assertThat(id(c, "INSERT INTO dispatch.instance_field_member (tenant_id, scope_id, "
                + "instance_id, control_field_id, field_list_id, ordinal, value_type, text_value, "
                + "selector_id, instance_number, field_name) VALUES (" + at + ", "
                + planted.probeInstance() + ", " + many + ", " + list + ", 0, 'text', 'a text', "
                + planted.selector() + ", 2, 'f" + counter + "') RETURNING id"))
                .as("a member in the form of V14").isPositive();
            assertThat(scalar(c, "SELECT number_value FROM dispatch.instance_field_value "
                    + "WHERE id = " + projection)).as("the projection updated")
                .isEqualTo("43");
            c.rollback();
        }
    }

    // -----------------------------------------------------------------------
    // R8: define admits the time types (step S8)
    // -----------------------------------------------------------------------

    /**
     * R8: the type check of the community build, which {@code define} asks
     * before it writes anything, admits a field of each time type, single and
     * marked many, since step S8 of REA-0026 (DEC-0060/C1), and still refuses
     * a type outside the catalogue as {@code CONTRACT_FIELD_MISTYPED}, by the
     * position of its entry. Until S8 this probe held the refusal of the
     * three types; it was rewritten to their admission with the step. That a
     * type outside the catalogue reaches the wire as {@code ARGUMENT_INVALID}
     * is held by {@code SchemaVersionIT}.
     */
    @Test
    void the_community_check_at_define_admits_each_time_type() {
        CommunityControlFieldTypeCheck check = new CommunityControlFieldTypeCheck();
        List<DefinitionView.SchemaField> schema = List.of(
            new DefinitionView.SchemaField("due_at", "datetime", null, false, null),
            new DefinitionView.SchemaField("opens", "time", null, false, null),
            new DefinitionView.SchemaField("effort", "duration", null, true, null),
            new DefinitionView.SchemaField("dues", "datetime", null, true, null),
            new DefinitionView.SchemaField("openings", "time", null, true, null));
        assertThat(check.definitionRefusals(new DefinitionService.Define(false, false, List.of(),
                schema, List.of(), List.of(), List.of())))
            .as("RED STATE, observed until S8: each time type refused as mistyped; since S8 "
                + "each is admitted, single and marked many")
            .isEmpty();
        assertThat(check.definitionRefusals(new DefinitionService.Define(false, false, List.of(),
                List.of(new DefinitionView.SchemaField("due_at", "datetime", null, false, null),
                    new DefinitionView.SchemaField("when", "timestamp", null, false, null),
                    new DefinitionView.SchemaField("span", "interval", null, true, null)),
                List.of(), List.of(), List.of())))
            .as("a type outside the catalogue is still refused as mistyped, by its position")
            .containsExactly(new DefinitionRefusal(FieldRefusal.Code.CONTRACT_FIELD_MISTYPED,
                    DefinitionRefusal.Part.SCHEMA, 1),
                new DefinitionRefusal(FieldRefusal.Code.CONTRACT_FIELD_MISTYPED,
                    DefinitionRefusal.Part.SCHEMA, 2));
        assertThat(check.definitionRefusals(new DefinitionService.Define(false, false, List.of(),
                List.of(new DefinitionView.SchemaField("due_at", "date", null, false, null),
                    new DefinitionView.SchemaField("opens", "text", null, false, null),
                    new DefinitionView.SchemaField("effort", "number", null, true, null)),
                List.of(), List.of(), List.of())))
            .as("and the same entries of the types before them are admitted as before")
            .isEmpty();
    }

    // -----------------------------------------------------------------------

    /**
     * The rows of V14: a selector with one active version; on it the
     * enumeration level with the value high; two instances with their start
     * acts. On the first, with its act: a field of every type a field value
     * takes, with its value and a row of the projection naming it, which
     * carries no type and so takes each of them at V14 (whether the service
     * writes a versioned_ref there is not this class's question); a field
     * marked many of every type a field value takes,
     * with its list and one element, and with its member for every type a
     * member takes; a record issue with a member
     * title (text) and a member tags (text, many) as a tree of a record, a
     * value and a list holding a value.
     */
    private static Planted fill(Connection c) throws SQLException {
        String at = at();
        long selector = id(c, "INSERT INTO dispatch.selector (tenant_id, scope_id, name) VALUES ("
            + at + ", 'alpha') RETURNING id");
        long version = id(c, "INSERT INTO dispatch.definition_version (tenant_id, scope_id, "
            + "selector_id, version, verdict_required, outcome_required, state) VALUES (" + at
            + ", " + selector + ", 1, false, false, 'active') RETURNING id");
        long levels = id(c, "INSERT INTO dispatch.enumeration (tenant_id, scope_id, "
            + "definition_version_id, name) VALUES (" + at + ", " + version
            + ", 'level') RETURNING id");
        long high = id(c, "INSERT INTO dispatch.enumeration_value (tenant_id, scope_id, "
            + "enumeration_id, value, ordinal) VALUES (" + at + ", " + levels
            + ", 'high', 1) RETURNING id");
        long stockInstance = instance(c, selector, version, 1);
        long stockAct = start(c, stockInstance);
        long probeInstance = instance(c, selector, version, 2);
        long probeAct = start(c, probeInstance);
        Planted p = new Planted(selector, version, stockInstance, stockAct, probeInstance,
            probeAct, levels, high);

        Map<String, String> columnOf = Map.of("boolean", "boolean_value", "number",
            "number_value", "date", "date_value", "choice", "choice_value_id");
        Map<String, String> valueOf = Map.of("boolean", "true", "number", "42.5", "date",
            "DATE '2026-12-24'", "text", "'a text'", "choice", String.valueOf(high), "ref",
            "'https://example.org/item/1'", "secret_ref", "'vault-secret'", "versioned_ref",
            "'https://example.org/item/1@3'");
        for (String type : FIELD_VALUE_TYPES) {
            String column = columnOf.getOrDefault(type, "text_value");
            String enumeration = "choice".equals(type) ? String.valueOf(levels) : "NULL";
            long field = id(c, "INSERT INTO dispatch.control_field (tenant_id, scope_id, "
                + "definition_version_id, name, type, enumeration_id) VALUES (" + at + ", "
                + version + ", 'one_" + type + "', '" + type + "', " + enumeration
                + ") RETURNING id");
            long value = id(c, "INSERT INTO dispatch.field_value (tenant_id, scope_id, act_id, "
                + "control_field_id, value_type, enumeration_id, " + column + ") VALUES (" + at
                + ", " + stockAct + ", " + field + ", '" + type + "', " + enumeration + ", "
                + valueOf.get(type) + ") RETURNING id");
            id(c, "INSERT INTO dispatch.instance_field_value (tenant_id, scope_id, "
                + "instance_id, control_field_id, field_value_id, " + column
                + ", selector_id, instance_number, field_name, choice_ordinal) VALUES (" + at
                + ", " + stockInstance + ", " + field + ", " + value + ", "
                + valueOf.get(type) + ", " + selector + ", 1, 'one_" + type + "', "
                + ("choice".equals(type) ? "1" : "NULL") + ") RETURNING id");
        }
        for (String type : FIELD_VALUE_TYPES) {
            String column = columnOf.getOrDefault(type, "text_value");
            String enumeration = "choice".equals(type) ? String.valueOf(levels) : "NULL";
            long field = id(c, "INSERT INTO dispatch.control_field (tenant_id, scope_id, "
                + "definition_version_id, name, type, enumeration_id, many) VALUES (" + at + ", "
                + version + ", 'many_" + type + "', '" + type + "', " + enumeration
                + ", true) RETURNING id");
            long list = id(c, "INSERT INTO dispatch.field_list (tenant_id, scope_id, act_id, "
                + "control_field_id, value_type) VALUES (" + at + ", " + stockAct + ", " + field
                + ", '" + type + "') RETURNING id");
            id(c, "INSERT INTO dispatch.field_list_element (tenant_id, scope_id, field_list_id, "
                + "control_field_id, ordinal, value_type, enumeration_id, " + column
                + ") VALUES (" + at + ", " + list + ", " + field + ", 0, '" + type + "', "
                + enumeration + ", " + valueOf.get(type) + ") RETURNING id");
            if (!MEMBER_TYPES.contains(type)) {
                continue;
            }
            id(c, "INSERT INTO dispatch.instance_field_member (tenant_id, scope_id, instance_id, "
                + "control_field_id, field_list_id, ordinal, value_type, " + column
                + ", selector_id, instance_number, field_name) VALUES (" + at + ", "
                + stockInstance + ", " + field + ", " + list + ", 0, '" + type + "', "
                + valueOf.get(type) + ", " + selector + ", 1, 'many_" + type + "') RETURNING id");
        }
        long issue = id(c, "INSERT INTO dispatch.control_field (tenant_id, scope_id, "
            + "definition_version_id, name, type) VALUES (" + at + ", " + version
            + ", 'issue', 'record') RETURNING id");
        long title = id(c, "INSERT INTO dispatch.control_field (tenant_id, scope_id, "
            + "definition_version_id, name, type, parent_field_id) VALUES (" + at + ", " + version
            + ", 'title', 'text', " + issue + ") RETURNING id");
        long tags = id(c, "INSERT INTO dispatch.control_field (tenant_id, scope_id, "
            + "definition_version_id, name, type, many, parent_field_id) VALUES (" + at + ", "
            + version + ", 'tags', 'text', true, " + issue + ") RETURNING id");
        long list = id(c, "INSERT INTO dispatch.field_list (tenant_id, scope_id, act_id, "
            + "control_field_id, value_type) VALUES (" + at + ", " + stockAct + ", " + issue
            + ", 'record') RETURNING id");
        long issueNode = node(c, list, issue, 0, null, null, "record", "record", "");
        node(c, list, issue, 0, issueNode, title, "value", "text", "'an issue'");
        long tagList = node(c, list, issue, 1, issueNode, tags, "list", "text", "");
        node(c, list, issue, 0, tagList, tags, "value", "text", "'urgent'");
        return p;
    }

    private static long instance(Connection c, long selector, long version, int number)
            throws SQLException {
        return id(c, "INSERT INTO dispatch.instance (tenant_id, scope_id, selector_id, number, "
            + "definition_version_id, title) VALUES (" + at() + ", " + selector + ", " + number
            + ", " + version + ", 'an instance') RETURNING id");
    }

    private static long start(Connection c, long instance) throws SQLException {
        return id(c, "INSERT INTO dispatch.act (tenant_id, scope_id, instance_id, sequence, kind, "
            + "actor_subject, at, to_state) VALUES (" + at() + ", " + instance
            + ", 1, 'start', 'probe-subject', now(), 'running') RETURNING id");
    }

    /** An element of a record at V14; the value is empty for a record or a list. */
    private static long node(Connection c, long list, long field, int ordinal, Long parent,
                             Long member, String kind, String type, String text)
            throws SQLException {
        return id(c, "INSERT INTO dispatch.field_list_element (tenant_id, scope_id, field_list_id, "
            + "control_field_id, ordinal, parent_element_id, member_field_id, node_kind, "
            + "value_type" + (text.isEmpty() ? "" : ", text_value") + ") VALUES (" + at() + ", "
            + list + ", " + field + ", " + ordinal + ", " + parent + ", " + member + ", '" + kind
            + "', '" + type + "'" + (text.isEmpty() ? "" : ", " + text) + ") RETURNING id");
    }

    /**
     * The types the rows of each of the six tables carry, each once: the
     * type of a control field, the value type of a list, an element, a field
     * value and a member, and for the projection the value type of the field
     * value it names.
     */
    private static Map<String, List<String>> typesOfV14(Connection c) throws SQLException {
        Map<String, List<String>> types = new TreeMap<>();
        types.put("control_field", strings(c, "SELECT DISTINCT type FROM dispatch.control_field"));
        for (String table : List.of("field_value", "field_list", "field_list_element",
                "instance_field_member")) {
            types.put(table, strings(c, "SELECT DISTINCT value_type FROM dispatch." + table));
        }
        types.put("instance_field_value", strings(c, "SELECT DISTINCT f.value_type FROM "
            + "dispatch.instance_field_value v JOIN dispatch.field_value f "
            + "ON f.tenant_id = v.tenant_id AND f.scope_id = v.scope_id "
            + "AND f.id = v.field_value_id"));
        return types;
    }

    /** The rows of a table in its columns of V14, as the text of a row, in the order of ids. */
    private static List<String> rowsOfV14(Connection c, String table) throws SQLException {
        return strings(c, "SELECT ROW(" + String.join(", ", columnsOfV14.get(table))
            + ")::text FROM dispatch." + table + " ORDER BY id");
    }

    // -----------------------------------------------------------------------

    /**
     * A row of a time type on one of the four tables, with the values given
     * by column as SQL, on the probe instance and its act; a new field of the
     * type for each row, so that no key of a field ties two rows. The
     * projection names the field value of a valid value of the type.
     */
    private static long insert(Connection c, String table, String type,
                               Map<String, String> values) throws SQLException {
        String at = at();
        String columns = values.isEmpty() ? "" : ", " + String.join(", ", values.keySet());
        String given = values.isEmpty() ? "" : ", " + String.join(", ", values.values());
        switch (table) {
            case "field_value" -> {
                long field = declare(c, type, false, null);
                return id(c, "INSERT INTO dispatch.field_value (tenant_id, scope_id, act_id, "
                    + "control_field_id, value_type" + columns + ") VALUES (" + at + ", "
                    + planted.probeAct() + ", " + field + ", '" + type + "'" + given
                    + ") RETURNING id");
            }
            case "field_list_element" -> {
                long field = declare(c, type, true, null);
                long list = list(c, field, type);
                return element(c, list, field, 0, null, null, "value", type, values);
            }
            case "instance_field_member" -> {
                long field = declare(c, type, true, null);
                long list = list(c, field, type);
                return id(c, "INSERT INTO dispatch.instance_field_member (tenant_id, scope_id, "
                    + "instance_id, control_field_id, field_list_id, ordinal, value_type, "
                    + "selector_id, instance_number, field_name" + columns + ") VALUES (" + at
                    + ", " + planted.probeInstance() + ", " + field + ", " + list + ", 0, '" + type
                    + "', " + planted.selector() + ", 2, 'f" + counter + "'" + given
                    + ") RETURNING id");
            }
            case "instance_field_value" -> {
                long field = declare(c, type, false, null);
                String column = TIME_TYPES.get(type);
                long value = id(c, "INSERT INTO dispatch.field_value (tenant_id, scope_id, "
                    + "act_id, control_field_id, value_type, " + column + ") VALUES (" + at
                    + ", " + planted.probeAct() + ", " + field + ", '" + type + "', "
                    + SOME_VALUE.get(type) + ") RETURNING id");
                return id(c, "INSERT INTO dispatch.instance_field_value (tenant_id, scope_id, "
                    + "instance_id, control_field_id, field_value_id, selector_id, "
                    + "instance_number, field_name" + columns + ") VALUES (" + at + ", "
                    + planted.probeInstance() + ", " + field + ", " + value + ", "
                    + planted.selector() + ", 2, 'f" + counter + "'" + given + ") RETURNING id");
            }
            default -> throw new IllegalArgumentException(table);
        }
    }

    /** A control field of the probes' version under a name of its own. */
    private static long declare(Connection c, String type, boolean many, Long parent)
            throws SQLException {
        counter++;
        return id(c, "INSERT INTO dispatch.control_field (tenant_id, scope_id, "
            + "definition_version_id, name, type, many, parent_field_id) VALUES (" + at() + ", "
            + planted.version() + ", 'f" + counter + "', '" + type + "', " + many + ", " + parent
            + ") RETURNING id");
    }

    /** The list of a field on the probes' act. */
    private static long list(Connection c, long field, String type) throws SQLException {
        return id(c, "INSERT INTO dispatch.field_list (tenant_id, scope_id, act_id, "
            + "control_field_id, value_type) VALUES (" + at() + ", " + planted.probeAct() + ", "
            + field + ", '" + type + "') RETURNING id");
    }

    /** An element with the values given by column as SQL. */
    private static long element(Connection c, long list, long field, int ordinal, Long parent,
                                Long member, String kind, String type, Map<String, String> values)
            throws SQLException {
        String columns = values.isEmpty() ? "" : ", " + String.join(", ", values.keySet());
        String given = values.isEmpty() ? "" : ", " + String.join(", ", values.values());
        return id(c, "INSERT INTO dispatch.field_list_element (tenant_id, scope_id, field_list_id, "
            + "control_field_id, ordinal, parent_element_id, member_field_id, node_kind, "
            + "value_type" + columns + ") VALUES (" + at() + ", " + list + ", " + field + ", "
            + ordinal + ", " + parent + ", " + member + ", '" + kind + "', '" + type + "'" + given
            + ") RETURNING id");
    }

    /** The time type whose column is given. */
    private static String typeOf(String column) {
        return TIME_TYPES.entrySet().stream().filter(type -> type.getValue().equals(column))
            .map(Map.Entry::getKey).findFirst().orElseThrow();
    }

    /** A time column of a row, rendered so that the text does not depend on the session. */
    private static String rendered(Connection c, String table, String column, long id)
            throws SQLException {
        return scalar(c, "SELECT " + RENDERED.get(column) + " FROM dispatch." + table
            + " WHERE id = " + id);
    }

    /** The constraint definition as the catalogue holds it. */
    private static String definition(Connection c, String table, String name)
            throws SQLException {
        return scalar(c, "SELECT pg_get_constraintdef(oid) FROM pg_constraint WHERE conrelid = "
            + "'dispatch." + table + "'::regclass AND conname = '" + name + "'");
    }

    /** The quoted literals of a definition, in their order. */
    private static List<String> literals(String definition) {
        List<String> named = new ArrayList<>();
        Matcher literal = Pattern.compile("'([a-z_]+)'").matcher(definition);
        while (literal.find()) {
            named.add(literal.group(1));
        }
        return named;
    }

    /** The column each type of a check of the typed value demands, in its order. */
    private static Map<String, String> typedColumns(String definition) {
        Map<String, String> columns = new LinkedHashMap<>();
        Matcher branch = Pattern.compile("WHEN '([a-z_]+)'(?:::text)? THEN \\(?([a-z_]+) IS NOT "
            + "NULL").matcher(definition);
        while (branch.find()) {
            columns.put(branch.group(1), branch.group(2));
        }
        return columns;
    }

    /** The columns a check of one value counts, in their order. */
    private static List<String> countedColumns(String definition) {
        Matcher counted = Pattern.compile("num_nonnulls\\(([^)]*)\\)").matcher(definition);
        assertThat(counted.find()).as("a count of the typed columns in %s", definition).isTrue();
        return List.of(counted.group(1).split(",\\s*"));
    }

    /** The six tables as regclasses, for a catalogue query. */
    private static String regclasses() {
        return "'dispatch." + String.join("'::regclass, 'dispatch.", TABLES) + "'::regclass";
    }

    /** A statement that must be refused by the check named, rolled back to before it. */
    private static void assertRefused(Connection c, Insert statement, String check)
            throws SQLException {
        exec(c, "SAVEPOINT before");
        assertThatThrownBy(statement::run).as(check).satisfies(refusedBy(check));
        exec(c, "ROLLBACK TO SAVEPOINT before");
    }

    /** A refusal of a check, by its SQLSTATE and its name. */
    private static ThrowingConsumer<Throwable> refusedBy(String check) {
        return thrown -> {
            assertThat(thrown).isInstanceOf(SQLException.class);
            assertThat(((SQLException) thrown).getSQLState()).as(thrown.getMessage())
                .isEqualTo(CHECK_VIOLATION);
            assertThat(thrown.getMessage()).contains("\"" + check + "\"");
        };
    }

    /** One insert of a probe. */
    @FunctionalInterface
    private interface Insert {
        long run() throws SQLException;
    }

    private static String at() {
        return "'" + TENANT + "', '" + SCOPE + "'";
    }

    /** The runtime role, bound to the tenant, in a transaction of its own. */
    private static Connection service() throws SQLException {
        Connection c = DriverManager.getConnection(url, SERVICE_ROLE, SERVICE_PASSWORD);
        c.setAutoCommit(false);
        bind(c, TENANT);
        return c;
    }

    private static void bind(Connection c, UUID tenant) throws SQLException {
        try (PreparedStatement st = c.prepareStatement(
                "SELECT set_config('app.tenant_id', ?, true)")) {
            st.setString(1, tenant.toString());
            st.execute();
        }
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

    private static int update(Connection c, String sql) throws SQLException {
        try (Statement s = c.createStatement()) {
            return s.executeUpdate(sql);
        }
    }

    /** The one value a query answers, or {@code absent} where it answers no row. */
    private static String scalarOrAbsent(Connection c, String sql) throws SQLException {
        try (Statement s = c.createStatement(); ResultSet rs = s.executeQuery(sql)) {
            return rs.next() ? rs.getString(1) : "absent";
        }
    }

    private static String scalar(Connection c, String sql) throws SQLException {
        try (Statement s = c.createStatement(); ResultSet rs = s.executeQuery(sql)) {
            rs.next();
            return rs.getString(1);
        }
    }

    private static void exec(Connection c, String sql) throws SQLException {
        try (Statement s = c.createStatement()) {
            s.execute(sql);
        }
    }
}
