/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The type check of the community build at {@code define} (REA-0027 D7,
 * D22): in the order of the entries, a field of the type record or
 * versioned_ref and a field with a parent are refused as CONTRACT_FIELD_MISTYPED,
 * an entry of the schema or of the activities carrying a member a build adds
 * as CONTRACT_FIELD_UNDECLARED, each by the position of its entry and never by
 * a name. Every expectation is written here from the order; each stands beside
 * the version the same check admits, its red state.
 */
class CommunityDefinitionCheckModuleTest {

    private static final ControlFieldTypeCheck CHECK = new CommunityControlFieldTypeCheck();

    private static final DefinitionRefusal.Part SCHEMA = DefinitionRefusal.Part.SCHEMA;
    private static final DefinitionRefusal.Part ACTIVITIES = DefinitionRefusal.Part.ACTIVITIES;
    private static final FieldRefusal.Code MISTYPED = FieldRefusal.Code.CONTRACT_FIELD_MISTYPED;
    private static final FieldRefusal.Code UNDECLARED =
        FieldRefusal.Code.CONTRACT_FIELD_UNDECLARED;

    @Test
    void record_versioned_ref_and_a_field_with_a_parent_are_refused_as_mistyped_in_the_order_of_the_entries() {
        List<DefinitionView.SchemaField> schema = List.of(
            field("summary", "text", null),
            field("address", "record", null),
            field("street", "text", 1),
            field("pinned", "versioned_ref", null),
            field("note", "text", 0));

        assertThat(CHECK.definitionRefusals(version(schema, List.of())))
            .as("each entry the community build does not carry, by its position, in order")
            .containsExactly(new DefinitionRefusal(MISTYPED, SCHEMA, 1),
                new DefinitionRefusal(MISTYPED, SCHEMA, 2),
                new DefinitionRefusal(MISTYPED, SCHEMA, 3),
                new DefinitionRefusal(MISTYPED, SCHEMA, 4));
        assertThat(new DefinitionRefusal(MISTYPED, SCHEMA, 3).path())
            .as("the path of an entry is its position alone").isEqualTo("fields.schema[3]");

        assertThat(CHECK.definitionRefusals(version(List.of(field("summary", "text", null),
                field("street", "text", null), field("note", "text", null)), List.of())))
            .as("RED STATE, observed: the same fields of community types, none under a "
                + "parent, are admitted")
            .isEmpty();
    }

    @Test
    void a_type_outside_the_community_catalogue_is_refused_as_mistyped_and_each_of_its_types_admitted() {
        List<DefinitionView.SchemaField> schema = List.of(field("colour", "colour", null));
        assertThat(CHECK.definitionRefusals(version(schema, List.of())))
            .containsExactly(new DefinitionRefusal(MISTYPED, SCHEMA, 0));

        assertThat(CHECK.definitionRefusals(version(List.of(field("a", "boolean", null),
                field("b", "number", null), field("c", "date", null), field("d", "text", null),
                new DefinitionView.SchemaField("e", "choice", "levels", true, null),
                field("f", "ref", null), field("g", "secret_ref", null)), List.of())))
            .as("RED STATE, observed: every type of the community catalogue is admitted")
            .isEmpty();
    }

    @Test
    void an_entry_carrying_a_member_a_build_adds_is_refused_as_undeclared_fields_before_activities() {
        DefinitionService.Define version = new DefinitionService.Define(false, false,
            List.of(), List.of(field("summary", "text", null), field("amount", "number", null)),
            List.of(), List.of(activity("review"), activity("file")), List.of(),
            new DefinitionService.Added(List.of(Map.of(), Map.of("test_mark", "strict")),
                List.of(Map.of("test_note", Map.of()), Map.of())));

        assertThat(CHECK.definitionRefusals(version))
            .as("the field before the activity, each by its position")
            .containsExactly(new DefinitionRefusal(UNDECLARED, SCHEMA, 1),
                new DefinitionRefusal(UNDECLARED, ACTIVITIES, 0));
        assertThat(new DefinitionRefusal(UNDECLARED, ACTIVITIES, 0).path())
            .isEqualTo("fields.activities[0]");

        assertThat(CHECK.definitionRefusals(new DefinitionService.Define(false, false,
                List.of(), version.schema(), List.of(), version.activities(), List.of())))
            .as("RED STATE, observed: the same entries without the added members are admitted")
            .isEmpty();
    }

    @Test
    void an_entry_answers_one_refusal_mistyped_before_undeclared() {
        DefinitionService.Define version = new DefinitionService.Define(false, false,
            List.of(), List.of(field("address", "record", null)), List.of(), List.of(),
            List.of(), new DefinitionService.Added(List.of(Map.of("test_mark", "strict")),
                List.of()));

        assertThat(CHECK.definitionRefusals(version))
            .containsExactly(new DefinitionRefusal(MISTYPED, SCHEMA, 0));
    }

    private static DefinitionView.SchemaField field(String name, String type,
                                                    @Nullable Integer parent) {
        return new DefinitionView.SchemaField(name, type, null, false, parent);
    }

    private static DefinitionView.ActivityEntry activity(String name) {
        return new DefinitionView.ActivityEntry(name, false, false, false, List.of(), List.of(),
            "text", false);
    }

    private static DefinitionService.Define version(List<DefinitionView.SchemaField> schema,
                                                    List<DefinitionView.ActivityEntry> activities) {
        return new DefinitionService.Define(false, false, List.of(), schema, List.of(),
            activities, List.of());
    }
}
