/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import java.util.List;

/**
 * The check of the members a build adds to the declaration of {@code create}
 * and of {@code start}, one of the three parts of the seam at the commission a
 * build replaces (REA-0029 D10; REA-0026 D26; in the form of REA-0027 D7).
 *
 * <p>The community build carries {@link CommunityAddedMembersCheck}, which
 * refuses every added member: its declaration adds none, so the form check
 * refuses each as an unknown argument before this check is asked. An
 * enterprise build replaces it by a CDI alternative with a priority
 * (ADR-0018/C5).
 *
 * <p>The service asks the check for every {@code create} and every {@code
 * start}, whether or not a member arrived, before anything is read or
 * written. It asks {@link #admitsKind} first and refuses the call as {@code
 * IDENTITY_KIND_REFUSED} where the check does not admit the kind of the
 * caller's identity for it, in the form {@code activate} refuses a caller who
 * is not a person (DEC-0059/C13), naming no member and no value. Otherwise
 * it asks {@link #refusals} and raises the first refusal answered as the
 * refusal of the call, with the code and the path of the member. Either
 * refusal writes nothing; an empty list admits the call.
 */
public interface AddedMembersCheck {

    /**
     * Whether the check admits the kind of the caller's identity for the
     * call, asked before any refusal of a member; {@code true} unless a build
     * replaces it (REA-0029 D10).
     *
     * @param act the call, with where it writes, who calls with the kind of the
     *            identity, and the members that arrived
     */
    default boolean admitsKind(AddedMembersAct act) {
        return true;
    }

    /**
     * The refusals of the added members of a call, in the order the call is
     * refused by them; empty where the call is admitted. The members of the
     * call come in the order of the declaration, those of the task before
     * those of the instance ({@link AddedMembers#all()}).
     *
     * @param act the call, with where it writes, who calls and the members that arrived
     */
    List<MemberRefusal> refusals(AddedMembersAct act);
}
