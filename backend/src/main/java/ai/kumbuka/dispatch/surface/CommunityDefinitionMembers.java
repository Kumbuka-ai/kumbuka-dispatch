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
 * The members the community build adds to the declaration of {@code define},
 * of {@code create} and of {@code start}: none. A member beyond the ones
 * {@link ProcessVerb} declares is an unknown member here, refused by the form
 * check (DEC-0055; REA-0027 D22; REA-0029 D10). It names no type beyond the
 * community catalogue, no permission without a call and no form in place of
 * a value, by the defaults of {@link DefinitionMembers} (REA-0027 D28 (3), D29
 * (2)).
 */
@ApplicationScoped
public class CommunityDefinitionMembers implements DefinitionMembers {

    @Override
    public List<Argument> field() {
        return List.of();
    }

    @Override
    public List<Argument> activity() {
        return List.of();
    }

    @Override
    public List<Argument> task() {
        return List.of();
    }

    @Override
    public List<Argument> instance() {
        return List.of();
    }
}
