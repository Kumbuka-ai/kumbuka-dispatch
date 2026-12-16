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
import io.restassured.http.Header;
import io.restassured.http.Headers;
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
 * The REST surface with {@code Kumbuka-Surface: assistant}: it answers in the
 * vocabulary of the assistant surface, and that is all the header changes --
 * held for each of the thirty-seven calls of the catalogue of calls step 5.
 *
 * <p>Each comparison is a JSON value against a JSON value -- the body of the
 * REST answer against {@code structuredContent} of the service's own MCP
 * adapter, for the same call by the same identity at the same task. Where two
 * tasks are needed, because a transition happens once, only the address and
 * the conflict token are set aside. For every call of the catalogue, the
 * header makes its refusal name the call by its assistant name, {@code
 * dispatch_<verb>}, and the refusal of a caller without the call's permission
 * differs from the one without the header in that prefix alone.
 *
 * <p>A value the header cannot take is {@code HEADER_INVALID} 400 with no
 * {@code data}, decided after the caller is authenticated and before anything
 * else: before the route, the address, the body and the task (C14.4, C14.5).
 * The MCP adapter does not read the header at all.
 *
 * <p>The thirty-seven calls and their forms are written in {@link
 * WireCatalogue}; the prefix {@code dispatch_} is the assistant surface's of
 * the design of the service; the header and its one value are C14.4's.
 *
 * <p>Red probes, observed: with the header unread and the surface fixed to
 * REST, {@link #with_the_header_rest_answers_what_the_assistant_surface_answers}
 * turns red at its first comparison, on {@code next[0].call}; with an unknown
 * value taken like a missing one,
 * {@link #an_unknown_value_is_header_invalid_and_writes_nothing} turns red; and
 * against the code that refused the header as {@code ARGUMENT_INVALID} after
 * the route was found, both that test and
 * {@link #the_header_is_decided_before_anything_else} turn red.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class SurfaceHeaderIT {

    private static final String HEADER = "Kumbuka-Surface";
    private static final String ASSISTANT = "assistant";
    private static final String WRONG = "mcp";
    private static final String REASON = "reason";
    private static final String ATTEMPTED = "data.attempted";
    private static final String ADDRESS = "address";
    private static final String TOKEN = "conflict_token";
    private static final String IF_MATCH = "If-Match";
    private static final String FIELDS = "fields";
    private static final String INVENTED = "invented";
    private static final String READ = "dispatch_read";

    private static final String CLAIM = ":claim";
    /**
     * The calls whose permission the console's realm role does not hold: the
     * catalogue's {@code task.execute} and {@code instance.read-text-own},
     * against the console's permissions in the interim source of the design of the service.
     */
    private static final List<String> CONSOLE_LACKS = List.of("claim", "release", "defer",
        "renew", "ask", "hold", "resume", "deliver", "fail", "reject", "read_own_text");

    /**
     * The calls whose permission the executor's realm role does not hold:
     * {@code task.commission}, {@code task.decide}, {@code task.confirm},
     * {@code task.withdraw}, the four of an instance, {@code
     * instance.read-text}, which the read of the appendices checks too, and
     * {@code schema.manage} of the versions of a selector.
     */
    private static final List<String> EXECUTOR_LACKS = List.of("send", "answer", "rework",
        "accept", "withdraw", "start", "conclude", "instance_withdraw", "reference_attach",
        "reference_detach", "create", "update", "delete", "annotate", "relate", "unrelate",
        "read_text", "read_appendices", "define", "activate");

    /**
     * The calls whose permission both roles hold -- {@code task.tag}, {@code
     * task.appendix-attach}, {@code instance.read} and {@code
     * instance.read-free-fields} -- so no role of
     * the two meets their refusal for the permission, and a caller without
     * any role meets the not-found of an object it may not see, which names
     * no call. Their names under the header are held by
     * {@link #with_the_header_every_call_of_the_catalogue_is_named_by_its_assistant_name}.
     */
    private static final List<String> BOTH_HOLD = List.of("tag_attach", "tag_detach",
        "appendix_attach", "read", "query", "read_trace", "read_definition", "read_free_fields");

    @Inject TestIdentityAssociation identity;

    private WireStore.Staged staged;

    @BeforeEach
    void stage() {
        staged = WireStore.stage(identity, "surface-header");
    }

    @Test
    void with_the_header_rest_answers_what_the_assistant_surface_answers() {
        String address = staged.open();

        Response read = assistant().get(InstanceWire.path(address));
        assertThat(read.statusCode()).isEqualTo(200);
        assertThat(Mcp.nextCalls(body(read))).as("the read has calls to name").isNotEmpty();
        assertThat(body(read)).as("read")
            .isEqualTo(Mcp.answer(Mcp.call(READ, Map.of(ADDRESS, address))));

        Response listed = assistant().get(collection() + "?address=" + address);
        assertThat(listed.statusCode()).isEqualTo(200);
        assertThat(body(listed)).as("the page carries its objects under objects")
            .containsKey("objects").doesNotContainKey("tasks");
        Response rejected = assistant().get(collection() + "?page_size=abc");
        assertThat(rejected.statusCode()).isEqualTo(400);
        assertThat(rejected.jsonPath().getString(REASON)).isEqualTo("PAGE_SIZE_REJECTED");
        assertThat(rejected.jsonPath().getList("data.offenders", String.class))
            .containsExactly("page_size");
        assertThat(body(listed)).as("query")
            .isEqualTo(Mcp.answer(Mcp.call("dispatch_query", Map.of(
                "scope", staged.place().scope(), "selector", staged.selector(),
                ADDRESS, address))));

        Map<String, Object> overRest = TaskWire.drafted(staged.selector(), staged.instance(),
            "sent on either surface");
        Map<String, Object> overMcp = TaskWire.drafted(staged.selector(), staged.instance(),
            "sent on either surface");
        Response sentOverRest = assistant()
            .header(IF_MATCH, "\"" + overRest.get(TOKEN) + "\"")
            .post(InstanceWire.path(String.valueOf(overRest.get(ADDRESS))) + ":send");
        assertThat(sentOverRest.statusCode()).as(sentOverRest.asString()).isEqualTo(200);
        Map<String, Object> sentOverMcp = Mcp.answer(Mcp.call(TaskWire.SEND,
            TaskWire.on(overMcp, Map.of())));
        assertThat(apartFromTheTask(body(sentOverRest))).as("send")
            .isEqualTo(apartFromTheTask(sentOverMcp));

        String token = read.jsonPath().getString(TOKEN);
        Response again = assistant().header(IF_MATCH, "\"" + token + "\"")
            .post(InstanceWire.path(address) + ":send");
        assertThat(again.statusCode()).isEqualTo(409);
        assertThat(again.jsonPath().getString(REASON)).isEqualTo("TRANSITION_REFUSED");
        assertThat(again.jsonPath().getString("message")).contains(TaskWire.SEND);
        assertThat(again.jsonPath().getList("data.next.call", String.class))
            .isNotEmpty().allMatch(call -> call.startsWith(WireCatalogue.PREFIX));
        assertThat(body(again)).as("a refusal for the state")
            .isEqualTo(Mcp.refusal(Mcp.call(TaskWire.SEND, Map.of(
                ADDRESS, address, TOKEN, token))));

        Map<String, Object> invented = new LinkedHashMap<>();
        invented.put(INVENTED, "x");
        invented.put("made_up", "y");
        Response unknown = assistant().contentType(ContentType.JSON).body(invented)
            .post(InstanceWire.path(address) + CLAIM);
        assertThat(unknown.statusCode()).isEqualTo(400);
        assertThat(unknown.jsonPath().getString(REASON)).isEqualTo("ARGUMENT_UNKNOWN");
        Map<String, Object> mcpArguments = new LinkedHashMap<>();
        mcpArguments.put(ADDRESS, address);
        mcpArguments.putAll(invented);
        assertThat(body(unknown)).as("two invented arguments")
            .isEqualTo(Mcp.refusal(Mcp.call("dispatch_claim", mcpArguments)));

        String nowhere = staged.instance() + ".99";
        Response missing = assistant().get(InstanceWire.path(nowhere));
        assertThat(missing.statusCode()).isEqualTo(404);
        assertThat(body(missing)).as("NOT_FOUND")
            .isEqualTo(Mcp.refusal(Mcp.call(READ, Map.of(ADDRESS, nowhere))));
    }

    @Test
    void with_the_header_every_call_of_the_catalogue_is_named_by_its_assistant_name() {
        List<String> differing = new ArrayList<>();
        for (WireCatalogue.Call call : WireCatalogue.CALLS) {
            Response without = invented(given(), call);
            Response with = invented(assistant(), call);
            assertThat(with.jsonPath().getString(REASON)).as(call.verb())
                .isEqualTo("ARGUMENT_UNKNOWN");
            assertThat(with.jsonPath().getString(ATTEMPTED))
                .as("the refusal names its call as the assistant surface does")
                .isEqualTo(call.tool());
            if (!sameButTheNames(with, without)) {
                differing.add(call.verb() + ": " + with.asString() + " / " + without.asString());
            }
        }
        assertThat(differing)
            .as("and differs from the refusal without the header in the names alone, for each "
                + "of the thirty-nine")
            .isEmpty();
    }

    @Test
    void an_unknown_value_is_header_invalid_and_writes_nothing() {
        for (String value : List.of(WRONG, "Assistant", "rest", "")) {
            Map<String, Object> before = WireStore.fingerprint();
            Response refused = given().header(HEADER, value).contentType(ContentType.JSON)
                .body(draft()).post(collection());
            headerInvalid(refused, "'" + value + "'");
            assertThat(WireStore.fingerprint()).as("'%s' wrote nothing", value)
                .isEqualTo(before);
        }

        Map<String, Object> before = WireStore.fingerprint();
        Response twice = given().header(HEADER, ASSISTANT, ASSISTANT)
            .contentType(ContentType.JSON).body(draft()).post(collection());
        headerInvalid(twice, "the header twice");
        assertThat(WireStore.fingerprint()).as("twice wrote nothing").isEqualTo(before);
    }

    @Test
    void the_header_is_decided_before_anything_else() {
        String task = InstanceWire.path(staged.open());

        headerInvalid(wrong().post(task + ":invented"),
            "before the route: a verb not carried");
        headerInvalid(wrong().delete(collection()),
            "before the route: a method not carried");
        headerInvalid(wrong().get(InstanceWire.path(staged.instance() + ".99")),
            "before the address: a task that is not there");
        headerInvalid(wrong().get("/api/elsewhere/" + staged.selector() + "/1.1"),
            "before the scope: a scope the caller does not see");
        headerInvalid(wrong().contentType(ContentType.JSON).body("[not json")
                .post(task + CLAIM),
            "before the body: no JSON object");
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        headerInvalid(wrong().contentType(ContentType.JSON).body(Map.of("duration", "PT1H"))
                .post(task + CLAIM),
            "before the caller's part");
        headerInvalid(wrong().get("/api"),
            "on the base path itself, which no route takes");
        headerInvalid(wrong().get("/api/declaration"),
            "on the literal path of the declaration");
    }

    @Test
    void the_mcp_adapter_does_not_read_the_header() {
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("jsonrpc", "2.0");
        envelope.put("id", 1);
        envelope.put("method", "tools/call");
        envelope.put("params", Map.of("name", READ, "arguments",
            Map.of(ADDRESS, staged.open())));

        for (Headers headers : List.of(new Headers(new Header(HEADER, WRONG)),
                new Headers(new Header(HEADER, ASSISTANT), new Header(HEADER, ASSISTANT)))) {
            Response read = given().headers(headers).contentType(ContentType.JSON)
                .body(envelope).post("/mcp");
            assertThat(read.statusCode()).as("%s", headers).isEqualTo(200);
            assertThat(Mcp.answer(read)).as("%s", headers)
                .isEqualTo(Mcp.answer(Mcp.call(READ, Map.of(ADDRESS, staged.open()))));
        }
    }

    @Test
    void the_header_decides_nothing_but_the_names() {
        assertThat(concat(concat(CONSOLE_LACKS, EXECUTOR_LACKS), BOTH_HOLD))
            .as("the three lists name the thirty-nine calls of the catalogue, each once")
            .containsExactlyInAnyOrderElementsOf(WireCatalogue.verbs());
        Map<String, Object> before = WireStore.fingerprint();
        List<String> differing = new ArrayList<>();
        for (WireCatalogue.Call call : WireCatalogue.CALLS) {
            if (BOTH_HOLD.contains(call.verb())) {
                continue;
            }
            InstanceWire.as(identity, CONSOLE_LACKS.contains(call.verb())
                ? InstanceWire.CONSOLE : InstanceWire.EXECUTOR);
            Response without = WireRest.call(given(), call, staged.place(),
                WireCatalogue.complete(call, staged.place()));
            Response with = WireRest.call(assistant(), call, staged.place(),
                WireCatalogue.complete(call, staged.place()));

            assertThat(without.jsonPath().getString(REASON))
                .as("%s by a role without its permission: %s", call.verb(), without.asString())
                .isEqualTo("ROLE_INSUFFICIENT");
            assertThat(with.jsonPath().getString(ATTEMPTED)).as("the header changes the names")
                .isEqualTo(call.tool());
            if (!sameButTheNames(with, without)) {
                differing.add(call.verb() + ": " + with.asString() + " / " + without.asString());
            }
        }
        assertThat(differing).as("and nothing but the names").isEmpty();
        assertThat(WireStore.fingerprint()).as("none wrote").isEqualTo(before);
    }

    /**
     * A permission refusal under the header differs from the one without it
     * in {@code data.attempted} alone (C14.4, C6.2): the same status, the
     * same code, the same message, which names no call, and the same {@code
     * data} beside the name. Held for a create by the executor, refused
     * {@code ROLE_INSUFFICIENT}, and for a create, an update and a delete by a
     * caller with read permissions only, refused {@code SCOPE_READ_ONLY}.
     */
    @Test
    void a_permission_refusal_under_the_header_differs_in_the_name_of_the_call_alone() {
        List<String> differing = new ArrayList<>();
        InstanceWire.as(identity, InstanceWire.EXECUTOR);
        differing.addAll(apartFromTheName(List.of("create"), "ROLE_INSUFFICIENT"));
        InstanceWire.as(identity, SurfaceFixture.READER_ROLE);
        differing.addAll(apartFromTheName(List.of("create", "update", "delete"),
            "SCOPE_READ_ONLY"));
        assertThat(differing).as("the header changes the name under data.attempted and "
            + "nothing else of a permission refusal").isEmpty();
    }

    /** The calls named, each with and without the header: what differs beyond the name. */
    private List<String> apartFromTheName(List<String> verbs, String code) {
        List<String> differing = new ArrayList<>();
        for (WireCatalogue.Call call : WireCatalogue.CALLS) {
            if (!verbs.contains(call.verb())) {
                continue;
            }
            Response without = WireRest.call(given(), call, staged.place(),
                WireCatalogue.complete(call, staged.place()));
            Response with = WireRest.call(assistant(), call, staged.place(),
                WireCatalogue.complete(call, staged.place()));
            if (without.statusCode() != 403 || !code.equals(without.jsonPath().getString(REASON))
                    || with.statusCode() != 403 || !code.equals(with.jsonPath().getString(REASON))
                    || !call.verb().equals(without.jsonPath().getString(ATTEMPTED))
                    || !call.tool().equals(with.jsonPath().getString(ATTEMPTED))
                    || !withoutTheName(body(with)).equals(withoutTheName(body(without)))) {
                differing.add(call.verb() + ": " + with.asString() + " / " + without.asString());
            }
        }
        return differing;
    }

    /** A refusal without the name of its call under {@code data.attempted}. */
    @SuppressWarnings("unchecked")
    private static Map<String, Object> withoutTheName(Map<String, Object> refusal) {
        Map<String, Object> copy = new LinkedHashMap<>(refusal);
        if (copy.get("data") instanceof Map<?, ?> data) {
            Map<String, Object> rest = new LinkedHashMap<>((Map<String, Object>) data);
            rest.remove("attempted");
            copy.put("data", rest);
        }
        return copy;
    }

    // -----------------------------------------------------------------------

    private static RequestSpecification assistant() {
        return given().header(HEADER, ASSISTANT);
    }

    /**
     * The complete call with an invented argument: in the query of a read and
     * a delete, which carry no body, and in the body of every other.
     */
    private Response invented(RequestSpecification request, WireCatalogue.Call call) {
        Map<String, Object> arguments = new LinkedHashMap<>(
            WireCatalogue.complete(call, staged.place()));
        if ("GET".equals(call.method()) || "DELETE".equals(call.method())) {
            return WireRest.call(request.queryParam(INVENTED, 1), call, staged.place(),
                arguments);
        }
        arguments.put(INVENTED, 1);
        return WireRest.call(request, call, staged.place(), arguments);
    }

    /** The same status, and the same body once the prefix of the assistant names is taken out. */
    private static boolean sameButTheNames(Response with, Response without) {
        return with.statusCode() == without.statusCode()
            && with.asString().replace(WireCatalogue.PREFIX, "").equals(without.asString());
    }

    private static List<String> concat(List<String> first, List<String> second) {
        List<String> all = new ArrayList<>(first);
        all.addAll(second);
        return all;
    }

    private static RequestSpecification wrong() {
        return given().header(HEADER, WRONG);
    }

    /** {@code HEADER_INVALID} 400: the header and its one value named, and no data. */
    private static void headerInvalid(Response refused, String what) {
        assertThat(refused.statusCode()).as(what).isEqualTo(400);
        assertThat(refused.jsonPath().getString(REASON)).as(what).isEqualTo("HEADER_INVALID");
        assertThat(refused.jsonPath().getString("message")).as(what)
            .contains(HEADER).contains(ASSISTANT);
        assertThat(body(refused)).as(what + ": no data").doesNotContainKey("data");
    }

    private static Map<String, Object> body(Response response) {
        return response.jsonPath().getMap("$");
    }

    /** The collection of the planted selector. */
    private String collection() {
        return "/api/" + staged.place().scope() + "/" + staged.selector();
    }

    /** The body of a create in the running instance. */
    private Map<String, Object> draft() {
        return Map.of("parent", staged.instance(), FIELDS, Map.of("title", "the header's draft"));
    }

    /**
     * An answer with what names the task set aside: its address, its token,
     * and its sub-position in the instance.
     */
    private static Map<String, Object> apartFromTheTask(Map<String, Object> answer) {
        Map<String, Object> rest = new LinkedHashMap<>(answer);
        assertThat(rest.remove(ADDRESS)).isNotNull();
        assertThat(rest.remove(TOKEN)).isNotNull();
        @SuppressWarnings("unchecked")
        Map<String, Object> fields = new LinkedHashMap<>((Map<String, Object>) rest.get(FIELDS));
        assertThat(fields.remove("sub")).as("the sub-position of the task").isNotNull();
        rest.put(FIELDS, fields);
        return rest;
    }
}
