/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.domain.AcceptedListCourse.Surface;
import ai.kumbuka.dispatch.surface.InstanceWire;
import ai.kumbuka.dispatch.surface.ListWire;
import ai.kumbuka.dispatch.surface.ReadWire;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestIdentityAssociation;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The list in force after an acceptance in the community build, whose part
 * asked at {@code accept} answers yes (REA-0029 D11, D17 (4)): the delivery
 * of {@code AcceptedListSeamIT}, the list [1, 2] for the field {@code
 * many_number} of a selector of {@link ListWire} over the list [5] of the
 * start, accepted without a profile.
 *
 * <ul>
 *   <li><b>R4</b> {@code read} of the instance answers [1, 2] on both
 *       surfaces, put in force by the acceptance.</li>
 *   <li><b>R5</b> Every act of the instance carries {@code values_in_force}
 *       true, the act {@code accept} among them, read as the runtime
 *       role.</li>
 * </ul>
 *
 * <p>Runs against a real PostgreSQL under the runtime role with its forced row
 * level security; every expectation is written here as a literal.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class CommunityAcceptedListIT {

    private static final String NUMBERS = "many_number";

    @Inject TestIdentityAssociation identity;

    @BeforeEach
    void stage() {
        ReadWire.stage();
        InstanceWire.as(identity, InstanceWire.CONSOLE);
    }

    /** R4: the delivered list goes in force where the part answers yes. */
    @Test
    void a_list_accepted_in_the_community_build_goes_in_force() {
        String selector = ListWire.plant("community-list").selector();
        String instance = ListWire.started(selector, Map.of(NUMBERS, List.of(5)));
        ListWire.accepted(identity, selector, instance, Map.of(NUMBERS, List.of(1, 2)));

        for (Surface surface : Surface.values()) {
            Map<String, Object> inForce = AcceptedListCourse.read(instance, surface)
                .get(NUMBERS);
            assertThat(inForce).as("read on %s answers a list for the field", surface)
                .isNotNull()
                .as("put in force by the acceptance, on %s", surface)
                .containsKey("accepted_at");
            assertThat(AcceptedListCourse.decimals(inForce.get("value")))
                .as("read on %s answers the accepted list", surface)
                .containsExactly("1", "2");
        }
    }

    /** R5: every act of the instance carries true, the act accept among them. */
    @Test
    void every_act_carries_values_in_force_true_the_act_accept_among_them() {
        String selector = ListWire.plant("community-list-mark").selector();
        String instance = ListWire.started(selector, Map.of(NUMBERS, List.of(5)));
        ListWire.accepted(identity, selector, instance, Map.of(NUMBERS, List.of(1, 2)));

        assertThat(AcceptedListCourse.marks(instance))
            .as("RED STATE, expected before the build: the column does not exist; every "
                + "act carries true")
            .contains("start true", "deliver true", "accept true")
            .allMatch(mark -> mark.endsWith(" true"));
    }
}
