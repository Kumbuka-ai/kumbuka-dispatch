/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import jakarta.enterprise.context.ApplicationScoped;

/**
 * The community build's answer to whether the values of an accepted delivery
 * go in force: yes, for every activity, so every acceptance puts the values of
 * its delivery in force for the instance as it always has (REA-0029 D11;
 * DEC-0056/C8, C10).
 */
@ApplicationScoped
public class CommunityValuesInForceOnAccept implements ValuesInForceOnAccept {

    @Override
    public boolean putsInForce(AcceptedDelivery accepted) {
        return true;
    }
}
