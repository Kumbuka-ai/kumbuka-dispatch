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
import io.restassured.http.ContentType;
import io.restassured.response.Response;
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
 * The REST surface over the wire: it carries every call of the catalogue of calls step 5 under its name, in the HTTP expression of each, and closes
 * each against undeclared arguments.
 *
 * <p>Each of the thirty-seven calls, with an invented argument in the query
 * and, where it carries a body, in the body, is refused as {@code
 * ARGUMENT_UNKNOWN} for that very call -- its route reaches it -- and writes
 * nothing, observed as an unchanged fingerprint of the content of every table
 * of the schema. The course of a task from its draft to its acceptance runs
 * over REST alone; a call under an earlier name is refused as a verb the
 * address does not carry, with the verbs it does carry.
 *
 * <p>Every expectation is written here or in {@link WireCatalogue}: the
 * thirty-seven calls, their forms and the calls an address of a task carries
 * from the catalogue and the declaration rules, the arguments of {@code query} from D40 to
 * D42 and the platform's pagination frame, those of {@code create} from the
 * catalogue with D15 ({@code free_fields}, no {@code metadata}).
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class RestSurfaceIT {

    private static final String MARK = "zz-rest-5521";
    private static final String REASON = "reason";
    private static final String MESSAGE = "message";
    private static final String UNKNOWN = "ARGUMENT_UNKNOWN";
    private static final String INVALID = "ARGUMENT_INVALID";
    private static final String ETAG = "ETag";
    private static final String IF_MATCH = "If-Match";
    private static final String FIELDS = "fields";
    private static final String TITLE = "title";
    private static final String PARENT = "parent";
    private static final String ACCEPTS = "data.accepts";
    private static final String OFFENDERS = "data.offenders";
    private static final String INVENTED = "invented";
    private static final String PAGE_SIZE = "?page_size=";

    private static final String ADDRESS = "address";
    private static final String COLOUR = "colour";
    private static final String TOKEN = "conflict_token";
    private static final String STATE = "fields.state";
    /** The methods whose request carries no body: a read, and a delete, which takes nothing else. */
    private static final List<String> NO_BODY = List.of("GET", "DELETE");

    /** The arguments of {@code query}, D40 to D42 and the pagination frame, in their order. */
    private static final String QUERY_ARGUMENTS = "scope, selector, object, state, apparatus, "
        + "bracket, address, tag, activity, verdict, outcome, due_until, overdue, reference, "
        + "reference_kind, fields, "
        + "page_size, after, sort, direction";

    /** The arguments of {@code create} under {@code fields}: the catalogue with D15. */
    private static final List<String> CREATE_FIELDS = List.of("fields.title",
        "fields.apparatus", "fields.activity", "fields.concerns", "fields.criteria",
        "fields.free_fields", "fields.text", "fields.trigger", "fields.references",
        "fields.due_date");

    @Inject TestIdentityAssociation identity;

    private WireStore.Staged staged;

    @BeforeEach
    void stage() {
        staged = WireStore.stage(identity, "rest-surface");
    }

    @Test
    void every_call_of_the_catalogue_reaches_its_route_and_refuses_an_invented_query_argument() {
        List<String> open = new ArrayList<>();
        for (WireCatalogue.Call call : WireCatalogue.CALLS) {
            Map<String, Object> before = WireStore.fingerprint();
            Response answer = WireRest.call(given().queryParam(INVENTED, 1), call,
                staged.place(), WireCatalogue.complete(call, staged.place()));
            if (!refusedAsUnknown(call, answer)) {
                open.add(call.form() + " -> " + answer.statusCode() + " " + answer.asString());
            }
            if (!WireStore.fingerprint().equals(before)) {
                open.add(call.form() + " wrote");
            }
        }
        assertThat(open)
            .as("each of the thirty-nine calls is carried by its route, refuses a name in the "
                + "query it does not declare without repeating it, and writes nothing")
            .isEmpty();
    }

    @Test
    void every_call_of_the_catalogue_with_a_body_refuses_an_invented_argument_in_it() {
        List<String> open = new ArrayList<>();
        for (WireCatalogue.Call call : WireCatalogue.CALLS) {
            if (NO_BODY.contains(call.method())) {
                continue;
            }
            Map<String, Object> before = WireStore.fingerprint();
            Map<String, Object> inBody = new LinkedHashMap<>(
                WireCatalogue.complete(call, staged.place()));
            inBody.put(INVENTED, 1);
            Response answer = WireRest.call(given(), call, staged.place(), inBody);
            if (!refusedAsUnknown(call, answer)) {
                open.add(call.form() + " -> " + answer.statusCode() + " " + answer.asString());
            }
            if (!WireStore.fingerprint().equals(before)) {
                open.add(call.form() + " wrote");
            }
        }
        assertThat(open)
            .as("each of the calls that carry a body refuses a name in it it does not declare, "
                + "without repeating it, and writes nothing")
            .isEmpty();
    }

    @Test
    void the_course_of_a_task_runs_over_rest() {
        Response created = given().contentType(ContentType.JSON)
            .body(Map.of(PARENT, staged.instance(), FIELDS, Map.of(TITLE, "over rest",
                "text", MARK + " the commission")))
            .post(collection());
        assertThat(created.statusCode()).as(created.asString()).isEqualTo(201);
        String address = created.jsonPath().getString(ADDRESS);
        assertThat(created.header("Location")).endsWith(InstanceWire.path(address));
        assertThat(created.header(ETAG))
            .as("the conflict token in the body is the one in the ETag")
            .isEqualTo("\"" + created.jsonPath().getString(TOKEN) + "\"");
        assertThat(created.asString()).doesNotContain(MARK);

        Response updated = given().contentType(ContentType.JSON)
            .header(IF_MATCH, created.header(ETAG))
            .body(Map.of(FIELDS, Map.of(TITLE, "over rest, renamed")))
            .patch(InstanceWire.path(address));
        assertThat(updated.statusCode()).as(updated.asString()).isEqualTo(200);
        Response sent = given().header(IF_MATCH, updated.header(ETAG))
            .post(InstanceWire.path(address) + ":send");
        assertThat(sent.jsonPath().getString(STATE)).as(sent.asString())
            .isEqualTo("open");

        InstanceWire.as(identity, InstanceWire.EXECUTOR);
        Response claimed = given().contentType(ContentType.JSON)
            .body(Map.of("duration", "PT1H")).post(InstanceWire.path(address) + ":claim");
        assertThat(claimed.statusCode()).as(claimed.asString()).isEqualTo(200);
        assertThat(claimed.jsonPath().getString("next[0].call"))
            .as("on REST the calls of next carry their REST names").isEqualTo("read_own_text");
        String receipt = claimed.jsonPath().getString("receipt");
        Response text = given().get(InstanceWire.path(address) + ":read_own_text?part=dispatch");
        assertThat(text.jsonPath().getList("texts.text", String.class))
            .containsExactly(MARK + " the commission");
        Response delivered = given().contentType(ContentType.JSON)
            .header(IF_MATCH, claimed.header(ETAG))
            .body(Map.of("receipt", receipt, FIELDS, Map.of("text", MARK + " the return")))
            .post(InstanceWire.path(address) + ":deliver");
        assertThat(delivered.jsonPath().getString(STATE)).as(delivered.asString())
            .isEqualTo("delivered");
        assertThat(delivered.asString()).doesNotContain(MARK);

        InstanceWire.as(identity, InstanceWire.CONSOLE);
        Response head = given().get(InstanceWire.path(address));
        assertThat(head.jsonPath().getString("fields.title")).isEqualTo("over rest, renamed");
        assertThat(head.jsonPath().getList("next.call", String.class))
            .contains("rework", "accept");
        Response accepted = given().header(IF_MATCH, head.header(ETAG))
            .post(InstanceWire.path(address) + ":accept");
        assertThat(accepted.jsonPath().getString(STATE)).as(accepted.asString())
            .isEqualTo("closed");
        assertThat(accepted.jsonPath().getString("fields.resolution")).isEqualTo("accepted");
    }

    @Test
    void a_draft_is_deleted_and_leaves_nothing() {
        Response deleted = given().header(IF_MATCH,
                "\"" + staged.drafted().get(InstanceWire.TOKEN) + "\"")
            .delete(InstanceWire.path(staged.draft()));

        assertThat(deleted.statusCode()).as(deleted.asString()).isEqualTo(200);
        assertThat(deleted.jsonPath().getMap("")).containsOnlyKeys(ADDRESS);
        given().get(InstanceWire.path(staged.draft())).then().statusCode(404);
    }

    @Test
    void an_invented_argument_is_refused_by_name_wherever_it_arrives_and_writes_nothing() {
        Map<String, Object> before = WireStore.fingerprint();

        Response inBody = given().contentType(ContentType.JSON)
            .body(Map.of(PARENT, staged.instance(), FIELDS, Map.of(TITLE, "t"), INVENTED, 1))
            .post(collection());
        Response inFields = given().contentType(ContentType.JSON)
            .body(Map.of(PARENT, staged.instance(), FIELDS, Map.of(TITLE, "t", "deadline", "x")))
            .post(collection());
        Response inQuery = given().post(InstanceWire.path(staged.open()) + ":withdraw?invented=1");
        Response onAWrite = given().contentType(ContentType.JSON)
            .body(Map.of("remark", "a remark at the wrong level"))
            .post(InstanceWire.path(staged.open()) + ":reject");
        Response notJson = given().contentType(ContentType.JSON)
            .body("{\"fields\": {\"title\": ").post(collection());
        assertThat(List.of(notJson.statusCode(), notJson.jsonPath().getString(REASON)))
            .as("a body that is no JSON object is a malformed payload (C8.7)")
            .isEqualTo(List.of(400, "PAYLOAD_MALFORMED"));

        for (Response refused : List.of(inBody, inFields, inQuery, onAWrite)) {
            assertThat(refused.statusCode()).as(refused.asString()).isEqualTo(400);
            assertThat(refused.jsonPath().getString(REASON)).isEqualTo(UNKNOWN);
        }
        assertThat(inBody.asString()).doesNotContain(INVENTED);
        assertThat(inFields.asString()).doesNotContain("deadline");
        assertThat(inQuery.asString()).doesNotContain(INVENTED);
        assertThat(onAWrite.jsonPath().getList(ACCEPTS, String.class))
            .as("remark is written, so it belongs under fields, which reject declares")
            .containsExactly(ADDRESS, TOKEN, FIELDS);
        assertThat(inFields.jsonPath().getList(ACCEPTS, String.class))
            .containsExactlyElementsOf(CREATE_FIELDS);
        assertThat(WireStore.fingerprint()).as("none of them wrote").isEqualTo(before);
    }

    @Test
    void an_undeclared_filter_is_refused() {
        Response refused = given().get(collection() + "?holder=self");
        assertThat(refused.statusCode()).isEqualTo(400);
        assertThat(refused.jsonPath().getString(REASON)).isEqualTo(UNKNOWN);
        assertThat(refused.asString()).doesNotContain("holder");
        assertThat(refused.jsonPath().getList(ACCEPTS, String.class))
            .contains("state", "apparatus", "bracket", ADDRESS);
    }

    @Test
    void every_level_with_an_undeclared_argument_is_answered_with_what_it_accepts() {
        Response atTop = given().get(collection() + "?status=open&holder=self");
        assertThat(atTop.statusCode()).isEqualTo(400);
        assertThat(atTop.jsonPath().getString(REASON)).isEqualTo(UNKNOWN);
        assertThat(atTop.jsonPath().getString(MESSAGE))
            .as("the declared arguments, and neither of the names that arrived")
            .isEqualTo("query takes these arguments: " + QUERY_ARGUMENTS + ".");
        assertThat(atTop.asString()).doesNotContain("status").doesNotContain("holder");

        Map<String, Object> before = WireStore.fingerprint();
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put(TITLE, "two made-up fields");
        fields.put(COLOUR, "red");
        fields.put("weight", "1");
        Response below = given().contentType(ContentType.JSON)
            .body(Map.of(PARENT, staged.instance(), FIELDS, fields)).post(collection());
        assertThat(below.statusCode()).isEqualTo(400);
        assertThat(below.jsonPath().getString(REASON)).isEqualTo(UNKNOWN);
        assertThat(below.jsonPath().getString(MESSAGE))
            .isEqualTo("create takes these arguments under fields: "
                + String.join(", ", CREATE_FIELDS) + ".");
        assertThat(WireStore.fingerprint()).as("the create wrote nothing").isEqualTo(before);

        Response topFirst = given().contentType(ContentType.JSON)
            .body(Map.of(PARENT, staged.instance(), FIELDS, Map.of(TITLE, "t", COLOUR, "red")))
            .post(collection() + "?stray=x");
        assertThat(topFirst.statusCode()).isEqualTo(400);
        assertThat(topFirst.jsonPath().getString(REASON)).isEqualTo(UNKNOWN);
        assertThat(topFirst.jsonPath().getString(MESSAGE))
            .as("the top level is refused first, and alone")
            .startsWith("create takes these arguments: ")
            .doesNotContain("stray").doesNotContain(COLOUR);
        assertThat(WireStore.fingerprint()).as("nor did the one with both").isEqualTo(before);
    }

    @Test
    void a_page_size_outside_its_bounds_is_refused_by_name_and_the_bounds_are_taken() {
        for (String outside : List.of("0", "-1", "201", "4294967297", "-2147483649", "abc",
                "7.5")) {
            Response refused = given().get(collection() + PAGE_SIZE + outside);
            assertThat(refused.statusCode()).as(outside).isEqualTo(400);
            assertThat(refused.jsonPath().getString(REASON)).as(outside)
                .isEqualTo("PAGE_SIZE_REJECTED");
            assertThat(refused.jsonPath().getString(MESSAGE)).as(outside)
                .isEqualTo("page_size is not valid for query: it is a whole number from 1 "
                    + "to 200.");
            assertThat(refused.jsonPath().getList(OFFENDERS, String.class)).as(outside)
                .containsExactly("page_size");
        }
        for (String bound : List.of("1", "200")) {
            assertThat(given().get(collection() + PAGE_SIZE + bound).statusCode())
                .as("%s is taken", bound).isEqualTo(200);
        }
        Response earlier = given().get(collection() + "?limit=10");
        assertThat(earlier.jsonPath().getString(REASON))
            .as("the earlier page bound is not an argument any more")
            .isEqualTo(UNKNOWN);
        assertThat(earlier.statusCode()).isEqualTo(400);
        assertThat(earlier.jsonPath().getList(ACCEPTS, String.class))
            .contains("page_size").doesNotContain("limit");

        Response sideways = given().get(collection() + "?direction=sideways");
        assertThat(sideways.statusCode()).isEqualTo(400);
        assertThat(sideways.jsonPath().getString(REASON)).isEqualTo(INVALID);
        assertThat(sideways.jsonPath().getList(OFFENDERS, String.class))
            .containsExactly("direction");
    }

    @Test
    void a_listing_pages_over_rest_by_its_cursor_and_refuses_a_sort_it_does_not_declare() {
        for (int i = 0; i < 3; i++) {
            WireStore.sent(staged.selector(), staged.instance(), "paged " + i);
        }
        List<String> seen = new ArrayList<>();
        String after = null;
        int pages = 0;
        do {
            Response page = given().get(collection() + PAGE_SIZE + "1"
                + (after == null ? "" : "&after=" + after));
            assertThat(page.statusCode()).as(page.asString()).isEqualTo(200);
            seen.addAll(page.jsonPath().getList("objects.address", String.class));
            after = page.jsonPath().getString("next_cursor");
            assertThat(++pages).as("the walk ends").isLessThan(1000);
        } while (after != null);
        assertThat(seen).as("the open task, the draft and the three paged, once each")
            .doesNotHaveDuplicates().hasSize(5).hasSize(pages);

        Response sorted = given().get(collection() + "?sort=title");
        assertThat(sorted.statusCode()).isEqualTo(400);
        assertThat(sorted.jsonPath().getString(REASON)).isEqualTo("SORT_UNDECLARED");
        assertThat(sorted.jsonPath().getString(MESSAGE)).doesNotContain(TITLE)
            .contains("id, created_at");
        assertThat(sorted.jsonPath().getList(OFFENDERS, String.class))
            .containsExactly("sort");
    }

    @Test
    void a_call_under_an_earlier_name_is_refused_as_unknown() {
        Map<String, Object> before = WireStore.fingerprint();
        for (String earlier : List.of("abandon", "block", "close", "consume", "takeup",
                "ratify", "revert", "claim_next")) {
            Response refused = given().contentType(ContentType.JSON)
                .post(InstanceWire.path(staged.open()) + ":" + earlier);
            assertThat(refused.statusCode()).as(earlier).isEqualTo(405);
            assertThat(refused.jsonPath().getString(REASON)).as(earlier)
                .isEqualTo("VERB_NOT_CARRIED");
            assertThat(refused.asString()).as(earlier).doesNotContain(":" + earlier)
                .doesNotContain("\"" + earlier + "\"");
            assertThat(refused.jsonPath().getList(ACCEPTS, String.class))
                .as("the verbs the address of an object carries (C3.3): the thirty-one of "
                    + "the catalogue on a task or an instance, none on a selector")
                .containsExactlyInAnyOrderElementsOf(WireCatalogue.itemVerbs());
        }
        assertThat(WireStore.fingerprint()).isEqualTo(before);
    }

    @Test
    void a_conflict_token_given_twice_is_refused() {
        Map<String, Object> before = WireStore.fingerprint();
        Response refused = given().contentType(ContentType.JSON)
            .header(IF_MATCH, "\"a\"")
            .body(Map.of(TOKEN, "b"))
            .post(InstanceWire.path(staged.open()) + ":withdraw");
        assertThat(refused.statusCode()).isEqualTo(400);
        assertThat(refused.jsonPath().getString(REASON)).isEqualTo(INVALID);
        assertThat(WireStore.fingerprint()).isEqualTo(before);
    }

    // -----------------------------------------------------------------------

    /**
     * Whether the answer is the refusal of the call itself for an argument it
     * does not declare: 400, {@code ARGUMENT_UNKNOWN}, the call's REST name as
     * the one attempted, and the invented name nowhere in it.
     */
    private static boolean refusedAsUnknown(WireCatalogue.Call call, Response answer) {
        return answer.statusCode() == 400
            && UNKNOWN.equals(answer.jsonPath().getString(REASON))
            && call.verb().equals(answer.jsonPath().getString("data.attempted"))
            && !answer.asString().contains(INVENTED);
    }

    /** The collection of the planted selector. */
    private String collection() {
        return "/api/" + staged.place().scope() + "/" + staged.selector();
    }
}
