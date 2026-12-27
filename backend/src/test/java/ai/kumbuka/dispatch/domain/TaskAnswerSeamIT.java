/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.platform.PlatformFixture;
import ai.kumbuka.dispatch.surface.DefinitionMembers;
import ai.kumbuka.dispatch.surface.InstanceWire;
import ai.kumbuka.dispatch.surface.TokenPrincipal;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.arc.ClientProxy;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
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
import java.util.Set;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The build test of the members a build adds to the answer of the read of a
 * task alone (REA-0029 D18; REA-0026 D26): the declaration extended by one
 * such member ({@link AddedTaskAnswerMembers}), and the reader of the added
 * members replaced by a double that answers it ({@link
 * ReplacedTaskAnswerReader}).
 *
 * <ul>
 *   <li><b>(a) The declaration.</b> {@code GET /api/declaration} names {@code
 *       probe_answer} under {@code answer.fields} of {@code dispatch_read},
 *       after the answer's own, and under the {@code arguments} of no call;
 *       the tool list names it in the input schema of no tool, at neither
 *       level.</li>
 *   <li><b>(b) The read.</b> The read of a task answers under {@code fields}
 *       what the reader returns under {@code probe_answer}, on REST and on
 *       MCP.</li>
 * </ul>
 *
 * <p>The doubles are alternatives without a priority, enabled by the profile
 * of this class alone. Runs against a real PostgreSQL under the runtime role,
 * through both surfaces; every expectation is written here as a literal.
 */
@QuarkusTest
@TestProfile(TaskAnswerSeamIT.ReplacedSeam.class)
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class TaskAnswerSeamIT {

    private static final String FIELDS = InstanceWire.FIELDS;
    private static final String ADDRESS = InstanceWire.ADDRESS;
    private static final String PROBE_ANSWER = "probe_answer";

    /** The profile that enables the added member of the answer and the reader that answers it. */
    public static class ReplacedSeam implements QuarkusTestProfile {

        @Override
        public Set<Class<?>> getEnabledAlternatives() {
            return Set.of(AddedTaskAnswerMembers.class, ReplacedTaskAnswerReader.class);
        }
    }

    @Inject TestIdentityAssociation identity;
    @Inject DefinitionMembers injectedMembers;
    @Inject AddedMembersReader injectedReader;

    private final DefinitionFixture plant = new DefinitionFixture(InstanceWire.TENANT,
        InstanceWire.SCOPE);

    @BeforeEach
    void stage() {
        PlatformFixture.grantDirectoryAccess();
        InstanceWire.asOfKind(identity, TokenPrincipal.INTERNAL, InstanceWire.CONSOLE);
    }

    @Test
    void under_the_profile_the_members_and_the_reader_injected_are_the_doubles() {
        assertThat(List.of(ClientProxy.unwrap(injectedMembers).getClass(),
                ClientProxy.unwrap(injectedReader).getClass()))
            .containsExactly(AddedTaskAnswerMembers.class, ReplacedTaskAnswerReader.class);
    }

    // =======================================================================
    // (a) The declaration
    // =======================================================================

    @Test
    @SuppressWarnings("unchecked")
    void the_declaration_names_the_member_in_the_answer_of_read_and_in_no_argument() {
        Response served = given().get("/api/declaration");
        assertThat(served.statusCode()).as(served.asString()).isEqualTo(200);
        List<Map<String, Object>> calls = served.jsonPath().getList("calls");
        Map<String, Object> read = calls.stream()
            .filter(call -> "dispatch_read".equals(call.get("call"))).findFirst().orElseThrow();
        assertThat((List<String>) ((Map<String, Object>) read.get("answer")).get("fields"))
            .as("RED STATE, expected before the method: the answer of read names no member a "
                + "build adds to it alone")
            .endsWith("texts", PROBE_ANSWER);
        List<String> taking = new ArrayList<>();
        for (Map<String, Object> call : calls) {
            for (Map<String, Object> argument
                    : (List<Map<String, Object>>) call.get("arguments")) {
                if (PROBE_ANSWER.equals(argument.get("name"))) {
                    taking.add(call.get("call") + " " + argument.get("placement"));
                }
            }
        }
        assertThat(taking).as("no call takes the member as an argument").isEmpty();
    }

    @Test
    @SuppressWarnings("unchecked")
    void the_tool_list_names_the_member_in_no_input_schema() {
        Response listed = InstanceWire.rpc("tools/list", Map.of());
        List<Map<String, Object>> tools = listed.jsonPath().getList("result.tools");
        assertThat(tools).as(listed.asString()).isNotEmpty();
        List<String> taking = new ArrayList<>();
        for (Map<String, Object> tool : tools) {
            Map<String, Object> properties = (Map<String, Object>)
                ((Map<String, Object>) tool.get("inputSchema")).get("properties");
            if (properties.containsKey(PROBE_ANSWER)) {
                taking.add(tool.get("name") + " top");
            }
            Object fields = properties.get(FIELDS);
            if (fields instanceof Map<?, ?> schema && schema.get("properties") instanceof Map<?, ?>
                    nested && nested.containsKey(PROBE_ANSWER)) {
                taking.add(tool.get("name") + " fields");
            }
        }
        assertThat(taking).as("no tool takes the member, at either level").isEmpty();
    }

    // =======================================================================
    // (b) The read
    // =======================================================================

    @Test
    void the_read_of_a_task_answers_the_member_the_reader_returns_under_fields() {
        String selector = planted("seam-answer-read");
        String instance = started(selector);
        String task = String.valueOf(answered(created(selector, instance)).get(ADDRESS));
        List<String> wrong = new ArrayList<>();

        for (boolean rest : new boolean[] {false, true}) {
            Map<String, Object> fields = fieldsOf(answered(read(rest, task)));
            if (!"zz-answer-7731".equals(fields.get(PROBE_ANSWER))) {
                wrong.add((rest ? "REST" : "MCP") + " read of the task: " + fields);
            }
        }
        assertThat(wrong).as("the read of the task answers probe_answer as the reader returns "
            + "it, on both surfaces").isEmpty();
    }

    // -----------------------------------------------------------------------
    // The planting and the calls
    // -----------------------------------------------------------------------

    /** A selector with an active version of one optional text field and one activity. */
    private String planted(String prefix) {
        String name = prefix + "-" + InstanceWire.suffix();
        long version = plant.version(plant.selector(name), 1, "active", true, false, false);
        long summary = plant.field(version, "summary", "text", null);
        plant.activity(version, "review", false, false, false, "text", false);
        plant.startField(version, summary, false);
        return name;
    }

    /** An instance of the selector; its address. */
    private static String started(String selector) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("title", "a parent");
        return String.valueOf(answered(given().contentType(ContentType.JSON)
            .body(Map.of(FIELDS, fields))
            .post("/api/" + InstanceWire.SLUG + "/" + selector + ":start")).get(ADDRESS));
    }

    /** A task created under the instance, without an added member. */
    private static Response created(String selector, String instance) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("parent", instance);
        body.put(FIELDS, Map.of("title", "a task"));
        return given().contentType(ContentType.JSON).body(body)
            .post("/api/" + InstanceWire.SLUG + "/" + selector);
    }

    private static Response read(boolean rest, String address) {
        if (rest) {
            return given().get(InstanceWire.path(address));
        }
        return InstanceWire.mcp("dispatch_read", Map.of(ADDRESS, address));
    }

    /** The body of a call answered on either surface. */
    private static Map<String, Object> answered(Response answer) {
        boolean mcp = answer.jsonPath().get("jsonrpc") != null;
        if (mcp) {
            return InstanceWire.answer(answer);
        }
        assertThat(answer.statusCode()).as(answer.asString()).isBetween(200, 201);
        return InstanceWire.object(answer, "$");
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> fieldsOf(Map<String, Object> answer) {
        return (Map<String, Object>) answer.get(FIELDS);
    }
}
