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

import java.util.Map;

import static ai.kumbuka.dispatch.domain.HoldingFixture.EXECUTOR;
import static ai.kumbuka.dispatch.domain.HoldingFixture.WITHDRAWER;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Two closings of one task at once decide on the task's row as it stands
 * under the lock (C11.1): the holder's {@code fail} and a {@code withdraw},
 * each under the token both read before.
 *
 * <p>The first is held open in the test thread while the second runs on a
 * thread of its own, and the first commits only once the database reports the
 * second waiting on a lock the first holds ({@link LockWaits}). Exactly one
 * closes the task; the second decides after the first committed, on a closed
 * task, and is refused. The red state is the read the lock replaces, observed
 * while the first is open: a read of the store without the lock finds the
 * task still active, and a closing deciding on it would close it a second
 * time.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class TaskClosingLockIT {

    @Inject HoldingService holdings;
    @Inject TransitionService transitions;
    @Inject TaskService tasks;
    @Inject InstanceService instances;
    @Inject TenantContext tenantContext;
    @Inject EntityManager em;

    @Test
    void a_fail_and_a_withdraw_at_once_close_the_task_once_and_the_second_is_refused()
            throws Exception {
        TaskAddress task = HoldingFixture.sent(instances, tasks, "closing-race");
        TaskView claimed = HoldingFixture.claim(holdings, EXECUTOR, task);
        String token = claimed.conflictToken();

        Overlap overlap = new Overlap.Stage(em, tenantContext, InstanceWire.TENANT).run(() -> {
            TaskView failed = transitions.fail(EXECUTOR, task, InstanceWire.SCOPE,
                new TransitionService.Fail(claimed.standing().receipt(), token, "zz-broke"),
                HoldingFixture.executing(EXECUTOR));
            assertThat(HoldingFixture.taskRow(task).get("state"))
                .as("RED STATE, observed: while the fail is open, a read of the store without "
                    + "the lock finds the task active, and a closing deciding on it would close "
                    + "it a second time")
                .isEqualTo("active");
            return failed;
        }, () -> transitions.withdraw(WITHDRAWER, task, InstanceWire.SCOPE,
            new TransitionService.Withdraw(token, null),
            HoldingFixture.provenance(WITHDRAWER, DispatchPermission.TASK_WITHDRAW)));

        assertThat(overlap.waited()).as("the withdraw waited on the fail's lock").isTrue();
        assertThat(overlap.first()).as("the fail closed the task")
            .isInstanceOfSatisfying(TaskView.class, failed ->
                assertThat(failed.resolution()).isEqualTo("failed"));
        assertThat(overlap.second()).as("the withdraw is refused, not failed")
            .isInstanceOfSatisfying(DispatchException.class, refused -> assertThat(
                refused.reason()).isEqualTo(DispatchException.Reason.TRANSITION_NOT_PERMITTED));
        assertThat(InstanceWire.rows("SELECT count(*) AS closings FROM dispatch.act "
                + "WHERE task_id = ? AND to_state = 'closed'", HoldingFixture.taskId(task)))
            .as("one act closed the task").containsExactly(Map.of("closings", 1L));
        assertThat(HoldingFixture.closingRow(task)).containsEntry("resolution", "failed");
    }
}
