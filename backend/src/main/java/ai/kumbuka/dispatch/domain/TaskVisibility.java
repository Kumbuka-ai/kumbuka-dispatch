/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Whether a caller sees a task, the first of the two parts a build replaces
 * at a task (REA-0029 D12 (1); REA-0026 D26).
 *
 * <p>The community build carries {@link CommunityTaskVisibility}, which sees
 * every task, so no answer of the community build changes. An enterprise
 * build replaces it by a CDI alternative with a priority (ADR-0018/C5).
 *
 * <p>The service asks it before it answers a task at its address and before
 * any other check of a call on a task, in the transaction of the call and,
 * for a call that locks, under the locks of the task's instance and of the
 * task: the head, the texts, the free fields and the appendices of a task,
 * the reading of its own texts by its holder, and every act on it. A task the
 * caller does not see answers {@code NOT_FOUND}, byte for byte as a task the
 * scope does not hold, whatever a later check would have answered. Where a
 * call names a second task -- the task a draft concerns, the target of a
 * curation -- that task is asked about too, and answers as one that is not
 * there.
 *
 * <p>A listing asks it once for every block of rows it reads, never once a
 * row: {@code query} for the tasks of a block, {@code read_trace} for the
 * tasks the acts of a block are about. The rows of a task the caller does not
 * see are left out and the page fills from the rows that follow; nothing in
 * the answer shows that a row was left out. {@code read_trace} asks it once
 * more for a page whose acts {@code added_call} carry sources that name
 * tasks, about those tasks (REA-0029 D19 (3)); a task the caller does not see
 * is left out of its source, and the page stays as it is.
 */
public interface TaskVisibility {

    /**
     * The tasks among those given that the caller sees, by their surrogates.
     * A surrogate it answers that was not asked about is ignored.
     *
     * @param caller  who calls
     * @param scopeId the scope the tasks stand in, as the directory resolved it
     * @param tasks   the tasks asked about, at least one, in the order the call
     *                reads them
     */
    Set<Long> visible(TaskCaller caller, UUID scopeId, List<TaskAsked> tasks);
}
