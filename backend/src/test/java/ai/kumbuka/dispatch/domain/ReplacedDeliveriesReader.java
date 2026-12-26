/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * A test double of the reader of the added members that records, for every
 * read of a task, what the read offered it beside the task: the deliveries of
 * the task and the activity of its commission in force (REA-0029 D16 (5)).
 * Armed with {@link #askNothing()}, it takes the task alone and asks the offer
 * nothing. It answers no member, so the answer of the read stays the
 * community build's.
 *
 * <p>An alternative without a priority, enabled only by the profiles of
 * {@link DeliveriesSeamIT} and {@link DeliveriesFilterSeamIT} (REA-0026 D26).
 */
@Alternative
@ApplicationScoped
public class ReplacedDeliveriesReader implements AddedMembersReader {

    /**
     * One delivery as the double was offered it.
     *
     * @param verdict its verdict; absent where none was offered
     * @param label   its outcome label; absent where none was offered
     */
    record Delivery(long actId, boolean accepted, @Nullable String verdict,
                    @Nullable String label, Map<String, Object> values) {
    }

    /** The activity of the commission in force as the double was offered it. */
    record Activity(String name, long versionId) {
    }

    /**
     * One read of a task.
     *
     * @param offered    whether the read offered the double the deliveries
     *                   and the activity at all, and the double asked them
     * @param deliveries the deliveries it was offered; empty where it was
     *                   offered none or did not ask
     * @param activity   the activity it was offered; absent where there was
     *                   none, it was offered none or did not ask
     */
    record Asked(PlacedTask task, boolean offered, List<Delivery> deliveries,
                 @Nullable Activity activity) {
    }

    private final List<Asked> calls = new CopyOnWriteArrayList<>();
    private volatile boolean asks = true;

    @Override
    public Map<String, Object> task(PlacedTask task) {
        calls.add(new Asked(task, false, List.of(), null));
        return Map.of();
    }

    @Override
    public Map<String, Object> task(PlacedTask task, TaskDeliveries deliveries) {
        if (!asks) {
            return task(task);
        }
        calls.add(new Asked(task, true, deliveries.deliveries().stream()
            .map(delivery -> new Delivery(delivery.actId(), delivery.accepted(),
                delivery.verdict(), delivery.label(), delivery.values()))
            .toList(), deliveries.activity()
            .map(activity -> new Activity(activity.name(), activity.versionId()))
            .orElse(null)));
        return Map.of();
    }

    @Override
    public Map<String, Object> instance(PlacedInstance instance) {
        return Map.of();
    }

    /** Takes the task alone from now on, and asks the offer nothing. */
    void askNothing() {
        asks = false;
    }

    /** Every read of a task since the last reset, in the order made. */
    List<Asked> calls() {
        return List.copyOf(calls);
    }

    /** Forgets the reads and asks the offer again. */
    void reset() {
        calls.clear();
        asks = true;
    }
}
