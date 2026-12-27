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

import java.util.Map;

/**
 * A test double of the reader of the added members: it answers {@link
 * #ANSWER} under {@code probe_answer} for every task and nothing for an
 * instance (REA-0029 D10, D18).
 *
 * <p>An alternative without a priority, enabled only by the profile of
 * {@link TaskAnswerSeamIT} (REA-0026 D26).
 */
@Alternative
@ApplicationScoped
public class ReplacedTaskAnswerReader implements AddedMembersReader {

    /** The value answered for every task. */
    public static final String ANSWER = "zz-answer-7731";

    @Override
    public Map<String, Object> task(PlacedTask task) {
        return Map.of("probe_answer", ANSWER);
    }

    @Override
    public Map<String, Object> instance(PlacedInstance instance) {
        return Map.of();
    }
}
