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
 * A test double of the check of the added members: it records every call
 * whose member refusals the core asks for ({@link #refusals}), and answers the
 * refusal a test arms it with, or one refusal of a code for every member that
 * arrived, in the order the core hands them in, or none (REA-0029 D10). It
 * refuses the kind of the caller's identity for every call one of whose
 * members carries {@link #KIND_REFUSED}; the question after the kind
 * ({@link #admitsKind}) it does not record.
 *
 * <p>An alternative without a priority, enabled only by the profile of
 * {@link CommissionSeamIT} (REA-0026 D26).
 */
@Alternative
@ApplicationScoped
public class ReplacedMembersCheck implements AddedMembersCheck {

    /** The value of a member for which the double refuses the kind of the caller's identity. */
    static final String KIND_REFUSED = "zz-refuse-kind";

    private final List<AddedMembersAct> calls = new CopyOnWriteArrayList<>();
    private volatile @Nullable MemberRefusal armed;
    private volatile FieldRefusal.@Nullable Code every;

    @Override
    public List<MemberRefusal> refusals(AddedMembersAct act) {
        calls.add(act);
        FieldRefusal.Code code = every;
        if (code != null) {
            return act.members().all().keySet().stream()
                .map(member -> new MemberRefusal(code, member))
                .toList();
        }
        MemberRefusal refusal = armed;
        return refusal == null ? List.of() : List.of(refusal);
    }

    @Override
    public boolean admitsKind(AddedMembersAct act) {
        return !act.members().all().containsValue(KIND_REFUSED);
    }

    /** Every call whose member refusals were asked for since the last reset, in the order asked. */
    List<AddedMembersAct> calls() {
        return List.copyOf(calls);
    }

    /** Answers this refusal to every later call, or none. */
    void arm(@Nullable MemberRefusal refusal) {
        armed = refusal;
    }

    /** Answers a refusal of this code for every member of every later call, or none. */
    void armEvery(FieldRefusal.@Nullable Code code) {
        every = code;
    }

    void reset() {
        calls.clear();
        armed = null;
        every = null;
    }
}
