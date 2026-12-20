/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.surface.InstanceWire;
import ai.kumbuka.dispatch.surface.ReadWire;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.arc.ClientProxy;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestIdentityAssociation;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static ai.kumbuka.dispatch.domain.AcceptanceCourse.AMOUNT;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The community build at {@code accept} (REA-0029 D11; DEC-0056/C8, C10):
 * without a profile, the part asked at {@code accept} is the community
 * default, and the course of {@link AcceptanceCourse} puts the value of the
 * accepted delivery in force as it did before the part, by the act {@code
 * accept}. {@code AcceptanceSeamIT} runs the same course under the double
 * that answers no and finds the value of the start instead, its red state
 * against this one. {@code DeliveryProjectionIT} and {@code
 * StepFiveAcceptanceIT} hold the same of every acceptance, unchanged.
 *
 * <p>Runs against a real PostgreSQL under the runtime role; every expectation
 * is written here as a literal.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class CommunityAcceptanceIT {

    @Inject TestIdentityAssociation identity;
    @Inject ValuesInForceOnAccept injected;

    @BeforeEach
    void stage() {
        ReadWire.stage();
    }

    @Test
    void the_part_injected_is_the_community_default() {
        assertThat(ClientProxy.unwrap(injected).getClass())
            .as("the ordinary build carries the community default, and no double")
            .isEqualTo(CommunityValuesInForceOnAccept.class);
    }

    @Test
    void the_acceptance_puts_the_value_of_its_delivery_in_force() {
        AcceptanceCourse.Accepted course = AcceptanceCourse.run(identity, "community-accept");

        assertThat(AcceptanceCourse.read(course.task()))
            .containsEntry(InstanceWire.STATE, "closed")
            .containsEntry("resolution", "accepted");
        Map<String, Object> inForce = AcceptanceCourse.amountInForce(course.instance());
        assertThat(inForce).as("read of the instance answers the value of the delivery, "
            + "accepted").isNotNull().containsKey("accepted_at");
        assertThat(AcceptanceCourse.decimal(inForce.get("value"))).isEqualTo("7");
        assertThat(AcceptanceCourse.projected(course.instance()))
            .as("the projection holds the value of the delivery, accepted by the act accept")
            .isEqualTo(Arrays.asList("7", AcceptanceCourse.acceptOf(course.task())));
        assertThat(AcceptanceCourse.read(course.task()))
            .containsEntry("delivery", Map.of("criteria", List.of(),
                "values", Map.of(AMOUNT, 7)));
    }
}
