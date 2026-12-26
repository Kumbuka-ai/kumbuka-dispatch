/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import java.util.Map;

/**
 * The reader of the members a build adds to {@code create} and to {@code
 * start}, one of the three parts of the seam at the commission a build
 * replaces (REA-0029 D10; REA-0026 D26).
 *
 * <p>The community build carries {@link CommunityAddedMembersReader}, which
 * answers none, so no answer of the community build changes. An enterprise
 * build replaces it by a CDI alternative with a priority (ADR-0018/C5).
 *
 * <p>The read of a task and of an instance asks it once, in the transaction
 * of the read, and answers what it returns under {@code fields}, by the
 * declared names, after the members the read answers itself. A name the read
 * answers itself is a defect of the reader. The read of a task asks it by
 * {@link #task(PlacedTask, TaskDeliveries)}, which offers beside the task its
 * deliveries and the activity of its commission in force (REA-0029 D16 (5)).
 */
public interface AddedMembersReader {

    /**
     * The added members of a task, by their declared names, in the order they
     * are answered; empty where it has none.
     *
     * @param task the task read
     */
    Map<String, Object> task(PlacedTask task);

    /**
     * The added members of a task, by their declared names, in the order they
     * are answered; empty where it has none. The method the read of a task
     * calls.
     *
     * <p>Beside the task it is offered the task's deliveries and the activity
     * of its commission in force, read only when the reader asks them, in the
     * transaction of the read, the values of each delivery as the read filter
     * answers them for the facts of the call ({@link TaskDeliveries}). A build
     * may answer members of the task from them, so it need not read the rows
     * of the core or an identity of its own for them; nothing here prevents a
     * build from doing so, and the seam is offered so that it does not.
     *
     * <p>Delegates to {@link #task(PlacedTask)} and asks the offer nothing, so
     * a reader that does not override it answers as it did before.
     *
     * @param task       the task read
     * @param deliveries its deliveries and the activity of its commission in force
     */
    default Map<String, Object> task(PlacedTask task, TaskDeliveries deliveries) {
        return task(task);
    }

    /**
     * The added members of an instance, by their declared names, in the order
     * they are answered; empty where it has none.
     *
     * @param instance the instance read
     */
    Map<String, Object> instance(PlacedInstance instance);
}
