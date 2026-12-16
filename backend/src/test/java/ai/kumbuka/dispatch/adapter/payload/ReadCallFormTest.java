/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.adapter.payload;

import ai.kumbuka.dispatch.domain.InstanceAddress;
import ai.kumbuka.dispatch.domain.PageRequest;
import ai.kumbuka.dispatch.domain.SortKey;
import ai.kumbuka.dispatch.domain.TaskAddress;
import ai.kumbuka.dispatch.domain.TextPart;
import ai.kumbuka.dispatch.surface.ProcessVerb;
import ai.kumbuka.dispatch.surface.Surface;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The form of the five reads where it is taken: the object an address names,
 * a task by the form {@code <number>.<sub>} and an instance by {@code
 * <number>}; the part named; and the page of a trace with its defaults of the platform's paging rules, 50 acts, sorted by id, ascending. JSON {@code null} is an argument
 * not sent (C7.4). Every expectation is written here from D39 and the platform's paging rules;
 * the refusals of a form out of its place speak through the message bundles of
 * the running service and are held by {@code ReadCallsIT}.
 */
class ReadCallFormTest {

    private static final String TASK = "dispatch://probe/sprint/7.2";
    private static final String INSTANCE = "dispatch://probe/sprint/7";
    private static final String ADDRESS = "address";

    @Test
    void an_address_names_a_task_or_an_instance_by_its_form() {
        assertThat(ReadCallForm.read(ProcessVerb.READ, Surface.MCP, Map.of(ADDRESS, TASK))
                .target())
            .isEqualTo(new ReadCallForm.OnATask(new TaskAddress(
                new InstanceAddress("probe", "sprint", 7), 2)));
        ReadCallForm.Target instance = ReadCallForm.read(ProcessVerb.READ_FREE_FIELDS,
            Surface.REST, Map.of(ADDRESS, INSTANCE)).target();
        assertThat(instance).isEqualTo(new ReadCallForm.OnAnInstance(
            new InstanceAddress("probe", "sprint", 7)));
        assertThat(instance.scope()).isEqualTo("probe");
    }

    @Test
    void read_text_takes_every_part_of_a_task_and_input_and_return_of_an_instance() {
        for (TextPart part : TextPart.values()) {
            assertThat(ReadCallForm.readText(Surface.MCP, Map.of(ADDRESS, TASK,
                    "part", part.wireName())).part())
                .isEqualTo(part);
        }
        assertThat(ReadCallForm.readText(Surface.MCP, Map.of(ADDRESS, INSTANCE, "part", "input"))
            .part()).isEqualTo(TextPart.INPUT);
        assertThat(ReadCallForm.readText(Surface.MCP, Map.of(ADDRESS, INSTANCE, "part", "return"))
            .part()).isEqualTo(TextPart.RETURN);
        ReadCallForm.ReadOwnText own = ReadCallForm.readOwnText(Surface.REST,
            Map.of(ADDRESS, TASK, "part", "thread"));
        assertThat(own.address().sub()).isEqualTo(2);
        assertThat(own.part()).isEqualTo(TextPart.THREAD);
    }

    @Test
    void a_trace_takes_its_page_with_the_defaults_of_adr_0049() {
        Map<String, Object> given = new LinkedHashMap<>();
        given.put(ADDRESS, INSTANCE);
        given.put("page_size", null);
        given.put("after", null);
        PageRequest first = ReadCallForm.readTrace(Surface.MCP, given).page();
        assertThat(first).as("50 acts, by id, ascending, from the start; null is not sent")
            .isEqualTo(new PageRequest(50, SortKey.ID, SortKey.Direction.ASC, Optional.empty()));

        PageRequest named = ReadCallForm.readTrace(Surface.REST, Map.of(ADDRESS, INSTANCE,
            "page_size", 2L, "sort", "created_at", "direction", "desc")).page();
        assertThat(named).isEqualTo(new PageRequest(2, SortKey.CREATED_AT,
            SortKey.Direction.DESC, Optional.empty()));
        assertThat(ReadCallForm.readTrace(Surface.MCP, Map.of(ADDRESS, INSTANCE,
            "page_size", 200)).page().pageSize()).as("the largest page").isEqualTo(200);
        assertThat(ReadCallForm.readTrace(Surface.MCP, Map.of(ADDRESS, INSTANCE,
            "page_size", 1)).page().pageSize()).as("the smallest page").isEqualTo(1);
    }

    @Test
    void the_targets_tell_their_scope() {
        assertThat(new ReadCallForm.OnATask(new TaskAddress(new InstanceAddress("a-scope",
            "sprint", 1), 1)).scope()).isEqualTo("a-scope");
        assertThat(new ReadCallForm.OnAnInstance(new InstanceAddress("b-scope", "sprint", 1))
            .scope()).isEqualTo("b-scope");
    }
}
