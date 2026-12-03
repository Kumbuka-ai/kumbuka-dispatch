/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import ai.kumbuka.dispatch.adapter.mcp.McpAdapter;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.arc.Arc;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.test.security.TestIdentityAssociation;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The service built with {@code kumbuka.local-mcp.enabled=false}: it starts,
 * the assistant surface is not in the application, and REST answers as it
 * does with the surface on, for every call of the catalogue.
 *
 * <p>The switch is a build property, so the classes it governs are left out of
 * the application rather than refusing at runtime: {@code /mcp} finds no route.
 * What REST is held to here is what the build with the surface on answers,
 * written in the test: a create without a parent answers its task {@code .1}
 * as a draft under {@code Location}, its read answers the title and offers
 * {@code send}; a call the state does not admit is {@code TRANSITION_REFUSED}
 * with the calls open; and each of the thirty-seven calls of the catalogue of
 * REA-0010 ({@link ProbeCatalogue}) has its route in this build and refuses an
 * argument it does not declare by its own name, without writing.
 *
 * <p>With {@code Kumbuka-Surface: assistant} REST answers in the vocabulary of
 * the assistant surface here too: that vocabulary belongs to the call, not to
 * the adapter this build leaves out.
 *
 * <p>Red probes, observed: without the annotation on {@link McpAdapter},
 * {@code /mcp} answers and this class turns red; with the annotation on the
 * router both surfaces share, REST loses it and this class turns red.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
@TestProfile(LocalMcpOffIT.Off.class)
class LocalMcpOffIT {

    private static final String UNDECLARED = "zz_invented_3307";
    private static final String NEXT_CALLS = "next.call";

    /** The build without the service's own assistant surface. */
    public static class Off implements QuarkusTestProfile {

        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("kumbuka.local-mcp.enabled", "false");
        }
    }

    @Inject TestIdentityAssociation identity;

    private String selector;

    @BeforeEach
    void stage() {
        SurfaceFixture.stage();
        SurfaceFixture.asBoth(identity);
        selector = TaskWire.plant("mcp-off", "review").selector();
    }

    @Test
    void the_assistant_surface_is_not_in_the_application() {
        Response rpc = given().contentType(ContentType.JSON)
            .body(Map.of("jsonrpc", "2.0", "id", 1, "method", "tools/list"))
            .post("/mcp");
        assertThat(rpc.statusCode()).as("no route serves /mcp").isEqualTo(404);
        assertThat(given().get("/mcp/declaration").statusCode()).isEqualTo(404);

        assertThat(Arc.container().instance(McpAdapter.class).isAvailable())
            .as("the resource is not a bean of this build").isFalse();
        assertThat(Arc.container().instance(DeclarationGuard.class).isAvailable())
            .as("the start-up guard of the declaration stays: REST serves the declaration "
                + "in this build too (C5.1, C5.6)").isTrue();
        assertThat(Arc.container().instance(VerbSurface.class).isAvailable())
            .as("the verb surface both adapters call stays").isTrue();
    }

    @Test
    void a_write_and_a_read_over_rest_answer_as_with_the_surface_on() {
        Response created = create("without mcp");
        assertThat(created.statusCode()).as(created.asString()).isEqualTo(201);
        String task = created.jsonPath().getString(InstanceWire.ADDRESS);
        assertThat(task).as("a create without a parent answers the first task of the "
            + "instance it starts").endsWith("/1.1");
        assertThat(created.header("Location")).endsWith(InstanceWire.path(task));
        assertThat(created.jsonPath().getString("fields.state")).isEqualTo("draft");

        Response read = given().get(InstanceWire.path(task));
        assertThat(read.statusCode()).isEqualTo(200);
        assertThat(read.jsonPath().getString("fields.title")).isEqualTo("without mcp");
        assertThat(read.jsonPath().getList(NEXT_CALLS)).contains("send");
    }

    @Test
    void with_the_header_rest_names_the_assistant_tools_though_there_is_no_mcp() {
        String task = create("named for the assistant").jsonPath()
            .getString(InstanceWire.ADDRESS);

        Response read = given().header(ProbeCatalogue.SURFACE_HEADER, ProbeCatalogue.ASSISTANT)
            .get(InstanceWire.path(task));
        assertThat(read.statusCode()).isEqualTo(200);
        assertThat(read.jsonPath().getList(NEXT_CALLS, String.class))
            .contains("dispatch_send")
            .allMatch(call -> call.startsWith(ProcessVerb.PREFIX));

        Response refused = given().header(ProbeCatalogue.SURFACE_HEADER, ProbeCatalogue.ASSISTANT)
            .contentType(ContentType.JSON)
            .post(InstanceWire.path(task) + ":claim");
        assertThat(refused.jsonPath().getString(InstanceWire.REASON))
            .as("a draft is not taken up: %s", refused.asString())
            .isEqualTo(InstanceWire.TRANSITION_REFUSED);
        assertThat(refused.jsonPath().getString("message")).contains("dispatch_claim");
        assertThat(refused.jsonPath().getList("data.next.call", String.class))
            .isNotEmpty().allMatch(call -> call.startsWith(ProcessVerb.PREFIX));
    }

    /**
     * Every call of the catalogue has its route in this build, and refuses an
     * undeclared argument by its own name: one at the top level of the body
     * where its route takes a body, one in the query where it takes none.
     */
    @Test
    void an_undeclared_argument_is_refused_by_name_as_with_the_surface_on() {
        Map<String, String> before = ProbeStore.fingerprint();
        for (ProbeCatalogue.Call call : ProbeCatalogue.all()) {
            for (boolean assistant : new boolean[] {false, true}) {
                String name = assistant ? call.tool() : call.name();
                Response refused = undeclared(call, assistant);

                assertThat(refused.statusCode()).as("%s: %s", name, refused.asString())
                    .isEqualTo(400);
                assertThat(refused.jsonPath().getString(InstanceWire.REASON)).as(name)
                    .isEqualTo("ARGUMENT_UNKNOWN");
                assertThat(refused.jsonPath().getString("data.attempted"))
                    .as("the refusal names the call in the vocabulary the caller asked for")
                    .isEqualTo(name);
                assertThat(refused.jsonPath().getList("data.accepts")).as(name).isNotNull();
                assertThat(refused.asString()).as(name).doesNotContain(UNDECLARED);
            }
        }
        assertThat(ProbeStore.fingerprint()).as("and it wrote nothing").isEqualTo(before);
    }

    /** A create without a parent over REST, of the planted selector, with a title alone. */
    private Response create(String title) {
        return given().contentType(ContentType.JSON)
            .body(Map.of(InstanceWire.FIELDS, Map.of("title", title)))
            .post("/api/" + SurfaceFixture.SCOPE + "/" + selector);
    }

    /** A call's REST request with one undeclared argument, in the body or in the query. */
    private Response undeclared(ProbeCatalogue.Call call, boolean assistant) {
        RequestSpecification request = ProbeCatalogue.restRequest(call, SurfaceFixture.SCOPE,
            selector);
        if (assistant) {
            request = request.header(ProbeCatalogue.SURFACE_HEADER, ProbeCatalogue.ASSISTANT);
        }
        if (call.takesABody()) {
            Map<String, Object> body = new LinkedHashMap<>(call.top());
            Object fields = ProbeCatalogue.arguments(call, SurfaceFixture.SCOPE, selector)
                .get(InstanceWire.FIELDS);
            if (fields != null) {
                body.put(InstanceWire.FIELDS, fields);
            }
            body.put(UNDECLARED, 1);
            request = request.body(body);
        } else {
            request = request.queryParam(UNDECLARED, 1);
        }
        return request.request(call.method(), ProbeCatalogue.path(call, SurfaceFixture.SCOPE,
            selector));
    }
}
