/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.adapter.payload;

import ai.kumbuka.dispatch.contract.TargetSurface;
import ai.kumbuka.dispatch.domain.DispatchException;
import ai.kumbuka.dispatch.domain.PageRequest;
import ai.kumbuka.dispatch.domain.SortKey;
import ai.kumbuka.dispatch.platform.PlatformFixture;
import ai.kumbuka.dispatch.surface.ArgumentPath;
import ai.kumbuka.dispatch.surface.InstanceWire;
import ai.kumbuka.dispatch.surface.ProcessVerb;
import ai.kumbuka.dispatch.surface.Refusal;
import ai.kumbuka.dispatch.surface.RefusalCode;
import ai.kumbuka.dispatch.surface.Surface;
import ai.kumbuka.dispatch.surface.TaskWire;
import ai.kumbuka.dispatch.surface.VerbName;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestIdentityAssociation;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

/**
 * How the arguments of a call are read, and how each refused one is named in
 * {@code offenders}, by its declared path and never by its value (DEC-0043
 * R17 to R19, ADR-0049).
 *
 * <p><strong>A whole number.</strong> The argument is {@code page_size}, the
 * whole number of a page of {@code query} and {@code read_trace}. The
 * assistant surface hands in what its JSON parser made of the caller's value:
 * a JSON integer becomes a whole number of the parser's, an {@code Integer}
 * or a {@code Long}, and one past a {@code long} a {@code BigInteger}; a
 * fraction, a text, a flag stay what they are. A page size is a whole number
 * from 1 to 200 (ADR-0049), and every other value, a fraction and a text among
 * them, and one out of its bounds alike, is refused as {@code
 * PAGE_SIZE_REJECTED} naming the argument and not its value. The REST surface
 * carries every argument of a listing in the query, as text, and hands the
 * digits of one in as the whole number they write; the kernel holds the
 * bounds a second time under the form check.
 *
 * <p><strong>A name.</strong> An argument the call does not declare is
 * answered with the arguments it does, under {@code data.accepts}, and the
 * name sent comes back nowhere. The lists of what {@code query} and {@code
 * update} accept are written here from D40 to D42 and D15.
 *
 * <p><strong>{@code null}.</strong> JSON {@code null} is an argument not sent,
 * at every name and every depth (DEC-0043 R17, C7.4).
 *
 * <p>The texts a call answers with come from the message bundles, which the
 * running application builds, so this runs with it; the form check is called
 * as both adapters call it, and the two cases that only a surface can show --
 * the digits of a query, and a call the service does not carry -- are made on
 * the wire.
 *
 * <p>Two methods of the former class are rebuilt to the rule the new kernel
 * keeps: {@code a_whole_number_is_taken_whatever_its_shape} took a whole
 * number written as a fraction or a text; the page size takes a JSON integer
 * alone now, and a value of another shape is refused as a page size
 * ({@link #a_whole_number_is_taken_as_the_parser_hands_in_a_json_integer},
 * {@link #a_value_that_is_no_whole_number_is_refused_as_a_page_size}).
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class CallPayloadIT {

    private static final String SCOPE = "probe-scope";
    private static final String SELECTOR = "sprint";
    private static final String PAGE_SIZE = "page_size";
    private static final String OFFENDERS = "offenders";
    private static final String ACCEPTS = "accepts";
    private static final String ATTEMPTED = "attempted";
    private static final String FIELDS = "fields";
    private static final String QUERY = "dispatch_query";
    private static final String TASK = "dispatch://probe-scope/sprint/1.1";

    /** What {@code query} takes at its top level, D40 to D42 and ADR-0049. */
    private static final List<String> QUERY_ACCEPTS = List.of("scope", "selector", "object",
        "state", "apparatus", "bracket", "address", "tag", "activity", "verdict", "outcome",
        "due_until", "overdue", "reference", "reference_kind", FIELDS, PAGE_SIZE, "after", "sort",
        "direction");

    /** What {@code update} takes under {@code fields}: the draft's fields, D15 for free_fields. */
    private static final List<String> UPDATE_FIELDS = List.of("fields.title",
        "fields.apparatus", "fields.activity", "fields.concerns", "fields.criteria",
        "fields.free_fields", "fields.text", "fields.due_date");

    /** What a JSON parser hands in for a JSON integer from 1 to 200. */
    private static final List<Object> TAKEN = List.of(10, 10L, 1, 1L, 200, 200L);

    /** Values of another shape than a whole number. */
    private static final List<Object> NOT_WHOLE = List.of(1.5d, 10.0d, Double.NaN,
        Double.POSITIVE_INFINITY, new BigDecimal("10"), new BigDecimal("1.5"), "10", "1.0",
        "abc", "", Boolean.TRUE, List.of(10), Map.of("n", 10));

    /** Whole numbers outside the page, as a parser hands them in. */
    private static final List<Object> OUTSIDE_THE_PAGE = List.of(0, -1, 201, 0L, 201L,
        2147483648L, -2147483649L, Long.MAX_VALUE, Long.MIN_VALUE,
        new BigInteger("123456789012345678901234567890"));

    @Inject TestIdentityAssociation identity;

    // ======================================================================
    // A whole number
    // ======================================================================

    @Test
    void a_whole_number_is_taken_as_the_parser_hands_in_a_json_integer() {
        for (Object given : TAKEN) {
            assertThat(query(given).query().page().pageSize())
                .as("%s of %s", given, given.getClass().getSimpleName())
                .isEqualTo(((Number) given).intValue());
        }
    }

    @Test
    void a_value_that_is_no_whole_number_is_refused_as_a_page_size() {
        for (Object given : NOT_WHOLE) {
            assertRefusedAsAPageSize(given);
        }
    }

    @Test
    void a_whole_number_outside_the_page_is_refused_as_a_page_size() {
        for (Object given : OUTSIDE_THE_PAGE) {
            assertRefusedAsAPageSize(given);
        }
    }

    /**
     * The edges of the page, as the form check takes them: the exact bounds
     * are taken, one past either bound is refused.
     */
    @Test
    void the_page_takes_its_exact_bounds_and_refuses_one_past_them() {
        assertThat(query(1).query().page().pageSize()).as("the smallest page").isEqualTo(1);
        assertThat(query(200).query().page().pageSize()).as("the largest page").isEqualTo(200);
        assertThat(query(null).query().page().pageSize()).as("and none sent, fifty")
            .isEqualTo(50);
        for (Object past : List.of(0, 201)) {
            assertRefusedAsAPageSize(past);
        }
    }

    /** The REST surface carries the page size in the query, as text, and hands its digits in. */
    @Test
    void the_rest_surface_hands_the_digits_of_its_query_in_as_a_whole_number() {
        PlatformFixture.grantDirectoryAccess();
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        String selector = TaskWire.plant("call-payload", "review").selector();
        String listing = "/api/" + InstanceWire.SLUG + "/" + selector;

        Response taken = given().queryParam(PAGE_SIZE, "12").get(listing);
        assertThat(taken.statusCode()).as(taken.asString()).isEqualTo(200);
        for (String refused : List.of("12.0", "0", "201", "twelve", "99999999999")) {
            Response answer = given().queryParam(PAGE_SIZE, refused).get(listing);
            assertThat(answer.statusCode()).as(refused).isEqualTo(400);
            assertThat(answer.jsonPath().getString("reason")).as(refused)
                .isEqualTo(RefusalCode.PAGE_SIZE_REJECTED.name());
            assertThat(answer.jsonPath().getList("data.offenders", String.class)).as(refused)
                .containsExactly(PAGE_SIZE);
            assertThat(answer.asString()).as("the value sent is not repeated")
                .doesNotContain("twelve").doesNotContain("99999999999");
        }
    }

    /** The kernel holds the same bounds, a second net under the form check. */
    @Test
    void the_kernel_refuses_a_page_outside_its_bounds_as_well() {
        for (long past : List.of(0L, 201L)) {
            DispatchException refused = catchThrowableOfType(DispatchException.class,
                () -> PageRequest.of(past, null, SortKey.Direction.ASC, null));
            assertThat(refused.reason()).as("%s", past)
                .isEqualTo(DispatchException.Reason.PAGE_SIZE_REJECTED);
            assertThat(refused.offenders()).containsExactly(PAGE_SIZE);
        }
        assertThat(PageRequest.of(200L, null, null, null).pageSize()).isEqualTo(200);
    }

    // ======================================================================
    // offenders: the arguments a refusal concerns, by name and never by value;
    // an undeclared name is answered with the declared ones (DEC-0043 R19)
    // ======================================================================

    @Test
    void unknown_arguments_are_answered_with_the_arguments_the_call_accepts() {
        Map<String, Object> arguments = listing(10);
        arguments.put("limit", "5");
        arguments.put("cursor", "secret-value");

        Refusal refused = Wire.refused(() -> QueryCallForm.query(Surface.MCP, arguments));

        assertThat(refused.code()).isEqualTo(RefusalCode.ARGUMENT_UNKNOWN);
        assertThat(Wire.data(refused)).containsEntry(ATTEMPTED, QUERY)
            .containsEntry(ACCEPTS, QUERY_ACCEPTS)
            .doesNotContainKey(OFFENDERS);
        assertThat(refused.message() + Wire.data(refused))
            .as("neither the unknown names nor their values come back")
            .doesNotContain("limit").doesNotContain("cursor").doesNotContain("secret-value");
    }

    @Test
    void an_unknown_argument_under_fields_is_answered_with_the_fields_the_call_accepts() {
        Map<String, Object> arguments = new LinkedHashMap<>();
        arguments.put("address", TASK);
        arguments.put("conflict_token", "t");
        arguments.put(FIELDS, Map.of("metadata", "a text"));

        Refusal refused = Wire.refused(() -> CallForm.update(Surface.MCP, arguments));

        assertThat(refused.code()).isEqualTo(RefusalCode.ARGUMENT_UNKNOWN);
        assertThat(Wire.data(refused)).containsEntry(ACCEPTS, UPDATE_FIELDS);
        assertThat(refused.message()).as("the message names the fields the call takes")
            .contains(String.join(", ", UPDATE_FIELDS));
        assertThat(refused.message() + Wire.data(refused)).doesNotContain("metadata")
            .doesNotContain("a text");
    }

    @Test
    void a_direction_outside_its_values_is_invalid_and_names_direction() {
        Map<String, Object> arguments = listing(10);
        arguments.put("direction", "sideways");

        Refusal refused = Wire.refused(() -> QueryCallForm.query(Surface.MCP, arguments));

        assertThat(refused.code()).isEqualTo(RefusalCode.ARGUMENT_INVALID);
        assertThat(Wire.data(refused)).containsEntry(OFFENDERS, List.of("direction"));
        assertThat(refused.message() + Wire.data(refused)).doesNotContain("sideways");
    }

    @Test
    void a_sort_outside_its_values_is_undeclared_and_names_sort() {
        Map<String, Object> arguments = listing(10);
        arguments.put("sort", "title");

        Refusal refused = Wire.refused(() -> QueryCallForm.query(Surface.MCP, arguments));

        assertThat(refused.code()).isEqualTo(RefusalCode.SORT_UNDECLARED);
        assertThat(Wire.data(refused)).containsEntry(OFFENDERS, List.of("sort"));
        assertThat(refused.message() + Wire.data(refused)).doesNotContain("title");
    }

    @Test
    void a_value_of_a_list_that_is_no_string_is_named_by_its_position() {
        Map<String, Object> arguments = new LinkedHashMap<>();
        arguments.put("scope", SCOPE);
        arguments.put("selector", SELECTOR);
        arguments.put(FIELDS, Map.of("title", "a title", "criteria",
            Arrays.asList("the first", 7, "the third")));

        Refusal refused = Wire.refused(() -> CallForm.create(Surface.MCP, arguments));

        assertThat(refused.code()).isEqualTo(RefusalCode.ARGUMENT_INVALID);
        assertThat(Wire.data(refused)).containsEntry(OFFENDERS, List.of("fields.criteria[1]"));
    }

    @Test
    void a_missing_argument_is_named_in_offenders() {
        Map<String, Object> arguments = new LinkedHashMap<>();
        arguments.put("scope", SCOPE);

        Refusal refused = Wire.refused(() -> QueryCallForm.query(Surface.MCP, arguments));

        assertThat(refused.code()).isEqualTo(RefusalCode.ARGUMENT_MISSING);
        assertThat(Wire.data(refused)).containsEntry(OFFENDERS, List.of("selector"));
    }

    @Test
    void the_refusals_of_the_page_name_their_one_argument() {
        VerbName q = VerbName.of(ProcessVerb.QUERY, Surface.MCP);
        assertThat(Wire.data(Refusal.pageSizeRejected(q, List.of(path(PAGE_SIZE)))))
            .containsEntry(OFFENDERS, List.of(PAGE_SIZE));
        assertThat(Wire.data(Refusal.cursorMalformed(q, q, List.of(path("after")))))
            .containsEntry(OFFENDERS, List.of("after"));
        assertThat(Wire.data(Refusal.cursorForeign(q, List.of(), path("after"))))
            .containsEntry(OFFENDERS, List.of("after"));
        assertThat(Wire.data(Refusal.sortUndeclared(q, List.of(path("sort")))))
            .containsEntry(OFFENDERS, List.of("sort"));
    }

    /**
     * A call the service does not carry: on the assistant surface a fault of
     * the protocol that lists the thirty-seven tools, on REST a verb not carried
     * at the address that lists the calls carried there; the name sent comes
     * back on neither.
     */
    @Test
    void an_unknown_call_is_answered_with_the_calls_there_are() {
        PlatformFixture.grantDirectoryAccess();
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        Response tool = InstanceWire.mcp("dispatch_invented", Map.of("address", TASK));
        assertThat(tool.jsonPath().getInt("error.code")).isEqualTo(-32602);
        assertThat(tool.jsonPath().getList("error.data.accepts", String.class))
            .as("the tools there are: the catalogue")
            .containsExactlyInAnyOrderElementsOf(TargetSurface.MCP);
        assertThat(tool.asString()).doesNotContain("invented\"");

        Response verb = given().contentType("application/json").body(Map.of())
            .post("/api/" + InstanceWire.SLUG + "/sprint/1.1:invented");
        assertThat(verb.statusCode()).as(verb.asString()).isEqualTo(405);
        assertThat(verb.jsonPath().getString("reason"))
            .isEqualTo(RefusalCode.VERB_NOT_CARRIED.name());
        assertThat(verb.jsonPath().getList("data.accepts", String.class))
            .as("the calls carried at the address of a task or an instance")
            .containsExactlyInAnyOrder("conclude", "instance_withdraw", "reference_attach",
                "reference_detach", "update", "delete", "send", "claim", "renew", "release",
                "defer", "hold", "resume", "fail", "reject", "withdraw", "ask", "answer",
                "deliver", "rework", "accept", "read", "read_text", "read_own_text",
                "read_free_fields", "read_trace", "annotate", "relate", "unrelate",
                "tag_attach", "tag_detach", "appendix_attach", "read_appendices");
        assertThat(verb.asString()).doesNotContain("invented");
    }

    // ======================================================================
    // null is an argument not sent (DEC-0043 R17)
    // ======================================================================

    @Test
    void an_optional_argument_sent_as_null_takes_its_fallback() {
        Map<String, Object> arguments = listing(null);
        arguments.put("sort", null);
        arguments.put("after", null);
        arguments.put("direction", null);

        QueryCallForm.Query read = QueryCallForm.query(Surface.MCP, arguments);

        assertThat(read.query().page()).as("fifty, by id, ascending, the first page")
            .isEqualTo(PageRequest.first());
    }

    @Test
    void a_required_argument_sent_as_null_is_missing() {
        Map<String, Object> arguments = listing(10);
        arguments.put("selector", null);

        Refusal refused = Wire.refused(() -> QueryCallForm.query(Surface.MCP, arguments));

        assertThat(refused.code()).isEqualTo(RefusalCode.ARGUMENT_MISSING);
        assertThat(Wire.data(refused)).containsEntry(OFFENDERS, List.of("selector"));
    }

    @Test
    void an_undeclared_name_sent_as_null_is_no_argument() {
        Map<String, Object> arguments = listing(10);
        arguments.put("limit", null);

        assertThat(QueryCallForm.query(Surface.MCP, arguments).query().page().pageSize())
            .isEqualTo(10);
    }

    @Test
    void fields_sent_as_null_are_no_fields_and_a_null_under_fields_is_absent() {
        Map<String, Object> create = new LinkedHashMap<>();
        create.put("scope", SCOPE);
        create.put("selector", SELECTOR);
        create.put(FIELDS, null);
        Refusal withoutFields = Wire.refused(() -> CallForm.create(Surface.MCP, create));
        assertThat(withoutFields.code()).isEqualTo(RefusalCode.ARGUMENT_MISSING);
        assertThat(Wire.data(withoutFields)).containsEntry(OFFENDERS, List.of("fields.title"));

        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("title", "a title");
        fields.put("apparatus", "code");
        fields.put("text", null);
        fields.put("undeclared", null);
        create.put(FIELDS, fields);
        CallForm.Create read = CallForm.create(Surface.MCP, create);
        assertThat(read.create().drafting().text()).as("a null under fields is absent").isNull();
        assertThat(read.create().drafting().title()).isEqualTo("a title");
    }

    // ======================================================================

    private static void assertRefusedAsAPageSize(Object given) {
        Refusal refused = Wire.refused(() -> query(given));
        String shape = given + " of " + given.getClass().getSimpleName();
        assertThat(refused.code()).as(shape).isEqualTo(RefusalCode.PAGE_SIZE_REJECTED);
        assertThat(Wire.data(refused)).as(shape).containsEntry(ATTEMPTED, QUERY)
            .containsEntry(OFFENDERS, List.of(PAGE_SIZE));
        assertThat(refused.message()).as("the message names no value: %s", shape)
            .doesNotContain("abc").doesNotContain("1.5").doesNotContain("123456789");
    }

    private static ArgumentPath path(String name) {
        return ArgumentPath.of(ProcessVerb.QUERY.declared(name));
    }

    private static QueryCallForm.Query query(Object pageSize) {
        return QueryCallForm.query(Surface.MCP, listing(pageSize));
    }

    private static Map<String, Object> listing(Object pageSize) {
        Map<String, Object> arguments = new LinkedHashMap<>();
        arguments.put("scope", SCOPE);
        arguments.put("selector", SELECTOR);
        arguments.put(PAGE_SIZE, pageSize);
        return arguments;
    }
}
