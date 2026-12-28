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
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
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
 * declaration is the one the release 0.19.0 published as its artefact {@code
 * ai.kumbuka:kumbuka-dispatch:0.19.0:json:declaration}, kept unchanged as
 * {@code added-calls/declaration-0.19.0.json} of the test resources, with its
 * version; main served it unchanged up to the time types, since no source of
 * the declaration changed after that release, which the first test observed on
 * the commit before the part. The time types (REA-0026 S8) changed three
 * descriptions of it and nothing else: the values of {@code start} and of
 * {@code deliver} and the type of an entry of the schema of {@code define}
 * name the three types. Their listing (REA-0026 S9) changed two descriptions
 * and three messages more and nothing else: the filter {@code fields} and the
 * {@code sort} of {@code query}, and the messages {@code
 * filterFieldUnprojected}, {@code sortUndeclaredOfAListing} and {@code
 * sortUndeclaredOfAList}, name the time types among the types a listing
 * compares and sorts by. The tool list is held against that file, tool by
 * tool, with the descriptions of the four arguments as written below; the
 * fifth, of the type of an entry of the schema of {@code define}, stands below
 * the level a tool is compared at, and {@code CommunitySeamsUnchangedIT} holds
 * it, and a message stands in no tool. The refusal of an added call with a
 * reason of the part's (REA-0029 D19 (2)) added one message and nothing else:
 * {@code roleAddedCall} under {@code ROLE_INSUFFICIENT}, after {@code
 * roleListing}. The version is held against {@link #DECLARATION_VERSION},
 * which covers all nine; the routes are the catalogue's. The trace of the
 * community build names no source of an act (D19 (3)): no entry carries
 * {@code value_sources}. The name of the double's call stands
 * for any call a part could add.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class CommunityAddedCallsIT {

    /** The version of the declaration main served before the part (release 0.19.0). */
    static final String MAIN_DECLARATION_VERSION =
        "sha256:446bf2388731b0defae2983a914f2597ba438b9cffd0c70dcb534d1d9f0c1a95";

    /**
     * The version of the declaration of the core since the refusal of an
     * added call with a reason: the SHA-256 of the RFC 8785 form of the
     * declaration of 0.19.0 without its version, with the five descriptions
     * and the three messages of the time types and their listing in place of
     * its own, and the message {@code roleAddedCall} with the template {@code
     * "{call} on this instance is not permitted to the identity of this call,
     * for the reason the build gives: {reason}"} appended to the messages of
     * {@code ROLE_INSUFFICIENT}, computed from the file outside the service.
     * Since the listing of the time types (REA-0026 S9) it was {@code
     * sha256:20cf5a25d3328bceda4cacdc8d3869c71fcbd8155bf8409b92ff78ab31ceff34},
     * since the time types alone (S8) {@code
     * sha256:33905ca7616dfcc72592d041df9019b7c71b6a869657c5fc708ac2068ecf5b06}.
     */
    static final String DECLARATION_VERSION =
        "sha256:3c5c12292158ce973db0fe8c00a23c07af6c375d487693ee9b4d66e0c7d25c4d";

    /**
     * The part the values of a start and of a delivery share from secret_ref
     * on, since the time types (REA-0026 S8; DEC-0060/C7, C13).
     */
    private static final String TIME_TYPES_VALUES = "of a secret_ref the name of a secret of 1 "
        + "to 255 ASCII letters, digits, dots, underscores, slashes, colons and hyphens, of a "
        + "datetime YYYY-MM-DDTHH:MM:SS with at most three digits of a fraction and the offset "
        + "Z, +hh:mm or -hh:mm, T and Z in either case, from 0001-01-01T00:00:00Z to "
        + "9999-12-31T23:59:59.999Z once in UTC, of a time HH:MM:SS with at most three digits "
        + "of a fraction, a time of day alone, or of a duration P[nD][T[nH][nM][n[.f]S]] with "
        + "upper-case letters, at least one part, a fraction of at most three digits on the "
        + "seconds alone, unsigned, up to 9223372036854775807 milliseconds";

    /** The values of a start, since the time types (REA-0026 S8). */
    private static final String START_VALUES = "the field values of the start contract of the "
        + "version, by field name, each in its field's type: true or false, a number as a JSON "
        + "number, taken exactly as its digits are written, a date as YYYY-MM-DD, a text of up to "
        + "4096 characters, a value of the field's enumeration as the read of the definition "
        + "lists them, of a ref a complete address dispatch://, worklist:// or document://, "
        + "checked for its form alone, " + TIME_TYPES_VALUES + "; a field marked many takes a "
        + "JSON array of such values in its order, each choice and each ref once; a field the "
        + "contract requires is needed here, as a list with at least one element; left out or "
        + "null, the start carries an empty set";

    /** The values of a delivery, since the time types (REA-0026 S8). */
    private static final String DELIVER_VALUES = "the values of the control fields the result "
        + "contract of the activity of the task names, by field name, each in its field's type: "
        + "true or false, a number as a JSON number, taken exactly as its digits are written, a "
        + "date as YYYY-MM-DD, a text of up to 4096 characters, a value of the field's "
        + "enumeration as the read of the definition lists them, of a ref a complete address "
        + "dispatch://, worklist:// or document://, checked for its form alone, "
        + TIME_TYPES_VALUES + "; a field marked many takes a JSON array of such values in its "
        + "order, each choice and each ref once; a field the contract requires is needed here, "
        + "as a list with at least one element; left out or null, the answer carries an empty set";

    /**
     * The filter by values in force of {@code query}, since the listing of
     * the time types (REA-0026 S9).
     */
    private static final String QUERY_FIELDS = "of instances, values in force of control "
        + "fields: an object from the name of a control field a version of the selector declares "
        + "to a value of its type, true or false, a number, a date as YYYY-MM-DD, a text, a value "
        + "of its enumeration, of a ref the address, or of a datetime, a time or a duration a "
        + "string in a form start takes, any two forms of one value alike, compared for "
        + "equality; an instance matches every one; left out or null, every instance";

    /** The sort of {@code query}, since the listing of the time types (REA-0026 S9). */
    private static final String QUERY_SORT = "what the page is sorted by, the address always "
        + "last: id, created_at, or of instances fields.<name> of a control field of the type "
        + "number, date, choice, boolean, datetime, time or duration, whose value may change "
        + "while you page through; id when left out or null";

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

    /**
     * R1, R9: the declaration is byte for byte the one of the core alone: the
     * one main served before the time types with the descriptions and the
     * messages of the time types and their listing in place, under {@link
     * #DECLARATION_VERSION}, and the calls of the core.
     */
    @Test
    void the_declaration_is_the_one_of_the_core_alone() {
        Response declaration = given().get("/api/declaration");
        assertThat(declaration.jsonPath().getString("version"))
            .isEqualTo(DECLARATION_VERSION);
        assertThat(declaration.jsonPath().getList("calls.rest_name", String.class))
            .isEqualTo(CORE_CALLS);
    }

    /**
     * R9: every tool is the projection of its call in the declaration main
     * served: its name, its description, and at both levels the names, types,
     * descriptions and requiredness of its arguments.
     */
    @Test
    @SuppressWarnings("unchecked")
    void every_tool_projects_its_call_of_the_declaration_main_served() throws IOException {
        Map<String, Object> released;
        try (InputStream file = Thread.currentThread().getContextClassLoader()
                .getResourceAsStream("added-calls/declaration-0.19.0.json")) {
            released = new ObjectMapper().readValue(file, Map.class);
        }
        assertThat(released.get("version")).isEqualTo(MAIN_DECLARATION_VERSION);
        List<Map<String, Object>> calls = (List<Map<String, Object>>) released.get("calls");
        described(calls, "dispatch_start", "values", START_VALUES);
        described(calls, "dispatch_deliver", "values", DELIVER_VALUES);
        described(calls, "dispatch_query", "fields", QUERY_FIELDS);
        described(calls, "dispatch_query", "sort", QUERY_SORT);
        List<Map<String, Object>> tools = InstanceWire.rpc("tools/list", Map.of()).jsonPath()
            .getList("result.tools");
        assertThat(tools).hasSameSizeAs(calls);
        for (int i = 0; i < calls.size(); i++) {
            Map<String, Object> call = calls.get(i);
            Map<String, Object> tool = tools.get(i);
            String name = String.valueOf(call.get("identity"));
            assertThat(List.of(tool.get("name"), tool.get("description"))).as(name)
                .containsExactly(name, call.get("description"));
            Map<String, Object> schema = (Map<String, Object>) tool.get("inputSchema");
            List<Map<String, Object>> arguments = (List<Map<String, Object>>) call.get("arguments");
            assertLevel(name, schema, arguments, "TOP");
            if (arguments.stream().anyMatch(argument -> "FIELDS".equals(argument.get("placement")))) {
                Map<String, Object> fields = (Map<String, Object>)
                    ((Map<String, Object>) schema.get("properties")).get("fields");
                assertLevel(name + " fields", fields, arguments, "FIELDS");
            }
        }
    }

    /**
     * Puts the description given in place of the one the released declaration
     * gives the argument of the call named, which must stand there once.
     */
    @SuppressWarnings("unchecked")
    private static void described(List<Map<String, Object>> calls, String call, String argument,
                                  String description) {
        List<Map<String, Object>> named = calls.stream()
            .filter(one -> call.equals(one.get("identity")))
            .flatMap(one -> ((List<Map<String, Object>>) one.get("arguments")).stream())
            .filter(one -> argument.equals(one.get("name")))
            .toList();
        assertThat(named).as("%s declares %s once", call, argument).hasSize(1);
        named.get(0).put("description", description);
    }

    /** One level of a tool's schema against the arguments its call declares at that placement. */
    @SuppressWarnings("unchecked")
    private static void assertLevel(String name, Map<String, Object> schema,
                                    List<Map<String, Object>> arguments, String placement) {
        List<Map<String, Object>> declared = arguments.stream()
            .filter(argument -> placement.equals(argument.get("placement"))).toList();
        Map<String, Object> properties = (Map<String, Object>) schema.get("properties");
        List<String> names = new ArrayList<>(declared.stream()
            .map(argument -> String.valueOf(argument.get("name"))).toList());
        List<String> required = new ArrayList<>(declared.stream()
            .filter(argument -> Boolean.TRUE.equals(argument.get("required")))
            .map(argument -> String.valueOf(argument.get("name"))).toList());
        boolean nested = "TOP".equals(placement) && arguments.stream()
            .anyMatch(argument -> "FIELDS".equals(argument.get("placement")));
        if (nested) {
            names.add("fields");
            if (arguments.stream().anyMatch(argument -> "FIELDS".equals(argument.get("placement"))
                    && Boolean.TRUE.equals(argument.get("required")))) {
                required.add("fields");
            }
        }
        assertThat(new ArrayList<>(properties.keySet())).as(name).isEqualTo(names);
        assertThat(schema.get("required")).as(name + " required").isEqualTo(required);
        assertThat(schema.get("additionalProperties")).as(name).isEqualTo(false);
        for (Map<String, Object> argument : declared) {
            Map<String, Object> property = (Map<String, Object>) properties.get(
                String.valueOf(argument.get("name")));
            assertThat(List.of(property.get("type"), property.get("description")))
                .as(name + "." + argument.get("name"))
                .containsExactly(argument.get("type"), argument.get("description"));
        }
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

    /**
     * The trace of the community build names no source of an act (REA-0029
     * D19 (3)): no entry carries {@code value_sources}, on either surface,
     * and every entry carries the members it carried before. Held before the
     * step as after it.
     */
    @Test
    @SuppressWarnings("unchecked")
    void the_trace_names_no_source() {
        String address = InstanceWire.started(InstanceWire.plant("community-trace").selector());
        InstanceWire.answer(InstanceWire.mcp("dispatch_reference_attach", Map.of("address",
            address, "fields", Map.of("kind", "reference", "value", "doc-1"))));

        List<Map<String, Object>> overRest = given().get(InstanceWire.path(address)
            + ":read_trace").jsonPath().getList("objects");
        List<Map<String, Object>> overMcp = (List<Map<String, Object>>) InstanceWire.answer(
            InstanceWire.mcp("dispatch_read_trace", Map.of("address", address))).get("objects");
        for (List<Map<String, Object>> entries : List.of(overRest, overMcp)) {
            assertThat(entries).extracting(entry -> entry.get("kind"))
                .containsExactly("start", "refer");
            assertThat(entries).noneMatch(entry -> entry.containsKey("value_sources"));
            assertThat(entries).allSatisfy(entry -> assertThat(entry.keySet())
                .containsAll(List.of("sequence", "kind", "at", "to_state", "actor", "owner")));
        }
    }
}
