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
 * <p>The service asks the check once for every {@code create} and every
 * {@code start}, whether or not a member arrived, before anything is read or
 * written; it raises the first refusal answered as the refusal of the call,
 * with the code and the path of the member, and writes nothing. An empty
 * list admits the call.
 */
public interface AddedMembersCheck {

    /**
     * The refusals of the added members of a call, in the order the call is
     * refused by them; empty where the call is admitted.
     *
     * @param act the call, with where it writes, who calls and the members as they arrived
     */
    List<MemberRefusal> refusals(AddedMembersAct act);
}
