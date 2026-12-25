/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import ai.kumbuka.dispatch.domain.DefinitionFixture;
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

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The community build after the core step of REA-0027 D28 and D29 (2): the
 * new seams answer their community defaults, and the answers below are the
 * ones the core gave before them.
 *
 * <ul>
 *   <li><b>The read of a definition</b> answers, on REST and on MCP, the bytes
 *       written below: no entry of the schema and no activity carries a
 *       member beyond the core's (D28 (2), D30 (1)), for a version without
 *       activities and for one with two.</li>
 *   <li><b>The declaration and the tool list</b> describe the type of a field
 *       of {@code fields.schema} by the community catalogue alone (D28 (3)),
 *       and the declaration names no permission and no form of a build (D29
 *       (2)); that the declaration is the one main served, byte for byte, is
 *       {@code CommunityAddedCallsIT}'s.</li>
 *   <li><b>{@code define}</b> on a selector the scope does not declare
 *       answers a refusal of the type check where the version has one, and
 *       {@code NOT_FOUND} where it has none: the order the core answered in
 *       before the check moved under the lock of the selector (D29 (2)).</li>
 * </ul>
 *
 * <p>Every expectation is a literal written here from the answer of the core
 * at f045a0c, the read with activities by hand from the members the core
 * answers for an activity at 7934673; nothing is read off the code under
 * test. The read is compared byte for byte; of the declaration and the tool
 * list the description of the type and the absence of the two members, of
 * {@code define} the code and the offender of each refusal. Runs against a
 * real PostgreSQL under the runtime role.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class CommunitySeamsUnchangedIT {

    /**
     * The description of the type of a field, as the core declared it at
     * f045a0c with the time types the community catalogue carries since
     * REA-0026 S8.
     */
    static final String COMMUNITY_TYPE_TEXT = "the type of the field, one of the catalogue this "
        + "build carries: boolean, number, date, text, choice, ref, secret_ref, datetime, time or "
        + "duration";

    /** The enumerations of the platform's system fields, as every read answers them. */
    private static final String SYSTEM_ENUMERATIONS = "\"system_enumerations\":["
        + "{\"name\":\"task_state\",\"values\":[\"draft\",\"recalled\",\"open\",\"active\","
        + "\"on_hold\",\"delivered\",\"closed\"]},"
        + "{\"name\":\"instance_state\",\"values\":[\"running\",\"closed\"]},"
        + "{\"name\":\"act_kind\",\"values\":[\"start\",\"send\",\"recall\",\"claim\",\"renew\","
        + "\"release\",\"defer\",\"ask\",\"answer\",\"hold\",\"resume\",\"deliver\",\"rework\","
        + "\"accept\",\"reject\",\"fail\",\"withdraw\",\"conclude\",\"annotate\",\"tag\","
        + "\"untag\",\"refer\",\"unrefer\",\"relate\",\"unrelate\",\"import\","
        + "\"appendix_attach\",\"take_up_refused\",\"added_call\"]},"
        + "{\"name\":\"verdict\",\"values\":[\"green\",\"red\",\"question\"]},"
        + "{\"name\":\"task_resolution\",\"values\":[\"accepted\",\"rejected\",\"failed\","
        + "\"withdrawn\"]},"
        + "{\"name\":\"hold_reason\",\"values\":[\"question\",\"dependency\",\"external\"]},"
        + "{\"name\":\"criterion_status\",\"values\":[\"met\",\"not_met\",\"not_applicable\"]},"
        + "{\"name\":\"path\",\"values\":[\"interface\",\"console\"]}]";

    /**
     * The read of the version planted by {@link #planted}, byte for byte as
     * the core answered it at f045a0c, with its selector in place of {@code
     * %s}.
     */
    private static final String READ = "{\"fields\":{\"selector\":\"%s\",\"version\":1,"
        + "\"state\":\"active\",\"verdict_required\":false,\"outcome_required\":false,"
        + "\"outcome_labels\":[],"
        + "\"schema\":[{\"name\":\"summary\",\"type\":\"text\",\"many\":false},"
        + "{\"name\":\"level\",\"type\":\"choice\",\"enumeration\":\"level\",\"many\":false}],"
        + "\"enumerations\":[{\"name\":\"level\",\"values\":[\"low\",\"high\"]}],"
        + "\"activities\":[],\"start_contract\":[],"
        + SYSTEM_ENUMERATIONS + "}}";

    /**
     * The read of the version planted by {@link #plantedWithActivities}, byte
     * for byte as the core answers it at 7934673, before the read of the
     * members a build added to the activities (REA-0027 D30 (1)), with its
     * selector in place of {@code %s}.
     */
    private static final String ACTIVITY_READ = "{\"fields\":{\"selector\":\"%s\","
        + "\"version\":1,\"state\":\"active\",\"verdict_required\":true,"
        + "\"outcome_required\":false,\"outcome_labels\":[\"done\"],"
        + "\"schema\":[{\"name\":\"summary\",\"type\":\"text\",\"many\":false}],"
        + "\"enumerations\":[],"
        + "\"activities\":[{\"name\":\"review\",\"verdict_required\":true,"
        + "\"outcome_required\":true,\"criteria_required\":true,"
        + "\"outcome_labels\":[\"accepted\",\"rejected\"],"
        + "\"result_contract\":[{\"field\":\"summary\",\"required\":true}],"
        + "\"input_kind\":\"text\",\"may_ask\":true},"
        + "{\"name\":\"approve\",\"verdict_required\":false,\"outcome_required\":false,"
        + "\"criteria_required\":false,\"outcome_labels\":[],\"result_contract\":[],"
        + "\"input_kind\":\"none\",\"may_ask\":false}],"
        + "\"start_contract\":[{\"field\":\"summary\",\"required\":false}],"
        + SYSTEM_ENUMERATIONS + "}}";

    @Inject TestIdentityAssociation identity;

    private final DefinitionFixture plant = new DefinitionFixture(InstanceWire.TENANT,
        InstanceWire.SCOPE);

    @BeforeEach
    void stage() {
        PlatformFixture.grantDirectoryAccess();
        InstanceWire.asOfKind(identity, TokenPrincipal.HUMAN, InstanceWire.CONSOLE,
            InstanceWire.EXECUTOR);
    }

    @Test
    void the_read_of_a_definition_is_byte_for_byte_the_one_the_core_answered() {
        String selector = planted();
        String expected = String.format(READ, selector);

        Response rest = given().get("/api/" + InstanceWire.SLUG + "/" + selector
            + ":read_definition?version=1");
        assertThat(rest.statusCode()).as(rest.asString()).isEqualTo(200);
        assertThat(new String(rest.asByteArray(), StandardCharsets.UTF_8))
            .as("the REST body, byte for byte").isEqualTo(expected);

        Map<String, Object> arguments = new LinkedHashMap<>();
        arguments.put("scope", InstanceWire.SLUG);
        arguments.put("selector", selector);
        arguments.put("version", 1);
        Response mcp = InstanceWire.mcp("dispatch_read_definition", arguments);
        assertThat(mcp.jsonPath().getBoolean("result.isError")).as(mcp.asString()).isFalse();
        assertThat(mcp.jsonPath().getString("result.content[0].text"))
            .as("the text of the MCP answer, byte for byte").isEqualTo(expected);
    }

    @Test
    void the_read_of_a_definition_with_activities_is_byte_for_byte_the_one_the_core_answered() {
        String selector = plantedWithActivities();
        String expected = String.format(ACTIVITY_READ, selector);

        Response rest = given().get("/api/" + InstanceWire.SLUG + "/" + selector
            + ":read_definition?version=1");
        assertThat(rest.statusCode()).as(rest.asString()).isEqualTo(200);
        assertThat(new String(rest.asByteArray(), StandardCharsets.UTF_8))
            .as("the REST body, byte for byte").isEqualTo(expected);

        Map<String, Object> arguments = new LinkedHashMap<>();
        arguments.put("scope", InstanceWire.SLUG);
        arguments.put("selector", selector);
        arguments.put("version", 1);
        Response mcp = InstanceWire.mcp("dispatch_read_definition", arguments);
        assertThat(mcp.jsonPath().getBoolean("result.isError")).as(mcp.asString()).isFalse();
        assertThat(mcp.jsonPath().getString("result.content[0].text"))
            .as("the text of the MCP answer, byte for byte").isEqualTo(expected);
    }

    @Test
    @SuppressWarnings("unchecked")
    void the_declaration_and_the_tool_list_describe_the_type_by_the_community_catalogue() {
        Response served = given().get("/api/declaration");
        assertThat(served.statusCode()).as(served.asString()).isEqualTo(200);
        Map<String, Object> declaration = served.jsonPath().getMap("$");
        assertThat(declaration).as("no permission and no form of a build is declared")
            .doesNotContainKeys("permissions", "value_forms");
        Map<String, Object> define = ((List<Map<String, Object>>) declaration.get("calls"))
            .stream().filter(call -> "dispatch_define".equals(call.get("call")))
            .findFirst().orElseThrow();
        Map<String, Object> schema = ((List<Map<String, Object>>) define.get("arguments"))
            .stream().filter(argument -> "schema".equals(argument.get("name")))
            .findFirst().orElseThrow();
        Map<String, Object> type = ((List<Map<String, Object>>) schema.get("items")).stream()
            .filter(member -> "type".equals(member.get("name"))).findFirst().orElseThrow();
        assertThat(type.get("description")).as("in the declaration")
            .isEqualTo(COMMUNITY_TYPE_TEXT);

        Response listed = InstanceWire.rpc("tools/list", Map.of());
        int at = listed.jsonPath().getList("result.tools.name", String.class)
            .indexOf("dispatch_define");
        assertThat(at).as("the tool list carries define").isNotNegative();
        assertThat(listed.jsonPath().getString("result.tools[" + at + "].inputSchema.properties"
                + ".fields.properties.schema.items.properties.type.description"))
            .as("in the tool list").isEqualTo(COMMUNITY_TYPE_TEXT);
    }

    @Test
    void define_on_an_undeclared_selector_answers_the_refusal_of_the_check_first() {
        String undeclared = "undeclared-" + InstanceWire.suffix();
        for (boolean rest : new boolean[] {true, false}) {
            Map<String, Object> mistyped = envelope(rest, define(rest, undeclared,
                "zz_unknown_type"));
            assertThat(List.of(mistyped.get("reason"),
                    InstanceWire.data(mistyped).get("offenders")))
                .as("a type the build does not carry, on a selector the scope does not "
                    + "declare: the refusal of the type check, over " + (rest ? "REST" : "MCP"))
                .containsExactly("ARGUMENT_INVALID", List.of("fields.schema[0]"));

            Map<String, Object> absent = envelope(rest, define(rest, undeclared, "text"));
            assertThat(absent.get("reason"))
                .as("a version the check admits, on the same selector: NOT_FOUND, over "
                    + (rest ? "REST" : "MCP"))
                .isEqualTo("NOT_FOUND");
        }
    }

    /** A selector with an active version 1 of a text field and a choice field. */
    private String planted() {
        String name = "unchanged-" + InstanceWire.suffix();
        long version = plant.version(plant.selector(name), 1, "active", true, false, false);
        plant.field(version, "summary", "text", null);
        long level = plant.enumeration(version, "level", List.of("low", "high"));
        plant.field(version, "level", "choice", level);
        return name;
    }

    /**
     * A selector with an active version 1 that needs a verdict and carries
     * the label {@code done}, of one text field in its start contract, and
     * two activities: {@code review}, which needs everything, carries two
     * labels and requires the field in its result contract, and {@code
     * approve}, which needs nothing.
     */
    private String plantedWithActivities() {
        String name = "unchanged-activities-" + InstanceWire.suffix();
        long version = plant.version(plant.selector(name), 1, "active", true, true, false);
        plant.versionLabel(version, "done", 1);
        long summary = plant.field(version, "summary", "text", null);
        long review = plant.activity(version, "review", true, true, true, "text", true);
        plant.activityLabel(review, "rejected", 2);
        plant.activityLabel(review, "accepted", 1);
        plant.resultField(version, review, summary, true);
        plant.activity(version, "approve", false, false, false, "none", false);
        plant.startField(version, summary, false);
        return name;
    }

    /** A define of one field of the type given, on the surface named. */
    private static Response define(boolean rest, String selector, String type) {
        Map<String, Object> version = new LinkedHashMap<>();
        version.put("verdict_required", false);
        version.put("outcome_required", false);
        version.put("schema", List.of(Map.of("name", "summary", "type", type)));
        if (rest) {
            return given().contentType(ContentType.JSON)
                .body(Map.of(InstanceWire.FIELDS, version))
                .post("/api/" + InstanceWire.SLUG + "/" + selector + ":define");
        }
        Map<String, Object> named = new LinkedHashMap<>();
        named.put("scope", InstanceWire.SLUG);
        named.put("selector", selector);
        named.put(InstanceWire.FIELDS, version);
        return InstanceWire.mcp("dispatch_define", named);
    }

    private static Map<String, Object> envelope(boolean rest, Response refused) {
        return rest ? InstanceWire.object(refused, "$") : InstanceWire.refusal(refused);
    }
}
