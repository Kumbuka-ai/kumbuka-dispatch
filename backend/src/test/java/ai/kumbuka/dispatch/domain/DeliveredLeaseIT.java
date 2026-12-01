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
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static ai.kumbuka.dispatch.domain.HoldingFixture.EXECUTOR;
import static ai.kumbuka.dispatch.domain.HoldingFixture.OTHER;
import static ai.kumbuka.dispatch.domain.HoldingFixture.executing;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The lease of a delivered task and of one sent back, on the clock of the
 * tests (REA-0010 D27, D38, parameters of the wave; data model A.5 "Holding",
 * I5): a lease runs only while the task is active, so the end of a lease that
 * passes while the task is delivered is no lapse, parks nothing and leaves the
 * holder its task; {@code rework} starts a lease of thirty minutes from its act
 * whatever the claim named, and hands out no receipt, so the holder renews and
 * delivers again under the receipt it holds.
 *
 * <p>The service reads the instant the test sets ({@link SettableClock}); each
 * case takes an instant of its own, later than every earlier case's, so the
 * acts of an instance keep rising. The rows are read by SQL as the store holds
 * them.
 */
@QuarkusTest
@TestProfile(SettableClock.Profile.class)
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class DeliveredLeaseIT {

    private static final Instant START = Instant.parse("2034-02-03T04:05:06.000007Z");

    @Inject HoldingService holdings;
    @Inject TaskService tasks;
    @Inject InstanceService instances;
    @Inject DeliveryService deliveries;
    @Inject SettableClock clock;

    @Test
    void an_end_of_a_lease_that_passes_while_the_task_is_delivered_is_no_lapse() {
        clock.set(START);
        DeliveryFixture.Held held = held("delivered-lease", null);
        TaskView delivered = DeliveryFixture.deliver(deliveries, held, held.token(),
            DeliveryFixture.textOnly("t"));

        clock.set(START.plus(Duration.ofHours(3)));
        Instant leaseEnd = ((Timestamp) InstanceWire.rows("SELECT max(l.expires_at) AS e "
            + "FROM dispatch.lease l JOIN dispatch.holding h ON h.id = l.holding_id "
            + "WHERE h.task_id = ?", HoldingFixture.taskId(held.task())).get(0).get("e"))
            .toInstant();
        assertThat(leaseEnd).as("RED STATE, observed: the end of the claim's lease has passed")
            .isBefore(clock.instant());

        TaskView standing = holdings.standing(OTHER, held.task(), InstanceWire.SCOPE)
            .orElseThrow();
        assertThat(List.of(standing.state(), String.valueOf(standing.standing().parked())))
            .as("the task stays delivered, unparked").containsExactly("delivered", "false");
        Map<String, Long> before = DefinitionFixture.rowCounts();
        assertThatThrownBy(() -> HoldingFixture.claim(holdings, OTHER, held.task()))
            .as("another's claim finds the task held by its holder")
            .isInstanceOfSatisfying(DispatchException.class, refused -> assertThat(
                refused.reason()).isEqualTo(DispatchException.Reason.CLAIM_HELD));
        assertThat(DefinitionFixture.rowCounts()).isEqualTo(before);
        assertThat(HoldingFixture.holdingRows(held.task()))
            .as("the holding stays open; no lapse is written or counted").hasSize(1)
            .extracting(row -> row.get("ended_by_act_id")).containsOnlyNulls();

        TaskView reworked = DeliveryFixture.rework(deliveries, held.task(),
            delivered.conflictToken());
        TaskView renewed = holdings.renew(EXECUTOR, held.task(), InstanceWire.SCOPE,
            new HoldingService.Renew(held.receipt(), reworked.conflictToken(), null),
            executing(EXECUTOR));
        assertThat(renewed.state())
            .as("sent back, the holder holds it still: no lapse opened it in between")
            .isEqualTo("active");
    }

    @Test
    void rework_starts_thirty_minutes_whatever_the_claim_named_and_the_holder_goes_on() {
        Instant at = START.plus(Duration.ofDays(1));
        for (Duration named : List.of(Duration.ofHours(2), Duration.ofMinutes(5))) {
            at = at.plus(Duration.ofHours(1));
            clock.set(at);
            DeliveryFixture.Held held = held("rework-lease", named);
            assertThat(leaseAfterAct(held.task(), "claim"))
                .as("RED STATE, observed: the claim's lease lasts as it named").isEqualTo(named);
            TaskView delivered = DeliveryFixture.deliver(deliveries, held, held.token(),
                DeliveryFixture.textOnly("first"));
            clock.set(at.plus(Duration.ofMinutes(1)));

            TaskView reworked = DeliveryFixture.rework(deliveries, held.task(),
                delivered.conflictToken());

            assertThat(leaseAfterAct(held.task(), "rework"))
                .as("thirty minutes after the act rework, after a claim of %s", named)
                .isEqualTo(Duration.ofMinutes(30));
            assertThat(reworked.standing().receipt()).as("rework hands out no receipt").isNull();
            assertThat(HoldingFixture.rows("receipt", held.task())).isEqualTo(1);
            TaskView renewed = holdings.renew(EXECUTOR, held.task(), InstanceWire.SCOPE,
                new HoldingService.Renew(held.receipt(), reworked.conflictToken(), null),
                executing(EXECUTOR));
            TaskView again = DeliveryFixture.deliver(deliveries, held, renewed.conflictToken(),
                DeliveryFixture.textOnly("second"));
            assertThat(again.state())
                .as("the holder renews and delivers again with the receipt it holds")
                .isEqualTo("delivered");
        }
    }

    // -----------------------------------------------------------------------

    /** A task of a plain activity, without criteria, sent and claimed for the duration named. */
    private DeliveryFixture.Held held(String prefix, Duration duration) {
        DeliveryFixture.Planted planted = DeliveryFixture.plant(prefix);
        return DeliveryFixture.held(holdings, tasks, planted,
            DeliveryFixture.started(instances, planted, Map.of()), List.of(), duration);
    }

    /** How long after its act the youngest lease of the task's acts of a kind ends. */
    private static Duration leaseAfterAct(TaskAddress task, String kind) {
        Map<String, Object> row = InstanceWire.rows("SELECT a.at, l.expires_at FROM dispatch.lease l "
            + "JOIN dispatch.act a ON a.id = l.act_id WHERE a.task_id = ? AND a.kind = ? "
            + "ORDER BY l.id DESC LIMIT 1", HoldingFixture.taskId(task), kind).get(0);
        return Duration.between(((Timestamp) row.get("at")).toInstant(),
            ((Timestamp) row.get("expires_at")).toInstant());
    }
}
