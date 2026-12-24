/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.tenancy;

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

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The indexes of the store line, V1 to V15, as the catalogue of the running
 * database holds them (REA-0010 step 5).
 *
 * <p>Two statements. First, the non-unique indexes of the schema {@code
 * dispatch} are exactly the ones {@link #NON_UNIQUE} writes down, each with
 * its table and its columns in their order: nothing more and nothing less. The
 * list is written here from the migrations under {@code db/store} and is never
 * read from them; an index a migration adds or drops shows up as a difference
 * to be written down deliberately. Second, every index of the schema but the
 * primary keys begins with {@code tenant_id, scope_id}, unique ones included:
 * every statement of the service names tenant and scope in each join because
 * every index it can use begins with them.
 *
 * <p>The red state of both is observed on every run, inside a transaction of
 * the test that is rolled back: with one index of the list dropped, and with
 * one index added that the list does not name, the comparison reports each.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class StoreIndexIT {

    /** One index: its name, its table, and its columns in their order. */
    record Index(String name, String table, String columns) {
    }

    /** The non-unique indexes of the store line after V15, written from its migrations. */
    static final List<Index> NON_UNIQUE = List.of(
        new Index("idx_act_task_sequence", "act", "tenant_id,scope_id,task_id,sequence"),
        new Index("idx_content_act", "content", "tenant_id,scope_id,act_id"),
        new Index("idx_elicitation_content_act", "elicitation_content",
            "tenant_id,scope_id,act_id"),
        new Index("idx_external_reference_kind_value", "external_reference",
            "tenant_id,scope_id,kind,value"),
        new Index("idx_field_value_control_field", "field_value",
            "tenant_id,scope_id,control_field_id"),
        // V11: the list of a field by its act, the read of a record in force
        // (REA-0027 D5).
        new Index("idx_field_list_control_field_act", "field_list",
            "tenant_id,scope_id,control_field_id,act_id"),
        new Index("idx_holding_task", "holding", "tenant_id,scope_id,task_id"),
        new Index("idx_instance_listing_created", "instance",
            "tenant_id,scope_id,selector_id,created_at,number"),
        new Index("idx_instance_field_value_choice", "instance_field_value",
            "tenant_id,scope_id,control_field_id,choice_value_id,instance_id"),
        new Index("idx_instance_field_value_date", "instance_field_value",
            "tenant_id,scope_id,control_field_id,date_value,instance_id"),
        new Index("idx_instance_field_value_listing_boolean", "instance_field_value",
            "tenant_id,scope_id,selector_id,field_name,boolean_value,instance_number"),
        new Index("idx_instance_field_value_listing_choice", "instance_field_value",
            "tenant_id,scope_id,selector_id,field_name,choice_ordinal,instance_number"),
        new Index("idx_instance_field_value_listing_date", "instance_field_value",
            "tenant_id,scope_id,selector_id,field_name,date_value,instance_number"),
        new Index("idx_instance_field_value_listing_number", "instance_field_value",
            "tenant_id,scope_id,selector_id,field_name,number_value,instance_number"),
        // V15: one listing index per time type, in the form of V7 (REA-0026 D31).
        new Index("idx_instance_field_value_listing_datetime", "instance_field_value",
            "tenant_id,scope_id,selector_id,field_name,datetime_value,instance_number"),
        new Index("idx_instance_field_value_listing_time", "instance_field_value",
            "tenant_id,scope_id,selector_id,field_name,time_value,instance_number"),
        new Index("idx_instance_field_value_listing_duration", "instance_field_value",
            "tenant_id,scope_id,selector_id,field_name,duration_value,instance_number"),
        new Index("idx_instance_field_value_number", "instance_field_value",
            "tenant_id,scope_id,control_field_id,number_value,instance_id"),
        // V10: one per type a membership can ask for, each partial on its type;
        // a value held in text_value is indexed by its digest (REA-0026 D4).
        new Index("idx_instance_field_member_boolean", "instance_field_member",
            "tenant_id,scope_id,selector_id,field_name,boolean_value,instance_number"),
        new Index("idx_instance_field_member_choice", "instance_field_member",
            "tenant_id,scope_id,selector_id,field_name,choice_value_id,instance_number"),
        new Index("idx_instance_field_member_date", "instance_field_member",
            "tenant_id,scope_id,selector_id,field_name,date_value,instance_number"),
        new Index("idx_instance_field_member_number", "instance_field_member",
            "tenant_id,scope_id,selector_id,field_name,number_value,instance_number"),
        new Index("idx_instance_field_member_ref", "instance_field_member",
            "tenant_id,scope_id,selector_id,field_name,<expression>,instance_number"),
        new Index("idx_instance_field_member_secret_ref", "instance_field_member",
            "tenant_id,scope_id,selector_id,field_name,<expression>,instance_number"),
        new Index("idx_instance_field_member_text", "instance_field_member",
            "tenant_id,scope_id,selector_id,field_name,<expression>,instance_number"),
        // V15: one per time type, partial on its type, on the value itself (REA-0026 D31).
        new Index("idx_instance_field_member_datetime", "instance_field_member",
            "tenant_id,scope_id,selector_id,field_name,datetime_value,instance_number"),
        new Index("idx_instance_field_member_time", "instance_field_member",
            "tenant_id,scope_id,selector_id,field_name,time_value,instance_number"),
        new Index("idx_instance_field_member_duration", "instance_field_member",
            "tenant_id,scope_id,selector_id,field_name,duration_value,instance_number"),
        new Index("idx_lease_holding", "lease", "tenant_id,scope_id,holding_id"),
        new Index("idx_receipt_holding", "receipt", "tenant_id,scope_id,holding_id"),
        new Index("idx_task_listing_address", "task",
            "tenant_id,scope_id,selector_id,instance_number,sub"),
        new Index("idx_task_listing_created", "task",
            "tenant_id,scope_id,selector_id,created_at,instance_number,sub"),
        new Index("idx_task_listing_due_date", "task",
            "tenant_id,scope_id,selector_id,due_date,instance_number,sub"),
        new Index("idx_task_state_addressed_role", "task",
            "tenant_id,scope_id,state,addressed_role,instance_id,sub"));

    /** The two columns every index but a primary key begins with. */
    private static final String TENANT_AND_SCOPE = "tenant_id,scope_id";

    /**
     * Every index of the schema {@code dispatch} but those of Flyway's history,
     * with whether it is unique and whether it is the primary key; its
     * columns in their order.
     */
    private static final String INDEXES = """
        SELECT i.relname AS name, t.relname AS tab, x.indisunique AS uniq,
               x.indisprimary AS pk,
               (SELECT string_agg(coalesce(a.attname, '<expression>'), ',' ORDER BY k.n)
                  FROM unnest(x.indkey) WITH ORDINALITY AS k(attnum, n)
                  LEFT JOIN pg_attribute a ON a.attrelid = t.oid AND a.attnum = k.attnum)
                 AS cols
          FROM pg_index x
          JOIN pg_class i ON i.oid = x.indexrelid
          JOIN pg_class t ON t.oid = x.indrelid
          JOIN pg_namespace n ON n.oid = t.relnamespace
         WHERE n.nspname = 'dispatch' AND t.relname <> 'flyway_schema_history'
         ORDER BY t.relname, i.relname
        """;

    /** One index as the catalogue holds it. */
    record Held(Index index, boolean unique, boolean primary) {
    }

    @Test
    void the_non_unique_indexes_are_exactly_the_written_list() throws SQLException {
        try (Connection c = admin()) {
            assertThat(differences(nonUnique(held(c))))
                .as("the non-unique indexes of the store line, V1 to V15, are those the list "
                    + "names, with their tables and columns in order, nothing more and nothing "
                    + "less; write an index a migration adds or drops into the list deliberately")
                .isEmpty();
        }
    }

    @Test
    void every_index_but_a_primary_key_begins_with_tenant_and_scope() throws SQLException {
        try (Connection c = admin()) {
            List<Held> held = held(c);
            assertThat(held).as("the catalogue answers the indexes of the schema").isNotEmpty();
            assertThat(held.stream().filter(index -> !index.primary())
                    .filter(index -> !index.index().columns().startsWith(TENANT_AND_SCOPE + ","))
                    .map(index -> index.index().name()))
                .as("every index but a primary key begins with tenant_id, scope_id, so every "
                    + "statement names both in each join")
                .isEmpty();
        }
    }

    @Test
    void a_dropped_and_an_added_index_are_each_reported() throws SQLException {
        try (Connection c = admin()) {
            c.setAutoCommit(false);
            try (Statement s = c.createStatement()) {
                s.execute("DROP INDEX dispatch.idx_lease_holding");
                assertThat(differences(nonUnique(held(c))))
                    .as("RED STATE, observed: an index of the list dropped in this transaction")
                    .containsExactly("missing: " + new Index("idx_lease_holding", "lease",
                        "tenant_id,scope_id,holding_id"));

                s.execute("CREATE INDEX idx_probe_extra ON dispatch.task (scope_id, tenant_id)");
                assertThat(differences(nonUnique(held(c))))
                    .as("RED STATE, observed: an index the list does not name, added in this "
                        + "transaction")
                    .contains("unlisted: " + new Index("idx_probe_extra", "task",
                        "scope_id,tenant_id"));
                assertThat(held(c).stream().filter(index -> !index.primary())
                        .filter(index -> !index.index().columns().startsWith(TENANT_AND_SCOPE))
                        .map(index -> index.index().name()))
                    .as("RED STATE, observed: an index that does not begin with tenant and scope")
                    .containsExactly("idx_probe_extra");
            } finally {
                c.rollback();
            }
        }
    }

    /** What the catalogue holds beside the list and what the list names that it does not. */
    private static List<String> differences(List<Index> held) {
        List<String> differences = new ArrayList<>();
        for (Index index : NON_UNIQUE) {
            if (!held.contains(index)) {
                differences.add("missing: " + index);
            }
        }
        for (Index index : held) {
            if (!NON_UNIQUE.contains(index)) {
                differences.add("unlisted: " + index);
            }
        }
        return differences;
    }

    private static List<Index> nonUnique(List<Held> held) {
        return held.stream().filter(index -> !index.unique()).map(Held::index).toList();
    }

    private static List<Held> held(Connection c) throws SQLException {
        List<Held> held = new ArrayList<>();
        try (Statement s = c.createStatement(); ResultSet rs = s.executeQuery(INDEXES)) {
            while (rs.next()) {
                held.add(new Held(new Index(rs.getString("name"), rs.getString("tab"),
                    rs.getString("cols")), rs.getBoolean("uniq"), rs.getBoolean("pk")));
            }
        }
        return held;
    }

    private static Connection admin() throws SQLException {
        var config = ConfigProvider.getConfig();
        return DriverManager.getConnection(
            config.getValue("test.db.url", String.class),
            config.getValue("test.db.admin.username", String.class),
            config.getValue("test.db.admin.password", String.class));
    }
}
