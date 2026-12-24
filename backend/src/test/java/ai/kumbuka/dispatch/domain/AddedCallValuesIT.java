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
import ai.kumbuka.dispatch.tenancy.TenantContext;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestIdentityAssociation;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static ai.kumbuka.dispatch.domain.AddedCallFixture.AMOUNT;
import static ai.kumbuka.dispatch.domain.AddedCallFixture.MANY_DATETIME;
import static ai.kumbuka.dispatch.domain.AddedCallFixture.MANY_DURATION;
import static ai.kumbuka.dispatch.domain.AddedCallFixture.MANY_TIME;
import static ai.kumbuka.dispatch.domain.AddedCallFixture.NOTE;
import static ai.kumbuka.dispatch.domain.AddedCallFixture.ONE_DATETIME;
import static ai.kumbuka.dispatch.domain.AddedCallFixture.ONE_DURATION;
import static ai.kumbuka.dispatch.domain.AddedCallFixture.ONE_TIME;
import static ai.kumbuka.dispatch.domain.AddedCallFixture.TAGS;
import static ai.kumbuka.dispatch.domain.AddedCallFixture.append;
import static ai.kumbuka.dispatch.domain.AddedCallFixture.whole;
import static ai.kumbuka.dispatch.domain.DeliveryFixture.values;
import static ai.kumbuka.dispatch.domain.HoldingFixture.COMMISSIONER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The port through which a call a part added writes values of an instance
 * (REA-0029 D12 (3), D15), with the community defaults of every replaceable
 * part: the act {@code added_call} on the instance alone, the values in force
 * after it, a list appended to under the lock of the instance, and a closed
 * instance refused; and the same for the time types {@code datetime}, {@code
 * time} and {@code duration} (REA-0026 S8, D29), single and marked many:
 * written whole and appended to, read in force in their normal form, the
 * elements and the projection {@code dispatch.instance_field_value} as the
 * runtime role reads them, a filter by membership following the list in
 * force (REA-0026 S9, D31), and a value outside the form refused by the path
 * of its field with no row written.
 *
 * <p>The port is injected and called directly, as the call that uses it will
 * call it; no call of the community build reaches it. Runs against a real
 * PostgreSQL under the service's runtime role and its forced row level
 * security. Each probe plants a selector of its own, and every expectation is
 * a literal written here.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class AddedCallValuesIT {

    @Inject AddedCallValues port;
    @Inject InstanceService instances;
    @Inject ReadService reads;
    @Inject TenantContext tenantContext;
    @Inject EntityManager em;
    @Inject TestIdentityAssociation identity;

    // =======================================================================
    // R2: a single value written whole
    // =======================================================================

    /**
     * A single value written whole stands in force in the read of the
     * instance, over the one the start wrote and where none stood, and the
     * trace shows one act {@code added_call} with the declared name of the
     * call and the permission name as text, on no task.
     */
    @Test
    void a_single_value_written_whole_is_in_force_and_the_trace_shows_the_act_added_call() {
        String selector = AddedCallFixture.plant("added-single");
        InstanceAddress instance = AddedCallFixture.started(instances, selector,
            values(AMOUNT, 3)).address();

        AddedCallValues.Written written = AddedCallFixture.write(port, instance,
            whole(NOTE, "zz-a-note"), whole(AMOUNT, 7));

        assertThat(AddedCallFixture.inForce(reads, instance))
            .as("the value written replaces the start's, and a field without one takes it")
            .containsExactly(Map.entry(AMOUNT, "7"), Map.entry(NOTE, "zz-a-note"));
        assertThat(written.act().kind()).isEqualTo("added_call");
        assertThat(written.act().taskId()).as("the act names no task").isEmpty();
        assertThat(written.values()).extracting(value -> value.field().name())
            .as("the values in force of the fields written, in the order of the declaration, "
                + "not of the entries").containsExactly(AMOUNT, NOTE);

        List<TraceEntryView> trace = reads.trace(COMMISSIONER, instance, InstanceWire.SCOPE,
            PageRequest.first()).objects();
        assertThat(trace).extracting(TraceEntryView::kind)
            .as("the start, then the act of the call").containsExactly("start", "added_call");
        TraceEntryView act = trace.get(1);
        assertThat(act.task()).as("on the instance alone").isNull();
        assertThat(act.permission()).as("the permission the part declared, as text")
            .isEqualTo("example.figures.record");
        assertThat(act.control().callName()).as("the declared name of the call")
            .isEqualTo("record_figures");
        assertThat(act.toState()).as("the instance runs on").isEqualTo("running");
        assertThat(trace.get(0).control().callName()).as("no other act names a call").isNull();
    }

    // =======================================================================
    // R3: a list appended to
    // =======================================================================

    /**
     * With [a, b] in force, an append of [c] puts [a, b, c] in force, in the
     * read and as the members of the field, and the act writes the whole new
     * list under itself.
     */
    @Test
    void an_append_puts_the_list_in_force_followed_by_the_values_given() {
        String selector = AddedCallFixture.plant("added-append");
        InstanceAddress instance = AddedCallFixture.started(instances, selector,
            values(TAGS, List.of("a", "b"))).address();

        AddedCallValues.Written written = AddedCallFixture.write(port, instance,
            append(TAGS, List.of("c")));

        assertThat(AddedCallFixture.inForce(reads, instance))
            .as("the list in force, the elements in force first and the one given after them")
            .containsExactly(Map.entry(TAGS, "[a, b, c]"));
        assertThat(AddedCallFixture.members(instance, TAGS)).as("and as the members of the field")
            .containsExactly("a", "b", "c");
        assertThat(AddedCallFixture.listUnder(written.act().id(), TAGS))
            .as("under the act stands the whole new list").containsExactly("a", "b", "c");
        assertThat(written.values()).singleElement()
            .extracting(value -> value.values().stream().map(TypedValue::textValue).toList())
            .as("and the port answers the whole new list in force")
            .isEqualTo(List.of("a", "b", "c"));
    }

    /** An append to a list field without a list in force takes the values given as its list. */
    @Test
    void an_append_without_a_list_in_force_puts_the_values_given_in_force() {
        String selector = AddedCallFixture.plant("added-append-first");
        InstanceAddress instance = AddedCallFixture.started(instances, selector, Map.of())
            .address();

        AddedCallFixture.write(port, instance, append(TAGS, List.of("c")));

        assertThat(AddedCallFixture.inForce(reads, instance)).containsExactly(
            Map.entry(TAGS, "[c]"));
        assertThat(AddedCallFixture.members(instance, TAGS)).containsExactly("c");
    }

    // =======================================================================
    // R4: a list written whole
    // =======================================================================

    /** A list written whole replaces the list in force, in the read and as members. */
    @Test
    void a_list_written_whole_replaces_the_list_in_force() {
        String selector = AddedCallFixture.plant("added-list-whole");
        InstanceAddress instance = AddedCallFixture.started(instances, selector,
            values(TAGS, List.of("a", "b"))).address();

        AddedCallValues.Written written = AddedCallFixture.write(port, instance,
            whole(TAGS, List.of("x")));

        assertThat(AddedCallFixture.inForce(reads, instance)).containsExactly(
            Map.entry(TAGS, "[x]"));
        assertThat(AddedCallFixture.members(instance, TAGS)).containsExactly("x");
        assertThat(AddedCallFixture.listUnder(written.act().id(), TAGS)).containsExactly("x");
    }

    // =======================================================================
    // R6: two appends at once
    // =======================================================================

    /**
     * Two appends to one list at once, each in a transaction of its own: the
     * second waits on the lock of the instance the first holds, reads the
     * list the first put in force once the first committed, and appends to
     * it. Both elements stand in force at the end.
     */
    @Test
    void two_appends_at_once_leave_both_elements_in_force() throws Exception {
        String selector = AddedCallFixture.plant("added-append-race");
        InstanceAddress instance = AddedCallFixture.started(instances, selector,
            values(TAGS, List.of("a", "b"))).address();

        Overlap overlap = new Overlap.Stage(em, tenantContext, InstanceWire.TENANT).run(
            () -> AddedCallFixture.write(port, instance, append(TAGS, List.of("c"))),
            () -> AddedCallFixture.write(port, instance, append(TAGS, List.of("d"))));

        assertThat(overlap.waited()).as("the second append waited on the first's lock").isTrue();
        assertThat(overlap.second()).as("and was written, not refused")
            .isInstanceOf(AddedCallValues.Written.class);
        assertThat(AddedCallFixture.inForce(reads, instance))
            .as("both elements in force, in the order the appends were written")
            .containsExactly(Map.entry(TAGS, "[a, b, c, d]"));
        assertThat(AddedCallFixture.members(instance, TAGS)).containsExactly("a", "b", "c", "d");
    }

    // =======================================================================
    // R7: a closed instance
    // =======================================================================

    /** A write to an instance the scope does not hold is refused as absent. */
    @Test
    void a_write_to_an_absent_instance_is_refused_as_absent() {
        String selector = AddedCallFixture.plant("added-absent");
        AddedCallFixture.started(instances, selector, Map.of());
        InstanceAddress absent = new InstanceAddress(InstanceWire.SLUG, selector, 999);

        assertThatThrownBy(() -> AddedCallFixture.write(port, absent, whole(AMOUNT, 7)))
            .isInstanceOfSatisfying(DispatchException.class, refused ->
                assertThat(refused.reason()).isEqualTo(DispatchException.Reason.NOT_FOUND));
    }

    /** A write to a closed instance is refused as every act on one is, and writes nothing. */
    @Test
    void a_write_to_a_closed_instance_is_refused_and_writes_nothing() {
        String selector = AddedCallFixture.plant("added-closed");
        InstanceView started = AddedCallFixture.started(instances, selector, values(AMOUNT, 3));
        InstanceAddress instance = started.address();
        instances.close(COMMISSIONER, instance, InstanceWire.SCOPE, Instance.Resolution.CONCLUDED,
            new InstanceService.Closing(started.conflictToken(), null, "zz-done", null, null,
                null),
            HoldingFixture.provenance(COMMISSIONER, DispatchPermission.INSTANCE_CONCLUDE));
        Map<String, Long> before = DefinitionFixture.rowCounts();

        assertThatThrownBy(() -> AddedCallFixture.write(port, instance, whole(AMOUNT, 7)))
            .isInstanceOfSatisfying(DispatchException.class, refused -> {
                assertThat(refused.reason()).isEqualTo(DispatchException.Reason.INSTANCE_CLOSED);
                assertThat(refused.standing()).as("naming the instance as it stands")
                    .hasValueSatisfying(view -> assertThat(view.address()).isEqualTo(instance));
            });
        assertThat(DefinitionFixture.rowCounts()).as("nothing written").isEqualTo(before);
        assertThat(AddedCallFixture.inForce(reads, instance)).containsExactly(
            Map.entry(AMOUNT, "3"));
    }

    // =======================================================================
    // The time types (REA-0026 S8, D28, D29)
    // =======================================================================

    /** The projection of the single time fields of an instance, as the runtime role reads it. */
    private static final String PROJECTION = "SELECT field_name || ' ' || coalesce("
        + "to_char(datetime_value AT TIME ZONE 'UTC', 'YYYY-MM-DD\"T\"HH24:MI:SS.MS\"Z\"'), "
        + "to_char(time_value, 'HH24:MI:SS.MS'), duration_value::text) "
        + "FROM dispatch.instance_field_value WHERE instance_id = ? "
        + "AND field_name IN ('one_datetime', 'one_time', 'one_duration') ORDER BY field_name";

    /**
     * The elements without a parent of the list of a field an act wrote, in
     * the order of their places, as the runtime role reads them: a datetime in
     * UTC, a time with three digits, a duration as its whole milliseconds.
     */
    private static final String ELEMENTS = "SELECT coalesce("
        + "to_char(e.datetime_value AT TIME ZONE 'UTC', 'YYYY-MM-DD\"T\"HH24:MI:SS.MS\"Z\"'), "
        + "to_char(e.time_value, 'HH24:MI:SS.MS'), e.duration_value::text) "
        + "FROM dispatch.field_list_element e "
        + "JOIN dispatch.field_list l ON l.id = e.field_list_id "
        + "JOIN dispatch.control_field f ON f.id = l.control_field_id "
        + "WHERE l.act_id = ? AND f.name = ? AND e.parent_element_id IS NULL "
        + "ORDER BY e.ordinal";

    /**
     * A single value of each time type written whole stands in force in its
     * normal form, over the one the start wrote and where none stood; the
     * projection of each single field, read under the runtime role, carries
     * the start's values before the write and the new ones after it, one row
     * each.
     */
    @Test
    void a_time_value_written_whole_is_in_force_in_normal_form_and_in_the_projection() {
        String selector = AddedCallFixture.plantTimeTypes("added-time-single");
        InstanceAddress instance = AddedCallFixture.started(instances, selector,
            values(ONE_DATETIME, "2026-01-01T00:00:00Z", ONE_DURATION, "PT1S")).address();
        long instanceId = InstanceWire.instanceId(instance.selector(), instance.number());
        assertThat(AddedCallFixture.runtimeRows(PROJECTION, instanceId))
            .as("before the write, the projection carries the values of the start")
            .containsExactly("one_datetime 2026-01-01T00:00:00.000Z", "one_duration 1000");

        AddedCallValues.Written written = AddedCallFixture.write(port, instance,
            whole(ONE_DATETIME, "2026-12-20T10:18:00+01:00"), whole(ONE_TIME, "12:00:00"),
            whole(ONE_DURATION, "PT90M"));

        assertThat(written.act().kind()).isEqualTo("added_call");
        assertThat(AddedCallFixture.inForce(reads, instance))
            .as("each value written in force, in its normal form")
            .containsOnly(Map.entry(ONE_DATETIME, "2026-12-20T09:18:00.000Z"),
                Map.entry(ONE_TIME, "12:00:00.000"), Map.entry(ONE_DURATION, "PT1H30M"));
        assertThat(AddedCallFixture.runtimeRows(PROJECTION, instanceId))
            .as("the projection carries the new values, the start's replaced, one row each")
            .containsExactly("one_datetime 2026-12-20T09:18:00.000Z", "one_duration 5400000",
                "one_time 12:00:00.000");
    }

    /**
     * A list of each time type written whole replaces the list in force, read
     * in its normal form, and under the act stand its elements alone.
     */
    @Test
    void a_list_of_each_time_type_written_whole_replaces_the_list_in_force() {
        String selector = AddedCallFixture.plantTimeTypes("added-time-list");
        InstanceAddress instance = AddedCallFixture.started(instances, selector,
            values(MANY_DATETIME, List.of("2026-01-01T00:00:00Z"),
                MANY_TIME, List.of("08:00:00"),
                MANY_DURATION, List.of("PT1S", "PT2S"))).address();

        AddedCallValues.Written written = AddedCallFixture.write(port, instance,
            whole(MANY_DATETIME, List.of("2026-12-20T10:18:00+01:00", "9999-12-31T23:59:59.999Z")),
            whole(MANY_TIME, List.of("12:00:00.5", "00:00:00")),
            whole(MANY_DURATION, List.of("PT90M", "P1DT0.5S")));

        assertThat(AddedCallFixture.inForce(reads, instance))
            .as("each list written in force, in its normal form, the start's gone")
            .containsOnly(
                Map.entry(MANY_DATETIME, "[2026-12-20T09:18:00.000Z, 9999-12-31T23:59:59.999Z]"),
                Map.entry(MANY_TIME, "[12:00:00.500, 00:00:00.000]"),
                Map.entry(MANY_DURATION, "[PT1H30M, P1DT0.5S]"));
        long act = written.act().id();
        assertThat(AddedCallFixture.runtimeRows(ELEMENTS, act, MANY_DATETIME))
            .containsExactly("2026-12-20T09:18:00.000Z", "9999-12-31T23:59:59.999Z");
        assertThat(AddedCallFixture.runtimeRows(ELEMENTS, act, MANY_TIME))
            .containsExactly("12:00:00.500", "00:00:00.000");
        assertThat(AddedCallFixture.runtimeRows(ELEMENTS, act, MANY_DURATION))
            .as("a duration as its whole milliseconds")
            .containsExactly("5400000", "86400500");
    }

    /**
     * An append to a list of each time type puts in force the list before it
     * followed by the value given, all in the normal form, and under the act
     * stands the whole new list.
     */
    @Test
    void an_append_to_a_list_of_each_time_type_puts_the_list_followed_by_the_value_in_force() {
        String selector = AddedCallFixture.plantTimeTypes("added-time-append");
        InstanceAddress instance = AddedCallFixture.started(instances, selector,
            values(MANY_DATETIME, List.of("2026-12-20T10:18:00+01:00"),
                MANY_TIME, List.of("12:00:00"),
                MANY_DURATION, List.of("PT90M"))).address();

        AddedCallValues.Written written = AddedCallFixture.write(port, instance,
            append(MANY_DATETIME, List.of("0001-01-01T00:00:00Z")),
            append(MANY_TIME, List.of("23:59:59.999")),
            append(MANY_DURATION, List.of("PT0.500S")));

        assertThat(AddedCallFixture.inForce(reads, instance))
            .as("the list in force, its elements first and the one given after them")
            .containsOnly(
                Map.entry(MANY_DATETIME, "[2026-12-20T09:18:00.000Z, 0001-01-01T00:00:00.000Z]"),
                Map.entry(MANY_TIME, "[12:00:00.000, 23:59:59.999]"),
                Map.entry(MANY_DURATION, "[PT1H30M, PT0.5S]"));
        long act = written.act().id();
        assertThat(AddedCallFixture.runtimeRows(ELEMENTS, act, MANY_DATETIME))
            .as("under the act stands the whole new list")
            .containsExactly("2026-12-20T09:18:00.000Z", "0001-01-01T00:00:00.000Z");
        assertThat(AddedCallFixture.runtimeRows(ELEMENTS, act, MANY_TIME))
            .containsExactly("12:00:00.000", "23:59:59.999");
        assertThat(AddedCallFixture.runtimeRows(ELEMENTS, act, MANY_DURATION))
            .containsExactly("5400000", "500");
    }

    /**
     * A time outside the form, {@code 24:00:00}, written whole or appended,
     * is refused as a value not of its field's type at the path of its field,
     * naming no value, and writes no row; the values in force stand as the
     * start wrote them.
     */
    @Test
    void a_time_outside_the_form_is_refused_by_the_path_of_its_field_and_writes_nothing() {
        String selector = AddedCallFixture.plantTimeTypes("added-time-refused");
        InstanceAddress instance = AddedCallFixture.started(instances, selector,
            values(ONE_TIME, "08:00:00", MANY_TIME, List.of("08:00:00"))).address();
        Map<String, Long> before = DefinitionFixture.rowCounts();

        assertThatThrownBy(() -> AddedCallFixture.write(port, instance,
                whole(ONE_TIME, "24:00:00")))
            .isInstanceOfSatisfying(DispatchException.class, refused -> {
                assertThat(refused.reason())
                    .isEqualTo(DispatchException.Reason.CONTRACT_FIELD_MISTYPED);
                assertThat(refused.offenders()).containsExactly("fields.values.one_time");
                assertThat(String.valueOf(refused.getMessage())).doesNotContain("24:00:00");
            });
        assertThatThrownBy(() -> AddedCallFixture.write(port, instance,
                append(MANY_TIME, List.of("24:00:00"))))
            .isInstanceOfSatisfying(DispatchException.class, refused -> {
                assertThat(refused.reason())
                    .isEqualTo(DispatchException.Reason.CONTRACT_FIELD_MISTYPED);
                assertThat(refused.offenders()).containsExactly("fields.values.many_time");
                assertThat(String.valueOf(refused.getMessage())).doesNotContain("24:00:00");
            });

        assertThat(DefinitionFixture.rowCounts()).as("no row written").isEqualTo(before);
        assertThat(AddedCallFixture.inForce(reads, instance))
            .containsOnly(Map.entry(ONE_TIME, "08:00:00.000"),
                Map.entry(MANY_TIME, "[08:00:00.000]"));
    }

    /**
     * A filter by membership of each time type follows the list an {@code
     * added_call} puts in force (REA-0026 D4, D31): after a list written
     * whole without the value, its instance is no longer found by it; after
     * an append of the value, in another admitted form, the other instance
     * is; and the value the whole list brings finds the instance it was
     * written to. The listing is asked over the assistant surface.
     *
     * <p>RED STATE, on the base of this change: every filter was refused as
     * by a field of a type the listing does not compare, and no list of a
     * time type left a member.
     */
    @Test
    void a_filter_by_membership_of_a_time_type_follows_the_list_an_added_call_puts_in_force() {
        ReadWire.stage();
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        String selector = AddedCallFixture.plantTimeTypes("added-time-member");
        InstanceAddress replaced = AddedCallFixture.started(instances, selector,
            values(MANY_DATETIME, List.of("2026-12-20T09:18:00Z"), MANY_TIME, List.of("12:00:00"),
                MANY_DURATION, List.of("PT90M"))).address();
        InstanceAddress appended = AddedCallFixture.started(instances, selector,
            values(MANY_DATETIME, List.of("2026-01-01T00:00:00Z"), MANY_TIME, List.of("08:00:00"),
                MANY_DURATION, List.of("PT1S"))).address();
        assertThat(List.of(replaced.number(), appended.number())).containsExactly(1L, 2L);
        Map<String, String> sought = Map.of(MANY_DATETIME, "2026-12-20T10:18:00+01:00",
            MANY_TIME, "12:00:00.000", MANY_DURATION, "PT5400S");
        Map<String, String> brought = Map.of(MANY_DATETIME, "2026-01-01T00:00:00.000Z",
            MANY_TIME, "08:00:00", MANY_DURATION, "PT1S");
        sought.forEach((field, value) -> assertThat(listed(selector, field, value))
            .as("RED STATE: after the starts, fields.%s = %s", field, value)
            .containsExactly(1L));

        AddedCallFixture.write(port, replaced,
            whole(MANY_DATETIME, List.of("2026-01-01T00:00:00Z")),
            whole(MANY_TIME, List.of("08:00:00")),
            whole(MANY_DURATION, List.of("PT1S")));
        AddedCallFixture.write(port, appended,
            append(MANY_DATETIME, List.of("2026-12-20T09:18:00.000Z")),
            append(MANY_TIME, List.of("12:00:00")),
            append(MANY_DURATION, List.of("PT1H30M")));

        sought.forEach((field, value) -> assertThat(listed(selector, field, value))
            .as("after the whole list and the append, fields.%s = %s", field, value)
            .containsExactly(2L));
        brought.forEach((field, value) -> assertThat(listed(selector, field, value))
            .as("the value the whole list brought and the append kept, fields.%s = %s", field,
                value)
            .containsExactly(1L, 2L));
    }

    /** The numbers of the instances of the selector whose list of the field holds the value. */
    @SuppressWarnings("unchecked")
    private static List<Long> listed(String selector, String field, String value) {
        Map<String, Object> query = new LinkedHashMap<>();
        query.put("scope", InstanceWire.SLUG);
        query.put("selector", selector);
        query.put("object", "instance");
        query.put(InstanceWire.FIELDS, Map.of(field, value));
        Map<String, Object> page = InstanceWire.answer(InstanceWire.mcp("dispatch_query", query));
        return ((List<Map<String, Object>>) page.get("objects")).stream()
            .map(object -> ((Number) ReadWire.fields(object).get("number")).longValue())
            .toList();
    }
}
