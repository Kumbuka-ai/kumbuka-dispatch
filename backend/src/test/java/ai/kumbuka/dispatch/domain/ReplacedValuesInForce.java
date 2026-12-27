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
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * A test double of the part that decides whether the values of an accepted
 * delivery go in force: it records every acceptance it is asked about, with
 * its scope, its task and its activity, and answers no to every one (REA-0029
 * D11).
 *
 * <p>An alternative without a priority, enabled only by the profile of
 * {@link AcceptanceSeamIT}, which {@link AcceptedListSeamIT} shares, and by
 * the profile of {@link AcceptedRecordSeamIT} (REA-0026 D26).
 */
@Alternative
@ApplicationScoped
public class ReplacedValuesInForce implements ValuesInForceOnAccept {

    private final List<AcceptedDelivery> calls = new CopyOnWriteArrayList<>();

    @Override
    public boolean putsInForce(AcceptedDelivery accepted) {
        calls.add(accepted);
        return false;
    }

    /** Every acceptance asked about since the last reset, in the order asked. */
    List<AcceptedDelivery> calls() {
        return List.copyOf(calls);
    }

    void reset() {
        calls.clear();
    }
}
