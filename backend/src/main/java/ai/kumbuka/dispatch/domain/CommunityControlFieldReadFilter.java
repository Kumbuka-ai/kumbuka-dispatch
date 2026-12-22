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

/**
 * The read filter of the community build: every value is answered as it is
 * (DEC-0060/C11), and every field may be listed by (REA-0027 D26).
 */
@ApplicationScoped
public class CommunityControlFieldReadFilter implements ControlFieldReadFilter {

    @Override
    public Object answered(ControlField field, CallerFacts caller, Object value) {
        return value;
    }

    @Override
    public boolean listable(List<ControlField> declarations, CallerFacts caller) {
        return true;
    }
}
