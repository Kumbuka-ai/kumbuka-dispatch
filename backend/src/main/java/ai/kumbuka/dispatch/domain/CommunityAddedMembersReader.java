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
 * The reader of the added members of the community build: a task and an
 * instance have none, so the read answers as it always has (REA-0029 D10).
 */
@ApplicationScoped
public class CommunityAddedMembersReader implements AddedMembersReader {

    @Override
    public Map<String, Object> task(PlacedTask task) {
        return Map.of();
    }

    @Override
    public Map<String, Object> instance(PlacedInstance instance) {
        return Map.of();
    }
}
