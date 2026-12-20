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
import jakarta.inject.Inject;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * A test double of the reader of the added members: it records every task
 * and every instance it is asked about, and answers the members {@link
 * ReplacedMembersStorage} keeps of it (REA-0029 D10).
 *
 * <p>An alternative without a priority, enabled only by the profile of
 * {@link CommissionSeamIT} (REA-0026 D26).
 */
@Alternative
@ApplicationScoped
public class ReplacedMembersReader implements AddedMembersReader {

    @Inject ReplacedMembersStorage storage;

    private final List<Object> calls = new CopyOnWriteArrayList<>();

    @Override
    public Map<String, Object> task(PlacedTask task) {
        calls.add(task);
        return storage.ofTask(task.id());
    }

    @Override
    public Map<String, Object> instance(PlacedInstance instance) {
        calls.add(instance);
        return storage.ofInstance(instance.id());
    }

    /** Every task and instance asked about since the last reset, in the order asked. */
    List<Object> calls() {
        return List.copyOf(calls);
    }

    void reset() {
        calls.clear();
    }
}
