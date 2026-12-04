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
import java.util.concurrent.Callable;

import static ai.kumbuka.dispatch.domain.HoldingFixture.EXECUTOR;
import static ai.kumbuka.dispatch.domain.HoldingFixture.WITHDRAWER;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Two writers on the same task on hold for a question decide on the task's
 * row as it stands under the lock (C11.1), each under the token both read
 * before (DEC-0041 C1, D29): two answers, and an answer and a withdraw.
 *
 * <p>The first answer is held open in the test thread while the second writer
 * runs on a thread of its own, and commits only once the database reports the
 * second waiting on a lock the first holds ({@link LockWaits}). Exactly one
 * succeeds: the second decides after the first committed, on an active task
 * or under a token the answer moved on, and is refused. The red state is the
 * read the lock replaces, observed while the first answer is open: a read of
 * the store without the lock finds the task still on hold for its question,
 * and a second writer deciding on it would answer or close a task whose
 * bundle was answered already.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class TaskAnswerLockIT {

    @Inject HoldingService holdings;
    @Inject TransitionService transitions;
    @Inject TaskService tasks;
    @Inject InstanceService instances;
    @Inject TenantContext tenantContext;
    @Inject EntityManager em;

    @Test
    void two_answers_at_once_one_succeeds_and_the_other_is_refused() throws Exception {
        TaskAnswerIT.Asked asked = asked("answer-race");

        Overlap overlap = overlap(asked, () -> transitions.answer(TaskAnswerIT.DECIDER,
            asked.task(), InstanceWire.SCOPE, new TransitionService.Answer(asked.token(),
                TaskAnswerIT.declined()), TaskAnswerIT.deciding()));

        assertThat(overlap.waited()).as("the second answer waited on the first's lock").isTrue();
        assertThat(overlap.second()).as("the second answer is refused, not failed")
            .isInstanceOfSatisfying(DispatchException.class, refused -> assertThat(
                refused.reason()).isEqualTo(DispatchException.Reason.TRANSITION_NOT_PERMITTED));
        assertThat(InstanceWire.rows("SELECT count(*) AS answers FROM dispatch.act "
                + "WHERE task_id = ? AND kind = 'answer'", HoldingFixture.taskId(asked.task())))
            .as("one act answer was written").containsExactly(Map.of("answers", 1L));
    }

    @Test
    void an_answer_and_a_withdraw_at_once_one_succeeds_and_the_other_is_refused()
            throws Exception {
        TaskAnswerIT.Asked asked = asked("answer-withdraw-race");

        Overlap overlap = overlap(asked, () -> transitions.withdraw(WITHDRAWER, asked.task(),
            InstanceWire.SCOPE, new TransitionService.Withdraw(asked.token(), null),
            HoldingFixture.provenance(WITHDRAWER, DispatchPermission.TASK_WITHDRAW)));

        assertThat(overlap.waited()).as("the withdraw waited on the answer's lock").isTrue();
        assertThat(overlap.second()).as("the withdraw is refused, not failed")
            .isInstanceOfSatisfying(DispatchException.class, refused -> assertThat(
                refused.reason()).isEqualTo(DispatchException.Reason.CONFLICT_TOKEN_STALE));
        assertThat(HoldingFixture.closingRow(asked.task()))
            .as("the task went back to its holder").containsEntry("state", "active")
            .containsEntry("resolution", null);
        assertThat(InstanceWire.rows("SELECT count(*) AS acts FROM dispatch.act "
                + "WHERE task_id = ? AND kind IN ('answer', 'withdraw')",
                HoldingFixture.taskId(asked.task())))
            .as("one act was written, the answer's").containsExactly(Map.of("acts", 1L));
    }

    // -----------------------------------------------------------------------

    /** A task sent, claimed and asked one question answered in free text. */
    private TaskAnswerIT.Asked asked(String prefix) {
        TaskAddress task = HoldingFixture.sent(instances, tasks, prefix);
        TaskView claimed = HoldingFixture.claim(holdings, EXECUTOR, task);
        return TaskAnswerIT.asked(transitions, task, claimed, false,
            List.of(TaskAskIT.freeText("q")));
    }

    /**
     * A declined answer held open while the second writer runs, the red state
     * read while it is open, and the first writer's answer checked.
     */
    private Overlap overlap(TaskAnswerIT.Asked asked, Callable<?> second) throws Exception {
        Overlap overlap = new Overlap.Stage(em, tenantContext, InstanceWire.TENANT).run(() -> {
            TaskView answered = transitions.answer(TaskAnswerIT.DECIDER, asked.task(),
                InstanceWire.SCOPE, new TransitionService.Answer(asked.token(),
                    TaskAnswerIT.declined()), TaskAnswerIT.deciding());
            assertThat(HoldingFixture.taskRow(asked.task()).get("state"))
                .as("RED STATE, observed: while the answer is open, a read of the store "
                    + "without the lock finds the task on hold for its question, and a second "
                    + "writer deciding on it would act on a bundle answered already")
                .isEqualTo("on_hold");
            return answered;
        }, second);
        assertThat(overlap.first()).as("the first answer gave the task back to its holder")
            .isInstanceOfSatisfying(TaskView.class, answered ->
                assertThat(answered.state()).isEqualTo("active"));
        return overlap;
    }
}
