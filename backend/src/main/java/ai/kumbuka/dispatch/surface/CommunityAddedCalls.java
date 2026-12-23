/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import jakarta.enterprise.context.ApplicationScoped;

import java.util.List;

/**
 * The calls the community build adds to an instance: none (REA-0029 D12 (3)).
 * Its declaration, its tool list, its routes and {@code next} carry the
 * core's calls alone.
 */
@ApplicationScoped
public class CommunityAddedCalls implements AddedCalls {

    @Override
    public List<AddedCall> calls() {
        return List.of();
    }

    /**
     * Never reached: the core makes only a call a part declared, and this one
     * declares none.
     *
     * @throws IllegalStateException always, a defect of the core that reached it
     */
    @Override
    public void make(Made call) {
        throw new IllegalStateException("the community build adds no call");
    }
}
