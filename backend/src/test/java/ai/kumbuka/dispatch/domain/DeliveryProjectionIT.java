/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.surface.InstanceWire;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static ai.kumbuka.dispatch.domain.DeliveryFixture.AMOUNT;
import static ai.kumbuka.dispatch.domain.DeliveryFixture.values;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The projection of the values in force (REA-0010 D18; DEC-0056 C8, C10):
 * {@code instance_field_value} holds, per instance and field, the value the
 * start or the acceptance accepted last wrote, with the accepting act and a
 * copy of the typed value; a delivery that waits for its judgement or was sent
 * back changes nothing.
 *
 * <p>Every expectation is written here from the order: the projection is read
 * by SQL after each act, and a fold of the trail written in this test -- the
 * values of the start, then for each act {@code accept} in the order of the
 * acts the values of the delivery it refers to, the later one in force --
 * rebuilds it from the acts alone, independent of the code of the service,
 * and finds no difference.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class DeliveryProjectionIT {

    @Inject HoldingService holdings;
    @Inject TaskService tasks;
    @Inject InstanceService instances;
    @Inject DeliveryService deliveries;

    @Test
    void the_value_in_force_follows_the_start_and_the_acceptances_after_each_act() {
        DeliveryFixture.Planted planted = DeliveryFixture.plant("projection-three");
        InstanceAddress instance = DeliveryFixture.started(instances, planted,
            values(AMOUNT, 1));
        long instanceId = InstanceWire.instanceId(instance.complete());
        assertThat(inForce(instanceId)).as("after the start, its value, accepted by no act")
            .isEqualTo(new InForce(1, null));

        DeliveryFixture.Held first = held(planted, instance);
        TaskView firstDelivered = deliver(first, 2);
        assertThat(inForce(instanceId)).as("a delivery waiting for its judgement changes nothing")
            .isEqualTo(new InForce(1, null));
        DeliveryFixture.accept(deliveries, first.task(), firstDelivered.conflictToken());
        long firstAccept = HoldingFixture.actOf(first.task(), "accept");
        assertThat(inForce(instanceId)).as("the first acceptance puts the first value in force")
            .isEqualTo(new InForce(2, firstAccept));

        DeliveryFixture.Held second = held(planted, instance);
        TaskView secondDelivered = deliver(second, 3);
        assertThat(inForce(instanceId)).as("the second, delivered and unjudged, changes nothing")
            .isEqualTo(new InForce(2, firstAccept));
        DeliveryFixture.rework(deliveries, second.task(), secondDelivered.conflictToken());
        assertThat(inForce(instanceId)).as("and sent back it changes nothing either")
            .isEqualTo(new InForce(2, firstAccept));

        DeliveryFixture.Held third = held(planted, instance);
        TaskView thirdDelivered = deliver(third, 4);
        DeliveryFixture.accept(deliveries, third.task(), thirdDelivered.conflictToken());
        long thirdAccept = HoldingFixture.actOf(third.task(), "accept");
        assertThat(inForce(instanceId)).as("the third acceptance puts the third value in force")
            .isEqualTo(new InForce(4, thirdAccept));

        assertThat(InstanceWire.single("SELECT count(*) FROM dispatch.instance_field_value "
                + "WHERE instance_id = ?", instanceId))
            .as("one row per instance and field, carried forward").isEqualTo(1);
        assertThat(projection(instanceId)).as("the fold of the trail finds no difference")
            .isEqualTo(fold(instanceId));
    }

    @Test
    void the_delivery_accepted_last_is_in_force_though_it_was_delivered_first() {
        DeliveryFixture.Planted planted = DeliveryFixture.plant("projection-order");
        InstanceAddress instance = DeliveryFixture.started(instances, planted, Map.of());
        long instanceId = InstanceWire.instanceId(instance.complete());
        assertThat(inForce(instanceId)).as("RED STATE, observed: the start wrote no value")
            .isNull();
        DeliveryFixture.Held early = held(planted, instance);
        TaskView earlyDelivered = deliver(early, 10);
        DeliveryFixture.Held late = held(planted, instance);
        TaskView lateDelivered = deliver(late, 20);

        DeliveryFixture.accept(deliveries, late.task(), lateDelivered.conflictToken());
        assertThat(inForce(instanceId)).as("the acceptance writes a row for a field without one")
            .isEqualTo(new InForce(20, HoldingFixture.actOf(late.task(), "accept")));
        DeliveryFixture.accept(deliveries, early.task(), earlyDelivered.conflictToken());

        assertThat(inForce(instanceId))
            .as("the value delivered first and accepted last is the one in force")
            .isEqualTo(new InForce(10, HoldingFixture.actOf(early.task(), "accept")));
        assertThat(projection(instanceId)).as("the fold of the trail finds no difference")
            .isEqualTo(fold(instanceId));
    }

    // -----------------------------------------------------------------------

    /** The value of {@code amount} in force and the act that accepted it. */
    record InForce(int amount, @Nullable Long acceptedBy) {
    }

    private DeliveryFixture.Held held(DeliveryFixture.Planted planted, InstanceAddress instance) {
        return DeliveryFixture.held(holdings, tasks, planted, instance, List.of(), null);
    }

    private TaskView deliver(DeliveryFixture.Held held, int amount) {
        return DeliveryFixture.deliver(deliveries, held, held.token(),
            new DeliveryService.Returned("t", null, null, null, DeliveryFixture.none(),
                values(AMOUNT, amount), null));
    }

    /** The value of {@code amount} in force for the instance, as the projection holds it. */
    private static @Nullable InForce inForce(long instanceId) {
        List<Map<String, Object>> rows = InstanceWire.rows("SELECT v.number_value, "
            + "v.accepted_by_act_id FROM dispatch.instance_field_value v "
            + "JOIN dispatch.control_field f ON f.id = v.control_field_id "
            + "WHERE v.instance_id = ? AND f.name = ?", instanceId, AMOUNT);
        if (rows.isEmpty()) {
            return null;
        }
        Object accepted = rows.get(0).get("accepted_by_act_id");
        return new InForce(((BigDecimal) rows.get(0).get("number_value")).intValue(),
            accepted == null ? null : ((Number) accepted).longValue());
    }

    /** The projection of the instance, per field: the value written, the act, the copy. */
    private static Map<Long, List<Object>> projection(long instanceId) {
        Map<Long, List<Object>> rows = new LinkedHashMap<>();
        for (Map<String, Object> row : InstanceWire.rows("SELECT control_field_id, "
                + "field_value_id, accepted_by_act_id, number_value FROM "
                + "dispatch.instance_field_value WHERE instance_id = ? ORDER BY control_field_id",
                instanceId)) {
            rows.put(((Number) row.get("control_field_id")).longValue(), entry(
                row.get("field_value_id"), row.get("accepted_by_act_id"),
                row.get("number_value")));
        }
        return rows;
    }

    /**
     * The projection rebuilt from the trail alone: the values the act start
     * wrote, then, in the order of the acts, the values of the delivery each
     * act accept refers to, a later one replacing an earlier one of its field.
     */
    private static Map<Long, List<Object>> fold(long instanceId) {
        Map<Long, List<Object>> folded = new java.util.TreeMap<>();
        for (Map<String, Object> value : InstanceWire.rows("SELECT v.control_field_id, v.id, "
                + "v.number_value FROM dispatch.field_value v JOIN dispatch.act a "
                + "ON a.id = v.act_id WHERE a.instance_id = ? AND a.kind = 'start'",
                instanceId)) {
            folded.put(((Number) value.get("control_field_id")).longValue(),
                entry(value.get("id"), null, value.get("number_value")));
        }
        List<Map<String, Object>> acceptances = new ArrayList<>(InstanceWire.rows("SELECT id, "
            + "refers_to_act_id FROM dispatch.act WHERE instance_id = ? AND kind = 'accept' "
            + "ORDER BY sequence", instanceId));
        for (Map<String, Object> accept : acceptances) {
            for (Map<String, Object> value : InstanceWire.rows("SELECT control_field_id, id, "
                    + "number_value FROM dispatch.field_value WHERE act_id = ?",
                    accept.get("refers_to_act_id"))) {
                folded.put(((Number) value.get("control_field_id")).longValue(),
                    entry(value.get("id"), accept.get("id"), value.get("number_value")));
            }
        }
        return new LinkedHashMap<>(folded);
    }

    private static List<Object> entry(Object fieldValue, @Nullable Object acceptedBy,
                                      Object number) {
        List<Object> entry = new ArrayList<>();
        entry.add(((Number) fieldValue).longValue());
        entry.add(acceptedBy == null ? null : ((Number) acceptedBy).longValue());
        entry.add(((BigDecimal) number).stripTrailingZeros());
        return entry;
    }
}
