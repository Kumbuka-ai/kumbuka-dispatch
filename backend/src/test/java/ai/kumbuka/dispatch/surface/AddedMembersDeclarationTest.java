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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The declaration of the members a build adds to {@code create} and {@code
 * start} (REA-0029 D10): they stand under {@code fields} after the call's
 * own, the member of the instance at both calls, and the answer of {@code
 * read} names both; the community build adds none and changes no call and no
 * answer; and a member placed elsewhere than under {@code fields}, or under a
 * name the call or the answer of {@code read} declares already, is refused by
 * the declaration, which {@link SurfaceDeclaration#requireServable} builds at
 * the start of the service.
 */
class AddedMembersDeclarationTest {

    @Test
    void the_added_members_stand_after_the_declared_ones_and_the_answer_of_read_names_them() {
        DefinitionMembers added = adding(
            List.of(Argument.field("probe_fact", Argument.STRING, Argument.UNSET, () -> "a")),
            List.of(Argument.field("probe_run", Argument.STRING, Argument.UNSET, () -> "b")));

        assertThat(ProcessVerb.CREATE.arguments(added)).extracting(Argument::name)
            .endsWith("due_date", "probe_fact", "probe_run");
        assertThat(ProcessVerb.START.arguments(added)).extracting(Argument::name)
            .endsWith("values", "probe_run").doesNotContain("probe_fact");
        assertThat(ProcessVerb.UPDATE.arguments(added)).as("no other call takes them")
            .isEqualTo(ProcessVerb.UPDATE.arguments());
        assertThat(ProcessVerb.READ.answerFields(added)).endsWith("texts", "probe_fact",
            "probe_run");
        assertThat(ProcessVerb.READ_FREE_FIELDS.answerFields(added))
            .isEqualTo(List.of("commission", "start", "return"));
    }

    @Test
    void the_community_build_changes_no_call_and_no_answer() {
        DefinitionMembers community = new CommunityDefinitionMembers();
        for (ProcessVerb verb : ProcessVerb.values()) {
            assertThat(verb.arguments(community)).as(verb.call()).isEqualTo(verb.arguments());
            assertThat(verb.answerFields(community)).as(verb.call())
                .isEqualTo(verb.answerShape().fields());
        }
    }

    @Test
    void a_member_outside_fields_or_under_a_declared_name_is_refused_by_the_declaration() {
        DefinitionMembers outside = adding(List.of(Argument.top("probe_top", Argument.STRING,
            Argument.UNSET, () -> "a")), List.of());
        assertThatThrownBy(() -> ProcessVerb.CREATE.arguments(outside))
            .isInstanceOf(IllegalStateException.class).hasMessageContaining("probe_top");

        DefinitionMembers repeated = adding(List.of(), List.of(Argument.field("title",
            Argument.STRING, Argument.UNSET, () -> "a")));
        assertThatThrownBy(() -> ProcessVerb.START.arguments(repeated))
            .isInstanceOf(IllegalStateException.class).hasMessageContaining("title");

        DefinitionMembers twice = adding(
            List.of(Argument.field("probe_fact", Argument.STRING, Argument.UNSET, () -> "a")),
            List.of(Argument.field("probe_fact", Argument.STRING, Argument.UNSET, () -> "b")));
        assertThatThrownBy(() -> ProcessVerb.CREATE.arguments(twice))
            .as("the same name added to the task and to the instance")
            .isInstanceOf(IllegalStateException.class).hasMessageContaining("probe_fact");

        DefinitionMembers answered = adding(List.of(Argument.field("lapse_count",
            Argument.STRING, Argument.UNSET, () -> "a")), List.of());
        assertThatThrownBy(() -> ProcessVerb.READ.answerFields(answered))
            .as("a name the answer of read carries itself")
            .isInstanceOf(IllegalStateException.class).hasMessageContaining("lapse_count");
    }

    private static DefinitionMembers adding(List<Argument> task, List<Argument> instance) {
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
        };
    }
}
