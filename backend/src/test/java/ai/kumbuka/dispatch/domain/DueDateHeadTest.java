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

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The due date of a task as {@code read} and the entries of {@code query}
 * answer it (REA-0010 D47): the calendar day {@code YYYY-MM-DD} as the member
 * {@code due_date}, after the activity in the head, after the tags in an
 * entry, and left out where the task carries none, never empty (C7.1).
 * Every expectation is written here from the order.
 */
class DueDateHeadTest {

    private static final TaskView VIEW = new TaskView(1L, new TaskAddress(
        new InstanceAddress("probe", "sprint", 7), 2), "open", null, "token", List.of());
    private static final LocalDate DAY = LocalDate.of(2031, 3, 4);

    @Test
    void the_head_of_a_task_names_its_due_date_after_its_activity_and_none_where_it_has_none() {
        assertThat(head(DAY).fields()).containsEntry("due_date", "2031-03-04");
        assertThat(List.copyOf(head(DAY).fields().keySet()))
            .containsSubsequence("activity", "due_date", "holder");
        assertThat(head(null).fields()).as("RED STATE, observed: a task without one leaves the "
            + "member out, so the member above stands by the day").doesNotContainKey("due_date");
    }

    @Test
    void the_entry_of_a_task_names_its_due_date_and_an_entry_without_one_leaves_it_out() {
        Listing.Entry dated = new Listing.Entry(VIEW, List.of("alpha"), DAY, null);
        assertThat(dated.fields()).containsEntry("due_date", "2031-03-04")
            .containsEntry("tags", List.of("alpha"));
        assertThat(new Listing.Entry(VIEW, List.of(), null, null).fields())
            .doesNotContainKey("due_date");
    }

    private static TaskHeadView head(@Nullable LocalDate due) {
        return new TaskHeadView(VIEW, "a title", null, "review", due,
            TaskHeadView.Holder.NOBODY, 0, false, List.of(), null, null, List.of(),
            TaskHeadView.References.NONE);
    }
}
