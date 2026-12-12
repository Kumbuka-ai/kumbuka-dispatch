/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import ai.kumbuka.dispatch.domain.DefinitionFixture;
import ai.kumbuka.dispatch.platform.PlatformFixture;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestIdentityAssociation;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code query} of the instances of a selector on both surfaces (REA-0010
 * D40, D41, D42, D18; ADR-0049): the state, a reference of each kind while it
 * holds and after it ended, the values in force of control fields of each
 * sortable type; a value delivered and not yet accepted is no value in force;
 * the sorts by the address, by creation and by a control field of each
 * sortable type, both directions, walked a page of two at a time; and a field
 * name two versions declare with two types.
 *
 * <p>The selector of the sorts is planted here with two versions. Each
 * declares {@code amount} a number, {@code due} a date, {@code priority} a
 * choice of low, mid and high, {@code urgent} a flag, {@code note} a text, and
 * {@code code}: a number in version 1, a text in version 2. The enumeration of
 * version 1 is stored last value first, that of version 2 first value first,
 * so an order by the store's key of a choice is in neither version the order
 * of its values. Six instances are started, three on each version:
 *
 * <pre>
 *   number version amount due        priority urgent code
 *   1      1       5      2026-03-01 mid      true   7
 *   2      1       2      2026-01-15 high     false
 *   3      1
 *   4      2       2      2026-02-01 low      true   "7"
 *   5      2       9      2026-01-15 high            "abc"
 *   6      2
 * </pre>
 *
 * <p>Every expectation is written here from D41 and D42: an instance with a
 * value comes before every one without, the values in their order and equal
 * values by the number, both in the direction asked for, and the instances
 * without a value by their number, in that direction too.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class QueryInstancesIT {

    private static final String QUERY = "dispatch_query";
    private static final String OBJECT = "object";
    private static final String INSTANCE = "instance";
    private static final String STATE = "state";
    private static final String SORT = "sort";
    private static final String DIRECTION = "direction";
    private static final String DESC = "desc";
    private static final String PAGE_SIZE = "page_size";
    private static final String AFTER = "after";
    private static final String NEXT_CURSOR = "next_cursor";
    private static final String OBJECTS = "objects";
    private static final String REFERENCE = "reference";
    private static final String REFERENCE_KIND = "reference_kind";
    private static final String ITEM = "item";
    private static final String KIND = "kind";
    private static final String VALUE = "value";
    private static final String VALUES = "values";
    private static final String TITLE = "title";
    private static final String TEXT = "text";
    private static final String AMOUNT = "amount";
    private static final String DUE = "due";
    private static final String PRIORITY = "priority";
    private static final String URGENT = "urgent";
    private static final String CODE = "code";
    private static final String BY_CODE = "fields.code";
    private static final String HIGH = "high";
    private static final String NUMBER = "number";
    private static final String LEVEL = "level";
    private static final String MARKED = "zz-reference-4711";
    private static final String RECEIPT = "receipt";
    private static final List<String> LEVELS = List.of("low", "mid", HIGH);

    @Inject TestIdentityAssociation identity;

    @BeforeEach
    void stage() {
        PlatformFixture.grantDirectoryAccess();
        InstanceWire.as(identity, InstanceWire.CONSOLE);
    }

    // -----------------------------------------------------------------------
    // The filters
    // -----------------------------------------------------------------------

    @Test
    void state_reference_and_values_in_force_narrow_the_instances_listed() {
        String selector = InstanceWire.plant("query-filters").selector();
        Map<String, Object> first = ReadWire.started(selector, start("first", Map.of(AMOUNT, 3,
            DUE, "2026-05-01", PRIORITY, HIGH, URGENT, true)));
        Map<String, Object> second = ReadWire.started(selector, start("second",
            Map.of(AMOUNT, 5)));
        Map<String, Object> third = ReadWire.started(selector, start("third", Map.of(AMOUNT, 3)));
        InstanceWire.answer(InstanceWire.mcp("dispatch_conclude", Map.of(InstanceWire.ADDRESS,
            third.get(InstanceWire.ADDRESS), InstanceWire.TOKEN, InstanceWire.token(third),
            InstanceWire.FIELDS, Map.of(TEXT, "zz-return-text"))));
        refer("dispatch_reference_attach", first, ITEM);
        refer("dispatch_reference_attach", second, REFERENCE);

        assertThat(numbers(selector, Map.of(STATE, "running"))).containsExactly(1L, 2L);
        assertThat(numbers(selector, Map.of(STATE, "closed"))).containsExactly(3L);

        assertThat(numbers(selector, Map.of(REFERENCE, MARKED, REFERENCE_KIND, ITEM)))
            .as("the value as an item").containsExactly(1L);
        assertThat(numbers(selector, Map.of(REFERENCE, MARKED, REFERENCE_KIND, REFERENCE)))
            .as("the same value as a reference of the other kind").containsExactly(2L);

        assertThat(numbers(selector, Map.of(InstanceWire.FIELDS, Map.of(AMOUNT, 3))))
            .as("a number, running and closed").containsExactly(1L, 3L);
        assertThat(numbers(selector, Map.of(STATE, "running", InstanceWire.FIELDS,
                Map.of(AMOUNT, 3))))
            .as("and with the state").containsExactly(1L);
        assertThat(numbers(selector, Map.of(InstanceWire.FIELDS, Map.of(PRIORITY, HIGH))))
            .as("a choice: the instances without a value in force of it are not listed")
            .containsExactly(1L);
        assertThat(numbers(selector, Map.of(InstanceWire.FIELDS, Map.of(DUE, "2026-05-01"))))
            .as("a date").containsExactly(1L);
        assertThat(numbers(selector, Map.of(InstanceWire.FIELDS, Map.of(URGENT, true))))
            .as("a flag").containsExactly(1L);
        assertThat(numbers(selector, Map.of(InstanceWire.FIELDS, Map.of(AMOUNT, 3, PRIORITY,
                HIGH))))
            .as("two fields, both held").containsExactly(1L);
        assertThat(numbers(selector, Map.of(InstanceWire.FIELDS, Map.of(DUE, "2026-05-02"))))
            .as("a date no instance carries").isEmpty();

        refer("dispatch_reference_detach", first, ITEM);
        refer("dispatch_reference_detach", second, REFERENCE);
        assertThat(numbers(selector, Map.of(REFERENCE, MARKED, REFERENCE_KIND, ITEM)))
            .as("an ended item narrows to none").isEmpty();
        assertThat(numbers(selector, Map.of(REFERENCE, MARKED, REFERENCE_KIND, REFERENCE)))
            .as("an ended reference narrows to none").isEmpty();
    }

    @Test
    void a_value_delivered_and_not_accepted_is_no_value_in_force_until_its_acceptance() {
        String selector = ReadWire.plant("query-in-force");
        String instance = String.valueOf(ReadWire.started(selector, start("in force",
            Map.of(AMOUNT, 1))).get(InstanceWire.ADDRESS));
        String task = String.valueOf(ReadWire.sent(selector, instance, Map.of(TITLE, "a task"))
            .get(InstanceWire.ADDRESS));
        InstanceWire.as(identity, InstanceWire.EXECUTOR);
        Map<String, Object> claimed = InstanceWire.answer(InstanceWire.mcp("dispatch_claim",
            Map.of(InstanceWire.ADDRESS, task)));
        Map<String, Object> delivery = new LinkedHashMap<>();
        delivery.put(InstanceWire.ADDRESS, task);
        delivery.put(RECEIPT, claimed.get(RECEIPT));
        delivery.put(InstanceWire.TOKEN, claimed.get(InstanceWire.TOKEN));
        delivery.put(InstanceWire.FIELDS, Map.of(TEXT, "zz-return-text", VALUES,
            Map.of(AMOUNT, 9)));
        Map<String, Object> delivered = InstanceWire.answer(InstanceWire.mcp("dispatch_deliver",
            delivery));

        InstanceWire.as(identity, InstanceWire.CONSOLE);
        assertThat(numbers(selector, Map.of(InstanceWire.FIELDS, Map.of(AMOUNT, 9))))
            .as("a value delivered and not accepted selects nothing (D18)").isEmpty();
        assertThat(numbers(selector, Map.of(InstanceWire.FIELDS, Map.of(AMOUNT, 1))))
            .as("the value of the start stays in force").containsExactly(1L);

        ReadWire.on("dispatch_accept", delivered, Map.of());
        assertThat(numbers(selector, Map.of(InstanceWire.FIELDS, Map.of(AMOUNT, 9))))
            .as("accepted, it is in force").containsExactly(1L);
        assertThat(numbers(selector, Map.of(InstanceWire.FIELDS, Map.of(AMOUNT, 1))))
            .as("and the value it replaced is not").isEmpty();
    }

    // -----------------------------------------------------------------------
    // The sorts
    // -----------------------------------------------------------------------

    @Test
    void by_the_address_and_by_creation_the_six_instances_are_walked_two_at_a_time() {
        Sorts planted = sorts();
        List<Long> ascending = List.of(1L, 2L, 3L, 4L, 5L, 6L);
        List<Long> descending = List.of(6L, 5L, 4L, 3L, 2L, 1L);
        for (String sort : List.of("id", "created_at")) {
            walked(planted.selector(), Map.of(SORT, sort), ascending);
            walked(planted.selector(), Map.of(SORT, sort, DIRECTION, DESC), descending);
        }

        Map<String, Object> listed = page(planted.selector(), Map.of());
        assertThat(objects(listed)).extracting(entry -> ReadWire.fields(entry).get("version"))
            .as("three instances of each version, in one listing")
            .containsExactly(1, 1, 1, 2, 2, 2);
        Map<String, Object> third = objects(listed).get(2);
        Map<String, Object> started = planted.third();
        assertThat(third.get(InstanceWire.ADDRESS)).isEqualTo(started.get(InstanceWire.ADDRESS));
        assertThat(ReadWire.fields(third)).as("an entry is the instance as its start answered it")
            .isEqualTo(ReadWire.fields(started));
        assertThat(third.get(InstanceWire.TOKEN)).isEqualTo(started.get(InstanceWire.TOKEN));
        assertThat(third.get(InstanceWire.NEXT)).isEqualTo(started.get(InstanceWire.NEXT));
    }

    @Test
    void by_a_number_and_by_a_date_over_both_versions_the_instances_without_one_come_last() {
        String selector = sorts().selector();
        walked(selector, Map.of(SORT, "fields.amount"), List.of(2L, 4L, 1L, 5L, 3L, 6L));
        walked(selector, Map.of(SORT, "fields.amount", DIRECTION, DESC),
            List.of(5L, 1L, 4L, 2L, 6L, 3L));
        walked(selector, Map.of(SORT, "fields.due"), List.of(2L, 5L, 4L, 1L, 3L, 6L));
        walked(selector, Map.of(SORT, "fields.due", DIRECTION, DESC),
            List.of(1L, 4L, 5L, 2L, 6L, 3L));
    }

    @Test
    void by_a_choice_in_the_order_of_its_values_and_by_a_flag_false_first() {
        String selector = sorts().selector();
        walked(selector, Map.of(SORT, "fields.priority"), List.of(4L, 1L, 2L, 5L, 3L, 6L));
        walked(selector, Map.of(SORT, "fields.priority", DIRECTION, DESC),
            List.of(5L, 2L, 1L, 4L, 6L, 3L));
        walked(selector, Map.of(SORT, "fields.urgent"), List.of(2L, 1L, 4L, 3L, 5L, 6L));
        walked(selector, Map.of(SORT, "fields.urgent", DIRECTION, DESC),
            List.of(4L, 1L, 2L, 6L, 5L, 3L));
    }

    @Test
    void a_name_declared_with_two_types_sorts_nothing_and_filters_by_the_type_a_value_fits() {
        String selector = sorts().selector();
        for (Response refused : List.of(
                InstanceWire.mcp(QUERY, arguments(selector, Map.of(SORT, BY_CODE))),
                rest(selector, Map.of(SORT, BY_CODE)))) {
            String body = refused.asString();
            assertThat(body).as("a sort by a field of a number and a text (D42)")
                .contains("SORT_UNDECLARED");
        }
        assertThat(rest(selector, Map.of(SORT, BY_CODE)).statusCode()).isEqualTo(400);
        assertThat(rest(selector, Map.of(SORT, "fields.note")).jsonPath()
                .getString(InstanceWire.REASON))
            .as("and a sort by a text").isEqualTo("SORT_UNDECLARED");

        assertThat(numbers(selector, Map.of(InstanceWire.FIELDS, Map.of(CODE, "7"))))
            .as("7 fits the number of version 1 and the text of version 2")
            .containsExactly(1L, 4L);
        assertThat(numbers(selector, Map.of(InstanceWire.FIELDS, Map.of(CODE, "abc"))))
            .as("abc fits the text alone").containsExactly(5L);
    }

    // -----------------------------------------------------------------------

    /** The selector of the sorts, and the start's answer of its instance 3. */
    private record Sorts(String selector, Map<String, Object> third) {
    }

    /**
     * Plants the selector of the sorts with its two versions and starts the
     * six instances of the class's table, three on each.
     */
    private Sorts sorts() {
        DefinitionFixture plant = new DefinitionFixture(InstanceWire.TENANT, InstanceWire.SCOPE);
        String name = "query-sorts-" + InstanceWire.suffix();
        long selector = plant.selector(name);
        long first = plant.version(selector, 1, "active", true, false, false);
        declare(plant, first, plant.enumeration(first, LEVEL, LEVELS), NUMBER);
        long second = plant.version(selector, 2, "draft", true, false, false);
        declare(plant, second, inStoreOrder(second), TEXT);

        ReadWire.started(name, start("one", Map.of(AMOUNT, 5, DUE, "2026-03-01", PRIORITY,
            "mid", URGENT, true, CODE, 7)));
        ReadWire.started(name, start("two", Map.of(AMOUNT, 2, DUE, "2026-01-15", PRIORITY, HIGH,
            URGENT, false)));
        Map<String, Object> third = ReadWire.started(name, start("three", Map.of()));
        PlatformFixture.run(
            "UPDATE dispatch.definition_version SET state = 'retired', left_force_at = now() "
                + "WHERE id = " + first,
            "UPDATE dispatch.definition_version SET state = 'active', activated_at = now() "
                + "WHERE id = " + second);
        ReadWire.started(name, start("four", Map.of(AMOUNT, 2, DUE, "2026-02-01", PRIORITY,
            "low", URGENT, true, CODE, "7")));
        ReadWire.started(name, start("five", Map.of(AMOUNT, 9, DUE, "2026-01-15", PRIORITY, HIGH,
            CODE, "abc")));
        ReadWire.started(name, start("six", Map.of()));
        return new Sorts(name, third);
    }

    /** The control fields of a version of the sorts, each in its start contract, optional. */
    private static void declare(DefinitionFixture plant, long version, long levels,
                                String codeType) {
        for (long field : List.of(plant.field(version, AMOUNT, NUMBER, null),
                plant.field(version, DUE, "date", null),
                plant.field(version, PRIORITY, "choice", levels),
                plant.field(version, URGENT, "boolean", null),
                plant.field(version, "note", TEXT, null),
                plant.field(version, CODE, codeType, null))) {
            plant.startField(version, field, false);
        }
    }

    /** The enumeration of version 2, its values stored in the order of their ordinal. */
    private static long inStoreOrder(long version) {
        long enumeration = InstanceWire.single("INSERT INTO dispatch.enumeration (tenant_id, "
                + "scope_id, definition_version_id, name) VALUES (?, ?, ?, ?) RETURNING id",
            InstanceWire.TENANT, InstanceWire.SCOPE, version, LEVEL);
        for (int ordinal = 1; ordinal <= LEVELS.size(); ordinal++) {
            InstanceWire.single("INSERT INTO dispatch.enumeration_value (tenant_id, scope_id, "
                    + "enumeration_id, value, ordinal) VALUES (?, ?, ?, ?, ?) RETURNING id",
                InstanceWire.TENANT, InstanceWire.SCOPE, enumeration, LEVELS.get(ordinal - 1),
                ordinal);
        }
        return enumeration;
    }

    /** The fields of a start: its title and the values given. */
    private static Map<String, Object> start(String title, Map<String, Object> values) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put(TITLE, title);
        if (!values.isEmpty()) {
            fields.put(VALUES, values);
        }
        return fields;
    }

    /** Sets or ends the marked reference of the kind given on an instance. */
    private static void refer(String tool, Map<String, Object> started, String kind) {
        InstanceWire.answer(InstanceWire.mcp(tool, Map.of(InstanceWire.ADDRESS,
            started.get(InstanceWire.ADDRESS), InstanceWire.FIELDS, Map.of(KIND, kind, VALUE,
                MARKED))));
    }

    /**
     * Walks a listing of instances a page of two at a time on both surfaces,
     * each page continued by the cursor the one before handed out, and holds
     * the numbers listed, each once, to the order given.
     */
    private static void walked(String selector, Map<String, Object> sorted, List<Long> expected) {
        for (boolean overRest : List.of(false, true)) {
            List<Long> numbers = new ArrayList<>();
            String cursor = null;
            int pages = 0;
            do {
                Map<String, Object> narrowed = new LinkedHashMap<>(sorted);
                narrowed.put(OBJECT, INSTANCE);
                narrowed.put(PAGE_SIZE, 2);
                if (cursor != null) {
                    narrowed.put(AFTER, cursor);
                }
                Map<String, Object> page = overRest ? restPage(selector, narrowed)
                    : InstanceWire.answer(InstanceWire.mcp(QUERY, arguments(selector, narrowed)));
                assertThat(objects(page)).as("a page of at most two").hasSizeLessThanOrEqualTo(2);
                numbers.addAll(numbersOf(objects(page)));
                Object next = page.get(NEXT_CURSOR);
                cursor = next == null ? null : String.valueOf(next);
                pages++;
            } while (cursor != null && pages <= expected.size());
            assertThat(numbers).as("%s %s, over %s", sorted, expected, overRest ? "REST" : "MCP")
                .doesNotHaveDuplicates()
                .containsExactlyElementsOf(expected);
            assertThat(pages).as("three pages of two").isEqualTo(3);
        }
    }

    /** The numbers a listing of instances answers, on both surfaces alike. */
    private static List<Long> numbers(String selector, Map<String, Object> narrowed) {
        return numbersOf(objects(page(selector, narrowed)));
    }

    /** One page of a listing of instances, held against the REST surface. */
    private static Map<String, Object> page(String selector, Map<String, Object> narrowed) {
        Map<String, Object> listing = new LinkedHashMap<>(narrowed);
        listing.put(OBJECT, INSTANCE);
        Map<String, Object> page = InstanceWire.answer(InstanceWire.mcp(QUERY,
            arguments(selector, listing)));
        assertThat(numbersOf(objects(restPage(selector, listing))))
            .as("both surfaces list the same instances for %s", narrowed)
            .isEqualTo(numbersOf(objects(page)));
        return page;
    }

    private static Map<String, Object> restPage(String selector, Map<String, Object> narrowed) {
        Response overRest = rest(selector, narrowed);
        assertThat(overRest.statusCode()).as("REST %s: %s", narrowed, overRest.asString())
            .isEqualTo(200);
        return InstanceWire.object(overRest, "$");
    }

    private static Map<String, Object> arguments(String selector, Map<String, Object> narrowed) {
        Map<String, Object> arguments = new LinkedHashMap<>();
        arguments.put("scope", InstanceWire.SLUG);
        arguments.put("selector", selector);
        arguments.putAll(narrowed);
        return arguments;
    }

    /** {@code query} on REST: the plain GET on the collection, each control field as {@code fields.<name>}. */
    @SuppressWarnings("unchecked")
    private static Response rest(String selector, Map<String, Object> narrowed) {
        RequestSpecification request = given();
        for (Map.Entry<String, Object> argument : narrowed.entrySet()) {
            if (InstanceWire.FIELDS.equals(argument.getKey())) {
                for (Map.Entry<String, Object> field
                        : ((Map<String, Object>) argument.getValue()).entrySet()) {
                    request = request.queryParam(InstanceWire.FIELDS + "." + field.getKey(),
                        field.getValue());
                }
            } else {
                request = request.queryParam(argument.getKey(), argument.getValue());
            }
        }
        return request.get("/api/" + InstanceWire.SLUG + "/" + selector);
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> objects(Map<String, Object> page) {
        return (List<Map<String, Object>>) page.get(OBJECTS);
    }

    private static List<Long> numbersOf(List<Map<String, Object>> objects) {
        List<Long> numbers = new ArrayList<>();
        for (Map<String, Object> object : objects) {
            numbers.add(((Number) ReadWire.fields(object).get(NUMBER)).longValue());
        }
        return numbers;
    }
}
