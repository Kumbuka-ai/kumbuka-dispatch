/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.tenancy;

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
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * V13 of the store line on a database that stands in the state V1 to V12
 * left, filled with records whose elements have parents, and on an empty one
 * (REA-0027 D4 as corrected): a choice and a ref are unique under a parent
 * per member, so the two partial unique indexes of V11 carry
 * {@code member_field_id} right after {@code parent_element_id} in their key,
 * under their names, with their predicates and the digest of a ref unchanged.
 *
 * <p>The parent of an element is a list or a record. Under a list whose
 * children carry the member of the list, as the service writes them, the rule
 * there is the one of V11: the same choice or the same ref twice is refused.
 * Under a record the children are different members, and two of them may
 * hold the same ref (a reporter and an owner) or the same choice of one
 * enumeration (a severity and a priority).
 *
 * <p>Every expectation is written here, never read from the migration: the
 * keys of the indexes as literals, the definitions after V13 as those of V12
 * with the member inserted after the parent. The behaviour probes run under
 * the runtime role {@code kumbuka_dispatch}, bound to the tenant, in a
 * transaction they roll back; the migration runs as a migrator
 * {@code NOSUPERUSER NOBYPASSRLS}; the admin writes the rows of V12, reads the
 * catalogue and the stock, and runs the counter-run with the indexes of V11
 * in a transaction it rolls back.
 */
class StoreLineV13IT {

    private static final String MIGRATOR = "store_v13_migrator";
    private static final String MIGRATOR_PASSWORD = "test-only-store-v13-password";
    private static final String LINE = "classpath:db/store";
    private static final String SERVICE_ROLE = "kumbuka_dispatch";
    private static final String SERVICE_PASSWORD = "change-me-kumbuka-dispatch";
    private static final String UNIQUE_VIOLATION = "23505";
    private static final String CHOICE_INDEX = "uq_field_list_element_choice_parent";
    private static final String REF_INDEX = "uq_field_list_element_ref_parent";
    private static final UUID TENANT = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID SCOPE = UUID.fromString("00000000-0000-0000-0000-00000000dc13");
    private static final String ADDRESS = "'https://example.org/item/9'";

    /** The elements of the planted records, every column, in the order of their ids. */
    private static final String ELEMENTS = "SELECT concat_ws(' | ', id, tenant_id, scope_id, "
        + "field_list_id, control_field_id, ordinal, parent_element_id, member_field_id, "
        + "typed_field_id, node_kind, value_type, enumeration_id, boolean_value, number_value, "
        + "date_value, text_value, choice_value_id) FROM dispatch.field_list_element ORDER BY id";

    /** The unique indexes of the table of elements, by name. */
    private static final String UNIQUE_INDEXES = "SELECT i.relname FROM pg_index x "
        + "JOIN pg_class i ON i.oid = x.indexrelid WHERE x.indisunique AND x.indrelid = "
        + "'dispatch.field_list_element'::regclass ORDER BY 1";

    private static MigrationHarness harness;
    private static String url;
    private static Planted planted;
    private static List<String> elementsBefore;
    private static List<String> uniqueIndexesBefore;
    private static String choiceDefinitionBefore;
    private static String refDefinitionBefore;

    /**
     * What the fill planted: the version; the start act of the instance the
     * probes write on, and that of a second instance that holds the rows
     * written before V13, as an act holds one list of a field; the
     * enumeration level with its values high and low; and the declarations of
     * the record issue with its members reporter and owner (ref), severity and
     * priority (choice of level), links (ref, many) and levels (choice of
     * level, many).
     */
    private record Planted(long version, long start, long stock, long levels, long high, long low,
                           long issue, long reporter, long owner, long severity, long priority,
                           long links, long levelList) {
    }

    @BeforeAll
    static void standAtV12FillAndMigrate() throws SQLException {
        harness = MigrationHarness.start();
        harness.createMigrator(MIGRATOR, MIGRATOR_PASSWORD, "CREATEROLE NOSUPERUSER NOBYPASSRLS");
        url = harness.freshDatabase("store_line_v13", MIGRATOR);
        harness.migrateLineTo(url, MIGRATOR, MIGRATOR_PASSWORD, LINE, "12",
            new TenantMigrationCallback());
        try (Connection c = harness.adminConnection(url)) {
            planted = fill(c);
            long list = recordList(c, planted.stock());
            long issue = issue(c, list, 0);
            ref(c, list, issue, 0, planted.reporter(), "'https://example.org/item/1'");
            ref(c, list, issue, 1, planted.owner(), "'https://example.org/item/2'");
            choice(c, list, issue, 2, planted.severity(), planted.high());
            choice(c, list, issue, 3, planted.priority(), planted.low());
            long links = container(c, list, issue, 4, planted.links(), "ref");
            ref(c, list, links, 0, planted.links(), "'https://example.org/item/1'");
            ref(c, list, links, 1, planted.links(), "'https://example.org/item/2'");
            long levels = container(c, list, issue, 5, planted.levelList(), "choice");
            choice(c, list, levels, 0, planted.levelList(), planted.high());
            choice(c, list, levels, 1, planted.levelList(), planted.low());
            elementsBefore = strings(c, ELEMENTS);
            uniqueIndexesBefore = strings(c, UNIQUE_INDEXES);
            choiceDefinitionBefore = definition(c, CHOICE_INDEX);
            refDefinitionBefore = definition(c, REF_INDEX);
        }
        // Up to V13 and no further, as the state after V13 is what this class
        // holds. What V14 changes is held by StoreLineV14IT.
        harness.migrateLineTo(url, MIGRATOR, MIGRATOR_PASSWORD, LINE, "13",
            new TenantMigrationCallback());
    }

    @AfterAll
    static void stop() {
        if (harness != null) {
            harness.close();
        }
    }

    // -----------------------------------------------------------------------
    // R1, R2: under a record, two members may hold the same ref or choice
    // -----------------------------------------------------------------------

    @Test
    void a_record_with_two_ref_members_of_the_same_address_is_taken() throws SQLException {
        try (Connection c = service()) {
            long list = recordList(c);
            long issue = issue(c, list, 0);
            assertThat(ref(c, list, issue, 0, planted.reporter(), ADDRESS))
                .as("the reporter of the issue").isPositive();
            assertThat(ref(c, list, issue, 1, planted.owner(), ADDRESS))
                .as("its owner, the same address under another member").isPositive();
            c.rollback();
        }
    }

    @Test
    void a_record_with_two_choice_members_of_the_same_value_is_taken() throws SQLException {
        try (Connection c = service()) {
            long list = recordList(c);
            long issue = issue(c, list, 0);
            assertThat(choice(c, list, issue, 0, planted.severity(), planted.high()))
                .as("the severity of the issue").isPositive();
            assertThat(choice(c, list, issue, 1, planted.priority(), planted.high()))
                .as("its priority, the same value of the same enumeration under another member")
                .isPositive();
            c.rollback();
        }
    }

    @Test
    void with_the_indexes_of_v11_back_the_same_record_is_refused() throws SQLException {
        try (Connection c = harness.adminConnection(url)) {
            c.setAutoCommit(false);
            try {
                bind(c);
                exec(c, "DROP INDEX dispatch." + CHOICE_INDEX);
                exec(c, "DROP INDEX dispatch." + REF_INDEX);
                exec(c, "CREATE UNIQUE INDEX " + CHOICE_INDEX + " ON dispatch.field_list_element "
                    + "(tenant_id, scope_id, field_list_id, parent_element_id, choice_value_id) "
                    + "WHERE value_type = 'choice' AND parent_element_id IS NOT NULL");
                exec(c, "CREATE UNIQUE INDEX " + REF_INDEX + " ON dispatch.field_list_element "
                    + "(tenant_id, scope_id, field_list_id, parent_element_id, "
                    + "(sha256(replace(text_value, '\\', '\\\\')::bytea))) "
                    + "WHERE value_type = 'ref' AND parent_element_id IS NOT NULL");
                long list = recordList(c);
                long issue = issue(c, list, 0);
                ref(c, list, issue, 0, planted.reporter(), ADDRESS);
                choice(c, list, issue, 1, planted.severity(), planted.high());
                exec(c, "SAVEPOINT before");
                assertThatThrownBy(() -> ref(c, list, issue, 2, planted.owner(), ADDRESS))
                    .as("RED STATE, observed: under the key of V11 the owner with the address "
                        + "of the reporter")
                    .satisfies(refusedWith(UNIQUE_VIOLATION, REF_INDEX));
                exec(c, "ROLLBACK TO SAVEPOINT before");
                assertThatThrownBy(() -> choice(c, list, issue, 3, planted.priority(),
                        planted.high()))
                    .as("RED STATE, observed: and the priority with the value of the severity")
                    .satisfies(refusedWith(UNIQUE_VIOLATION, CHOICE_INDEX));
            } finally {
                c.rollback();
            }
        }
    }

    // -----------------------------------------------------------------------
    // R3: under a list, and under one member, the rule stays
    // -----------------------------------------------------------------------

    @Test
    void the_same_choice_or_ref_twice_under_a_list_is_still_refused() throws SQLException {
        try (Connection c = service()) {
            long list = recordList(c);
            long issue = issue(c, list, 0);
            long links = container(c, list, issue, 0, planted.links(), "ref");
            long levels = container(c, list, issue, 1, planted.levelList(), "choice");
            ref(c, list, links, 0, planted.links(), ADDRESS);
            choice(c, list, levels, 0, planted.levelList(), planted.high());
            exec(c, "SAVEPOINT before");
            assertThatThrownBy(() -> ref(c, list, links, 1, planted.links(), ADDRESS))
                .as("the same ref twice in the list links")
                .satisfies(refusedWith(UNIQUE_VIOLATION, REF_INDEX));
            exec(c, "ROLLBACK TO SAVEPOINT before");
            assertThatThrownBy(() -> choice(c, list, levels, 1, planted.levelList(),
                    planted.high()))
                .as("the same choice twice in the list levels")
                .satisfies(refusedWith(UNIQUE_VIOLATION, CHOICE_INDEX));
            exec(c, "ROLLBACK TO SAVEPOINT before");
            assertThat(ref(c, list, links, 1, planted.links(), "'https://example.org/item/10'"))
                .as("another ref in the same list").isPositive();
            assertThat(choice(c, list, levels, 1, planted.levelList(), planted.low()))
                .as("another choice in the same list").isPositive();
            c.rollback();
        }
    }

    @Test
    void the_same_choice_or_ref_twice_under_one_member_of_one_parent_is_refused()
            throws SQLException {
        try (Connection c = service()) {
            long list = recordList(c);
            long issue = issue(c, list, 0);
            ref(c, list, issue, 0, planted.reporter(), ADDRESS);
            choice(c, list, issue, 1, planted.severity(), planted.high());
            exec(c, "SAVEPOINT before");
            assertThatThrownBy(() -> ref(c, list, issue, 2, planted.reporter(), ADDRESS))
                .as("the reporter twice with the same address under one issue")
                .satisfies(refusedWith(UNIQUE_VIOLATION, REF_INDEX));
            exec(c, "ROLLBACK TO SAVEPOINT before");
            assertThatThrownBy(() -> choice(c, list, issue, 3, planted.severity(),
                    planted.high()))
                .as("the severity twice with the same value under one issue")
                .satisfies(refusedWith(UNIQUE_VIOLATION, CHOICE_INDEX));
            exec(c, "ROLLBACK TO SAVEPOINT before");
            long other = issue(c, list, 1);
            assertThat(ref(c, list, other, 0, planted.reporter(), ADDRESS))
                .as("the same member and address under another issue").isPositive();
            assertThat(choice(c, list, other, 1, planted.severity(), planted.high()))
                .as("the same member and value under another issue").isPositive();
            c.rollback();
        }
    }

    // -----------------------------------------------------------------------
    // R4: the rows written before V13 stand as they were
    // -----------------------------------------------------------------------

    @Test
    void the_rows_written_before_v13_stand_unchanged_and_the_line_ran_without_error()
            throws SQLException {
        try (Connection c = harness.adminConnection(url)) {
            List<String> elements = strings(c, ELEMENTS);
            assertThat(elements).as("the elements written at V12, among them ten under a "
                + "parent").isEqualTo(elementsBefore);
            assertThat(scalar(c, "SELECT count(*) FROM dispatch.field_list_element WHERE "
                + "parent_element_id IS NOT NULL")).isEqualTo("10");
            assertThat(scalar(c, "SELECT count(*) FROM dispatch.flyway_schema_history WHERE "
                + "NOT success")).as("no migration of the line failed").isEqualTo("0");
        }
    }

    // -----------------------------------------------------------------------
    // R5: the two indexes in the catalogue after V13
    // -----------------------------------------------------------------------

    @Test
    void both_indexes_carry_the_member_in_their_key_under_their_names() throws SQLException {
        try (Connection c = harness.adminConnection(url)) {
            assertThat(scalar(c, "SELECT version FROM dispatch.flyway_schema_history "
                    + "WHERE success ORDER BY installed_rank DESC LIMIT 1"))
                .as("the line stands at V13").isEqualTo("13");
            assertCatalogue(c);
        }
        String empty = harness.freshDatabase("store_line_v13_empty", MIGRATOR);
        harness.migrateLineTo(empty, MIGRATOR, MIGRATOR_PASSWORD, LINE, "13",
            new TenantMigrationCallback());
        try (Connection c = harness.adminConnection(empty)) {
            assertThat(scalar(c, "SELECT string_agg(version, ',' ORDER BY installed_rank) FROM "
                    + "dispatch.flyway_schema_history WHERE success AND version IS NOT NULL"))
                .as("the thirteen migrations of the line, in their order, on an empty database")
                .isEqualTo("1,2,3,4,5,6,7,8,9,10,11,12,13");
            assertCatalogue(c);
        }
    }

    private static void assertCatalogue(Connection c) throws SQLException {
        assertThat(keyOf(c, CHOICE_INDEX))
            .isEqualTo("unique tenant_id,scope_id,field_list_id,parent_element_id,"
                + "member_field_id,choice_value_id");
        assertThat(keyOf(c, REF_INDEX))
            .isEqualTo("unique tenant_id,scope_id,field_list_id,parent_element_id,"
                + "member_field_id,<expression>");
        assertThat(definition(c, CHOICE_INDEX))
            .as("the definition of V12 with the member after the parent, the predicate unchanged")
            .isEqualTo(withMember(choiceDefinitionBefore))
            .contains("WHERE ((value_type = 'choice'::text) AND (parent_element_id IS NOT NULL))");
        assertThat(definition(c, REF_INDEX))
            .as("the definition of V12 with the member after the parent, the SHA-256 digest of "
                + "REA-0026 D19 and the predicate unchanged")
            .isEqualTo(withMember(refDefinitionBefore))
            .contains("sha256((replace(text_value, '\\'::text, '\\\\'::text))::bytea)")
            .contains("WHERE ((value_type = 'ref'::text) AND (parent_element_id IS NOT NULL))");
        assertThat(scalar(c, "SELECT count(*) FROM pg_class WHERE relkind = 'i' AND "
                + "relnamespace = 'dispatch'::regnamespace AND relname IN ('" + CHOICE_INDEX
                + "', '" + REF_INDEX + "')"))
            .as("one index of each name").isEqualTo("2");
        assertThat(strings(c, UNIQUE_INDEXES))
            .as("the unique indexes of the elements are those of V12, none added beside them")
            .isEqualTo(uniqueIndexesBefore);
    }

    /** A definition of V12 with the member inserted after the parent in its key. */
    private static String withMember(String definitionOfV12) {
        return definitionOfV12.replaceFirst("parent_element_id, ",
            "parent_element_id, member_field_id, ");
    }

    // -----------------------------------------------------------------------

    /**
     * A selector with one active version; on it the enumeration level with
     * the values high and low, two instances with their start acts, and the
     * declarations of the record issue.
     */
    private static Planted fill(Connection c) throws SQLException {
        long selector = id(c, "INSERT INTO dispatch.selector (tenant_id, scope_id, name) VALUES ("
            + at() + ", 'alpha') RETURNING id");
        long version = id(c, "INSERT INTO dispatch.definition_version (tenant_id, scope_id, "
            + "selector_id, version, verdict_required, outcome_required, state) VALUES (" + at()
            + ", " + selector + ", 1, false, false, 'active') RETURNING id");
        long levels = id(c, "INSERT INTO dispatch.enumeration (tenant_id, scope_id, "
            + "definition_version_id, name) VALUES (" + at() + ", " + version
            + ", 'level') RETURNING id");
        long high = id(c, "INSERT INTO dispatch.enumeration_value (tenant_id, scope_id, "
            + "enumeration_id, value, ordinal) VALUES (" + at() + ", " + levels
            + ", 'high', 1) RETURNING id");
        long low = id(c, "INSERT INTO dispatch.enumeration_value (tenant_id, scope_id, "
            + "enumeration_id, value, ordinal) VALUES (" + at() + ", " + levels
            + ", 'low', 2) RETURNING id");
        long start = start(c, selector, version, 1);
        long stock = start(c, selector, version, 2);
        long issue = declare(c, version, "issue", "record", null, false, null);
        long reporter = declare(c, version, "reporter", "ref", issue, false, null);
        long owner = declare(c, version, "owner", "ref", issue, false, null);
        long severity = declare(c, version, "severity", "choice", issue, false, levels);
        long priority = declare(c, version, "priority", "choice", issue, false, levels);
        long links = declare(c, version, "links", "ref", issue, true, null);
        long levelList = declare(c, version, "levels", "choice", issue, true, levels);
        return new Planted(version, start, stock, levels, high, low, issue, reporter, owner,
            severity, priority, links, levelList);
    }

    /** An instance of the number given with its start act; returns the act. */
    private static long start(Connection c, long selector, long version, int number)
            throws SQLException {
        long instance = id(c, "INSERT INTO dispatch.instance (tenant_id, scope_id, selector_id, "
            + "number, definition_version_id, title) VALUES (" + at() + ", " + selector + ", "
            + number + ", " + version + ", 'an instance') RETURNING id");
        return id(c, "INSERT INTO dispatch.act (tenant_id, scope_id, instance_id, "
            + "sequence, kind, actor_subject, at, to_state) VALUES (" + at() + ", " + instance
            + ", 1, 'start', 'probe-subject', now(), 'running') RETURNING id");
    }

    private static long declare(Connection c, long version, String name, String type,
                                Long parent, boolean many, Long enumeration)
            throws SQLException {
        return id(c, "INSERT INTO dispatch.control_field (tenant_id, scope_id, "
            + "definition_version_id, name, type, enumeration_id, many, parent_field_id) VALUES ("
            + at() + ", " + version + ", '" + name + "', '" + type + "', " + enumeration + ", "
            + many + ", " + parent + ") RETURNING id");
    }

    /** The list of the record field issue on the act given. */
    private static long recordList(Connection c, long act) throws SQLException {
        return id(c, "INSERT INTO dispatch.field_list (tenant_id, scope_id, act_id, "
            + "control_field_id, value_type) VALUES (" + at() + ", " + act + ", "
            + planted.issue() + ", 'record') RETURNING id");
    }

    /** The list of the record field issue on the start act the probes write on. */
    private static long recordList(Connection c) throws SQLException {
        return recordList(c, planted.start());
    }

    /** A record element issue at the top of the list. */
    private static long issue(Connection c, long list, int ordinal) throws SQLException {
        return node(c, list, ordinal, null, null, "record", "record", "", "");
    }

    /** A list element of a member marked many under a record element. */
    private static long container(Connection c, long list, long parent, int ordinal,
                                  long member, String type) throws SQLException {
        return "choice".equals(type)
            ? node(c, list, ordinal, parent, member, "list", type, "enumeration_id",
                String.valueOf(planted.levels()))
            : node(c, list, ordinal, parent, member, "list", type, "", "");
    }

    private static long ref(Connection c, long list, long parent, int ordinal, long member,
                            String value) throws SQLException {
        return node(c, list, ordinal, parent, member, "value", "ref", "text_value", value);
    }

    private static long choice(Connection c, long list, long parent, int ordinal, long member,
                               long value) throws SQLException {
        return node(c, list, ordinal, parent, member, "value", "choice",
            "enumeration_id, choice_value_id", planted.levels() + ", " + value);
    }

    /** An element; columns and values are empty for an element without a value. */
    private static long node(Connection c, long list, int ordinal, Long parent, Long member,
                             String kind, String type, String columns, String values)
            throws SQLException {
        return id(c, "INSERT INTO dispatch.field_list_element (tenant_id, scope_id, "
            + "field_list_id, control_field_id, ordinal, parent_element_id, member_field_id, "
            + "node_kind, value_type" + (columns.isEmpty() ? "" : ", " + columns) + ") VALUES ("
            + at() + ", " + list + ", " + planted.issue() + ", " + ordinal + ", " + parent + ", "
            + member + ", '" + kind + "', '" + type + "'"
            + (values.isEmpty() ? "" : ", " + values) + ") RETURNING id");
    }

    /** The key of an index as {@code unique|plain columns}, an expression as {@code <expression>}. */
    private static String keyOf(Connection c, String name) throws SQLException {
        return scalar(c, "SELECT CASE WHEN x.indisunique THEN 'unique' ELSE 'plain' END || ' ' "
            + "|| (SELECT string_agg(coalesce(a.attname, '<expression>'), ',' ORDER BY k.n) FROM "
            + "unnest(x.indkey) WITH ORDINALITY AS k(attnum, n) LEFT JOIN pg_attribute a ON "
            + "a.attrelid = x.indrelid AND a.attnum = k.attnum) FROM pg_index x JOIN pg_class i "
            + "ON i.oid = x.indexrelid WHERE i.relname = '" + name
            + "' AND i.relnamespace = 'dispatch'::regnamespace");
    }

    /** The definition of an index as the catalogue holds it. */
    private static String definition(Connection c, String name) throws SQLException {
        return scalar(c, "SELECT indexdef FROM pg_indexes WHERE schemaname = 'dispatch' "
            + "AND indexname = '" + name + "'");
    }

    /** A refusal with its SQLSTATE and a text its message carries, the index's name. */
    private static ThrowingConsumer<Throwable> refusedWith(String state, String name) {
        return thrown -> {
            assertThat(thrown).isInstanceOf(SQLException.class);
            assertThat(((SQLException) thrown).getSQLState()).isEqualTo(state);
            assertThat(thrown.getMessage()).contains(name);
        };
    }

    private static String at() {
        return "'" + TENANT + "', '" + SCOPE + "'";
    }

    /** The runtime role, bound to the tenant, in a transaction of its own. */
    private static Connection service() throws SQLException {
        Connection c = DriverManager.getConnection(url, SERVICE_ROLE, SERVICE_PASSWORD);
        c.setAutoCommit(false);
        bind(c);
        return c;
    }

    private static void bind(Connection c) throws SQLException {
        try (PreparedStatement st = c.prepareStatement(
                "SELECT set_config('app.tenant_id', ?, true)")) {
            st.setString(1, TENANT.toString());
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
