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
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

/**
 * The build test of the seam at the definition (REA-0027 D7, D22, step S2a;
 * REA-0026 D26): the type check and the additional store replaced at {@code
 * define} by their test doubles, and the declaration of {@code define}
 * extended by a build with one member of an entry of the schema and one of an
 * entry of the activities ({@link AddedDefinitionMembers}).
 *
 * <ul>
 *   <li><b>The declaration.</b> The document {@code GET /api/declaration}
 *       serves declares the added members after the declared ones, {@code
 *       parent} among those.</li>
 *   <li><b>The type check.</b> {@code define} asks it exactly once, before
 *       anything is written, with each field and its parent position and the
 *       added members of each entry as they were sent; a refusal it answers
 *       refuses {@code define} by its code and the path of its entry, on both
 *       surfaces, and nothing is written.</li>
 *   <li><b>The additional store.</b> Without a refusal the version is written,
 *       and the store is called exactly once, after the version, its rows and
 *       its act, in the transaction of {@code define}, with the version and the
 *       added members; its failure rolls {@code define} back.</li>
 *   <li><b>A member.</b> With a check that admits every version, a field and
 *       two members under it are written, {@code control_field.parent_field_id}
 *       names the field, and the read of the definition answers {@code parent}
 *       on each member with the position of its parent, on no other field.</li>
 * </ul>
 *
 * <p>The doubles are alternatives without a priority, enabled by the profile
 * of this class alone. Runs against a real PostgreSQL under the runtime role,
 * through both surfaces; every expectation is written here, and a refused or
 * failed {@code define} is held to write nothing by the rows of every table
 * counted before and after it.
 */
@QuarkusTest
@TestProfile(DefinitionSeamIT.ReplacedSeam.class)
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class DefinitionSeamIT {

    private static final String FIELDS = InstanceWire.FIELDS;
    private static final String SCHEMA = "schema";
    private static final String ACTIVITIES = "activities";
    private static final String NAME = "name";
    private static final String TYPE = "type";
    private static final String PARENT = "parent";
    private static final String REASON = "reason";
    private static final String OFFENDERS = "offenders";
    private static final String SUMMARY = "summary";

    /** Names and a value a caller sends that no refusal of define may give back. */
    private static final String ADDRESS = "zz_place_4417";
    private static final String STREET = "zz_street_4417";
    private static final String CITY = "zz_city_4417";
    private static final String STRICT = "zz-strict-4417";

    /** The profile that enables the two doubles and the added members. */
    public static class ReplacedSeam implements QuarkusTestProfile {

        @Override
        public Set<Class<?>> getEnabledAlternatives() {
            return Set.of(ReplacedTypeCheck.class, ReplacedAdditionalStorage.class,
                AddedDefinitionMembers.class);
        }
    }

    @Inject TestIdentityAssociation identity;
    @Inject ReplacedTypeCheck typeCheck;
    @Inject ReplacedAdditionalStorage storage;
    @Inject DefinitionMembers injectedMembers;

    private final DefinitionFixture plant = new DefinitionFixture(InstanceWire.TENANT,
        InstanceWire.SCOPE);

    @BeforeEach
    void stage() {
        PlatformFixture.grantDirectoryAccess();
        InstanceWire.asOfKind(identity, TokenPrincipal.HUMAN, InstanceWire.CONSOLE);
        typeCheck.reset();
        storage.reset();
    }

    // =======================================================================
    // The declaration
    // =======================================================================

    @Test
    @SuppressWarnings("unchecked")
    void the_declaration_of_define_carries_the_members_the_build_adds() {
        assertThat(ClientProxy.unwrap(injectedMembers).getClass())
            .isEqualTo(AddedDefinitionMembers.class);
        Response served = given().get("/api/declaration");
        assertThat(served.statusCode()).as(served.asString()).isEqualTo(200);
        List<Map<String, Object>> calls = served.jsonPath().getList("calls");
        Map<String, Object> define = calls.stream()
            .filter(call -> "dispatch_define".equals(call.get("call"))).findFirst().orElseThrow();
        Map<String, List<String>> items = new LinkedHashMap<>();
        for (Map<String, Object> argument : (List<Map<String, Object>>) define.get("arguments")) {
            Object members = argument.get("items");
            if (members != null) {
                items.put(String.valueOf(argument.get(NAME)),
                    ((List<Map<String, Object>>) members).stream()
                        .map(member -> String.valueOf(member.get(NAME))).toList());
            }
        }
        assertThat(items.get(SCHEMA)).as("an entry of the schema, the added member last")
            .containsExactly(NAME, TYPE, "enumeration", "many", PARENT,
                AddedDefinitionMembers.FIELD_MEMBER);
        assertThat(items.get(ACTIVITIES)).as("an entry of the activities, the added member last")
            .endsWith("may_ask", AddedDefinitionMembers.ACTIVITY_MEMBER);
    }

    // =======================================================================
    // The type check
    // =======================================================================

    @Test
    void define_asks_the_type_check_once_before_anything_is_written_with_the_version_as_sent() {
        Planted planted = planted("seam-asked");
        typeCheck.watch(InstanceWire.SCOPE, planted.selectorId());
        typeCheck.admitDefinitions(true);

        Map<String, Object> answered = answered(call(false, planted.selector(), version()));

        assertThat(answered).containsEntry("version", 2);
        assertThat(typeCheck.definitionCalls()).as("asked exactly once").hasSize(1);
        ReplacedTypeCheck.DefinitionCall asked = typeCheck.definitionCalls().get(0);
        assertThat(asked.versions())
            .as("before anything was written: the selector still had its one version")
            .isEqualTo(1);
        assertThat(asked.version().schema())
            .extracting(DefinitionView.SchemaField::name, DefinitionView.SchemaField::type,
                DefinitionView.SchemaField::parent)
            .as("each field with its type and the position of its parent, as sent")
            .containsExactly(tuple(SUMMARY, "text", null),
                tuple(ADDRESS, "record", null),
                tuple(STREET, "text", 1),
                tuple(CITY, "text", 1));
        assertThat(asked.version().added()).as("each added member at its entry, as sent")
            .isEqualTo(new DefinitionService.Added(
                List.of(Map.of(), Map.of(AddedDefinitionMembers.FIELD_MEMBER, STRICT),
                    Map.of(), Map.of()),
                List.of(Map.of(AddedDefinitionMembers.ACTIVITY_MEMBER, Map.of("level", 2)))));
    }

    @Test
    void a_refusal_of_the_type_check_refuses_define_by_its_code_and_path_and_writes_nothing() {
        Planted planted = planted("seam-refused");
        Map<String, Long> before = DefinitionFixture.rowCounts();
        List<String> wrong = new ArrayList<>();

        typeCheck.armDefinition(new DefinitionRefusal(FieldRefusal.Code.CONTRACT_FIELD_MISTYPED,
            DefinitionRefusal.Part.SCHEMA, 2));
        for (boolean rest : new boolean[] {false, true}) {
            expect(wrong, rest, call(rest, planted.selector(), version()), "ARGUMENT_INVALID",
                "fields.schema[2]");
        }
        typeCheck.armDefinition(new DefinitionRefusal(
            FieldRefusal.Code.CONTRACT_FIELD_UNDECLARED, DefinitionRefusal.Part.ACTIVITIES, 0));
        for (boolean rest : new boolean[] {false, true}) {
            expect(wrong, rest, call(rest, planted.selector(), version()), "ARGUMENT_UNKNOWN",
                "fields.activities[0]");
        }
        assertThat(wrong).as("each refusal by the code and the path the double named, and no "
            + "name the caller sent").isEmpty();
        assertThat(typeCheck.definitionCalls()).as("asked once per call").hasSize(4);
        assertThat(DefinitionFixture.rowCounts()).as("no version and no act was written")
            .isEqualTo(before);
        assertThat(storage.definitionCalls()).as("and the additional store was not called")
            .isEmpty();

        typeCheck.armDefinition(null);
        typeCheck.admitDefinitions(true);
        assertThat(answered(call(true, planted.selector(), version())))
            .as("RED STATE, observed: the same version, admitted, is written, so it was the "
                + "double alone that refused it")
            .containsEntry("version", 2);
    }

    // =======================================================================
    // The additional store
    // =======================================================================

    @Test
    void the_additional_store_is_called_once_after_the_version_in_its_transaction() {
        Planted planted = planted("seam-stored");
        typeCheck.admitDefinitions(true);
        storage.watch(InstanceWire.SCOPE);

        answered(call(false, planted.selector(), version()));

        assertThat(storage.definitionCalls()).as("called exactly once").hasSize(1);
        ReplacedAdditionalStorage.DefinitionCall stored = storage.definitionCalls().get(0);
        assertThat(List.of(stored.number(), stored.fields(), stored.acts()))
            .as("with the version written, its fields and its act already written")
            .containsExactly(2, List.of(SUMMARY, ADDRESS, STREET, CITY), 1);
        assertThat(stored.added().fields().get(1))
            .as("and the added members as sent")
            .isEqualTo(Map.of(AddedDefinitionMembers.FIELD_MEMBER, STRICT));
        assertThat(stored.added().activities().get(0))
            .isEqualTo(Map.of(AddedDefinitionMembers.ACTIVITY_MEMBER, Map.of("level", 2)));
        assertThat(stored.transaction()).as("within the transaction of define")
            .isNotEqualTo("none");
    }

    @Test
    void a_failure_of_the_additional_store_rolls_define_back() {
        Planted planted = planted("seam-failed");
        typeCheck.admitDefinitions(true);
        Map<String, Long> before = DefinitionFixture.rowCounts();

        storage.arm(true);
        for (boolean rest : new boolean[] {false, true}) {
            Map<String, Object> refused = envelope(rest,
                call(rest, planted.selector(), version()));
            assertThat(refused.get(REASON)).as(String.valueOf(refused))
                .isEqualTo("UNEXPECTED_FAILURE");
        }
        assertThat(storage.definitionCalls()).as("called for each define").hasSize(2);
        assertThat(DefinitionFixture.rowCounts()).as("no version and no act stays written")
            .isEqualTo(before);

        storage.arm(false);
        assertThat(answered(call(true, planted.selector(), version())))
            .as("RED STATE, observed: the same define is written where the store takes it")
            .containsEntry("version", 2);
    }

    // =======================================================================
    // A member
    // =======================================================================

    @Test
    void a_field_with_two_members_is_written_with_their_parent_and_read_back_by_its_position() {
        Planted planted = planted("seam-member");
        typeCheck.admitDefinitions(true);

        Map<String, Object> answered = answered(call(true, planted.selector(), version()));

        assertThat(schemaOf(answered)).as("the answer of define names the parent of a member")
            .containsExactly(entry(SUMMARY, "text", null), entry(ADDRESS, "record", null),
                entry(STREET, "text", 1), entry(CITY, "text", 1));
        Response read = given().get("/api/" + InstanceWire.SLUG + "/" + planted.selector()
            + ":read_definition?version=2");
        assertThat(read.statusCode()).as(read.asString()).isEqualTo(200);
        assertThat(schemaOf(InstanceWire.object(read, FIELDS)))
            .as("the read of the definition answers parent on each member, on no other field")
            .containsExactly(entry(SUMMARY, "text", null), entry(ADDRESS, "record", null),
                entry(STREET, "text", 1), entry(CITY, "text", 1));
        assertThat(InstanceWire.rows("SELECT f.name, p.name AS parent FROM dispatch.control_field f "
                + "JOIN dispatch.definition_version v ON v.id = f.definition_version_id "
                + "JOIN dispatch.selector s ON s.id = v.selector_id "
                + "LEFT JOIN dispatch.control_field p ON p.id = f.parent_field_id "
                + "WHERE s.name = ? AND v.version = 2 ORDER BY f.id", planted.selector()))
            .as("control_field.parent_field_id names the field of the members")
            .containsExactly(row(SUMMARY, null), row(ADDRESS, null), row(STREET, ADDRESS),
                row(CITY, ADDRESS));
    }

    // -----------------------------------------------------------------------
    // The planting and the calls
    // -----------------------------------------------------------------------

    /** The planted selector, its surrogate, and its version 1. */
    record Planted(String selector, long selectorId) {
    }

    /** A selector with a seeded version 1 of one text field and one activity. */
    private Planted planted(String prefix) {
        String name = prefix + "-" + InstanceWire.suffix();
        long selector = plant.selector(name);
        long version = plant.version(selector, 1, "active", true, false, false);
        long summary = plant.field(version, SUMMARY, "text", null);
        plant.activity(version, "review", false, false, false, "text", true);
        plant.startField(version, summary, false);
        return new Planted(name, selector);
    }

    /**
     * The version written here: a text, a record field with two members, the
     * second field carrying the added member, and an activity carrying its
     * added member; the start contract names the text and the record field.
     */
    private static Map<String, Object> version() {
        Map<String, Object> version = new LinkedHashMap<>();
        version.put("verdict_required", false);
        version.put("outcome_required", false);
        version.put(SCHEMA, List.of(field(SUMMARY, "text", null),
            withMember(field(ADDRESS, "record", null)),
            field(STREET, "text", 1), field(CITY, "text", 1)));
        Map<String, Object> activity = new LinkedHashMap<>();
        activity.put(NAME, "review");
        activity.put("verdict_required", false);
        activity.put("outcome_required", false);
        activity.put("criteria_required", false);
        activity.put("input_kind", "text");
        activity.put("may_ask", true);
        activity.put(AddedDefinitionMembers.ACTIVITY_MEMBER, Map.of("level", 2));
        version.put(ACTIVITIES, List.of(activity));
        version.put("start_contract", List.of(Map.of("field", SUMMARY, "required", false),
            Map.of("field", ADDRESS, "required", false)));
        return version;
    }

    private static Map<String, Object> field(String name, String type, @Nullable Integer parent) {
        Map<String, Object> field = new LinkedHashMap<>();
        field.put(NAME, name);
        field.put(TYPE, type);
        if (parent != null) {
            field.put(PARENT, parent);
        }
        return field;
    }

    private static Map<String, Object> withMember(Map<String, Object> field) {
        field.put(AddedDefinitionMembers.FIELD_MEMBER, STRICT);
        return field;
    }

    private static List<Object> entry(String name, String type, @Nullable Integer parent) {
        List<Object> entry = new ArrayList<>();
        entry.add(name);
        entry.add(type);
        entry.add(parent);
        return entry;
    }

    private static Map<String, Object> row(String name, @Nullable String parent) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put(NAME, name);
        row.put(PARENT, parent);
        return row;
    }

    /** The name, the type and the parent of each entry of the schema an answer carries. */
    @SuppressWarnings("unchecked")
    private static List<List<Object>> schemaOf(Map<String, Object> fields) {
        return ((List<Map<String, Object>>) fields.get(SCHEMA)).stream()
            .map(entry -> {
                assertThat(entry.containsKey(PARENT)).as("parent is answered on a member only")
                    .isEqualTo(entry.get(PARENT) != null);
                Object parent = entry.get(PARENT);
                return entry(String.valueOf(entry.get(NAME)), String.valueOf(entry.get(TYPE)),
                    parent == null ? null : ((Number) parent).intValue());
            })
            .toList();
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

    /** The envelope of a refused call, on the surface it was made on. */
    private static Map<String, Object> envelope(boolean rest, Response refused) {
        return rest ? InstanceWire.object(refused, "$") : InstanceWire.refusal(refused);
    }

    /** One refusal of define: its code, its one offender, and no name the caller sent. */
    private static void expect(List<String> wrong, boolean rest, Response refused, String code,
                               String path) {
        String at = path + (rest ? " over REST" : " over MCP");
        Map<String, Object> envelope = envelope(rest, refused);
        if (!code.equals(envelope.get(REASON))
                || !List.of(path).equals(InstanceWire.data(envelope).get(OFFENDERS))) {
            wrong.add(at + ": " + refused.asString());
        }
        for (String name : List.of(ADDRESS, STREET, CITY, STRICT)) {
            if (refused.asString().contains(name)) {
                wrong.add(at + ": gives back " + name);
            }
        }
    }
}
