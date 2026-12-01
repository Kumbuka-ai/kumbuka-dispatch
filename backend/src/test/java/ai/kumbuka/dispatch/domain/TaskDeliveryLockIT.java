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

import static ai.kumbuka.dispatch.domain.HoldingFixture.WITHDRAWER;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Two writers on the same task decide on the task's row as it stands under
 * the lock (C11.1), each under the token both read before (DEC-0041 C1, D29):
 * an acceptance and a rework, an acceptance and a withdraw, and two
 * deliveries.
 *
 * <p>The first call is held open in the test thread while the second writer
 * runs on a thread of its own, and commits only once the database reports the
 * second waiting on a lock the first holds ({@link LockWaits}). Exactly one
 * succeeds: the second decides after the first committed, on a task in
 * another state or under a token the first moved on, and is refused. The red
 * state is the read the lock replaces, observed while the first call is open:
 * a read of the store without the lock finds the task as it stood before, and
 * a second writer deciding on it would judge or deliver a task already judged
 * or delivered.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class TaskDeliveryLockIT {

    @Inject HoldingService holdings;
    @Inject TransitionService transitions;
    @Inject TaskService tasks;
    @Inject InstanceService instances;
    @Inject DeliveryService deliveries;
    @Inject TenantContext tenantContext;
    @Inject EntityManager em;

    @Test
    void an_acceptance_and_a_rework_at_once_one_succeeds_and_the_other_is_refused()
            throws Exception {
        Delivered delivered = delivered("accept-rework-race");

        Overlap overlap = overlap(() -> DeliveryFixture.accept(deliveries,
                delivered.held().task(), delivered.token()), "delivered",
            () -> DeliveryFixture.rework(deliveries, delivered.held().task(), delivered.token()));

        assertThat(overlap.waited()).as("the rework waited on the acceptance's lock").isTrue();
        assertRefusedBy(overlap, DispatchException.Reason.TRANSITION_NOT_PERMITTED);
        assertThat(acts(delivered.held().task(), "accept", "rework"))
            .as("one judgement was written, the acceptance").isEqualTo(1);
        assertThat(HoldingFixture.closingRow(delivered.held().task()))
            .containsEntry("state", "closed").containsEntry("resolution", "accepted");
    }

    @Test
    void an_acceptance_and_a_withdraw_at_once_one_succeeds_and_the_other_is_refused()
            throws Exception {
        Delivered delivered = delivered("accept-withdraw-race");

        Overlap overlap = overlap(() -> DeliveryFixture.accept(deliveries,
                delivered.held().task(), delivered.token()), "delivered",
            () -> transitions.withdraw(WITHDRAWER, delivered.held().task(), InstanceWire.SCOPE,
                new TransitionService.Withdraw(delivered.token(), null),
                HoldingFixture.provenance(WITHDRAWER, DispatchPermission.TASK_WITHDRAW)));

        assertThat(overlap.waited()).as("the withdraw waited on the acceptance's lock").isTrue();
        assertRefusedBy(overlap, DispatchException.Reason.TRANSITION_NOT_PERMITTED);
        assertThat(acts(delivered.held().task(), "accept", "withdraw"))
            .as("one closing was written, the acceptance").isEqualTo(1);
    }

    @Test
    void two_deliveries_at_once_one_succeeds_and_the_other_is_refused() throws Exception {
        DeliveryFixture.Planted planted = DeliveryFixture.plant("deliver-race");
        DeliveryFixture.Held held = DeliveryFixture.held(holdings, tasks, planted,
            DeliveryFixture.started(instances, planted, Map.of()), List.of(), null);
        Callable<Object> delivery = () -> DeliveryFixture.deliver(deliveries, held, held.token(),
            new DeliveryService.Returned("t", null, null, null, DeliveryFixture.none(),
                DeliveryFixture.values(DeliveryFixture.AMOUNT, 1), null));

        Overlap overlap = overlap(delivery, "active", delivery);

        assertThat(overlap.waited()).as("the second delivery waited on the first's lock")
            .isTrue();
        assertRefusedBy(overlap, DispatchException.Reason.TRANSITION_NOT_PERMITTED);
        assertThat(acts(held.task(), "deliver"))
            .as("one act deliver was written").isEqualTo(1);
        assertThat(InstanceWire.single("SELECT count(*) FROM dispatch.delivery d JOIN "
                + "dispatch.act a ON a.id = d.act_id WHERE a.task_id = ?",
                HoldingFixture.taskId(held.task())))
            .as("and one delivery").isEqualTo(1);
    }

    // -----------------------------------------------------------------------

    /** A delivered task and the token its delivery handed out. */
    private record Delivered(DeliveryFixture.Held held, String token) {
    }

    private Delivered delivered(String prefix) {
        DeliveryFixture.Planted planted = DeliveryFixture.plant(prefix);
        DeliveryFixture.Held held = DeliveryFixture.held(holdings, tasks, planted,
            DeliveryFixture.started(instances, planted, Map.of()), List.of(), null);
        TaskView delivered = DeliveryFixture.deliver(deliveries, held, held.token(),
            new DeliveryService.Returned("t", null, null, null, DeliveryFixture.none(),
                DeliveryFixture.values(DeliveryFixture.AMOUNT, 1), null));
        return new Delivered(held, delivered.conflictToken());
    }

    /**
     * The first call held open while the second runs, and the red state read
     * while it is open: the task as it stood, in the state named.
     */
    private Overlap overlap(Callable<Object> first, String stoodIn, Callable<?> second)
            throws Exception {
        return new Overlap.Stage(em, tenantContext, InstanceWire.TENANT).run(() -> {
            Object done = first.call();
            assertThat(InstanceWire.rows("SELECT state FROM dispatch.task WHERE id = ?",
                    ((TaskView) done).id()))
                .as("RED STATE, observed: while the first call is open, a read of the store "
                    + "without the lock finds the task %s, and a second writer deciding on it "
                    + "would act on it again", stoodIn)
                .containsExactly(Map.of("state", stoodIn));
            return done;
        }, second);
    }

    private static void assertRefusedBy(Overlap overlap, DispatchException.Reason reason) {
        assertThat(overlap.first()).as("the first call was made").isInstanceOf(TaskView.class);
        assertThat(overlap.second()).as("the second call is refused, not failed")
            .isInstanceOfSatisfying(DispatchException.class, refused -> assertThat(
                refused.reason()).isEqualTo(reason));
    }

    /** How many acts of the kinds named the task carries. */
    private static long acts(TaskAddress task, String... kinds) {
        return InstanceWire.rows("SELECT kind FROM dispatch.act WHERE task_id = ?",
                HoldingFixture.taskId(task)).stream()
            .filter(row -> List.of(kinds).contains(String.valueOf(row.get("kind"))))
            .count();
    }
}
