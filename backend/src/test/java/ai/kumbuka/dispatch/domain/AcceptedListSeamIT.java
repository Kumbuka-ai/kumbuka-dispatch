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
import io.quarkus.test.junit.TestProfile;
import io.quarkus.test.security.TestIdentityAssociation;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The list in force after an acceptance the part asked at {@code accept}
 * answers no to (REA-0029 D17 (1), (3), (4)): under the profile of {@link
 * AcceptanceSeamIT}, whose double {@link ReplacedValuesInForce} answers no to
 * every acceptance, an instance of a selector of {@link ListWire} started with
 * the list [5] for the field {@code many_number}, marked many, and a delivery
 * of a task of the activity {@code review} with another list for that field,
 * accepted.
 *
 * <ul>
 *   <li><b>R1</b> A delivered list [1, 2]: {@code read} of the instance
 *       answers [5] on both surfaces, put there by no acceptance; the members
 *       of the field stay [5], no value in force was put there by the act
 *       {@code accept}, though the trace carries it.</li>
 *   <li><b>R2</b> A delivered empty list: the read answers [5].</li>
 *   <li><b>R5</b> The act {@code accept} carries {@code values_in_force}
 *       false, every other act of the instance true, read as the runtime
 *       role.</li>
 *   <li><b>R6</b> An {@code added_call} that appends [3] after such an
 *       acceptance appends to the list of the start: [5, 3].</li>
 * </ul>
 *
 * <p>{@code CommunityAcceptedListIT} runs the same delivery in the community
 * build and finds it in force; {@code AcceptedRecordSeamIT} holds the same of
 * a record. Runs against a real PostgreSQL under the runtime role with its
 * forced row level security; every expectation is written here as a literal.
 */
@QuarkusTest
@TestProfile(AcceptanceSeamIT.ReplacedSeam.class)
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class AcceptedListSeamIT {

    private static final String NUMBERS = "many_number";
    private static final String ACCEPTED_AT = "accepted_at";
    private static final String VALUE = "value";

    @Inject TestIdentityAssociation identity;
    @Inject ReplacedValuesInForce part;
    @Inject AddedCallValues port;

    @BeforeEach
    void stage() {
        ReadWire.stage();
        part.reset();
        InstanceWire.as(identity, InstanceWire.CONSOLE);
    }

    /** R1: a delivered list accepted under no leaves the list of the start in force. */
    @Test
    void a_list_accepted_where_the_part_answers_no_leaves_the_list_of_the_start_in_force() {
        String selector = ListWire.plant("held-list").selector();
        String instance = ListWire.started(selector, Map.of(NUMBERS, List.of(5)));
        ListWire.accepted(identity, selector, instance, Map.of(NUMBERS, List.of(1, 2)));

        assertThat(part.calls()).as("the part is asked once, for the one acceptance").hasSize(1);
        for (Surface surface : Surface.values()) {
            Map<String, Object> inForce = AcceptedListCourse.read(instance, surface)
                .get(NUMBERS);
            assertThat(inForce).as("read on %s answers a list for the field", surface)
                .isNotNull()
                .as("put in force by no acceptance, on %s", surface)
                .doesNotContainKey(ACCEPTED_AT);
            assertThat(AcceptedListCourse.decimals(inForce.get(VALUE)))
                .as("RED STATE, expected before the build: read on %s answers the accepted "
                    + "list [1, 2]", surface)
                .containsExactly("5");
        }
        assertThat(members(instance)).as("the members of the field stay those of the start")
            .containsExactly("5");
        assertThat(AcceptanceCourse.traced(instance))
            .as("the trace of the instance carries the acceptance").contains("accept");
        assertThat(AcceptanceCourse.acceptedInForce(instance))
            .as("and no value in force of the instance was put there by it")
            .isZero();
    }

    /** R2: a delivered empty list accepted under no leaves the list of the start in force. */
    @Test
    void an_empty_list_accepted_where_the_part_answers_no_leaves_the_list_of_the_start() {
        String selector = ListWire.plant("held-empty-list").selector();
        String instance = ListWire.started(selector, Map.of(NUMBERS, List.of(5)));
        ListWire.accepted(identity, selector, instance, Map.of(NUMBERS, List.of()));

        for (Surface surface : Surface.values()) {
            Map<String, Object> inForce = AcceptedListCourse.read(instance, surface)
                .get(NUMBERS);
            assertThat(inForce).as("read on %s answers a list for the field", surface)
                .isNotNull()
                .doesNotContainKey(ACCEPTED_AT);
            assertThat(AcceptedListCourse.decimals(inForce.get(VALUE)))
                .as("RED STATE, expected before the build: read on %s answers the accepted "
                    + "empty list", surface)
                .containsExactly("5");
        }
    }

    /** R5: the act accept carries false, every other act of the instance true. */
    @Test
    void the_act_accept_carries_values_in_force_false_and_every_other_act_true() {
        String selector = ListWire.plant("held-list-mark").selector();
        String instance = ListWire.started(selector, Map.of(NUMBERS, List.of(5)));
        ListWire.accepted(identity, selector, instance, Map.of(NUMBERS, List.of(1, 2)));

        List<String> marks = AcceptedListCourse.marks(instance);
        assertThat(marks.stream().filter(mark -> mark.startsWith("accept ")).toList())
            .as("RED STATE, expected before the build: the column does not exist; "
                + "the one act accept carries false")
            .containsExactly("accept false");
        assertThat(marks.stream().filter(mark -> !mark.startsWith("accept ")).toList())
            .as("every other act of the instance carries true, the start and the delivery "
                + "among them")
            .contains("start true", "deliver true")
            .allMatch(mark -> mark.endsWith(" true"));
    }

    /** R6: an append after an acceptance under no appends to the list of the start. */
    @Test
    void an_append_after_an_acceptance_under_no_appends_to_the_list_of_the_start() {
        String selector = ListWire.plant("held-list-append").selector();
        String instance = ListWire.started(selector, Map.of(NUMBERS, List.of(5)));
        ListWire.accepted(identity, selector, instance, Map.of(NUMBERS, List.of(1, 2)));

        AddedCallFixture.write(port, new InstanceAddress(InstanceWire.SLUG, selector,
            InstanceWire.number(instance)), AddedCallFixture.append(NUMBERS, List.of(3)));

        for (Surface surface : Surface.values()) {
            Map<String, Object> inForce = AcceptedListCourse.read(instance, surface)
                .get(NUMBERS);
            assertThat(inForce).as("read on %s answers a list for the field", surface)
                .isNotNull();
            assertThat(AcceptedListCourse.decimals(inForce.get(VALUE)))
                .as("RED STATE, expected before the build: the append follows the accepted "
                    + "list, [1, 2, 3], on %s", surface)
                .containsExactly("5", "3");
        }
        assertThat(members(instance)).as("and the members of the field follow it")
            .containsExactly("5", "3");
    }

    /** The members of {@code many_number} of the instance, as plain decimals, by their places. */
    private static List<String> members(String instance) {
        return InstanceWire.rows("SELECT m.number_value FROM dispatch.instance_field_member m "
                + "JOIN dispatch.control_field f ON f.id = m.control_field_id "
                + "WHERE m.instance_id = ? AND f.name = ? ORDER BY m.ordinal",
                InstanceWire.instanceId(instance), NUMBERS).stream()
            .map(row -> AcceptanceCourse.decimal(row.get("number_value")))
            .toList();
    }
}
