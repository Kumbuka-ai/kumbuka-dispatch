/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import org.jspecify.annotations.Nullable;

import java.util.UUID;

/**
 * An acceptance, as the part that decides whether the values of its delivery
 * go in force is asked about it (REA-0029 D11): where it is made, the task
 * whose delivery it accepts, and the activity of the commission in force on
 * that task.
 *
 * @param scopeId    the scope as the directory resolved it
 * @param task       the task whose delivery is accepted
 * @param activityId the row of {@code dispatch.activity} the commission in force
 *                   names, which carries the activity's name and the version that
 *                   declares it; absent on the copy of the stock placed without one
 */
public record AcceptedDelivery(UUID scopeId, TaskAddress task, @Nullable Long activityId) {
}
