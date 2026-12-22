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

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * A test double of the part that admits a take-up: it answers the decision
 * it was armed with for the subject that claims, admits every other one, and
 * records every take-up it is asked about (REA-0029 D12 (2)).
 *
 * <p>An alternative without a priority, enabled only by {@link
 * TaskSeamProfile} (REA-0026 D26).
 */
@Alternative
@ApplicationScoped
public class ReplacedTakeUpAdmission implements TakeUpAdmission {

    private final Map<String, TakeUpDecision> armed = new ConcurrentHashMap<>();
    private final List<TakeUp> calls = new CopyOnWriteArrayList<>();

    @Override
    public TakeUpDecision decide(TakeUp takeUp) {
        calls.add(takeUp);
        return armed.getOrDefault(takeUp.caller().subject(), TakeUpDecision.admitted());
    }

    /** Answers the decision given to every take-up by the subject given. */
    void arm(String subject, TakeUpDecision decision) {
        armed.put(subject, decision);
    }

    /** Every take-up asked about since the last reset, in the order asked. */
    List<TakeUp> calls() {
        return List.copyOf(calls);
    }

    /** Admits every take-up again and forgets the calls. */
    void reset() {
        armed.clear();
        calls.clear();
    }
}
