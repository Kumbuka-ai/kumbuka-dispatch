/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * How every call asks the part that decides whether a caller sees a task
 * (REA-0029 D12 (1)), written once: for one task, refusing the task the
 * caller does not see as a task the scope does not hold, and for one block of
 * the rows a listing reads, once for the block.
 *
 * <p>A plain object of the domain, made by each service that answers a task
 * over the part the build carries, which it reaches through the supplier at
 * the moment of the call, so that it is the one injected into the service.
 * Logs nothing (DEC-0051, C4).
 */
final class TaskSight {

    private final Supplier<TaskVisibility> part;

    TaskSight(Supplier<TaskVisibility> part) {
        this.part = part;
    }

    /**
     * Refuses the task where the caller does not see it, as a task the scope
     * does not hold: the refusal carries nothing but its reason, as that one
     * does.
     *
     * @throws DispatchException {@code NOT_FOUND} where the caller does not see it
     */
    void require(Actor actor, UUID scopeId, TaskAddress address, long taskId) {
        if (!sees(actor, scopeId, address, taskId)) {
            throw new DispatchException(DispatchException.Reason.NOT_FOUND);
        }
    }

    /** Whether the caller sees the task: the part asked once, about it alone. */
    boolean sees(Actor actor, UUID scopeId, TaskAddress address, long taskId) {
        return seen(actor, scopeId, List.of(new TaskAsked(address, taskId))).contains(taskId);
    }

    /**
     * The surrogates of the tasks of one block the caller sees: the part asked
     * once for the whole block, and not at all for an empty one.
     *
     * @param block the tasks of the block, each once, in the order they were read
     */
    Set<Long> seen(Actor actor, UUID scopeId, List<TaskAsked> block) {
        if (block.isEmpty()) {
            return Set.of();
        }
        return Set.copyOf(Objects.requireNonNull(part.get().visible(TaskCaller.of(actor),
            scopeId, List.copyOf(block)), "the part answers the tasks the caller sees"));
    }
}
