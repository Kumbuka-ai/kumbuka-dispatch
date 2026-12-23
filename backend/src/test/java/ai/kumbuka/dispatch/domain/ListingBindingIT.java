/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.surface.InstanceWire;
import ai.kumbuka.dispatch.surface.ProbeCatalogue;
import ai.kumbuka.dispatch.surface.ReadWire;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.test.security.TestIdentityAssociation;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * A listing of instances works with the declarations the read filter was
 * asked about in that call and with no other (REA-0027 D26, D14): a version
 * put in force between the question and the statements, which declares a
 * name of the call anew, and a value written under that declaration decide
 * neither the membership nor the order of the answer, and stand in no {@code
 * next_cursor}.
 *
 * <p>The window between the question and the statements is made certain by
 * {@link ReplacedReadFilter#during}: while it is asked whether the caller may
 * list by a field, the double runs the action of the case in a thread and in
 * transactions of its own, and answers once the action has ended, so what the
 * action wrote is committed before the first statement of the listing runs.
 * The action plants a version 2 of the selector, takes version 1 out of force
 * and puts version 2 in force by SQL, as an activation leaves the marks
 * (REA-0026 D27), and starts an instance on it by a call.
 *
 * <ul>
 *   <li><b>P1</b> A sort by a field version 2 declares anew with the same
 *       type, and an instance started on it with a value that would lead the
 *       list: the instance stands among the instances without a value, no
 *       instance twice, and the cursor of a page that ends with it carries no
 *       value.</li>
 *   <li><b>P2</b> A filter by a field of one value, by a value only the
 *       instance under the new declaration holds: it is not listed.</li>
 *   <li><b>P3</b> The same for a field marked many, by a member of its
 *       list.</li>
 *   <li><b>P4</b> A field admitted under {@code fields} and a sort by a name
 *       no version declared when the call began, which the action declares:
 *       {@code SORT_UNDECLARED}, as the one reading of the declarations
 *       decides it.</li>
 *   <li><b>P5</b> Each case asked without the action first, which answers as
 *       before the binding, and once more after it, which asks the filter
 *       with both declarations and takes the value under the new one.</li>
 * </ul>
 *
 * <p>Each case on both surfaces, each surface on a selector of its own. Runs
 * against a real PostgreSQL under the runtime role; every expectation is
 * written here: the instances are named by the numbers their starts drew.
 *
 * <p>RED STATE, observed 2026-12-23 in the checks of the commit that added
 * these probes ahead of the binding, on MCP, the first surface of each case:
 * P1 listed the new instance first, so its page of four ended on the
 * instance of the amount 1 and the cursor carried the value {@code 1} where
 * no value was expected; P2 and P3 listed the new instance. P4 and P5 held,
 * as there is one reading of the declarations.
 */
@QuarkusTest
@TestProfile(ReadFilterSeamProfile.class)
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class ListingBindingIT {

    private static final String QUERY = "dispatch_query";
    private static final String OBJECT = "object";
    private static final String INSTANCE = "instance";
    private static final String SORT = "sort";
    private static final String DIRECTION = "direction";
    private static final String PAGE_SIZE = "page_size";
    private static final String AFTER = "after";
    private static final String NEXT_CURSOR = "next_cursor";
    private static final String TITLE = "title";
    private static final String VALUES = "values";
    private static final String AMOUNT = "amount";
    private static final String TAGS = "tags";
    private static final String OWNER = "owner";
    private static final String NUMBER = "number";
    private static final String TEXT = "text";
    private static final String BY_AMOUNT = "fields.amount";

    /** The amount of the instance under the new declaration, above every other. */
    private static final int LEADING = 7_654_321;
    /** The member of the list of the instance under the new declaration, and of no other. */
    private static final String ONLY_NEW = "zz-only-under-version-2";

    private enum Over { MCP, REST }

    @Inject TestIdentityAssociation identity;
    @Inject ReplacedReadFilter filter;
    @Inject ReplacedCallerFactsSource source;

    @BeforeEach
    void stage() {
        ReadWire.stage();
        filter.reset();
        source.reset();
        InstanceWire.as(identity, InstanceWire.CONSOLE);
    }

    // -----------------------------------------------------------------------
    // P1
    // -----------------------------------------------------------------------

    @Test
    void a_sort_takes_a_value_under_a_declaration_not_asked_as_no_value() {
        for (Over over : Over.values()) {
            Planted planted = plant("bind-sort-" + over.name().toLowerCase());
            Map<String, Object> sorted = Map.of(SORT, BY_AMOUNT, DIRECTION, "desc");

            assertThat(numbers(page(over, planted.selector(), sorted, 10)))
                .as("%s, without the action: by the amount descending, then the instance "
                    + "without one", over)
                .containsExactly(planted.three(), planted.two(), planted.one(),
                    planted.without());

            AtomicLong started = new AtomicLong();
            filter.during(() -> started.set(newVersion(planted, List.of(
                new Declared(AMOUNT, NUMBER, false)), Map.of(AMOUNT, LEADING))));
            Map<String, Object> first = page(over, planted.selector(), sorted, 4);
            Object cursor = first.get(NEXT_CURSOR);
            List<Long> listed = new ArrayList<>(numbers(first));
            assertThat(cursor).as("%s: a page of four of five hands out a cursor", over)
                .isNotNull();
            assertThat(lastField(String.valueOf(cursor)))
                .as("RED STATE, observed before the binding: the new instance leads the page, "
                    + "which ends on the instance of the amount 1, and the cursor carries its "
                    + "value. %s: the page ends with the new instance among those without a "
                    + "value, and the cursor carries no value", over)
                .isEmpty();
            filter.reset();
            listed.addAll(numbers(page(over, planted.selector(), sortedAfter(sorted, cursor), 4)));
            assertThat(listed)
                .as("RED STATE, expected before the binding: the new instance leads the list. "
                    + "%s: the new instance among those without a value, before the older one "
                    + "by its number, and no instance twice", over)
                .containsExactly(planted.three(), planted.two(), planted.one(), started.get(),
                    planted.without());

            filter.reset();
            assertThat(numbers(page(over, planted.selector(), sorted, 10)))
                .as("%s, after the action: asked with the new declaration, its value leads", over)
                .containsExactly(started.get(), planted.three(), planted.two(), planted.one(),
                    planted.without());
            assertThat(filter.listings())
                .extracting(ReplacedReadFilter.Listing::field, ReplacedReadFilter.Listing::types)
                .as("%s: one question with both declarations", over)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(AMOUNT,
                    List.of(NUMBER, NUMBER)));
        }
    }

    // -----------------------------------------------------------------------
    // P2, P3
    // -----------------------------------------------------------------------

    @Test
    void a_filter_by_a_value_takes_no_value_under_a_declaration_not_asked() {
        for (Over over : Over.values()) {
            Planted planted = plant("bind-value-" + over.name().toLowerCase());
            Map<String, Object> narrowed = Map.of(InstanceWire.FIELDS, Map.of(AMOUNT, LEADING));
            filterTakesNoValueUnderANewDeclaration(over, planted, narrowed,
                new Declared(AMOUNT, NUMBER, false), Map.of(AMOUNT, LEADING));
        }
    }

    @Test
    void a_filter_by_a_member_takes_no_list_under_a_declaration_not_asked() {
        for (Over over : Over.values()) {
            Planted planted = plant("bind-member-" + over.name().toLowerCase());
            Map<String, Object> narrowed = Map.of(InstanceWire.FIELDS, Map.of(TAGS, ONLY_NEW));
            filterTakesNoValueUnderANewDeclaration(over, planted, narrowed,
                new Declared(TAGS, TEXT, true), Map.of(TAGS, List.of(ONLY_NEW)));
        }
    }

    private void filterTakesNoValueUnderANewDeclaration(Over over, Planted planted,
                                                        Map<String, Object> narrowed,
                                                        Declared declared,
                                                        Map<String, Object> values) {
        assertThat(numbers(page(over, planted.selector(), narrowed, 10)))
            .as("%s, without the action: no instance holds the value", over).isEmpty();

        AtomicLong started = new AtomicLong();
        filter.during(() -> started.set(newVersion(planted, List.of(declared), values)));
        assertThat(numbers(page(over, planted.selector(), narrowed, 10)))
            .as("RED STATE, expected before the binding: the new instance is listed. %s: the "
                + "value under the declaration not asked lists no instance", over)
            .isEmpty();
        assertThat(started.get()).as("%s: the action started its instance", over)
            .isPositive();

        filter.reset();
        assertThat(numbers(page(over, planted.selector(), narrowed, 10)))
            .as("%s, after the action: asked with the new declaration, its value is found", over)
            .containsExactly(started.get());
        assertThat(filter.listings())
            .extracting(ReplacedReadFilter.Listing::field, ReplacedReadFilter.Listing::types)
            .as("%s: one question with both declarations", over)
            .containsExactly(org.assertj.core.groups.Tuple.tuple(declared.name(),
                List.of(declared.type(), declared.type())));
    }

    // -----------------------------------------------------------------------
    // P4
    // -----------------------------------------------------------------------

    @Test
    void a_sort_by_a_name_declared_after_the_question_stays_undeclared() {
        for (Over over : Over.values()) {
            Planted planted = plant("bind-undeclared-" + over.name().toLowerCase());
            Map<String, Object> call = Map.of(InstanceWire.FIELDS, Map.of(AMOUNT, 1),
                SORT, "fields." + OWNER);

            assertThat(reason(over, planted.selector(), call))
                .as("%s, without the action: the name is undeclared", over)
                .isEqualTo("SORT_UNDECLARED");

            AtomicLong started = new AtomicLong();
            filter.during(() -> started.set(newVersion(planted, List.of(
                new Declared(AMOUNT, NUMBER, false), new Declared(OWNER, NUMBER, false)),
                Map.of(AMOUNT, 1, OWNER, 5))));
            assertThat(reason(over, planted.selector(), call))
                .as("%s: the sort is held against the declarations the question was asked "
                    + "with, in which the name is undeclared", over)
                .isEqualTo("SORT_UNDECLARED");
            assertThat(started.get()).as("%s: the action ran", over).isPositive();

            filter.reset();
            assertThat(numbers(page(over, planted.selector(), call, 10)))
                .as("%s, after the action: the name is declared, the instance with a value of "
                    + "it first", over)
                .containsExactly(started.get(), planted.one());
            assertThat(filter.listings()).extracting(ReplacedReadFilter.Listing::field)
                .as("%s: both names asked", over).containsExactly(AMOUNT, OWNER);
        }
    }

    // -----------------------------------------------------------------------

    /** A declaration of version 2: its name, its type, and whether it is marked many. */
    private record Declared(String name, String type, boolean many) {
    }

    /**
     * A planted selector and its version 1, and the numbers of its four
     * instances: one without an amount, then the amounts 1, 2 and 3.
     */
    private record Planted(String selector, long selectorId, long version, long without,
                           long one, long two, long three) {
    }

    /**
     * A selector whose version 1 in force declares the number {@code amount}
     * and the list of texts {@code tags}, each optional in its start
     * contract; four instances started on it, the first without an amount.
     */
    private static Planted plant(String prefix) {
        DefinitionFixture plant = new DefinitionFixture(InstanceWire.TENANT, InstanceWire.SCOPE);
        String name = prefix + "-" + InstanceWire.suffix();
        long selector = plant.selector(name);
        long version = plant.version(selector, 1, "active", true, false, false);
        plant.startField(version, plant.field(version, AMOUNT, NUMBER, null), false);
        plant.startField(version, plant.field(version, TAGS, TEXT, null, true), false);
        long without = started(name, Map.of());
        return new Planted(name, selector, version, without, started(name, Map.of(AMOUNT, 1)),
            started(name, Map.of(AMOUNT, 2)), started(name, Map.of(AMOUNT, 3)));
    }

    /**
     * The action: a version 2 of the selector declaring the fields given,
     * each optional in its start contract, put in force in place of version
     * 1, and an instance started on it with the values given; answers its
     * number.
     */
    private static long newVersion(Planted planted, List<Declared> declared,
                                   Map<String, Object> values) {
        DefinitionFixture plant = new DefinitionFixture(InstanceWire.TENANT, InstanceWire.SCOPE);
        long version = plant.version(planted.selectorId(), 2, "draft", false, false, false);
        for (Declared field : declared) {
            plant.startField(version, plant.field(version, field.name(), field.type(), null,
                field.many()), false);
        }
        inForceInstead(planted.version(), version);
        return started(planted.selector(), values);
    }

    /**
     * Takes one version out of force and puts another in force, in one
     * transaction, as an activation leaves the marks and the state.
     */
    private static void inForceInstead(long leaving, long entering) {
        try (Connection c = InstanceFixture.admin()) {
            c.setAutoCommit(false);
            try (PreparedStatement out = c.prepareStatement("UPDATE dispatch.definition_version "
                     + "SET activated_at = coalesce(activated_at, now()), left_force_at = now(), "
                     + "state = 'retired' WHERE id = ?");
                 PreparedStatement in = c.prepareStatement("UPDATE dispatch.definition_version "
                     + "SET activated_at = now(), left_force_at = NULL, state = 'active' "
                     + "WHERE id = ?")) {
                out.setLong(1, leaving);
                out.executeUpdate();
                in.setLong(1, entering);
                in.executeUpdate();
            }
            c.commit();
        } catch (SQLException e) {
            throw new IllegalStateException("the version could not be put in force", e);
        }
    }

    private static long started(String selector, Map<String, Object> values) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put(TITLE, "an instance");
        if (!values.isEmpty()) {
            fields.put(VALUES, values);
        }
        return InstanceWire.number(String.valueOf(ReadWire.started(selector, fields)
            .get(InstanceWire.ADDRESS)));
    }

    /** One page of {@code query} of the instances of a selector, answered, on the surface given. */
    private static Map<String, Object> page(Over over, String selector,
                                            Map<String, Object> narrowed, int pageSize) {
        Map<String, Object> arguments = new LinkedHashMap<>(narrowed);
        arguments.put(PAGE_SIZE, pageSize);
        if (over == Over.MCP) {
            return InstanceWire.answer(InstanceWire.mcp(QUERY, mcpArguments(selector, arguments)));
        }
        Response answer = rest(selector, arguments);
        assertThat(answer.statusCode()).as("REST: %s", answer.asString()).isEqualTo(200);
        return InstanceWire.object(answer, "$");
    }

    /** The reason of the refusal of {@code query} on the surface given. */
    private static @Nullable String reason(Over over, String selector,
                                           Map<String, Object> narrowed) {
        ProbeCatalogue.Seen seen = over == Over.MCP
            ? ProbeCatalogue.seenOnMcp(QUERY, InstanceWire.mcp(QUERY,
                mcpArguments(selector, narrowed)))
            : ProbeCatalogue.seenOnRest("query", rest(selector, narrowed));
        assertThat(seen.refused()).as("%s: refused: %s", over, seen.body()).isTrue();
        return seen.reason();
    }

    private static Map<String, Object> sortedAfter(Map<String, Object> sorted, Object cursor) {
        Map<String, Object> continued = new LinkedHashMap<>(sorted);
        continued.put(AFTER, cursor);
        return continued;
    }

    /**
     * The last of the fields a cursor carries, separated by {@code |} below
     * its base64url: the value the last instance was listed with, empty for
     * one listed without a value (D41).
     */
    private static String lastField(String cursor) {
        String plain = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
        return plain.substring(plain.lastIndexOf('|') + 1);
    }

    private static Map<String, Object> mcpArguments(String selector, Map<String, Object> narrowed) {
        Map<String, Object> arguments = new LinkedHashMap<>();
        arguments.put("scope", InstanceWire.SLUG);
        arguments.put("selector", selector);
        arguments.put(OBJECT, INSTANCE);
        arguments.putAll(narrowed);
        return arguments;
    }

    /** {@code query} of instances on REST: the plain GET, each control field as {@code fields.<name>}. */
    @SuppressWarnings("unchecked")
    private static Response rest(String selector, Map<String, Object> narrowed) {
        RequestSpecification request = given().queryParam(OBJECT, INSTANCE);
        for (Map.Entry<String, Object> argument : narrowed.entrySet()) {
            if (InstanceWire.FIELDS.equals(argument.getKey())) {
                for (Map.Entry<String, Object> field
                        : ((Map<String, Object>) argument.getValue()).entrySet()) {
                    request = request.queryParam(InstanceWire.FIELDS + "." + field.getKey(),
                        String.valueOf(field.getValue()));
                }
            } else {
                request = request.queryParam(argument.getKey(), argument.getValue());
            }
        }
        return request.get("/api/" + InstanceWire.SLUG + "/" + selector);
    }

    @SuppressWarnings("unchecked")
    private static List<Long> numbers(Map<String, Object> page) {
        List<Long> numbers = new ArrayList<>();
        for (Map<String, Object> object : (List<Map<String, Object>>) page.get("objects")) {
            numbers.add(((Number) ReadWire.fields(object).get(NUMBER)).longValue());
        }
        return numbers;
    }
}
