/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import ai.kumbuka.dispatch.platform.PlatformFixture;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestIdentityAssociation;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The values in force as {@code dispatch_read} answers them on an instance
 * (REA-0010 D18), read after each act: one entry per field in force, its
 * value in its type, the time of the act that wrote it, and the time of the
 * acceptance that put it in force -- absent for a value the start wrote. A
 * delivery that waits for its judgement or was sent back changes nothing, and
 * the delivery accepted last is the one in force, even where it was delivered
 * first.
 *
 * <p>Every expectation is written here from the order: the values are the
 * numbers and the choice this test sends, and each time is the time of the
 * act read by SQL from {@code dispatch.act} as the store holds it, never read
 * from the service under test.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class ReadValuesIT {

    private static final String CLAIM = "dispatch_claim";
    private static final String DELIVER = "dispatch_deliver";
    private static final String ACCEPT = "dispatch_accept";
    private static final String RECEIPT = "receipt";
    private static final String VALUES = "values";
    private static final String AMOUNT = "amount";
    private static final String PRIORITY = "priority";
    private static final String HIGH = "high";
    private static final String ACCEPTED_AT = "accepted_at";
    private static final String START_ACT = "start";
    private static final String DELIVER_ACT = "deliver";
    private static final String ACCEPT_ACT = "accept";
    private static final String ACTS = "SELECT kind, at, task_id FROM dispatch.act "
        + "WHERE instance_id = ? ORDER BY sequence";

    @Inject TestIdentityAssociation identity;

    @BeforeEach
    void stage() {
        PlatformFixture.grantDirectoryAccess();
    }

    @Test
    void the_value_in_force_follows_the_start_and_each_acceptance_with_its_times() {
        String selector = ReadWire.plant("read-values-three");
        String instance = started(selector, Map.of(AMOUNT, 1));
        long instanceId = InstanceWire.instanceId(instance);
        assertThat(entry(instance, AMOUNT).get("value")).as("a number as a JSON number")
            .isInstanceOf(Number.class);
        assertThat(entry(instance, AMOUNT)).as("a value the start wrote carries no accepted_at")
            .doesNotContainKey(ACCEPTED_AT);
        assertThat(inForce(instance, AMOUNT))
            .as("after the start: its value, written at the start")
            .isEqualTo(new InForce("1", time(instanceId, START_ACT, null, 0), null));

        Held first = held(selector, instance, "the first");
        accept(deliver(first, first.claimed(), 2));
        long firstId = TaskWire.taskId(first.address());
        InForce firstAccepted = new InForce("2", time(instanceId, DELIVER_ACT, firstId, 0),
            time(instanceId, ACCEPT_ACT, firstId, 0));
        assertThat(inForce(instance, AMOUNT))
            .as("after the first acceptance: the first delivery, written at its deliver and "
                + "accepted at its accept")
            .isEqualTo(firstAccepted);

        Held second = held(selector, instance, "the second");
        Map<String, Object> waiting = deliver(second, second.claimed(), 3);
        assertThat(inForce(instance, AMOUNT))
            .as("the second delivery, waiting for its judgement, changes nothing")
            .isEqualTo(firstAccepted);
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        Map<String, Object> reworked = ReadWire.on("dispatch_rework", waiting,
            Map.of(InstanceWire.FIELDS, Map.of("remark", "once more")));
        assertThat(inForce(instance, AMOUNT)).as("and sent back with rework it changes nothing")
            .isEqualTo(firstAccepted);

        accept(deliver(second, reworked, 4));
        long secondId = TaskWire.taskId(second.address());
        assertThat(inForce(instance, AMOUNT))
            .as("after the third delivery is accepted: its value, written at its own deliver "
                + "(the second of its task) and accepted at its accept")
            .isEqualTo(new InForce("4", time(instanceId, DELIVER_ACT, secondId, 1),
                time(instanceId, ACCEPT_ACT, secondId, 0)));
    }

    @Test
    void the_delivery_accepted_last_is_in_force_with_its_own_times_though_delivered_first() {
        String selector = ReadWire.plant("read-values-order");
        String instance = started(selector, Map.of(PRIORITY, HIGH));
        long instanceId = InstanceWire.instanceId(instance);
        InForce fromTheStart = new InForce(HIGH, time(instanceId, START_ACT, null, 0), null);
        assertThat(inForce(instance, PRIORITY)).as("a choice as its value, written at the start")
            .isEqualTo(fromTheStart);

        Held x = held(selector, instance, "x");
        Held y = held(selector, instance, "y");
        Map<String, Object> xDelivered = deliver(x, x.claimed(), 7);
        Map<String, Object> yDelivered = deliver(y, y.claimed(), 8);
        accept(yDelivered);
        long xId = TaskWire.taskId(x.address());
        long yId = TaskWire.taskId(y.address());
        Instant yDeliver = time(instanceId, DELIVER_ACT, yId, 0);
        Instant yAccept = time(instanceId, ACCEPT_ACT, yId, 0);
        assertThat(inForce(instance, AMOUNT)).as("y, accepted first, is in force until x is")
            .isEqualTo(new InForce("8", yDeliver, yAccept));
        assertThat(inForce(instance, PRIORITY)).as("the start's field, which y left alone")
            .isEqualTo(fromTheStart);

        accept(xDelivered);
        Instant xDeliver = time(instanceId, DELIVER_ACT, xId, 0);
        Instant xAccept = time(instanceId, ACCEPT_ACT, xId, 0);
        assertThat(inForce(instance, AMOUNT))
            .as("x, delivered first and accepted last, is in force with its own times")
            .isEqualTo(new InForce("7", xDeliver, xAccept));
        assertThat(xDeliver).as("x was written before y was delivered").isBefore(yDeliver);
        assertThat(xAccept).as("and accepted after y was accepted").isAfter(yAccept);
        assertThat(inForce(instance, PRIORITY)).as("the start's field throughout")
            .isEqualTo(fromTheStart);
        assertThat(entry(instance, PRIORITY)).as("with no accepted_at")
            .doesNotContainKey(ACCEPTED_AT);
    }

    // -----------------------------------------------------------------------

    /**
     * A value in force as the wire carries it: a number by its decimal value,
     * so that 2 and 2.0 are the same value, a choice by its value.
     */
    record InForce(Object value, Instant writtenAt, @Nullable Instant acceptedAt) {

        static InForce of(Map<String, Object> entry) {
            Object value = entry.get("value");
            if (value instanceof Number number) {
                value = new BigDecimal(number.toString()).stripTrailingZeros().toPlainString();
            }
            Object accepted = entry.get(ACCEPTED_AT);
            return new InForce(value, Instant.parse(String.valueOf(entry.get("written_at"))),
                accepted == null ? null : Instant.parse(String.valueOf(accepted)));
        }
    }

    /** A task sent by the console and claimed by the executor. */
    record Held(String address, String receipt, Map<String, Object> claimed) {
    }

    /** An instance of the selector started by the console with the values given; its address. */
    private String started(String selector, Map<String, Object> values) {
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        return String.valueOf(ReadWire.started(selector, Map.of("title", "an instance", VALUES,
            values)).get(InstanceWire.ADDRESS));
    }

    private Held held(String selector, String instance, String title) {
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        String task = String.valueOf(ReadWire.sent(selector, instance, Map.of("title", title))
            .get(InstanceWire.ADDRESS));
        InstanceWire.as(identity, InstanceWire.EXECUTOR);
        Map<String, Object> claimed = InstanceWire.answer(InstanceWire.mcp(CLAIM,
            Map.of(InstanceWire.ADDRESS, task)));
        return new Held(task, String.valueOf(claimed.get(RECEIPT)), claimed);
    }

    /** The holder's delivery of the amount given, under the token of the latest answer. */
    private Map<String, Object> deliver(Held held, Map<String, Object> latest, int amount) {
        InstanceWire.as(identity, InstanceWire.EXECUTOR);
        return ReadWire.on(DELIVER, latest, Map.of(RECEIPT, held.receipt(), InstanceWire.FIELDS,
            Map.of("text", "the answer", VALUES, Map.of(AMOUNT, amount))));
    }

    private void accept(Map<String, Object> delivered) {
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        ReadWire.on(ACCEPT, delivered, Map.of());
    }

    /** The entry of a field among the values in force {@code dispatch_read} answers. */
    @SuppressWarnings("unchecked")
    private static Map<String, Object> entry(String instance, String field) {
        List<Map<String, Object>> values = (List<Map<String, Object>>) ReadWire.fields(
            ReadWire.head(instance)).get(VALUES);
        return values.stream().filter(value -> field.equals(value.get("field"))).findFirst()
            .orElseThrow(() -> new AssertionError("no value in force of " + field + ": " + values));
    }

    private static InForce inForce(String instance, String field) {
        return InForce.of(entry(instance, field));
    }

    /**
     * The time of the n-th act of a kind on the task given, or on the
     * instance itself where none is given, as the store holds it.
     */
    private static Instant time(long instance, String kind, @Nullable Long task, int nth) {
        List<Instant> times = new ArrayList<>();
        for (Map<String, Object> act : InstanceWire.rows(ACTS, instance)) {
            Object on = act.get("task_id");
            Long onTask = on == null ? null : ((Number) on).longValue();
            if (kind.equals(act.get("kind")) && Objects.equals(task, onTask)) {
                times.add(((Timestamp) act.get("at")).toInstant());
            }
        }
        return times.get(nth);
    }
}
