/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

/**
 * A refusal the check of the added members answers for a call (REA-0029 D10,
 * in the form of REA-0027 D7): one of the four contract refusal codes and the
 * name of the added member it concerns, never its value (DEC-0043 R18, R19;
 * DEC-0056/C21).
 *
 * <p>The service raises the first refusal of a check as the refusal of the
 * call, with the path {@code fields.<member>}; a refusal that names a member
 * the call did not carry is a defect of the check, not an answer to the
 * caller. The refusal of the kind of the caller's identity is no member
 * refusal: {@link AddedMembersCheck#admitsKind} answers it, without a path.
 *
 * @param code   the contract refusal code
 * @param member the declared name of the added member
 */
public record MemberRefusal(FieldRefusal.Code code, String member) {

    /** Where the member travels, as the declaration places it: {@code fields.<member>}. */
    public String path() {
        return "fields." + member;
    }
}
