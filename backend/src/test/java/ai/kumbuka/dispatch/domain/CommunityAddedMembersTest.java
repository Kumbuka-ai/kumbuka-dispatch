/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The community defaults of the seam at the commission (REA-0029 D10), held
 * against the members the test declaration of {@code CommissionSeamIT} adds:
 * the check refuses every added member as {@code CONTRACT_FIELD_UNDECLARED}
 * at its path and admits a call without one, and the reader answers none. In
 * the community build the check is never reached with a member, since its
 * declaration adds none; this is the answer it would give.
 */
class CommunityAddedMembersTest {

    private static final UUID SCOPE = UUID.fromString("00000000-0000-0000-0000-00000000c0de");

    @Test
    void the_community_check_refuses_every_added_member_at_its_path() {
        AddedMembersAct act = new AddedMembersAct(AddedMembersAct.Verb.CREATE, SCOPE, "sprint",
            null, "ada", IdentityKind.INTERNAL,
            new AddedMembers(Map.of("probe_fact", "x"), Map.of("probe_run", "y")));

        List<MemberRefusal> refusals = new CommunityAddedMembersCheck().refusals(act);

        assertThat(refusals).extracting(MemberRefusal::code, MemberRefusal::path)
            .as("the member of the task, then the member of the instance")
            .containsExactly(
                org.assertj.core.groups.Tuple.tuple(FieldRefusal.Code.CONTRACT_FIELD_UNDECLARED,
                    "fields.probe_fact"),
                org.assertj.core.groups.Tuple.tuple(FieldRefusal.Code.CONTRACT_FIELD_UNDECLARED,
                    "fields.probe_run"));
        assertThat(new CommunityAddedMembersCheck().refusals(new AddedMembersAct(
                AddedMembersAct.Verb.START, SCOPE, "sprint", null, "ada", null,
                AddedMembers.none())))
            .as("RED STATE, observed: a call without an added member is admitted").isEmpty();
    }

    @Test
    void the_community_reader_answers_no_member() {
        InstanceAddress instance = new InstanceAddress("probe", "sprint", 4);
        CommunityAddedMembersReader reader = new CommunityAddedMembersReader();
        assertThat(List.of(
                reader.task(new PlacedTask(SCOPE, SCOPE, new TaskAddress(instance, 1), 7L)),
                reader.instance(new PlacedInstance(SCOPE, SCOPE, instance, 3L))))
            .containsExactly(Map.of(), Map.of());
    }
}
