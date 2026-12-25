/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.platform.PlatformFixture;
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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The projection of the lists in force, {@code instance_field_member}, is the
 * trace folded (REA-0026 D4, D22; DEC-0056/C10): rebuilt from the lists the
 * acts of each instance wrote, it equals what the service projected, row for
 * row.
 *
 * <p>The rebuild is written here in SQL and shares no code with the service:
 * the list in force of a field of an instance is, of the list the act {@code
 * start} wrote, the lists of the acts an act {@code accept} refers to and the
 * lists the acts {@code added_call} wrote, the one put in force last: the
 * start and an {@code added_call} by their own sequence, a delivery by the
 * sequence of its acceptance; a list of a delivery no acceptance refers to
 * is never in force. Its members are its elements, each at its place, with
 * its type, its value, the list, the selector and the number of the instance
 * and the name of the field.
 *
 * <p>The scenario: an instance whose start writes lists, and whose deliveries
 * are accepted, delivered and left unjudged, and accepted with an empty list;
 * one whose start writes lists alone; and one that never had a list. The same
 * for lists of the time types datetime, time and duration on a selector of
 * their own (REA-0026 S9, D31), and for lists an act {@code added_call} writes
 * whole and appends to between acceptances.
 *
 * <p>RED STATE, planted on every build: a member changed in the store, as the
 * container's superuser, makes the rebuild differ from the projection, a
 * text and a time of a list a start put in force alike, and a duration of a
 * list an {@code added_call} put in force; it is put back afterwards.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class MemberProjectionIT {

    private static final String TEXTS = "many_text";
    private static final String NUMBERS = "many_number";
    private static final String CHOICES = "many_choice";
    private static final String REFS = "many_ref";
    private static final String MANY_DATETIME = "many_datetime";
    private static final String MANY_TIME = "many_time";
    private static final String MANY_DURATION = "many_duration";

    @Inject TestIdentityAssociation identity;
    @Inject AddedCallValues port;

    @BeforeEach
    void stage() {
        ReadWire.stage();
        InstanceWire.as(identity, InstanceWire.CONSOLE);
    }

    @Test
    void the_projection_rebuilt_from_the_lists_of_the_trace_equals_the_projection() {
        ListWire.Planted planted = ListWire.plant("member-rebuild");
        String selector = planted.selector();
        String worked = ListWire.started(selector, Map.of(TEXTS, List.of("a", "b", "a"),
            CHOICES, List.of("high", "low"), REFS, List.of("document://acme/1")));
        ListWire.accepted(identity, selector, worked, Map.of(TEXTS, List.of("c")));
        ListWire.delivered(identity, selector, worked, Map.of(TEXTS, List.of("d"),
            NUMBERS, List.of(1)));
        ListWire.accepted(identity, selector, worked, Map.of(NUMBERS, List.of(2, 3.50),
            REFS, List.of()));
        String started = ListWire.started(selector, Map.of(TEXTS, List.of("e"),
            "many_boolean", List.of(true, true, false), "many_date", List.of("2026-12-12"),
            "many_secret_ref", List.of("vault:x")));
        String bare = ListWire.started(selector, Map.of());

        for (String instance : List.of(worked, started, bare)) {
            long id = InstanceWire.instanceId(instance);
            assertThat(rebuilt(id)).as("the trace of %s folded finds no difference", instance)
                .isEqualTo(projected(id));
        }
        long id = InstanceWire.instanceId(worked);
        assertThat(projected(id)).as("the lists in force of the worked instance: the text of "
                + "the first acceptance, the choices of the start, the numbers of the second "
                + "acceptance, and no ref after the empty list")
            .extracting(row -> row.split(" / ")[0])
            .containsExactly("many_number 0 number 2", "many_number 1 number 3.5",
                "many_text 0 text c", "many_choice 0 choice " + choice(planted, "high"),
                "many_choice 1 choice " + choice(planted, "low"));
        assertThat(projected(InstanceWire.instanceId(bare))).as("no list, no member").isEmpty();
    }

    @Test
    void a_member_changed_in_the_store_makes_the_rebuild_differ() {
        String selector = ListWire.plant("member-rebuild-red").selector();
        String instance = ListWire.started(selector, Map.of(TEXTS, List.of("a", "b")));
        long id = InstanceWire.instanceId(instance);
        assertThat(rebuilt(id)).isEqualTo(projected(id));
        String change = "UPDATE dispatch.instance_field_member SET text_value = '%s' "
            + "WHERE instance_id = " + id + " AND ordinal = 1";
        PlatformFixture.run(change.formatted("zz-planted"));
        try {
            assertThat(rebuilt(id))
                .as("RED STATE, planted: a member the trace does not hold is a difference")
                .isNotEqualTo(projected(id));
        } finally {
            PlatformFixture.run(change.formatted("b"));
        }
        assertThat(rebuilt(id)).as("and put back, none").isEqualTo(projected(id));
    }

    /**
     * The rebuild holds for the lists of the time types as well (REA-0026
     * S9, D31): the members of a list of datetimes, of times and of
     * durations, put in force by a start and replaced by acceptances, a
     * delivery left unjudged and an empty list among them, equal the trace
     * folded, each value in the column of its type.
     *
     * <p>RED STATE, on the base of this change: a list of a time type left no
     * member, so the projection was empty where the rebuild was not.
     */
    @Test
    void the_projection_of_the_lists_of_the_time_types_equals_the_trace_folded() {
        String selector = withTimeTypes(ListWire.plant("member-rebuild-time"));
        String worked = ListWire.started(selector, Map.of(
            MANY_DATETIME, List.of("2026-12-20T10:18:00+01:00", "0001-01-01T00:00:00Z"),
            MANY_TIME, List.of("12:00:00", "23:59:59.999"),
            MANY_DURATION, List.of("PT90M")));
        ListWire.accepted(identity, selector, worked, Map.of(MANY_TIME, List.of("08:00:00")));
        ListWire.delivered(identity, selector, worked, Map.of(MANY_DURATION, List.of("PT1S")));
        ListWire.accepted(identity, selector, worked, Map.of(MANY_DATETIME, List.of(),
            MANY_DURATION, List.of("P106751991167DT7H12M55.807S", "PT0S")));
        String started = ListWire.started(selector, Map.of(
            MANY_DATETIME, List.of("9999-12-31T23:59:59.999Z", "2026-12-20t09:18:00.5z")));

        for (String instance : List.of(worked, started)) {
            long id = InstanceWire.instanceId(instance);
            assertThat(rebuilt(id)).as("RED STATE: the trace of %s folded finds no difference",
                instance).isEqualTo(projected(id));
        }
        assertThat(projected(InstanceWire.instanceId(worked))).as("the lists in force of the "
                + "worked instance: the times of the first acceptance, the durations of the "
                + "second, no datetime after the empty list")
            .extracting(row -> row.split(" / ")[0])
            .containsExactly("many_time 0 time 08:00:00.000",
                "many_duration 0 duration 9223372036854775807", "many_duration 1 duration 0");
        assertThat(projected(InstanceWire.instanceId(started)))
            .extracting(row -> row.split(" / ")[0])
            .containsExactly("many_datetime 0 datetime 9999-12-31T23:59:59.999Z",
                "many_datetime 1 datetime 2026-12-20T09:18:00.500Z");
    }

    /**
     * The red probe of the rebuild, for a time type: a time of a member
     * changed in the store by a millisecond is a difference.
     */
    @Test
    void a_member_of_a_time_type_changed_in_the_store_makes_the_rebuild_differ() {
        String selector = withTimeTypes(ListWire.plant("member-rebuild-time-red"));
        String instance = ListWire.started(selector, Map.of(MANY_TIME,
            List.of("12:00:00", "13:00:00")));
        long id = InstanceWire.instanceId(instance);
        assertThat(rebuilt(id)).isEqualTo(projected(id));
        String change = "UPDATE dispatch.instance_field_member SET time_value = TIME '%s' "
            + "WHERE instance_id = " + id + " AND ordinal = 1";
        PlatformFixture.run(change.formatted("13:00:00.001"));
        try {
            assertThat(rebuilt(id))
                .as("RED STATE, planted: a time the trace does not hold is a difference")
                .isNotEqualTo(projected(id));
        } finally {
            PlatformFixture.run(change.formatted("13:00:00"));
        }
        assertThat(rebuilt(id)).as("and put back, none").isEqualTo(projected(id));
    }

    /**
     * The rebuild holds for the lists an act {@code added_call} puts in force
     * (REA-0026 D4, D22; REA-0029 D12 (3)): after a start and an accepted
     * delivery, a call written whole puts a list of datetimes and a list of
     * numbers in force, a second call appends to the list of texts and to the
     * list of durations, and a further accepted delivery replaces the
     * datetimes again; for each field the list of the latest of the three
     * ways is in force, and the trace folded equals the projection.
     *
     * <p>RED STATE, before the rebuild took the lists of {@code added_call}:
     * it gave the texts of the first acceptance, the numbers of the start and
     * the durations of the start, where the projection holds those of the
     * calls. And planted on every build: a duration of the list the appending
     * call put in force, changed in the store, is a difference.
     */
    @Test
    void the_projection_rebuilt_follows_the_lists_an_added_call_puts_in_force() {
        String selector = withTimeTypes(ListWire.plant("member-rebuild-added"));
        String worked = ListWire.started(selector, Map.of(TEXTS, List.of("a", "b"),
            NUMBERS, List.of(1), MANY_DATETIME, List.of("2026-12-20T10:18:00+01:00"),
            MANY_DURATION, List.of("PT1S")));
        ListWire.accepted(identity, selector, worked, Map.of(TEXTS, List.of("c"),
            MANY_DATETIME, List.of("0001-01-01T00:00:00Z")));
        InstanceAddress address = new InstanceAddress(InstanceWire.SLUG, selector,
            Long.parseLong(worked.substring(worked.lastIndexOf('/') + 1)));
        AddedCallFixture.write(port, address,
            AddedCallFixture.whole(MANY_DATETIME, List.of("2026-12-24T12:00:00Z",
                "2026-12-24T13:00:00+01:00")),
            AddedCallFixture.whole(NUMBERS, List.of(7)));
        AddedCallFixture.write(port, address,
            AddedCallFixture.append(TEXTS, List.of("d")),
            AddedCallFixture.append(MANY_DURATION, List.of("PT90M")));
        ListWire.accepted(identity, selector, worked, Map.of(MANY_DATETIME,
            List.of("9999-12-31T23:59:59.999Z")));

        long id = InstanceWire.instanceId(worked);
        assertThat(projected(id)).as("the numbers of the call written whole, the texts and the "
                + "durations of the appending call, the datetime of the last acceptance")
            .extracting(row -> row.split(" / ")[0])
            .containsExactly("many_number 0 number 7", "many_text 0 text c",
                "many_text 1 text d", "many_datetime 0 datetime 9999-12-31T23:59:59.999Z",
                "many_duration 0 duration 1000", "many_duration 1 duration 5400000");
        assertThat(rebuilt(id)).as("RED STATE: the trace folded finds no difference")
            .isEqualTo(projected(id));

        String change = "UPDATE dispatch.instance_field_member m SET duration_value = %d "
            + "FROM dispatch.control_field f WHERE f.id = m.control_field_id "
            + "AND f.name = '" + MANY_DURATION + "' AND m.instance_id = " + id
            + " AND m.ordinal = 1";
        PlatformFixture.run(change.formatted(5400001L));
        try {
            assertThat(rebuilt(id))
                .as("RED STATE, planted: a duration the call did not write is a difference")
                .isNotEqualTo(projected(id));
        } finally {
            PlatformFixture.run(change.formatted(5400000L));
        }
        assertThat(rebuilt(id)).as("and put back, none").isEqualTo(projected(id));
    }

    // -----------------------------------------------------------------------

    /**
     * The members the service projected for the instance, each as {@link
     * #line} writes it, by field and place.
     */
    private static List<String> projected(long instanceId) {
        List<String> rows = new ArrayList<>();
        for (Map<String, Object> row : InstanceWire.rows("SELECT m.control_field_id, m.ordinal, "
                + "m.value_type, " + VALUE + " AS value, m.field_list_id, m.selector_id, "
                + "m.instance_number, m.field_name FROM dispatch.instance_field_member m "
                + "WHERE m.instance_id = ? ORDER BY m.control_field_id, m.ordinal",
                instanceId)) {
            rows.add(line(row));
        }
        return rows;
    }

    /**
     * The members rebuilt from the trace alone: for each field, of the lists
     * the start wrote, the lists of the acts an acceptance refers to and the
     * lists the acts {@code added_call} wrote, the one put in force last, by
     * the sequence of the act that put it in force (the start and an {@code
     * added_call} their own, a delivery that of its acceptance); its
     * elements, with the copies.
     */
    private static List<String> rebuilt(long instanceId) {
        Map<Long, Long> inForce = new TreeMap<>();
        Map<Long, Integer> putAt = new TreeMap<>();
        for (Map<String, Object> list : InstanceWire.rows("SELECT l.id, l.control_field_id, "
                + "coalesce(acc.sequence, w.sequence) AS put_at FROM dispatch.field_list l "
                + "JOIN dispatch.act w ON w.id = l.act_id "
                + "LEFT JOIN dispatch.act acc ON acc.instance_id = w.instance_id "
                + "AND acc.kind = 'accept' AND acc.refers_to_act_id = w.id "
                + "WHERE w.instance_id = ? "
                + "AND (w.kind IN ('start', 'added_call') OR acc.id IS NOT NULL)",
                instanceId)) {
            long field = ((Number) list.get("control_field_id")).longValue();
            int at = ((Number) list.get("put_at")).intValue();
            if (!putAt.containsKey(field) || at > putAt.get(field)) {
                putAt.put(field, at);
                inForce.put(field, ((Number) list.get("id")).longValue());
            }
        }
        List<String> rows = new ArrayList<>();
        for (long list : inForce.values()) {
            for (Map<String, Object> row : InstanceWire.rows("SELECT m.control_field_id, "
                    + "m.ordinal, m.value_type, " + VALUE + " AS value, m.field_list_id, "
                    + "i.selector_id, i.number AS instance_number, f.name AS field_name "
                    + "FROM dispatch.field_list_element m "
                    + "JOIN dispatch.field_list l ON l.id = m.field_list_id "
                    + "JOIN dispatch.act a ON a.id = l.act_id "
                    + "JOIN dispatch.instance i ON i.id = a.instance_id "
                    + "JOIN dispatch.control_field f ON f.id = m.control_field_id "
                    + "WHERE m.field_list_id = ? ORDER BY m.ordinal", list)) {
                rows.add(line(row));
            }
        }
        return rows;
    }

    /**
     * The one value column of a member or an element, as text: a number
     * without trailing zeros, a datetime in UTC and a time with three digits
     * of the fraction, a duration as its whole milliseconds.
     */
    private static final String VALUE = "coalesce(m.boolean_value::text, "
        + "trim_scale(m.number_value)::text, m.date_value::text, m.text_value, "
        + "m.choice_value_id::text, to_char(m.datetime_value AT TIME ZONE 'UTC', "
        + "'YYYY-MM-DD\"T\"HH24:MI:SS.MS\"Z\"'), to_char(m.time_value, 'HH24:MI:SS.MS'), "
        + "m.duration_value::text)";

    /**
     * A member as {@code name ordinal type value / list selector number
     * field}: the name of the field, its place, its type and its value, and
     * after the stroke the list, the copies of the instance and the field.
     */
    private static String line(Map<String, Object> row) {
        return row.get("field_name") + " " + row.get("ordinal") + " " + row.get("value_type")
            + " " + row.get("value") + " / " + row.get("field_list_id") + " "
            + row.get("selector_id") + " " + row.get("instance_number") + " "
            + row.get("control_field_id");
    }

    /**
     * Declares in the planted version a field marked many of each time type,
     * {@code many_datetime}, {@code many_time} and {@code many_duration}, in
     * this order, each optional in its start contract and in the result
     * contract of its activity {@code review}; answers the selector.
     */
    private static String withTimeTypes(ListWire.Planted planted) {
        DefinitionFixture plant = new DefinitionFixture(InstanceWire.TENANT, InstanceWire.SCOPE);
        long review = InstanceWire.single("SELECT id FROM dispatch.activity "
            + "WHERE definition_version_id = ? AND name = 'review'", planted.version());
        for (String type : List.of("datetime", "time", "duration")) {
            long field = plant.field(planted.version(), "many_" + type, type, null, true);
            plant.startField(planted.version(), field, false);
            plant.resultField(planted.version(), review, field, false);
        }
        return planted.selector();
    }

    private static long choice(ListWire.Planted planted, String value) {
        return InstanceWire.single("SELECT v.id FROM dispatch.enumeration_value v "
            + "JOIN dispatch.enumeration e ON e.id = v.enumeration_id "
            + "WHERE e.definition_version_id = ? AND v.value = ?", planted.version(), value);
    }
}
