/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import java.util.Objects;
import java.util.UUID;

/**
 * A take-up, as the part that admits it is asked about it (REA-0029 D12
 * (2)): who claims, where, and which task.
 *
 * @param caller  who claims
 * @param scopeId the scope as the directory resolved it
 * @param task    the task claimed, by its complete address and its surrogate
 */
public record TakeUp(TaskCaller caller, UUID scopeId, TaskAsked task) {

    public TakeUp {
        Objects.requireNonNull(caller, "caller");
        Objects.requireNonNull(scopeId, "scopeId");
        Objects.requireNonNull(task, "task");
    }
}
