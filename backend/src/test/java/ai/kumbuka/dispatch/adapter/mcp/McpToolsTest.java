/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.adapter.mcp;

import ai.kumbuka.dispatch.adapter.payload.SchemaPayload;
import ai.kumbuka.dispatch.surface.Argument;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The projection of one argument into the tool schema (C4.7, D35): a list of
 * objects projects the members of its elements as a closed object, the
 * required members required, the closed sets as {@code enum}, and the fewest
 * elements a member declares; a list of strings keeps its pattern as before.
 * The arguments are built here with texts of their own, since the bundles of
 * the service run only with it; {@code AskCallsIT} holds the projection of
 * {@code dispatch_ask} as {@code tools/list} serves it.
 */
class McpToolsTest {

    @Test
    void a_list_of_objects_projects_its_elements_as_a_closed_object() {
        Argument questions = Argument.fieldObjects("questions", List.of(
            Argument.member("id", Argument.STRING, true, () -> "the id"),
            Argument.memberOneOf("selection", true, List.of(
                Argument.value("none", () -> "free text alone"),
                Argument.value("one", () -> "one option")), () -> "how many"),
            Argument.memberObjects("options", 2, List.of(
                Argument.member("id", Argument.STRING, true, () -> "the id"),
                Argument.member("label", Argument.STRING, true, () -> "the label")),
                () -> "the options")), () -> "the questions");

        SchemaPayload schema = McpTools.property(questions);

        assertThat(schema.type()).isEqualTo("array");
        assertThat(schema.minItems()).as("a required list holds one at least").isEqualTo(1);
        SchemaPayload question = schema.items();
        assertThat(question).isNotNull();
        assertThat(question.type()).isEqualTo("object");
        assertThat(question.additionalProperties()).as("closed").isFalse();
        assertThat(question.properties()).containsOnlyKeys("id", "selection", "options");
        assertThat(question.required()).containsExactly("id", "selection");
        assertThat(question.properties().get("selection").values())
            .containsExactly("none", "one");
        SchemaPayload options = question.properties().get("options");
        assertThat(options.minItems()).as("as the member declares").isEqualTo(2);
        assertThat(options.items().additionalProperties()).isFalse();
        assertThat(options.items().required()).containsExactly("id", "label");
    }

    @Test
    void a_list_of_strings_keeps_its_pattern_and_no_closed_object() {
        SchemaPayload schema = McpTools.property(
            Argument.topList("references", "\\S", () -> "the references"));
        assertThat(schema.items().type()).isEqualTo("string");
        assertThat(schema.items().pattern()).isEqualTo("\\S");
        assertThat(schema.items().properties()).isNull();
        assertThat(schema.items().additionalProperties()).isNull();
    }
}
