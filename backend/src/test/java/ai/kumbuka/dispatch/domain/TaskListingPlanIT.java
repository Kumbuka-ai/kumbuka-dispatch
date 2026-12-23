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

import java.io.IOException;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The planner walks the index of a listing's order and sorts nothing: asked
 * about the statement the service issues for a page of {@code query}, as the
 * service role, with the tenant bound, on a selector of twenty thousand tasks
 * and one of twenty thousand instances with their values in force, among the
 * rows of another selector of the tenant and of another tenant (D41, D42).
 *
 * <p>The statement is the one Hibernate prepares for the page, recorded by
 * {@link RecordedStatements} while a call of {@code query} runs on the wire,
 * and handed to {@code EXPLAIN} with its parameters written in as constants:
 * each parameter takes the value of the column it is compared with, the page
 * takes the fifty-one rows a page of fifty reads. The plan belongs to the
 * statement that runs and not to one written to resemble it. The values are
 * not the page's own: the tenant, the scope, the selector and the field are,
 * but the keyset of a continued page is a position in the middle of the rows
 * planted here. That is deliberate and enough, because the finding is which
 * index the planner walks and whether it sorts: that turns on the shape of the
 * statement and on the indexes, and a keyset walk plans alike wherever in the
 * keyset it starts. A parameter the check cannot place by its column fails
 * the test with the statement, rather than being guessed.
 *
 * <p>The statements are recorded once, on a handful of instances and tasks
 * made by calls, and only then are the twenty thousand rows planted by SQL
 * beside them: a planted row carries the columns a listing reads and no
 * commission, so a call that answered it would answer something the service
 * never wrote.
 *
 * <p>Every declared sort is held: the tasks by the address and by creation,
 * the instances by the address and by creation, and the instances by a
 * control field of each sortable type in both parts of its page -- the
 * instances with a value along the index of the type, those without one
 * along the address of V1. Each in ascending order on a first page and in
 * descending order on a continued one, which walks the index backward.
 *
 * <p>The check reports each offence it exists for on every build, from the
 * planted cases of {@link #the_checks_report_each_offence_they_exist_for}: a
 * statement that sorts, an index the plan does not walk, and a walk in the
 * other direction.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class TaskListingPlanIT {

    private static final UUID TENANT = InstanceWire.TENANT;
    private static final UUID SCOPE = InstanceWire.SCOPE;
    private static final int ROWS = 20_000;
    private static final long FIRST_PLANTED = 100_000;
    private static final String QUERY = "dispatch_query";
    private static final String TITLE = "title";
    private static final String VALUES = "values";
    private static final String ASC = "asc";
    private static final String DESC = "desc";

    private static final String ADDRESS_INDEX = "idx_task_listing_address";
    private static final String TASK_CREATED_INDEX = "idx_task_listing_created";
    private static final String INSTANCE_ADDRESS_INDEX = "uq_instance_selector_number";
    private static final String INSTANCE_CREATED_INDEX = "idx_instance_listing_created";

    /** The four sortable types, by the field planted of each and the index of its type. */
    private static final Map<String, String> FIELD_INDEX = Map.of(
        "amount", "idx_instance_field_value_listing_number",
        "due", "idx_instance_field_value_listing_date",
        "priority", "idx_instance_field_value_listing_choice",
        "urgent", "idx_instance_field_value_listing_boolean");

    private static final Pattern TUPLE = Pattern.compile("\\(\\s*([\\w.]+(?:\\s*,\\s*[\\w.]+)+)"
        + "\\s*\\)\\s*(<=|>=|<|>)\\s*\\(\\s*(\\?(?:\\s*,\\s*\\?)+)\\s*\\)",
        Pattern.CASE_INSENSITIVE);
    /** The operators a comparison of a column with a parameter takes, in the order tried. */
    private static final List<String> OPERATORS = List.of("=", "<>", "!=", "<=", ">=", "<", ">");
    private static final Pattern ROWS_READ = Pattern.compile("(fetch\\s+(?:first|next)|limit)\\s+\\?",
        Pattern.CASE_INSENSITIVE);
    private static final Pattern OFFSET = Pattern.compile("offset\\s+\\?", Pattern.CASE_INSENSITIVE);

    /** The first table a statement reads, which is the table its page lists. */
    private static final Pattern MAIN_TABLE = Pattern.compile("\\bfrom\\s+dispatch\\.(\\w+)\\s");

    /** The comparison of the selector a page statement narrows by. */
    private static final Pattern BY_SELECTOR = Pattern.compile("selector_id\\s*=\\s*\\?");

    private static final ObjectMapper JSON = new ObjectMapper();

    /** What the staging recorded and planted, once for the class. */
    private static @Nullable Staged staged;

    @Inject TestIdentityAssociation identity;

    /**
     * The statements recorded per case, the selectors they list, by their
     * surrogates, and the control fields of the selector of instances, by name.
     */
    private record Staged(Map<String, String> statements, long taskSelector,
                          long instanceSelector, Map<String, Long> fieldIds) {
    }

    @BeforeEach
    void stage() {
        stageOnce(identity);
    }

    /** Records and plants for the first test of the class; the others find it done. */
    private static synchronized void stageOnce(TestIdentityAssociation identity) {
        if (staged == null) {
            ReadWire.stage();
            SurfaceFixture.asConsole(identity);
            staged = recordAndPlant();
        }
    }

    // -----------------------------------------------------------------------
    // Tasks
    // -----------------------------------------------------------------------

    @Test
    void the_tasks_by_their_address_walk_the_address_index_and_sort_nothing() {
        assertThat(offences(plan("tasks id asc", tasks()), ADDRESS_INDEX, false))
            .as("a first page, ascending").isEmpty();
        assertThat(offences(plan("tasks id desc after", tasks()), ADDRESS_INDEX, true))
            .as("a continued page, descending, walks the index backward").isEmpty();
    }

    @Test
    void the_tasks_by_creation_walk_the_creation_index_and_sort_nothing() {
        assertThat(offences(plan("tasks created_at asc", tasks()), TASK_CREATED_INDEX, false))
            .as("a first page, ascending").isEmpty();
        assertThat(offences(plan("tasks created_at desc after", tasks()), TASK_CREATED_INDEX,
            true)).as("a continued page, descending, walks the index backward").isEmpty();
    }

    // -----------------------------------------------------------------------
    // Instances
    // -----------------------------------------------------------------------

    @Test
    void the_instances_by_their_address_walk_the_address_key_of_v1_and_sort_nothing() {
        assertThat(offences(plan("instances id asc", instances(null)), INSTANCE_ADDRESS_INDEX,
            false)).as("a first page, ascending").isEmpty();
        assertThat(offences(plan("instances id desc after", instances(null)),
            INSTANCE_ADDRESS_INDEX, true)).as("a continued page, descending").isEmpty();
    }

    @Test
    void the_instances_by_creation_walk_the_creation_index_and_sort_nothing() {
        assertThat(offences(plan("instances created_at asc", instances(null)),
            INSTANCE_CREATED_INDEX, false)).as("a first page, ascending").isEmpty();
        assertThat(offences(plan("instances created_at desc after", instances(null)),
            INSTANCE_CREATED_INDEX, true)).as("a continued page, descending").isEmpty();
    }

    @Test
    void the_instances_by_a_field_walk_the_index_of_its_type_then_the_address_and_sort_nothing() {
        for (Map.Entry<String, String> field : FIELD_INDEX.entrySet()) {
            String name = field.getKey();
            assertThat(offences(plan("valued " + name + " asc", instances(name)),
                field.getValue(), false))
                .as("fields.%s, a first page, the instances with a value", name).isEmpty();
            assertThat(offences(plan("unvalued " + name + " asc", instances(name)),
                INSTANCE_ADDRESS_INDEX, false))
                .as("fields.%s, a first page, the instances without one", name).isEmpty();
            assertThat(offences(plan("valued " + name + " desc after", instances(name)),
                field.getValue(), true))
                .as("fields.%s, a continued page, descending, with a value", name).isEmpty();
            assertThat(offences(plan("unvalued " + name + " desc after", instances(name)),
                INSTANCE_ADDRESS_INDEX, true))
                .as("fields.%s, a continued page, descending, without one", name).isEmpty();
        }
    }

    // -----------------------------------------------------------------------
    // The check, red
    // -----------------------------------------------------------------------

    @Test
    void the_checks_report_each_offence_they_exist_for() {
        String byTitle = "SELECT t.id FROM dispatch.task t WHERE t.tenant_id = '" + TENANT
            + "'::uuid AND t.scope_id = '" + SCOPE + "'::uuid AND t.selector_id = "
            + current().taskSelector() + " ORDER BY t.title, t.instance_number, t.sub LIMIT 51";
        assertThat(offences(explain(byTitle), ADDRESS_INDEX, false))
            .as("RED STATE, planted: a statement ordered by a column no index carries is "
                + "reported as one that sorts")
            .anyMatch(offence -> offence.startsWith("sorts"));

        JsonNode byAddress = plan("tasks id asc", tasks());
        assertThat(offences(byAddress, TASK_CREATED_INDEX, false))
            .as("RED STATE, planted: the order by the address held to the creation index is "
                + "reported as a walk of no such index")
            .contains("walks no " + TASK_CREATED_INDEX);
        assertThat(offences(byAddress, ADDRESS_INDEX, true))
            .as("RED STATE, planted: an ascending walk held to a descending order is reported "
                + "as a walk in the other direction")
            .contains("walks " + ADDRESS_INDEX + " Forward");
    }

    // -----------------------------------------------------------------------
    // The staging
    // -----------------------------------------------------------------------

    private static Staged current() {
        assertThat(staged).as("the staging ran").isNotNull();
        return staged;
    }

    /**
     * Records the statement of every case on a few objects made by calls, and
     * then plants the rows the planner is asked about.
     */
    private static Staged recordAndPlant() {
        Map<String, String> recorded = new LinkedHashMap<>();
        String taskSelector = ReadWire.plant("plan-tasks");
        String instance = String.valueOf(ReadWire.started(taskSelector, Map.of(TITLE, "tasks"))
            .get(InstanceWire.ADDRESS));
        ReadWire.drafted(taskSelector, instance, Map.of(TITLE, "one"));
        ReadWire.drafted(taskSelector, instance, Map.of(TITLE, "two"));
        for (String sort : List.of("id", "created_at")) {
            Map<String, Object> query = query(taskSelector, "task", sort);
            recorded.put("tasks " + sort + " " + ASC,
                first(query, ASC, 1, isListingOf("task", false)).get(0));
            recorded.put("tasks " + sort + " " + DESC + " after",
                continued(query, isListingOf("task", false)).get(0));
        }

        Fields fields = plantFields();
        ReadWire.started(fields.selector(), Map.of(TITLE, "a", VALUES, Map.of("amount", 3,
            "due", "2026-05-01", "priority", "high", "urgent", true)));
        ReadWire.started(fields.selector(), Map.of(TITLE, "b", VALUES, Map.of("amount", 7,
            "due", "2026-07-01", "priority", "low", "urgent", false)));
        ReadWire.started(fields.selector(), Map.of(TITLE, "c"));
        for (String sort : List.of("id", "created_at")) {
            Map<String, Object> query = query(fields.selector(), "instance", sort);
            recorded.put("instances " + sort + " " + ASC,
                first(query, ASC, 1, isListingOf("instance", false)).get(0));
            recorded.put("instances " + sort + " " + DESC + " after",
                continued(query, isListingOf("instance", false)).get(0));
        }
        for (String name : FIELD_INDEX.keySet()) {
            Map<String, Object> query = query(fields.selector(), "instance", "fields." + name);
            recorded.put("valued " + name + " " + ASC,
                first(query, ASC, 2, isListingOf("instance_field_value", false)).get(0));
            recorded.put("unvalued " + name + " " + ASC,
                first(query, ASC, 2, isListingOf("instance", true)).get(0));
            List<String> valued = new ArrayList<>();
            List<String> unvalued = new ArrayList<>();
            continuedBoth(query, valued, unvalued);
            recorded.put("valued " + name + " " + DESC + " after", valued.get(0));
            recorded.put("unvalued " + name + " " + DESC + " after", unvalued.get(0));
        }

        long tasks = selectorId(taskSelector);
        long instances = selectorId(fields.selector());
        plantRows(tasks, fields, instances);
        return new Staged(recorded, tasks, instances, fields.ids());
    }

    /** The control fields of the selector of instances, by name. */
    private record Fields(String selector, long version, Map<String, Long> ids, long low,
                          long high) {
    }

    /**
     * A selector with an active seeded version whose start contract takes
     * four optional fields, one of each sortable type: the number {@code
     * amount}, the date {@code due}, the choice {@code priority} of low and
     * high, and the boolean {@code urgent}.
     */
    private static Fields plantFields() {
        DefinitionFixture plant = new DefinitionFixture(TENANT, SCOPE);
        String name = "plan-instances-" + InstanceWire.suffix();
        long version = plant.version(plant.selector(name), 1, "active", true, false, false);
        long levels = plant.enumeration(version, "level", List.of("low", "high"));
        Map<String, Long> ids = new LinkedHashMap<>();
        ids.put("amount", plant.field(version, "amount", "number", null));
        ids.put("due", plant.field(version, "due", "date", null));
        ids.put("priority", plant.field(version, "priority", "choice", levels));
        ids.put("urgent", plant.field(version, "urgent", "boolean", null));
        ids.values().forEach(field -> plant.startField(version, field, false));
        long low = InstanceWire.single("SELECT id FROM dispatch.enumeration_value "
            + "WHERE enumeration_id = ? AND value = 'low'", levels);
        long high = InstanceWire.single("SELECT id FROM dispatch.enumeration_value "
            + "WHERE enumeration_id = ? AND value = 'high'", levels);
        return new Fields(name, version, ids, low, high);
    }

    /**
     * Twenty thousand instances with a task each in the selector of tasks;
     * twenty thousand instances in the selector of instances, nine in ten of
     * them with a value of each field; and as many again in another selector
     * of the tenant and in the same scope of another tenant. Each instance is
     * created a minute after the one before it. Then the statistics.
     */
    private static void plantRows(long taskSelector, Fields fields, long instanceSelector) {
        long fieldValue = InstanceWire.single("SELECT min(field_value_id) "
            + "FROM dispatch.instance_field_value WHERE selector_id = ?", instanceSelector);
        plantInstances(TENANT, taskSelector, version(taskSelector));
        plantTasks(taskSelector);
        plantInstances(TENANT, instanceSelector, fields.version());
        plantValues(instanceSelector, fields, fieldValue);

        DefinitionFixture neighbour = new DefinitionFixture(TENANT, SCOPE);
        long other = neighbour.selector("plan-other-" + InstanceWire.suffix());
        long otherVersion = neighbour.version(other, 1, "active", true, false, false);
        long otherAmount = neighbour.field(otherVersion, "amount", "number", null);
        plantInstances(TENANT, other, otherVersion);
        plantTasks(other);
        PlatformFixture.run("INSERT INTO dispatch.instance_field_value (tenant_id, scope_id, "
            + "instance_id, control_field_id, field_value_id, number_value, selector_id, "
            + "instance_number, field_name) SELECT i.tenant_id, i.scope_id, i.id, " + otherAmount
            + ", " + fieldValue + ", i.number % 1000, i.selector_id, i.number, 'amount' "
            + "FROM dispatch.instance i WHERE i.selector_id = " + other);

        UUID otherTenant = UUID.randomUUID();
        DefinitionFixture foreign = new DefinitionFixture(otherTenant, SCOPE);
        long foreignSelector = foreign.selector("plan-foreign");
        plantInstances(otherTenant, foreignSelector,
            foreign.version(foreignSelector, 1, "active", true, false, false));
        plantTasks(foreignSelector);

        PlatformFixture.run("ANALYZE dispatch.instance", "ANALYZE dispatch.task",
            "ANALYZE dispatch.instance_field_value");
    }

    private static void plantInstances(UUID tenant, long selector, long version) {
        PlatformFixture.run("INSERT INTO dispatch.instance (tenant_id, scope_id, selector_id, "
            + "number, definition_version_id, title, created_at) SELECT '" + tenant + "', '"
            + SCOPE + "', " + selector + ", " + FIRST_PLANTED + " + g, " + version
            + ", 'planted', timestamptz '2026-01-01 00:00:00+00' + g * interval '1 minute' "
            + "FROM generate_series(1, " + ROWS + ") g");
    }

    private static void plantTasks(long selector) {
        PlatformFixture.run("INSERT INTO dispatch.task (tenant_id, scope_id, instance_id, sub, "
            + "state, created_at, selector_id, instance_number) SELECT i.tenant_id, i.scope_id, "
            + "i.id, 1, 'open', i.created_at, i.selector_id, i.number FROM dispatch.instance i "
            + "WHERE i.selector_id = " + selector + " AND i.number > " + FIRST_PLANTED);
    }

    private static void plantValues(long selector, Fields fields, long fieldValue) {
        String from = " FROM dispatch.instance i WHERE i.selector_id = " + selector
            + " AND i.number > " + FIRST_PLANTED + " AND i.number % 10 <> 0";
        String head = "INSERT INTO dispatch.instance_field_value (tenant_id, scope_id, "
            + "instance_id, control_field_id, field_value_id, selector_id, instance_number, "
            + "field_name, ";
        String common = "i.tenant_id, i.scope_id, i.id, %d, " + fieldValue
            + ", i.selector_id, i.number, '%s', ";
        PlatformFixture.run(
            head + "number_value) SELECT " + common.formatted(fields.ids().get("amount"), "amount")
                + "i.number % 1000" + from,
            head + "date_value) SELECT " + common.formatted(fields.ids().get("due"), "due")
                + "date '2026-01-01' + (i.number % 365)::int" + from,
            head + "boolean_value) SELECT " + common.formatted(fields.ids().get("urgent"),
                "urgent") + "i.number % 2 = 0" + from,
            head + "choice_value_id, choice_ordinal) SELECT "
                + common.formatted(fields.ids().get("priority"), "priority")
                + "CASE WHEN i.number % 2 = 0 THEN " + fields.high() + " ELSE " + fields.low()
                + " END, CASE WHEN i.number % 2 = 0 THEN 2 ELSE 1 END" + from);
    }

    private static long selectorId(String name) {
        return InstanceWire.single("SELECT id FROM dispatch.selector WHERE tenant_id = ? "
            + "AND scope_id = ? AND name = ?", TENANT, SCOPE, name);
    }

    private static long version(long selector) {
        return InstanceWire.single("SELECT id FROM dispatch.definition_version "
            + "WHERE selector_id = ?", selector);
    }

    // -----------------------------------------------------------------------
    // The recording
    // -----------------------------------------------------------------------

    private static Map<String, Object> query(String selector, String object, String sort) {
        Map<String, Object> query = new LinkedHashMap<>();
        query.put("scope", InstanceWire.SLUG);
        query.put("selector", selector);
        query.put("object", object);
        query.put("sort", sort);
        return query;
    }

    /** The statements a first page records that the test given admits, in order. */
    private static List<String> first(Map<String, Object> query, String direction, int pageSize,
                                      Predicate<String> admitted) {
        Map<String, Object> page = new LinkedHashMap<>(query);
        page.put("direction", direction);
        page.put("page_size", pageSize);
        RecordedStatements.clear();
        InstanceWire.answer(InstanceWire.mcp(QUERY, page));
        return recorded(admitted, page);
    }

    /** The statements the second page of one descending by one records that the test admits. */
    private static List<String> continued(Map<String, Object> query, Predicate<String> admitted) {
        Map<String, Object> page = secondPage(query);
        RecordedStatements.clear();
        InstanceWire.answer(InstanceWire.mcp(QUERY, page));
        return recorded(admitted, page);
    }

    /** The two parts of the second page of a listing by a field, descending by one. */
    private static void continuedBoth(Map<String, Object> query, List<String> valued,
                                      List<String> unvalued) {
        Map<String, Object> page = secondPage(query);
        RecordedStatements.clear();
        InstanceWire.answer(InstanceWire.mcp(QUERY, page));
        valued.addAll(recorded(isListingOf("instance_field_value", false), page));
        unvalued.addAll(recorded(isListingOf("instance", true), page));
    }

    private static Map<String, Object> secondPage(Map<String, Object> query) {
        Map<String, Object> page = new LinkedHashMap<>(query);
        page.put("direction", DESC);
        page.put("page_size", 1);
        Object cursor = InstanceWire.answer(InstanceWire.mcp(QUERY, page)).get("next_cursor");
        assertThat(cursor).as("a first page of one of %s hands out a cursor", query).isNotNull();
        page.put("after", cursor);
        return page;
    }

    private static List<String> recorded(Predicate<String> admitted, Map<String, Object> page) {
        List<String> found = RecordedStatements.recorded().stream().filter(admitted).toList();
        assertThat(found).as("the page %s issued its statement", page).isNotEmpty();
        return found;
    }

    /**
     * Whether a statement is the page statement of a listing of the table
     * given: it reads that table first, compares the selector and orders; the
     * second part of a listing by a field, and only it, asks for the instances
     * without a value.
     */
    private static Predicate<String> isListingOf(String table, boolean withoutValue) {
        return sql -> {
            String lower = sql.toLowerCase(Locale.ROOT);
            Matcher main = MAIN_TABLE.matcher(lower);
            return main.find() && main.group(1).equals(table)
                && BY_SELECTOR.matcher(lower).find() && lower.contains(" order by ")
                && lower.contains("not exists") == withoutValue;
        };
    }

    // -----------------------------------------------------------------------
    // The plan
    // -----------------------------------------------------------------------

    /** The constants of the tasks' statements, by the column each parameter is compared with. */
    private static Map<String, String> tasks() {
        Map<String, String> constants = constants();
        constants.put("selector_id", String.valueOf(current().taskSelector()));
        return constants;
    }

    /**
     * The constants of the instances' statements, by column; the name of the
     * field sorted by where there is one, and the surrogate of its one
     * declaration, which the sort is bound to.
     */
    private static Map<String, String> instances(@Nullable String field) {
        Map<String, String> constants = constants();
        constants.put("selector_id", String.valueOf(current().instanceSelector()));
        if (field != null) {
            constants.put("field_name", "'" + field + "'");
            constants.put("control_field_id", String.valueOf(current().fieldIds().get(field)));
        }
        return constants;
    }

    /** The constants every statement shares, and a position in the middle of the planted rows. */
    private static Map<String, String> constants() {
        Map<String, String> constants = new LinkedHashMap<>();
        constants.put("tenant_id", "'" + TENANT + "'::uuid");
        constants.put("scope_id", "'" + SCOPE + "'::uuid");
        constants.put("created_at", "'2026-01-07 00:00:00+00'::timestamptz");
        constants.put("instance_number", String.valueOf(FIRST_PLANTED + ROWS / 2));
        constants.put("number", String.valueOf(FIRST_PLANTED + ROWS / 2));
        constants.put("sub", "1");
        constants.put("number_value", "500");
        constants.put("date_value", "'2026-07-01'::date");
        constants.put("choice_ordinal", "1");
        constants.put("boolean_value", "false");
        return constants;
    }

    /** The plan of the statement recorded for a case, its parameters written in. */
    private static JsonNode plan(String recorded, Map<String, String> constants) {
        String sql = current().statements().get(recorded);
        assertThat(sql).as("the statement of %s was recorded", recorded).isNotNull();
        return explain(bound(sql, constants));
    }

    /**
     * A recorded statement with every parameter written in as the constant of
     * the column it is compared with: one by one, a tuple of the keyset by its
     * columns in order, each parameter of a list after {@code IN} as the
     * constant of its column, and the rows a page reads.
     */
    static String bound(String sql, Map<String, String> constants) {
        StringBuilder tuples = new StringBuilder();
        Matcher tuple = TUPLE.matcher(sql);
        while (tuple.find()) {
            String[] columns = tuple.group(1).split(",");
            long parameters = tuple.group(3).chars().filter(c -> c == '?').count();
            assertThat(parameters).as("a tuple of as many parameters as columns: %s", sql)
                .isEqualTo(columns.length);
            List<String> values = new ArrayList<>();
            for (String column : columns) {
                values.add(constant(column.strip(), constants, sql));
            }
            tuple.appendReplacement(tuples, Matcher.quoteReplacement("(" + tuple.group(1) + ")"
                + tuple.group(2) + "(" + String.join(", ", values) + ")"));
        }
        tuple.appendTail(tuples);

        StringBuilder compared = new StringBuilder();
        String text = listsBound(tuples.toString(), constants, sql);
        int from = 0;
        for (Comparison comparison : comparisons(text)) {
            compared.append(text, from, comparison.start()).append(comparison.column())
                .append(comparison.operator()).append(comparison.cast())
                .append(constant(comparison.column(), constants, sql));
            from = comparison.end();
        }
        compared.append(text, from, text.length());

        String paged = ROWS_READ.matcher(compared.toString()).replaceAll("$1 51");
        String bound = OFFSET.matcher(paged).replaceAll("offset 0");
        assertThat(bound).as("every parameter placed by its column: %s", sql).doesNotContain("?");
        return bound;
    }

    /**
     * A statement with each parameter of a list after {@code in} written in
     * as the constant of the column before it, as a set of declarations is
     * bound: a column, a blank, {@code in}, and in parentheses parameters
     * alone, separated by commas. A scan over the characters, so each is read
     * a bounded number of times.
     */
    static String listsBound(String text, Map<String, String> constants, String sql) {
        String lower = text.toLowerCase(Locale.ROOT);
        StringBuilder bound = new StringBuilder();
        int from = 0;
        int at = lower.indexOf(" in", from);
        while (at >= 0) {
            int columnStart = at;
            while (columnStart > from && columnCharacter(text.charAt(columnStart - 1))) {
                columnStart--;
            }
            int open = blanksFrom(text, at + 3);
            int close = open < text.length() && text.charAt(open) == '('
                ? text.indexOf(')', open) : -1;
            String list = close < 0 ? "" : text.substring(open + 1, close);
            if (columnStart < at && list.contains("?")
                    && list.replace("?", "").replace(",", "").isBlank()) {
                String value = constant(text.substring(columnStart, at), constants, sql);
                bound.append(text, from, open + 1).append(list.replace("?", value)).append(')');
                from = close + 1;
            }
            at = lower.indexOf(" in", Math.max(at + 3, from));
        }
        return bound.append(text, from, text.length()).toString();
    }

    /**
     * A column compared with a parameter: where it stands in the statement,
     * the column, the operator, and the opening of a cast around the
     * parameter, empty where there is none.
     */
    record Comparison(int start, int end, String column, String operator, String cast) {
    }

    /**
     * Every comparison of a column with a parameter, left to right: a column
     * name of word characters and dots, an operator, and a parameter, perhaps
     * inside a cast, with any white space between them. A scan over the
     * characters, so each is read a bounded number of times.
     */
    static List<Comparison> comparisons(String sql) {
        List<Comparison> found = new ArrayList<>();
        int at = 0;
        while (at < sql.length()) {
            if (!columnCharacter(sql.charAt(at))) {
                at++;
                continue;
            }
            int end = at;
            while (end < sql.length() && columnCharacter(sql.charAt(end))) {
                end++;
            }
            Comparison comparison = comparisonAfter(sql, at, end);
            if (comparison == null) {
                at = end;
            } else {
                found.add(comparison);
                at = comparison.end();
            }
        }
        return found;
    }

    /** The comparison whose column runs from start to end; absent where none follows it. */
    private static @Nullable Comparison comparisonAfter(String sql, int start, int end) {
        int operatorAt = blanksFrom(sql, end);
        String operator = OPERATORS.stream().filter(op -> sql.startsWith(op, operatorAt))
            .findFirst().orElse(null);
        if (operator == null) {
            return null;
        }
        int parameterAt = blanksFrom(sql, operatorAt + operator.length());
        int castEnd = castFrom(sql, parameterAt);
        if (castEnd >= 0 && castEnd < sql.length() && sql.charAt(castEnd) == '?') {
            return new Comparison(start, castEnd + 1, sql.substring(start, end), operator,
                sql.substring(parameterAt, castEnd));
        }
        if (parameterAt < sql.length() && sql.charAt(parameterAt) == '?') {
            return new Comparison(start, parameterAt + 1, sql.substring(start, end), operator, "");
        }
        return null;
    }

    /** Where the opening {@code cast(} at the position given ends, with its blanks; -1 where none. */
    private static int castFrom(String sql, int at) {
        if (!sql.regionMatches(true, at, "cast", 0, 4)) {
            return -1;
        }
        int open = blanksFrom(sql, at + 4);
        if (open >= sql.length() || sql.charAt(open) != '(') {
            return -1;
        }
        return blanksFrom(sql, open + 1);
    }

    /** The first position from the one given that is no white space. */
    private static int blanksFrom(String sql, int at) {
        int next = at;
        while (next < sql.length() && blank(sql.charAt(next))) {
            next++;
        }
        return next;
    }

    /** White space as a regular expression's {@code \s} reads it: blank, tab, line breaks, feeds. */
    private static boolean blank(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == 0x0B || c == '\f' || c == '\r';
    }

    private static boolean columnCharacter(char c) {
        return c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9'
            || c == '_' || c == '.';
    }

    private static String constant(String column, Map<String, String> constants, String sql) {
        String name = column.substring(column.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        String constant = constants.get(name);
        assertThat(constant).as("a constant for the column %s of %s", name, sql).isNotNull();
        return constant;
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

    /**
     * What a plan does that a listing's page must not: a node that sorts, no
     * walk of the index of the order, or a walk of it in the other direction.
     *
     * @param backward whether the order is descending, which walks the index backward
     */
    static List<String> offences(JsonNode plan, String index, boolean backward) {
        List<JsonNode> nodes = new ArrayList<>();
        collect(plan, nodes);
        List<String> offences = new ArrayList<>();
        for (JsonNode node : nodes) {
            String type = node.path("Node Type").asText();
            if (type.equals("Sort") || type.equals("Incremental Sort")) {
                offences.add("sorts " + node.path("Sort Key"));
            }
        }
        List<JsonNode> walks = nodes.stream()
            .filter(node -> index.equals(node.path("Index Name").asText()))
            .filter(node -> node.path("Node Type").asText().startsWith("Index"))
            .toList();
        if (walks.isEmpty()) {
            offences.add("walks no " + index);
        }
        String expected = backward ? "Backward" : "Forward";
        for (JsonNode walk : walks) {
            String direction = walk.path("Scan Direction").asText();
            if (!expected.equals(direction)) {
                offences.add("walks " + index + " " + direction);
            }
        }
        return offences;
    }

    private static void collect(JsonNode node, List<JsonNode> into) {
        into.add(node);
        for (JsonNode child : node.path("Plans")) {
            collect(child, into);
        }
    }
}
