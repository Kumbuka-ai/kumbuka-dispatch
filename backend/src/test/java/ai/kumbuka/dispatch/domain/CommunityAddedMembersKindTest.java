/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The community check of the added members never refuses the kind of the
 * caller's identity (REA-0029 D10): for every call, every kind and none, with
 * members and without, it admits the kind and leaves the answer to its
 * refusals of the members.
 */
class CommunityAddedMembersKindTest {

    private static final UUID SCOPE = UUID.fromString("00000000-0000-0000-0000-00000000c0de");

    @Test
    void the_community_check_admits_every_kind_of_identity() {
        List<IdentityKind> kinds = new ArrayList<>(List.of(IdentityKind.values()));
        kinds.add(null);
        List<AddedMembers> members = List.of(AddedMembers.none(),
            new AddedMembers(Map.of("probe_fact", "zz-refuse-kind"),
                Map.of("probe_run", "zz-refuse-kind")));
        List<String> refused = new ArrayList<>();
        CommunityAddedMembersCheck check = new CommunityAddedMembersCheck();

        for (AddedMembersAct.Verb verb : AddedMembersAct.Verb.values()) {
            for (IdentityKind kind : kinds) {
                for (AddedMembers arrived : members) {
                    AddedMembersAct act = new AddedMembersAct(verb, SCOPE, "sprint", null, "ada",
                        kind, arrived);
                    if (!check.admitsKind(act)) {
                        refused.add(verb + " " + kind + " " + arrived);
                    }
                }
            }
        }
        assertThat(refused).as("no call refused by the kind of its caller").isEmpty();
    }
}
