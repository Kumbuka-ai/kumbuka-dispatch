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
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * A test double of the check of the added members: it records every call it
 * is asked about, and answers the refusal a test arms it with, or none
 * (REA-0029 D10).
 *
 * <p>An alternative without a priority, enabled only by the profile of
 * {@link CommissionSeamIT} (REA-0026 D26).
 */
@Alternative
@ApplicationScoped
public class ReplacedMembersCheck implements AddedMembersCheck {

    private final List<AddedMembersAct> calls = new CopyOnWriteArrayList<>();
    private volatile @Nullable MemberRefusal armed;

    @Override
    public List<MemberRefusal> refusals(AddedMembersAct act) {
        calls.add(act);
        MemberRefusal refusal = armed;
        return refusal == null ? List.of() : List.of(refusal);
    }

    /** Every call asked about since the last reset, in the order asked. */
    List<AddedMembersAct> calls() {
        return List.copyOf(calls);
    }

    /** Answers this refusal to every later call, or none. */
    void arm(@Nullable MemberRefusal refusal) {
        armed = refusal;
    }

    void reset() {
        calls.clear();
        armed = null;
    }
}
