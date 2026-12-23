/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.boundary.RecordedStatements;
import ai.kumbuka.dispatch.platform.PlatformFixture;
import ai.kumbuka.dispatch.surface.InstanceWire;
import ai.kumbuka.dispatch.surface.ReadWire;
import ai.kumbuka.dispatch.surface.SurfaceFixture;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestIdentityAssociation;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.ConfigProvider;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.postgresql.PGConnection;

import java.io.IOException;
import java.io.StringReader;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The planner answers a filter by membership from the index of its type: asked
 * about the statement the service issues for a page of {@code query} narrowed
 * by a field marked many, as the service role with the tenant bound and row
 * level security forced, on the rows of the fixed generator of REA-0026 annex
 * A4, the plan of each of the seven types of the community part scans the
 * partial index of that type of annex A1 (REA-0026 S5, D4, D19, D31).
 *
 * <p>The generator, as annex A4 fixes it: 100,000 instances in one scope of
 * one tenant and 10,000 in each of two other tenants; one version with one
 * list field per type, {@code many_<type>}; the length of each list drawn
 * uniformly from 0 to 5, its values from 50 distinct values per field, all
 * 120,000 instances drawn from one {@link Random} seeded with 239, in a fixed
 * order -- the first tenant, then the two others; a page of 50; and the filter
 * takes the value the most instances of the first tenant hold. A list of a choice and of a ref
 * repeats no value, as the store's uniqueness requires; every list but one of
 * flags draws its values without repetition too, and a flag has two values
 * only, so its lists repeat them. The fifty values of a field are its number
 * plus a fixed origin in its type: the number itself, a day after 2026-01-01,
 * a text, a choice of an enumeration of fifty values, a document reference, a
 * secret reference; a flag is the parity of the number.
 *
 * <p>The rows are planted by SQL as the container's superuser, each tenant's
 * under its own tenant and scope, consistently with the store and under its
 * keys: per instance its start act, per field a list of that act -- also an
 * empty one -- with its elements, and the members of the list in force, which
 * are the elements of the start's list, with the copies of the instance and
 * the field. The drawn shape goes to a temporary table by {@code COPY} and
 * from there into the store, each step followed by the statistics of what it
 * wrote, so that the next one joins by them and not by the estimate of an
 * empty table.
 *
 * <p>The statement is the one Hibernate prepares for the page, recorded by
 * {@link RecordedStatements} while a call of {@code query} runs on the wire,
 * as in {@link TaskListingPlanIT}, and handed to {@code EXPLAIN (FORMAT JSON)}
 * with its parameters written in as constants by {@link
 * TaskListingPlanIT#bound}: each takes the value of the column it is compared
 * with, the value of the filter the most frequent one, the page the fifty-one
 * rows a page of fifty reads. The parameter of the digest of a text, a ref and
 * a secret reference stands inside the expression of the index, where no
 * column precedes it, and is written in first, as the same value. The
 * statements are recorded on two instances made by calls before the rows are
 * planted beside them.
 *
 * <p>RED STATE: the check reports a plan that scans no index of the type on
 * every build, from the statement of one type held to the index of another
 * and from the filter over {@code instance_field_value}
 * ({@link #the_check_reports_a_plan_that_scans_another_index}). Observed
 * 2026-12-12 in the checks of the commit that added this probe ahead of the
 * change: the recorded filter of a list found no instance, since no statement
 * read a member, and all three cases were red.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class MemberListingPlanIT {

    private static final UUID TENANT = InstanceWire.TENANT;
    private static final UUID SCOPE = InstanceWire.SCOPE;
    private static final int OBJECTS = 100_000;
    private static final int OTHER_OBJECTS = 10_000;
    private static final int LONGEST = 5;
    private static final int VALUES = 50;
    private static final long SEED = 239;
    private static final long FIRST_PLANTED = 100_000;
    private static final String QUERY = "dispatch_query";

    /** The seven types of the community part, in the order of DEC-0060/C1. */
    private static final List<String> TYPES = List.of("boolean", "number", "date", "text",
        "choice", "ref", "secret_ref");

    /** The index of annex A1 a filter by membership of each type scans, by its name in V10. */
    private static final Map<String, String> INDEX = Map.of(
        "boolean", "idx_instance_field_member_boolean",
        "number", "idx_instance_field_member_number",
        "date", "idx_instance_field_member_date",
        "text", "idx_instance_field_member_text",
        "choice", "idx_instance_field_member_choice",
        "ref", "idx_instance_field_member_ref",
        "secret_ref", "idx_instance_field_member_secret_ref");

    /** The first table a statement reads, which is the table its page lists. */
    private static final Pattern MAIN_TABLE = Pattern.compile("\\bfrom\\s+dispatch\\.(\\w+)\\s");

    /** The text a digest takes, where the parameter of the filter stands without a column. */
    private static final Pattern DIGESTED = Pattern.compile("replace\\(\\s*\\?\\s*,");

    private static final ObjectMapper JSON = new ObjectMapper();

    /** What the staging recorded and planted, once for the class. */
    private static @Nullable Staged staged;

    @Inject TestIdentityAssociation identity;

    /**
     * The statements recorded per type, the selector they list by its
     * surrogate, the constant of the most frequent value of each type, and
     * the surrogate of the field of each type, which a filter is bound to.
     */
    private record Staged(Map<String, String> statements, long selector,
                          Map<String, String> frequent, Map<String, Long> fields) {
    }

    @BeforeEach
    void stage() {
        stageOnce(identity);
    }

    private static synchronized void stageOnce(TestIdentityAssociation identity) {
        if (staged == null) {
            ReadWire.stage();
            SurfaceFixture.asConsole(identity);
            staged = staging();
        }
    }

    // -----------------------------------------------------------------------
    // The plans
    // -----------------------------------------------------------------------

    @Test
    void a_filter_by_membership_of_each_type_scans_the_index_of_its_type() {
        for (String type : TYPES) {
            JsonNode plan = plan(type);
            assertThat(scanned(plan))
                .as("fields.many_%s: the plan scans %s: %s", type, INDEX.get(type), plan)
                .contains(INDEX.get(type));
        }
    }

    @Test
    void the_most_frequent_value_is_held_by_instances_of_the_planted_tenant_alone() {
        for (String type : TYPES) {
            long holding = count("SELECT count(DISTINCT m.instance_id) "
                + "FROM dispatch.instance_field_member m WHERE m.selector_id = "
                + current().selector() + " AND m.field_name = 'many_" + type + "' AND m."
                + column(type) + " = " + current().frequent().get(type));
            assertThat(holding).as("the value fields.many_%s is filtered by is held by many of "
                + "the planted instances", type).isGreaterThan(OBJECTS / 25);
        }
    }

    // -----------------------------------------------------------------------
    // The check, red
    // -----------------------------------------------------------------------

    @Test
    void the_check_reports_a_plan_that_scans_another_index() {
        JsonNode number = plan("number");
        assertThat(scanned(number))
            .as("RED STATE, planted: the statement of a number held to the index of a date "
                + "is reported as one that does not scan it")
            .doesNotContain(INDEX.get("date"));
        JsonNode byValue = explain("SELECT i.id FROM dispatch.instance i WHERE i.tenant_id = '"
            + TENANT + "'::uuid AND i.scope_id = '" + SCOPE + "'::uuid AND i.selector_id = "
            + current().selector() + " AND EXISTS (SELECT 1 FROM dispatch.instance_field_value v "
            + "WHERE v.scope_id = i.scope_id AND v.instance_id = i.id AND v.field_name = "
            + "'many_number' AND v.number_value = " + current().frequent().get("number")
            + ") ORDER BY i.number LIMIT 51");
        assertThat(scanned(byValue))
            .as("RED STATE, planted: the filter over instance_field_value, as it read before "
                + "a list was a field it narrows by, scans no index of the members")
            .doesNotContain(INDEX.get("number"));
    }

    // -----------------------------------------------------------------------
    // The staging
    // -----------------------------------------------------------------------

    private static Staged current() {
        assertThat(staged).as("the staging ran").isNotNull();
        return staged;
    }

    /** The planted version: its selector, its version and its fields by type. */
    private record Planted(String name, long selector, long version, Map<String, Long> fields,
                           long enumeration) {
    }

    /**
     * The staging of the class: the statement of each type recorded on a few
     * instances made by calls, then the generator's rows planted beside them.
     */
    private static Staged staging() {
        Planted planted = plantVersion(TENANT, "plan-members-" + InstanceWire.suffix());
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("many_boolean", List.of(true));
        values.put("many_number", List.of(1, 2));
        values.put("many_date", List.of("2026-01-02"));
        values.put("many_text", List.of(text(1)));
        values.put("many_choice", List.of(level(1)));
        values.put("many_ref", List.of(ref(1)));
        values.put("many_secret_ref", List.of(secret(1)));
        ReadWire.started(planted.name(), Map.of("title", "recorded", "values", values));
        ReadWire.started(planted.name(), Map.of("title", "also recorded"));

        Map<String, String> recorded = new LinkedHashMap<>();
        for (String type : TYPES) {
            Object value = ((List<?>) values.get("many_" + type)).get(0);
            Map<String, Object> query = new LinkedHashMap<>();
            query.put("scope", InstanceWire.SLUG);
            query.put("selector", planted.name());
            query.put("object", "instance");
            query.put("fields", Map.of("many_" + type, value));
            RecordedStatements.clear();
            Map<String, Object> page = InstanceWire.answer(InstanceWire.mcp(QUERY, query));
            assertThat((List<?>) page.get("objects")).as("the recorded filter of %s lists the "
                + "instance that holds its value", type).hasSize(1);
            List<String> listing = RecordedStatements.recorded().stream()
                .filter(MemberListingPlanIT::isMemberListing).toList();
            assertThat(listing).as("the page of %s issued its statement", type).hasSize(1);
            recorded.put(type, listing.get(0));
        }

        Random generator = new Random(SEED);
        Map<String, Integer> frequent = plant(TENANT, planted, OBJECTS, generator, true);
        for (int other = 0; other < 2; other++) {
            UUID tenant = UUID.randomUUID();
            plant(tenant, plantVersion(tenant, "plan-members-other"), OTHER_OBJECTS, generator,
                false);
        }
        PlatformFixture.run("ANALYZE dispatch.instance", "ANALYZE dispatch.act",
            "ANALYZE dispatch.field_list", "ANALYZE dispatch.field_list_element",
            "ANALYZE dispatch.instance_field_member");

        Map<String, String> constants = new LinkedHashMap<>();
        for (String type : TYPES) {
            constants.put(type, constant(type, frequent.get(type), planted));
        }
        return new Staged(recorded, planted.selector(), constants, planted.fields());
    }

    /**
     * A selector with an active seeded version that declares one optional
     * field marked many per type, {@code many_<type>}, the choice of an
     * enumeration of fifty values, each in its start contract.
     */
    private static Planted plantVersion(UUID tenant, String name) {
        DefinitionFixture plant = new DefinitionFixture(tenant, SCOPE);
        long selector = plant.selector(name);
        long version = plant.version(selector, 1, "active", true, false, false);
        List<String> levels = new ArrayList<>();
        for (int v = 0; v < VALUES; v++) {
            levels.add(level(v));
        }
        long enumeration = plant.enumeration(version, "level", levels);
        Map<String, Long> fields = new LinkedHashMap<>();
        for (String type : TYPES) {
            long field = plant.field(version, "many_" + type, type,
                "choice".equals(type) ? enumeration : null, true);
            fields.put(type, field);
            plant.startField(version, field, false);
        }
        return new Planted(name, selector, version, fields, enumeration);
    }

    /**
     * Draws the lists of the instances given and plants them with their
     * instances, acts, lists, elements and members; answers, per type, the
     * value most instances hold where asked to count, the smallest of a tie.
     */
    private static Map<String, Integer> plant(UUID tenant, Planted planted, int objects,
                                              Random random, boolean count) {
        StringBuilder drawn = new StringBuilder();
        int[][] holding = new int[TYPES.size()][VALUES];
        for (int n = 1; n <= objects; n++) {
            for (int f = 0; f < TYPES.size(); f++) {
                boolean flag = "boolean".equals(TYPES.get(f));
                int length = random.nextInt(LONGEST + 1);
                Set<Integer> list = new HashSet<>();
                for (int ordinal = 0; ordinal < length; ordinal++) {
                    int value = random.nextInt(flag ? 2 : VALUES);
                    while (!flag && list.contains(value)) {
                        value = random.nextInt(VALUES);
                    }
                    list.add(value);
                    drawn.append(n).append('\t').append(f).append('\t').append(ordinal)
                        .append('\t').append(value).append('\n');
                }
                for (int value : list) {
                    holding[f][value]++;
                }
            }
        }
        insert(tenant, planted, objects, drawn.toString());
        Map<String, Integer> frequent = new LinkedHashMap<>();
        if (count) {
            for (int f = 0; f < TYPES.size(); f++) {
                int most = 0;
                for (int value = 1; value < VALUES; value++) {
                    if (holding[f][value] > holding[f][most]) {
                        most = value;
                    }
                }
                frequent.put(TYPES.get(f), most);
            }
        }
        return frequent;
    }

    /** Plants the instances and the drawn lists of one tenant, in one session. */
    private static void insert(UUID tenant, Planted planted, int objects, String drawn) {
        String t = "'" + tenant + "'::uuid";
        String s = "'" + SCOPE + "'::uuid";
        String ofSelector = " i.tenant_id = " + t + " AND i.scope_id = " + s
            + " AND i.selector_id = " + planted.selector() + " AND i.number > " + FIRST_PLANTED;
        try (Connection c = InstanceFixture.admin(); Statement st = c.createStatement()) {
            st.execute("CREATE TEMPORARY TABLE drawn (number BIGINT, field INTEGER, "
                + "ordinal INTEGER, value INTEGER)");
            st.execute("CREATE TEMPORARY TABLE planted_field (field INTEGER, control_field_id "
                + "BIGINT, type TEXT, name TEXT, enumeration_id BIGINT)");
            for (int f = 0; f < TYPES.size(); f++) {
                String type = TYPES.get(f);
                st.execute("INSERT INTO planted_field VALUES (" + f + ", "
                    + planted.fields().get(type) + ", '" + type + "', 'many_" + type + "', "
                    + ("choice".equals(type) ? planted.enumeration() : "NULL") + ")");
            }
            c.unwrap(PGConnection.class).getCopyAPI()
                .copyIn("COPY drawn FROM STDIN", new StringReader(drawn));
            st.execute("ANALYZE drawn");
            st.execute("ANALYZE planted_field");
            st.execute("INSERT INTO dispatch.instance (tenant_id, scope_id, selector_id, number, "
                + "definition_version_id, title, created_at) SELECT " + t + ", " + s + ", "
                + planted.selector() + ", " + FIRST_PLANTED + " + g, " + planted.version()
                + ", 'planted', timestamptz '2026-01-01 00:00:00+00' + g * interval '1 minute' "
                + "FROM generate_series(1, " + objects + ") g");
            st.execute("ANALYZE dispatch.instance");
            st.execute("INSERT INTO dispatch.act (tenant_id, scope_id, instance_id, sequence, "
                + "kind, actor_subject, path, at, to_state) SELECT i.tenant_id, i.scope_id, "
                + "i.id, 1, 'start', 'planted', 'interface', i.created_at, 'running' "
                + "FROM dispatch.instance i WHERE" + ofSelector);
            st.execute("ANALYZE dispatch.act");
            st.execute("INSERT INTO dispatch.field_list (tenant_id, scope_id, act_id, "
                + "control_field_id, value_type) SELECT a.tenant_id, a.scope_id, a.id, "
                + "f.control_field_id, f.type FROM dispatch.instance i JOIN dispatch.act a "
                + "ON a.tenant_id = i.tenant_id AND a.instance_id = i.id AND a.kind = 'start' "
                + "CROSS JOIN planted_field f WHERE" + ofSelector);
            st.execute("ANALYZE dispatch.field_list");
            st.execute("INSERT INTO dispatch.field_list_element (tenant_id, scope_id, "
                + "field_list_id, control_field_id, ordinal, value_type, enumeration_id, "
                + "boolean_value, number_value, date_value, text_value, choice_value_id) "
                + "SELECT l.tenant_id, l.scope_id, l.id, l.control_field_id, d.ordinal, f.type, "
                + "f.enumeration_id, "
                + "CASE WHEN f.type = 'boolean' THEN d.value % 2 = 0 END, "
                + "CASE WHEN f.type = 'number' THEN d.value END, "
                + "CASE WHEN f.type = 'date' THEN date '2026-01-01' + d.value END, "
                + "CASE f.type WHEN 'text' THEN 'planted-' || d.value "
                + "WHEN 'ref' THEN 'document://acme/' || d.value "
                + "WHEN 'secret_ref' THEN 'vault:planted-' || d.value END, "
                + "CASE WHEN f.type = 'choice' THEN e.id END "
                + "FROM drawn d JOIN planted_field f ON f.field = d.field "
                + "JOIN dispatch.instance i ON i.number = " + FIRST_PLANTED + " + d.number "
                + "JOIN dispatch.act a ON a.tenant_id = i.tenant_id AND a.instance_id = i.id "
                + "AND a.kind = 'start' "
                + "JOIN dispatch.field_list l ON l.tenant_id = a.tenant_id AND l.act_id = a.id "
                + "AND l.control_field_id = f.control_field_id "
                + "LEFT JOIN dispatch.enumeration_value e ON f.type = 'choice' "
                + "AND e.tenant_id = i.tenant_id AND e.enumeration_id = f.enumeration_id "
                + "AND e.value = 'level-' || d.value WHERE" + ofSelector);
            st.execute("ANALYZE dispatch.field_list_element");
            st.execute("INSERT INTO dispatch.instance_field_member (tenant_id, scope_id, "
                + "instance_id, control_field_id, field_list_id, ordinal, value_type, "
                + "boolean_value, number_value, date_value, text_value, choice_value_id, "
                + "selector_id, instance_number, field_name) SELECT e.tenant_id, e.scope_id, "
                + "i.id, e.control_field_id, e.field_list_id, e.ordinal, e.value_type, "
                + "e.boolean_value, e.number_value, e.date_value, e.text_value, "
                + "e.choice_value_id, i.selector_id, i.number, f.name "
                + "FROM dispatch.instance i JOIN dispatch.act a ON a.tenant_id = i.tenant_id "
                + "AND a.instance_id = i.id AND a.kind = 'start' "
                + "JOIN dispatch.field_list l ON l.tenant_id = a.tenant_id AND l.act_id = a.id "
                + "JOIN dispatch.field_list_element e ON e.tenant_id = l.tenant_id "
                + "AND e.field_list_id = l.id "
                + "JOIN planted_field f ON f.control_field_id = e.control_field_id WHERE"
                + ofSelector);
        } catch (SQLException | IOException e) {
            throw new IllegalStateException("the generator's rows could not be planted", e);
        }
        long members = count("SELECT count(*) FROM dispatch.instance_field_member m "
            + "JOIN dispatch.instance i ON i.id = m.instance_id WHERE" + ofSelector);
        long elements = count("SELECT count(*) FROM dispatch.field_list_element e "
            + "JOIN dispatch.field_list l ON l.id = e.field_list_id "
            + "JOIN dispatch.act a ON a.id = l.act_id JOIN dispatch.instance i "
            + "ON i.id = a.instance_id WHERE" + ofSelector);
        assertThat(members).as("every element drawn of %s is a member of a list in force",
            tenant).isEqualTo(drawn.chars().filter(ch -> ch == '\n').count())
            .isEqualTo(elements);
    }

    // -----------------------------------------------------------------------
    // The values
    // -----------------------------------------------------------------------

    private static String text(int value) {
        return "planted-" + value;
    }

    private static String level(int value) {
        return "level-" + value;
    }

    private static String ref(int value) {
        return "document://acme/" + value;
    }

    private static String secret(int value) {
        return "vault:planted-" + value;
    }

    /** The column of a member a type compares in. */
    private static String column(String type) {
        return switch (type) {
            case "boolean" -> "boolean_value";
            case "number" -> "number_value";
            case "date" -> "date_value";
            case "choice" -> "choice_value_id";
            default -> "text_value";
        };
    }

    /** The value of the number given in the type given, as a constant of SQL. */
    private static String constant(String type, int value, Planted planted) {
        return switch (type) {
            case "boolean" -> String.valueOf(value % 2 == 0);
            case "number" -> String.valueOf(value);
            case "date" -> "(date '2026-01-01' + " + value + ")";
            case "text" -> "'" + text(value) + "'";
            case "ref" -> "'" + ref(value) + "'";
            case "secret_ref" -> "'" + secret(value) + "'";
            case "choice" -> String.valueOf(count("SELECT id FROM dispatch.enumeration_value "
                + "WHERE enumeration_id = " + planted.enumeration() + " AND value = '"
                + level(value) + "'"));
            default -> throw new IllegalArgumentException(type);
        };
    }

    // -----------------------------------------------------------------------
    // The plan
    // -----------------------------------------------------------------------

    /**
     * Whether a statement is the page statement of a listing of instances
     * narrowed by a member: it reads the instances first, asks for a member,
     * and orders.
     */
    private static boolean isMemberListing(String sql) {
        String lower = sql.toLowerCase(Locale.ROOT);
        Matcher main = MAIN_TABLE.matcher(lower);
        return main.find() && "instance".equals(main.group(1))
            && lower.contains("dispatch.instance_field_member") && lower.contains(" order by ");
    }

    /** The plan of the statement recorded for a type, its parameters written in. */
    private static JsonNode plan(String type) {
        String sql = current().statements().get(type);
        assertThat(sql).as("the statement of %s was recorded", type).isNotNull();
        String value = current().frequent().get(type);
        Map<String, String> constants = new LinkedHashMap<>();
        constants.put("tenant_id", "'" + TENANT + "'::uuid");
        constants.put("scope_id", "'" + SCOPE + "'::uuid");
        constants.put("selector_id", String.valueOf(current().selector()));
        constants.put("field_name", "'many_" + type + "'");
        constants.put("control_field_id", String.valueOf(current().fields().get(type)));
        constants.put(column(type), value);
        String digested = DIGESTED.matcher(sql).replaceAll(Matcher.quoteReplacement(
            "replace(" + value + ","));
        return explain(TaskListingPlanIT.bound(digested, constants));
    }

    /** The names of the indexes a plan scans, by any kind of scan. */
    private static List<String> scanned(JsonNode plan) {
        List<String> names = new ArrayList<>();
        collect(plan, names);
        return names;
    }

    private static void collect(JsonNode node, List<String> names) {
        if (node.path("Node Type").asText().contains("Index") && node.has("Index Name")) {
            names.add(node.path("Index Name").asText());
        }
        for (JsonNode child : node.path("Plans")) {
            collect(child, names);
        }
    }

    /** The plan of a statement, as the service role with the tenant bound. */
    private static JsonNode explain(String sql) {
        var config = ConfigProvider.getConfig();
        try (Connection c = DriverManager.getConnection(config.getValue("test.db.url",
                String.class), SubstrateDatabaseResource.SERVICE_ROLE,
                SubstrateDatabaseResource.SERVICE_PASSWORD);
             Statement s = c.createStatement()) {
            s.execute("SELECT set_config('app.tenant_id', '" + TENANT + "', false)");
            try (ResultSet rs = s.executeQuery("EXPLAIN (FORMAT JSON) " + sql)) {
                rs.next();
                return JSON.readTree(rs.getString(1)).get(0).get("Plan");
            }
        } catch (SQLException | IOException e) {
            throw new IllegalStateException("the plan could not be read: " + sql, e);
        }
    }

    /** One number a statement of the container's superuser answers. */
    private static long count(String sql) {
        try (Connection c = InstanceFixture.admin(); Statement s = c.createStatement();
             ResultSet rs = s.executeQuery(sql)) {
            rs.next();
            return rs.getLong(1);
        } catch (SQLException e) {
            throw new IllegalStateException("the count could not be read: " + sql, e);
        }
    }
}
