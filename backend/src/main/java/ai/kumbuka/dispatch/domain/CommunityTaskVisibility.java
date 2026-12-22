/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import jakarta.enterprise.context.ApplicationScoped;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * The community build's answer to whether a caller sees a task: every
 * caller sees every task the scope holds, so every answer stands as it always
 * has (REA-0029 D12 (1)).
 */
@ApplicationScoped
public class CommunityTaskVisibility implements TaskVisibility {

    @Override
    public Set<Long> visible(TaskCaller caller, UUID scopeId, List<TaskAsked> tasks) {
        return tasks.stream().map(TaskAsked::id).collect(Collectors.toUnmodifiableSet());
    }
}
