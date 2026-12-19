/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import jakarta.enterprise.context.ApplicationScoped;

import java.util.Map;

/**
 * The additional store of the added members of the community build: there is
 * none, and nothing is written beside the rows of the service (REA-0029 D10).
 */
@ApplicationScoped
public class CommunityAddedMembersStorage implements AddedMembersStorage {

    @Override
    public void storeTask(PlacedTask task, Map<String, Object> members) {
        // The community build keeps no added member of a task.
    }

    @Override
    public void storeInstance(PlacedInstance instance, Map<String, Object> members) {
        // The community build keeps no added member of an instance.
    }
}
