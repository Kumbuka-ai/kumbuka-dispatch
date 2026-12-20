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
 * The additional store of the members a build adds to {@code create} and to
 * {@code start}, one of the three parts of the seam at the commission a build
 * replaces (REA-0029 D10; REA-0026 D26; REA-0027 D7).
 *
 * <p>The community build carries {@link CommunityAddedMembersStorage}, which
 * writes nothing. An enterprise build replaces it by a CDI alternative with a
 * priority (ADR-0018/C5).
 *
 * <p>The service calls it after it has written what the call writes, in the
 * transaction of the call, whether or not a member arrived: {@link
 * #storeInstance} once for the instance a {@code start} or a {@code create}
 * without a parent started, and {@link #storeTask} once for the task a {@code
 * create} wrote, after its idempotency key. A failure it raises rolls the
 * whole call back: no task, no instance, no act and no key stays written.
 */
public interface AddedMembersStorage {

    /**
     * Stores what this part keeps of the added members of a task created.
     *
     * @param task    the task, written in draft
     * @param members the members added to its creation as the check admitted them,
     *                by their declared names; empty where none arrived
     */
    void storeTask(PlacedTask task, Map<String, Object> members);

    /**
     * Stores what this part keeps of the added members of an instance started.
     *
     * @param instance the instance, written with its start act
     * @param members  the members added to its start as the check admitted them, by
     *                 their declared names; empty where none arrived
     */
    void storeInstance(PlacedInstance instance, Map<String, Object> members);
}
