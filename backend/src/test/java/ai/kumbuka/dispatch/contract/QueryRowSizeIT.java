/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.contract;

import ai.kumbuka.dispatch.surface.InstanceWire;
import ai.kumbuka.dispatch.surface.ReadWire;
import ai.kumbuka.dispatch.surface.SurfaceFixture;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestIdentityAssociation;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * A measurement, not a gate: the size of a {@code dispatch_query} page of 50
 * tasks, per row, on both surfaces.
 *
 * <p>Every row carries the head of its task as a call on it answers it, with
 * every {@code next} step and its description. Which members a row carries is
 * the catalogue's to fix; this records the size and changes nothing. The
 * numbers are written to the test output; the only assertion is that the page
 * measured is the page of 50 it claims to be.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class QueryRowSizeIT {

    private static final int ROWS = 50;
    private static final String APPARATUS = "measured";
    private static final Logger MEASURED = Logger.getLogger(QueryRowSizeIT.class.getName());

    @Inject TestIdentityAssociation identity;

    private String selector;

    @BeforeEach
    void stage() {
        ReadWire.stage();
        SurfaceFixture.asConsole(identity);
        selector = ReadWire.plant("row-size");
    }

    @Test
    void a_page_of_fifty_rows_is_measured_per_row() {
        String instance = String.valueOf(ReadWire.started(selector, Map.of("title", "measured"))
            .get(InstanceWire.ADDRESS));
        for (int i = 0; i < ROWS; i++) {
            ReadWire.sent(selector, instance, Map.of("title", "measured task " + i,
                "apparatus", APPARATUS));
        }
        Map<String, Object> query = new LinkedHashMap<>();
        query.put("scope", InstanceWire.SLUG);
        query.put("selector", selector);
        query.put("apparatus", APPARATUS);
        query.put("page_size", ROWS);

        Response overMcp = InstanceWire.mcp("dispatch_query", query);
        Map<String, Object> page = InstanceWire.answer(overMcp);
        List<?> mcpRows = (List<?>) page.get("objects");
        Response overRest = given().queryParam("apparatus", APPARATUS)
            .queryParam("page_size", ROWS).get("/api/" + InstanceWire.SLUG + "/" + selector);
        assertThat(overRest.statusCode()).as(overRest.asString()).isEqualTo(200);
        List<?> restRows = overRest.jsonPath().getList("objects");

        assertThat(mcpRows).as("the page measured holds %d rows", ROWS).hasSize(ROWS);
        assertThat(restRows).hasSize(ROWS);

        int mcpBytes = overMcp.asString().getBytes(StandardCharsets.UTF_8).length;
        int restBytes = overRest.asString().getBytes(StandardCharsets.UTF_8).length;
        MEASURED.log(Level.INFO, "query page measurement: MCP tools/call response {0} bytes for "
                + "{1} rows, {2} bytes per row (structuredContent as text {3} characters)",
            new Object[] {mcpBytes, ROWS, mcpBytes / ROWS, page.toString().length()});
        MEASURED.log(Level.INFO, "query page measurement: REST query response {0} bytes for {1} "
            + "rows, {2} bytes per row", new Object[] {restBytes, ROWS, restBytes / ROWS});
    }
}
