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
 * The community build's answer to whether a caller may take a task up: every
 * take-up the state and the holder of the task admit goes ahead, so no act
 * {@code take_up_refused} is ever written (REA-0029 D12 (2)).
 */
@ApplicationScoped
public class CommunityTakeUpAdmission implements TakeUpAdmission {

    @Override
    public TakeUpDecision decide(TakeUp takeUp) {
        return TakeUpDecision.admitted();
    }
}
