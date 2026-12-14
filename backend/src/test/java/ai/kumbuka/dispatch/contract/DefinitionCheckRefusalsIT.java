/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.contract;

import ai.kumbuka.dispatch.contract.CatalogueWire.Answer;
import ai.kumbuka.dispatch.contract.CatalogueWire.Call;
import ai.kumbuka.dispatch.contract.CatalogueWire.Caller;
import ai.kumbuka.dispatch.contract.CatalogueWire.Stage;
import ai.kumbuka.dispatch.contract.CatalogueWire.Target;
import ai.kumbuka.dispatch.domain.AddedDefinitionMembers;
import ai.kumbuka.dispatch.domain.DefinitionRefusal;
import ai.kumbuka.dispatch.domain.FieldRefusal;
import ai.kumbuka.dispatch.domain.ReplacedTypeCheck;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.test.security.TestIdentityAssociation;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Three of the four messages the type check of the definition raises at
 * {@code define} (REA-0027 D7), raised on the wire on both surfaces, each held
 * to the pattern of its own key in the contract copy, to the path of its entry
 * as the one offender, and to giving back no value the caller sent: {@code
 * definitionEntryUndeclared} for an entry of the schema and one of the
 * activities carrying a member the build adds, refused by the community
 * default (REA-0027 D22); {@code definitionEntryMissing} and {@code
 * definitionEntryUnenumerated}, which the community default never answers,
 * each answered by the test double of the type check armed with exactly that
 * refusal. The fourth, {@code definitionEntryMistyped}, is raised by {@link
 * EveryRefusalIT}, where the community default answers it.
 *
 * <p>The double {@link ReplacedTypeCheck} and the added members {@link
 * AddedDefinitionMembers} are alternatives without a priority, enabled by the
 * profile of this class (REA-0026 D26); where the double is not armed it
 * answers the community default's refusals. Runs against a real PostgreSQL
 * under the runtime role.
 */
@QuarkusTest
@TestProfile(DefinitionCheckRefusalsIT.DefinitionCheck.class)
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class DefinitionCheckRefusalsIT {

    private static final String OFFENDERS = "offenders";

    /** The profile that enables the double of the type check and the added members. */
    public static class DefinitionCheck implements QuarkusTestProfile {

        @Override
        public Set<Class<?>> getEnabledAlternatives() {
            return Set.of(ReplacedTypeCheck.class, AddedDefinitionMembers.class);
        }
    }

    @Inject TestIdentityAssociation identity;
    @Inject ReplacedTypeCheck typeCheck;

    private Stage stage;

    @BeforeEach
    void stage() {
        typeCheck.reset();
        stage = new Stage(identity);
    }

    /**
     * {@code definitionEntryUndeclared} as the community default answers it:
     * the member added to an entry of the schema at {@code fields.schema[0]},
     * the member added to an entry of the activities at {@code
     * fields.activities[0]}.
     */
    @Test
    void an_entry_carrying_an_added_member_is_refused_with_the_message_of_its_key() {
        Map<String, Object> schema = version();
        schema.put("schema", List.of(withMember(field(), AddedDefinitionMembers.FIELD_MEMBER,
            CatalogueWire.MARKER)));
        Map<String, Object> activities = version();
        activities.put("activities", List.of(withMember(activity(),
            AddedDefinitionMembers.ACTIVITY_MEMBER, Map.of("of", CatalogueWire.MARKER))));

        List<String> offences = new ArrayList<>();
        offences.addAll(refused(schema, "ARGUMENT_UNKNOWN", "definitionEntryUndeclared",
            "fields.schema[0]"));
        offences.addAll(refused(activities, "ARGUMENT_UNKNOWN", "definitionEntryUndeclared",
            "fields.activities[0]"));
        assertThat(offences)
            .as("each entry with an added member is refused under ARGUMENT_UNKNOWN, with the "
                + "message of definitionEntryUndeclared, by the path of its entry and no value")
            .isEmpty();
    }

    /** {@code definitionEntryMissing}, answered by the double at {@code fields.activities[0]}. */
    @Test
    void an_entry_lacking_what_the_check_requires_is_refused_with_the_message_of_its_key() {
        typeCheck.armDefinition(new DefinitionRefusal(FieldRefusal.Code.CONTRACT_FIELD_MISSING,
            DefinitionRefusal.Part.ACTIVITIES, 0));

        assertThat(refused(choice(), "ARGUMENT_MISSING", "definitionEntryMissing",
                "fields.activities[0]"))
            .as("refused under ARGUMENT_MISSING, with the message of definitionEntryMissing, by "
                + "the path of the entry and no value")
            .isEmpty();
        assertAdmittedUnarmed();
    }

    /** {@code definitionEntryUnenumerated}, answered by the double at {@code fields.schema[0]}. */
    @Test
    void an_entry_whose_enumeration_the_check_does_not_take_is_refused_with_the_message_of_its_key() {
        typeCheck.armDefinition(new DefinitionRefusal(
            FieldRefusal.Code.CONTRACT_VALUE_UNENUMERATED, DefinitionRefusal.Part.SCHEMA, 0));

        assertThat(refused(choice(), "ARGUMENT_INVALID", "definitionEntryUnenumerated",
                "fields.schema[0]"))
            .as("refused under ARGUMENT_INVALID, with the message of definitionEntryUnenumerated, "
                + "by the path of the entry and no value")
            .isEmpty();
        assertAdmittedUnarmed();
    }

    // =======================================================================
    // The calls and the checks
    // =======================================================================

    /** The red state of an armed case: the same version, the double unarmed, is answered. */
    private void assertAdmittedUnarmed() {
        typeCheck.armDefinition(null);
        stage.as(Caller.CONSOLE);
        Answer taken = define(choice(), false);
        assertThat(taken.admitted())
            .as("RED STATE, observed: the same version is answered where the double answers the "
                + "community default, so the refusal above was the double's: "
                + taken.describe())
            .isTrue();
    }

    /**
     * What the define of one version says otherwise than the code, the message
     * of the key, the one offender and no value sent, on both surfaces; empty
     * where it says them.
     */
    private List<String> refused(Map<String, Object> version, String code, String key,
                                 String path) {
        List<String> offences = new ArrayList<>();
        for (boolean rest : new boolean[] {false, true}) {
            stage.as(Caller.CONSOLE);
            Answer answer = define(version, rest);
            String at = key + " over " + (rest ? "REST" : "MCP");
            offences.addAll(EveryRefusalIT.ofKey(code, key, "define", answer));
            if (!List.of(path).equals(answer.data().get(OFFENDERS))) {
                offences.add(at + ": offenders " + answer.data().get(OFFENDERS) + ", not " + path);
            }
            if (answer.body().contains(CatalogueWire.MARKER)) {
                offences.add(at + ": gives back a value the caller sent");
            }
        }
        return offences;
    }

    /** One define of the version given on the staged collection, on the surface named. */
    private Answer define(Map<String, Object> version, boolean rest) {
        Target collection = stage.target("define", Caller.CONSOLE);
        Call define = CatalogueWire.call("define", collection);
        return CatalogueWire.made(define.with(CatalogueWire.FIELDS, version), rest);
    }

    /** The version of one activity the catalogue defines with. */
    private static Map<String, Object> version() {
        return new LinkedHashMap<>(CatalogueWire.version());
    }

    /**
     * A version the community default admits, with values only the caller
     * sent: a choice field and its enumeration, named and valued by the
     * marker, and one activity.
     */
    private static Map<String, Object> choice() {
        Map<String, Object> version = version();
        Map<String, Object> field = new LinkedHashMap<>();
        field.put("name", CatalogueWire.MARKER);
        field.put("type", "choice");
        field.put("enumeration", "levels");
        version.put("schema", List.of(field));
        version.put("enumerations", List.of(Map.of("name", "levels",
            "values", List.of(CatalogueWire.MARKER))));
        return version;
    }

    /** A text field of the community catalogue. */
    private static Map<String, Object> field() {
        Map<String, Object> field = new LinkedHashMap<>();
        field.put("name", "note");
        field.put("type", "text");
        return field;
    }

    /** The one activity of {@link CatalogueWire#version()}. */
    @SuppressWarnings("unchecked")
    private static Map<String, Object> activity() {
        return new LinkedHashMap<>(((List<Map<String, Object>>) CatalogueWire.version()
            .get("activities")).get(0));
    }

    private static Map<String, Object> withMember(Map<String, Object> entry, String member,
                                                  Object value) {
        entry.put(member, value);
        return entry;
    }
}
