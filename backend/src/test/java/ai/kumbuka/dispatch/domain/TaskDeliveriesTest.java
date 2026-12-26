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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The offer of the deliveries of a task to the reader of the added members
 * (REA-0029 D16 (5)), without a database: nothing is read when the offer is
 * made, each part is read once when first asked, and a reader that does not
 * take the offer is handed the task alone by the default method and leaves
 * the offer unread. Every expectation is written here as a literal.
 */
class TaskDeliveriesTest {

    private static final PlacedTask TASK = new PlacedTask(
        UUID.fromString("00000000-0000-0000-0000-000000000001"),
        UUID.fromString("00000000-0000-0000-0000-000000000002"),
        new TaskAddress(new InstanceAddress("scope", "selector", 4), 1), 11L);

    private final AtomicInteger deliveriesRead = new AtomicInteger();
    private final AtomicInteger activityRead = new AtomicInteger();

    private TaskDeliveries offer(TaskDeliveries.@Nullable Activity activity) {
        return new TaskDeliveries(() -> {
            deliveriesRead.incrementAndGet();
            return List.of(new TaskDeliveries.Delivery(21L, true, "green", "approved",
                Map.of("amount", 9)));
        }, () -> {
            activityRead.incrementAndGet();
            return Optional.ofNullable(activity);
        });
    }

    @Test
    void nothing_is_read_when_the_offer_is_made() {
        offer(null);

        assertThat(List.of(deliveriesRead.get(), activityRead.get())).containsExactly(0, 0);
    }

    @Test
    void each_part_is_read_once_when_first_asked_and_kept() {
        TaskDeliveries offered = offer(new TaskDeliveries.Activity("review", 3L));

        assertThat(offered.deliveries()).containsExactly(new TaskDeliveries.Delivery(21L, true,
            "green", "approved", Map.of("amount", 9)));
        assertThat(List.of(deliveriesRead.get(), activityRead.get()))
            .as("the deliveries asked, the activity not yet").containsExactly(1, 0);
        offered.deliveries();
        assertThat(offered.activity()).contains(new TaskDeliveries.Activity("review", 3L));
        offered.activity();
        assertThat(List.of(deliveriesRead.get(), activityRead.get())).containsExactly(1, 1);
    }

    @Test
    void an_absent_activity_is_read_once_as_well() {
        TaskDeliveries offered = offer(null);

        assertThat(offered.activity()).isEmpty();
        assertThat(offered.activity()).isEmpty();
        assertThat(activityRead.get()).isEqualTo(1);
    }

    @Test
    void a_reader_that_does_not_take_the_offer_is_handed_the_task_alone_and_reads_nothing() {
        List<PlacedTask> handed = new ArrayList<>();
        AddedMembersReader taskAlone = new AddedMembersReader() {
            @Override
            public Map<String, Object> task(PlacedTask task) {
                handed.add(task);
                return Map.of("probe_fact", "zz-fact");
            }

            @Override
            public Map<String, Object> instance(PlacedInstance instance) {
                return Map.of();
            }
        };

        assertThat(taskAlone.task(TASK, offer(null)))
            .isEqualTo(Map.of("probe_fact", "zz-fact"));
        assertThat(handed).containsExactly(TASK);
        assertThat(new CommunityAddedMembersReader().task(TASK, offer(null)))
            .as("the community reader answers none").isEmpty();
        assertThat(List.of(deliveriesRead.get(), activityRead.get()))
            .as("neither reads the offer").containsExactly(0, 0);
    }
}
