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
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * V11 of the store line on a database that stands in the state V1 to V10
 * left, filled with the rows an image before V11 writes, in two tenants: a
 * control field of every type of V10, a value of each, a field marked many of
 * every type with its list, its elements and their members, a sent task and a
 * draft. V11 then runs with the callback that binds the first tenant. Beside
 * it, V11 on an empty database, and V11 on a database at V10 that holds an
 * element with a parent.
 *
 * <p>Every expectation is written here, from annex A1 of REA-0027 and its
 * decisions D1 to D5 and D21, never read from the migration: the rows of V10
 * stand as they were and satisfy the changed checks and keys, and the image
 * before V11 still writes its rows (N-1); a declaration has a parent of the
 * same version that precedes it, and its name is unique among the
 * declarations of one parent; a record is held as a tree of elements under a
 * list, each of kind value, record or list, each typed by its declaration
 * through {@code typed_field_id}; a choice and a ref are unique under a
 * parent; the list of a record in force is found by an index on
 * {@code field_list}; {@code instance_field_member} is unchanged; no check,
 * key or index names versioned_ref or record beyond the type checks and the
 * kind of an element. Each refusal is expected with its SQLSTATE; where a
 * refusal could come from somewhere else, the constraint is taken away in a
 * rolled-back transaction and the same row is taken.
 *
 * <p>WHO RUNS WHAT. Three roles take part, each in its own phases.
 *
 * <p>The behaviour probes run under the runtime role {@code kumbuka_dispatch},
 * bound to the first tenant, under row level security, which the probe of the
 * grants finds enabled and forced on the four tables: what is taken and what
 * is refused, the reading of a tree, the separation of tenants and the
 * grants. The probe of the grants reads the forced security, the policies and
 * the grants as the runtime role itself before it binds the tenant, then
 * tries an UPDATE and a DELETE. The probe of the separation takes the runtime
 * role by {@code SET ROLE} on the admin's connection, after the admin has
 * written the records of both tenants; bound to the first, the role reads no
 * member and no element of the other and cannot write a member into it; back
 * as the admin, the probe reads the elements of both.
 *
 * <p>The migration runs as the migrator, a role {@code NOSUPERUSER NOBYPASSRLS}
 * that owns the tables, with the callback that binds the first tenant: to V10
 * and on to V11 before the probes, and on the empty database and on the
 * database of the precondition in their own probes.
 *
 * <p>The admin is the superuser of the database container, whom no policy
 * binds. It writes the rows of V10 in both tenants before V11, and the rows of
 * the first tenant on the database of the precondition. It reads the catalogue
 * (columns, checks, keys, indexes, the shape of {@code instance_field_member})
 * and the stock (the history of the line, every row before and after V11),
 * and so sees both tenants. And it runs every counter-run without a
 * constraint, in a transaction it rolls back; where such a run binds the
 * tenant, the binding holds nothing for the admin.
 *
 * <p>NOT HELD BY THE STORE (D6): a member of another record under a record
 * element. The store takes it, and this class records that it does, so a
 * store that began to refuse it would be seen.
 *
 * <p>THE PRECONDITION (D1, D21). On a database with an element that has a
 * parent, V11 stops with the application-defined SQLSTATE KD004 and writes
 * nothing. The element is written in the tenant the migration callback does
 * NOT bind: the migrator is the owner of the table under forced row level
 * security, so a precondition that read the rows with a query would see the
 * bound tenant alone and let the element of the other pass. The migrator
 * writes that tenant's rows and the element itself, bound to that tenant, so
 * that the policy admits them; the admin checks that the bound tenant holds no
 * element with a parent, and reads rows and schema before and after the stop.
 */
class StoreLineV11IT {

    private static final String MIGRATOR = "store_v11_migrator";
    private static final String MIGRATOR_PASSWORD = "test-only-store-v11-password";
    private static final String LINE = "classpath:db/store";
    private static final String SERVICE_ROLE = "kumbuka_dispatch";
    private static final String SERVICE_PASSWORD = "change-me-kumbuka-dispatch";
    private static final String CHECK_VIOLATION = "23514";
    private static final String UNIQUE_VIOLATION = "23505";
    private static final String KEY_VIOLATION = "23503";
    private static final String INSUFFICIENT_PRIVILEGE = "42501";
    /** The precondition of V11, a code of the line's own class KD (D21). */
    private static final String PRECONDITION = "KD004";

    /** The tenant the migration callback binds, and a second one beside it. */
    private static final UUID TENANT = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID OTHER_TENANT =
        UUID.fromString("00000000-0000-0000-0000-00000000db02");
    private static final UUID SCOPE = UUID.fromString("00000000-0000-0000-0000-00000000dba1");

    /** The seven types of V10, in the order of their check. */
    private static final List<String> TYPES_OF_V10 = List.of("boolean", "number", "date",
        "text", "choice", "ref", "secret_ref");

    /** The four tables annex A1 changes. */
    private static final List<String> CHANGED_TABLES = List.of("control_field", "field_value",
        "field_list", "field_list_element");

    /** The policy predicate of the store, as V3 writes it. */
    private static final String PREDICATE =
        "(tenant_id = (NULLIF(current_setting('app.tenant_id'::text, true), ''::text))::uuid)";

    /** Forced identities, far above every identity a sequence hands out here. */
    private static final long FORCED = 9_000_000L;

    private static MigrationHarness harness;
    private static String url;
    private static Planted planted;
    private static Planted otherPlanted;
    private static List<String> rowsBefore;
    private static Map<String, Set<String>> grantsBefore;
    private static List<String> policiesBefore;
    private static List<String> memberShapeBefore;

    /** What the fill before V11 planted in one tenant, by its surrogates. */
    private record Planted(UUID tenant, long version, long instance, long start, long levels,
                           long high, long low, long textField, long textList) {
    }

    /**
     * The declarations of two records on the version of a tenant: contact and
     * billing at the top; under contact the members name, phones (text, many),
     * children (record, many, with the member label), levels (choice, many),
     * links (ref, many) and pinned (versioned_ref); under billing a member
     * name as well.
     */
    private record Records(long contact, long name, long phones, long children, long label,
                           long levels, long links, long pinned, long billing, long billingName) {
    }

    @BeforeAll
    static void standAtV10FillAndMigrate() throws SQLException {
        harness = MigrationHarness.start();
        harness.createMigrator(MIGRATOR, MIGRATOR_PASSWORD, "CREATEROLE NOSUPERUSER NOBYPASSRLS");
        url = harness.freshDatabase("store_line_v11", MIGRATOR);
        harness.migrateLineTo(url, MIGRATOR, MIGRATOR_PASSWORD, LINE, "10",
            new TenantMigrationCallback());
        try (Connection c = harness.adminConnection(url)) {
            assertThat(columnNames(c, "field_list_element"))
                .as("the state before V11: none of its columns")
                .doesNotContain("node_kind", "member_field_id", "typed_field_id");
            planted = fill(c, TENANT);
            otherPlanted = fill(c, OTHER_TENANT);
            rowsBefore = rows(c);
            grantsBefore = tableGrants(c);
            policiesBefore = policies(c);
            memberShapeBefore = shape(c, "instance_field_member");
        }
        // Up to V11 and no further, as the state after V11 is what this class
        // holds. What V12 changes is held by StoreLineV12IT.
        harness.migrateLineTo(url, MIGRATOR, MIGRATOR_PASSWORD, LINE, "11",
            new TenantMigrationCallback());
    }

    @AfterAll
    static void stop() {
        if (harness != null) {
            harness.close();
        }
    }

    // -----------------------------------------------------------------------
    // V11 on an empty database, on the rows of V10, and the image before it
    // -----------------------------------------------------------------------

    @Test
    void v11_applies_to_an_empty_database() throws SQLException {
        String empty = harness.freshDatabase("store_line_v11_empty", MIGRATOR);
        harness.migrateLineTo(empty, MIGRATOR, MIGRATOR_PASSWORD, LINE, "11",
            new TenantMigrationCallback());
        try (Connection c = harness.adminConnection(empty)) {
            assertThat(scalar(c, "SELECT string_agg(version, ',' ORDER BY installed_rank) FROM "
                    + "dispatch.flyway_schema_history WHERE success AND version IS NOT NULL"))
                .as("the eleven migrations of the line, in their order")
                .isEqualTo("1,2,3,4,5,6,7,8,9,10,11");
            assertThat(columnNames(c, "field_list_element"))
                .contains("node_kind", "member_field_id", "typed_field_id");
            assertThat(columnNames(c, "control_field")).contains("parent_field_id");
            for (String table : CHANGED_TABLES) {
                assertThat(scalar(c, "SELECT count(*) FROM dispatch." + table))
                    .as("V11 writes no row into %s", table).isEqualTo("0");
            }
        }
    }

    @Test
    void v11_runs_over_the_rows_of_v10_and_every_row_satisfies_the_changed_checks_and_keys()
            throws SQLException {
        try (Connection c = harness.adminConnection(url)) {
            assertThat(scalar(c, "SELECT version FROM dispatch.flyway_schema_history "
                    + "WHERE success ORDER BY installed_rank DESC LIMIT 1"))
                .as("the line stands at V11").isEqualTo("11");
            assertThat(rows(c)).as("every row of V10 in its columns of V10, as it was")
                .isEqualTo(rowsBefore);
            assertThat(scalar(c, "SELECT count(*) FROM pg_constraint WHERE conrelid IN ("
                    + regclasses() + ") AND contype IN ('c', 'f') AND NOT convalidated"))
                .as("every check and key of the four tables is validated against every row")
                .isEqualTo("0");
            assertThat(scalar(c, "SELECT count(*) || ' ' || count(*) FILTER (WHERE node_kind = "
                    + "'value' AND member_field_id IS NULL AND parent_element_id IS NULL "
                    + "AND typed_field_id = control_field_id) FROM dispatch.field_list_element"))
                .as("each of the 28 elements of V10 is of kind value, without member, typed by "
                    + "the field of its list")
                .isEqualTo("28 28");
            assertThat(scalar(c, "SELECT count(*) FROM dispatch.field_list_element e WHERE "
                    + "NOT EXISTS (SELECT 1 FROM dispatch.control_field f WHERE f.tenant_id = "
                    + "e.tenant_id AND f.scope_id = e.scope_id AND f.id = e.typed_field_id AND "
                    + "f.type = e.value_type AND f.enumeration_id IS NOT DISTINCT FROM "
                    + "e.enumeration_id)"))
                .as("the moved type and enumeration keys equal the old ones on every element")
                .isEqualTo("0");
            assertThat(scalar(c, "SELECT count(*) || ' ' || count(*) FILTER (WHERE "
                    + "parent_field_id IS NULL) FROM dispatch.control_field"))
                .as("each of the 28 fields of V10 stands at the top").isEqualTo("28 28");
        }
    }

    @Test
    void a_write_in_the_form_of_v10_is_taken_after_v11() throws SQLException {
        try (Connection c = service()) {
            bind(c, TENANT);
            long act = planted.start();
            for (String type : TYPES_OF_V10) {
                long field = id(c, "INSERT INTO dispatch.control_field (tenant_id, scope_id, "
                    + "definition_version_id, name, type, enumeration_id) VALUES (" + at(TENANT)
                    + ", " + planted.version() + ", 'later_" + type + "', '" + type + "', "
                    + enumerationOf(type, planted) + ") RETURNING id");
                assertThat(id(c, "INSERT INTO dispatch.field_value (tenant_id, scope_id, act_id, "
                    + "control_field_id, value_type, enumeration_id, " + columnOf(type)
                    + ") VALUES (" + at(TENANT) + ", " + act + ", " + field + ", '" + type
                    + "', " + enumerationOf(type, planted) + ", " + valueOf(type, planted, 0)
                    + ") RETURNING id")).as("a value of the type %s", type).isPositive();
                long many = id(c, "INSERT INTO dispatch.control_field (tenant_id, scope_id, "
                    + "definition_version_id, name, type, enumeration_id, many) VALUES ("
                    + at(TENANT) + ", " + planted.version() + ", 'later_" + type + "_list', '"
                    + type + "', " + enumerationOf(type, planted) + ", true) RETURNING id");
                long list = id(c, "INSERT INTO dispatch.field_list (tenant_id, scope_id, act_id, "
                    + "control_field_id, value_type) VALUES (" + at(TENANT) + ", " + act + ", "
                    + many + ", '" + type + "') RETURNING id");
                long element = id(c, "INSERT INTO dispatch.field_list_element (tenant_id, "
                    + "scope_id, field_list_id, control_field_id, ordinal, value_type, "
                    + "enumeration_id, " + columnOf(type) + ") VALUES (" + at(TENANT) + ", "
                    + list + ", " + many + ", 0, '" + type + "', " + enumerationOf(type, planted)
                    + ", " + valueOf(type, planted, 0) + ") RETURNING id");
                assertThat(scalar(c, "SELECT node_kind || ' ' || coalesce(member_field_id::text, "
                        + "'-') || ' ' || (typed_field_id = control_field_id)::text FROM "
                        + "dispatch.field_list_element WHERE id = " + element))
                    .as("an element of the type %s written as V10 writes it", type)
                    .isEqualTo("value - true");
            }
            c.rollback();
        }
    }

    // -----------------------------------------------------------------------
    // Annex A1, row by row, as the catalogue holds it
    // -----------------------------------------------------------------------

    @Test
    void control_field_carries_a_parent_of_its_own_version_before_it_and_a_name_per_parent()
            throws SQLException {
        try (Connection c = harness.adminConnection(url)) {
            assertThat(column(c, "control_field", "parent_field_id")).isEqualTo("bigint YES none");
            assertThat(keysOn(c, "control_field")).as("the key onto a field of the same version")
                .contains("(tenant_id, scope_id, definition_version_id, parent_field_id) -> "
                    + "control_field (tenant_id, scope_id, definition_version_id, id)");
            assertThat(scalar(c, "SELECT count(*) FROM pg_constraint WHERE conrelid = "
                    + "'dispatch.control_field'::regclass AND conname = "
                    + "'uq_control_field_version_name'"))
                .as("the uniqueness of (version, name) is gone").isEqualTo("0");
            assertThat(index(c, "uq_control_field_version_parent_name"))
                .as("replaced by a unique index on the version, the folded parent and the name")
                .isEqualTo("control_field unique tenant_id,scope_id,definition_version_id,"
                    + "<expression>,name");
            String types = definition(c, "ck_control_field_type");
            for (String type : List.of("boolean", "number", "date", "text", "choice", "ref",
                    "secret_ref", "record", "versioned_ref")) {
                assertThat(types).as("ck_control_field_type takes %s", type)
                    .contains("'" + type + "'::text");
            }
        }
    }

    @Test
    void field_value_and_field_list_take_the_types_of_stage_two() throws SQLException {
        try (Connection c = harness.adminConnection(url)) {
            for (String check : List.of("ck_field_value_value_type", "ck_field_value_typed_value",
                    "ck_field_list_value_type", "ck_field_list_element_value_type")) {
                String definition = definition(c, check);
                for (String type : TYPES_OF_V10) {
                    assertThat(definition).as("%s keeps %s", check, type)
                        .contains("'" + type + "'::text");
                }
                assertThat(definition).as("%s takes versioned_ref", check)
                    .contains("'versioned_ref'::text");
            }
            assertThat(definition(c, "ck_field_value_value_type"))
                .as("a record is never a field value (D2)").doesNotContain("'record'");
            assertThat(definition(c, "ck_field_list_value_type")).contains("'record'::text");
            assertThat(definition(c, "ck_field_list_element_value_type"))
                .contains("'record'::text");
            assertThat(index(c, "idx_field_list_control_field_act"))
                .as("the index for the read of a record in force (D5)")
                .isEqualTo("field_list plain tenant_id,scope_id,control_field_id,act_id");
        }
        try (Connection c = service()) {
            bind(c, TENANT);
            Records r = records(c, planted);
            long pinnedTop = id(c, "INSERT INTO dispatch.control_field (tenant_id, scope_id, "
                + "definition_version_id, name, type) VALUES (" + at(TENANT) + ", "
                + planted.version() + ", 'pinned_top', 'versioned_ref') RETURNING id");
            assertThat(fieldValue(c, pinnedTop, "versioned_ref", "text_value",
                    "'https://example.org/item/7@3'"))
                .as("a versioned_ref held in text_value").isPositive();
            exec(c, "SAVEPOINT before");
            assertThatThrownBy(() -> fieldValue(c, pinnedTop, "versioned_ref", "number_value", "3"))
                .as("a versioned_ref whose set column is not text_value")
                .satisfies(refusedWith(CHECK_VIOLATION, "ck_field_value_typed_value"));
            exec(c, "ROLLBACK TO SAVEPOINT before");
            assertThat(recordList(c, planted, r)).as("a list of type record").isPositive();
            c.rollback();
        }
    }

    @Test
    void field_list_element_carries_kind_member_and_the_type_of_its_declaration()
            throws SQLException {
        try (Connection c = harness.adminConnection(url)) {
            assertThat(column(c, "field_list_element", "node_kind"))
                .isEqualTo("text NO 'value'::text");
            assertThat(column(c, "field_list_element", "member_field_id"))
                .isEqualTo("bigint YES none");
            assertThat(scalar(c, "SELECT data_type || ' ' || is_generated || ' ' || "
                    + "generation_expression FROM information_schema.columns WHERE table_schema = "
                    + "'dispatch' AND table_name = 'field_list_element' AND column_name = "
                    + "'typed_field_id'"))
                .isEqualTo("bigint ALWAYS COALESCE(member_field_id, control_field_id)");
            assertThat(scalar(c, "SELECT attgenerated::text FROM pg_attribute WHERE attrelid = "
                    + "'dispatch.field_list_element'::regclass AND attname = 'typed_field_id'"))
                .as("stored, so that a key can stand on it").isEqualTo("s");
            assertThat(keysOn(c, "field_list_element"))
                .as("the type and enumeration keys stand on typed_field_id, and on the field of "
                    + "the list no more")
                .contains("(tenant_id, scope_id, typed_field_id, value_type) -> control_field "
                        + "(tenant_id, scope_id, id, type)",
                    "(tenant_id, scope_id, typed_field_id, enumeration_id) -> control_field "
                        + "(tenant_id, scope_id, id, enumeration_id)")
                .doesNotContain("(tenant_id, scope_id, control_field_id, value_type) -> "
                        + "control_field (tenant_id, scope_id, id, type)",
                    "(tenant_id, scope_id, control_field_id, enumeration_id) -> control_field "
                        + "(tenant_id, scope_id, id, enumeration_id)");
            assertThat(index(c, "uq_field_list_element_choice_parent"))
                .isEqualTo("field_list_element unique tenant_id,scope_id,field_list_id,"
                    + "parent_element_id,choice_value_id");
            assertThat(index(c, "uq_field_list_element_ref_parent"))
                .isEqualTo("field_list_element unique tenant_id,scope_id,field_list_id,"
                    + "parent_element_id,<expression>");
            assertThat(scalar(c, "SELECT indexdef FROM pg_indexes WHERE schemaname = 'dispatch' "
                    + "AND indexname = 'uq_field_list_element_ref_parent'"))
                .as("the ref under a parent by the SHA-256 digest of REA-0026 D19")
                .contains("sha256((replace(text_value, '\\'::text, '\\\\'::text))::bytea)")
                .contains("parent_element_id IS NOT NULL");
        }
    }

    @Test
    void no_check_key_or_index_names_versioned_ref_or_record_beyond_the_type_checks()
            throws SQLException {
        try (Connection c = harness.adminConnection(url)) {
            assertThat(strings(c, "SELECT t.relname || ' ' || k.conname FROM pg_constraint k "
                    + "JOIN pg_class t ON t.oid = k.conrelid WHERE k.connamespace = "
                    + "'dispatch'::regnamespace AND (pg_get_constraintdef(k.oid) LIKE "
                    + "'%versioned_ref%' OR pg_get_constraintdef(k.oid) LIKE '%''record''%') "
                    + "ORDER BY 1"))
                .as("the type checks, and the kind of an element A1 names, and nothing else")
                .containsExactly(
                    "control_field ck_control_field_type",
                    "field_list ck_field_list_value_type",
                    "field_list_element ck_field_list_element_node_kind",
                    "field_list_element ck_field_list_element_typed_value",
                    "field_list_element ck_field_list_element_value_type",
                    "field_value ck_field_value_typed_value",
                    "field_value ck_field_value_value_type");
            assertThat(strings(c, "SELECT indexname FROM pg_indexes WHERE schemaname = "
                    + "'dispatch' AND (indexdef LIKE '%versioned_ref%' OR indexdef LIKE "
                    + "'%record%')"))
                .as("no index on a type of the enterprise part (D4)").isEmpty();
        }
    }

    @Test
    void instance_field_member_is_unchanged() throws SQLException {
        try (Connection c = harness.adminConnection(url)) {
            assertThat(shape(c, "instance_field_member"))
                .as("its columns, constraints and indexes as V10 left them (D5)")
                .isEqualTo(memberShapeBefore);
            assertThat(definition(c, "ck_instance_field_member_value_type"))
                .doesNotContain("record").doesNotContain("versioned_ref");
        }
    }

    // -----------------------------------------------------------------------
    // Tenancy and grants of the four tables, read under the runtime role
    // -----------------------------------------------------------------------

    @Test
    void the_four_tables_keep_forced_security_their_policy_and_exactly_their_grants()
            throws SQLException {
        try (Connection c = service()) {
            assertThat(strings(c, "SELECT relname || ' ' || relrowsecurity::text::char(1) || ' ' "
                    + "|| relforcerowsecurity::text::char(1) FROM pg_class WHERE relnamespace = "
                    + "'dispatch'::regnamespace AND relname IN " + inList() + " ORDER BY 1"))
                .containsExactly("control_field t t", "field_list t t", "field_list_element t t",
                    "field_value t t");
            assertThat(policies(c)).as("one policy each, in the form of V3, as before V11")
                .isEqualTo(policiesBefore)
                .containsExactly(
                    "control_field control_field_tenant_isolation " + PREDICATE + " " + PREDICATE,
                    "field_list field_list_tenant_isolation " + PREDICATE + " " + PREDICATE,
                    "field_list_element field_list_element_tenant_isolation " + PREDICATE + " "
                        + PREDICATE,
                    "field_value field_value_tenant_isolation " + PREDICATE + " " + PREDICATE);
            assertThat(tableGrants(c)).as("SELECT and INSERT on each, as before V11, no more")
                .isEqualTo(grantsBefore)
                .isEqualTo(Map.of("control_field", Set.of("SELECT", "INSERT"),
                    "field_value", Set.of("SELECT", "INSERT"),
                    "field_list", Set.of("SELECT", "INSERT"),
                    "field_list_element", Set.of("SELECT", "INSERT")));
            assertThat(strings(c, "SELECT table_name || ' ' || column_name FROM "
                    + "information_schema.role_column_grants WHERE grantee = '" + SERVICE_ROLE
                    + "' AND table_schema = 'dispatch' AND privilege_type = 'UPDATE' AND "
                    + "table_name IN " + inList()))
                .as("UPDATE on no column of the four tables").isEmpty();
            bind(c, TENANT);
            Records r = records(c, planted);
            for (String statement : List.of(
                    "UPDATE dispatch.control_field SET parent_field_id = NULL WHERE id = "
                        + r.name(),
                    "UPDATE dispatch.field_list_element SET node_kind = node_kind",
                    "DELETE FROM dispatch.control_field WHERE id = " + r.name())) {
                exec(c, "SAVEPOINT before");
                assertThatThrownBy(() -> count(c, statement)).as(statement)
                    .satisfies(refusedWith(INSUFFICIENT_PRIVILEGE, "permission denied"));
                exec(c, "ROLLBACK TO SAVEPOINT before");
            }
            c.rollback();
        }
    }

    @Test
    void under_a_bound_tenant_the_records_of_another_stay_out_of_reach() throws SQLException {
        try (Connection c = harness.adminConnection(url)) {
            c.setAutoCommit(false);
            try {
                Records own = records(c, planted);
                tree(c, planted, own);
                Records foreign = records(c, otherPlanted);
                tree(c, otherPlanted, foreign);
                exec(c, "SET ROLE " + SERVICE_ROLE);
                bind(c, TENANT);
                assertThat(strings(c, "SELECT DISTINCT tenant_id::text FROM dispatch.control_field "
                        + "WHERE parent_field_id IS NOT NULL"))
                    .as("the members the runtime role bound to the first tenant reads")
                    .containsExactly(TENANT.toString());
                assertThat(strings(c, "SELECT DISTINCT tenant_id::text FROM "
                        + "dispatch.field_list_element WHERE member_field_id IS NOT NULL"))
                    .as("the elements under a parent it reads").containsExactly(TENANT.toString());
                exec(c, "SAVEPOINT before");
                assertThatThrownBy(() -> id(c, "INSERT INTO dispatch.control_field (tenant_id, "
                        + "scope_id, definition_version_id, name, type, parent_field_id) VALUES ("
                        + at(OTHER_TENANT) + ", " + otherPlanted.version() + ", 'street', 'text', "
                        + foreign.contact() + ") RETURNING id"))
                    .as("nor is a member written into the other tenant")
                    .satisfies(refusedWith(INSUFFICIENT_PRIVILEGE, "row-level security"));
                exec(c, "ROLLBACK TO SAVEPOINT before");
                exec(c, "RESET ROLE");
                assertThat(strings(c, "SELECT DISTINCT tenant_id::text FROM "
                        + "dispatch.field_list_element WHERE member_field_id IS NOT NULL "
                        + "ORDER BY 1"))
                    .as("RED STATE, observed: where no policy binds, both tenants' elements are "
                        + "there, so the read above saw the policy, not an empty table")
                    .containsExactly(TENANT.toString(), OTHER_TENANT.toString());
            } finally {
                c.rollback();
            }
        }
    }

    // -----------------------------------------------------------------------
    // Declarations: names per parent, a parent before its child
    // -----------------------------------------------------------------------

    @Test
    void members_of_the_same_name_in_two_records_are_taken() throws SQLException {
        try (Connection c = service()) {
            bind(c, TENANT);
            Records r = records(c, planted);
            assertThat(strings(c, "SELECT p.name || '.' || f.name FROM dispatch.control_field f "
                    + "JOIN dispatch.control_field p ON p.id = f.parent_field_id WHERE f.name = "
                    + "'name' ORDER BY 1"))
                .containsExactly("billing.name", "contact.name");
            assertThat(id(c, "INSERT INTO dispatch.control_field (tenant_id, scope_id, "
                    + "definition_version_id, name, type, parent_field_id) VALUES (" + at(TENANT)
                    + ", " + planted.version() + ", 'text_field', 'text', " + r.contact()
                    + ") RETURNING id"))
                .as("a member named like a field at the top").isPositive();
            c.rollback();
        }
    }

    @Test
    void a_repeated_name_under_one_parent_and_at_the_top_is_refused() throws SQLException {
        String underParent = "INSERT INTO dispatch.control_field (tenant_id, scope_id, "
            + "definition_version_id, name, type, parent_field_id) VALUES (" + at(TENANT) + ", "
            + planted.version() + ", 'name', 'number', %d) RETURNING id";
        String atTop = "INSERT INTO dispatch.control_field (tenant_id, scope_id, "
            + "definition_version_id, name, type) VALUES (" + at(TENANT) + ", "
            + planted.version() + ", 'text_field', 'number') RETURNING id";
        try (Connection c = service()) {
            bind(c, TENANT);
            Records r = records(c, planted);
            exec(c, "SAVEPOINT before");
            assertThatThrownBy(() -> id(c, underParent.formatted(r.contact())))
                .as("a second member name under contact")
                .satisfies(refusedWith(UNIQUE_VIOLATION, "uq_control_field_version_parent_name"));
            exec(c, "ROLLBACK TO SAVEPOINT before");
            assertThatThrownBy(() -> id(c, atTop))
                .as("a second field text_field at the top")
                .satisfies(refusedWith(UNIQUE_VIOLATION, "uq_control_field_version_parent_name"));
            exec(c, "ROLLBACK TO SAVEPOINT before");
            c.rollback();
        }
        try (Connection c = harness.adminConnection(url)) {
            c.setAutoCommit(false);
            try {
                bind(c, TENANT);
                Records r = records(c, planted);
                exec(c, "DROP INDEX dispatch.uq_control_field_version_parent_name");
                assertThat(id(c, underParent.formatted(r.contact())))
                    .as("RED STATE, observed: without the index the same member is taken")
                    .isPositive();
                assertThat(id(c, atTop))
                    .as("RED STATE, observed: and the same field at the top, so nothing of "
                        + "(version, name) is left beside it")
                    .isPositive();
            } finally {
                c.rollback();
            }
        }
    }

    @Test
    void a_parent_of_another_version_or_after_its_child_is_refused() throws SQLException {
        String child = "INSERT INTO dispatch.control_field (id, tenant_id, scope_id, "
            + "definition_version_id, name, type, parent_field_id) OVERRIDING SYSTEM VALUE "
            + "VALUES (" + (FORCED + 1) + ", " + at(TENANT) + ", " + planted.version()
            + ", 'street', 'text', " + (FORCED + 2) + ") RETURNING id";
        String parent = "INSERT INTO dispatch.control_field (id, tenant_id, scope_id, "
            + "definition_version_id, name, type) OVERRIDING SYSTEM VALUE VALUES ("
            + (FORCED + 2) + ", " + at(TENANT) + ", " + planted.version()
            + ", 'address', 'record') RETURNING id";
        try (Connection c = service()) {
            bind(c, TENANT);
            Records r = records(c, planted);
            long later = id(c, "INSERT INTO dispatch.definition_version (tenant_id, scope_id, "
                + "selector_id, version, verdict_required, outcome_required, state) SELECT "
                + "tenant_id, scope_id, selector_id, 2, false, false, 'draft' FROM "
                + "dispatch.definition_version WHERE id = " + planted.version() + " RETURNING id");
            exec(c, "SAVEPOINT before");
            assertThatThrownBy(() -> id(c, "INSERT INTO dispatch.control_field (tenant_id, "
                    + "scope_id, definition_version_id, name, type, parent_field_id) VALUES ("
                    + at(TENANT) + ", " + later + ", 'street', 'text', " + r.contact()
                    + ") RETURNING id"))
                .as("a member whose parent is a field of another version")
                .satisfies(refusedWith(KEY_VIOLATION, "fk_control_field_control_field_parent"));
            exec(c, "ROLLBACK TO SAVEPOINT before");
            assertThat(id(c, parent)).as("the parent, with a forced identity").isPositive();
            assertThatThrownBy(() -> id(c, child))
                .as("a member whose identity is below its parent's")
                .satisfies(refusedWith(CHECK_VIOLATION, "ck_control_field_parent_before"));
            exec(c, "ROLLBACK TO SAVEPOINT before");
            c.rollback();
        }
        try (Connection c = harness.adminConnection(url)) {
            c.setAutoCommit(false);
            try {
                exec(c, "ALTER TABLE dispatch.control_field "
                    + "DROP CONSTRAINT ck_control_field_parent_before");
                id(c, parent);
                assertThat(id(c, child))
                    .as("RED STATE, observed: without the check the child before its parent is "
                        + "taken").isPositive();
            } finally {
                c.rollback();
            }
        }
    }

    // -----------------------------------------------------------------------
    // Elements: the tree of a record
    // -----------------------------------------------------------------------

    @Test
    void a_list_of_two_records_with_an_empty_nested_list_is_written_and_read_in_one_query()
            throws SQLException {
        try (Connection c = service()) {
            bind(c, TENANT);
            Records r = records(c, planted);
            long list = tree(c, planted, r);
            assertThat(read(c, list)).as("the whole list in one query, in the order of the tree")
                .containsExactly(
                    "0 record contact",
                    "0.0 value name Ada",
                    "0.1 list phones",
                    "0.1.0 value phones +49 1",
                    "0.1.1 value phones +49 2",
                    "1 record contact",
                    "1.0 value name Bob",
                    "1.1 list phones");
            c.rollback();
        }
    }

    @Test
    void a_member_of_type_record_marked_many_is_a_list_with_records_under_it() throws SQLException {
        try (Connection c = service()) {
            bind(c, TENANT);
            Records r = records(c, planted);
            long list = tree(c, planted, r);
            long first = element(c, list, "ordinal = 0 AND parent_element_id IS NULL");
            long children = node(c, list, r.contact(), 2, first, r.children(), "list", "record",
                "", "");
            for (int i = 0; i < 2; i++) {
                long child = node(c, list, r.contact(), i, children, r.children(), "record",
                    "record", "", "");
                node(c, list, r.contact(), 0, child, r.label(), "value", "text", "text_value",
                    "'label " + i + "'");
            }
            assertThat(read(c, list)).as("P16: a list of records under a record")
                .containsSubsequence("0.2 list children", "0.2.0 record children",
                    "0.2.0.0 value label label 0", "0.2.1 record children",
                    "0.2.1.0 value label label 1");
            c.rollback();
        }
    }

    @Test
    void an_element_whose_parent_comes_after_it_is_refused() throws SQLException {
        String parent = "INSERT INTO dispatch.field_list_element (id, tenant_id, scope_id, "
            + "field_list_id, control_field_id, ordinal, node_kind, value_type) "
            + "OVERRIDING SYSTEM VALUE VALUES (" + (FORCED + 12) + ", " + at(TENANT) + ", %d, %d, "
            + "5, 'record', 'record') RETURNING id";
        String child = "INSERT INTO dispatch.field_list_element (id, tenant_id, scope_id, "
            + "field_list_id, control_field_id, ordinal, parent_element_id, member_field_id, "
            + "node_kind, value_type, text_value) OVERRIDING SYSTEM VALUE VALUES ("
            + (FORCED + 11) + ", " + at(TENANT) + ", %d, %d, 0, " + (FORCED + 12) + ", %d, "
            + "'value', 'text', 'Eve') RETURNING id";
        try (Connection c = service()) {
            bind(c, TENANT);
            Records r = records(c, planted);
            long list = recordList(c, planted, r);
            assertThat(id(c, parent.formatted(list, r.contact()))).isPositive();
            assertThatThrownBy(() -> id(c, child.formatted(list, r.contact(), r.name())))
                .as("an element whose identity is below its parent's")
                .satisfies(refusedWith(CHECK_VIOLATION, "ck_field_list_element_parent_before"));
            c.rollback();
        }
        try (Connection c = harness.adminConnection(url)) {
            c.setAutoCommit(false);
            try {
                bind(c, TENANT);
                Records r = records(c, planted);
                long list = recordList(c, planted, r);
                exec(c, "ALTER TABLE dispatch.field_list_element "
                    + "DROP CONSTRAINT ck_field_list_element_parent_before");
                id(c, parent.formatted(list, r.contact()));
                assertThat(id(c, child.formatted(list, r.contact(), r.name())))
                    .as("RED STATE, observed: without the check the child before its parent is "
                        + "taken").isPositive();
            } finally {
                c.rollback();
            }
        }
    }

    @Test
    void a_member_of_the_wrong_type_and_a_record_element_of_another_type_are_refused_by_the_key()
            throws SQLException {
        try (Connection c = service()) {
            bind(c, TENANT);
            Records r = records(c, planted);
            long list = tree(c, planted, r);
            long first = element(c, list, "ordinal = 0 AND parent_element_id IS NULL");
            exec(c, "SAVEPOINT before");
            assertThatThrownBy(() -> node(c, list, r.contact(), 5, first, r.name(), "value",
                    "number", "number_value", "1"))
                .as("a number under the member name, which is a text")
                .satisfies(refusedWith(KEY_VIOLATION,
                    "fk_field_list_element_control_field_typed_type"));
            exec(c, "ROLLBACK TO SAVEPOINT before");
            assertThatThrownBy(() -> node(c, list, r.contact(), 5, first, r.name(), "record",
                    "record", "", ""))
                .as("a record element whose declaration, name, is a text")
                .satisfies(refusedWith(KEY_VIOLATION,
                    "fk_field_list_element_control_field_typed_type"));
            exec(c, "ROLLBACK TO SAVEPOINT before");
            c.rollback();
        }
        try (Connection c = harness.adminConnection(url)) {
            c.setAutoCommit(false);
            try {
                bind(c, TENANT);
                Records r = records(c, planted);
                long list = tree(c, planted, r);
                long first = element(c, list, "ordinal = 0 AND parent_element_id IS NULL");
                exec(c, "ALTER TABLE dispatch.field_list_element "
                    + "DROP CONSTRAINT fk_field_list_element_control_field_typed_type");
                assertThat(node(c, list, r.contact(), 5, first, r.name(), "value", "number",
                        "number_value", "1"))
                    .as("RED STATE, observed: without the key on typed_field_id the number "
                        + "under the text is taken").isPositive();
                assertThat(node(c, list, r.contact(), 6, first, r.name(), "record", "record",
                        "", ""))
                    .as("RED STATE, observed: and the record element of another type")
                    .isPositive();
            } finally {
                c.rollback();
            }
        }
    }

    @Test
    void a_value_without_a_value_a_container_with_one_and_an_unknown_kind_are_refused()
            throws SQLException {
        String container = "INSERT INTO dispatch.field_list_element (tenant_id, scope_id, "
            + "field_list_id, control_field_id, ordinal, node_kind, value_type, text_value) "
            + "VALUES (" + at(TENANT) + ", %d, %d, 7, 'record', 'record', 'Mallory') RETURNING id";
        try (Connection c = service()) {
            bind(c, TENANT);
            Records r = records(c, planted);
            long list = tree(c, planted, r);
            long first = element(c, list, "ordinal = 0 AND parent_element_id IS NULL");
            exec(c, "SAVEPOINT before");
            assertThatThrownBy(() -> node(c, list, r.contact(), 5, first, r.name(), "value",
                    "text", "", ""))
                .as("an element of kind value without a value")
                .satisfies(refusedWith(CHECK_VIOLATION, "ck_field_list_element_one_value"));
            exec(c, "ROLLBACK TO SAVEPOINT before");
            assertThatThrownBy(() -> id(c, container.formatted(list, r.contact())))
                .as("an element of kind record with a value")
                .satisfies(refusedWith(CHECK_VIOLATION, "ck_field_list_element_one_value"));
            exec(c, "ROLLBACK TO SAVEPOINT before");
            assertThatThrownBy(() -> node(c, list, r.contact(), 5, first, r.phones(), "set",
                    "text", "", ""))
                .as("an element of a kind A1 does not name")
                .satisfies(refusedWith(CHECK_VIOLATION, "ck_field_list_element_node_kind"));
            exec(c, "ROLLBACK TO SAVEPOINT before");
            assertThatThrownBy(() -> node(c, list, r.contact(), 5, first, r.pinned(), "value",
                    "versioned_ref", "number_value", "3"))
                .as("a versioned_ref element whose set column is not text_value")
                .satisfies(refusedWith(CHECK_VIOLATION, "ck_field_list_element_typed_value"));
            exec(c, "ROLLBACK TO SAVEPOINT before");
            c.rollback();
        }
        try (Connection c = harness.adminConnection(url)) {
            c.setAutoCommit(false);
            try {
                bind(c, TENANT);
                Records r = records(c, planted);
                long list = recordList(c, planted, r);
                exec(c, "ALTER TABLE dispatch.field_list_element "
                    + "DROP CONSTRAINT ck_field_list_element_one_value");
                assertThat(id(c, container.formatted(list, r.contact())))
                    .as("RED STATE, observed: without the check of one value the container with "
                        + "a value is taken, so the typed value check holds kind value alone")
                    .isPositive();
            } finally {
                c.rollback();
            }
        }
    }

    @Test
    void a_nested_element_without_a_member_and_a_top_element_with_one_are_refused()
            throws SQLException {
        try (Connection c = service()) {
            bind(c, TENANT);
            Records r = records(c, planted);
            long list = tree(c, planted, r);
            long first = element(c, list, "ordinal = 0 AND parent_element_id IS NULL");
            exec(c, "SAVEPOINT before");
            assertThatThrownBy(() -> node(c, list, r.contact(), 5, first, null, "record",
                    "record", "", ""))
                .as("an element under a parent without a member")
                .satisfies(refusedWith(CHECK_VIOLATION, "ck_field_list_element_parent_member"));
            exec(c, "ROLLBACK TO SAVEPOINT before");
            assertThatThrownBy(() -> node(c, list, r.contact(), 5, null, r.name(), "value",
                    "text", "text_value", "'Trent'"))
                .as("an element with a member at the top")
                .satisfies(refusedWith(CHECK_VIOLATION, "ck_field_list_element_parent_member"));
            exec(c, "ROLLBACK TO SAVEPOINT before");
            c.rollback();
        }
        try (Connection c = harness.adminConnection(url)) {
            c.setAutoCommit(false);
            try {
                bind(c, TENANT);
                Records r = records(c, planted);
                long list = tree(c, planted, r);
                long first = element(c, list, "ordinal = 0 AND parent_element_id IS NULL");
                exec(c, "ALTER TABLE dispatch.field_list_element "
                    + "DROP CONSTRAINT ck_field_list_element_parent_member");
                assertThat(node(c, list, r.contact(), 5, first, null, "record", "record", "", ""))
                    .as("RED STATE, observed: without the check the element without a member "
                        + "is taken").isPositive();
            } finally {
                c.rollback();
            }
        }
    }

    @Test
    void an_ordinal_twice_under_one_parent_is_refused() throws SQLException {
        try (Connection c = service()) {
            bind(c, TENANT);
            Records r = records(c, planted);
            long list = tree(c, planted, r);
            long first = element(c, list, "ordinal = 0 AND parent_element_id IS NULL");
            assertThatThrownBy(() -> node(c, list, r.contact(), 0, first, r.links(), "list",
                    "ref", "", ""))
                .as("a second member at the place of name")
                .satisfies(refusedWith(UNIQUE_VIOLATION, "uq_field_list_element_ordinal"));
            c.rollback();
        }
    }

    @Test
    void a_choice_or_a_ref_twice_under_one_parent_is_refused_and_taken_under_another()
            throws SQLException {
        try (Connection c = service()) {
            bind(c, TENANT);
            Records r = records(c, planted);
            long list = tree(c, planted, r);
            Containers own = containers(c, list, r, "ordinal = 0 AND parent_element_id IS NULL");
            Containers next = containers(c, list, r, "ordinal = 1 AND parent_element_id IS NULL");
            choice(c, list, r, own.levels(), 0, planted.high());
            ref(c, list, r, own.links(), 0, "'https://example.org/item/9'");
            exec(c, "SAVEPOINT before");
            assertThatThrownBy(() -> choice(c, list, r, own.levels(), 1, planted.high()))
                .as("the same choice twice under one parent")
                .satisfies(refusedWith(UNIQUE_VIOLATION, "uq_field_list_element_choice_parent"));
            exec(c, "ROLLBACK TO SAVEPOINT before");
            assertThatThrownBy(() -> ref(c, list, r, own.links(), 1,
                    "'https://example.org/item/9'"))
                .as("the same ref twice under one parent")
                .satisfies(refusedWith(UNIQUE_VIOLATION, "uq_field_list_element_ref_parent"));
            exec(c, "ROLLBACK TO SAVEPOINT before");
            assertThat(choice(c, list, r, own.levels(), 1, planted.low()))
                .as("another choice under the same parent").isPositive();
            assertThat(choice(c, list, r, next.levels(), 0, planted.high()))
                .as("the same choice under another parent").isPositive();
            assertThat(ref(c, list, r, next.links(), 0, "'https://example.org/item/9'"))
                .as("the same ref under another parent").isPositive();
            long first = element(c, list, "ordinal = 0 AND parent_element_id IS NULL");
            for (int ordinal = 5; ordinal <= 6; ordinal++) {
                assertThat(node(c, list, r.contact(), ordinal, first, r.pinned(), "value",
                        "versioned_ref", "text_value", "'https://example.org/item/7@3'"))
                    .as("the same versioned_ref twice under one parent: the store holds no rule "
                        + "of an enterprise type (D4, D6)").isPositive();
            }
            c.rollback();
        }
        try (Connection c = harness.adminConnection(url)) {
            c.setAutoCommit(false);
            try {
                bind(c, TENANT);
                Records r = records(c, planted);
                long list = tree(c, planted, r);
                Containers own = containers(c, list, r,
                    "ordinal = 0 AND parent_element_id IS NULL");
                choice(c, list, r, own.levels(), 0, planted.high());
                ref(c, list, r, own.links(), 0, "'https://example.org/item/9'");
                exec(c, "DROP INDEX dispatch.uq_field_list_element_choice_parent");
                exec(c, "DROP INDEX dispatch.uq_field_list_element_ref_parent");
                assertThat(choice(c, list, r, own.levels(), 1, planted.high()))
                    .as("RED STATE, observed: without its index the same choice is taken twice")
                    .isPositive();
                assertThat(ref(c, list, r, own.links(), 1, "'https://example.org/item/9'"))
                    .as("RED STATE, observed: and the same ref").isPositive();
            } finally {
                c.rollback();
            }
        }
    }

    @Test
    void a_member_of_another_record_under_a_record_element_is_taken_by_the_store()
            throws SQLException {
        try (Connection c = service()) {
            bind(c, TENANT);
            Records r = records(c, planted);
            long list = tree(c, planted, r);
            long first = element(c, list, "ordinal = 0 AND parent_element_id IS NULL");
            assertThat(node(c, list, r.contact(), 5, first, r.billingName(), "value", "text",
                    "text_value", "'Oscar'"))
                .as("P12: the member name of billing under a contact; the enterprise check "
                    + "refuses it before the write, the store does not (D6)")
                .isPositive();
            c.rollback();
        }
    }

    // -----------------------------------------------------------------------
    // The precondition
    // -----------------------------------------------------------------------

    @Test
    void v11_stops_with_kd004_and_writes_nothing_where_an_element_has_a_parent()
            throws SQLException {
        String stop = harness.freshDatabase("store_line_v11_stop", MIGRATOR);
        harness.migrateLineTo(stop, MIGRATOR, MIGRATOR_PASSWORD, LINE, "10",
            new TenantMigrationCallback());
        try (Connection c = harness.adminConnection(stop)) {
            fill(c, TENANT);
        }
        try (Connection m = DriverManager.getConnection(stop, MIGRATOR, MIGRATOR_PASSWORD)) {
            exec(m, "SELECT set_config('app.tenant_id', '" + OTHER_TENANT + "', false)");
            Planted other = fill(m, OTHER_TENANT);
            long parent = id(m, "SELECT id FROM dispatch.field_list_element WHERE field_list_id = "
                + other.textList() + " AND ordinal = 0");
            id(m, "INSERT INTO dispatch.field_list_element (tenant_id, scope_id, field_list_id, "
                + "control_field_id, ordinal, parent_element_id, value_type, text_value) VALUES ("
                + at(OTHER_TENANT) + ", " + other.textList() + ", " + other.textField()
                + ", 0, " + parent + ", 'text', 'nested secret') RETURNING id");
        }
        List<String> rowsThen;
        List<String> schemaThen;
        try (Connection c = harness.adminConnection(stop)) {
            rowsThen = rows(c);
            schemaThen = schema(c);
            assertThat(scalar(c, "SELECT count(*) FROM dispatch.field_list_element WHERE "
                    + "parent_element_id IS NOT NULL AND tenant_id = '" + TENANT + "'"))
                .as("the tenant the callback binds holds no element with a parent").isEqualTo("0");
        }
        assertThatThrownBy(() -> harness.migrateLine(stop, MIGRATOR, MIGRATOR_PASSWORD, LINE,
                new TenantMigrationCallback()))
            .as("V11 stops on the element of the tenant it is not bound to")
            .satisfies(stoppedWith(PRECONDITION));
        try (Connection c = harness.adminConnection(stop)) {
            assertThat(scalar(c, "SELECT max(version::int)::text FROM "
                    + "dispatch.flyway_schema_history WHERE success AND version IS NOT NULL"))
                .as("the line stands at V10").isEqualTo("10");
            assertThat(rows(c)).as("every row as before").isEqualTo(rowsThen);
            assertThat(schema(c)).as("every column, constraint and index as before")
                .isEqualTo(schemaThen);
            assertThat(columnNames(c, "field_list_element"))
                .as("no column of V11 on field_list_element").contains("parent_element_id")
                .doesNotContain("node_kind", "member_field_id", "typed_field_id");
            assertThat(columnNames(c, "control_field")).doesNotContain("parent_field_id");
            assertThat(strings(c, "SELECT indexname FROM pg_indexes WHERE schemaname = "
                    + "'dispatch' AND indexname IN ('uq_control_field_version_name', "
                    + "'uq_control_field_version_parent_name', 'idx_field_list_control_field_act')"))
                .as("the uniqueness of V3 stands, no index of V11 does")
                .containsExactly("uq_control_field_version_name");
        }
    }

    // -----------------------------------------------------------------------

    /** The containers levels and links under a record element. */
    private record Containers(long levels, long links) {
    }

    /**
     * The declarations of two records on the version of a tenant, as
     * {@link Records} names them, each member after its parent.
     */
    private static Records records(Connection c, Planted p) throws SQLException {
        long contact = declare(c, p, "contact", "record", null, false, null);
        long name = declare(c, p, "name", "text", contact, false, null);
        long phones = declare(c, p, "phones", "text", contact, true, null);
        long children = declare(c, p, "children", "record", contact, true, null);
        long label = declare(c, p, "label", "text", children, false, null);
        long levels = declare(c, p, "levels", "choice", contact, true, p.levels());
        long links = declare(c, p, "links", "ref", contact, true, null);
        long pinned = declare(c, p, "pinned", "versioned_ref", contact, false, null);
        long billing = declare(c, p, "billing", "record", null, false, null);
        long billingName = declare(c, p, "name", "text", billing, false, null);
        return new Records(contact, name, phones, children, label, levels, links, pinned,
            billing, billingName);
    }

    private static long declare(Connection c, Planted p, String name, String type, Long parent,
                                boolean many, Long enumeration) throws SQLException {
        return id(c, "INSERT INTO dispatch.control_field (tenant_id, scope_id, "
            + "definition_version_id, name, type, enumeration_id, many, parent_field_id) VALUES ("
            + at(p.tenant()) + ", " + p.version() + ", '" + name + "', '" + type + "', "
            + enumeration + ", " + many + ", " + parent + ") RETURNING id");
    }

    /** The list of the record field contact on the start act. */
    private static long recordList(Connection c, Planted p, Records r) throws SQLException {
        return id(c, "INSERT INTO dispatch.field_list (tenant_id, scope_id, act_id, "
            + "control_field_id, value_type) VALUES (" + at(p.tenant()) + ", " + p.start() + ", "
            + r.contact() + ", 'record') RETURNING id");
    }

    /**
     * Two records of contact: Ada with the phones +49 1 and +49 2, and Bob
     * with an empty list of phones. Returns the list.
     */
    private static long tree(Connection c, Planted p, Records r) throws SQLException {
        long list = recordList(c, p, r);
        String[][] people = {{"Ada", "+49 1", "+49 2"}, {"Bob"}};
        for (int i = 0; i < people.length; i++) {
            long person = node(c, p.tenant(), list, r.contact(), i, null, null, "record",
                "record", "", "");
            node(c, p.tenant(), list, r.contact(), 0, person, r.name(), "value", "text",
                "text_value", "'" + people[i][0] + "'");
            long phones = node(c, p.tenant(), list, r.contact(), 1, person, r.phones(), "list",
                "text", "", "");
            for (int k = 1; k < people[i].length; k++) {
                node(c, p.tenant(), list, r.contact(), k - 1, phones, r.phones(), "value", "text",
                    "text_value", "'" + people[i][k] + "'");
            }
        }
        return list;
    }

    /** The containers levels and links under the record element the condition picks. */
    private static Containers containers(Connection c, long list, Records r, String which)
            throws SQLException {
        long person = element(c, list, which);
        long levels = node(c, list, r.contact(), 3, person, r.levels(), "list", "choice",
            "enumeration_id", String.valueOf(planted.levels()));
        long links = node(c, list, r.contact(), 4, person, r.links(), "list", "ref", "", "");
        return new Containers(levels, links);
    }

    private static long choice(Connection c, long list, Records r, long parent, int ordinal,
                               long value) throws SQLException {
        return node(c, list, r.contact(), ordinal, parent, r.levels(), "value", "choice",
            "enumeration_id, choice_value_id", planted.levels() + ", " + value);
    }

    private static long ref(Connection c, long list, Records r, long parent, int ordinal,
                            String value) throws SQLException {
        return node(c, list, r.contact(), ordinal, parent, r.links(), "value", "ref",
            "text_value", value);
    }

    /** An element of the first tenant. */
    private static long node(Connection c, long list, long field, int ordinal, Long parent,
                             Long member, String kind, String type, String columns,
                             String values) throws SQLException {
        return node(c, TENANT, list, field, ordinal, parent, member, kind, type, columns, values);
    }

    /** An element; columns and values are empty for an element without a value. */
    private static long node(Connection c, UUID tenant, long list, long field, int ordinal,
                             Long parent, Long member, String kind, String type, String columns,
                             String values) throws SQLException {
        return id(c, "INSERT INTO dispatch.field_list_element (tenant_id, scope_id, "
            + "field_list_id, control_field_id, ordinal, parent_element_id, member_field_id, "
            + "node_kind, value_type" + (columns.isEmpty() ? "" : ", " + columns) + ") VALUES ("
            + at(tenant) + ", " + list + ", " + field + ", " + ordinal + ", " + parent + ", "
            + member + ", '" + kind + "', '" + type + "'" + (values.isEmpty() ? "" : ", " + values)
            + ") RETURNING id");
    }

    private static long element(Connection c, long list, String which) throws SQLException {
        return id(c, "SELECT id FROM dispatch.field_list_element WHERE field_list_id = " + list
            + " AND " + which);
    }

    /**
     * A list read in one query, one line per element in the order of the
     * tree: its path of ordinals, its kind, the name of its declaration and
     * its text, if it holds one.
     */
    private static List<String> read(Connection c, long list) throws SQLException {
        return strings(c, """
            WITH RECURSIVE tree (id, path, node_kind, typed_field_id, text_value) AS (
                SELECT e.id, ARRAY[e.ordinal], e.node_kind, e.typed_field_id, e.text_value
                  FROM dispatch.field_list_element e
                 WHERE e.field_list_id = %d AND e.parent_element_id IS NULL
                UNION ALL
                SELECT e.id, t.path || e.ordinal, e.node_kind, e.typed_field_id, e.text_value
                  FROM dispatch.field_list_element e
                  JOIN tree t ON e.parent_element_id = t.id
                 WHERE e.field_list_id = %d)
            SELECT array_to_string(t.path, '.') || ' ' || t.node_kind || ' ' || f.name
                   || coalesce(' ' || t.text_value, '')
              FROM tree t JOIN dispatch.control_field f ON f.id = t.typed_field_id
             ORDER BY t.path""".formatted(list, list));
    }

    /**
     * The rows an image before V11 writes, in one tenant: a selector with one
     * active version; on it an enumeration and, for every type of V10, a field
     * with a value on the start act and a field marked many with a list of two
     * elements and their members; a sent task and a draft.
     */
    private static Planted fill(Connection c, UUID tenant) throws SQLException {
        long selector = id(c, "INSERT INTO dispatch.selector (tenant_id, scope_id, name) VALUES ("
            + at(tenant) + ", 'alpha') RETURNING id");
        long version = id(c, "INSERT INTO dispatch.definition_version (tenant_id, scope_id, "
            + "selector_id, version, verdict_required, outcome_required, state) VALUES ("
            + at(tenant) + ", " + selector + ", 1, false, false, 'active') RETURNING id");
        long levels = id(c, "INSERT INTO dispatch.enumeration (tenant_id, scope_id, "
            + "definition_version_id, name) VALUES (" + at(tenant) + ", " + version
            + ", 'level') RETURNING id");
        long high = id(c, "INSERT INTO dispatch.enumeration_value (tenant_id, scope_id, "
            + "enumeration_id, value, ordinal) VALUES (" + at(tenant) + ", " + levels
            + ", 'high', 1) RETURNING id");
        long low = id(c, "INSERT INTO dispatch.enumeration_value (tenant_id, scope_id, "
            + "enumeration_id, value, ordinal) VALUES (" + at(tenant) + ", " + levels
            + ", 'low', 2) RETURNING id");
        long instance = id(c, "INSERT INTO dispatch.instance (tenant_id, scope_id, selector_id, "
            + "number, definition_version_id, title) VALUES (" + at(tenant) + ", " + selector
            + ", 1, " + version + ", 'an instance') RETURNING id");
        long start = id(c, "INSERT INTO dispatch.act (tenant_id, scope_id, instance_id, "
            + "sequence, kind, actor_subject, at, to_state) VALUES (" + at(tenant) + ", "
            + instance + ", 1, 'start', 'probe-subject', now(), 'running') RETURNING id");
        Planted p = new Planted(tenant, version, instance, start, levels, high, low, 0, 0);
        long textField = 0;
        long textList = 0;
        for (String type : TYPES_OF_V10) {
            long field = id(c, "INSERT INTO dispatch.control_field (tenant_id, scope_id, "
                + "definition_version_id, name, type, enumeration_id) VALUES (" + at(tenant)
                + ", " + version + ", '" + type + "_field', '" + type + "', "
                + enumerationOf(type, p) + ") RETURNING id");
            id(c, "INSERT INTO dispatch.field_value (tenant_id, scope_id, act_id, "
                + "control_field_id, value_type, enumeration_id, " + columnOf(type) + ") VALUES ("
                + at(tenant) + ", " + start + ", " + field + ", '" + type + "', "
                + enumerationOf(type, p) + ", " + valueOf(type, p, 0) + ") RETURNING id");
            long many = id(c, "INSERT INTO dispatch.control_field (tenant_id, scope_id, "
                + "definition_version_id, name, type, enumeration_id, many) VALUES ("
                + at(tenant) + ", " + version + ", '" + type + "_list', '" + type + "', "
                + enumerationOf(type, p) + ", true) RETURNING id");
            long list = id(c, "INSERT INTO dispatch.field_list (tenant_id, scope_id, act_id, "
                + "control_field_id, value_type) VALUES (" + at(tenant) + ", " + start + ", "
                + many + ", '" + type + "') RETURNING id");
            for (int ordinal = 0; ordinal < 2; ordinal++) {
                id(c, "INSERT INTO dispatch.field_list_element (tenant_id, scope_id, "
                    + "field_list_id, control_field_id, ordinal, value_type, enumeration_id, "
                    + columnOf(type) + ") VALUES (" + at(tenant) + ", " + list + ", " + many
                    + ", " + ordinal + ", '" + type + "', " + enumerationOf(type, p) + ", "
                    + valueOf(type, p, ordinal) + ") RETURNING id");
                id(c, "INSERT INTO dispatch.instance_field_member (tenant_id, scope_id, "
                    + "instance_id, control_field_id, field_list_id, ordinal, value_type, "
                    + columnOf(type) + ", selector_id, instance_number, field_name) VALUES ("
                    + at(tenant) + ", " + instance + ", " + many + ", " + list + ", " + ordinal
                    + ", '" + type + "', " + valueOf(type, p, ordinal) + ", " + selector
                    + ", 1, '" + type + "_list') RETURNING id");
            }
            if ("text".equals(type)) {
                textField = many;
                textList = list;
            }
        }
        id(c, "INSERT INTO dispatch.task (tenant_id, scope_id, instance_id, sub, state, "
            + "selector_id, instance_number) VALUES (" + at(tenant) + ", " + instance + ", 1, "
            + "'open', " + selector + ", 1) RETURNING id");
        id(c, "INSERT INTO dispatch.task (tenant_id, scope_id, instance_id, sub, selector_id, "
            + "instance_number) VALUES (" + at(tenant) + ", " + instance + ", 2, " + selector
            + ", 1) RETURNING id");
        return new Planted(tenant, version, instance, start, levels, high, low, textField,
            textList);
    }

    private static String columnOf(String type) {
        return switch (type) {
            case "boolean" -> "boolean_value";
            case "number" -> "number_value";
            case "date" -> "date_value";
            case "choice" -> "choice_value_id";
            default -> "text_value";
        };
    }

    /** The first or the second value of a type. */
    private static String valueOf(String type, Planted p, int which) {
        return switch (type) {
            case "boolean" -> which == 0 ? "true" : "false";
            case "number" -> String.valueOf(3 + which);
            case "date" -> "DATE '2031-03-0" + (4 + which) + "'";
            case "choice" -> String.valueOf(which == 0 ? p.high() : p.low());
            case "ref" -> "'https://example.org/item/" + (7 + which) + "'";
            case "secret_ref" -> "'vault/payroll-" + which + "'";
            default -> "'a text " + which + "'";
        };
    }

    private static String enumerationOf(String type, Planted p) {
        return "choice".equals(type) ? String.valueOf(p.levels()) : "NULL";
    }

    /** Every row of the tables V11 changes or reads, in their columns of V10. */
    private static List<String> rows(Connection c) throws SQLException {
        List<String> rows = new ArrayList<>();
        rows.addAll(strings(c, "SELECT concat_ws(' ', id, tenant_id, definition_version_id, "
            + "name, type, enumeration_id, many) FROM dispatch.control_field ORDER BY id"));
        rows.addAll(strings(c, "SELECT concat_ws(' ', id, tenant_id, act_id, control_field_id, "
            + "value_type, enumeration_id, boolean_value, number_value, date_value, text_value, "
            + "choice_value_id) FROM dispatch.field_value ORDER BY id"));
        rows.addAll(strings(c, "SELECT concat_ws(' ', id, tenant_id, act_id, control_field_id, "
            + "value_type) FROM dispatch.field_list ORDER BY id"));
        rows.addAll(strings(c, "SELECT concat_ws(' ', id, tenant_id, field_list_id, "
            + "control_field_id, ordinal, parent_element_id, value_type, enumeration_id, "
            + "boolean_value, number_value, date_value, text_value, choice_value_id) FROM "
            + "dispatch.field_list_element ORDER BY id"));
        rows.addAll(strings(c, "SELECT concat_ws(' ', id, tenant_id, instance_id, "
            + "control_field_id, field_list_id, ordinal, value_type, boolean_value, number_value, "
            + "date_value, text_value, choice_value_id, field_name) FROM "
            + "dispatch.instance_field_member ORDER BY id"));
        rows.addAll(strings(c, "SELECT concat_ws(' ', id, tenant_id, selector_id, version, state, "
            + "activated_at, left_force_at) FROM dispatch.definition_version ORDER BY id"));
        rows.addAll(strings(c, "SELECT concat_ws(' ', id, tenant_id, state, sub, selector_id, "
            + "instance_number) FROM dispatch.task ORDER BY id"));
        return rows;
    }

    /** Every column, constraint and index of the schema, one line each. */
    private static List<String> schema(Connection c) throws SQLException {
        List<String> schema = new ArrayList<>();
        schema.addAll(strings(c, "SELECT table_name || '.' || column_name || ' ' || data_type "
            + "|| ' ' || is_nullable || ' ' || coalesce(column_default, 'none') FROM "
            + "information_schema.columns WHERE table_schema = 'dispatch' ORDER BY 1"));
        schema.addAll(strings(c, "SELECT t.relname || ' ' || k.conname || ' ' || "
            + "pg_get_constraintdef(k.oid) FROM pg_constraint k JOIN pg_class t ON t.oid = "
            + "k.conrelid WHERE k.connamespace = 'dispatch'::regnamespace ORDER BY 1"));
        schema.addAll(strings(c, "SELECT indexdef FROM pg_indexes WHERE schemaname = 'dispatch' "
            + "ORDER BY 1"));
        return schema;
    }

    /** The columns, constraints and indexes of one table, one line each. */
    private static List<String> shape(Connection c, String table) throws SQLException {
        return schema(c).stream()
            .filter(line -> line.startsWith(table + ".") || line.startsWith(table + " ")
                || line.contains(" ON dispatch." + table + " "))
            .toList();
    }

    /**
     * The foreign keys of a table as {@code (columns) -> target (columns)},
     * read from the catalogue column by column.
     */
    private static List<String> keysOn(Connection c, String table) throws SQLException {
        return strings(c, "SELECT '(' || (SELECT string_agg(a.attname, ', ' ORDER BY k.n) FROM "
            + "unnest(x.conkey) WITH ORDINALITY AS k(attnum, n) JOIN pg_attribute a ON "
            + "a.attrelid = x.conrelid AND a.attnum = k.attnum) || ') -> ' || t.relname || ' (' "
            + "|| (SELECT string_agg(a.attname, ', ' ORDER BY k.n) FROM unnest(x.confkey) WITH "
            + "ORDINALITY AS k(attnum, n) JOIN pg_attribute a ON a.attrelid = x.confrelid AND "
            + "a.attnum = k.attnum) || ')' FROM pg_constraint x JOIN pg_class t ON t.oid = "
            + "x.confrelid WHERE x.contype = 'f' AND x.conrelid = 'dispatch." + table
            + "'::regclass ORDER BY 1");
    }

    /** One index as {@code table unique|plain columns}, an expression as {@code <expression>}. */
    private static String index(Connection c, String name) throws SQLException {
        return scalar(c, "SELECT t.relname || ' ' || CASE WHEN x.indisunique THEN 'unique' "
            + "ELSE 'plain' END || ' ' || (SELECT string_agg(coalesce(a.attname, '<expression>'), "
            + "',' ORDER BY k.n) FROM unnest(x.indkey) WITH ORDINALITY AS k(attnum, n) LEFT JOIN "
            + "pg_attribute a ON a.attrelid = t.oid AND a.attnum = k.attnum) FROM pg_index x "
            + "JOIN pg_class i ON i.oid = x.indexrelid JOIN pg_class t ON t.oid = x.indrelid "
            + "WHERE i.relname = '" + name + "' AND i.relnamespace = 'dispatch'::regnamespace");
    }

    /** The policies on the four tables: table, name, USING and WITH CHECK. */
    private static List<String> policies(Connection c) throws SQLException {
        return strings(c, "SELECT tablename || ' ' || policyname || ' ' || qual || ' ' || "
            + "with_check FROM pg_policies WHERE schemaname = 'dispatch' AND tablename IN "
            + inList() + " ORDER BY 1");
    }

    /** The privileges of the runtime role on the four tables, from role_table_grants. */
    private static Map<String, Set<String>> tableGrants(Connection c) throws SQLException {
        Map<String, Set<String>> out = new TreeMap<>();
        for (String line : strings(c, "SELECT table_name || ' ' || privilege_type FROM "
                + "information_schema.role_table_grants WHERE grantee = '" + SERVICE_ROLE
                + "' AND table_schema = 'dispatch' AND table_name IN " + inList())) {
            String[] parts = line.split(" ", 2);
            out.computeIfAbsent(parts[0], k -> new TreeSet<>()).add(parts[1]);
        }
        return out;
    }

    private static List<String> columnNames(Connection c, String table) throws SQLException {
        return strings(c, "SELECT column_name FROM information_schema.columns WHERE "
            + "table_schema = 'dispatch' AND table_name = '" + table + "' ORDER BY 1");
    }

    private static String inList() {
        return "('" + String.join("', '", CHANGED_TABLES) + "')";
    }

    private static String regclasses() {
        return "'dispatch." + String.join("'::regclass, 'dispatch.", CHANGED_TABLES)
            + "'::regclass";
    }

    private static long fieldValue(Connection c, long field, String type, String column,
                                   String value) throws SQLException {
        return id(c, "INSERT INTO dispatch.field_value (tenant_id, scope_id, act_id, "
            + "control_field_id, value_type, " + column + ") VALUES (" + at(TENANT) + ", "
            + planted.start() + ", " + field + ", '" + type + "', " + value + ") RETURNING id");
    }

    /** A refusal with its SQLSTATE and a text its message carries, the constraint's name. */
    private static ThrowingConsumer<Throwable> refusedWith(String state, String names) {
        return thrown -> {
            assertThat(thrown).isInstanceOf(SQLException.class);
            assertThat(((SQLException) thrown).getSQLState()).isEqualTo(state);
            assertThat(thrown.getMessage()).contains(names);
        };
    }

    /**
     * A migration that stopped on a statement refused with the SQLSTATE, read
     * from the first SQLException in the chain of causes, whose message
     * carries no value of a row.
     */
    private static ThrowingConsumer<Throwable> stoppedWith(String state) {
        return thrown -> {
            Throwable cause = thrown;
            while (cause != null && !(cause instanceof SQLException)) {
                cause = cause.getCause();
            }
            assertThat(cause).as("a refusal of the database under %s", thrown.toString())
                .isInstanceOf(SQLException.class);
            assertThat(((SQLException) cause).getSQLState()).isEqualTo(state);
            assertThat(cause.getMessage()).doesNotContain("nested secret");
        };
    }

    /** The definition of a check as the catalogue of the migrated store holds it. */
    private static String definition(Connection c, String check) throws SQLException {
        return scalar(c, "SELECT pg_get_constraintdef(oid) FROM pg_constraint WHERE conname = '"
            + check + "' AND connamespace = 'dispatch'::regnamespace");
    }

    private static String column(Connection c, String table, String column) throws SQLException {
        return scalar(c, "SELECT data_type || ' ' || is_nullable || ' ' || "
            + "coalesce(column_default, 'none') FROM information_schema.columns "
            + "WHERE table_schema = 'dispatch' AND table_name = '" + table
            + "' AND column_name = '" + column + "'");
    }

    private static String at(UUID tenant) {
        return "'" + tenant + "', '" + SCOPE + "'";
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
