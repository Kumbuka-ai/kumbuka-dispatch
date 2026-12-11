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
import io.restassured.specification.RequestSpecification;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every surface refuses an argument it does not declare, at every depth, with
 * {@code ARGUMENT_UNKNOWN}; nothing is dropped silently (C7.8).
 *
 * <p>Every call of the catalogue of REA-0010 and REA-0026, thirty-nine, as {@link
 * ProbeCatalogue} writes them with arguments that pass their form check: on
 * the assistant surface an undeclared member at the top level and one inside
 * {@code fields}; on REST one in the query, and for a call whose route takes a
 * body ({@code POST}, {@code PATCH}) one at the top level of the body and one
 * inside its {@code fields}. For a call that declares no {@code fields}, the
 * member {@code fields} is itself undeclared and is refused as such. Below
 * {@code fields}, the members of the objects a call takes in a list are probed
 * on both surfaces: a question and an option of {@code ask}, an entry of the
 * answers of {@code answer}, and a report on a criterion of {@code deliver}.
 * The undeclared name is a marker no declaration holds, and the refusal must
 * not repeat it (DEC-0043 R19), and names what is accepted under {@code
 * data.accepts} (the shared code table). No refused request writes anything:
 * every row of every table of the schema is the same after them.
 *
 * <p>The calls are written in the test tree, never read from the service;
 * that they are the calls the service declares is checked against the served
 * tool list.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class UnknownArgumentIT {

    /** A name no declaration holds; the refusal names what is accepted, never this. */
    private static final String UNDECLARED = "zz_undeclared_7781";

    private static final String UNKNOWN = "ARGUMENT_UNKNOWN";
    private static final String MCP = "mcp";
    private static final String REST = "rest";
    private static final String FIELDS = InstanceWire.FIELDS;
    private static final String INSIDE_FIELDS = "inside fields";

    @Inject TestIdentityAssociation identity;

    /** A selector with a seeded version, so a filter under {@code fields} has controls to name. */
    private String selector;

    @BeforeEach
    void stage() {
        SurfaceFixture.stage();
        SurfaceFixture.asBoth(identity);
        selector = TaskWire.plant("unknown-argument", "review").selector();
    }

    /**
     * One request, as the check reads its answer.
     *
     * @param reason  the refusal's code; absent where the call was answered
     * @param accepts whether the refusal carries what the call accepts, {@code data.accepts}
     */
    record Observed(String surface, String call, String where, @Nullable String reason,
                    boolean accepts, String body) {
    }

    /**
     * Every request not refused as {@code ARGUMENT_UNKNOWN}, refused without
     * {@code data.accepts}, or refused with the undeclared name repeated;
     * empty where every one was refused as it should be.
     */
    static List<String> offences(List<Observed> observed) {
        List<String> found = new ArrayList<>();
        for (Observed one : observed) {
            String at = one.surface() + " " + one.call() + " (" + one.where() + ")";
            if (!UNKNOWN.equals(one.reason())) {
                found.add(at + ": " + (one.reason() == null ? "answered" : one.reason()));
            } else if (one.body().contains(UNDECLARED)) {
                found.add(at + ": repeats the undeclared name");
            } else if (!one.accepts()) {
                found.add(at + ": carries no accepts");
            }
        }
        return found;
    }

    @Test
    void the_specification_names_every_call_of_the_tool_list() {
        List<String> tools = Mcp.rpc("tools/list", Map.of())
            .jsonPath().getList("result.tools.name", String.class);
        assertThat(ProbeCatalogue.all().stream().map(ProbeCatalogue.Call::tool).toList())
            .as("the calls probed below are the thirty-nine of the catalogue, and every call "
                + "the service declares")
            .hasSize(39)
            .containsExactlyInAnyOrderElementsOf(tools);
    }

    @Test
    void every_call_refuses_an_undeclared_argument_on_both_surfaces_at_every_depth() {
        Map<String, String> before = ProbeStore.fingerprint();
        List<Observed> observed = new ArrayList<>();

        for (ProbeCatalogue.Call call : ProbeCatalogue.all()) {
            observed.addAll(overMcp(call));
            observed.addAll(overRest(call));
        }
        observed.addAll(nested());

        assertThat(observed).as("every call was probed").hasSizeGreaterThan(150);
        assertThat(offences(observed))
            .as("an undeclared argument is refused as ARGUMENT_UNKNOWN on every call, both "
                + "surfaces, at the top level, inside fields and below; nothing is dropped "
                + "(C7.8)")
            .isEmpty();
        assertThat(ProbeStore.fingerprint()).as("no refused request wrote anything")
            .isEqualTo(before);
    }

    /** The red state, observed on every build: each kind of offence is reported. */
    @Test
    void the_checks_report_each_offence_they_exist_for() {
        assertThat(offences(List.of(
                new Observed(MCP, "dispatch_read", "top level", null, false, "{}"),
                new Observed(REST, "update", "body, inside fields", "ARGUMENT_INVALID", true,
                    "{}"),
                new Observed(REST, "query", "query", UNKNOWN, true,
                    "{\"offenders\":[\"" + UNDECLARED + "\"]}"),
                new Observed(REST, "claim", "query", UNKNOWN, false, "{}"),
                new Observed(MCP, "dispatch_create", INSIDE_FIELDS, UNKNOWN, true,
                    "{\"accepts\":[\"fields.title\"]}"))))
            .as("RED STATE, observed: an undeclared argument dropped and the call answered, "
                + "one refused under another code, a refusal repeating the name, and one "
                + "without data.accepts")
            .containsExactly("mcp dispatch_read (top level): answered",
                "rest update (body, inside fields): ARGUMENT_INVALID",
                "rest query (query): repeats the undeclared name",
                "rest claim (query): carries no accepts");
    }

    /** The two probes of a call on the assistant surface. */
    private List<Observed> overMcp(ProbeCatalogue.Call call) {
        Map<String, Object> arguments = ProbeCatalogue.arguments(call, SurfaceFixture.SCOPE,
            selector);
        Map<String, Object> top = new LinkedHashMap<>(arguments);
        top.put(UNDECLARED, "x");
        Map<String, Object> inside = new LinkedHashMap<>(arguments);
        inside.put(FIELDS, with(fieldsOf(arguments), UNDECLARED, "x"));
        return List.of(mcp(call.tool(), "top level", top), mcp(call.tool(), INSIDE_FIELDS,
            inside));
    }

    /** The probes of a call on REST: the query, and the body where its route takes one. */
    private List<Observed> overRest(ProbeCatalogue.Call call) {
        String path = ProbeCatalogue.path(call, SurfaceFixture.SCOPE, selector);
        List<Observed> observed = new ArrayList<>();
        observed.add(rest(call.name(), "query", request(call).queryParam(UNDECLARED, "x"),
            call.method(), path));
        if (call.top().containsKey("object")) {
            observed.add(rest(call.name(), "query, inside fields",
                request(call).queryParam(FIELDS + "." + UNDECLARED, "x"), call.method(), path));
        }
        if (call.takesABody()) {
            Map<String, Object> body = body(call);
            Map<String, Object> top = new LinkedHashMap<>(body);
            top.put(UNDECLARED, "x");
            Map<String, Object> inside = new LinkedHashMap<>(body);
            inside.put(FIELDS, with(fieldsOf(body), UNDECLARED, "x"));
            observed.add(rest(call.name(), "body, top level", request(call).body(top),
                call.method(), path));
            observed.add(rest(call.name(), "body, inside fields", request(call).body(inside),
                call.method(), path));
        }
        return observed;
    }

    /**
     * The members of the objects a call takes in a list under {@code fields},
     * each with an undeclared member beside the declared ones, on both
     * surfaces.
     */
    private List<Observed> nested() {
        Map<String, Object> option = Map.of("id", "a", "label", "A");
        Map<String, Object> question = Map.of("id", "q1", "text", "Which one?",
            "selection", "one", "required", true, "free_text", "not_allowed",
            "options", List.of(option, Map.of("id", "b", "label", "B")));
        Map<String, Object> deeper = new LinkedHashMap<>(question);
        deeper.put("options", List.of(with(option, UNDECLARED, "x"),
            Map.of("id", "b", "label", "B")));
        Map<String, Map<String, Object>> probes = new LinkedHashMap<>();
        probes.put("ask: a question", Map.of("questions", List.of(with(question, UNDECLARED,
            "x"))));
        probes.put("ask: an option", Map.of("questions", List.of(deeper)));
        probes.put("answer: an answer", Map.of("outcome", "answered", "answers",
            List.of(Map.of("question", "q1", "options", List.of("a"), UNDECLARED, "x"))));
        probes.put("deliver: a criterion", Map.of("text", "the return", "criteria",
            List.of(Map.of("criterion", "c1", "status", "met", UNDECLARED, "x"))));

        List<Observed> observed = new ArrayList<>();
        probes.forEach((where, fields) -> {
            ProbeCatalogue.Call call = ProbeCatalogue.all().stream()
                .filter(c -> where.startsWith(c.name() + ":")).findFirst().orElseThrow();
            Map<String, Object> arguments = new LinkedHashMap<>(ProbeCatalogue.arguments(call,
                SurfaceFixture.SCOPE, selector));
            arguments.put(FIELDS, fields);
            observed.add(mcp(call.tool(), where, arguments));
            Map<String, Object> body = new LinkedHashMap<>(body(call));
            body.put(FIELDS, fields);
            observed.add(rest(call.name(), where, request(call).body(body), call.method(),
                ProbeCatalogue.path(call, SurfaceFixture.SCOPE, selector)));
        });
        return observed;
    }

    /** The REST request of a call in the probing scope and the planted selector. */
    private RequestSpecification request(ProbeCatalogue.Call call) {
        return ProbeCatalogue.restRequest(call, SurfaceFixture.SCOPE, selector);
    }

    /** The body of a call's REST request: its own arguments and its fields. */
    private Map<String, Object> body(ProbeCatalogue.Call call) {
        Map<String, Object> body = new LinkedHashMap<>(call.top());
        Map<String, Object> arguments = ProbeCatalogue.arguments(call, SurfaceFixture.SCOPE,
            selector);
        if (arguments.containsKey(FIELDS)) {
            body.put(FIELDS, arguments.get(FIELDS));
        }
        return body;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> fieldsOf(Map<String, Object> arguments) {
        Object fields = arguments.get(FIELDS);
        return fields == null ? Map.of() : (Map<String, Object>) fields;
    }

    private static Observed mcp(String tool, String where, Map<String, Object> arguments) {
        ProbeCatalogue.Seen seen = ProbeCatalogue.seenOnMcp(tool, Mcp.call(tool, arguments));
        return observed(MCP, where, seen);
    }

    private static Observed rest(String call, String where, RequestSpecification request,
                                 String method, String path) {
        ProbeCatalogue.Seen seen = ProbeCatalogue.seenOnRest(call, request.request(method, path));
        return observed(REST, where, seen);
    }

    private static Observed observed(String surface, String where, ProbeCatalogue.Seen seen) {
        return new Observed(surface, seen.call(), where, seen.reason(),
            seen.data() != null && seen.data().get("accepts") instanceof List<?>,
            seen.body());
    }

    private static Map<String, Object> with(Map<String, Object> target, String name,
                                            Object value) {
        Map<String, Object> arguments = new LinkedHashMap<>(target);
        arguments.put(name, value);
        return arguments;
    }
}
