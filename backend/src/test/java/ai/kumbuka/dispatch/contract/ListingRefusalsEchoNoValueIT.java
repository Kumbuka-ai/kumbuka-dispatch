/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.contract;

import ai.kumbuka.dispatch.platform.PlatformFixture;
import ai.kumbuka.dispatch.surface.InstanceWire;
import ai.kumbuka.dispatch.surface.ListWire;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestIdentityAssociation;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The refusals of {@code query} carry no value the caller sent, on REST and
 * on MCP (DEC-0042, DEC-0043 R18, R19; D40, D41, D42; ADR-0049; C7.8).
 *
 * <p>Each case sends a value marked {@code zz...7319} where the case has a
 * value of its own, and the refusal is searched for it: {@code data.offenders}
 * must name the declared argument by its path -- {@code page_size}, {@code
 * after}, {@code sort}, {@code direction}, a filter by its name with the
 * value's position where it is one of several, {@code fields.<name>} for a
 * value of a control field -- and nothing else; a name under {@code fields}
 * that no version declares is named nowhere, and {@code data.accepts} lists
 * the declared fields by their paths. The cases are those of the order's
 * point 2 of {@code query}: a page size outside the page, a cursor this
 * service did not hand out and one of another listing, a sort the listing does
 * not take, a filter of the other object, a reference without its kind and a
 * kind without its reference, a control field no version declares and a value
 * the field cannot take. A field marked many adds two (REA-0026 D31, D32): a
 * list, an object or a null as its filter value names {@code fields.<name>},
 * and a sort by it names {@code sort} and {@code fields.<name>}; the selector
 * of those is planted by {@link ListWire#plant}.
 *
 * <p>Every expectation is written here from the order and the contract: the
 * codes, the paths, the declared fields of the planted version. The selector
 * is planted by {@link InstanceWire#plant}, whose version declares the
 * control fields {@code amount}, {@code urgent}, {@code due}, {@code summary},
 * {@code priority} and {@code internal}.
 *
 * <p>RED STATE, observed 2026-10-16 against the tree in which the edge maps a
 * kernel refusal with the kernel's {@code offenders} and the kernel still
 * named the values: page size, cursor and filter turned this red on both
 * surfaces, each carrying the value sent in {@code data.offenders}.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class ListingRefusalsEchoNoValueIT {

    private static final String PAGE_SIZE = "73190731";
    private static final String CURSOR = "zzcursor7319";
    private static final String SORT = "zzsort7319";
    private static final String DIRECTION = "zzdirection7319";
    private static final String STATE = "zzstate7319";
    private static final String BRACKET = "zzbracket7319";
    private static final String REFERENCE = "zzreference7319";
    private static final String FIELD = "zzfield7319";
    private static final String VALUE = "zzvalue7319";
    private static final String TAG = "zztag7319";
    private static final String APPARATUS = "zzapparatus7319";

    private static final String OBJECT = "object";
    private static final String INSTANCE = "instance";
    private static final String TASK = "task";
    private static final String FIELDS = "fields";
    private static final String AFTER = "after";
    private static final String SORT_ARGUMENT = "sort";
    private static final String PAGE_SIZE_ARGUMENT = "page_size";
    private static final String STATE_ARGUMENT = "state";
    private static final String DIRECTION_ARGUMENT = "direction";
    private static final String REFERENCE_ARGUMENT = "reference";
    private static final String AMOUNT = "fields.amount";
    private static final String SUMMARY = "fields.summary";
    private static final String MANY_TEXT = "many_text";
    private static final String QUERY = "dispatch_query";
    private static final String INVALID = "ARGUMENT_INVALID";
    private static final String SORT_UNDECLARED = "SORT_UNDECLARED";
    private static final String PAGE_SIZE_REJECTED = "PAGE_SIZE_REJECTED";
    private static final String CURSOR_FOREIGN = "CURSOR_FOREIGN";

    /** The control fields the planted version declares, by their paths. */
    private static final List<String> DECLARED = List.of(AMOUNT, "fields.urgent",
        "fields.due", SUMMARY, "fields.priority", "fields.internal");

    @Inject TestIdentityAssociation identity;

    private String selector;

    @BeforeEach
    void stage() {
        PlatformFixture.grantDirectoryAccess();
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        selector = InstanceWire.plant("listing-refusals").selector();
        InstanceWire.started(selector);
        InstanceWire.started(selector);
    }

    // -----------------------------------------------------------------------
    // The page
    // -----------------------------------------------------------------------

    @Test
    void a_page_size_outside_the_page_names_page_size_and_not_the_value() {
        for (Refused refused : both(Map.of(PAGE_SIZE_ARGUMENT, Long.valueOf(PAGE_SIZE)))) {
            refused.is(PAGE_SIZE_REJECTED, List.of(PAGE_SIZE_ARGUMENT), PAGE_SIZE);
        }
        for (Object outside : List.of(0, 201, 1.5)) {
            for (Refused refused : both(Map.of(PAGE_SIZE_ARGUMENT, outside))) {
                refused.is(PAGE_SIZE_REJECTED, List.of(PAGE_SIZE_ARGUMENT), null);
            }
        }
    }

    @Test
    void a_cursor_this_service_did_not_hand_out_names_after_and_not_the_value() {
        for (Refused refused : both(Map.of(AFTER, CURSOR))) {
            refused.is("CURSOR_MALFORMED", List.of(AFTER), CURSOR);
        }
    }

    @Test
    void a_cursor_of_another_object_filter_sort_or_direction_is_foreign_and_not_repeated() {
        Map<String, Object> first = new LinkedHashMap<>(Map.of(OBJECT, INSTANCE,
            PAGE_SIZE_ARGUMENT, 1));
        Object cursor = InstanceWire.answer(InstanceWire.mcp(QUERY, arguments(first)))
            .get("next_cursor");
        assertThat(cursor).as("the first of two instances hands out a cursor").isNotNull();
        String handedOut = String.valueOf(cursor);

        List<Map<String, Object>> others = List.of(
            Map.of(OBJECT, TASK, PAGE_SIZE_ARGUMENT, 1, AFTER, handedOut),
            Map.of(OBJECT, INSTANCE, PAGE_SIZE_ARGUMENT, 1, STATE_ARGUMENT, "running", AFTER,
                handedOut),
            Map.of(OBJECT, INSTANCE, PAGE_SIZE_ARGUMENT, 1, DIRECTION_ARGUMENT, "desc", AFTER,
                handedOut),
            Map.of(OBJECT, INSTANCE, PAGE_SIZE_ARGUMENT, 1, SORT_ARGUMENT, "created_at", AFTER,
                handedOut));
        for (Map<String, Object> other : others) {
            for (Refused refused : both(other)) {
                refused.is(CURSOR_FOREIGN, List.of(AFTER), handedOut);
            }
        }
    }

    @Test
    void an_undeclared_sort_or_direction_names_the_argument_and_not_the_value() {
        for (Refused refused : both(Map.of(SORT_ARGUMENT, SORT))) {
            refused.is(SORT_UNDECLARED, List.of(SORT_ARGUMENT), SORT);
        }
        for (Refused refused : both(Map.of(DIRECTION_ARGUMENT, DIRECTION))) {
            refused.is(INVALID, List.of(DIRECTION_ARGUMENT), DIRECTION);
        }
    }

    @Test
    void a_sort_by_a_text_field_an_undeclared_field_or_a_field_of_tasks_is_undeclared() {
        for (Refused refused : both(Map.of(OBJECT, INSTANCE, SORT_ARGUMENT, SUMMARY))) {
            refused.is(SORT_UNDECLARED, List.of(SORT_ARGUMENT), SUMMARY);
        }
        for (Refused refused : both(Map.of(OBJECT, INSTANCE, SORT_ARGUMENT,
                "fields." + FIELD))) {
            refused.is(SORT_UNDECLARED, List.of(SORT_ARGUMENT), FIELD);
        }
        for (Refused refused : both(Map.of(OBJECT, TASK, SORT_ARGUMENT, AMOUNT))) {
            refused.is(SORT_UNDECLARED, List.of(SORT_ARGUMENT), AMOUNT);
        }
    }

    // -----------------------------------------------------------------------
    // The filters
    // -----------------------------------------------------------------------

    @Test
    void a_filter_value_the_field_cannot_take_names_the_filter_and_not_the_value() {
        for (Refused refused : both(Map.of(STATE_ARGUMENT, STATE))) {
            refused.is(INVALID, List.of(STATE_ARGUMENT), STATE);
        }
        for (Refused refused : both(Map.of(STATE_ARGUMENT, "open," + STATE))) {
            refused.is(INVALID, List.of("state[1]"), STATE);
        }
        for (Refused refused : both(Map.of("bracket", "1," + BRACKET))) {
            refused.is(INVALID, List.of("bracket[1]"), BRACKET);
        }
    }

    @Test
    void a_filter_of_the_other_object_names_the_filter_and_not_the_value() {
        for (Refused refused : both(Map.of(OBJECT, TASK, REFERENCE_ARGUMENT, REFERENCE))) {
            refused.is(INVALID, List.of(REFERENCE_ARGUMENT), REFERENCE);
        }
        for (Refused refused : both(Map.of(FIELDS, Map.of("amount", VALUE)))) {
            refused.is(INVALID, List.of(FIELDS), VALUE);
        }
        for (Refused refused : both(Map.of(OBJECT, INSTANCE, "apparatus", APPARATUS))) {
            refused.is(INVALID, List.of("apparatus"), APPARATUS);
        }
        for (Refused refused : both(Map.of(OBJECT, INSTANCE, "tag", TAG))) {
            refused.is(INVALID, List.of("tag"), TAG);
        }
    }

    @Test
    void a_reference_without_its_kind_and_a_kind_without_its_reference_name_the_one_sent() {
        for (Refused refused : both(Map.of(OBJECT, INSTANCE, REFERENCE_ARGUMENT, REFERENCE))) {
            refused.is(INVALID, List.of(REFERENCE_ARGUMENT), REFERENCE);
        }
        for (Refused refused : both(Map.of(OBJECT, INSTANCE, "reference_kind", "item"))) {
            refused.is(INVALID, List.of("reference_kind"), null);
        }
    }

    @Test
    void a_control_field_no_version_declares_is_unknown_and_named_by_the_declared_ones() {
        for (Refused refused : both(Map.of(OBJECT, INSTANCE, FIELDS, Map.of(FIELD, "1")))) {
            refused.isUnknown(FIELD);
        }
    }

    @Test
    void a_value_a_control_field_cannot_take_names_the_field_by_its_path_and_not_the_value() {
        for (Refused refused : both(Map.of(OBJECT, INSTANCE, FIELDS, Map.of("amount", VALUE)))) {
            refused.is(INVALID, List.of(AMOUNT), VALUE);
        }
        for (Refused refused : both(Map.of(OBJECT, INSTANCE, FIELDS,
                Map.of("priority", VALUE)))) {
            refused.is(INVALID, List.of("fields.priority"), VALUE);
        }
        for (Refused refused : both(Map.of(OBJECT, INSTANCE, FIELDS, Map.of("due", VALUE)))) {
            refused.is(INVALID, List.of("fields.due"), VALUE);
        }
    }

    // -----------------------------------------------------------------------
    // Fields marked many (REA-0026 D31, D32)
    // -----------------------------------------------------------------------

    /**
     * A list, an object and a null as the value of a field marked many name
     * the field by its path and no value; a list or an object under a field of
     * one value names {@code fields}, as the form always did. JSON carries them
     * on the assistant surface alone.
     *
     * <p>RED STATE, observed 2026-12-12 in the checks of the commit that added
     * this case ahead of the change: the list under {@code many_text} named
     * {@code fields} alone.
     */
    @Test
    void a_list_an_object_or_a_null_under_a_list_field_names_the_field_and_not_the_value() {
        String lists = ListWire.plant("listing-refusals-lists").selector();
        Map<String, Object> nulled = new HashMap<>();
        nulled.put(MANY_TEXT, null);
        overMcp(lists, Map.of(OBJECT, INSTANCE, FIELDS, Map.of(MANY_TEXT, List.of(VALUE))))
            .is(INVALID, List.of(FIELDS + "." + MANY_TEXT), VALUE);
        overMcp(lists, Map.of(OBJECT, INSTANCE, FIELDS, Map.of(MANY_TEXT, Map.of("of", VALUE))))
            .is(INVALID, List.of(FIELDS + "." + MANY_TEXT), VALUE);
        overMcp(lists, Map.of(OBJECT, INSTANCE, FIELDS, nulled))
            .is(INVALID, List.of(FIELDS + "." + MANY_TEXT), null);
        overMcp(lists, Map.of(OBJECT, INSTANCE, FIELDS, Map.of("one_text", List.of(VALUE))))
            .is(INVALID, List.of(FIELDS), VALUE);
    }

    /**
     * A sort by a field marked many of each sortable type names {@code sort}
     * and the field by its path, under a message of its own, and no value.
     *
     * <p>RED STATE, observed 2026-12-12 in the checks of the commit that added
     * this case ahead of the change: the sort by {@code many_number} was
     * answered, over a projection in which a list has no value.
     */
    @Test
    void a_sort_by_a_list_field_of_each_sortable_type_names_sort_and_the_field() {
        String lists = ListWire.plant("listing-refusals-sorts").selector();
        for (String type : List.of("number", "date", "choice", "boolean")) {
            String field = FIELDS + ".many_" + type;
            for (Refused refused : both(lists, Map.of(OBJECT, INSTANCE, SORT_ARGUMENT, field))) {
                refused.is(SORT_UNDECLARED, List.of(SORT_ARGUMENT, field), null);
                assertThat(String.valueOf(refused.envelope().get("message")))
                    .as("%s names the list in a message of its own", refused.surface())
                    .contains("a list has no value to sort by");
            }
        }
        Map<String, Object> single = Map.of(OBJECT, INSTANCE, SORT_ARGUMENT,
            FIELDS + ".one_number");
        assertThat(InstanceWire.answer(InstanceWire.mcp(QUERY, arguments(lists, single))))
            .as("RED STATE, observed: the single number of the same version sorts")
            .containsKey("objects");
        assertThat(rest(lists, single).statusCode()).as("and on REST").isEqualTo(200);
    }

    // -----------------------------------------------------------------------

    /** One refusal as a surface answered it: its status where it has one, and the envelope. */
    private record Refused(String surface, @Nullable Integer status, String body,
                           Map<String, Object> envelope) {

        void is(String reason, List<String> offenders, @Nullable String sent) {
            reason(reason);
            assertThat(InstanceWire.data(envelope).get("offenders"))
                .as("%s names the declared argument (DEC-0042)", surface)
                .isEqualTo(offenders);
            if (sent != null) {
                assertThat(body)
                    .as("%s carries no value the caller sent (DEC-0043 R18)", surface)
                    .doesNotContain(sent);
            }
        }

        @SuppressWarnings("unchecked")
        void isUnknown(String sent) {
            reason("ARGUMENT_UNKNOWN");
            assertThat((List<String>) InstanceWire.data(envelope).get("accepts"))
                .as("%s lists the control fields the versions declare (C7.8)", surface)
                .containsExactlyInAnyOrderElementsOf(DECLARED);
            assertThat(body).as("%s carries no name the caller sent (DEC-0043 R19)", surface)
                .doesNotContain(sent);
        }

        private void reason(String reason) {
            assertThat(envelope.get(InstanceWire.REASON)).as("%s: %s", surface, body)
                .isEqualTo(reason);
            if (status != null) {
                assertThat(status).as("%s status", surface).isEqualTo(400);
            }
        }
    }

    /** The same listing refused on both surfaces. */
    private List<Refused> both(Map<String, Object> narrowed) {
        return both(selector, narrowed);
    }

    /** The same listing of the selector given refused on both surfaces. */
    private static List<Refused> both(String listed, Map<String, Object> narrowed) {
        Response overRest = rest(listed, narrowed);
        return List.of(overMcp(listed, narrowed), new Refused("REST", overRest.statusCode(),
            overRest.asString(), InstanceWire.object(overRest, "$")));
    }

    /** A listing of the selector given refused on the assistant surface, which alone carries it. */
    private static Refused overMcp(String listed, Map<String, Object> narrowed) {
        Response overMcp = InstanceWire.mcp(QUERY, arguments(listed, narrowed));
        return new Refused("MCP", null, overMcp.asString(), InstanceWire.refusal(overMcp));
    }

    /** The arguments of {@code dispatch_query} on the planted selector. */
    private Map<String, Object> arguments(Map<String, Object> narrowed) {
        return arguments(selector, narrowed);
    }

    /** The arguments of {@code dispatch_query} on the selector given. */
    private static Map<String, Object> arguments(String listed, Map<String, Object> narrowed) {
        Map<String, Object> arguments = new LinkedHashMap<>();
        arguments.put("scope", InstanceWire.SLUG);
        arguments.put("selector", listed);
        arguments.putAll(narrowed);
        return arguments;
    }

    /** {@code query} on REST: the plain GET on the collection, each control field as {@code fields.<name>}. */
    @SuppressWarnings("unchecked")
    private static Response rest(String listed, Map<String, Object> narrowed) {
        RequestSpecification request = given();
        for (Map.Entry<String, Object> argument : narrowed.entrySet()) {
            if (FIELDS.equals(argument.getKey())) {
                for (Map.Entry<String, Object> field
                        : ((Map<String, Object>) argument.getValue()).entrySet()) {
                    request = request.queryParam(FIELDS + "." + field.getKey(), field.getValue());
                }
            } else {
                request = request.queryParam(argument.getKey(), argument.getValue());
            }
        }
        return request.get("/api/" + InstanceWire.SLUG + "/" + listed);
    }
}
