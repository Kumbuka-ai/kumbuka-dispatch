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
 * The additional store of the community build: there is none, and nothing
 * is written beside the rows of the service, neither for an act nor for a
 * version (DEC-0060/C11; REA-0027 D7); so it answers no added member of a
 * stored version, neither at an entry of its schema nor at an activity, by
 * the defaults of {@link ControlFieldAdditionalStorage#definitionMembers}
 * (REA-0027 D28 (2)) and {@link ControlFieldAdditionalStorage#activityMembers}
 * (D30 (1)).
 */
@ApplicationScoped
public class CommunityControlFieldAdditionalStorage implements ControlFieldAdditionalStorage {

    @Override
    public void store(Act act, List<CheckedField> values) {
        // The community build keeps no value beyond the rows the service writes.
    }

    @Override
    public void storeDefinition(DefinitionRepository.Declared version,
                                DefinitionService.Define sent) {
        // The community build keeps nothing of a version beyond the rows the service writes.
    }
}
