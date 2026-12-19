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

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The words this service answers a {@code POST /mcp} whose body is no JSON
 * with: the JSON-RPC parse error -32700 (C12.5) and the message the changelog
 * quotes. The form of that answer -- 200, {@code id} null, nothing of the body
 * repeated -- is the conformance kit's; the wording is this service's own.
 *
 * <p>The expected text is written here from the changelog, never read from the
 * message bundle it is served from.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class McpParseErrorTextIT {

    /** The message of the changelog's entry for a body that is no JSON. */
    private static final String CHANGELOG_TEXT =
        "the request has to be JSON text; send a JSON-RPC 2.0 envelope as JSON";

    @Inject TestIdentityAssociation identity;

    @BeforeEach
    void stage() {
        WireStore.asBoth(identity);
    }

    @Test
    void a_body_that_is_no_json_is_answered_with_the_changelogs_words() {
        Response answer = given().contentType(ContentType.JSON).body("{ not json")
            .post("/mcp");

        assertThat(answer.statusCode()).as(answer.asString()).isEqualTo(200);
        assertThat(answer.jsonPath().getInt("error.code")).as("the JSON-RPC parse error")
            .isEqualTo(-32700);
        assertThat(answer.jsonPath().getString("error.message"))
            .as("the message, word for word as the changelog states it")
            .isEqualTo(CHANGELOG_TEXT);
    }
}
