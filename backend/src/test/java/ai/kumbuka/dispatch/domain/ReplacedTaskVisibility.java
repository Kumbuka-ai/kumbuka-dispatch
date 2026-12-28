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

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.stream.Collectors;

/**
 * A test double of the part that decides whether a caller sees a task: it
 * hides the tasks whose complete addresses it was handed, sees every other
 * one, and records every call it is asked, with the caller and the addresses
 * of the tasks asked about, in their order (REA-0029 D12 (1)).
 *
 * <p>An alternative without a priority, enabled only by {@link
 * TaskSeamProfile} (REA-0026 D26).
 */
@Alternative
@ApplicationScoped
public class ReplacedTaskVisibility implements TaskVisibility {

    /** One call: who asked, in which scope, about which tasks, by their complete addresses. */
    public record Call(TaskCaller caller, UUID scopeId, List<String> asked) {
    }

    private final Set<String> hidden = new CopyOnWriteArraySet<>();
    private final List<Call> calls = new CopyOnWriteArrayList<>();

    @Override
    public Set<Long> visible(TaskCaller caller, UUID scopeId, List<TaskAsked> tasks) {
        calls.add(new Call(caller, scopeId,
            tasks.stream().map(task -> task.address().complete()).toList()));
        return tasks.stream().filter(task -> !hidden.contains(task.address().complete()))
            .map(TaskAsked::id).collect(Collectors.toUnmodifiableSet());
    }

    /** Hides the tasks of the complete addresses given, beside those hidden before. */
    public void hide(String... addresses) {
        hidden.addAll(List.of(addresses));
    }

    /** Every call since the last reset, in the order asked. */
    public List<Call> calls() {
        return List.copyOf(calls);
    }

    /** Sees every task again and forgets the calls. */
    public void reset() {
        hidden.clear();
        calls.clear();
    }
}
