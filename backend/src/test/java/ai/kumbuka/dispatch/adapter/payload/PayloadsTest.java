/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.adapter.payload;

import ai.kumbuka.dispatch.domain.InstanceAddress;
import ai.kumbuka.dispatch.domain.Page;
import ai.kumbuka.dispatch.domain.TaskAddress;
import ai.kumbuka.dispatch.domain.TaskView;
import ai.kumbuka.dispatch.domain.TraceEntryView;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * An answer as the service writes it: an instant to the microsecond, as the
 * database holds it, and a member with no value absent (C7.2, C7.3).
 *
 * <p>Measured on the CI runner, 2026-10-06: the answer to a claim carried the
 * lease end from the clock, {@code …42.538822988Z}, while every later read
 * carried the stored {@code …42.538823Z}, so a repeated claim looked as if it
 * had moved the lease. A clock with microsecond resolution, as on macOS, hides
 * the difference; this case does not depend on the clock. The rendering is the
 * serialiser's now, and the serialiser is what this writes with.
 *
 * <p>Two answers are written: a task as a call on it answers it, whose head is
 * the one mapping of a task to its {@code fields} ({@link TaskView#fields()}),
 * and a page of the trace as {@code read_trace} answers it ({@link
 * Payloads#trace}), whose every act carries its time and, by its kind, the
 * instants of its control. Every expected rendering is written here from
 * C7.2 and C7.3: ISO-8601 in UTC, truncated to the microsecond, and a member
 * without a value left out, never written as {@code null}. The steps of
 * {@code next} and what a task waits for are worded from the message bundles
 * of the running service; their wire form is held by the integration tests of
 * the calls, and the task here is written with none.
 */
class PayloadsTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static final Instant FROM_THE_CLOCK = Instant.parse("2026-10-06T11:05:42.538822988Z");
    private static final String TO_THE_MICROSECOND = "2026-10-06T11:05:42.538822Z";
    private static final TaskAddress TASK = new TaskAddress(
        new InstanceAddress("probe", "sprint", 7), 2);
    private static final String FIELDS = "fields";
    private static final String LEASE_EXPIRES_AT = "lease_expires_at";
    private static final String NOT_BEFORE = "not_before";
    private static final String HOLD_REASON = "hold_reason";

    static {
        new SerialisationCustomizer().customize(JSON);
    }

    @Test
    void an_instant_is_written_to_the_microsecond_as_it_is_stored() {
        TaskView held = new TaskView(1L, TASK, "active", null, "token", List.of(),
            new TaskView.Standing(null, false, FROM_THE_CLOCK, false, FROM_THE_CLOCK,
                "a-receipt"));
        JsonNode task = JSON.valueToTree(answer(held));

        assertThat(task.at("/fields/lease_expires_at").asText())
            .as("the lease end of a claim's answer as the store keeps it, and not as the clock "
                + "read it")
            .isEqualTo(TO_THE_MICROSECOND);
        assertThat(task.at("/fields/not_before").asText()).isEqualTo(TO_THE_MICROSECOND);
        assertThat(task.get("receipt").asText()).isEqualTo("a-receipt");

        JsonNode trace = JSON.valueToTree(Payloads.trace(new Page<>(List.of(claimed()),
            Optional.empty())));
        JsonNode act = trace.at("/objects/0");
        assertThat(List.of(act.get("at").asText(), act.get(LEASE_EXPIRES_AT).asText(),
                act.get(NOT_BEFORE).asText(), act.get("lapsed_at").asText()))
            .as("every instant of an act of the trace, to the microsecond")
            .containsOnly(TO_THE_MICROSECOND);
    }

    @Test
    void a_member_with_no_value_is_absent() {
        TaskView open = new TaskView(1L, TASK, "open", null, "token", List.of());
        JsonNode task = JSON.valueToTree(answer(open));

        assertThat(task.has("receipt")).as("no receipt outside a claim").isFalse();
        assertThat(task.has("waiting_for")).as("nothing waited for is said").isFalse();
        assertThat(task.get(FIELDS).has(LEASE_EXPIRES_AT)).isFalse();
        assertThat(task.get(FIELDS).has(HOLD_REASON)).isFalse();
        assertThat(task.get(FIELDS).has(NOT_BEFORE)).isFalse();
        assertThat(task.get(FIELDS).has("resolution")).isFalse();
        assertThat(task.get(FIELDS).get("state").asText())
            .as("and a member with a value stands").isEqualTo("open");

        JsonNode trace = JSON.valueToTree(Payloads.trace(new Page<>(List.of(sent()),
            Optional.empty())));
        assertThat(trace.has("next_cursor")).as("the last page names no cursor").isFalse();
        JsonNode act = trace.at("/objects/0");
        assertThat(List.of("task", "refers_to", "permission", "path", HOLD_REASON, NOT_BEFORE,
                "outcome", "verdict", LEASE_EXPIRES_AT, "reference_kind", "lapsed_at", "call_name",
                "value_sources"))
            .as("an act of the trace without a value of its control writes no such member")
            .noneMatch(act::has);
        assertThat(act.get("kind").asText()).isEqualTo("send");
    }

    /**
     * An act {@code added_call} of the trace, as {@code read_trace} answers it
     * on both surfaces: its kind, the declared name of its call under {@code
     * call_name}, the permission as the name the part declared, and no task
     * (REA-0029 D15 (1), (2)).
     */
    @Test
    void an_added_call_of_the_trace_names_its_call_and_no_task() {
        JsonNode trace = JSON.valueToTree(Payloads.trace(new Page<>(List.of(addedCall()),
            Optional.empty())));
        JsonNode act = trace.at("/objects/0");

        assertThat(act.get("kind").asText()).isEqualTo("added_call");
        assertThat(act.get("call_name").asText()).isEqualTo("record_figures");
        assertThat(act.get("permission").asText()).isEqualTo("example.figures.record");
        assertThat(act.has("task")).as("on the instance alone").isFalse();
        assertThat(act.has("value_sources")).as("the build names no source for it").isFalse();
    }

    /**
     * An act {@code added_call} the build names sources for carries them under
     * {@code value_sources}, in its order, each with its field, the complete
     * address of its task, and its detail; a source whose task is not named,
     * or not seen, carries no {@code task} (REA-0029 D19 (3)).
     */
    @Test
    void an_added_call_with_sources_names_them_under_value_sources() {
        TraceEntryView named = new TraceEntryView(3, "added_call", null, FROM_THE_CLOCK,
            "running", null, "a-commissioner", "a-commissioner", "example.figures.record",
            "interface", new TraceEntryView.Control(null, null, null, null, null, null, null,
                "record_figures", List.of(
                    new TraceEntryView.Source("probe_field", "dispatch://probe/sprint/7.1",
                        "probe detail 2c9e"),
                    new TraceEntryView.Source("other_field", null, "probe detail 4d1f"))));
        JsonNode act = JSON.valueToTree(Payloads.trace(new Page<>(List.of(named),
            Optional.empty()))).at("/objects/0");

        assertThat(act.get("value_sources")).hasSize(2);
        JsonNode first = act.at("/value_sources/0");
        assertThat(List.of(first.get("field").asText(), first.get("task").asText(),
                first.get("detail").asText()))
            .containsExactly("probe_field", "dispatch://probe/sprint/7.1", "probe detail 2c9e");
        JsonNode second = act.at("/value_sources/1");
        assertThat(second.has("task")).as("a source without a task names none").isFalse();
        assertThat(List.of(second.get("field").asText(), second.get("detail").asText()))
            .containsExactly("other_field", "probe detail 4d1f");
        assertThat(act.get("call_name").asText()).isEqualTo("record_figures");
    }

    /** An act {@code added_call} of the trace, with the name of its call. */
    private static TraceEntryView addedCall() {
        return new TraceEntryView(3, "added_call", null, FROM_THE_CLOCK, "running", null,
            "a-commissioner", "a-commissioner", "example.figures.record", "interface",
            new TraceEntryView.Control(null, null, null, null, null, null, null,
                "record_figures", null));
    }

    /** A task as a call on it answers it, with no step of {@code next} and nothing waited for. */
    private static TaskPayload answer(TaskView view) {
        return new TaskPayload(view.address().complete(), view.fields(), view.conflictToken(),
            List.of(), null, view.standing().receipt());
    }

    /** A claim of the trace whose lease lapsed, every instant from the clock. */
    private static TraceEntryView claimed() {
        return new TraceEntryView(2, "claim", TASK.complete(), FROM_THE_CLOCK, "active", null,
            "an-executor", "dispatch", "dispatch.task.execute", "interface",
            new TraceEntryView.Control(null, FROM_THE_CLOCK, null, null, FROM_THE_CLOCK, null,
                FROM_THE_CLOCK, null, null));
    }

    /** An act of the trace with no member of its control. */
    private static TraceEntryView sent() {
        return new TraceEntryView(1, "send", null, FROM_THE_CLOCK, "open", null, "a-commissioner",
            "dispatch", null, null,
            new TraceEntryView.Control(null, null, null, null, null, null, null, null, null));
    }
}
