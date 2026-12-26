/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * The deliveries of a task and the activity of its commission in force, as
 * the read of a task offers them to the reader of the added members beside
 * the task (REA-0029 D16 (5); {@link AddedMembersReader#task(PlacedTask,
 * TaskDeliveries)}).
 *
 * <p><strong>Read when asked.</strong> Nothing is read when the offer is
 * made. The deliveries are read the first time {@link #deliveries()} is
 * called, the activity the first time {@link #activity()} is, each in the
 * transaction of the read and kept for the rest of it; a reader that asks
 * neither has the core read none of it, and the source of the facts of the
 * call is not asked for it. Asked outside the call to the reader, after the
 * read's transaction has ended, the offer is not to be relied on.
 *
 * <p><strong>The read filter.</strong> The values of each delivery are built
 * by the code that builds the values of the delivery in force the read
 * answers under {@code delivery}: each value, and each list or record as a
 * whole, as the read filter answers it for the facts of the call, which are
 * asked of their source at most once per read, shared with the read's own
 * answer (REA-0027 D26), so a build needs no identity of its own to answer
 * them.
 *
 * <p>What a build may do with the offer: answer members of the task from it,
 * which the read answers under {@code fields} as it answers every added
 * member. The community build carries a reader that never asks.
 */
public final class TaskDeliveries {

    /**
     * One delivery of the task.
     *
     * @param actId    the surrogate of its act {@code deliver}
     * @param accepted whether an act {@code accept} of the task refers to it
     * @param verdict  its verdict; absent where none was given
     * @param label    its outcome label; absent where none was given
     * @param values   the values of the control fields it wrote, by field
     *                 name, as the read filter answers them for the facts of
     *                 the call
     */
    public record Delivery(long actId, boolean accepted, @Nullable String verdict,
                           @Nullable String label, Map<String, Object> values) {

        public Delivery {
            values = Map.copyOf(values);
        }
    }

    /**
     * The activity of the commission in force.
     *
     * @param name      its name
     * @param versionId the surrogate of the definition version that declares it
     */
    public record Activity(String name, long versionId) {
    }

    private final Supplier<List<Delivery>> deliveriesSource;
    private final Supplier<Optional<Activity>> activitySource;
    private @Nullable List<Delivery> deliveries;
    private boolean activityRead;
    private @Nullable Activity activity;

    /**
     * An offer that reads by the sources given when it is first asked.
     *
     * @param deliveries what {@link #deliveries()} answers
     * @param activity   what {@link #activity()} answers
     */
    TaskDeliveries(Supplier<List<Delivery>> deliveries, Supplier<Optional<Activity>> activity) {
        this.deliveriesSource = Objects.requireNonNull(deliveries, "deliveries");
        this.activitySource = Objects.requireNonNull(activity, "activity");
    }

    /**
     * Every delivery of the task, in the order of its acts; empty where it
     * has none, a draft among them.
     */
    public List<Delivery> deliveries() {
        if (deliveries == null) {
            deliveries = List.copyOf(deliveriesSource.get());
        }
        return deliveries;
    }

    /**
     * The activity of the commission in force, and of a draft the activity
     * it names; absent where it names none.
     */
    public Optional<Activity> activity() {
        if (!activityRead) {
            activity = Objects.requireNonNull(activitySource.get(), "an activity or none")
                .orElse(null);
            activityRead = true;
        }
        return Optional.ofNullable(activity);
    }
}
