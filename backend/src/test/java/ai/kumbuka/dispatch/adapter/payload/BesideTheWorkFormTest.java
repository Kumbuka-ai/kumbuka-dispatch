/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.adapter.payload;

import ai.kumbuka.dispatch.domain.IdempotencyKey;
import ai.kumbuka.dispatch.domain.InstanceAddress;
import ai.kumbuka.dispatch.domain.TaskAddress;
import ai.kumbuka.dispatch.domain.TaskService;
import ai.kumbuka.dispatch.surface.ProcessVerb;
import ai.kumbuka.dispatch.surface.Surface;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The form of the calls beside the work of a task where it is taken (D5, D37,
 * D40): {@code tag_attach} and {@code tag_detach} read the task and the
 * token of a tag; {@code annotate} the part, its criterion or its question,
 * the text, the conflict token and the idempotency key; {@code relate} the
 * target's complete address; {@code unrelate} the task and its token alone.
 * JSON {@code null} is an argument not sent (C7.4). Every expectation is
 * written here from the order.
 *
 * <p>The refusals of these forms -- a criterion beside the part answer, a part
 * answer without its question, a target outside the grammar -- speak through
 * the message bundles of the running service and are held by the ITs of the
 * calls.
 */
class BesideTheWorkFormTest {

    private static final String TASK = "dispatch://probe/sprint/7.2";
    private static final TaskAddress ADDRESS = new TaskAddress(
        new InstanceAddress("probe", "sprint", 7), 2);

    @Test
    void tag_attach_and_tag_detach_read_the_task_and_the_token() {
        for (ProcessVerb verb : new ProcessVerb[] {ProcessVerb.TAG_ATTACH,
                ProcessVerb.TAG_DETACH}) {
            CallForm.Tag read = CallForm.tag(verb, Surface.MCP, Map.of("address", TASK,
                "fields", Map.of("tag", "team:alpha")));
            assertThat(read).as(verb.call())
                .isEqualTo(new CallForm.Tag(ADDRESS, "team:alpha"));
        }
    }

    @Test
    void annotate_reads_the_part_dispatch_with_its_criterion_and_the_key() {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("part", "dispatch");
        fields.put("criterion", "c1");
        fields.put("question", null);
        fields.put("text", "Mind the second endpoint.");
        CallForm.Annotate read = CallForm.annotate(Surface.REST, Map.of("address", TASK,
            "conflict_token", "token-1", "idempotency_key", "key-1", "fields", fields));

        assertThat(read.address()).isEqualTo(ADDRESS);
        assertThat(read.annotate().conflictToken()).isEqualTo("token-1");
        assertThat(read.annotate().key()).isEqualTo(new IdempotencyKey.Given("key-1"));
        assertThat(read.annotate().addendum()).isEqualTo(new TaskService.Addendum(
            TaskService.Part.DISPATCH, "c1", null, "Mind the second endpoint."));
    }

    @Test
    void annotate_reads_the_part_answer_with_its_question_and_without_a_key() {
        CallForm.Annotate read = CallForm.annotate(Surface.MCP, Map.of("address", TASK,
            "fields", Map.of("part", "answer", "question", "q1", "text", "Rather the other.")));

        assertThat(read.annotate().conflictToken()).isNull();
        assertThat(read.annotate().key()).isEqualTo(IdempotencyKey.NONE);
        assertThat(read.annotate().addendum()).isEqualTo(new TaskService.Addendum(
            TaskService.Part.ANSWER, null, "q1", "Rather the other."));
    }

    @Test
    void relate_reads_the_complete_address_of_its_target_in_any_scope() {
        CallForm.Relate read = CallForm.relate(Surface.MCP, Map.of("address", TASK,
            "conflict_token", "token-2",
            "fields", Map.of("curated_in", "dispatch://other/satellite/3.1")));

        assertThat(read).isEqualTo(new CallForm.Relate(ADDRESS, "token-2",
            new TaskAddress(new InstanceAddress("other", "satellite", 3), 1)));
    }

    @Test
    void unrelate_reads_the_task_and_its_token_alone() {
        Map<String, Object> given = new LinkedHashMap<>();
        given.put("address", TASK);
        given.put("conflict_token", null);
        CallForm.OnADraft read = CallForm.onADraft(ProcessVerb.UNRELATE, Surface.REST, given);

        assertThat(read.address()).isEqualTo(ADDRESS);
        assertThat(read.conflictToken()).as("null is a token not sent").isNull();
    }
}
