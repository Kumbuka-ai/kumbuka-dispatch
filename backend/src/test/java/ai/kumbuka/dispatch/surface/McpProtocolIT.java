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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The MCP adapter speaks the protocol the contract fixes (C4.1 to C4.5).
 *
 * <p>JSON-RPC 2.0 at {@code POST /mcp}, protocol {@code 2025-06-18}; the methods
 * {@code initialize}, {@code ping}, {@code tools/list} and {@code tools/call};
 * a notification acknowledged with 202. {@code tools/list} is the declaration:
 * its names are the identities {@code GET /api/declaration} publishes, in its
 * order, and they are the thirty-nine calls of the catalogue of REA-0010 step
 * 5, each of which a {@code tools/call} reaches. An unknown tool is the
 * protocol's -32602 with the declared tool names under {@code
 * error.data.accepts} and no part of the name that arrived; an unknown method
 * is -32601. A refused call is a tool result with {@code
 * isError}. {@code serverInfo.version} is the version the POM builds.
 *
 * <p>The expectations are read from outside the service: the POM's version
 * from the POM, the identities from the served declaration, the thirty-nine
 * calls from {@link WireCatalogue}, written from the catalogue, the codes from
 * the MCP specification.
 *
 * <p>RED STATE, observed 2026-10-16 against the adapter before this change
 * (the tree of the guards' commit, with this class copied in): {@code ping}
 * answered no result, an unknown tool answered no protocol error, and {@code
 * serverInfo.version} was {@code 0.5.0} under a POM of {@code 0.4.1-SNAPSHOT}.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class McpProtocolIT {

    private static final String MARKER = "zzecho5521";

    private static final String ERROR_CODE = "error.code";
    private static final String POM = "pom.xml";
    private static final String RESULT = "result";
    private static final String TOOL_NAMES = "result.tools.name";
    private static final String TOOLS_LIST = "tools/list";
    @Inject TestIdentityAssociation identity;

    private WireStore.Staged staged;

    @BeforeEach
    void stage() {
        staged = WireStore.stage(identity, "protocol");
    }

    @Test
    void initialize_names_the_protocol_and_the_version_the_build_carries() throws IOException {
        Response answer = Mcp.rpc("initialize", Map.of());
        assertThat(answer.jsonPath().getString("jsonrpc")).isEqualTo("2.0");
        assertThat(answer.jsonPath().getString("result.protocolVersion")).isEqualTo("2025-06-18");
        assertThat(answer.jsonPath().getString("result.serverInfo.version"))
            .as("serverInfo.version is the POM's version, read from the build (C4.5)")
            .isEqualTo(pomVersion());
        assertThat(answer.jsonPath().getMap("result.capabilities")).containsKey("tools");
    }

    @Test
    void ping_answers_an_empty_result() {
        Response answer = Mcp.rpc("ping", Map.of());
        assertThat(answer.jsonPath().getMap(RESULT)).as("C4.1: ping answers {}").isEmpty();
        assertThat(answer.jsonPath().getMap("$")).doesNotContainKey("error");
    }

    @Test
    void the_tool_list_is_the_declaration() {
        List<String> tools = Mcp.rpc(TOOLS_LIST, Map.of())
            .jsonPath().getList(TOOL_NAMES, String.class);
        List<String> identities = given().get("/api/declaration")
            .jsonPath().getList("calls.identity", String.class);
        assertThat(tools)
            .as("tools/list is generated from the declaration, one tool per call under its "
                + "identity, in its order (C4.2, ADR-0039)")
            .isEqualTo(identities);
    }

    @Test
    void the_tool_list_is_the_thirty_nine_calls_of_the_catalogue() {
        assertThat(Mcp.rpc(TOOLS_LIST, Map.of()).jsonPath()
                .getList(TOOL_NAMES, String.class))
            .as("one tool per call of the catalogues of REA-0010 step 5 and REA-0026 S4, "
                + "written in WireCatalogue, nothing missing and nothing extra")
            .hasSize(39)
            .containsExactlyInAnyOrderElementsOf(WireCatalogue.tools());
    }

    /**
     * Every one of the thirty-nine tools, called without an argument, is
     * answered inside the protocol: a tool result marked as an error with the
     * envelope, and never a protocol error, which would say the tool is
     * listed and no call reaches it (C4.2, C4.4).
     */
    @Test
    void every_call_of_the_catalogue_is_answered_as_a_tool_result() {
        for (String tool : WireCatalogue.tools()) {
            Response answer = Mcp.call(tool, Map.of());
            assertThat(answer.jsonPath().getMap("$")).as(tool).doesNotContainKey("error");
            assertThat(answer.jsonPath().getBoolean("result.isError")).as(tool).isTrue();
            assertThat(answer.jsonPath().getString("result.structuredContent.reason"))
                .as("%s without its arguments is refused for the one it misses first", tool)
                .isEqualTo("ARGUMENT_MISSING");
        }
    }

    /**
     * No tool schema enumerates an argument's values and leaves out a declared
     * one (C4.7): the check of {@code ToolSchemaProjectionTest}, which observes
     * it red on planted omissions, run against what the service serves.
     */
    @Test
    void every_enumeration_of_the_tool_list_carries_every_declared_value() {
        List<Map<String, Object>> tools = Mcp.rpc(TOOLS_LIST, Map.of())
            .jsonPath().getList("result.tools");
        Map<String, Object> declaration = given().get("/api/declaration").jsonPath().getMap("$");
        assertThat(ai.kumbuka.dispatch.architecture.ToolSchemaProjectionTest
                .omissions(declaration, tools))
            .as("every value the declaration declares for an argument is accepted on the "
                + "assistant surface (C4.7)")
            .isEmpty();
    }

    @Test
    void an_unknown_tool_is_invalid_params_naming_the_declared_tools_and_not_the_one_sent() {
        Response answer = Mcp.call("dispatch_" + MARKER, Map.of());
        assertThat(answer.jsonPath().getInt(ERROR_CODE)).isEqualTo(-32602);
        assertThat(answer.jsonPath().getList("error.data.accepts", String.class))
            .as("the declared tool names (C4.3)")
            .isEqualTo(Mcp.rpc(TOOLS_LIST, Map.of()).jsonPath()
                .getList(TOOL_NAMES, String.class));
        assertThat(answer.asString()).as("no part of the name that arrived").doesNotContain(MARKER);
        assertThat(answer.jsonPath().getMap("$")).doesNotContainKey(RESULT);
    }

    /**
     * The draw left the surface: {@code dispatch_claim_next} is no tool of
     * the list, and a call of it is an unknown tool, -32602, which a router
     * still offering it hands back to its caller.
     */
    @Test
    void the_draw_is_no_tool_and_a_call_of_it_is_an_unknown_tool() {
        assertThat(Mcp.rpc(TOOLS_LIST, Map.of()).jsonPath()
                .getList(TOOL_NAMES, String.class))
            .doesNotContain("dispatch_claim_next");
        Response answer = Mcp.call("dispatch_claim_next", Map.of("scope", "probe",
            "selector", "sprint", "apparatus", List.of("code")));
        assertThat(answer.jsonPath().getInt(ERROR_CODE)).isEqualTo(-32602);
        assertThat(answer.jsonPath().getMap("$")).doesNotContainKey(RESULT);
    }

    @Test
    void an_unknown_method_is_method_not_found_and_names_nothing_sent() {
        Response answer = Mcp.rpc("tools/" + MARKER, Map.of());
        assertThat(answer.jsonPath().getInt(ERROR_CODE)).isEqualTo(-32601);
        assertThat(answer.asString()).doesNotContain(MARKER);
    }

    @Test
    void a_notification_is_acknowledged_and_answered_with_nothing() {
        Map<String, Object> notification = new LinkedHashMap<>();
        notification.put("jsonrpc", "2.0");
        notification.put("method", "notifications/initialized");
        Response answer = given().contentType(ContentType.JSON).body(notification).post("/mcp");
        assertThat(answer.statusCode()).isEqualTo(202);
        assertThat(answer.asString()).isEmpty();
    }

    @Test
    void a_refused_call_is_a_tool_result_marked_as_an_error_with_the_envelope() {
        Response answer = Mcp.call("dispatch_read",
            Map.of("address", staged.instance() + ".99"));
        assertThat(answer.jsonPath().getBoolean("result.isError")).isTrue();
        Map<String, Object> envelope = answer.jsonPath().getMap("result.structuredContent");
        assertThat(envelope).containsOnlyKeys("reason", "message")
            .containsEntry("reason", "NOT_FOUND");
        assertThat(answer.jsonPath().getString("result.content[0].text"))
            .as("the same envelope as text, for a client that reads only text")
            .contains("\"reason\":\"NOT_FOUND\"");
    }

    @Test
    void an_envelope_that_is_no_json_rpc_is_refused_with_a_null_id() {
        Response answer = given().contentType(ContentType.JSON)
            .body(Map.of("method", TOOLS_LIST, "id", 7)).post("/mcp");
        assertThat(answer.jsonPath().getMap("$")).containsKey("id");
        assertThat(answer.jsonPath().getString("id")).isNull();
        assertThat(answer.jsonPath().getInt(ERROR_CODE)).isEqualTo(-32602);
    }

    /**
     * A body that is no JSON is answered in the protocol and not by the
     * framework: the parse error -32700 of JSON-RPC 2.0, with the member
     * {@code id} standing as null, since no id could be read, and no member
     * beside it null (C7.2). The bytes sent are not repeated.
     */
    @Test
    void a_body_that_is_no_json_is_the_parse_error_with_a_null_id() {
        Response answer = given().contentType(ContentType.JSON)
            .body("not json " + MARKER).post("/mcp");
        assertThat(answer.statusCode()).as("an answer of the protocol, not the framework's 400")
            .isEqualTo(200);
        assertThat(answer.jsonPath().getMap("$")).containsOnlyKeys("jsonrpc", "id", "error");
        assertThat(answer.jsonPath().getString("id")).isNull();
        assertThat(answer.jsonPath().getInt(ERROR_CODE)).isEqualTo(-32700);
        assertThat(answer.jsonPath().getMap("error")).doesNotContainKey("data");
        assertThat(answer.asString()).doesNotContain(MARKER);
    }

    /** The version the POM of this module builds, read from the POM. */
    private static String pomVersion() throws IOException {
        Path pom = Files.isRegularFile(Path.of(POM)) ? Path.of(POM)
            : Path.of("backend", POM);
        String text = Files.readString(pom);
        Matcher m = Pattern.compile(
            "<artifactId>kumbuka-dispatch</artifactId>\\s*<version>([^<]+)</version>")
            .matcher(text);
        assertThat(m.find()).as("the module's own version stands in its POM").isTrue();
        return m.group(1);
    }
}
