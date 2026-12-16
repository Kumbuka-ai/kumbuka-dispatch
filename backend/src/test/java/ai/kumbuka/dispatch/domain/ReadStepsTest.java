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
 * The reads {@code next} names (D39): after a claim the read of the
 * commission stands first for the holder, by the call its permission admits,
 * {@code read_text} with {@code instance.read-text} and {@code read_own_text}
 * with {@code instance.read-text-own}; on a delivered task the read of the
 * answer stands before {@code rework} and {@code accept} for whoever may
 * confirm it. A caller with neither permission is offered no read, and the
 * other calls stand as they stood.
 *
 * <p>The callers hold the permissions of the interim mapping as the design of the service
 * lists them for the two roles, written in {@link PermissionFixture}.
 */
class ReadStepsTest {

    private static final Actor EXECUTOR = new Actor("executor", PermissionFixture.EXECUTOR);
    private static final Actor CONSOLE = new Actor("console", PermissionFixture.CONSOLE);
    private static final Actor BOTH = new Actor("both", PermissionFixture.BOTH);

    /** The holder's calls on an active task, as T5 to T9 name them. */
    private static final List<TaskCall> HOLDERS = List.of(TaskCall.RENEW, TaskCall.RELEASE,
        TaskCall.DEFER, TaskCall.HOLD, TaskCall.ASK, TaskCall.DELIVER, TaskCall.FAIL);

    @Test
    void after_a_claim_the_holder_is_offered_the_read_its_permission_admits_first() {
        assertThat(TaskCall.afterClaim(EXECUTOR, HOLDERS))
            .as("the executor reads its own text")
            .startsWith(TaskCall.READ_OWN_COMMISSION).containsSubsequence(HOLDERS)
            .hasSize(HOLDERS.size() + 1);
        assertThat(TaskCall.afterClaim(BOTH, HOLDERS))
            .as("an identity of both roles reads every text")
            .startsWith(TaskCall.READ_COMMISSION).doesNotContain(TaskCall.READ_OWN_COMMISSION)
            .hasSize(HOLDERS.size() + 1);
        Actor bare = new Actor("bare", DispatchPermission.TASK_EXECUTE);
        assertThat(TaskCall.afterClaim(bare, HOLDERS))
            .as("a holder without a permission to read is offered none")
            .containsExactlyElementsOf(HOLDERS);
    }

    @Test
    void on_a_delivered_task_whoever_may_confirm_is_offered_the_read_of_the_answer_first() {
        assertThat(TaskCall.openTo(CONSOLE, Task.DELIVERED, false, false))
            .as("and after the transitions the tag of a sent task (T11)")
            .containsExactly(TaskCall.READ_RETURN, TaskCall.REWORK, TaskCall.ACCEPT,
                TaskCall.WITHDRAW, TaskCall.TAG_ATTACH);
        Actor confirmsOwn = new Actor("confirms-own", DispatchPermission.TASK_CONFIRM,
            DispatchPermission.INSTANCE_READ_TEXT_OWN);
        assertThat(TaskCall.openTo(confirmsOwn, Task.DELIVERED, false, false))
            .containsExactly(TaskCall.READ_OWN_RETURN, TaskCall.REWORK, TaskCall.ACCEPT);
        assertThat(TaskCall.openTo(EXECUTOR, Task.DELIVERED, true, false))
            .as("the holder of a delivered task, who may not confirm it, is offered no "
                + "transition, and the tag beside the work")
            .containsExactly(TaskCall.TAG_ATTACH);
        Actor confirmsBlind = new Actor("confirms-blind", DispatchPermission.TASK_CONFIRM);
        assertThat(TaskCall.openTo(confirmsBlind, Task.DELIVERED, false, false))
            .as("a confirmer without a permission to read is offered the judgement alone")
            .containsExactly(TaskCall.REWORK, TaskCall.ACCEPT);
    }

    @Test
    void no_other_state_offers_a_read() {
        for (String state : List.of(Task.DRAFT, Task.OPEN, Task.ACTIVE, Task.ON_HOLD,
                Task.CLOSED)) {
            assertThat(TaskCall.openTo(BOTH, state, TaskCall.QUESTION, true, false))
                .as(state).doesNotContain(TaskCall.READ_COMMISSION, TaskCall.READ_OWN_COMMISSION,
                    TaskCall.READ_RETURN, TaskCall.READ_OWN_RETURN);
        }
    }
}
