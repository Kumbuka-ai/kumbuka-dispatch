/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import jakarta.enterprise.context.ApplicationScoped;

import java.util.List;

/**
 * The check of the added members of the community build: every added member
 * that arrived is one the community build does not take, refused as {@code
 * CONTRACT_FIELD_UNDECLARED} at its path, in the order of the declaration,
 * the members of the task before those of the instance, as {@link
 * AddedMembers#all()} hands them (REA-0029 D10). It never refuses the kind
 * of the caller's identity: it keeps the default of {@link
 * AddedMembersCheck#admitsKind}. The declaration of the community build adds
 * none, so the form check refuses each as an unknown argument first and this
 * answer is never reached there; a call without an added member is
 * admitted.
 */
@ApplicationScoped
public class CommunityAddedMembersCheck implements AddedMembersCheck {

    @Override
    public List<MemberRefusal> refusals(AddedMembersAct act) {
        return act.members().all().keySet().stream()
            .map(member -> new MemberRefusal(FieldRefusal.Code.CONTRACT_FIELD_UNDECLARED, member))
            .toList();
    }
}
