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
import ai.kumbuka.dispatch.surface.TaskWire;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.arc.ClientProxy;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.test.security.TestIdentityAssociation;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static ai.kumbuka.dispatch.domain.AcceptanceCourse.AMOUNT;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The build test of the part asked at {@code accept} (REA-0029 D11, step
 * S3a; REA-0026 D26): the part replaced by a double that answers no and
 * records every acceptance it is asked about ({@link ReplacedValuesInForce}),
 * and the course of {@link AcceptanceCourse} run under it: an instance with
 * the control field {@code amount} in force at 1, a task of the activity
 * {@code review} whose result contract names {@code amount}, delivered with 7
 * and accepted.
 *
 * <ul>
 *   <li><b>(a)</b> The double is asked exactly once, with the scope, the task
 *       and the activity of its commission, the activity {@code review} of
 *       version 1 of the selector.</li>
 *   <li><b>(b)</b> The task is closed as accepted.</li>
 *   <li><b>(c)</b> {@code read} of the instance answers {@code amount} at the
 *       value of the start, accepted by no act; the projection holds the same,
 *       and no value in force of the instance was put there by an act {@code
 *       accept}, though the trace of the instance carries that act.</li>
 *   <li><b>(d)</b> {@code read} of the task answers 7 as the value of its
 *       delivery.</li>
 * </ul>
 *
 * <p>{@code CommunityAcceptanceIT} runs the same course without the profile
 * and finds the value of the delivery in force (e). The double is an
 * alternative without a priority, enabled by the profile of this class alone.
 * Runs against a real PostgreSQL under the runtime role; every expectation is
 * written here as a literal.
 */
@QuarkusTest
@TestProfile(AcceptanceSeamIT.ReplacedSeam.class)
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class AcceptanceSeamIT {

    /** The profile that enables the double. */
    public static class ReplacedSeam implements QuarkusTestProfile {

        @Override
        public Set<Class<?>> getEnabledAlternatives() {
            return Set.of(ReplacedValuesInForce.class);
        }
    }

    @Inject TestIdentityAssociation identity;
    @Inject ReplacedValuesInForce part;
    @Inject ValuesInForceOnAccept injected;

    @BeforeEach
    void stage() {
        ReadWire.stage();
        part.reset();
    }

    @Test
    void under_the_profile_the_part_injected_is_the_double() {
        assertThat(ClientProxy.unwrap(injected).getClass())
            .as("the profile enables the double, and not the community default "
                + "CommunityAcceptanceIT finds")
            .isEqualTo(ReplacedValuesInForce.class);
    }

    @Test
    void the_acceptance_asks_the_part_once_with_its_scope_its_task_and_its_activity() {
        AcceptanceCourse.Accepted course = AcceptanceCourse.run(identity, "seam-accept-asked");

        assertThat(part.calls()).as("RED STATE, expected before the seam: nobody asks")
            .hasSize(1);
        AcceptedDelivery asked = part.calls().get(0);
        assertThat(List.of(asked.scopeId(), asked.task().complete()))
            .containsExactly(InstanceWire.SCOPE, course.task());
        assertThat(asked.activityId()).as("the activity of the commission in force")
            .isNotNull()
            .isEqualTo(InstanceWire.single("SELECT activity_id FROM dispatch.task WHERE id = ?",
                TaskWire.taskId(course.task())));
        Map<String, Object> activity = InstanceWire.rows("SELECT a.name, v.version "
            + "FROM dispatch.activity a JOIN dispatch.definition_version v "
            + "ON v.id = a.definition_version_id WHERE a.id = ?", asked.activityId()).get(0);
        assertThat(Arrays.asList(activity.get("name"), activity.get("version")))
            .as("the activity review of version 1, by name and version")
            .containsExactly("review", 1);
    }

    @Test
    void the_task_closes_as_accepted_though_the_part_answers_no() {
        AcceptanceCourse.Accepted course = AcceptanceCourse.run(identity, "seam-accept-closed");

        assertThat(AcceptanceCourse.read(course.task()))
            .containsEntry(InstanceWire.STATE, "closed")
            .containsEntry("resolution", "accepted");
    }

    @Test
    void no_value_of_the_delivery_goes_in_force_where_the_part_answers_no() {
        AcceptanceCourse.Accepted course = AcceptanceCourse.run(identity, "seam-accept-held");

        Map<String, Object> inForce = AcceptanceCourse.amountInForce(course.instance());
        assertThat(inForce).as("read of the instance answers the value of the start")
            .isNotNull()
            .doesNotContainKey("accepted_at");
        assertThat(AcceptanceCourse.decimal(inForce.get("value")))
            .as("RED STATE, expected before the seam: the acceptance put 7 in force")
            .isEqualTo("1");
        assertThat(AcceptanceCourse.projected(course.instance()))
            .as("the projection holds the value of the start, accepted by no act")
            .isEqualTo(Arrays.asList("1", null));
        assertThat(AcceptanceCourse.traced(course.instance()))
            .as("the trace of the instance carries the acceptance").contains("accept");
        assertThat(AcceptanceCourse.acceptedInForce(course.instance()))
            .as("and no value in force of the instance was put there by it")
            .isZero();
    }

    @Test
    void the_read_of_the_task_answers_the_value_delivered_as_the_value_of_its_delivery() {
        AcceptanceCourse.Accepted course = AcceptanceCourse.run(identity, "seam-accept-read");

        assertThat(AcceptanceCourse.read(course.task()))
            .containsEntry("delivery", Map.of("criteria", List.of(),
                "values", Map.of(AMOUNT, 7)));
    }
}
