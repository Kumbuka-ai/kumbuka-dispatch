/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.tenancy;

import ai.kumbuka.dispatch.surface.InstanceWire;
import ai.kumbuka.dispatch.surface.ReadWire;
import ai.kumbuka.dispatch.surface.SurfaceFixture;
import ai.kumbuka.dispatch.surface.TaskWire;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestIdentityAssociation;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The columns of V7 as the service writes them itself, in the transaction
 * that writes the row (REA-0010 D41, D42): an instance and a task at their
 * insert, with the time of the call that creates them and the copies of the
 * selector and the number; a value in force at the start, with its copies,
 * the name of its field and the place of a choice. The rows are read by SQL
 * as the store holds them, never through the mapping under test.
 *
 * <p>Every expectation is written here from the order: the selector and the
 * number of the instance the call names, the names {@code amount} and {@code
 * priority} the planted version declares, and {@code high} as the second
 * value of its enumeration. The red state of each column -- empty where the
 * service did not write it -- is the state the fill of V7 starts from, held by
 * {@code StoreLineV7IT} and {@code TaskStoreShapeIT}.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class StoreLineV7WrittenIT {

    @Inject TestIdentityAssociation identity;

    private String selector;

    @BeforeEach
    void stage() {
        ReadWire.stage();
        SurfaceFixture.asConsole(identity);
        selector = ReadWire.plant("v7");
    }

    @Test
    void a_start_writes_the_time_of_the_instance_and_the_copies_of_its_values() {
        Instant before = Instant.now();
        String instance = String.valueOf(ReadWire.started(selector, Map.of("title", "written",
            "values", Map.of("amount", 5, "priority", "high"))).get(InstanceWire.ADDRESS));
        Instant after = Instant.now();
        long id = InstanceWire.instanceId(instance);
        long selectorId = selectorId();

        assertThat(created("SELECT created_at FROM dispatch.instance WHERE id = ?", id))
            .as("the time of the call that started it").isBetween(before.minus(SKEW),
                after.plus(SKEW));
        List<Map<String, Object>> values = InstanceWire.rows("SELECT field_name, selector_id, "
            + "instance_number, choice_ordinal FROM dispatch.instance_field_value "
            + "WHERE instance_id = ? ORDER BY field_name", id);
        assertThat(values).extracting(row -> row.get("field_name"), row -> row.get("selector_id"),
                row -> row.get("instance_number"), row -> row.get("choice_ordinal"))
            .as("each value in force with the copies of its instance and its field's name, a "
                + "choice with the place of its value")
            .containsExactly(
                org.assertj.core.groups.Tuple.tuple("amount", selectorId,
                    InstanceWire.number(instance), null),
                org.assertj.core.groups.Tuple.tuple("priority", selectorId,
                    InstanceWire.number(instance), 2));
    }

    @Test
    void a_create_writes_the_time_and_the_copies_of_the_task_which_a_send_keeps() {
        String instance = String.valueOf(ReadWire.started(selector, Map.of("title", "written"))
            .get(InstanceWire.ADDRESS));
        Instant before = Instant.now();
        Map<String, Object> draft = ReadWire.drafted(selector, instance,
            Map.of("title", "a task"));
        Instant after = Instant.now();
        String address = String.valueOf(draft.get(InstanceWire.ADDRESS));
        long task = TaskWire.taskId(address);

        Instant drafted = created("SELECT created_at FROM dispatch.task WHERE id = ?", task);
        assertThat(drafted).as("the time of the call that created the draft")
            .isBetween(before.minus(SKEW), after.plus(SKEW));
        assertThat(InstanceWire.rows("SELECT selector_id, instance_number FROM dispatch.task "
                + "WHERE id = ?", task))
            .containsExactly(Map.of("selector_id", selectorId(),
                "instance_number", InstanceWire.number(instance)));

        InstanceWire.answer(InstanceWire.mcp(TaskWire.SEND, TaskWire.on(draft, Map.of())));
        assertThat(created("SELECT created_at FROM dispatch.task WHERE id = ?", task))
            .as("the send keeps the time of creation").isEqualTo(drafted);
    }

    /** The tolerance between the clock of the test and the clock of the service. */
    private static final Duration SKEW = Duration.ofSeconds(5);

    private long selectorId() {
        return InstanceWire.single("SELECT id FROM dispatch.selector WHERE name = ?", selector);
    }

    private static Instant created(String sql, long id) {
        Object value = InstanceWire.rows(sql, id).get(0).get("created_at");
        assertThat(value).as("the service wrote the time of creation").isNotNull();
        return value instanceof OffsetDateTime time ? time.toInstant()
            : ((java.sql.Timestamp) value).toInstant();
    }
}
