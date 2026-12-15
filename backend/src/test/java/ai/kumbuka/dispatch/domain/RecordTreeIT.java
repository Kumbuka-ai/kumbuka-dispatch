/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.boundary.RecordedStatements;
import ai.kumbuka.dispatch.surface.InstanceWire;
import ai.kumbuka.dispatch.surface.ListWire;
import ai.kumbuka.dispatch.surface.ReadWire;
import ai.kumbuka.dispatch.surface.TokenPrincipal;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.test.security.TestIdentityAssociation;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.ConfigProvider;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The core writes the tree of a field with members as the elements of a list
 * and reads it back as a JSON tree, with a type check that admits such
 * fields (REA-0027 D2, D3, D5, D7, D22, D24, D25).
 *
 * <p>The version is defined and activated through the calls, with a type
 * check enabled by the test profile alone (REA-0026 D26): a field with
 * members not marked many ({@code address}), one marked many ({@code
 * contacts}) with a member marked many ({@code phones}), and one whose
 * members nest a record two levels deep and a record marked many ({@code
 * site}); beside them a single text and a text marked many, which the core
 * keeps writing and projecting as before. Every row is read as the store
 * holds it, against the real database under the service's runtime role and
 * its forced row level security.
 *
 * <p>Four probes: the tree of a start and of an accepted delivery written
 * against D2 and read back as D22 gives it, in one query of the elements for
 * all lists in force, and the three values of a member marked many read as
 * the runtime role reads them with the tenant bound (R1); a tree that does
 * not fit its declaration stops the act with an internal error that carries
 * no value and leaves no row (R2); no element of a record and no field of an
 * unprojected type in the projection (R3).
 */
@QuarkusTest
@TestProfile(RecordTreeIT.RecordsAdmitted.class)
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class RecordTreeIT {

    /** The profile that enables the type check carrying fields with members. */
    public static class RecordsAdmitted implements QuarkusTestProfile {

        @Override
        public Set<Class<?>> getEnabledAlternatives() {
            return Set.of(RecordTypeCheck.class);
        }
    }

    /** The type of a field with members, as the enterprise part names it; test code only. */
    private static final String RECORD = "record";
    private static final String TEXT = "text";
    private static final String NAME = "name";
    private static final String TYPE = "type";
    private static final String FIELD = "field";
    private static final String VALUES = "values";
    private static final String REQUIRED = "required";

    private static final String SUMMARY = "summary";
    private static final String TAGS = "tags";
    private static final String ADDRESS = "address";
    private static final String STREET = "street";
    private static final String CITY = "city";
    private static final String CONTACTS = "contacts";
    private static final String PHONES = "phones";
    private static final String SITE = "site";
    private static final String LABEL = "label";
    private static final String LOCATION = "location";
    private static final String LAT = "lat";
    private static final String LON = "lon";
    private static final String VISITS = "visits";
    private static final String DAY = "day";

    /** A value the double hands the core that no answer and no refusal may give back. */
    private static final String UNFIT = "zz-unfit-4417";

    @Inject TestIdentityAssociation identity;
    @Inject RecordTypeCheck typeCheck;

    @BeforeEach
    void stage() {
        ReadWire.stage();
        typeCheck.reset();
    }

    // =======================================================================
    // R1: the tree written and read back
    // =======================================================================

    /**
     * A start writes each field with members as a list of elements of the
     * kinds D2 names, in the order of the declaration, each parent before its
     * child and each element of the type of its declaration; the read of the
     * instance answers the tree as it was sent, a member not sent absent, in
     * one query of the elements for all four lists in force.
     */
    @Test
    void a_start_writes_the_tree_of_a_record_and_the_read_answers_it() {
        String selector = defined("record-start");
        String instance = ListWire.started(selector, startValues());

        assertThat(elements(actOf(instance, "start")))
            .as("the elements of the start, by field, against D2 and D25")
            .containsExactly(
                "tags value - - 0 text x",
                "tags value - - 1 text y",
                "address record - - 0 record -",
                "address value street 0 0 text Main 1",
                "address value city 0 1 text Berlin",
                "contacts record - - 0 record -",
                "contacts value name 0 0 text Ada",
                "contacts list phones 0 1 text -",
                "contacts value phones 2 0 text 1",
                "contacts value phones 2 1 text 2",
                "contacts value phones 2 2 text 3",
                "contacts record - - 1 record -",
                "contacts value name 6 0 text Bob",
                "site record - - 0 record -",
                "site value label 0 0 text HQ",
                "site record location 0 1 record -",
                "site value lat 2 0 number 52",
                "site value lon 2 1 number 13",
                "site list visits 0 2 record -",
                "site record visits 5 0 record -",
                "site value day 6 0 date 2026-12-01");
        assertThat(lists(actOf(instance, "start")))
            .as("one list per field held as a list, of the type of its field, copied unread")
            .containsExactly("tags text", "address record", "contacts record", "site record");

        Read read = read(instance);
        assertThat(read.values())
            .as("the read answers each tree as it was sent")
            .containsEntry(SUMMARY, "a record probe")
            .containsEntry(TAGS, List.of("x", "y"))
            .containsEntry(ADDRESS, Map.of(STREET, "Main 1", CITY, "Berlin"))
            .containsEntry(CONTACTS, List.of(Map.of(NAME, "Ada", PHONES,
                List.of("1", "2", "3")), Map.of(NAME, "Bob")))
            .containsEntry(SITE, Map.of(LABEL, "HQ", LOCATION, Map.of(LAT, 52, LON, 13),
                VISITS, List.of(Map.of(DAY, "2026-12-01"))));
        assertThat(read.elementQueries())
            .as("the elements of the four lists in force are read in one query, so in no "
                + "more than one per list")
            .isEqualTo(1);
    }

    /**
     * A member marked many sent with three values is one element of the kind
     * list and three elements of the kind value under it, at the ordinals 0,
     * 1 and 2, each of the member and of the value type of its declaration,
     * as the service's runtime role reads them with the tenant bound; without
     * the tenant bound the forced row level security leaves it no row. The
     * read answers the three values in this order (REA-0027 D2, D25).
     */
    @Test
    void three_values_of_a_member_marked_many_are_a_list_of_three_value_elements() {
        String selector = defined("record-many");
        String instance = ListWire.started(selector, startValues());
        long act = actOf(instance, "start");
        String sql = "SELECT e.id, e.node_kind, m.name AS member, e.parent_element_id, "
            + "e.ordinal, e.value_type, d.type AS declared, e.text_value "
            + "FROM dispatch.field_list_element e "
            + "JOIN dispatch.field_list l ON l.id = e.field_list_id "
            + "JOIN dispatch.control_field f ON f.id = l.control_field_id "
            + "JOIN dispatch.control_field m ON m.id = e.member_field_id "
            + "JOIN dispatch.control_field d ON d.id = e.typed_field_id "
            + "WHERE l.act_id = ? AND f.name = ? AND m.name = ? ORDER BY e.id";

        List<Map<String, Object>> rows = asRuntimeRole(true, sql, act, CONTACTS, PHONES);
        List<String> lines = new ArrayList<>();
        Object list = null;
        for (Map<String, Object> row : rows) {
            Object parent = row.get("parent_element_id");
            String kind = String.valueOf(row.get("node_kind"));
            if ("list".equals(kind)) {
                list = row.get("id");
                lines.add(String.join(" ", kind, String.valueOf(row.get("member")),
                    String.valueOf(row.get("ordinal")), String.valueOf(row.get("value_type")),
                    String.valueOf(row.get("declared"))));
            } else {
                lines.add(String.join(" ", kind, String.valueOf(row.get("member")),
                    parent != null && parent.equals(list) ? "under-the-list" : "elsewhere",
                    String.valueOf(row.get("ordinal")), String.valueOf(row.get("value_type")),
                    String.valueOf(row.get("declared")), String.valueOf(row.get("text_value"))));
            }
        }
        assertThat(lines)
            .as("the member marked many, as the runtime role reads it with the tenant bound")
            .containsExactly(
                "list phones 1 text text",
                "value phones under-the-list 0 text text 1",
                "value phones under-the-list 1 text text 2",
                "value phones under-the-list 2 text text 3");
        assertThat(asRuntimeRole(false, sql, act, CONTACTS, PHONES))
            .as("without the tenant bound, the forced row level security leaves no row")
            .isEmpty();

        assertThat(read(instance).values().get(CONTACTS))
            .as("the read answers the three values in the order sent")
            .isEqualTo(List.of(Map.of(NAME, "Ada", PHONES, List.of("1", "2", "3")),
                Map.of(NAME, "Bob")));
    }

    /**
     * An accepted delivery writes its trees under its own act, a member not
     * sent without an element and an empty list as a list without elements,
     * and puts them in force: the read answers the trees of the delivery and
     * the list of the start the delivery did not write, again in one query.
     */
    @Test
    void an_accepted_delivery_writes_its_tree_and_puts_it_in_force() {
        String selector = defined("record-accept");
        String instance = ListWire.started(selector, startValues());
        ListWire.accepted(identity, selector, instance, deliveryValues());

        assertThat(elements(actOf(instance, "deliver")))
            .as("the elements of the delivery, by field, against D2 and D25")
            .containsExactly(
                "address record - - 0 record -",
                "address value city 0 0 text Hamburg",
                "site record - - 0 record -",
                "site value label 0 0 text Branch",
                "site record location 0 1 record -",
                "site value lat 2 0 number 53",
                "site list visits 0 2 record -");
        assertThat(lists(actOf(instance, "deliver")))
            .as("an empty list of records is a list without elements")
            .containsExactly("address record", "contacts record", "site record");

        Read read = read(instance);
        assertThat(read.values())
            .as("the trees of the accepted delivery are in force, the list of the start "
                + "it did not write stays")
            .containsEntry(TAGS, List.of("x", "y"))
            .containsEntry(ADDRESS, Map.of(CITY, "Hamburg"))
            .containsEntry(CONTACTS, List.of())
            .containsEntry(SITE, Map.of(LABEL, "Branch", LOCATION, Map.of(LAT, 53),
                VISITS, List.of()));
        assertThat(read.elementQueries())
            .as("the elements of the four lists in force are read in one query")
            .isEqualTo(1);
    }

    // =======================================================================
    // R2: a tree that does not fit its declaration
    // =======================================================================

    /**
     * Each tree the double hands over that does not fit the declaration --
     * a member its record does not declare, a value where members or a list
     * are declared, members where a value or a list is declared -- stops the
     * start with an internal error that carries no value, and no row of the
     * act stays. The same start with the trees as declared is written.
     */
    @Test
    void a_tree_that_does_not_fit_its_declaration_is_an_internal_error_and_rolled_back() {
        String selector = defined("record-unfit");
        Map<String, CheckedNode> unfit = new LinkedHashMap<>();
        unfit.put(ADDRESS, members(STREET, text("Main 1"), "zz_undeclared", text(UNFIT)));
        unfit.put(SITE, text(UNFIT));
        unfit.put(CONTACTS, new CheckedNode.Items(List.of(members(NAME,
            members(CITY, text(UNFIT))))));
        unfit.put(TAGS, members(STREET, text(UNFIT)));
        Map<String, CheckedNode> unfitList = new LinkedHashMap<>();
        unfitList.put(SITE, members(VISITS, members(DAY, text(UNFIT))));
        unfitList.put(CONTACTS, text(UNFIT));

        List<String> wrong = new ArrayList<>();
        Map<String, Long> before = DefinitionFixture.rowCounts();
        for (Map<String, CheckedNode> cases : List.of(unfit, unfitList)) {
            for (Map.Entry<String, CheckedNode> armed : cases.entrySet()) {
                typeCheck.reset();
                typeCheck.arm(armed.getKey(), armed.getValue());
                Response refused = InstanceWire.mcp("dispatch_start",
                    InstanceWire.startArguments(selector, startFields()));
                String at = armed.getKey() + " as " + armed.getValue();
                if (!refusedAs(refused, "UNEXPECTED_FAILURE")) {
                    wrong.add(at + ": " + refused.asString());
                } else if (refused.asString().contains(UNFIT)
                        || refused.asString().contains("zz_undeclared")) {
                    wrong.add(at + ": gives back what was sent: " + refused.asString());
                }
                if (!DefinitionFixture.rowCounts().equals(before)) {
                    wrong.add(at + ": left rows behind");
                    before = DefinitionFixture.rowCounts();
                }
            }
        }
        assertThat(wrong).as("each tree that does not fit is an internal error without a "
            + "value, rolled back").isEmpty();

        typeCheck.reset();
        ListWire.started(selector, startValues());
        assertThat(DefinitionFixture.rowCounts())
            .as("RED STATE, observed: the same start with the trees as declared is written")
            .isNotEqualTo(before);
    }

    // =======================================================================
    // R3: no projection of a record
    // =======================================================================

    /**
     * After a start and an accepted delivery, the projection of the lists in
     * force holds the members of the text marked many and nothing of a field
     * with members or of an element with a parent; the projection of single
     * values holds the single text alone.
     */
    @Test
    void no_element_of_a_record_and_no_unprojected_field_is_projected() {
        String selector = defined("record-projection");
        String instance = ListWire.started(selector, startValues());
        ListWire.accepted(identity, selector, instance, deliveryValues());
        long id = InstanceWire.instanceId(instance);

        assertThat(InstanceWire.rows("SELECT m.field_name, m.ordinal, m.text_value "
                + "FROM dispatch.instance_field_member m WHERE m.instance_id = ? "
                + "ORDER BY m.field_name, m.ordinal", id))
            .as("the members of the text marked many alone, the elements without a parent")
            .containsExactly(member(TAGS, 0, "x"), member(TAGS, 1, "y"));
        assertThat(InstanceWire.rows("SELECT f.name FROM dispatch.instance_field_value v "
                + "JOIN dispatch.field_value w ON w.id = v.field_value_id "
                + "JOIN dispatch.control_field f ON f.id = w.control_field_id "
                + "WHERE v.instance_id = ?", id))
            .as("the projection of single values holds the single text alone")
            .containsExactly(Map.of(NAME, SUMMARY));
        assertThat(InstanceWire.single("SELECT count(*) FROM dispatch.instance_field_member m "
                + "JOIN dispatch.control_field f ON f.id = m.control_field_id "
                + "WHERE m.instance_id = ? AND f.type = ?", id, RECORD))
            .as("no member of a field with members").isZero();
    }

    // -----------------------------------------------------------------------
    // The version, the calls and the rows
    // -----------------------------------------------------------------------

    /**
     * A selector with a version defined and activated through the calls,
     * with the fields of the class comment, in this order: a single text, a
     * text marked many, and the three fields with members; the start
     * contract and the result contract of the activity {@code review} name
     * the five fields without a parent.
     */
    private String defined(String prefix) {
        String selector = prefix + "-" + InstanceWire.suffix();
        new DefinitionFixture(InstanceWire.TENANT, InstanceWire.SCOPE).selector(selector);
        InstanceWire.asOfKind(identity, TokenPrincipal.HUMAN, InstanceWire.CONSOLE);
        Map<String, Object> defined = new LinkedHashMap<>();
        defined.put("scope", InstanceWire.SLUG);
        defined.put("selector", selector);
        defined.put(InstanceWire.FIELDS, version());
        Map<String, Object> answer = InstanceWire.answer(InstanceWire.mcp("dispatch_define",
            defined));
        Object number = ReadWire.fields(answer).get("version");
        InstanceWire.answer(InstanceWire.mcp("dispatch_activate", Map.of("scope",
            InstanceWire.SLUG, "selector", selector, "version", number)));
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        return selector;
    }

    private static Map<String, Object> version() {
        List<Map<String, Object>> schema = List.of(
            field(SUMMARY, TEXT, null, false),
            field(TAGS, TEXT, null, true),
            field(ADDRESS, RECORD, null, false),
            field(STREET, TEXT, 2, false),
            field(CITY, TEXT, 2, false),
            field(CONTACTS, RECORD, null, true),
            field(NAME, TEXT, 5, false),
            field(PHONES, TEXT, 5, true),
            field(SITE, RECORD, null, false),
            field(LABEL, TEXT, 8, false),
            field(LOCATION, RECORD, 8, false),
            field(LAT, "number", 10, false),
            field(LON, "number", 10, false),
            field(VISITS, RECORD, 8, true),
            field(DAY, "date", 13, false));
        List<Map<String, Object>> contract = new ArrayList<>();
        for (String name : List.of(SUMMARY, TAGS, ADDRESS, CONTACTS, SITE)) {
            contract.add(Map.of(FIELD, name, REQUIRED, false));
        }
        Map<String, Object> activity = new LinkedHashMap<>();
        activity.put(NAME, "review");
        activity.put("verdict_required", false);
        activity.put("outcome_required", false);
        activity.put("criteria_required", false);
        activity.put("input_kind", TEXT);
        activity.put("may_ask", false);
        activity.put("result_contract", contract);
        Map<String, Object> version = new LinkedHashMap<>();
        version.put("verdict_required", false);
        version.put("outcome_required", false);
        version.put("schema", schema);
        version.put("activities", List.of(activity));
        version.put("start_contract", contract);
        return version;
    }

    private static Map<String, Object> field(String name, String type, @Nullable Integer parent,
                                             boolean many) {
        Map<String, Object> field = new LinkedHashMap<>();
        field.put(NAME, name);
        field.put(TYPE, type);
        if (many) {
            field.put("many", true);
        }
        if (parent != null) {
            field.put("parent", parent);
        }
        return field;
    }

    /** The values of every start here: each field, the member phones of Bob not sent. */
    private static Map<String, Object> startValues() {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put(SUMMARY, "a record probe");
        values.put(TAGS, List.of("x", "y"));
        values.put(ADDRESS, Map.of(STREET, "Main 1", CITY, "Berlin"));
        values.put(CONTACTS, List.of(Map.of(NAME, "Ada", PHONES, List.of("1", "2", "3")),
            Map.of(NAME, "Bob")));
        values.put(SITE, Map.of(LABEL, "HQ", LOCATION, Map.of(LAT, 52, LON, 13),
            VISITS, List.of(Map.of(DAY, "2026-12-01"))));
        return values;
    }

    /** The fields of a start with {@link #startValues}. */
    private static Map<String, Object> startFields() {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("title", "a record probe");
        fields.put(VALUES, startValues());
        return fields;
    }

    /** The values of a delivery: a member not sent, an empty list of records, an empty member list. */
    private static Map<String, Object> deliveryValues() {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put(ADDRESS, Map.of(CITY, "Hamburg"));
        values.put(CONTACTS, List.of());
        values.put(SITE, Map.of(LABEL, "Branch", LOCATION, Map.of(LAT, 53), VISITS, List.of()));
        return values;
    }

    /** The one act of the kind given on the instance that wrote lists. */
    private static long actOf(String instance, String kind) {
        return InstanceWire.single("SELECT DISTINCT a.id FROM dispatch.act a "
            + "JOIN dispatch.field_list l ON l.act_id = a.id "
            + "WHERE a.instance_id = ? AND a.kind = ?", InstanceWire.instanceId(instance), kind);
    }

    /** The lists an act wrote, in the order written: the field and the value type. */
    private static List<String> lists(long act) {
        return InstanceWire.rows("SELECT f.name, l.value_type FROM dispatch.field_list l "
                + "JOIN dispatch.control_field f ON f.id = l.control_field_id "
                + "WHERE l.act_id = ? ORDER BY l.id", act).stream()
            .map(row -> row.get(NAME) + " " + row.get("value_type"))
            .toList();
    }

    /**
     * The elements an act wrote, in the order written, one line each: the
     * field of the list, the kind, the member (- at the top), the parent as
     * the position of its row among the rows of the same field (- at the
     * top), the ordinal, the value type and the value (- for none). Checks
     * on the way that every parent precedes its child and that the value type
     * is the type of the declaration the element carries.
     */
    private static List<String> elements(long act) {
        List<Map<String, Object>> rows = InstanceWire.rows("SELECT f.name AS field, "
            + "e.id, e.node_kind, m.name AS member, e.parent_element_id, e.ordinal, "
            + "e.value_type, d.type AS declared, coalesce(e.text_value, "
            + "e.number_value::text, e.date_value::text) AS value "
            + "FROM dispatch.field_list_element e "
            + "JOIN dispatch.field_list l ON l.id = e.field_list_id "
            + "JOIN dispatch.control_field f ON f.id = l.control_field_id "
            + "LEFT JOIN dispatch.control_field m ON m.id = e.member_field_id "
            + "JOIN dispatch.control_field d ON d.id = e.typed_field_id "
            + "WHERE l.act_id = ? ORDER BY e.id", act);
        Map<String, List<Long>> idsOfField = new HashMap<>();
        List<String> lines = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            String field = String.valueOf(row.get(FIELD));
            long id = ((Number) row.get("id")).longValue();
            Object parent = row.get("parent_element_id");
            if (parent != null) {
                assertThat(((Number) parent).longValue()).as("a parent precedes its child")
                    .isLessThan(id);
            }
            assertThat(row.get("value_type")).as("the type of the declaration, copied unread")
                .isEqualTo(row.get("declared"));
            List<Long> ids = idsOfField.computeIfAbsent(field, key -> new ArrayList<>());
            lines.add(String.join(" ", field, String.valueOf(row.get("node_kind")),
                row.get("member") == null ? "-" : String.valueOf(row.get("member")),
                parent == null ? "-"
                    : String.valueOf(ids.indexOf(((Number) parent).longValue())),
                String.valueOf(row.get("ordinal")), String.valueOf(row.get("value_type")),
                row.get("value") == null ? "-" : String.valueOf(row.get("value"))));
            ids.add(id);
        }
        return lines;
    }

    /**
     * Every row a statement answers, each by its column names, as the
     * service's runtime role, with the tenant of the calls bound or not.
     */
    private static List<Map<String, Object>> asRuntimeRole(boolean bound, String sql,
                                                           Object... values) {
        try (Connection c = DriverManager.getConnection(
                ConfigProvider.getConfig().getValue("test.db.url", String.class),
                SubstrateDatabaseResource.SERVICE_ROLE,
                SubstrateDatabaseResource.SERVICE_PASSWORD)) {
            if (bound) {
                try (PreparedStatement st = c.prepareStatement(
                        "SELECT set_config('app.tenant_id', ?, false)")) {
                    st.setString(1, InstanceWire.TENANT.toString());
                    st.execute();
                }
            }
            try (PreparedStatement st = c.prepareStatement(sql)) {
                for (int i = 0; i < values.length; i++) {
                    st.setObject(i + 1, values[i]);
                }
                List<Map<String, Object>> rows = new ArrayList<>();
                try (ResultSet rs = st.executeQuery()) {
                    ResultSetMetaData meta = rs.getMetaData();
                    while (rs.next()) {
                        Map<String, Object> row = new LinkedHashMap<>();
                        for (int i = 1; i <= meta.getColumnCount(); i++) {
                            row.put(meta.getColumnLabel(i), rs.getObject(i));
                        }
                        rows.add(row);
                    }
                }
                return rows;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("the rows could not be read as the runtime role", e);
        }
    }

    /** The values in force of a read by field, and the queries of the elements it issued. */
    private record Read(Map<String, Object> values, long elementQueries) {
    }

    @SuppressWarnings("unchecked")
    private static Read read(String instance) {
        RecordedStatements.clear();
        Map<String, Object> head = ReadWire.head(instance);
        long queries = RecordedStatements.recorded().stream()
            .filter(sql -> sql.contains("field_list_element"))
            .count();
        Map<String, Object> values = new LinkedHashMap<>();
        for (Map<String, Object> value
                : (List<Map<String, Object>>) ReadWire.fields(head).get(VALUES)) {
            values.put(String.valueOf(value.get(FIELD)), value.get("value"));
        }
        return new Read(values, queries);
    }

    /** Whether a call was refused with the reason given. */
    private static boolean refusedAs(Response call, String reason) {
        try {
            return reason.equals(InstanceWire.refusal(call).get(InstanceWire.REASON));
        } catch (AssertionError answered) {
            return false;
        }
    }

    private static Map<String, Object> member(String field, int ordinal, String text) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("field_name", field);
        row.put("ordinal", ordinal);
        row.put("text_value", text);
        return row;
    }

    private static CheckedNode text(String text) {
        return new CheckedNode.Value(TypedValue.ofText(text));
    }

    private static CheckedNode members(String name, CheckedNode node) {
        return new CheckedNode.Members(Map.of(name, node));
    }

    private static CheckedNode members(String name, CheckedNode node, String other,
                                       CheckedNode otherNode) {
        Map<String, CheckedNode> members = new LinkedHashMap<>();
        members.put(name, node);
        members.put(other, otherNode);
        return new CheckedNode.Members(members);
    }
}
