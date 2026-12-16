/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.repository.DefinitionRepository;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.List;

/**
 * The additional store of the core build: there is none, and nothing
 * is written beside the rows of the service, neither for an act nor for a
 * version.
 */
@ApplicationScoped
public class CommunityControlFieldAdditionalStorage implements ControlFieldAdditionalStorage {

    @Override
    public void store(Act act, List<CheckedField> values) {
        // The core build keeps no value beyond the rows the service writes.
    }

    @Override
    public void storeDefinition(DefinitionRepository.Declared version,
                                DefinitionService.Define sent) {
        // The core build keeps nothing of a version beyond the rows the service writes.
    }
}
