/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.adapter.payload;

import ai.kumbuka.dispatch.surface.Argument;
import ai.kumbuka.dispatch.surface.DefinitionMembers;
import ai.kumbuka.dispatch.surface.Surface;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The form check of {@code create} and {@code start} with the members a
 * build adds (REA-0029 D10): each that arrived is handed on unread, by its
 * declared name. Its refusals are worded from the message bundles of the
 * running service, so they are held on both surfaces by {@code
 * CommissionSeamIT} (the member of the instance beside a parent) and {@code
 * CommunityCommissionIT} (a member the build does not add).
 */
class AddedMembersFormTest {

    private static final String FIELDS = "fields";
    private static final String PARENT = "dispatch://probe/sprint/4";

    /** A build that adds one member to the creation of a task and one to the start. */
    private static final DefinitionMembers ADDED = new DefinitionMembers() {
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
            return List.of(Argument.field("probe_fact", Argument.STRING, Argument.UNSET,
                () -> "a member of the task, for the test"));
        }

        @Override
        public List<Argument> instance() {
            return List.of(Argument.field("probe_run", Argument.STRING, Argument.UNSET,
                () -> "a member of the instance, for the test"));
        }
    };

    @Test
    void create_and_start_hand_each_added_member_on_unread_by_its_name() {
        Map<String, Object> object = Map.of("level", 2);
        CallForm.Create created = CallForm.create(Surface.MCP, arguments(null,
            "probe_fact", object, "probe_run", "zz-run"), ADDED);
        assertThat(List.of(created.create().added().task(), created.create().added().instance()))
            .as("the member of the task and the member of the instance, each as sent")
            .containsExactly(Map.of("probe_fact", object), Map.of("probe_run", "zz-run"));

        CallForm.Start started = CallForm.start(Surface.MCP, arguments(null,
            "probe_run", "zz-run"), ADDED);
        assertThat(List.of(started.start().added().task(), started.start().added().instance()))
            .containsExactly(Map.of(), Map.of("probe_run", "zz-run"));

        CallForm.Create plain = CallForm.create(Surface.MCP, arguments(PARENT), ADDED);
        assertThat(plain.create().added().isEmpty()).as("none arrived, none handed on").isTrue();
    }

    @Test
    void a_create_with_a_parent_takes_the_member_of_the_task() {
        CallForm.Create joined = CallForm.create(Surface.MCP,
            arguments(PARENT, "probe_fact", "zz-fact"), ADDED);
        assertThat(joined.create().added().task()).isEqualTo(Map.of("probe_fact", "zz-fact"));
        assertThat(joined.create().added().instance()).isEmpty();
    }

    private static Map<String, Object> arguments(String parent, Object... members) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("title", "a title");
        for (int i = 0; i < members.length; i += 2) {
            fields.put(String.valueOf(members[i]), members[i + 1]);
        }
        Map<String, Object> arguments = new LinkedHashMap<>();
        arguments.put("scope", "probe");
        arguments.put("selector", "sprint");
        if (parent != null) {
            arguments.put("parent", parent);
        }
        arguments.put(FIELDS, fields);
        return arguments;
    }
}
