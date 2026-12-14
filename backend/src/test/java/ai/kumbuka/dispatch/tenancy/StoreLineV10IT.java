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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;

import org.assertj.core.api.ThrowingConsumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * V10 of the store line on a database that stands in the state V1 to V9 left,
 * filled with the rows an image before V10 writes, in two tenants: two
 * selectors with several definition versions each, a control field of every
 * type of V9 on the highest version of the first, an instance with a value of
 * each, a sent task and a draft. V10 then runs with the callback that binds
 * the first tenant.
 *
 * <p>Every expectation is written here, from the order of V10 and REA-0026
 * (D1, D2, D3, D4, D6, D17, annex A1), never read from the migration: the
 * rows of V9 stand as they were (N-1) and the image before V10 still writes
 * its rows; secret_ref joins the types and stands in {@code text_value}; the
 * three tables of lists carry tenant and scope, forced row level security with
 * their policy and exactly the grants of A1, observed under the runtime role
 * through the catalog views; their keys, checks and unique indexes refuse what
 * the order names; the versions of the bound tenant carry their marks and one
 * version per selector is in force, the highest; the versions of the other
 * tenant stay not yet marked until the same statement runs under its binding.
 * Each refusal is expected with its SQLSTATE, so its red state is observed on
 * every build; where a refusal could come from somewhere else, the constraint
 * is taken away in a rolled-back transaction and the same row is taken.
 *
 * <p>THE FILL STATEMENT. V10 holds the statement that fills the marks once,
 * between two marker lines, and step S4 is to run that same statement under
 * the tenant of a call. This class runs it as {@link #FILL}, a constant, and
 * checks that the constant is the section of V10 character for character. A
 * constant and not the section read at run time: read at run time, the test
 * would run whatever V10 says and its literal expectations would be the only
 * thing between a changed statement and a green build; as a constant, a change
 * to the statement in V10 turns this class red until the constant is changed
 * with it, deliberately, and the expectations are read against the new text.
 */
class StoreLineV10IT {

    private static final String MIGRATOR = "store_v10_migrator";
    private static final String MIGRATOR_PASSWORD = "test-only-store-v10-password";
    private static final String LINE = "classpath:db/store";
    private static final String V10 = "db/store/V10__lists_secret_ref_and_activation.sql";
    private static final String SERVICE_ROLE = "kumbuka_dispatch";
    private static final String SERVICE_PASSWORD = "change-me-kumbuka-dispatch";
    private static final String CHECK_VIOLATION = "23514";
    private static final String UNIQUE_VIOLATION = "23505";
    private static final String KEY_VIOLATION = "23503";
    private static final String INSUFFICIENT_PRIVILEGE = "42501";

    /** The tenant the migration callback binds, and a second one beside it. */
    private static final UUID TENANT = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID OTHER_TENANT =
        UUID.fromString("00000000-0000-0000-0000-00000000da02");
    private static final UUID SCOPE = UUID.fromString("00000000-0000-0000-0000-00000000daa1");

    /** The six types of V9, in the order of their check. */
    private static final List<String> TYPES_OF_V9 = List.of("boolean", "number", "date", "text",
        "choice", "ref");

    /** The three tables V10 adds. */
    private static final List<String> NEW_TABLES = List.of("field_list", "field_list_element",
        "instance_field_member");

    /** The privileges of the runtime role on each new table, as annex A1 writes them. */
    private static final Map<String, Set<String>> GRANTS = Map.of(
        "field_list", Set.of("SELECT", "INSERT"),
        "field_list_element", Set.of("SELECT", "INSERT"),
        "instance_field_member", Set.of("SELECT", "INSERT", "DELETE"));

    /** The policy predicate of the store, as V3 writes it. */
    private static final String PREDICATE =
        "(tenant_id = (NULLIF(current_setting('app.tenant_id'::text, true), ''::text))::uuid)";

    /** The indexes of membership, one per type of the catalogue (REA-0026 D4). */
    private static final List<String> MEMBER_INDEXES = List.of(
        "idx_instance_field_member_boolean", "idx_instance_field_member_choice",
        "idx_instance_field_member_date", "idx_instance_field_member_number",
        "idx_instance_field_member_ref", "idx_instance_field_member_secret_ref",
        "idx_instance_field_member_text");

    /** The marks of every version of a tenant before any fill: not yet marked. */
    private static final List<String> NOT_YET_MARKED = List.of(
        "alpha 1 - -", "alpha 2 - -", "alpha 3 - -", "beta 1 - -", "beta 2 - -");

    /** The marks after the fill: every version activated, the lower ones out of force. */
    private static final List<String> MARKED = List.of(
        "alpha 1 activated left", "alpha 2 activated left", "alpha 3 activated -",
        "beta 1 activated left", "beta 2 activated -");

    /** The statement of V10 section 6 that fills the marks, as S4 runs it. */
    static final String FILL = """
        UPDATE dispatch.definition_version v
           SET activated_at  = coalesce(v.activated_at, now()),
               left_force_at = CASE WHEN v.left_force_at IS NULL AND v.version < h.highest
                                    THEN now() ELSE v.left_force_at END
          FROM (SELECT d.tenant_id, d.scope_id, d.selector_id, max(d.version) AS highest
                  FROM dispatch.definition_version d
                 GROUP BY d.tenant_id, d.scope_id, d.selector_id) h
         WHERE h.tenant_id = v.tenant_id AND h.scope_id = v.scope_id
           AND h.selector_id = v.selector_id
           AND (v.activated_at IS NULL OR (v.left_force_at IS NULL AND v.version < h.highest));""";

    /**
     * The SHA-256 digest of a value in text_value, as the catalogue renders it
     * in an index expression (REA-0026 D19).
     */
    private static final String DIGEST =
        "sha256((replace(text_value, '\\'::text, '\\\\'::text))::bytea)";

    private static final String FILL_BEGIN = "-- >>> activation mark fill\n";
    private static final String FILL_END = "\n-- <<< activation mark fill";

    private static MigrationHarness harness;
    private static String url;
    private static Planted planted;
    private static Planted otherPlanted;
    private static List<String> rowsBefore;

    /** What the fill before V10 planted in one tenant, by its surrogates. */
    private record Planted(UUID tenant, long alpha, long alpha3, long instance, long start,
                           long levels, long high, long low) {
    }

    @BeforeAll
    static void standAtV9FillAndMigrate() throws SQLException {
        harness = MigrationHarness.start();
        harness.createMigrator(MIGRATOR, MIGRATOR_PASSWORD, "CREATEROLE NOSUPERUSER NOBYPASSRLS");
        url = harness.freshDatabase("store_line_v10", MIGRATOR);
        harness.migrateLineTo(url, MIGRATOR, MIGRATOR_PASSWORD, LINE, "9",
            new TenantMigrationCallback());
        try (Connection c = harness.adminConnection(url)) {
            assertThat(strings(c, "SELECT table_name FROM information_schema.tables WHERE "
                    + "table_schema = 'dispatch' AND table_name IN ('field_list', "
                    + "'field_list_element', 'instance_field_member')"))
                .as("the state before V10: none of its tables").isEmpty();
            planted = fill(c, TENANT);
            otherPlanted = fill(c, OTHER_TENANT);
            rowsBefore = rows(c);
        }
        // Up to V10 and no further, as the state after V10 is what this class
        // holds. What V11 changes in these tables is held by StoreLineV11IT.
        harness.migrateLineTo(url, MIGRATOR, MIGRATOR_PASSWORD, LINE, "10",
            new TenantMigrationCallback());
    }

    @AfterAll
    static void stop() {
        if (harness != null) {
            harness.close();
        }
    }

    // -----------------------------------------------------------------------
    // N-1: the rows of V9 and the image before V10
    // -----------------------------------------------------------------------

    @Test
    void v10_runs_over_the_rows_of_v9_and_leaves_each_as_it_was() throws SQLException {
        try (Connection c = harness.adminConnection(url)) {
            assertThat(scalar(c, "SELECT version FROM dispatch.flyway_schema_history "
                    + "WHERE success ORDER BY installed_rank DESC LIMIT 1"))
                .as("the line stands at V10").isEqualTo("10");
            assertThat(rows(c)).as("every row of the fields, values, versions, instances, acts "
                + "and tasks as V9 left it, the two new marks apart").isEqualTo(rowsBefore);
            assertThat(scalar(c, "SELECT count(*) FROM dispatch.control_field WHERE many"))
                .as("no field the store held comes out of V10 marked many").isEqualTo("0");
            assertThat(scalar(c, "SELECT count(*) FROM pg_constraint WHERE conrelid IN "
                    + "('dispatch.control_field'::regclass, 'dispatch.field_value'::regclass, "
                    + "'dispatch.definition_version'::regclass) AND contype = 'c' "
                    + "AND NOT convalidated"))
                .as("every check of the three tables is validated against every row")
                .isEqualTo("0");
            assertThat(strings(c, "SELECT DISTINCT state FROM dispatch.definition_version "
                    + "ORDER BY 1"))
                .as("the column state is untouched: the values the fill planted")
                .containsExactly("active", "retired");
        }
    }

    @Test
    void the_rows_the_image_before_v10_writes_are_taken_after_it() throws SQLException {
        try (Connection c = service()) {
            bind(c, TENANT);
            long version = id(c, "INSERT INTO dispatch.definition_version (tenant_id, scope_id, "
                + "selector_id, version, verdict_required, outcome_required, state) VALUES ("
                + at(TENANT) + ", " + planted.alpha() + ", 7, false, false, 'draft') "
                + "RETURNING id");
            assertThat(scalar(c, "SELECT (activated_at IS NULL AND left_force_at IS NULL)::text "
                    + "FROM dispatch.definition_version WHERE id = " + version))
                .as("a version the image before V10 writes carries no mark").isEqualTo("true");
            long instance = id(c, "INSERT INTO dispatch.instance (tenant_id, scope_id, "
                + "selector_id, number, definition_version_id, title) VALUES (" + at(TENANT)
                + ", " + planted.alpha() + ", 2, " + planted.alpha3() + ", 'later') RETURNING id");
            long act = id(c, "INSERT INTO dispatch.act (tenant_id, scope_id, instance_id, "
                + "sequence, kind, actor_subject, at, to_state) VALUES (" + at(TENANT) + ", "
                + instance + ", 1, 'start', 'probe-subject', now(), 'running') RETURNING id");
            for (String type : TYPES_OF_V9) {
                long field = id(c, "INSERT INTO dispatch.control_field (tenant_id, scope_id, "
                    + "definition_version_id, name, type, enumeration_id) VALUES (" + at(TENANT)
                    + ", " + planted.alpha3() + ", 'later_" + type + "', '" + type + "', "
                    + enumerationOf(type, planted) + ") RETURNING id");
                assertThat(scalar(c, "SELECT many::text FROM dispatch.control_field WHERE id = "
                    + field)).as("a %s field written without many is a single value", type)
                    .isEqualTo("false");
                assertThat(id(c, "INSERT INTO dispatch.field_value (tenant_id, scope_id, act_id, "
                    + "control_field_id, value_type, enumeration_id, " + columnOf(type)
                    + ") VALUES (" + at(TENANT) + ", " + act + ", " + field + ", '" + type
                    + "', " + enumerationOf(type, planted) + ", " + valueOf(type, planted)
                    + ") RETURNING id")).as("a value of the type %s", type).isPositive();
            }
            c.rollback();
        }
    }

    // -----------------------------------------------------------------------
    // The type secret_ref and the mark many
    // -----------------------------------------------------------------------

    @Test
    void the_three_checks_take_secret_ref_beside_every_type_of_v9() throws SQLException {
        try (Connection c = harness.adminConnection(url)) {
            for (String check : List.of("ck_control_field_type", "ck_field_value_value_type",
                    "ck_field_value_typed_value")) {
                String definition = definition(c, check);
                for (String type : TYPES_OF_V9) {
                    assertThat(definition).as("%s keeps %s", check, type)
                        .contains("'" + type + "'::text");
                }
                assertThat(definition).as("%s takes secret_ref", check)
                    .contains("'secret_ref'::text");
            }
            assertThat(column(c, "control_field", "many")).isEqualTo("boolean NO false");
        }
        try (Connection c = service()) {
            bind(c, TENANT);
            long secret = controlField(c, planted, "a_secret", "secret_ref", false);
            assertThat(fieldValue(c, secret, "secret_ref", "text_value", "'vault/payroll'"))
                .as("a secret_ref by its name in text_value").isPositive();
            assertThatThrownBy(() -> controlField(c, planted, "a_secret_too", "secret", false))
                .as("a type the catalogue does not name is refused by the same check")
                .satisfies(refusedWith(CHECK_VIOLATION, "ck_control_field_type"));
            c.rollback();
        }
    }

    @Test
    void a_secret_ref_without_text_value_is_refused() throws SQLException {
        try (Connection c = harness.adminConnection(url)) {
            c.setAutoCommit(false);
            bind(c, TENANT);
            long secret = controlField(c, planted, "released_secret", "secret_ref", false);
            exec(c, "SAVEPOINT taken");
            assertThatThrownBy(() -> fieldValue(c, secret, "secret_ref", "number_value", "12"))
                .as("a secret_ref whose set column is not text_value")
                .satisfies(refusedWith(CHECK_VIOLATION, "ck_field_value_typed_value"));
            exec(c, "ROLLBACK TO SAVEPOINT taken");
            assertThatThrownBy(() -> id(c, "INSERT INTO dispatch.field_value (tenant_id, "
                    + "scope_id, act_id, control_field_id, value_type) VALUES (" + at(TENANT)
                    + ", " + planted.start() + ", " + secret + ", 'secret_ref') RETURNING id"))
                .as("a secret_ref with no value at all")
                .satisfies(refusedWith(CHECK_VIOLATION, "ck_field_value_one_value"));
            exec(c, "ROLLBACK TO SAVEPOINT taken");

            exec(c, "ALTER TABLE dispatch.field_value DROP CONSTRAINT ck_field_value_typed_value");
            assertThat(fieldValue(c, secret, "secret_ref", "number_value", "12"))
                .as("RED STATE, observed: without the check the same row is taken, so the "
                    + "branch of secret_ref is what refuses it").isPositive();
            c.rollback();
        }
    }

    // -----------------------------------------------------------------------
    // The three tables: tenancy and grants, read under the runtime role
    // -----------------------------------------------------------------------

    @Test
    void each_new_table_carries_tenant_scope_forced_security_its_policy_and_the_grants_of_a1()
            throws SQLException {
        try (Connection c = service()) {
            assertThat(security(c)).as("row level security enabled and forced on each")
                .isEqualTo(Map.of("field_list", "t t", "field_list_element", "t t",
                    "instance_field_member", "t t"));
            assertThat(policies(c)).as("exactly one policy each, in the form of V3")
                .isEqualTo(Map.of(
                    "field_list", "field_list_tenant_isolation " + PREDICATE + " " + PREDICATE,
                    "field_list_element", "field_list_element_tenant_isolation " + PREDICATE
                        + " " + PREDICATE,
                    "instance_field_member", "instance_field_member_tenant_isolation "
                        + PREDICATE + " " + PREDICATE));
            assertThat(tableGrants(c)).as("exactly the privileges of annex A1, and no more")
                .isEqualTo(GRANTS);
            assertThat(updatableColumns(c))
                .as("UPDATE on no column of the three tables, and on definition_version on its "
                    + "two marks beside state, which V1 grants")
                .isEqualTo(Map.of("definition_version",
                    Set.of("activated_at", "left_force_at", "state")));
            for (String table : NEW_TABLES) {
                assertThat(strings(c, "SELECT column_name || ' ' || data_type || ' ' || "
                        + "is_nullable FROM information_schema.columns WHERE table_schema = "
                        + "'dispatch' AND table_name = '" + table + "' AND column_name IN "
                        + "('tenant_id', 'scope_id') ORDER BY ordinal_position"))
                    .as("%s carries the tenant and the scope", table)
                    .containsExactly("tenant_id uuid NO", "scope_id uuid NO");
            }
        }
    }

    @Test
    void the_catalog_reads_report_an_unforced_table_and_a_widened_grant() throws SQLException {
        try (Connection c = harness.adminConnection(url)) {
            c.setAutoCommit(false);
            try {
                exec(c, "ALTER TABLE dispatch.field_list NO FORCE ROW LEVEL SECURITY");
                exec(c, "GRANT UPDATE ON dispatch.field_list_element TO " + SERVICE_ROLE);
                exec(c, "SET ROLE " + SERVICE_ROLE);
                assertThat(security(c).get("field_list"))
                    .as("RED STATE, observed: FORCE taken off is read as such").isEqualTo("t f");
                assertThat(tableGrants(c).get("field_list_element"))
                    .as("RED STATE, observed: a widened grant is read as such")
                    .contains("UPDATE");
                assertThat(updatableColumns(c)).as("and reaches the columns as well")
                    .containsKey("field_list_element");
            } finally {
                c.rollback();
            }
        }
    }

    @Test
    void the_runtime_role_changes_and_deletes_nothing_but_what_a1_grants() throws SQLException {
        try (Connection c = service()) {
            bind(c, TENANT);
            Lists lists = lists(c, planted);
            for (String statement : List.of(
                    "UPDATE dispatch.field_list SET value_type = value_type",
                    "DELETE FROM dispatch.field_list",
                    "UPDATE dispatch.field_list_element SET ordinal = ordinal",
                    "DELETE FROM dispatch.field_list_element",
                    "UPDATE dispatch.instance_field_member SET ordinal = ordinal",
                    "UPDATE dispatch.definition_version SET verdict_required = verdict_required")) {
                exec(c, "SAVEPOINT before");
                assertThatThrownBy(() -> count(c, statement)).as(statement)
                    .satisfies(refusedWith(INSUFFICIENT_PRIVILEGE, "permission denied"));
                exec(c, "ROLLBACK TO SAVEPOINT before");
            }
            assertThat(count(c, "DELETE FROM dispatch.instance_field_member WHERE id = "
                + lists.member())).as("a member is deleted, as a set is replaced").isEqualTo(1);
            assertThat(count(c, "UPDATE dispatch.definition_version SET activated_at = "
                + "activated_at, left_force_at = left_force_at WHERE id = " + planted.alpha3()))
                .as("and the two marks of a version are set").isEqualTo(1);
            c.rollback();
        }
    }

    @Test
    void under_a_bound_tenant_the_rows_of_another_in_the_new_tables_stay_out_of_reach()
            throws SQLException {
        try (Connection c = harness.adminConnection(url)) {
            c.setAutoCommit(false);
            try {
                lists(c, planted);
                Lists foreign = lists(c, otherPlanted);
                exec(c, "SET ROLE " + SERVICE_ROLE);
                bind(c, TENANT);
                for (String table : NEW_TABLES) {
                    assertThat(strings(c, "SELECT DISTINCT tenant_id::text FROM dispatch."
                            + table + " ORDER BY 1"))
                        .as("the runtime role bound to the first tenant reads its own %s alone",
                            table)
                        .containsExactly(TENANT.toString());
                }
                assertThat(count(c, "DELETE FROM dispatch.instance_field_member WHERE id = "
                        + foreign.member()))
                    .as("a member of the other tenant is not deleted").isZero();
                exec(c, "SAVEPOINT before");
                assertThatThrownBy(() -> id(c, "INSERT INTO dispatch.field_list (tenant_id, "
                        + "scope_id, act_id, control_field_id, value_type) VALUES ("
                        + at(OTHER_TENANT) + ", " + otherPlanted.start() + ", "
                        + foreign.textField() + ", 'text') RETURNING id"))
                    .as("nor is a row written into the other tenant")
                    .satisfies(refusedWith(INSUFFICIENT_PRIVILEGE, "row-level security"));
                exec(c, "ROLLBACK TO SAVEPOINT before");
                exec(c, "RESET ROLE");
                exec(c, "SET ROLE " + MIGRATOR);
                for (String table : NEW_TABLES) {
                    assertThat(strings(c, "SELECT DISTINCT tenant_id::text FROM dispatch."
                            + table + " ORDER BY 1"))
                        .as("the owner too, while the policy of %s is forced", table)
                        .containsExactly(TENANT.toString());
                }
                for (String table : NEW_TABLES) {
                    exec(c, "ALTER TABLE dispatch." + table + " NO FORCE ROW LEVEL SECURITY");
                    assertThat(strings(c, "SELECT DISTINCT tenant_id::text FROM dispatch."
                            + table + " ORDER BY 1"))
                        .as("RED STATE, observed: without FORCE the owner reads the other "
                            + "tenant's %s, so the reads above saw the policy, not an empty "
                            + "table", table)
                        .containsExactly(TENANT.toString(), OTHER_TENANT.toString());
                }
            } finally {
                c.rollback();
            }
        }
    }

    // -----------------------------------------------------------------------
    // The three tables: keys, checks and unique indexes
    // -----------------------------------------------------------------------

    @Test
    void a_list_with_no_element_and_a_list_with_elements_are_written_and_read() throws SQLException {
        try (Connection c = service()) {
            bind(c, TENANT);
            Lists lists = lists(c, planted);
            long empty = id(c, "INSERT INTO dispatch.field_list (tenant_id, scope_id, act_id, "
                + "control_field_id, value_type) VALUES (" + at(TENANT) + ", " + planted.start()
                + ", " + lists.refField() + ", 'ref') RETURNING id");
            assertThat(strings(c, "SELECT l.value_type || ' ' || count(e.id) FROM "
                    + "dispatch.field_list l LEFT JOIN dispatch.field_list_element e "
                    + "ON e.field_list_id = l.id WHERE l.id IN (" + empty + ", " + lists.text()
                    + ") GROUP BY l.id, l.value_type ORDER BY l.id"))
                .as("the empty list stands as a row without elements, beside a list of one")
                .containsExactly("text 1", "ref 0");
            assertThat(strings(c, "SELECT ordinal || ' ' || text_value FROM "
                    + "dispatch.field_list_element WHERE field_list_id = " + lists.text()))
                .as("the element at its place").containsExactly("0 first");
            assertThat(strings(c, "SELECT field_name || ' ' || ordinal || ' ' || value_type || "
                    + "' ' || text_value FROM dispatch.instance_field_member WHERE id = "
                    + lists.member())).containsExactly("tags 0 text first");
            c.rollback();
        }
    }

    @Test
    void a_second_list_for_the_same_act_and_field_is_refused() throws SQLException {
        try (Connection c = service()) {
            bind(c, TENANT);
            Lists lists = lists(c, planted);
            assertThatThrownBy(() -> id(c, "INSERT INTO dispatch.field_list (tenant_id, "
                    + "scope_id, act_id, control_field_id, value_type) VALUES (" + at(TENANT)
                    + ", " + planted.start() + ", " + lists.textField() + ", 'text') RETURNING id"))
                .satisfies(refusedWith(UNIQUE_VIOLATION, "uq_field_list_act_control_field"));
            c.rollback();
        }
    }

    @Test
    void an_ordinal_twice_among_the_elements_without_a_parent_is_refused() throws SQLException {
        try (Connection c = harness.adminConnection(url)) {
            c.setAutoCommit(false);
            bind(c, TENANT);
            Lists lists = lists(c, planted);
            exec(c, "SAVEPOINT taken");
            assertThatThrownBy(() -> element(c, lists.text(), lists.textField(), 0, null, "text",
                    "text_value", "'second'"))
                .satisfies(refusedWith(UNIQUE_VIOLATION, "uq_field_list_element_ordinal"));
            exec(c, "ROLLBACK TO SAVEPOINT taken");
            long first = id(c, "SELECT id FROM dispatch.field_list_element WHERE field_list_id = "
                + lists.text());
            assertThat(element(c, lists.text(), lists.textField(), 0, first, "text",
                    "text_value", "'nested'"))
                .as("the same ordinal under a parent is another place").isPositive();
            exec(c, "DROP INDEX dispatch.uq_field_list_element_ordinal");
            assertThat(element(c, lists.text(), lists.textField(), 0, null, "text",
                    "text_value", "'second'"))
                .as("RED STATE, observed: without the index on the folded parent the same "
                    + "ordinal is taken twice").isPositive();
            c.rollback();
        }
    }

    @Test
    void a_choice_or_a_ref_twice_among_the_elements_without_a_parent_is_refused()
            throws SQLException {
        try (Connection c = service()) {
            bind(c, TENANT);
            Lists lists = lists(c, planted);
            long choices = list(c, planted, lists.choiceField(), "choice");
            long first = element(c, choices, lists.choiceField(), 0, null, "choice",
                "enumeration_id, choice_value_id", planted.levels() + ", " + planted.high());
            exec(c, "SAVEPOINT before");
            assertThatThrownBy(() -> element(c, choices, lists.choiceField(), 1, null, "choice",
                    "enumeration_id, choice_value_id", planted.levels() + ", " + planted.high()))
                .as("the same choice twice")
                .satisfies(refusedWith(UNIQUE_VIOLATION, "uq_field_list_element_choice"));
            exec(c, "ROLLBACK TO SAVEPOINT before");
            assertThat(element(c, choices, lists.choiceField(), 1, null, "choice",
                    "enumeration_id, choice_value_id", planted.levels() + ", " + planted.low()))
                .as("another choice").isPositive();
            assertThat(element(c, choices, lists.choiceField(), 0, first, "choice",
                    "enumeration_id, choice_value_id", planted.levels() + ", " + planted.high()))
                .as("the same choice under a parent").isPositive();

            long refs = list(c, planted, lists.refField(), "ref");
            String longRef = "'https://example.org/item/' || (SELECT string_agg(md5(g::text), "
                + "'') FROM generate_series(1, 127) g)";
            assertThat(element(c, refs, lists.refField(), 0, null, "ref", "text_value", longRef))
                .as("a ref of more than 4000 characters, which a btree entry on the column "
                    + "itself does not take").isPositive();
            assertThatThrownBy(() -> element(c, refs, lists.refField(), 1, null, "ref",
                    "text_value", longRef))
                .as("the same ref twice")
                .satisfies(refusedWith(UNIQUE_VIOLATION, "uq_field_list_element_ref"));
            c.rollback();
        }
    }

    @Test
    void two_different_refs_of_4096_characters_are_taken_and_the_same_ref_twice_is_refused()
            throws SQLException {
        try (Connection c = service()) {
            bind(c, TENANT);
            Lists lists = lists(c, planted);
            long refs = list(c, planted, lists.refField(), "ref");
            String first = "left('https://example.org/item/a' || repeat('x', 5000), 4096)";
            String second = "left('https://example.org/item/b' || repeat('x', 5000), 4096)";
            assertThat(element(c, refs, lists.refField(), 0, null, "ref", "text_value", first))
                .as("a ref of 4096 characters").isPositive();
            assertThat(element(c, refs, lists.refField(), 1, null, "ref", "text_value", second))
                .as("and a different one of 4096 characters in the same list").isPositive();
            assertThat(strings(c, "SELECT char_length(text_value)::text FROM "
                    + "dispatch.field_list_element WHERE field_list_id = " + refs))
                .containsExactly("4096", "4096");
            assertThat(element(c, refs, lists.refField(), 2, null, "ref", "text_value",
                    "'https://example.org/item/\\x41'"))
                .as("a ref carrying a backslash").isPositive();
            assertThat(element(c, refs, lists.refField(), 3, null, "ref", "text_value",
                    "'https://example.org/item/A'"))
                .as("and the ref its text would read as, were the backslash taken as the input "
                    + "syntax of bytea: two different refs, two different digests").isPositive();
            exec(c, "SAVEPOINT before");
            assertThatThrownBy(() -> element(c, refs, lists.refField(), 4, null, "ref",
                    "text_value", first))
                .as("the same ref twice")
                .satisfies(refusedWith(UNIQUE_VIOLATION, "uq_field_list_element_ref"));
            exec(c, "ROLLBACK TO SAVEPOINT before");
            c.rollback();
        }
        try (Connection c = harness.adminConnection(url)) {
            assertThat(scalar(c, "SELECT substring(indexdef FROM '\\((tenant_id.*)$') FROM "
                    + "pg_indexes WHERE schemaname = 'dispatch' "
                    + "AND indexname = 'uq_field_list_element_ref'"))
                .as("the index refusing a repeated ref stands on the SHA-256 digest")
                .isEqualTo("tenant_id, scope_id, field_list_id, " + DIGEST + ") WHERE "
                    + "((value_type = 'ref'::text) AND (parent_element_id IS NULL))");
        }
    }

    @Test
    void an_element_whose_parent_is_an_element_of_another_list_is_refused() throws SQLException {
        try (Connection c = service()) {
            bind(c, TENANT);
            Lists lists = lists(c, planted);
            long refs = list(c, planted, lists.refField(), "ref");
            long foreignParent = id(c, "SELECT id FROM dispatch.field_list_element WHERE "
                + "field_list_id = " + lists.text());
            assertThatThrownBy(() -> element(c, refs, lists.refField(), 0, foreignParent, "ref",
                    "text_value", "'https://example.org/item/1'"))
                .satisfies(refusedWith(KEY_VIOLATION,
                    "fk_field_list_element_field_list_element_parent"));
            c.rollback();
        }
    }

    @Test
    void an_element_with_no_value_two_values_a_value_of_another_type_or_a_long_text_is_refused()
            throws SQLException {
        try (Connection c = service()) {
            bind(c, TENANT);
            Lists lists = lists(c, planted);
            Map<String, String[]> refused = new TreeMap<>();
            refused.put("no value", new String[] {"boolean_value", "NULL",
                "ck_field_list_element_one_value"});
            refused.put("two values", new String[] {"text_value, number_value", "'a', 1",
                "ck_field_list_element_one_value"});
            refused.put("a number in a text", new String[] {"number_value", "1",
                "ck_field_list_element_typed_value"});
            refused.put("4097 characters", new String[] {"text_value", "repeat('x', 4097)",
                "ck_field_list_element_text_value"});
            for (Map.Entry<String, String[]> entry : refused.entrySet()) {
                String[] row = entry.getValue();
                exec(c, "SAVEPOINT before");
                assertThatThrownBy(() -> element(c, lists.text(), lists.textField(), 5, null,
                        "text", row[0], row[1]))
                    .as(entry.getKey()).satisfies(refusedWith(CHECK_VIOLATION, row[2]));
                exec(c, "ROLLBACK TO SAVEPOINT before");
            }
            assertThat(element(c, lists.text(), lists.textField(), 5, null, "text",
                    "text_value", "repeat('x', 4096)"))
                .as("4096 characters are taken").isPositive();
            c.rollback();
        }
    }

    @Test
    void the_member_of_a_long_text_is_taken_and_every_type_has_its_index_of_membership()
            throws SQLException {
        try (Connection c = service()) {
            bind(c, TENANT);
            Lists lists = lists(c, planted);
            assertThat(id(c, "INSERT INTO dispatch.instance_field_member (tenant_id, scope_id, "
                    + "instance_id, control_field_id, field_list_id, ordinal, value_type, "
                    + "text_value, selector_id, instance_number, field_name) VALUES ("
                    + at(TENANT) + ", " + planted.instance() + ", " + lists.textField() + ", "
                    + lists.text() + ", 1, 'text', (SELECT string_agg(md5(g::text), '') FROM "
                    + "generate_series(1, 128) g), " + planted.alpha() + ", 1, 'tags') "
                    + "RETURNING id"))
                .as("a member of 4096 characters, which a btree entry on the column itself "
                    + "does not take").isPositive();
            c.rollback();
        }
        try (Connection c = harness.adminConnection(url)) {
            assertThat(strings(c, "SELECT indexname || ' | ' || substring(indexdef FROM "
                    + "'\\((tenant_id.*)$') FROM pg_indexes WHERE schemaname = 'dispatch' "
                    + "AND tablename = 'instance_field_member' AND indexname LIKE 'idx_%' "
                    + "ORDER BY indexname"))
                .as("one index per type of the catalogue, each partial on its type")
                .containsExactly(
                    MEMBER_INDEXES.get(0) + " | tenant_id, scope_id, selector_id, field_name, "
                        + "boolean_value, instance_number) WHERE (value_type = 'boolean'::text)",
                    MEMBER_INDEXES.get(1) + " | tenant_id, scope_id, selector_id, field_name, "
                        + "choice_value_id, instance_number) WHERE (value_type = 'choice'::text)",
                    MEMBER_INDEXES.get(2) + " | tenant_id, scope_id, selector_id, field_name, "
                        + "date_value, instance_number) WHERE (value_type = 'date'::text)",
                    MEMBER_INDEXES.get(3) + " | tenant_id, scope_id, selector_id, field_name, "
                        + "number_value, instance_number) WHERE (value_type = 'number'::text)",
                    MEMBER_INDEXES.get(4) + " | tenant_id, scope_id, selector_id, field_name, "
                        + DIGEST + ", instance_number) WHERE (value_type = 'ref'::text)",
                    MEMBER_INDEXES.get(5) + " | tenant_id, scope_id, selector_id, field_name, "
                        + DIGEST + ", instance_number) WHERE (value_type = "
                        + "'secret_ref'::text)",
                    MEMBER_INDEXES.get(6) + " | tenant_id, scope_id, selector_id, field_name, "
                        + DIGEST + ", instance_number) WHERE (value_type = 'text'::text)");
        }
    }

    // -----------------------------------------------------------------------
    // The marks of activation
    // -----------------------------------------------------------------------

    @Test
    void the_marks_are_nullable_timestamps_without_a_default() throws SQLException {
        try (Connection c = harness.adminConnection(url)) {
            assertThat(column(c, "definition_version", "activated_at"))
                .isEqualTo("timestamp with time zone YES none");
            assertThat(column(c, "definition_version", "left_force_at"))
                .isEqualTo("timestamp with time zone YES none");
        }
    }

    @Test
    void in_the_bound_tenant_every_version_is_marked_and_the_highest_of_each_selector_is_in_force()
            throws SQLException {
        try (Connection c = service()) {
            bind(c, TENANT);
            assertThat(marks(c)).as("every version activated, the lower ones out of force")
                .isEqualTo(MARKED);
            assertThat(inForce(c)).as("exactly one version per selector in force, the highest")
                .containsExactly("alpha 3", "beta 2");
            assertThat(scalar(c, "SELECT count(DISTINCT activated_at) || ' ' || "
                    + "count(DISTINCT left_force_at) FROM dispatch.definition_version"))
                .as("one time for both marks, the time of the migration's transaction")
                .isEqualTo("1 1");
            c.rollback();
        }
    }

    @Test
    void in_the_other_tenant_every_version_stays_not_yet_marked() throws SQLException {
        try (Connection c = service()) {
            bind(c, OTHER_TENANT);
            assertThat(marks(c)).as("both marks empty on every version of the other tenant")
                .isEqualTo(NOT_YET_MARKED);
            assertThat(inForce(c)).as("so none of them is in force").isEmpty();
            c.rollback();
        }
    }

    @Test
    void the_fill_bound_to_the_first_tenant_changes_no_version_of_the_other() throws SQLException {
        try (Connection c = service()) {
            bind(c, TENANT);
            assertThat(count(c, FILL)).as("the fill under the runtime role, bound to the first "
                + "tenant, changes nothing: V10 marked it, and the other is out of reach")
                .isZero();
            c.commit();
            bind(c, OTHER_TENANT);
            assertThat(marks(c)).as("observed under the binding of the other tenant")
                .isEqualTo(NOT_YET_MARKED);
            c.rollback();
        }
        try (Connection c = harness.adminConnection(url)) {
            c.setAutoCommit(false);
            try {
                assertThat(count(c, FILL))
                    .as("RED STATE, observed: run where no policy binds, the same statement "
                        + "marks the five versions of the other tenant, so the zero above is "
                        + "the binding")
                    .isEqualTo(5);
            } finally {
                c.rollback();
            }
        }
    }

    @Test
    void the_fill_bound_to_the_other_tenant_marks_it_and_a_second_run_changes_nothing()
            throws SQLException {
        try (Connection c = service()) {
            bind(c, OTHER_TENANT);
            assertThat(count(c, FILL)).as("the five versions of the other tenant").isEqualTo(5);
            assertThat(marks(c)).isEqualTo(MARKED);
            assertThat(inForce(c)).as("exactly one version per selector in force, the highest")
                .containsExactly("alpha 3", "beta 2");
            assertThat(count(c, FILL)).as("a second run changes no row").isZero();
            c.rollback();
        }
    }

    @Test
    void a_later_version_written_without_marks_is_the_one_in_force_after_the_next_fill()
            throws SQLException {
        try (Connection c = service()) {
            bind(c, TENANT);
            id(c, "INSERT INTO dispatch.definition_version (tenant_id, scope_id, selector_id, "
                + "version, verdict_required, outcome_required, state) VALUES (" + at(TENANT)
                + ", " + planted.alpha() + ", 4, false, false, 'draft') RETURNING id");
            assertThat(inForce(c)).as("before the fill the new version is not yet marked")
                .containsExactly("alpha 3", "beta 2");
            assertThat(count(c, FILL)).as("the new version activated, the one before it out")
                .isEqualTo(2);
            assertThat(marks(c)).containsExactly(
                "alpha 1 activated left", "alpha 2 activated left", "alpha 3 activated left",
                "alpha 4 activated -", "beta 1 activated left", "beta 2 activated -");
            assertThat(inForce(c)).containsExactly("alpha 4", "beta 2");
            assertThat(count(c, FILL)).as("and a further run changes nothing").isZero();
            c.rollback();
        }
    }

    @Test
    void the_fill_is_the_section_of_v10_and_stands_there_once() throws IOException {
        String migration = resource(V10);
        assertThat(section(migration))
            .as("the statement this class runs is the one V10 runs, character for character")
            .isEqualTo(FILL);
        assertThat(migration.split("UPDATE dispatch.definition_version", -1))
            .as("and V10 holds it once").hasSize(2);
        assertThat(section(migration.replace("max(d.version)", "min(d.version)")))
            .as("RED STATE, observed: a statement changed in V10 is no longer the constant")
            .isNotEqualTo(FILL);
    }

    // -----------------------------------------------------------------------

    /** The lists of one tenant this class writes besides the fill before V10. */
    private record Lists(long textField, long choiceField, long refField, long text,
                         long member) {
    }

    /**
     * Three fields marked many on the highest version of the first selector,
     * a list of text with one element on the start act, and its member.
     */
    private static Lists lists(Connection c, Planted p) throws SQLException {
        long textField = controlField(c, p, "tags", "text", true);
        long choiceField = id(c, "INSERT INTO dispatch.control_field (tenant_id, scope_id, "
            + "definition_version_id, name, type, enumeration_id, many) VALUES ("
            + at(p.tenant()) + ", " + p.alpha3() + ", 'levels', 'choice', " + p.levels()
            + ", true) RETURNING id");
        long refField = controlField(c, p, "links", "ref", true);
        long text = list(c, p, textField, "text");
        id(c, "INSERT INTO dispatch.field_list_element (tenant_id, scope_id, field_list_id, "
            + "control_field_id, ordinal, value_type, text_value) VALUES (" + at(p.tenant())
            + ", " + text + ", " + textField + ", 0, 'text', 'first') RETURNING id");
        long member = id(c, "INSERT INTO dispatch.instance_field_member (tenant_id, scope_id, "
            + "instance_id, control_field_id, field_list_id, ordinal, value_type, text_value, "
            + "selector_id, instance_number, field_name) VALUES (" + at(p.tenant()) + ", "
            + p.instance() + ", " + textField + ", " + text + ", 0, 'text', 'first', "
            + p.alpha() + ", 1, 'tags') RETURNING id");
        return new Lists(textField, choiceField, refField, text, member);
    }

    private static long list(Connection c, Planted p, long field, String type)
            throws SQLException {
        return id(c, "INSERT INTO dispatch.field_list (tenant_id, scope_id, act_id, "
            + "control_field_id, value_type) VALUES (" + at(p.tenant()) + ", " + p.start() + ", "
            + field + ", '" + type + "') RETURNING id");
    }

    private static long element(Connection c, long list, long field, int ordinal, Long parent,
                                String type, String columns, String values) throws SQLException {
        return id(c, "INSERT INTO dispatch.field_list_element (tenant_id, scope_id, "
            + "field_list_id, control_field_id, ordinal, parent_element_id, value_type, "
            + columns + ") VALUES (" + at(TENANT) + ", " + list + ", " + field + ", " + ordinal
            + ", " + parent + ", '" + type + "', " + values + ") RETURNING id");
    }

    /**
     * The rows an image before V10 writes, in one tenant: a selector alpha
     * with versions 1 to 3 and a selector beta with versions 1 and 2, the
     * highest of each active; on alpha 3 an enumeration and a field of every
     * type of V9; an instance started with a value of each; a sent task and a
     * draft.
     */
    private static Planted fill(Connection c, UUID tenant) throws SQLException {
        long alpha = id(c, "INSERT INTO dispatch.selector (tenant_id, scope_id, name) VALUES ("
            + at(tenant) + ", 'alpha') RETURNING id");
        long beta = id(c, "INSERT INTO dispatch.selector (tenant_id, scope_id, name) VALUES ("
            + at(tenant) + ", 'beta') RETURNING id");
        long alpha3 = 0;
        for (int version = 1; version <= 3; version++) {
            alpha3 = version(c, tenant, alpha, version, version == 3);
        }
        version(c, tenant, beta, 1, false);
        version(c, tenant, beta, 2, true);
        long levels = id(c, "INSERT INTO dispatch.enumeration (tenant_id, scope_id, "
            + "definition_version_id, name) VALUES (" + at(tenant) + ", " + alpha3 + ", 'level') "
            + "RETURNING id");
        long high = id(c, "INSERT INTO dispatch.enumeration_value (tenant_id, scope_id, "
            + "enumeration_id, value, ordinal) VALUES (" + at(tenant) + ", " + levels
            + ", 'high', 1) RETURNING id");
        long low = id(c, "INSERT INTO dispatch.enumeration_value (tenant_id, scope_id, "
            + "enumeration_id, value, ordinal) VALUES (" + at(tenant) + ", " + levels
            + ", 'low', 2) RETURNING id");
        long instance = id(c, "INSERT INTO dispatch.instance (tenant_id, scope_id, selector_id, "
            + "number, definition_version_id, title) VALUES (" + at(tenant) + ", " + alpha
            + ", 1, " + alpha3 + ", 'an instance') RETURNING id");
        long start = id(c, "INSERT INTO dispatch.act (tenant_id, scope_id, instance_id, "
            + "sequence, kind, actor_subject, at, to_state) VALUES (" + at(tenant) + ", "
            + instance + ", 1, 'start', 'probe-subject', now(), 'running') RETURNING id");
        Planted planted = new Planted(tenant, alpha, alpha3, instance, start, levels, high, low);
        for (String type : TYPES_OF_V9) {
            long field = id(c, "INSERT INTO dispatch.control_field (tenant_id, scope_id, "
                + "definition_version_id, name, type, enumeration_id) VALUES (" + at(tenant)
                + ", " + alpha3 + ", '" + type + "_field', '" + type + "', "
                + enumerationOf(type, planted) + ") RETURNING id");
            id(c, "INSERT INTO dispatch.field_value (tenant_id, scope_id, act_id, "
                + "control_field_id, value_type, enumeration_id, " + columnOf(type) + ") VALUES ("
                + at(tenant) + ", " + start + ", " + field + ", '" + type + "', "
                + enumerationOf(type, planted) + ", " + valueOf(type, planted) + ") RETURNING id");
        }
        id(c, "INSERT INTO dispatch.task (tenant_id, scope_id, instance_id, sub, state, "
            + "selector_id, instance_number) VALUES (" + at(tenant) + ", " + instance + ", 1, "
            + "'open', " + alpha + ", 1) RETURNING id");
        id(c, "INSERT INTO dispatch.task (tenant_id, scope_id, instance_id, sub, selector_id, "
            + "instance_number) VALUES (" + at(tenant) + ", " + instance + ", 2, " + alpha
            + ", 1) RETURNING id");
        return planted;
    }

    private static long version(Connection c, UUID tenant, long selector, int version,
                                boolean active) throws SQLException {
        return id(c, "INSERT INTO dispatch.definition_version (tenant_id, scope_id, selector_id, "
            + "version, verdict_required, outcome_required, state) VALUES (" + at(tenant) + ", "
            + selector + ", " + version + ", false, false, '" + (active ? "active" : "retired")
            + "') RETURNING id");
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

    private static String valueOf(String type, Planted p) {
        return switch (type) {
            case "boolean" -> "true";
            case "number" -> "3";
            case "date" -> "DATE '2031-03-04'";
            case "choice" -> String.valueOf(p.high());
            case "ref" -> "'https://example.org/item/7'";
            default -> "'a text'";
        };
    }

    private static String enumerationOf(String type, Planted p) {
        return "choice".equals(type) ? String.valueOf(p.levels()) : "NULL";
    }

    /** Every row of the tables V10 touches or reads, one line per row, in a fixed order. */
    private static List<String> rows(Connection c) throws SQLException {
        List<String> rows = new ArrayList<>();
        rows.addAll(strings(c, "SELECT concat_ws(' ', id, tenant_id, name, type, enumeration_id) "
            + "FROM dispatch.control_field ORDER BY id"));
        rows.addAll(strings(c, "SELECT concat_ws(' ', id, tenant_id, value_type, boolean_value, "
            + "number_value, date_value, text_value, choice_value_id) FROM dispatch.field_value "
            + "ORDER BY id"));
        rows.addAll(strings(c, "SELECT concat_ws(' ', id, tenant_id, selector_id, version, "
            + "verdict_required, outcome_required, state, seed) FROM dispatch.definition_version "
            + "ORDER BY id"));
        rows.addAll(strings(c, "SELECT concat_ws(' ', id, tenant_id, selector_id, number, "
            + "definition_version_id, state, created_at) FROM dispatch.instance ORDER BY id"));
        rows.addAll(strings(c, "SELECT concat_ws(' ', id, tenant_id, instance_id, kind, at) "
            + "FROM dispatch.act ORDER BY id"));
        rows.addAll(strings(c, "SELECT concat_ws(' ', id, tenant_id, state, sub, selector_id, "
            + "instance_number, created_at, due_date) FROM dispatch.task ORDER BY id"));
        return rows;
    }

    /** The marks of every version the bound tenant sees, by selector and number. */
    private static List<String> marks(Connection c) throws SQLException {
        return strings(c, "SELECT s.name || ' ' || v.version || ' ' || "
            + "CASE WHEN v.activated_at IS NULL THEN '-' ELSE 'activated' END || ' ' || "
            + "CASE WHEN v.left_force_at IS NULL THEN '-' ELSE 'left' END "
            + "FROM dispatch.definition_version v JOIN dispatch.selector s ON s.id = v.selector_id "
            + "ORDER BY s.name, v.version");
    }

    /** The versions in force the bound tenant sees: activated and not left. */
    private static List<String> inForce(Connection c) throws SQLException {
        return strings(c, "SELECT s.name || ' ' || v.version FROM dispatch.definition_version v "
            + "JOIN dispatch.selector s ON s.id = v.selector_id WHERE v.activated_at IS NOT NULL "
            + "AND v.left_force_at IS NULL ORDER BY s.name, v.version");
    }

    /** Whether row level security is enabled and forced on each new table, as {@code t t}. */
    private static Map<String, String> security(Connection c) throws SQLException {
        Map<String, String> out = new TreeMap<>();
        for (String line : strings(c, "SELECT relname || ' ' || relrowsecurity::text::char(1) "
                + "|| ' ' || relforcerowsecurity::text::char(1) FROM pg_class WHERE "
                + "relnamespace = 'dispatch'::regnamespace AND relname IN " + inList())) {
            String[] parts = line.split(" ", 2);
            out.put(parts[0], parts[1]);
        }
        return out;
    }

    /** The policies on each new table: name, USING and WITH CHECK. */
    private static Map<String, String> policies(Connection c) throws SQLException {
        Map<String, String> out = new TreeMap<>();
        for (String line : strings(c, "SELECT tablename || '|' || string_agg(policyname || ' ' "
                + "|| qual || ' ' || with_check, ';') FROM pg_policies WHERE schemaname = "
                + "'dispatch' AND tablename IN " + inList() + " GROUP BY tablename")) {
            String[] parts = line.split("\\|", 2);
            out.put(parts[0], parts[1]);
        }
        return out;
    }

    /** The privileges of the runtime role on each new table, from role_table_grants. */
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

    /**
     * The columns the runtime role may update on the new tables and on
     * definition_version, from role_column_grants.
     */
    private static Map<String, Set<String>> updatableColumns(Connection c) throws SQLException {
        Map<String, Set<String>> out = new TreeMap<>();
        for (String line : strings(c, "SELECT table_name || ' ' || column_name FROM "
                + "information_schema.role_column_grants WHERE grantee = '" + SERVICE_ROLE
                + "' AND table_schema = 'dispatch' AND privilege_type = 'UPDATE' AND "
                + "table_name IN ('field_list', 'field_list_element', 'instance_field_member', "
                + "'definition_version')")) {
            String[] parts = line.split(" ", 2);
            out.computeIfAbsent(parts[0], k -> new TreeSet<>()).add(parts[1]);
        }
        return out;
    }

    private static String inList() {
        return "('" + String.join("', '", NEW_TABLES) + "')";
    }

    /** The statement between the two marker lines of a migration's text. */
    private static String section(String migration) {
        int begin = migration.indexOf(FILL_BEGIN);
        int end = migration.indexOf(FILL_END);
        assertThat(begin).as("the migration marks the start of the fill").isNotNegative();
        assertThat(end).as("and its end").isGreaterThan(begin);
        return migration.substring(begin + FILL_BEGIN.length(), end);
    }

    private static String resource(String name) throws IOException {
        try (InputStream in = Thread.currentThread().getContextClassLoader()
                .getResourceAsStream(name)) {
            assertThat(in).as("%s is on the class path", name).isNotNull();
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static long controlField(Connection c, Planted p, String name, String type,
                                     boolean many) throws SQLException {
        return id(c, "INSERT INTO dispatch.control_field (tenant_id, scope_id, "
            + "definition_version_id, name, type, many) VALUES (" + at(p.tenant()) + ", "
            + p.alpha3() + ", '" + name + "', '" + type + "', " + many + ") RETURNING id");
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
