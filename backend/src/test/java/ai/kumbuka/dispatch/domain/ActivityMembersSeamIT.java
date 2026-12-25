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

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The build test of the core step of REA-0027 D30 (1): the read of the
 * members a build added to the activities of a stored version, with the
 * additional store replaced by a test double, on REST and on MCP.
 *
 * <ul>
 *   <li><b>R1, the members at their activity.</b> With the store answering
 *       the members {@code input_contract} and {@code output_mode} at the
 *       second of two activities, the read of the definition carries both at
 *       exactly that activity, after the members of the core, at no other
 *       activity and at no entry of the schema.</li>
 *   <li><b>R2, a defective answer.</b> With the store answering one map too
 *       few, the read fails as an unexpected failure and answers no part of
 *       the version.</li>
 *   <li><b>{@code define} and {@code activate}</b> answer the version they
 *       wrote without a member at an activity while the store answers some:
 *       the read of D28 (2) and D30 (1) is the read of the definition
 *       alone.</li>
 * </ul>
 *
 * <p>The member names are the test's own and stand for those a build adds
 * (D22); the core names none of them. Runs with the profile of {@link
 * CoreStepSeamIT}, against a real PostgreSQL under the runtime role; every
 * expectation is a literal written here. What the community build answers
 * without the double is {@code CommunitySeamsUnchangedIT}'s.
 */
@QuarkusTest
@TestProfile(CoreStepSeamIT.ReplacedSeams.class)
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class ActivityMembersSeamIT {

    private static final String FIELDS = InstanceWire.FIELDS;
    private static final String SCHEMA = "schema";
    private static final String ACTIVITIES = "activities";
    private static final String NAME = "name";
    private static final String TYPE = "type";
    private static final String SUMMARY = "summary";
    private static final String REVIEW = "review";
    private static final String APPROVE = "approve";
    private static final String INPUT_CONTRACT = "input_contract";
    private static final String OUTPUT_MODE = "output_mode";
    private static final String VERDICT_REQUIRED = "verdict_required";
    private static final String OUTCOME_REQUIRED = "outcome_required";
    private static final String CRITERIA_REQUIRED = "criteria_required";
    private static final String OUTCOME_LABELS = "outcome_labels";
    private static final String RESULT_CONTRACT = "result_contract";
    private static final String INPUT_KIND = "input_kind";
    private static final String MAY_ASK = "may_ask";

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
    // R1 -- the members at their activity
    // =======================================================================

    @Test
    void the_read_of_a_definition_carries_the_stored_members_at_their_activity_alone() {
        String selector = planted("activity-read");
        Map<String, Object> stored = new LinkedHashMap<>();
        stored.put(INPUT_CONTRACT, List.of(Map.of("field", SUMMARY, "required", true)));
        stored.put(OUTPUT_MODE, "structured");
        storage.answerActivityMembers(List.of(Map.of(), stored));

        for (boolean rest : new boolean[] {true, false}) {
            String over = rest ? "over REST" : "over MCP";
            Map<String, Object> fields = read(rest, selector);
            List<Map<String, Object>> activities = listAt(fields, ACTIVITIES);

            assertThat(activities).as("two activities, " + over).hasSize(2);
            assertThat(activities.get(0)).as("the first carries the members of the core alone, "
                    + over)
                .isEqualTo(Map.of(NAME, REVIEW, VERDICT_REQUIRED, true, OUTCOME_REQUIRED, true,
                    CRITERIA_REQUIRED, true, OUTCOME_LABELS, List.of("accepted"),
                    RESULT_CONTRACT, List.of(Map.of("field", SUMMARY, "required", true)),
                    INPUT_KIND, "text", MAY_ASK, true));
            assertThat(new ArrayList<>(activities.get(1).keySet()))
                .as("the second carries both stored members after the members of the core, "
                    + over)
                .containsExactly(NAME, VERDICT_REQUIRED, OUTCOME_REQUIRED, CRITERIA_REQUIRED,
                    OUTCOME_LABELS, RESULT_CONTRACT, INPUT_KIND, MAY_ASK, INPUT_CONTRACT,
                    OUTPUT_MODE);
            assertThat(activities.get(1).get(NAME)).isEqualTo(APPROVE);
            assertThat(activities.get(1).get(INPUT_CONTRACT))
                .as("the list as stored, " + over)
                .isEqualTo(List.of(Map.of("field", SUMMARY, "required", true)));
            assertThat(activities.get(1).get(OUTPUT_MODE)).as("the mode as stored, " + over)
                .isEqualTo("structured");
            assertThat(listAt(fields, SCHEMA)).as("no entry of the schema carries them, " + over)
                .containsExactly(Map.of(NAME, SUMMARY, TYPE, "text", "many", false));
        }
    }

    // =======================================================================
    // R2 -- a defective answer of the store
    // =======================================================================

    @Test
    void a_store_that_answers_one_map_too_few_fails_the_read() {
        String selector = planted("activity-short");
        storage.answerActivityMembers(List.of(Map.of(OUTPUT_MODE, "structured")));

        Response rest = given().get("/api/" + InstanceWire.SLUG + "/" + selector
            + ":read_definition?version=1");
        Map<String, Object> overRest = InstanceWire.object(rest, "$");
        assertThat(overRest.get("reason")).as(rest.asString()).isEqualTo("UNEXPECTED_FAILURE");
        assertThat(overRest).as("no part of the version over REST").doesNotContainKey(FIELDS);

        Response mcp = InstanceWire.mcp("dispatch_read_definition", readArguments(selector));
        assertThat(mcp.jsonPath().getBoolean("result.isError")).as(mcp.asString()).isTrue();
        Map<String, Object> overMcp = InstanceWire.refusal(mcp);
        assertThat(overMcp.get("reason")).isEqualTo("UNEXPECTED_FAILURE");
        assertThat(overMcp).as("no part of the version over MCP").doesNotContainKey(FIELDS);
    }

    // =======================================================================
    // define and activate answer as before
    // =======================================================================

    @Test
    void define_and_activate_answer_no_member_at_an_activity() {
        String selector = planted("activity-write");
        storage.answerActivityMembers(List.of(Map.of(OUTPUT_MODE, "structured"),
            Map.of(OUTPUT_MODE, "structured")));

        Map<String, Object> overRest = written(given().contentType(ContentType.JSON)
            .body(Map.of(FIELDS, version()))
            .post("/api/" + InstanceWire.SLUG + "/" + selector + ":define"));
        Map<String, Object> named = new LinkedHashMap<>();
        named.put("scope", InstanceWire.SLUG);
        named.put("selector", selector);
        named.put(FIELDS, version());
        Map<String, Object> overMcp = written(InstanceWire.mcp("dispatch_define", named));
        Map<String, Object> activated = written(InstanceWire.mcp("dispatch_activate",
            Map.of("scope", InstanceWire.SLUG, "selector", selector, "version", 3)));

        assertThat(List.of(overRest.get("version"), overMcp.get("version"),
                activated.get("version"), activated.get("state")))
            .as("define wrote 2 and 3, activate put 3 in force")
            .containsExactly(2, 3, 3, "active");
        for (Map<String, Object> answer : List.of(overRest, overMcp, activated)) {
            assertThat(listAt(answer, ACTIVITIES)).as("each activity with the members of the "
                    + "core alone")
                .containsExactly(writtenActivity(REVIEW), writtenActivity(APPROVE));
        }
    }

    // -----------------------------------------------------------------------
    // The planting and the calls
    // -----------------------------------------------------------------------

    /**
     * A selector with an active version 1 of one text field and two
     * activities: {@code review}, which needs everything, carries the label
     * {@code accepted} and requires the field in its result contract, and
     * {@code approve}, which needs nothing.
     */
    private String planted(String prefix) {
        String name = prefix + "-" + InstanceWire.suffix();
        long version = plant.version(plant.selector(name), 1, "active", true, false, false);
        long summary = plant.field(version, SUMMARY, "text", null);
        long review = plant.activity(version, REVIEW, true, true, true, "text", true);
        plant.activityLabel(review, "accepted", 1);
        plant.resultField(version, review, summary, true);
        plant.activity(version, APPROVE, false, false, false, "none", false);
        return name;
    }

    /** A version of one text field and two activities that need nothing. */
    private static Map<String, Object> version() {
        Map<String, Object> version = new LinkedHashMap<>();
        version.put(VERDICT_REQUIRED, false);
        version.put(OUTCOME_REQUIRED, false);
        version.put(SCHEMA, List.of(Map.of(NAME, SUMMARY, TYPE, "text")));
        List<Map<String, Object>> activities = new ArrayList<>();
        for (String name : List.of(REVIEW, APPROVE)) {
            Map<String, Object> activity = new LinkedHashMap<>();
            activity.put(NAME, name);
            activity.put(VERDICT_REQUIRED, false);
            activity.put(OUTCOME_REQUIRED, false);
            activity.put(CRITERIA_REQUIRED, false);
            activity.put(INPUT_KIND, "none");
            activity.put(MAY_ASK, false);
            activities.add(activity);
        }
        version.put(ACTIVITIES, activities);
        return version;
    }

    /** An activity of {@link #version()} as an answer writes it. */
    private static Map<String, Object> writtenActivity(String name) {
        return Map.of(NAME, name, VERDICT_REQUIRED, false, OUTCOME_REQUIRED, false,
            CRITERIA_REQUIRED, false, OUTCOME_LABELS, List.of(), RESULT_CONTRACT, List.of(),
            INPUT_KIND, "none", MAY_ASK, false);
    }

    private static Map<String, Object> readArguments(String selector) {
        Map<String, Object> arguments = new LinkedHashMap<>();
        arguments.put("scope", InstanceWire.SLUG);
        arguments.put("selector", selector);
        arguments.put("version", 1);
        return arguments;
    }

    /** The fields of the read of version 1 on the surface named. */
    @SuppressWarnings("unchecked")
    private static Map<String, Object> read(boolean rest, String selector) {
        if (rest) {
            Response answer = given().get("/api/" + InstanceWire.SLUG + "/" + selector
                + ":read_definition?version=1");
            assertThat(answer.statusCode()).as(answer.asString()).isEqualTo(200);
            return InstanceWire.object(answer, FIELDS);
        }
        return (Map<String, Object>) InstanceWire.answer(InstanceWire.mcp(
            "dispatch_read_definition", readArguments(selector))).get(FIELDS);
    }

    /** The fields of a define or an activate answered on either surface. */
    @SuppressWarnings("unchecked")
    private static Map<String, Object> written(Response answer) {
        boolean mcp = answer.jsonPath().get("jsonrpc") != null;
        assertThat(mcp || answer.statusCode() == 200).as(answer.asString()).isTrue();
        Map<String, Object> body = mcp ? InstanceWire.answer(answer)
            : InstanceWire.object(answer, "$");
        return (Map<String, Object>) body.get(FIELDS);
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> listAt(Map<String, Object> fields, String key) {
        return (List<Map<String, Object>>) fields.get(key);
    }
}
