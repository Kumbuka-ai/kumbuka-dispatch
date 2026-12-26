/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.surface.InstanceWire;
import ai.kumbuka.dispatch.surface.ReadWire;
import ai.kumbuka.dispatch.surface.TaskWire;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.arc.ClientProxy;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.test.security.TestIdentityAssociation;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static ai.kumbuka.dispatch.domain.DeliveriesCourse.AMOUNT;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The build test of the deliveries the read of a task offers its reader of
 * the added members (REA-0029 D16 (5); REA-0026 D26): the reader replaced by
 * {@link ReplacedDeliveriesReader}, which records what it is offered, the
 * read filter and the source of the facts of a call the community defaults,
 * and every read made on the assistant surface and on REST.
 *
 * <ul>
 *   <li><b>R1</b> A task delivered with {@code amount} at 7, sent back, and
 *       delivered again with 9 and accepted: the reader is offered both
 *       deliveries in this order, the first not accepted, the second
 *       accepted, each with the verdict and the label it was sent with and
 *       its value.</li>
 *   <li><b>R4</b> The activity of the commission in force: {@code review}, of
 *       the version the commission names, version 1; of a draft the activity
 *       it names; a draft that names no activity: none.</li>
 *   <li><b>R5</b> A task without a delivery: an empty list.</li>
 * </ul>
 *
 * <p>R2 and R3, the read filter and the source of the facts, are held by
 * {@link DeliveriesFilterSeamIT}; R6, the community build, by the tests of the
 * read that run without this profile and were left unchanged, among them
 * {@code CommunityCommissionIT}, {@code CommunityDefaultsIT}, {@code
 * CommunityAcceptanceIT} and {@code surface.ReadCallsIT}. The double is an
 * alternative without a priority; the profile of this class enables it and
 * no other double.
 * Runs against a real PostgreSQL under the runtime role; every expectation is
 * written here as a literal or read from the store by SQL.
 */
@QuarkusTest
@TestProfile(DeliveriesSeamIT.ReplacedSeam.class)
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class DeliveriesSeamIT {

    /** The profile that enables the double of the reader. */
    public static class ReplacedSeam implements QuarkusTestProfile {

        @Override
        public Set<Class<?>> getEnabledAlternatives() {
            return Set.of(ReplacedDeliveriesReader.class);
        }
    }

    @Inject TestIdentityAssociation identity;
    @Inject ReplacedDeliveriesReader reader;
    @Inject AddedMembersReader injected;

    @BeforeEach
    void stage() {
        ReadWire.stage();
        reader.reset();
    }

    @Test
    void under_the_profile_the_reader_injected_is_the_double() {
        assertThat(ClientProxy.unwrap(injected).getClass())
            .as("the profile enables the double, and not the community default")
            .isEqualTo(ReplacedDeliveriesReader.class);
    }

    // -----------------------------------------------------------------------
    // R1
    // -----------------------------------------------------------------------

    @Test
    void the_reader_is_offered_both_deliveries_in_their_order_with_the_marker_and_the_values() {
        String task = new DeliveriesCourse(identity, "offer-two").deliveredTwice();

        for (String surface : DeliveriesCourse.READS.keySet()) {
            ReplacedDeliveriesReader.Asked asked = readOnce(surface, task);
            assertThat(asked.offered())
                .as("RED STATE, expected before the seam: the read offers the reader the task "
                    + "alone (%s)", surface)
                .isTrue();
            assertThat(asked.deliveries().stream()
                    .map(delivery -> Arrays.asList(delivery.accepted(), delivery.verdict(),
                        delivery.label(), delivery.values().keySet(),
                        DeliveriesCourse.decimal(delivery.values().get(AMOUNT))))
                    .toList())
                .as("both deliveries in the order of their acts, the first sent back, the "
                    + "second accepted, as they were sent (%s)", surface)
                .containsExactly(
                    Arrays.asList(false, "red", "approved", Set.of(AMOUNT), "7"),
                    Arrays.asList(true, "green", "approved", Set.of(AMOUNT), "9"));
            assertThat(asked.deliveries().stream()
                    .map(ReplacedDeliveriesReader.Delivery::actId).toList())
                .as("each by its act deliver, read from the store (%s)", surface)
                .isEqualTo(deliverActs(task));
        }
    }

    // -----------------------------------------------------------------------
    // R4
    // -----------------------------------------------------------------------

    @Test
    void the_reader_is_offered_the_activity_of_the_commission_in_force_by_name_and_version() {
        String task = new DeliveriesCourse(identity, "offer-activity").sent();
        long version = InstanceWire.single("SELECT a.definition_version_id "
            + "FROM dispatch.task t JOIN dispatch.activity a ON a.id = t.activity_id "
            + "WHERE t.id = ?", TaskWire.taskId(task));
        assertThat(InstanceWire.single("SELECT version FROM dispatch.definition_version "
            + "WHERE id = ?", version)).as("the commission names version 1").isEqualTo(1L);

        for (String surface : DeliveriesCourse.READS.keySet()) {
            ReplacedDeliveriesReader.Asked asked = readOnce(surface, task);
            assertThat(asked.offered())
                .as("RED STATE, expected before the seam: the read offers the reader the task "
                    + "alone (%s)", surface)
                .isTrue();
            assertThat(asked.activity()).as("the activity review of that version (%s)", surface)
                .isEqualTo(new ReplacedDeliveriesReader.Activity("review", version));
        }
    }

    @Test
    void the_reader_is_offered_the_activity_a_draft_names() {
        String draft = new DeliveriesCourse(identity, "offer-draft-activity").draft();
        long version = InstanceWire.single("SELECT a.definition_version_id "
            + "FROM dispatch.draft d JOIN dispatch.activity a ON a.id = d.activity_id "
            + "WHERE d.task_id = ?", TaskWire.taskId(draft));

        for (String surface : DeliveriesCourse.READS.keySet()) {
            ReplacedDeliveriesReader.Asked asked = readOnce(surface, draft);
            assertThat(asked.activity()).as("the activity review the draft names (%s)", surface)
                .isEqualTo(new ReplacedDeliveriesReader.Activity("review", version));
            assertThat(asked.deliveries()).as("and no delivery (%s)", surface).isEmpty();
        }
    }

    @Test
    void the_reader_is_offered_no_activity_for_a_task_that_names_none() {
        String draft = DeliveriesCourse.draftWithoutActivity(identity, "offer-no-activity");

        for (String surface : DeliveriesCourse.READS.keySet()) {
            ReplacedDeliveriesReader.Asked asked = readOnce(surface, draft);
            assertThat(asked.offered())
                .as("RED STATE, expected before the seam: the read offers the reader the task "
                    + "alone (%s)", surface)
                .isTrue();
            assertThat(asked.activity()).as("no activity (%s)", surface).isNull();
            assertThat(asked.deliveries()).as("and no delivery (%s)", surface).isEmpty();
        }
    }

    // -----------------------------------------------------------------------
    // R5
    // -----------------------------------------------------------------------

    @Test
    void the_reader_is_offered_an_empty_list_for_a_task_without_a_delivery() {
        String task = new DeliveriesCourse(identity, "offer-none").sent();

        for (String surface : DeliveriesCourse.READS.keySet()) {
            ReplacedDeliveriesReader.Asked asked = readOnce(surface, task);
            assertThat(asked.offered())
                .as("RED STATE, expected before the seam: the read offers the reader the task "
                    + "alone (%s)", surface)
                .isTrue();
            assertThat(asked.deliveries()).as("an empty list (%s)", surface).isEmpty();
        }
    }

    /**
     * Reads the task on the surface named, as the console, and answers the
     * one read of a task the double recorded for it.
     */
    private ReplacedDeliveriesReader.Asked readOnce(String surface, String task) {
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        reader.reset();
        DeliveriesCourse.read(surface, task);
        List<ReplacedDeliveriesReader.Asked> calls = reader.calls();
        assertThat(calls).as("the read of the task asks the reader once (%s)", surface)
            .hasSize(1);
        assertThat(calls.get(0).task().id()).as("about the task read (%s)", surface)
            .isEqualTo(TaskWire.taskId(task));
        return calls.get(0);
    }

    /** The surrogates of the acts deliver of a task, in the order of their sequence, by SQL. */
    private static List<Long> deliverActs(String task) {
        return InstanceWire.rows("SELECT id FROM dispatch.act WHERE task_id = ? "
                + "AND kind = 'deliver' ORDER BY sequence", TaskWire.taskId(task)).stream()
            .map(row -> ((Number) row.get("id")).longValue())
            .toList();
    }
}
