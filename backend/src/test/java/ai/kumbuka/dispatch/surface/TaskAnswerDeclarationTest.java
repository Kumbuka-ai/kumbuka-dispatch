/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The declaration of the members a build adds to the answer of the read of a
 * task alone (REA-0029 D18): the answer of {@code read} names them after the
 * members of the creation of a task and of the start of an instance, and no
 * call takes them as an argument; and a member that repeats a name the answer
 * of {@code read} carries itself, one the creation of a task or the start of
 * an instance names, or one this list names before it, one without a
 * description and one placed elsewhere than under {@code fields}
 * are each refused by {@link SurfaceDeclaration#requireServable}, before any
 * text of the declaration is read, so without the service. The community
 * build adds none.
 *
 * <p>Every refusal is held to name the member, so that a refusal for another
 * reason, such as a text of the declaration read without the service, does
 * not pass for it.
 */
class TaskAnswerDeclarationTest {

    @Test
    void the_answer_of_read_names_the_member_after_the_others_and_no_call_takes_it() {
        DefinitionMembers added = adding(
            List.of(Argument.field("probe_fact", Argument.STRING, Argument.UNSET, () -> "a")),
            List.of(Argument.field("probe_run", Argument.STRING, Argument.UNSET, () -> "b")),
            List.of(Argument.field("probe_answer", Argument.STRING, Argument.UNSET, () -> "c")));

        assertThat(ProcessVerb.READ.answerFields(added))
            .as("RED STATE, expected before the method: read names probe_fact and probe_run "
                + "alone")
            .endsWith("texts", "probe_fact", "probe_run", "probe_answer");
        for (ProcessVerb verb : ProcessVerb.values()) {
            assertThat(verb.arguments(added)).extracting(Argument::name).as(verb.call())
                .doesNotContain("probe_answer");
        }
        assertThat(ProcessVerb.READ_FREE_FIELDS.answerFields(added))
            .as("no other answer names it")
            .isEqualTo(List.of("commission", "start", "return"));
    }

    @Test
    void a_member_that_repeats_a_name_the_answer_of_read_carries_itself_is_refused() {
        DefinitionMembers repeated = adding(List.of(), List.of(),
            List.of(Argument.field("lapse_count", Argument.STRING, Argument.UNSET, () -> "a")));

        assertThatThrownBy(() -> SurfaceDeclaration.requireServable(repeated))
            .as("RED STATE, expected before the method: the member is not read, and the check "
                + "fails at the first text of the declaration instead")
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("lapse_count");
    }

    @Test
    void a_member_that_repeats_a_name_the_creation_of_a_task_names_is_refused() {
        DefinitionMembers repeated = adding(
            List.of(Argument.field("probe_twice", Argument.STRING, Argument.UNSET, () -> "a")),
            List.of(),
            List.of(Argument.field("probe_twice", Argument.STRING, Argument.UNSET, () -> "b")));

        assertThatThrownBy(() -> SurfaceDeclaration.requireServable(repeated))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("probe_twice");
    }

    @Test
    void a_member_that_repeats_a_name_the_start_of_an_instance_names_is_refused() {
        DefinitionMembers repeated = adding(List.of(),
            List.of(Argument.field("probe_again", Argument.STRING, Argument.UNSET, () -> "a")),
            List.of(Argument.field("probe_again", Argument.STRING, Argument.UNSET, () -> "b")));

        assertThatThrownBy(() -> SurfaceDeclaration.requireServable(repeated))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("probe_again");
    }

    @Test
    void a_member_that_repeats_a_name_the_answer_of_the_read_of_a_task_names_is_refused() {
        DefinitionMembers repeated = adding(List.of(), List.of(),
            List.of(Argument.field("probe_double", Argument.STRING, Argument.UNSET, () -> "a"),
                Argument.field("probe_double", Argument.STRING, Argument.UNSET, () -> "b")));

        assertThatThrownBy(() -> SurfaceDeclaration.requireServable(repeated))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("probe_double");
    }

    @Test
    void a_member_without_a_description_is_refused() {
        for (String blank : List.of("", "  ")) {
            DefinitionMembers silent = adding(List.of(), List.of(),
                List.of(Argument.field("probe_silent", Argument.STRING, Argument.UNSET,
                    () -> blank)));

            assertThatThrownBy(() -> SurfaceDeclaration.requireServable(silent))
                .as("a description '%s'", blank)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("'probe_silent' without a description");
        }
    }

    @Test
    void a_member_placed_outside_fields_is_refused() {
        DefinitionMembers outside = adding(List.of(), List.of(),
            List.of(Argument.top("probe_top", Argument.STRING, Argument.UNSET, () -> "a")));

        assertThatThrownBy(() -> SurfaceDeclaration.requireServable(outside))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("probe_top");
    }

    @Test
    void the_community_build_adds_no_member_to_the_answer_of_read() {
        DefinitionMembers community = new CommunityDefinitionMembers();

        assertThat(community.taskAnswer()).isEmpty();
        assertThatCode(() -> SurfaceDeclaration.requireServableTaskAnswer(community))
            .doesNotThrowAnyException();
    }

    private static DefinitionMembers adding(List<Argument> task, List<Argument> instance,
                                            List<Argument> taskAnswer) {
        return new DefinitionMembers() {
            @Override
            public List<Argument> field() {
                return List.of();
            }

            @Override
            public List<Argument> activity() {
                return List.of();
            }

            @Override
            public List<Argument> task() {
                return task;
            }

            @Override
            public List<Argument> instance() {
                return instance;
            }

            @Override
            public List<Argument> taskAnswer() {
                return taskAnswer;
            }
        };
    }
}
