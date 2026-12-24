/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.platform.PlatformFixture;
import ai.kumbuka.dispatch.surface.InstanceWire;
import ai.kumbuka.dispatch.surface.TokenPrincipal;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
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
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The build test of the core step of REA-0027 D28 and D29 (2): the seams a
 * build replaces, each replaced by a test double, and what the core makes of
 * them on each surface that serves it: R1 and R2 on REST and on MCP, R4 on
 * REST alone.
 *
 * <ul>
 *   <li><b>R1, the read of added members.</b> With the additional store
 *       answering a member {@code origin} at one entry of the schema, the
 *       read of the definition carries it at exactly that entry, on REST and
 *       on MCP, after the members of the core.</li>
 *   <li><b>R2, the types of the build.</b> With the bean of D23 naming the
 *       type {@code example_type}, the description of the type of a field of
 *       {@code fields.schema} names the community catalogue and then that
 *       type, in the declaration and in the tool list; a type the build's
 *       check does not carry is still refused without a type named.</li>
 *   <li><b>R3, the check under the lock.</b> Two {@code define} of one
 *       selector at once: the type check of each is told the scope, by its
 *       id and name, and the selector, and the second is asked only once the
 *       first has written, so they see different predecessors.</li>
 *   <li><b>R4, permissions and forms.</b> With the bean of D23 naming the
 *       permission {@code example.field.read} and one form, both stand in the
 *       declaration {@code GET /api/declaration} serves. R4 reads that route
 *       alone, because the MCP surface serves no declaration (C5.1) and its
 *       {@code tools/list} projects the calls only. The start-up check of
 *       such a permission is {@code DeclaredPermissionsGuardTest}'s.</li>
 * </ul>
 *
 * <p>The doubles are alternatives without a priority, enabled by the profile
 * of this class alone. Runs against a real PostgreSQL under the runtime role;
 * every expectation is written here. What the community build answers without
 * the doubles is {@code CommunitySeamsUnchangedIT}'s.
 */
@QuarkusTest
@TestProfile(CoreStepSeamIT.ReplacedSeams.class)
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class CoreStepSeamIT {

    private static final String FIELDS = InstanceWire.FIELDS;
    private static final String SCHEMA = "schema";
    private static final String NAME = "name";
    private static final String TYPE = "type";
    private static final String ORIGIN = "origin";
    private static final String SUMMARY = "summary";
    private static final String LEVEL = "level";
    private static final String DESCRIPTION = "description";

    /**
     * The description of the type of a field with the build's type after the
     * catalogue, which carries the time types since REA-0026 S8.
     */
    private static final String TYPE_TEXT = "the type of the field, one of the catalogue this "
        + "build carries: boolean, number, date, text, choice, ref, secret_ref, datetime, time or "
        + "duration, and beyond the community catalogue: example_type";

    /** The profile that enables the three doubles. */
    public static class ReplacedSeams implements QuarkusTestProfile {

        @Override
        public Set<Class<?>> getEnabledAlternatives() {
            return Set.of(ReplacedTypeCheck.class, ReplacedAdditionalStorage.class,
                BeyondDefinitionMembers.class);
        }
    }

    @Inject TestIdentityAssociation identity;
    @Inject ReplacedTypeCheck typeCheck;
    @Inject ReplacedAdditionalStorage storage;

    private final DefinitionFixture plant = new DefinitionFixture(InstanceWire.TENANT,
        InstanceWire.SCOPE);

    @BeforeEach
    void stage() {
        PlatformFixture.grantDirectoryAccess();
        InstanceWire.asOfKind(identity, TokenPrincipal.HUMAN, InstanceWire.CONSOLE,
            InstanceWire.EXECUTOR);
        typeCheck.reset();
        storage.reset();
    }

    // =======================================================================
    // R1 -- the read of added members
    // =======================================================================

    @Test
    void the_read_of_a_definition_carries_the_stored_member_at_its_entry_alone() {
        String selector = planted("seam-read").selector();
        storage.answerMembers(List.of(Map.of(), Map.of(ORIGIN, "register/7")));

        Response rest = given().get("/api/" + InstanceWire.SLUG + "/" + selector
            + ":read_definition?version=1");
        assertThat(rest.statusCode()).as(rest.asString()).isEqualTo(200);
        List<Map<String, Object>> overRest = schemaOf(InstanceWire.object(rest, FIELDS));

        Map<String, Object> arguments = new LinkedHashMap<>();
        arguments.put("scope", InstanceWire.SLUG);
        arguments.put("selector", selector);
        arguments.put("version", 1);
        List<Map<String, Object>> overMcp = schemaOf(
            InstanceWire.answer(InstanceWire.mcp("dispatch_read_definition", arguments)));

        for (List<Map<String, Object>> schema : List.of(overRest, overMcp)) {
            assertThat(schema).as("the first entry carries the members of the core alone")
                .element(0).isEqualTo(Map.of(NAME, SUMMARY, TYPE, "text", "many", false));
            assertThat(new ArrayList<>(schema.get(1).keySet()))
                .as("the second carries the stored member after the members of the core")
                .containsExactly(NAME, TYPE, "enumeration", "many", ORIGIN);
            assertThat(schema.get(1)).containsEntry(ORIGIN, "register/7");
        }
    }

    // =======================================================================
    // R2 -- the types of the build
    // =======================================================================

    @Test
    @SuppressWarnings("unchecked")
    void the_description_of_the_type_names_the_catalogue_and_then_the_types_of_the_build() {
        Map<String, Object> define = declaredDefine();
        Map<String, Object> schema = ((List<Map<String, Object>>) define.get("arguments"))
            .stream().filter(argument -> SCHEMA.equals(argument.get(NAME)))
            .findFirst().orElseThrow();
        Map<String, Object> type = ((List<Map<String, Object>>) schema.get("items")).stream()
            .filter(member -> TYPE.equals(member.get(NAME))).findFirst().orElseThrow();
        assertThat(type.get(DESCRIPTION)).as("in the declaration").isEqualTo(TYPE_TEXT);

        Response listed = InstanceWire.rpc("tools/list", Map.of());
        int at = listed.jsonPath().getList("result.tools.name", String.class)
            .indexOf("dispatch_define");
        assertThat(at).as("the tool list carries define").isNotNegative();
        assertThat(listed.jsonPath().getString("result.tools[" + at + "].inputSchema.properties"
                + ".fields.properties.schema.items.properties.type.description"))
            .as("in the tool list").isEqualTo(TYPE_TEXT);
    }

    @Test
    void a_type_the_check_does_not_carry_is_refused_without_a_type_named() {
        String selector = planted("seam-type").selector();
        Map<String, Object> version = version();
        version.put(SCHEMA, List.of(Map.of(NAME, SUMMARY, TYPE, BeyondDefinitionMembers.TYPE)));

        Response refused = call(true, selector, version);
        Map<String, Object> envelope = InstanceWire.object(refused, "$");
        assertThat(List.of(envelope.get("reason"), InstanceWire.data(envelope).get("offenders")))
            .as("refused by the community check, which carries no such type")
            .containsExactly("ARGUMENT_INVALID", List.of("fields.schema[0]"));
        assertThat(refused.asString()).as("and the refusal names no type")
            .doesNotContain(BeyondDefinitionMembers.TYPE);
    }

    // =======================================================================
    // R3 -- the check under the lock of the selector
    // =======================================================================

    @Test
    void two_concurrent_defines_of_one_selector_see_different_predecessors() throws Exception {
        Planted planted = planted("seam-pair");
        typeCheck.watch(InstanceWire.SCOPE, planted.selectorId());
        typeCheck.admitDefinitions(true);
        typeCheck.pair(true);

        List<Integer> written = new ArrayList<>();
        ExecutorService threads = Executors.newFixedThreadPool(2);
        try {
            List<Future<Response>> calls = List.of(
                threads.submit(() -> call(true, planted.selector(), version())),
                threads.submit(() -> call(false, planted.selector(), version())));
            for (Future<Response> call : calls) {
                written.add((Integer) answered(call.get(60, TimeUnit.SECONDS)).get("version"));
            }
        } finally {
            threads.shutdownNow();
            typeCheck.pair(false);
        }

        assertThat(written).as("both are written, at the two next numbers")
            .containsExactlyInAnyOrder(2, 3);
        List<ReplacedTypeCheck.DefinitionCall> asked = typeCheck.definitionCalls();
        assertThat(asked).as("the check is asked once per define").hasSize(2);
        assertThat(asked).extracting(ReplacedTypeCheck.DefinitionCall::selector)
            .as("each told the scope by its id and its name, and the selector")
            .containsOnly(new DefinedSelector(InstanceWire.SCOPE, InstanceWire.SLUG,
                planted.selector()));
        assertThat(asked).extracting(ReplacedTypeCheck.DefinitionCall::versions)
            .as("the second asked sees the version the first wrote: neither passes the other")
            .containsExactlyInAnyOrder(1, 2);
    }

    // =======================================================================
    // R4 -- permissions and forms of the build
    // =======================================================================

    @Test
    @SuppressWarnings("unchecked")
    void the_declaration_names_the_permission_and_the_form_of_the_build() {
        Response served = given().get("/api/declaration");
        assertThat(served.statusCode()).as(served.asString()).isEqualTo(200);
        Map<String, Object> declaration = served.jsonPath().getMap("$");
        assertThat(declaration.get("permissions")).as("the permission without a call")
            .isEqualTo(List.of(BeyondDefinitionMembers.PERMISSION));
        assertThat(declaration.get("value_forms")).as("the form in place of a value")
            .isEqualTo(List.of(Map.of("form", Map.of("example", "hidden"),
                DESCRIPTION, BeyondDefinitionMembers.FORM_TEXT)));
        List<String> keys = new ArrayList<>(declaration.keySet());
        assertThat(keys.subList(keys.indexOf("calls"), keys.size()))
            .as("after the calls and before the reasons")
            .containsExactly("calls", "permissions", "value_forms", "reasons");
    }

    // -----------------------------------------------------------------------
    // The planting and the calls
    // -----------------------------------------------------------------------

    /** The planted selector and its surrogate. */
    record Planted(String selector, long selectorId) {
    }

    /** A selector with an active version 1 of a text field and a choice field. */
    private Planted planted(String prefix) {
        String name = prefix + "-" + InstanceWire.suffix();
        long selector = plant.selector(name);
        long version = plant.version(selector, 1, "active", true, false, false);
        plant.field(version, SUMMARY, "text", null);
        long level = plant.enumeration(version, LEVEL, List.of("low", "high"));
        plant.field(version, LEVEL, "choice", level);
        return new Planted(name, selector);
    }

    /** A version of one text field. */
    private static Map<String, Object> version() {
        Map<String, Object> version = new LinkedHashMap<>();
        version.put("verdict_required", false);
        version.put("outcome_required", false);
        version.put(SCHEMA, List.of(Map.of(NAME, SUMMARY, TYPE, "text")));
        return version;
    }

    /** The call define as the declaration serves it. */
    @SuppressWarnings("unchecked")
    private static Map<String, Object> declaredDefine() {
        Response served = given().get("/api/declaration");
        assertThat(served.statusCode()).as(served.asString()).isEqualTo(200);
        List<Map<String, Object>> calls = served.jsonPath().getList("calls");
        return calls.stream().filter(call -> "dispatch_define".equals(call.get("call")))
            .findFirst().orElseThrow();
    }

    /** The entries of the schema an answer carries under fields. */
    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> schemaOf(Map<String, Object> fields) {
        Object inner = fields.containsKey(FIELDS) ? fields.get(FIELDS) : fields;
        return (List<Map<String, Object>>) ((Map<String, Object>) inner).get(SCHEMA);
    }

    /** One define on a selector of the probing scope, on the surface named. */
    private static Response call(boolean rest, String selector, Map<String, Object> version) {
        if (rest) {
            return given().contentType(ContentType.JSON).body(Map.of(FIELDS, version))
                .post("/api/" + InstanceWire.SLUG + "/" + selector + ":define");
        }
        Map<String, Object> named = new LinkedHashMap<>();
        named.put("scope", InstanceWire.SLUG);
        named.put("selector", selector);
        named.put(FIELDS, version);
        return InstanceWire.mcp("dispatch_define", named);
    }

    /** The fields of a define answered on either surface. */
    @SuppressWarnings("unchecked")
    private static Map<String, Object> answered(Response answer) {
        boolean mcp = answer.jsonPath().get("jsonrpc") != null;
        Map<String, Object> body = mcp ? InstanceWire.answer(answer)
            : InstanceWire.object(answer, "$");
        assertThat(mcp || answer.statusCode() == 200).as(answer.asString()).isTrue();
        return (Map<String, Object>) body.get(FIELDS);
    }
}
