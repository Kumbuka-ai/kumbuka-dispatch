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
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The path for versions of the type of a selector on both surfaces, against
 * the store under the runtime role (REA-0026 S4, D6, D7, D27 to D29).
 *
 * <ul>
 *   <li><b>A version written and put in force.</b> A person holding {@code
 *       dispatch.schema.manage} writes version 2 of a selector with a list
 *       field and a field of the type {@code secret_ref} with {@code define},
 *       and puts it in force with {@code activate}: version 2 carries its
 *       mark of activation and is active, version 1 carries its mark of
 *       leaving force and is retired; an instance started before keeps
 *       version 1, one started after is bound to version 2 and takes a list;
 *       {@code read_definition} without a version answers version 2 with
 *       {@code many}, with version 1 the old one; one act of each kind stands
 *       on version 2. The red state is the same start and read before the
 *       activation, bound to version 1, which refuses the list.</li>
 *   <li><b>The refusals of {@code activate}</b>, none of which writes a mark,
 *       a state or an act: a version in force and one that was
 *       ({@code TRANSITION_REFUSED}), a number the selector does not hold
 *       ({@code NOT_FOUND}), a caller without the permission ({@code
 *       ROLE_INSUFFICIENT}), and a caller holding it whose token names it
 *       technical, internal or nothing ({@code ROLE_INSUFFICIENT}, a message
 *       of its own). The red state is the same call on the draft by a
 *       person, which is taken.</li>
 *   <li><b>The refusals of {@code define}</b>, none of which writes a row:
 *       each departure from the form of a version as {@code
 *       ARGUMENT_INVALID}, naming the element by its path and no value, a
 *       parent that is no earlier position and a contract naming a member
 *       among them; each entry the type check of the community build does not
 *       carry -- record, versioned_ref, a type outside the catalogue, a field
 *       under a parent -- as {@code ARGUMENT_INVALID} at the path of the
 *       entry, with no name the caller sent (REA-0027 D7, D22); a rule, an order and a condition as unknown arguments; a
 *       selector the scope does not declare as one, which {@code define}
 *       never declares. The red state is the same version, written right,
 *       which is taken.</li>
 * </ul>
 *
 * <p>Every expectation is written here or read from the store by SQL; the
 * caller's identity, its roles and the kind of its identity are set as the
 * verified token would carry them.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class SchemaVersionIT {

    private static final String FIELDS = InstanceWire.FIELDS;
    private static final String SCOPE = "scope";
    private static final String SELECTOR = "selector";
    private static final String VERSION = "version";
    private static final String STATE = "state";
    private static final String NAME = "name";
    private static final String TYPE = "type";
    private static final String MANY = "many";
    private static final String ENUMERATION = "enumeration";
    private static final String SCHEMA = "schema";
    private static final String REASON = "reason";
    private static final String OFFENDERS = "offenders";
    private static final String DRAFT = "draft";
    private static final String ACTIVE = "active";
    private static final String RETIRED = "retired";
    private static final String HUMAN = TokenPrincipal.HUMAN;
    private static final String SUMMARY = "summary";
    private static final String TAGS = "tags";
    private static final String API_KEY = "api_key";
    private static final String LEVEL = "level";

    /** A value a caller sends that no refusal may give back. */
    private static final String MARKED = "zz-marked-version-5521";

    /** A name of a field a caller sends that no refusal may give back. */
    private static final String MARKED_NAME = "zz_marked_field_5521";

    private static final String VERSIONS = "SELECT v.version, v.state, "
        + "v.activated_at IS NOT NULL AS activated, v.left_force_at IS NOT NULL AS left_force "
        + "FROM dispatch.definition_version v JOIN dispatch.selector s ON s.id = v.selector_id "
        + "WHERE s.name = ? ORDER BY v.version";

    @Inject TestIdentityAssociation identity;

    private final DefinitionFixture plant = new DefinitionFixture(InstanceWire.TENANT,
        InstanceWire.SCOPE);

    @BeforeEach
    void stage() {
        PlatformFixture.grantDirectoryAccess();
        InstanceWire.asOfKind(identity, HUMAN, InstanceWire.CONSOLE);
    }

    // =======================================================================
    // A version written and put in force
    // =======================================================================

    @Test
    void a_version_written_and_put_in_force_over_mcp_binds_the_starts_after_it() {
        writtenAndPutInForce(false);
    }

    @Test
    void a_version_written_and_put_in_force_over_rest_binds_the_starts_after_it() {
        writtenAndPutInForce(true);
    }

    private void writtenAndPutInForce(boolean rest) {
        Planted planted = planted("in-force");
        String before = started(planted.selector(), Map.of(SUMMARY, "before"));
        Map<String, Object> listed = new LinkedHashMap<>();
        listed.put(SUMMARY, "after");
        listed.put(TAGS, List.of("red", "green"));
        listed.put(API_KEY, "vault:kumbuka/api-key");

        assertThat(reasonOf(InstanceWire.mcp("dispatch_start", InstanceWire.startArguments(
                planted.selector(), Map.of("title", "a list", "values", listed)))))
            .as("RED STATE, observed: before the activation the start is bound to version 1, "
                + "which declares no list, and the list is refused")
            .isEqualTo("ARGUMENT_UNKNOWN");

        Map<String, Object> defined = answered(call(rest, "define", planted.selector(),
            Map.of(FIELDS, version())));
        assertThat(defined).containsEntry(VERSION, 2).containsEntry(STATE, DRAFT)
            .containsEntry(SELECTOR, planted.selector());
        assertThat(defined.get(SCHEMA)).as("the version reads back as it was written")
            .isEqualTo(List.of(field(SUMMARY, "text", null, false),
                field(TAGS, "text", null, true), field(API_KEY, "secret_ref", null, false),
                field(LEVEL, "choice", "levels", false)));
        assertThat(read(planted.selector(), null)).as("RED STATE, observed: the draft is not "
            + "in force; version 1 still answers").containsEntry(VERSION, 1);

        Map<String, Object> activated = answered(call(rest, "activate", planted.selector(),
            Map.of(VERSION, 2)));
        assertThat(activated).containsEntry(VERSION, 2).containsEntry(STATE, ACTIVE);

        assertThat(InstanceWire.rows(VERSIONS, planted.selector()))
            .as("version 2 carries its mark of activation and is active; version 1 its mark "
                + "of leaving force, and is retired")
            .containsExactly(
                Map.of(VERSION, 1, STATE, RETIRED, "activated", true, "left_force", true),
                Map.of(VERSION, 2, STATE, ACTIVE, "activated", true, "left_force", false));
        assertThat(versionOf(before)).as("the instance started before keeps version 1")
            .isEqualTo(1);

        String after = started(planted.selector(), listed);
        assertThat(versionOf(after)).as("an instance started after is bound to version 2")
            .isEqualTo(2);
        assertThat(InstanceWire.rows("SELECT e.text_value FROM dispatch.field_list_element e "
                + "JOIN dispatch.field_list l ON l.id = e.field_list_id "
                + "JOIN dispatch.act a ON a.id = l.act_id "
                + "WHERE a.instance_id = ? ORDER BY e.ordinal",
                InstanceWire.instanceId(after)))
            .as("and takes the list, in its order")
            .containsExactly(Map.of("text_value", "red"), Map.of("text_value", "green"));

        Map<String, Object> inForce = read(planted.selector(), null);
        assertThat(inForce).as("read_definition without a version answers version 2")
            .containsEntry(VERSION, 2);
        assertThat(inForce.get(SCHEMA)).as("with many on every entry")
            .isEqualTo(defined.get(SCHEMA));
        assertThat(read(planted.selector(), 1)).as("and with version 1 the old one")
            .containsEntry(VERSION, 1).containsEntry(STATE, RETIRED);

        assertThat(InstanceWire.rows("SELECT a.sequence, a.kind, a.actor_subject, a.permission, "
                + "a.path, a.authentication_level FROM dispatch.definition_act a "
                + "JOIN dispatch.definition_version v ON v.id = a.definition_version_id "
                + "JOIN dispatch.selector s ON s.id = v.selector_id "
                + "WHERE s.name = ? ORDER BY a.sequence", planted.selector()))
            .as("one act of each kind stands on version 2, with the provenance of a call over "
                + "an interface")
            .containsExactly(act(1, "define"), act(2, "activate"));
    }

    // =======================================================================
    // What activate refuses
    // =======================================================================

    @Test
    void activate_refuses_a_version_in_force_or_out_of_it_an_unknown_one_and_a_caller_not_a_person() {
        Planted planted = planted("refusals");
        String selector = planted.selector();
        answered(call(false, "define", selector, Map.of(FIELDS, version())));
        answered(call(false, "define", selector, Map.of(FIELDS, version())));
        answered(call(false, "activate", selector, Map.of(VERSION, 3)));
        Object standing = InstanceWire.rows(VERSIONS, selector);
        long acts = acts(selector);

        List<String> wrong = new ArrayList<>();
        for (boolean rest : new boolean[] {false, true}) {
            InstanceWire.asOfKind(identity, HUMAN, InstanceWire.CONSOLE);
            expect(wrong, rest, "in force", call(rest, "activate", selector, Map.of(VERSION, 3)),
                "TRANSITION_REFUSED", 409, ACTIVE);
            expect(wrong, rest, "was in force", call(rest, "activate", selector,
                Map.of(VERSION, 1)), "TRANSITION_REFUSED", 409, RETIRED);
            expect(wrong, rest, "an unknown number", call(rest, "activate", selector,
                Map.of(VERSION, 9)), "NOT_FOUND", 404, null);

            InstanceWire.asOfKind(identity, HUMAN, InstanceWire.EXECUTOR);
            expect(wrong, rest, "without the permission", call(rest, "activate", selector,
                Map.of(VERSION, 2)), "ROLE_INSUFFICIENT", 403, null);
            for (String kind : new String[] {TokenPrincipal.TECHNICAL, TokenPrincipal.INTERNAL,
                    null}) {
                InstanceWire.asOfKind(identity, kind, InstanceWire.CONSOLE);
                Response refused = call(rest, "activate", selector, Map.of(VERSION, 2));
                expect(wrong, rest, "an identity of the kind " + kind, refused,
                    "ROLE_INSUFFICIENT", 403, null);
                if (!String.valueOf(message(rest, refused)).contains("is made by a person")) {
                    wrong.add(kind + ": not the message of a call a person makes: "
                        + refused.asString());
                }
            }
        }
        assertThat(wrong).as("each refusal of activate under its code").isEmpty();
        assertThat(InstanceWire.rows(VERSIONS, selector))
            .as("no refusal wrote a mark or a state").isEqualTo(standing);
        assertThat(acts(selector)).as("and none an act").isEqualTo(acts);

        InstanceWire.asOfKind(identity, HUMAN, InstanceWire.CONSOLE);
        assertThat(answered(call(true, "activate", selector, Map.of(VERSION, 2))))
            .as("RED STATE, observed: the same call on the draft by a person is taken")
            .containsEntry(VERSION, 2).containsEntry(STATE, ACTIVE);
        assertThat(InstanceWire.rows(VERSIONS, selector)).isNotEqualTo(standing);
    }

    // =======================================================================
    // What define refuses
    // =======================================================================

    @Test
    void define_refuses_what_the_catalogue_check_cannot_take_naming_the_element_and_no_value() {
        Planted planted = planted("define-refusals");
        String selector = planted.selector();
        String undeclaredEnumeration = "zz_" + MARKED.replace('-', '_');
        List<Invalid> invalid = List.of(
            new Invalid("fields.schema[1].parent", with(SCHEMA, List.of(
                field("a", "text", null, false), member("b", "text", 1)))),
            new Invalid("fields.schema[1].parent", with(SCHEMA, List.of(
                field("a", "text", null, false), member("b", "text", 5)))),
            new Invalid("fields.schema[1].parent", with(SCHEMA, List.of(
                field("a", "text", null, false), member("b", "text", -1)))),
            new Invalid("fields.schema[1].parent", with(SCHEMA, List.of(
                field("a", "text", null, false), member("b", "text", "0")))),
            new Invalid("fields.schema[2].name", with(SCHEMA, List.of(
                field("a", "text", null, false), member(MARKED_NAME, "text", 0),
                member(MARKED_NAME, "date", 0)))),
            new Invalid("fields.start_contract[0].field", withMember()),
            new Invalid("fields.schema[3].enumeration", with(SCHEMA, List.of(
                field(SUMMARY, "text", null, false), field(TAGS, "text", null, true),
                field(API_KEY, "secret_ref", null, false), field(LEVEL, "choice", null, false)))),
            new Invalid("fields.schema[0].enumeration", with(SCHEMA, List.of(
                field(SUMMARY, "text", "levels", false), field(LEVEL, "choice", "levels",
                    false)))),
            new Invalid("fields.schema[3].enumeration", with(SCHEMA, List.of(
                field(SUMMARY, "text", null, false), field(TAGS, "text", null, true),
                field(API_KEY, "secret_ref", null, false),
                field(LEVEL, "choice", undeclaredEnumeration, false)))),
            new Invalid("fields.start_contract[0].field", with("start_contract",
                List.of(contract(MARKED, false)))),
            new Invalid("fields.activities[0].result_contract[0].field", with("activities",
                List.of(activity(List.of(contract(MARKED, true)))))),
            new Invalid("fields.schema[1].name", with(SCHEMA, List.of(
                field(SUMMARY, "text", null, false), field(SUMMARY, "date", null, false)))),
            new Invalid("fields.schema[0].name", with(SCHEMA, List.of(
                field(MARKED, "text", null, false)))));
        Map<String, Long> counted = DefinitionFixture.rowCounts();

        List<String> wrong = new ArrayList<>();
        for (Invalid one : invalid) {
            for (boolean rest : new boolean[] {false, true}) {
                Response refused = call(rest, "define", selector, Map.of(FIELDS, one.fields()));
                String at = one.path() + (rest ? " over REST" : " over MCP");
                Map<String, Object> envelope = envelope(rest, refused);
                if (!"ARGUMENT_INVALID".equals(envelope.get(REASON))
                        || !List.of(one.path()).equals(data(envelope).get(OFFENDERS))) {
                    wrong.add(at + ": " + refused.asString());
                }
                if (refused.asString().contains(MARKED)
                        || refused.asString().contains(MARKED_NAME)
                        || refused.asString().contains(undeclaredEnumeration)) {
                    wrong.add(at + ": gives back a value the caller sent");
                }
            }
        }
        for (String member : List.of("rules", "order", "condition")) {
            for (boolean rest : new boolean[] {false, true}) {
                Map<String, Object> carrying = new LinkedHashMap<>(version());
                carrying.put(member, List.of(MARKED));
                Map<String, Object> refused = envelope(rest, call(rest, "define", selector,
                    Map.of(FIELDS, carrying)));
                if (!"ARGUMENT_UNKNOWN".equals(refused.get(REASON))) {
                    wrong.add(member + (rest ? " over REST: " : " over MCP: ") + refused);
                }
            }
        }
        Map<String, Object> conditioned = new LinkedHashMap<>(activity(List.of()));
        conditioned.put("condition", MARKED);
        assertThat(envelope(false, call(false, "define", selector, Map.of(FIELDS,
                with("activities", List.of(conditioned)))))).as("a condition on an activity")
            .containsEntry(REASON, "ARGUMENT_UNKNOWN");
        String undeclared = "undeclared-" + InstanceWire.suffix();
        for (boolean rest : new boolean[] {false, true}) {
            Map<String, Object> refused = envelope(rest, call(rest, "define", undeclared,
                Map.of(FIELDS, version())));
            if (!"NOT_FOUND".equals(refused.get(REASON))) {
                wrong.add("an undeclared selector" + (rest ? " over REST: " : " over MCP: ")
                    + refused);
            }
        }
        assertThat(wrong).as("each refusal of define, by its path, with no value").isEmpty();
        assertThat(InstanceWire.single("SELECT count(*) FROM dispatch.selector WHERE name = ?",
                undeclared))
            .as("define declares no selector (ADR-0012)").isZero();
        assertThat(DefinitionFixture.rowCounts()).as("no refusal wrote a row")
            .isEqualTo(counted);

        assertThat(answered(call(true, "define", selector, Map.of(FIELDS, version()))))
            .as("RED STATE, observed: the version written right is taken")
            .containsEntry(VERSION, 2);
        assertThat(DefinitionFixture.rowCounts()).isNotEqualTo(counted);
    }

    /**
     * The type check of the community build at {@code define} (REA-0027 D7,
     * D22): a field of the type record, one of the type versioned_ref, one of
     * a type outside the catalogue and one with a parent on a text are each
     * refused as {@code CONTRACT_FIELD_MISTYPED}, which the wire carries as
     * {@code ARGUMENT_INVALID} with the message of an entry of {@code define},
     * at the path of the entry and never by a name the caller sent; two
     * members of one name under different parents pass the form and meet the
     * check. A member the community declaration does not know stays an
     * unknown member of the form. A version with fields of both types is
     * refused before it is written: no version and no act stand after it.
     */
    @Test
    void the_community_type_check_refuses_record_versioned_ref_and_a_member_at_define_by_the_entry() {
        Planted planted = planted("define-community");
        String selector = planted.selector();
        List<Invalid> mistyped = List.of(
            new Invalid("fields.schema[1]", bare(List.of(
                field("amount", "number", null, false),
                field(MARKED_NAME, "record", null, false)))),
            new Invalid("fields.schema[2]", bare(List.of(
                field("a", "text", null, false), field("b", "text", null, false),
                field(MARKED_NAME, "versioned_ref", null, true)))),
            new Invalid("fields.schema[0]", bare(List.of(
                field(MARKED_NAME, "colour", null, false)))),
            new Invalid("fields.schema[1]", bare(List.of(
                field("amount", "text", null, false), member(MARKED_NAME, "text", 0)))),
            new Invalid("fields.schema[2]", bare(List.of(
                field("a", "text", null, false), field("b", "text", null, false),
                member(MARKED_NAME, "text", 0), member(MARKED_NAME, "text", 1)))),
            new Invalid("fields.schema[0]", bare(List.of(
                field(MARKED_NAME, "record", null, false),
                field("pinned", "versioned_ref", null, false)))));
        Map<String, Long> counted = DefinitionFixture.rowCounts();
        long acts = acts(selector);

        List<String> wrong = new ArrayList<>();
        for (Invalid one : mistyped) {
            for (boolean rest : new boolean[] {false, true}) {
                Response refused = call(rest, "define", selector, Map.of(FIELDS, one.fields()));
                String at = one.path() + (rest ? " over REST" : " over MCP");
                Map<String, Object> envelope = envelope(rest, refused);
                if (!"ARGUMENT_INVALID".equals(envelope.get(REASON))
                        || !List.of(one.path()).equals(data(envelope).get(OFFENDERS))
                        || !String.valueOf(envelope.get("message"))
                            .contains("named by its position in data.offenders, of a type this "
                                + "build does not carry")) {
                    wrong.add(at + ": " + refused.asString());
                }
                if (refused.asString().contains(MARKED_NAME)) {
                    wrong.add(at + ": gives back a name the caller sent");
                }
            }
        }
        for (boolean rest : new boolean[] {false, true}) {
            Map<String, Object> carrying = new LinkedHashMap<>(field("added", "text", null,
                false));
            carrying.put("test_mark", MARKED);
            Map<String, Object> refused = envelope(rest, call(rest, "define", selector,
                Map.of(FIELDS, bare(List.of(carrying)))));
            if (!"ARGUMENT_UNKNOWN".equals(refused.get(REASON))) {
                wrong.add("a member the community build does not declare"
                    + (rest ? " over REST: " : " over MCP: ") + refused);
            }
        }
        assertThat(wrong).as("each entry the community build does not carry, by the path of the "
            + "entry and with no name the caller sent").isEmpty();
        assertThat(DefinitionFixture.rowCounts()).as("no refusal wrote a row")
            .isEqualTo(counted);
        assertThat(acts(selector)).as("no act was appended").isEqualTo(acts);
        assertThat(InstanceWire.rows(VERSIONS, selector)).as("and no version stands beside 1")
            .hasSize(1);

        assertThat(answered(call(false, "define", selector, Map.of(FIELDS, version()))))
            .as("RED STATE, observed: the version of community types, none under a parent, is "
                + "taken")
            .containsEntry(VERSION, 2);
    }

    // -----------------------------------------------------------------------
    // The planting and the calls
    // -----------------------------------------------------------------------

    /** The planted selector and its version 1. */
    record Planted(String selector, long version) {
    }

    /** A version {@code define} refuses, and the path of the element its refusal names. */
    record Invalid(String path, Map<String, Object> fields) {
    }

    /**
     * A selector with a seeded version 1, active and not yet marked: a text
     * field {@code summary} in its start contract and one activity.
     */
    private Planted planted(String prefix) {
        String name = prefix + "-" + InstanceWire.suffix();
        long version = plant.version(plant.selector(name), 1, ACTIVE, true, false, false);
        long summary = plant.field(version, SUMMARY, "text", null);
        plant.activity(version, "review", false, false, false, "text", true);
        plant.startField(version, summary, false);
        return new Planted(name, version);
    }

    /** The version {@code define} writes here: a list field, a secret reference, a choice. */
    private static Map<String, Object> version() {
        Map<String, Object> version = new LinkedHashMap<>();
        version.put("verdict_required", false);
        version.put("outcome_required", false);
        version.put("outcome_labels", List.of("approved", "declined"));
        version.put(SCHEMA, List.of(field(SUMMARY, "text", null, false),
            field(TAGS, "text", null, true), field(API_KEY, "secret_ref", null, false),
            field(LEVEL, "choice", "levels", false)));
        version.put("enumerations", List.of(Map.of(NAME, "levels",
            "values", List.of("low", "high"))));
        version.put("activities", List.of(activity(List.of(contract(LEVEL, true)))));
        version.put("start_contract", List.of(contract(SUMMARY, false), contract(TAGS, false),
            contract(API_KEY, false)));
        return version;
    }

    /**
     * The version with a member of the text field {@code summary}, whose name
     * the start contract names: a contract names fields without a parent
     * alone (REA-0027 D22).
     */
    private static Map<String, Object> withMember() {
        Map<String, Object> changed = new LinkedHashMap<>(version());
        List<Map<String, Object>> schema = new ArrayList<>();
        schema.add(field(SUMMARY, "text", null, false));
        schema.add(member(MARKED_NAME, "text", 0));
        changed.put(SCHEMA, schema);
        changed.put("start_contract", List.of(contract(MARKED_NAME, false)));
        changed.put("activities", List.of(activity(List.of())));
        return changed;
    }

    /** The version with the schema given and contracts that name no field. */
    private static Map<String, Object> bare(List<Map<String, Object>> schema) {
        Map<String, Object> changed = new LinkedHashMap<>(version());
        changed.put(SCHEMA, schema);
        changed.put("start_contract", List.of());
        changed.put("activities", List.of(activity(List.of())));
        return changed;
    }

    /** The version, one member replaced. */
    private static Map<String, Object> with(String member, Object value) {
        Map<String, Object> changed = new LinkedHashMap<>(version());
        changed.put(member, value);
        return changed;
    }

    /** A schema entry as the read of a definition answers it. */
    private static Map<String, Object> field(String name, String type,
                                             @Nullable String enumeration, boolean many) {
        Map<String, Object> field = new LinkedHashMap<>();
        field.put(NAME, name);
        field.put(TYPE, type);
        if (enumeration != null) {
            field.put(ENUMERATION, enumeration);
        }
        field.put(MANY, many);
        return field;
    }

    /** A schema entry with a parent, as the form of {@code define} takes it (REA-0027 D22). */
    private static Map<String, Object> member(String name, String type, Object parent) {
        Map<String, Object> member = field(name, type, null, false);
        member.put("parent", parent);
        return member;
    }

    private static Map<String, Object> contract(String field, boolean required) {
        return Map.of("field", field, "required", required);
    }

    private static Map<String, Object> activity(List<Map<String, Object>> contract) {
        Map<String, Object> activity = new LinkedHashMap<>();
        activity.put(NAME, "review");
        activity.put("verdict_required", false);
        activity.put("outcome_required", false);
        activity.put("criteria_required", false);
        activity.put("outcome_labels", List.of("done"));
        activity.put("result_contract", contract);
        activity.put("input_kind", "text");
        activity.put("may_ask", true);
        return activity;
    }

    private static Map<String, Object> act(int sequence, String kind) {
        Map<String, Object> act = new LinkedHashMap<>();
        act.put("sequence", sequence);
        act.put("kind", kind);
        act.put("actor_subject", InstanceWire.SUBJECT);
        act.put("permission", "dispatch.schema.manage");
        act.put("path", "interface");
        act.put("authentication_level", null);
        return act;
    }

    /** One call on the collection of a selector of the probing scope, on the surface named. */
    private static Response call(boolean rest, String verb, String selector,
                                 Map<String, Object> arguments) {
        if (rest) {
            return given().contentType(ContentType.JSON).body(arguments)
                .post("/api/" + InstanceWire.SLUG + "/" + selector + ":" + verb);
        }
        Map<String, Object> named = new LinkedHashMap<>(arguments);
        named.put(SCOPE, InstanceWire.SLUG);
        named.put(SELECTOR, selector);
        return InstanceWire.mcp("dispatch_" + verb, named);
    }

    /** The fields of a call answered on either surface. */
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

    @SuppressWarnings("unchecked")
    private static Map<String, Object> data(Map<String, Object> envelope) {
        Object data = envelope.get("data");
        return data instanceof Map<?, ?> ? (Map<String, Object>) data : Map.of();
    }

    private static @Nullable Object message(boolean rest, Response refused) {
        return envelope(rest, refused).get("message");
    }

    /** One refusal of activate: its code, its status on REST, and the version's state where named. */
    private static void expect(List<String> wrong, boolean rest, String what, Response refused,
                               String code, int status, @Nullable String state) {
        String at = what + (rest ? " over REST" : " over MCP");
        Map<String, Object> envelope = envelope(rest, refused);
        if (!code.equals(envelope.get(REASON)) || rest && refused.statusCode() != status) {
            wrong.add(at + ": " + refused.statusCode() + " " + refused.asString());
        } else if (state != null && !state.equals(data(envelope).get(STATE))) {
            wrong.add(at + ": data.state " + data(envelope).get(STATE));
        }
    }

    private static String reasonOf(Response mcp) {
        return String.valueOf(InstanceWire.refusal(mcp).get(REASON));
    }

    /** The read of a definition over REST: the one in force, or the one named. */
    private static Map<String, Object> read(String selector, @Nullable Integer version) {
        Response read = given().get("/api/" + InstanceWire.SLUG + "/" + selector
            + ":read_definition" + (version == null ? "" : "?version=" + version));
        assertThat(read.statusCode()).as(read.asString()).isEqualTo(200);
        return InstanceWire.object(read, FIELDS);
    }

    /** A start over the assistant surface with the values given; answers its address. */
    private static String started(String selector, Map<String, Object> values) {
        Map<String, Object> answer = InstanceWire.answer(InstanceWire.mcp("dispatch_start",
            InstanceWire.startArguments(selector, Map.of("title", "an instance",
                "values", values))));
        return String.valueOf(answer.get(InstanceWire.ADDRESS));
    }

    /** The number of the version the instance at an address is bound to. */
    private static long versionOf(String address) {
        return InstanceWire.single("SELECT v.version FROM dispatch.instance i "
            + "JOIN dispatch.definition_version v ON v.id = i.definition_version_id "
            + "WHERE i.id = ?", InstanceWire.instanceId(address));
    }

    private static long acts(String selector) {
        return InstanceWire.single("SELECT count(*) FROM dispatch.definition_act a "
            + "JOIN dispatch.definition_version v ON v.id = a.definition_version_id "
            + "JOIN dispatch.selector s ON s.id = v.selector_id WHERE s.name = ?", selector);
    }
}
