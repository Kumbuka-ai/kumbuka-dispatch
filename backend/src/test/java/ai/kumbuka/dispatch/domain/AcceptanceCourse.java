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
import ai.kumbuka.dispatch.surface.SurfaceFixture;
import ai.kumbuka.dispatch.surface.TaskWire;
import io.quarkus.test.security.TestIdentityAssociation;
import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * The course the tests of the part asked at {@code accept} share (REA-0029
 * D11), on the assistant surface: an instance of a selector planted by {@link
 * ReadWire#plant}, started with {@code amount} at {@link #STARTED}; a task of
 * the activity {@code review}, whose result contract names {@code amount},
 * sent, claimed and delivered with {@code amount} at {@link #DELIVERED}; and
 * that delivery accepted. What the course leaves behind is read as a caller
 * reads it, and the store by SQL as it holds the rows.
 *
 * <p>Every expectation stays with the test that uses this.
 */
final class AcceptanceCourse {

    /** The value of {@code amount} the start puts in force. */
    static final int STARTED = 1;

    /** The value of {@code amount} the delivery carries. */
    static final int DELIVERED = 7;

    static final String AMOUNT = "amount";

    private static final String PREFIX = "dispatch_";
    private static final String VALUES = "values";
    private static final String RECEIPT = "receipt";

    private AcceptanceCourse() {
    }

    /** The instance and the task of a course, by their addresses. */
    record Accepted(String instance, String task) {
    }

    /** Runs the course under a selector of the prefix given; answers where it ran. */
    static Accepted run(TestIdentityAssociation identity, String prefix) {
        String selector = ReadWire.plant(prefix);
        SurfaceFixture.asConsole(identity);
        String instance = address(ReadWire.started(selector,
            Map.of("title", "an instance", VALUES, Map.of(AMOUNT, STARTED))));
        String task = address(ReadWire.sent(selector, instance, Map.of("title", "a task")));

        SurfaceFixture.asExecutor(identity);
        Map<String, Object> claimed = InstanceWire.answer(InstanceWire.mcp(PREFIX + "claim",
            Map.of(InstanceWire.ADDRESS, task)));
        Map<String, Object> delivered = ReadWire.on(PREFIX + "deliver", claimed,
            Map.of(RECEIPT, claimed.get(RECEIPT), InstanceWire.FIELDS,
                Map.of("text", "the answer", VALUES, Map.of(AMOUNT, DELIVERED))));

        SurfaceFixture.asConsole(identity);
        ReadWire.on(PREFIX + "accept", delivered, Map.of());
        return new Accepted(instance, task);
    }

    /** The {@code fields} {@code read} answers for an object. */
    static Map<String, Object> read(String address) {
        return ReadWire.fields(ReadWire.head(address));
    }

    /**
     * The entry of {@code amount} among the values in force {@code read}
     * answers for the instance, as the wire carries it; absent where it
     * answers none.
     */
    @SuppressWarnings("unchecked")
    static @Nullable Map<String, Object> amountInForce(String instance) {
        List<Map<String, Object>> values = (List<Map<String, Object>>) read(instance).get(VALUES);
        return values.stream().filter(entry -> AMOUNT.equals(entry.get("field")))
            .findFirst().orElse(null);
    }

    /** The kinds of the acts {@code read_trace} answers for the instance, in their order. */
    @SuppressWarnings("unchecked")
    static List<String> traced(String instance) {
        List<Map<String, Object>> objects = (List<Map<String, Object>>) InstanceWire.answer(
            InstanceWire.mcp(ReadWire.READ_TRACE, Map.of(InstanceWire.ADDRESS, instance)))
            .get("objects");
        return objects.stream().map(act -> String.valueOf(act.get("kind"))).toList();
    }

    /** The surrogate of the act {@code accept} of the task, read by SQL. */
    static long acceptOf(String task) {
        return InstanceWire.single("SELECT id FROM dispatch.act WHERE task_id = ? "
            + "AND kind = 'accept'", TaskWire.taskId(task));
    }

    /**
     * The value of {@code amount} the store holds in force for the instance
     * and the act that accepted it, by SQL: the projection, never the mapping
     * under test.
     */
    static List<Object> projected(String instance) {
        List<Map<String, Object>> rows = InstanceWire.rows("SELECT v.number_value, "
            + "v.accepted_by_act_id FROM dispatch.instance_field_value v "
            + "JOIN dispatch.control_field f ON f.id = v.control_field_id "
            + "WHERE v.instance_id = ? AND f.name = 'amount'", InstanceWire.instanceId(instance));
        if (rows.size() != 1) {
            return List.of(rows.size() + " rows");
        }
        Object acceptedBy = rows.get(0).get("accepted_by_act_id");
        return Arrays.asList(decimal(rows.get(0).get("number_value")),
            acceptedBy == null ? null : ((Number) acceptedBy).longValue());
    }

    /** How many values in force of the instance an act {@code accept} put there, by SQL. */
    static long acceptedInForce(String instance) {
        return InstanceWire.single("SELECT count(*) FROM dispatch.instance_field_value "
            + "WHERE instance_id = ? AND accepted_by_act_id IS NOT NULL",
            InstanceWire.instanceId(instance));
    }

    /** A number as a plain decimal, whatever the wire or the driver made of it. */
    static @Nullable String decimal(@Nullable Object number) {
        return number == null ? null
            : new BigDecimal(number.toString()).stripTrailingZeros().toPlainString();
    }

    private static String address(Map<String, Object> answer) {
        return String.valueOf(answer.get(InstanceWire.ADDRESS));
    }
}
