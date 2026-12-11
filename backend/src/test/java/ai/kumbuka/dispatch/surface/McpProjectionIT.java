/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestIdentityAssociation;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The assistant surface over the wire: the protocol, the tool list, and the
 * closure of every call against undeclared arguments, held for each of the
 * thirty-nine calls of the catalogues of REA-0010 step 5 and REA-0026 S4.
 *
 * <p>The tool list is the thirty-nine, nothing missing and nothing extra.
 * Every call with an invented argument, at the top and under {@code fields},
 * is refused as {@code ARGUMENT_UNKNOWN} with what its level accepts and never
 * the name that arrived (DEC-0043 R19), and writes nothing -- observed as an
 * unchanged fingerprint of the content of every table of the schema. An
 * undeclared filter on {@code dispatch_query} is refused; a call under an
 * earlier name is refused as unknown.
 *
 * <p>Every expectation is written here or in {@link WireCatalogue}: the
 * thirty-nine names and which of them take a {@code fields} level from the
 * catalogue, the arguments of {@code query} from D40 to D42 and the
 * pagination frame of ADR-0049, those of {@code create} from the catalogue
 * with D15 ({@code free_fields}, no {@code metadata}). None is read from the
 * declaration or the adapter this class checks.
 *
 * <p>Red probe, observed: with the closure of the {@code fields} level removed
 * from {@code CallPayload}, the invented field is no longer refused and
 * {@link #every_call_refuses_an_invented_argument_by_name_at_either_level_and_writes_nothing}
 * turns red.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class McpProjectionIT {

    private static final String QUERY = "dispatch_query";
    private static final String CREATE = "dispatch_create";
    private static final String READ = "dispatch_read";
    private static final String UNKNOWN = "ARGUMENT_UNKNOWN";
    private static final String INVALID = "ARGUMENT_INVALID";
    private static final String REASON = "reason";
    private static final String MESSAGE = "message";
    private static final String ACCEPTS = "accepts";
    private static final String OFFENDERS = "offenders";
    private static final String SCOPE = "scope";
    private static final String SELECTOR = "selector";
    private static final String ADDRESS = "address";
    private static final String STATE = "state";
    private static final String FIELDS = "fields";
    private static final String TITLE = "title";
    private static final String OBJECTS = "objects";
    private static final String PAGE_SIZE = "page_size";
    private static final String AFTER = "after";
    private static final String DIRECTION = "direction";
    private static final String INVENTED = "invented";
    private static final String NOTHING = "%s wrote nothing";

    private static final String AT_FIELDS = "%s.fields";
    private static final String COLOUR = "colour";
    private static final String DATA = "data";
    private static final String HOLDER = "holder";
    private static final String NEXT_CURSOR = "next_cursor";
    private static final String SELF = "self";
    private static final String SORT = "sort";
    /** The arguments of {@code query}, D40 to D42 and the pagination frame, in their order. */
    private static final List<String> QUERY_ARGUMENTS = List.of(SCOPE, SELECTOR, "object",
        STATE, "apparatus", "bracket", ADDRESS, "tag", "activity", "verdict", "outcome",
        "due_until", "overdue", "reference", "reference_kind", FIELDS, PAGE_SIZE, AFTER, SORT,
        DIRECTION);

    /** The arguments of {@code create} under {@code fields}: the catalogue with D15. */
    private static final List<String> CREATE_FIELDS = List.of("fields.title",
        "fields.apparatus", "fields.activity", "fields.concerns", "fields.criteria",
        "fields.free_fields", "fields.text", "fields.trigger", "fields.references",
        "fields.due_date");

    @Inject TestIdentityAssociation identity;

    private WireStore.Staged staged;

    @BeforeEach
    void stage() {
        staged = WireStore.stage(identity, "projection");
    }

    @Test
    void initialize_announces_the_tool_capability() {
        Response answer = Mcp.rpc("initialize", Map.of());
        assertThat(answer.jsonPath().getString("result.serverInfo.name"))
            .isEqualTo("kumbuka-dispatch");
        assertThat(answer.jsonPath().getMap("result.capabilities.tools")).isNotNull();
    }

    @Test
    void tools_list_is_exactly_the_thirty_nine_calls_of_the_catalogue() {
        List<String> served = Mcp.rpc("tools/list", Map.of()).jsonPath()
            .getList("result.tools.name");
        assertThat(WireCatalogue.tools()).as("the written catalogue").hasSize(39);
        assertThat(served)
            .as("the catalogues of REA-0010 step 5 and REA-0026 S4, nothing missing and nothing "
                + "extra")
            .containsExactlyInAnyOrderElementsOf(WireCatalogue.tools());
    }

    @Test
    void every_served_schema_is_closed_at_both_levels() {
        List<Map<String, Object>> tools = Mcp.rpc("tools/list", Map.of()).jsonPath()
            .getList("result.tools");
        assertThat(tools).as("a schema for each of the thirty-nine").hasSize(39);
        for (Map<String, Object> tool : tools) {
            @SuppressWarnings("unchecked")
            Map<String, Object> schema = (Map<String, Object>) tool.get("inputSchema");
            assertThat(schema.get("additionalProperties")).as("%s", tool.get("name"))
                .isEqualTo(false);
            @SuppressWarnings("unchecked")
            Map<String, Object> fields = (Map<String, Object>)
                ((Map<String, Object>) schema.get("properties")).get(FIELDS);
            if (fields != null && fields.containsKey("properties")) {
                assertThat(fields.get("additionalProperties")).as(AT_FIELDS, tool.get("name"))
                    .isEqualTo(false);
            }
        }
    }

    @Test
    void a_call_under_an_earlier_name_is_refused_as_unknown() {
        for (String earlier : List.of("dispatch_commission", "dispatch_add_correction",
                "dispatch_accept_return", "dispatch_curate_return", "dispatch_reply_to_executor",
                "dispatch_cancel", "dispatch_close_bracket", "dispatch_take", "dispatch_take_next",
                "dispatch_claim_next", "dispatch_deliver_return", "dispatch_ask_commissioner",
                "dispatch_decline", "send", "claim")) {
            Map<String, Object> before = WireStore.fingerprint();
            Response answer = Mcp.call(earlier, Map.of(ADDRESS, staged.open()));
            assertThat(answer.jsonPath().getInt("error.code"))
                .as("an unknown tool is the protocol's invalid params (C4.3): %s", earlier)
                .isEqualTo(-32602);
            List<String> accepts = answer.jsonPath().getList("error.data.accepts", String.class);
            assertThat(accepts)
                .as("the error names the thirty-nine tools it does know, and not the one that "
                    + "arrived (DEC-0043 R19)")
                .containsExactlyInAnyOrderElementsOf(WireCatalogue.tools())
                .doesNotContain(earlier);
            assertThat(answer.jsonPath().getString("error.message").split("[ ,.:]"))
                .as("nor does its message, word for word").doesNotContain(earlier);
            assertThat(WireStore.fingerprint()).as(NOTHING, earlier).isEqualTo(before);
        }
    }

    @Test
    void every_call_refuses_an_invented_argument_by_name_at_either_level_and_writes_nothing() {
        for (WireCatalogue.Call call : WireCatalogue.CALLS) {
            Map<String, Object> top = new LinkedHashMap<>(
                WireCatalogue.complete(call, staged.place()));
            top.put(INVENTED, "x");
            Map<String, Object> before = WireStore.fingerprint();
            Map<String, Object> atTop = Mcp.refusal(Mcp.call(call.tool(), top));
            assertThat(atTop.get(REASON)).as(call.tool()).isEqualTo(UNKNOWN);
            assertThat(String.valueOf(atTop.get(MESSAGE)) + atTop.get(DATA)).as(call.tool())
                .startsWith(call.tool() + " takes these arguments: ")
                .doesNotContain(INVENTED);
            assertThat(dataOf(atTop)).as(call.tool()).containsKey(ACCEPTS);
            assertThat(WireStore.fingerprint()).as(NOTHING, call.tool()).isEqualTo(before);

            Map<String, Object> below = Mcp.refusal(Mcp.call(call.tool(), nested(call)));
            assertThat(below.get(REASON)).as(AT_FIELDS, call.tool()).isEqualTo(UNKNOWN);
            assertThat(String.valueOf(below.get(MESSAGE)) + below.get(DATA))
                .as(AT_FIELDS, call.tool()).doesNotContain("invented_field");
            assertThat(String.valueOf(below.get(MESSAGE))).as(AT_FIELDS, call.tool())
                .startsWith(call.tool() + levelOf(call));
            assertThat(WireStore.fingerprint()).as("%s.fields wrote nothing", call.tool())
                .isEqualTo(before);
        }
    }

    @Test
    void every_level_with_an_undeclared_argument_is_answered_with_what_it_accepts() {
        Map<String, Object> filters = listing();
        filters.put("status", "open");
        filters.put(HOLDER, SELF);
        Map<String, Object> atTop = Mcp.refusal(Mcp.call(QUERY, filters));
        assertThat(atTop.get(REASON)).isEqualTo(UNKNOWN);
        assertThat(String.valueOf(atTop.get(MESSAGE)))
            .as("the declared arguments, and neither of the names that arrived")
            .isEqualTo("dispatch_query takes these arguments: "
                + String.join(", ", QUERY_ARGUMENTS) + ".");
        assertThat(String.valueOf(atTop.get(DATA))).doesNotContain("status")
            .doesNotContain(HOLDER);

        Map<String, Object> before = WireStore.fingerprint();
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put(TITLE, "two made-up fields");
        fields.put(COLOUR, "red");
        fields.put("weight", "1");
        Map<String, Object> below = Mcp.refusal(Mcp.call(CREATE, TaskWire.create(
            staged.selector(), staged.instance(), fields)));
        assertThat(below.get(REASON)).isEqualTo(UNKNOWN);
        assertThat(String.valueOf(below.get(MESSAGE)))
            .isEqualTo("dispatch_create takes these arguments under fields: "
                + String.join(", ", CREATE_FIELDS) + ".");
        assertThat(dataOf(below)).containsEntry(ACCEPTS, CREATE_FIELDS);
        assertThat(WireStore.fingerprint()).as("the create wrote nothing").isEqualTo(before);

        Map<String, Object> both = TaskWire.create(staged.selector(), staged.instance(),
            Map.of(TITLE, "t", COLOUR, "red"));
        both.put("stray", "x");
        Map<String, Object> topFirst = Mcp.refusal(Mcp.call(CREATE, both));
        assertThat(topFirst.get(REASON)).isEqualTo(UNKNOWN);
        assertThat(String.valueOf(topFirst.get(MESSAGE)))
            .as("the top level is refused first, and alone")
            .startsWith("dispatch_create takes these arguments: ")
            .doesNotContain("stray").doesNotContain(COLOUR);
        assertThat(WireStore.fingerprint()).as("nor did the one with both").isEqualTo(before);
    }

    @Test
    void an_undeclared_filter_on_query_is_refused_and_a_declared_one_narrows() {
        Map<String, Object> holder = listing();
        holder.put(HOLDER, SELF);
        Map<String, Object> refusal = Mcp.refusal(Mcp.call(QUERY, holder));
        assertThat(refusal.get(REASON)).isEqualTo(UNKNOWN);
        assertThat(String.valueOf(refusal.get(MESSAGE))).doesNotContain(HOLDER)
            .as("and names the filters it has instead")
            .contains("state, apparatus, bracket, address");
        assertThat(dataOf(refusal)).as("the declared arguments, never the name or its value")
            .containsEntry(ACCEPTS, QUERY_ARGUMENTS)
            .containsEntry("attempted", QUERY)
            .doesNotContainKey(OFFENDERS)
            .doesNotContainValue(SELF);

        Map<String, Object> narrowed = listing();
        narrowed.put(ADDRESS, staged.open());
        narrowed.put(STATE, "open");
        Map<String, Object> listed = Mcp.answer(Mcp.call(QUERY, narrowed));
        assertThat(entries(listed)).extracting(t -> t.get(ADDRESS))
            .containsExactly(staged.open());
        assertThat(listed).as("one page holds it all: no cursor").doesNotContainKey(NEXT_CURSOR);

        Map<String, Object> pair = listing();
        pair.put(ADDRESS, staged.open() + "," + staged.draft());
        List<Map<String, Object>> both = entries(Mcp.answer(Mcp.call(QUERY, pair)));
        assertThat(both).extracting(t -> t.get(ADDRESS), Mcp::nextCalls)
            .as("each entry carries its own next")
            .anySatisfy(t -> assertThat(t.toList()).containsExactly(staged.draft(),
                Mcp.nextCalls(Mcp.answer(Mcp.call(READ, Map.of(ADDRESS, staged.draft()))))))
            .anySatisfy(t -> assertThat(t.toList()).containsExactly(staged.open(),
                Mcp.nextCalls(Mcp.answer(Mcp.call(READ, Map.of(ADDRESS, staged.open()))))));
    }

    @Test
    void a_filter_value_the_field_cannot_take_is_refused_by_name() {
        Map<String, Object> unknownState = listing();
        unknownState.put(STATE, "needs_input");
        Map<String, Object> refusal = Mcp.refusal(Mcp.call(QUERY, unknownState));
        assertThat(refusal.get(REASON)).isEqualTo(INVALID);
        assertThat(String.valueOf(refusal.get(MESSAGE))).contains(STATE)
            .doesNotContain("needs_input");
        Map<String, Object> empty = listing();
        empty.put(STATE, "");
        assertThat(Mcp.reason(Mcp.call(QUERY, empty)))
            .as("an empty value is refused too").isEqualTo(INVALID);
    }

    @Test
    void a_page_size_outside_its_bounds_is_refused_by_name_and_not_read_as_another() {
        List<Object> invalid = List.of(0L, 201L, 4294967297L, 2147483648L, -2147483649L,
            "abc", "7.5", 7.5d);
        for (Object outside : invalid) {
            Map<String, Object> page = listing();
            page.put(PAGE_SIZE, outside);
            Map<String, Object> refusal = Mcp.refusal(Mcp.call(QUERY, page));
            assertThat(refusal.get(REASON)).as("%s", outside).isEqualTo("PAGE_SIZE_REJECTED");
            assertThat(String.valueOf(refusal.get(MESSAGE))).as("%s", outside)
                .isEqualTo("page_size is not valid for dispatch_query: it is a whole number "
                    + "from 1 to 200.");
            assertThat(dataOf(refusal)).as("%s", outside)
                .containsEntry(OFFENDERS, List.of(PAGE_SIZE));
        }
        Map<String, Object> largest = listing();
        largest.put(PAGE_SIZE, 200);
        assertThat(Mcp.answer(Mcp.call(QUERY, largest)))
            .as("the largest page is taken, under objects")
            .containsKey(OBJECTS).doesNotContainKey("tasks");
        Map<String, Object> limit = listing();
        limit.put("limit", 10);
        assertThat(Mcp.reason(Mcp.call(QUERY, limit)))
            .as("the earlier page bound is not an argument any more")
            .isEqualTo(UNKNOWN);
    }

    @Test
    void a_cursor_continues_its_own_listing_and_is_refused_for_another_or_when_unread() {
        for (int i = 0; i < 2; i++) {
            WireStore.sent(staged.selector(), staged.instance(), "cursor " + i);
        }
        Map<String, Object> firstPage = listing();
        firstPage.put(PAGE_SIZE, 1);
        Map<String, Object> first = Mcp.answer(Mcp.call(QUERY, firstPage));
        assertThat(first.get(NEXT_CURSOR)).as("more follow").isNotNull();
        String cursor = String.valueOf(first.get(NEXT_CURSOR));

        Map<String, Object> secondPage = new LinkedHashMap<>(firstPage);
        secondPage.put(AFTER, cursor);
        Map<String, Object> second = Mcp.answer(Mcp.call(QUERY, secondPage));
        assertThat(second.get(OBJECTS)).as("the next page").isNotEqualTo(first.get(OBJECTS));

        Map<String, Object> otherDirection = new LinkedHashMap<>(secondPage);
        otherDirection.put(DIRECTION, "desc");
        Map<String, Object> foreign = Mcp.refusal(Mcp.call(QUERY, otherDirection));
        assertThat(foreign.get(REASON)).isEqualTo("CURSOR_FOREIGN");
        assertThat(String.valueOf(foreign.get(MESSAGE))).contains(DIRECTION);
        assertThat(dataOf(foreign)).containsEntry(OFFENDERS, List.of(AFTER));

        Map<String, Object> notACursor = listing();
        notACursor.put(AFTER, "not-a-cursor");
        Map<String, Object> malformed = Mcp.refusal(Mcp.call(QUERY, notACursor));
        assertThat(malformed.get(REASON)).isEqualTo("CURSOR_MALFORMED");
        assertThat(String.valueOf(malformed.get(MESSAGE)))
            .isEqualTo("after is not a cursor dispatch_query handed out: it is the "
                + "next_cursor of the previous page.");
        assertThat(dataOf(malformed)).containsEntry(OFFENDERS, List.of(AFTER))
            .doesNotContainValue("not-a-cursor");

        Map<String, Object> byTitle = listing();
        byTitle.put(SORT, TITLE);
        Map<String, Object> sorted = Mcp.refusal(Mcp.call(QUERY, byTitle));
        assertThat(sorted.get(REASON)).isEqualTo("SORT_UNDECLARED");
        assertThat(dataOf(sorted)).containsEntry(OFFENDERS, List.of(SORT));

        Map<String, Object> sideways = listing();
        sideways.put(DIRECTION, "sideways");
        Map<String, Object> refused = Mcp.refusal(Mcp.call(QUERY, sideways));
        assertThat(refused.get(REASON)).isEqualTo(INVALID);
        assertThat(dataOf(refused)).containsEntry(OFFENDERS, List.of(DIRECTION));
    }

    // -----------------------------------------------------------------------

    /** The complete call with an invented member under {@code fields}. */
    @SuppressWarnings("unchecked")
    private Map<String, Object> nested(WireCatalogue.Call call) {
        Map<String, Object> nested = new LinkedHashMap<>(
            WireCatalogue.complete(call, staged.place()));
        Map<String, Object> fields = new LinkedHashMap<>(
            (Map<String, Object>) nested.getOrDefault(FIELDS, Map.of()));
        fields.put("invented_field", "x");
        nested.put(FIELDS, fields);
        if (QUERY.equals(call.tool())) {
            nested.put("object", "instance");
        }
        return nested;
    }

    /**
     * How the refusal of an invented member under {@code fields} begins after
     * the call's name: a call with a {@code fields} level lists what it takes
     * there; one without lists what it takes at the top, since {@code fields}
     * is no argument of it; and {@code query}, whose {@code fields} is the
     * filter on the control fields of instances (D41), and so is probed on a
     * listing of instances, names the fields the versions declare.
     */
    private static String levelOf(WireCatalogue.Call call) {
        if ("query".equals(call.verb())) {
            return " carries under fields a name no version of the selector declares";
        }
        return call.fields() ? " takes these arguments under fields: "
            : " takes these arguments: ";
    }

    /** The arguments of a listing of the planted selector. */
    private Map<String, Object> listing() {
        Map<String, Object> arguments = new LinkedHashMap<>();
        arguments.put(SCOPE, staged.place().scope());
        arguments.put(SELECTOR, staged.selector());
        return arguments;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> entries(Map<String, Object> listing) {
        return (List<Map<String, Object>>) listing.get(OBJECTS);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> dataOf(Map<String, Object> refusal) {
        return (Map<String, Object>) refusal.get(DATA);
    }
}
