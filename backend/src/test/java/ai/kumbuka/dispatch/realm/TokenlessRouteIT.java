/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.realm;

import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The two routes without a token the conformance kit does not call: the
 * health root {@code /q/health} answers, and {@code POST /mcp} answers the
 * bare challenge of the security layer (C15.1, C15.4). The kit's {@code
 * wire.HealthAndWhoamiProbe} calls liveness, readiness and whoami.
 *
 * <p>Run with the bearer tenant on, against the tenant realm, so that "without
 * a token" means what it means in a deployment.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
@QuarkusTestResource(value = TwoRealmKeycloakResource.class, restrictToAnnotatedClass = true)
@TestProfile(RealmBoundProfile.class)
class TokenlessRouteIT {

    @Test
    void the_health_root_answers_without_a_token() {
        Response answer = given().when().get("/q/health/absent");
        assertThat(answer.statusCode()).as("GET /q/health without a token: %s", answer.asString())
            .isEqualTo(200);
    }

    @Test
    void mcp_without_a_token_answers_a_bare_401() {
        Response answer = given().header("Authorization", "Bearer " + RealmBindingIT.tokenFrom(
                RealmBindingIT.issuer(TwoRealmKeycloakResource.TENANT_ISSUER_KEY),
                TwoRealmKeycloakResource.TENANT_USER)).contentType(ContentType.JSON)
            .body(Map.of("jsonrpc", "2.0", "id", 1, "method", "tools/list"))
            .when().post("/mcp");
        assertThat(answer.statusCode()).as("POST /mcp without a token").isEqualTo(401);
        assertThat(answer.asString())
            .as("the challenge alone: no refusal envelope and no answer of the protocol")
            .doesNotContain("\"reason\"")
            .doesNotContain("jsonrpc");
    }
}
