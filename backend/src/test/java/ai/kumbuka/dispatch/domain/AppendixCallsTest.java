/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Where {@code appendix_attach} is open to a caller (REA-0010 D46): from
 * {@code open} to {@code delivered}, for the commissioner of the commission in
 * force and for the holder, and only with the permission; it stands beside the
 * work, so a task on which it alone is open still waits. And where the head of
 * a task names its appendices: by their number, absent where it has none.
 * Every expectation is written here from the order.
 */
class AppendixCallsTest {

    private static final Actor APPENDER = new Actor("ada",
        DispatchPermission.TASK_APPENDIX_ATTACH, DispatchPermission.TASK_TAG);
    private static final Actor WITHOUT = new Actor("bob", DispatchPermission.TASK_TAG);
    private static final String ACTIVE = "active";
    private static final List<String> STATES = List.of("draft", "open", ACTIVE, "on_hold",
        "delivered", "closed");

    @Test
    void the_appendix_is_open_from_open_to_delivered_to_whom_the_part_gives_it() {
        for (String state : STATES) {
            boolean taken = TaskStanding.takesAnAppendix(state);
            assertThat(taken).as(state)
                .isEqualTo(!"draft".equals(state) && !"closed".equals(state));
            List<TaskCall> open = TaskCall.openTo(APPENDER, state, null,
                new TaskCall.Part(false, false, taken), false);
            assertThat(open.contains(TaskCall.APPENDIX_ATTACH)).as(state).isEqualTo(taken);
            if (taken) {
                assertThat(open.indexOf(TaskCall.APPENDIX_ATTACH))
                    .as("%s: the appendix stands before the tag", state)
                    .isLessThan(open.indexOf(TaskCall.TAG_ATTACH));
            }
        }
    }

    @Test
    void neither_the_permission_alone_nor_the_part_alone_opens_it() {
        assertThat(TaskCall.openTo(APPENDER, ACTIVE, null, new TaskCall.Part(false, false),
                false))
            .as("RED STATE, observed: an actor who neither sent nor holds is offered no appendix")
            .doesNotContain(TaskCall.APPENDIX_ATTACH).contains(TaskCall.TAG_ATTACH);
        assertThat(TaskCall.openTo(WITHOUT, ACTIVE, null, new TaskCall.Part(true, true, true),
                false))
            .as("and one without the permission none either").doesNotContain(
                TaskCall.APPENDIX_ATTACH);
        assertThat(TaskCall.openTo(APPENDER, "on_hold", null, new TaskCall.Part(true, true, true),
                false))
            .as("beside an addendum, which needs the permission to commission")
            .containsSubsequence(TaskCall.APPENDIX_ATTACH, TaskCall.TAG_ATTACH)
            .doesNotContain(TaskCall.ANNOTATE);
    }

    @Test
    void the_appendix_stands_beside_the_work() {
        assertThat(TaskCall.APPENDIX_ATTACH.besideTheWork()).isTrue();
        assertThat(TaskCall.DELIVER.besideTheWork()).isFalse();
    }

    @Test
    void the_head_of_a_task_names_the_number_of_its_appendices_where_it_has_any() {
        TaskAddress address = new TaskAddress(new InstanceAddress("probe", "sprint", 7), 2);
        TaskView view = new TaskView(1L, address, "open", null, "token", List.of());
        TaskHeadView with = new TaskHeadView(view, "a title", null, null, null,
            TaskHeadView.Holder.NOBODY, 0, false, List.of(), null, null, List.of(),
            new TaskHeadView.References(List.of(), null, 30));
        TaskHeadView without = new TaskHeadView(view, "a title", null, null, null,
            TaskHeadView.Holder.NOBODY, 0, false, List.of(), null, null, List.of(),
            TaskHeadView.References.NONE);

        assertThat(with.fields()).containsEntry("appendices", 30L);
        assertThat(without.fields()).as("absent where it has none")
            .doesNotContainKey("appendices");
    }
}
