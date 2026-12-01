/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.surface.InstanceWire;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import ai.kumbuka.dispatch.tenancy.TenantContext;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static ai.kumbuka.dispatch.domain.HoldingFixture.EXECUTOR;
import static ai.kumbuka.dispatch.domain.HoldingFixture.WITHDRAWER;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The holder's {@code ask} and a {@code withdraw} of the same task at once
 * decide on the task's row as it stands under the lock (C11.1), each under the
 * token both read before (DEC-0041 C1, D29).
 *
 * <p>The ask is held open in the test thread while the withdraw runs on a
 * thread of its own, and the ask commits only once the database reports the
 * withdraw waiting on a lock the ask holds ({@link LockWaits}). Exactly one
 * succeeds: the withdraw decides after the ask committed, under a token the
 * ask's act moved on, and is refused. The red state is the read the lock
 * replaces, observed while the ask is open: a read of the store without the
 * lock finds the task still active, and a withdraw deciding on it under the
 * token it read would close a task whose question it never saw.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class TaskAskLockIT {

    @Inject HoldingService holdings;
    @Inject TransitionService transitions;
    @Inject TaskService tasks;
    @Inject InstanceService instances;
    @Inject TenantContext tenantContext;
    @Inject EntityManager em;

    @Test
    void an_ask_and_a_withdraw_at_once_one_succeeds_and_the_other_is_refused() throws Exception {
        TaskAddress task = HoldingFixture.sent(instances, tasks, "ask-race");
        TaskView claimed = HoldingFixture.claim(holdings, EXECUTOR, task);
        String token = claimed.conflictToken();

        Overlap overlap = new Overlap.Stage(em, tenantContext, InstanceWire.TENANT).run(() -> {
            TaskView asked = transitions.ask(EXECUTOR, task, InstanceWire.SCOPE,
                new TransitionService.Ask(claimed.standing().receipt(), token, false,
                    List.of(new Question("q", "What do you need?", Question.Selection.NONE,
                        true, true, List.of()))),
                HoldingFixture.executing(EXECUTOR));
            assertThat(HoldingFixture.taskRow(task).get("state"))
                .as("RED STATE, observed: while the ask is open, a read of the store without "
                    + "the lock finds the task active, and a withdraw deciding on it would "
                    + "close it under a token the ask moves on")
                .isEqualTo("active");
            return asked;
        }, () -> transitions.withdraw(WITHDRAWER, task, InstanceWire.SCOPE,
            new TransitionService.Withdraw(token, null),
            HoldingFixture.provenance(WITHDRAWER, DispatchPermission.TASK_WITHDRAW)));

        assertThat(overlap.waited()).as("the withdraw waited on the ask's lock").isTrue();
        assertThat(overlap.first()).as("the ask put the task on hold")
            .isInstanceOfSatisfying(TaskView.class, asked ->
                assertThat(asked.state()).isEqualTo("on_hold"));
        assertThat(overlap.second()).as("the withdraw is refused, not failed")
            .isInstanceOfSatisfying(DispatchException.class, refused -> assertThat(
                refused.reason()).isEqualTo(DispatchException.Reason.CONFLICT_TOKEN_STALE));
        assertThat(HoldingFixture.closingRow(task)).as("the task waits on its question")
            .containsEntry("state", "on_hold").containsEntry("resolution", null);
        assertThat(InstanceWire.rows("SELECT count(*) AS asks FROM dispatch.act "
                + "WHERE task_id = ? AND kind IN ('ask', 'withdraw')",
                HoldingFixture.taskId(task)))
            .as("one act was written, the ask's").containsExactly(Map.of("asks", 1L));
    }
}
