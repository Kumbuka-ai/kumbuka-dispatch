/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.repository.DefinitionRepository;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

/**
 * The check and the wire form of the time types {@code datetime}, {@code
 * time} and {@code duration} (DEC-0060/C5, C7, C13; REA-0026 D28, D29), on a
 * version built of mocked rows: each value taken is answered in the form of
 * DEC-0060/C13 by the one writer of the read, and each value outside the
 * form or the bounds is refused as a value not of its field's type, naming the
 * field by its path and never the value. Every expectation is a literal of
 * this class, written from the order and from DEC-0060.
 *
 * <p>The version planted here declares, in its start contract, the optional
 * single fields {@code at}, {@code opens} and {@code effort} and the optional
 * lists {@code ats}, {@code opening} and {@code efforts}, of the three types in
 * that order.
 */
class TimeTypesModuleTest {

    /** The type check of the community build, which these probes hold (REA-0026 D26). */
    private static final ControlFieldTypeCheck TYPE_CHECK = new CommunityControlFieldTypeCheck();

    private static final String AT = "at";
    private static final String OPENS = "opens";
    private static final String EFFORT = "effort";
    private static final String ATS = "ats";
    private static final String OPENING = "opening";
    private static final String EFFORTS = "efforts";

    // -----------------------------------------------------------------------
    // Taken and answered (DEC-0060/C13 Confirmation, C7)
    // -----------------------------------------------------------------------

    @Test
    void a_datetime_is_taken_in_any_offset_and_answered_in_utc_with_three_digits() {
        Map<String, String> answered = new LinkedHashMap<>();
        answered.put("2026-12-20T10:18:00+01:00", "2026-12-20T09:18:00.000Z");
        answered.put("2026-12-20t10:18:00z", "2026-12-20T10:18:00.000Z");
        answered.put("2026-12-20T09:18:00.5Z", "2026-12-20T09:18:00.500Z");
        answered.put("2026-12-20T09:18:00-00:30", "2026-12-20T09:48:00.000Z");
        answered.put("0001-01-01T00:00:00Z", "0001-01-01T00:00:00.000Z");
        answered.put("9999-12-31T23:59:59.999Z", "9999-12-31T23:59:59.999Z");
        answered.put("0000-12-31T23:30:00-01:00", "0001-01-01T00:30:00.000Z");
        answered.put("0001-01-01T00:30:00+00:30", "0001-01-01T00:00:00.000Z");
        answered.put("9999-12-31T22:59:59.999-01:00", "9999-12-31T23:59:59.999Z");
        answered.forEach((sent, wire) -> assertThat(single(AT, sent))
            .as("RED STATE, observed: %s is taken and answered", sent).isEqualTo(wire));
    }

    @Test
    void a_time_is_taken_without_an_offset_and_answered_with_three_digits() {
        Map<String, String> answered = new LinkedHashMap<>();
        answered.put("12:00:00", "12:00:00.000");
        answered.put("12:00:00.5", "12:00:00.500");
        answered.put("00:00:00", "00:00:00.000");
        answered.put("23:59:59.999", "23:59:59.999");
        answered.forEach((sent, wire) -> assertThat(single(OPENS, sent))
            .as("RED STATE, observed: %s is taken and answered", sent).isEqualTo(wire));
    }

    @Test
    void a_duration_is_taken_in_any_form_of_c13_and_answered_in_its_normal_form() {
        Map<String, String> answered = new LinkedHashMap<>();
        answered.put("PT90M", "PT1H30M");
        answered.put("PT1H30M", "PT1H30M");
        answered.put("PT0.500S", "PT0.5S");
        answered.put("PT0S", "PT0S");
        answered.put("P0D", "PT0S");
        answered.put("P1DT0.5S", "P1DT0.5S");
        answered.put("PT86400S", "P1D");
        answered.put("PT0090M", "PT1H30M");
        answered.put("P1DT25H", "P2DT1H");
        answered.put("PT0.001S", "PT0.001S");
        answered.put("PT9223372036854775.807S", "P106751991167DT7H12M55.807S");
        answered.put("P106751991167DT7H12M55.807S", "P106751991167DT7H12M55.807S");
        answered.forEach((sent, wire) -> assertThat(single(EFFORT, sent))
            .as("RED STATE, observed: %s is taken and answered", sent).isEqualTo(wire));
    }

    @Test
    void a_list_of_each_time_type_is_taken_in_its_order_with_a_value_twice() {
        Map<String, Object> given = new LinkedHashMap<>();
        given.put(ATS, List.of("2026-01-01T00:00:00Z", "2025-12-31T23:59:59.999-01:00",
            "2026-01-01T00:00:00Z"));
        given.put(OPENING, List.of("08:00:00", "08:00:00", "07:30:00.25"));
        given.put(EFFORTS, List.of("PT1S", "PT0.001S", "PT1S"));
        Map<String, List<Object>> answered = answered(given);
        assertThat(answered.get(ATS)).as("RED STATE, observed: a datetime list, a value twice")
            .containsExactly("2026-01-01T00:00:00.000Z", "2026-01-01T00:59:59.999Z",
                "2026-01-01T00:00:00.000Z");
        assertThat(answered.get(OPENING)).as("a time list, a value twice")
            .containsExactly("08:00:00.000", "08:00:00.000", "07:30:00.250");
        assertThat(answered.get(EFFORTS)).as("a duration list, a value twice")
            .containsExactly("PT1S", "PT0.001S", "PT1S");
    }

    // -----------------------------------------------------------------------
    // Refused (DEC-0060/C5, C7, C13; REA-0026 D21, D24, D28)
    // -----------------------------------------------------------------------

    @Test
    void a_datetime_outside_the_form_or_the_bounds_is_refused_by_its_path() {
        for (Object refused : List.of("2026-12-20T10:18:60Z", "2026-12-20T10:18:00.1234Z",
                "9999-12-31T23:30:00-01:00", "0001-01-01T00:30:00+01:00", "2026-12-20T10:18:00",
                "2026-02-30T00:00:00Z", "2026-13-01T00:00:00Z", "2026-12-20T24:00:00Z",
                "2026-12-20T10:60:00Z", "2026-12-20T10:18:00+24:00", "2026-12-20T10:18:00+01:60",
                "2026-12-20 10:18:00Z", "2026-12-20T10:18Z", "+2026-12-20T10:18:00Z",
                "2026-12-20T10:18:00.Z", "2026-12-20T10:18:00+0100", "٢026-12-20T10:18:00Z",
                "2026-12-20T10:18:00Z ", 1_766_222_280_000L, List.of())) {
            assertRefused(AT, refused);
        }
        assertThat(single(AT, "2026-12-20T10:18:59Z"))
            .as("RED STATE, observed: the same field takes a second of 59")
            .isEqualTo("2026-12-20T10:18:59.000Z");
    }

    @Test
    void a_time_outside_the_form_or_the_bounds_is_refused_by_its_path() {
        for (Object refused : List.of("12:00:00.1234", "12:00:00+01:00", "12:00:00Z", "24:00:00",
                "12:60:00", "12:00:60", "12:00", "1:00:00", "12:00:00.", "T12:00:00",
                new BigDecimal("43200000"))) {
            assertRefused(OPENS, refused);
        }
        assertThat(single(OPENS, "23:59:59"))
            .as("RED STATE, observed: the same field takes 23:59:59").isEqualTo("23:59:59.000");
    }

    @Test
    void a_duration_outside_the_form_or_the_bounds_is_refused_by_its_path() {
        for (Object refused : List.of("PT0.1234S", "-PT1S", "+PT1S", "PT1.5M", "P1W", "P1M",
                "P1Y", "P", "PT", "P1DT", "P1H", "P1M1S", "P1S", "PT1D", "P1DT1D", "pt1s", "Pt1S", "PT1s", "PT9223372036854775.808S",
                "P106751991167301D", "PT0,5S", "PT1S1M", "PT1M1H", "P1D1D", "PT.5S", "PT1.S",
                "P1.5D", "PT1.5H", "P-1D", "PT1S ", "PT" + "9".repeat(400) + "S", 5_400_000,
                5_400_000L, true)) {
            assertRefused(EFFORT, refused);
        }
        assertThat(single(EFFORT, "PT1S")).as("RED STATE, observed: the same field takes PT1S")
            .isEqualTo("PT1S");
    }

    @Test
    void an_element_of_a_list_outside_the_form_refuses_the_whole_start() {
        assertRefused(ATS, List.of("2026-01-01T00:00:00Z", "2026-12-20T10:18:60Z"));
        assertRefused(OPENING, List.of("08:00:00", "24:00:00"));
        assertRefused(EFFORTS, List.of("PT1S", "-PT1S"));
        assertRefused(EFFORTS, "PT1S");
        assertThat(answered(Map.of(EFFORTS, List.of("PT1S", "PT2S"))).get(EFFORTS))
            .as("RED STATE, observed: the same list without the element is taken")
            .containsExactly("PT1S", "PT2S");
    }

    @Test
    void the_values_of_a_call_a_part_added_are_checked_and_answered_as_those_of_a_start() {
        DefinitionRepository.Declared declared = version();
        Map<String, Object> given = new LinkedHashMap<>();
        given.put(AT, "2026-12-20T10:18:00+01:00");
        given.put(EFFORTS, List.of("PT90M", "PT0.500S"));
        Map<String, List<Object>> answered = new LinkedHashMap<>();
        for (CheckedField checked : ContractCheck.instanceValues(TYPE_CHECK, java.util.UUID
                .fromString("00000000-0000-0000-0000-000000000010"), declared, given)) {
            List<Object> values = new ArrayList<>();
            checked.values().forEach(value -> values.add(ReadService.rendered(value, declared)));
            answered.put(checked.field().name(), values);
        }
        assertThat(answered)
            .as("RED STATE, observed: the values an added_call writes are typed and answered "
                + "as those of a start")
            .containsEntry(AT, List.of("2026-12-20T09:18:00.000Z"))
            .containsEntry(EFFORTS, List.of("PT1H30M", "PT0.5S"));
        assertThatThrownBy(() -> ContractCheck.instanceValues(TYPE_CHECK, java.util.UUID
                .fromString("00000000-0000-0000-0000-000000000010"), declared,
                Map.of(OPENS, "24:00:00")))
            .as("and refused by the path of the field as those of a start are")
            .isInstanceOfSatisfying(DispatchException.class, refused -> {
                assertThat(refused.reason())
                    .isEqualTo(DispatchException.Reason.CONTRACT_FIELD_MISTYPED);
                assertThat(refused.offenders()).containsExactly("fields.values." + OPENS);
            });
    }

    // -----------------------------------------------------------------------

    /** The one value of a single field taken by a start, as the read answers it. */
    private static Object single(String field, Object sent) {
        List<Object> answered = answered(Map.of(field, sent)).get(field);
        assertThat(answered).as("one value of %s", field).hasSize(1);
        return answered.get(0);
    }

    /** The values a start takes, by field name, each as the read answers its typed values. */
    private static Map<String, List<Object>> answered(Map<String, Object> given) {
        DefinitionRepository.Declared declared = version();
        Map<String, List<Object>> answered = new LinkedHashMap<>();
        for (CheckedField checked : ContractCheck.startValues(TYPE_CHECK, declared, given)) {
            List<Object> values = new ArrayList<>();
            checked.values().forEach(value -> values.add(ReadService.rendered(value, declared)));
            answered.put(checked.field().name(), values);
        }
        return answered;
    }

    /**
     * A start with the value given for the field refused as mistyped by its
     * path, without the value: a value of four characters or more is looked
     * for, a shorter one stands in any text by chance.
     */
    private static void assertRefused(String field, Object sent) {
        assertThatThrownBy(() -> ContractCheck.startValues(TYPE_CHECK, version(),
                Map.of(field, sent)))
            .as("%s = %s", field, sent)
            .isInstanceOfSatisfying(DispatchException.class, refused -> {
                assertThat(refused.reason()).as("refused as mistyped: %s", sent)
                    .isEqualTo(DispatchException.Reason.CONTRACT_FIELD_MISTYPED);
                assertThat(refused.offenders()).as("naming the field by its path: %s", sent)
                    .containsExactly("fields.values." + field);
                if (String.valueOf(sent).length() >= 4) {
                    assertThat(String.valueOf(refused.getMessage()) + refused.offenders())
                        .as("and never the value sent").doesNotContain(String.valueOf(sent));
                }
            });
    }

    /** The planted version: its fields in the order of its start contract. */
    private static DefinitionRepository.Declared version() {
        List<ControlField> fields = List.of(field(1, AT, "datetime", false),
            field(2, OPENS, "time", false), field(3, EFFORT, "duration", false),
            field(4, ATS, "datetime", true), field(5, OPENING, "time", true),
            field(6, EFFORTS, "duration", true));
        List<ContractField> contract = List.of(start(1), start(2), start(3), start(4), start(5),
            start(6));
        return new DefinitionRepository.Declared(Mockito.mock(DefinitionVersion.class),
            List.of(), List.of(), List.of(), List.of(), fields, contract);
    }

    private static ControlField field(long id, String name, String type, boolean many) {
        ControlField field = Mockito.mock(ControlField.class);
        when(field.id()).thenReturn(id);
        when(field.name()).thenReturn(name);
        when(field.type()).thenReturn(type);
        when(field.many()).thenReturn(many);
        when(field.enumerationId()).thenReturn(Optional.empty());
        return field;
    }

    private static ContractField start(long field) {
        ContractField row = Mockito.mock(ContractField.class);
        when(row.activityId()).thenReturn(Optional.empty());
        when(row.controlFieldId()).thenReturn(field);
        when(row.required()).thenReturn(false);
        return row;
    }
}
