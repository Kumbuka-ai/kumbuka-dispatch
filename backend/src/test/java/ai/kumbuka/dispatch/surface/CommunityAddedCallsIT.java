/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import ai.kumbuka.dispatch.platform.PlatformFixture;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestIdentityAssociation;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The community build adds no call to an instance (REA-0029 D12 (3)): its
 * declaration, its tool list, its routes and {@code next} are those of the
 * core alone, as on main before the part existed (R1, R9).
 *
 * <p>The expectations are written here from the state before the part: the
 * version of the declaration is the one the release 0.19.0 published as its
 * artefact {@code ai.kumbuka:kumbuka-dispatch:0.19.0:json:declaration}, which
 * main served unchanged up to this change, since no source of the declaration
 * changed after that release; the calls and the routes are the catalogue's.
 * The name of the double's call stands for any call a part could add.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class CommunityAddedCallsIT {

    /** The version of the declaration main served before the part (release 0.19.0). */
    static final String MAIN_DECLARATION_VERSION =
        "sha256:446bf2388731b0defae2983a914f2597ba438b9cffd0c70dcb534d1d9f0c1a95";

    /** The thirty-nine calls of the core, by their names on REST, in the declaration's order. */
    private static final List<String> CORE_CALLS = List.of("read_definition", "start",
        "conclude", "instance_withdraw", "reference_attach", "reference_detach", "create",
        "update", "delete", "send", "claim", "renew", "release", "defer", "hold", "resume",
        "fail", "reject", "withdraw", "ask", "answer", "deliver", "rework", "accept", "read",
        "read_text", "read_own_text", "read_free_fields", "read_trace", "query", "annotate",
        "relate", "unrelate", "tag_attach", "tag_detach", "appendix_attach", "read_appendices",
        "define", "activate");

    /** The calls carried at the address of a task or an instance, as a refused verb lists them. */
    private static final List<String> ITEM_CALLS = List.of("conclude", "instance_withdraw",
        "reference_attach", "reference_detach", "update", "delete", "send", "claim", "renew",
        "release", "defer", "hold", "resume", "fail", "reject", "withdraw", "ask", "answer",
        "deliver", "rework", "accept", "read", "read_text", "read_own_text",
        "read_free_fields", "read_trace", "read_appendices", "annotate", "relate", "unrelate",
        "tag_attach", "tag_detach", "appendix_attach");

    private static final String CALL = ReplacedAddedCalls.CALL;
    private static final String TOOL = "dispatch_" + CALL;

    @Inject TestIdentityAssociation identity;

    @BeforeEach
    void stage() {
        PlatformFixture.grantDirectoryAccess();
        InstanceWire.as(identity, InstanceWire.CONSOLE);
    }

    /** R1, R9: the declaration is byte for byte the one main served: the same version. */
    @Test
    void the_declaration_is_the_one_main_served() {
        Response declaration = given().get("/api/declaration");
        assertThat(declaration.jsonPath().getString("version"))
            .isEqualTo(MAIN_DECLARATION_VERSION);
        assertThat(declaration.jsonPath().getList("calls.rest_name", String.class))
            .isEqualTo(CORE_CALLS);
    }

    /** R9: the tool list carries the core's tools alone, and an added name is an unknown tool. */
    @Test
    void the_tool_list_carries_the_core_calls_alone() {
        assertThat(InstanceWire.rpc("tools/list", Map.of()).jsonPath()
                .getList("result.tools.name", String.class))
            .isEqualTo(CORE_CALLS.stream().map(call -> "dispatch_" + call).toList());

        Response unknown = InstanceWire.mcp(TOOL, Map.of("address", "dispatch://x/y/1"));
        assertThat(unknown.jsonPath().getInt("error.code")).isEqualTo(-32602);
        assertThat(unknown.jsonPath().getList("error.data.accepts", String.class))
            .isEqualTo(CORE_CALLS.stream().map(call -> "dispatch_" + call).toList());
    }

    /**
     * R9: no route takes the name of an added call: at the address of an
     * instance it is a verb the address does not carry, answered with the
     * calls it carries; and {@code next} of a running instance names the
     * core's calls alone.
     */
    @Test
    void the_routes_and_next_carry_the_core_calls_alone() {
        String address = InstanceWire.started(InstanceWire.plant("community-added").selector());

        Response refused = given().contentType(ContentType.JSON)
            .body(Map.of("fields", Map.of(ReplacedAddedCalls.FIELD, "x")))
            .post(InstanceWire.path(address) + ":" + CALL);
        assertThat(refused.statusCode()).isEqualTo(405);
        assertThat(refused.jsonPath().getString("reason")).isEqualTo("VERB_NOT_CARRIED");
        assertThat(refused.jsonPath().getList("data.accepts", String.class))
            .isEqualTo(ITEM_CALLS);

        assertThat(given().get(InstanceWire.path(address)).jsonPath()
                .getList("next.call", String.class))
            .containsExactly("conclude", "instance_withdraw", "reference_attach",
                "reference_detach");
    }
}
