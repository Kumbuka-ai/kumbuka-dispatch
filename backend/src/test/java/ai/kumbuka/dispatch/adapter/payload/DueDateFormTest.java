/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.adapter.payload;

import ai.kumbuka.dispatch.domain.TaskService;
import ai.kumbuka.dispatch.surface.Surface;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The form of the due date of a task where it is taken (REA-0010 D47): a
 * calendar day {@code YYYY-MM-DD} under {@code fields} of {@code create} and
 * of {@code update}, and {@code fields.due_date} among the paths {@code clear}
 * takes. JSON {@code null} is a member not sent (C7.4). Every expectation is
 * written here from the order: the one written form, a day the calendar has,
 * from the year 1 to the year 9999.
 *
 * <p>The refusals of the form speak through the message bundles of the
 * running service and are held with their paths, and without the value sent,
 * by {@code TaskDueDateIT}; here the decision of the form itself.
 */
class DueDateFormTest {

    private static final String DUE_DATE = "due_date";
    private static final String FIELDS = "fields";
    private static final String TITLE = "title";

    @Test
    void a_calendar_day_is_taken_in_its_one_written_form_from_the_year_one_to_9999() {
        assertThat(FieldsForm.day("2031-03-04")).contains(LocalDate.of(2031, 3, 4));
        assertThat(FieldsForm.day("2028-02-29")).as("a leap day").contains(
            LocalDate.of(2028, 2, 29));
        assertThat(FieldsForm.day("0001-01-01")).contains(LocalDate.of(1, 1, 1));
        assertThat(FieldsForm.day("9999-12-31")).contains(LocalDate.of(9999, 12, 31));
        for (String other : List.of("2026-02-30", "2027-02-29", "2026-13-01", "heute", "",
                "2026-2-3", "20260203", "2026-02-03T00:00:00Z", " 2026-02-03", "0000-01-01",
                "+10000-01-01", "-0001-01-01", "2026/02/03", "２０２６-02-03")) {
            assertThat(FieldsForm.day(other)).as("[%s] is no calendar day", other).isEmpty();
        }
    }

    @Test
    void create_reads_the_due_date_and_a_create_without_one_carries_none() {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put(TITLE, "a task");
        fields.put(DUE_DATE, "2031-03-04");
        CallForm.Create dated = CallForm.create(Surface.MCP, Map.of("scope", "probe",
            "selector", "sprint", FIELDS, fields));
        assertThat(dated.create().dueDate()).isEqualTo(LocalDate.of(2031, 3, 4));

        fields.put(DUE_DATE, null);
        CallForm.Create undated = CallForm.create(Surface.MCP, Map.of("scope", "probe",
            "selector", "sprint", FIELDS, fields));
        assertThat(undated.create().dueDate()).as("RED STATE, observed: null is a member not "
            + "sent, so the day above is the one the call named").isNull();
    }

    @Test
    void update_reads_a_new_due_date_and_clear_takes_its_path() {
        CallForm.Update changed = CallForm.update(Surface.MCP, Map.of(
            "address", "dispatch://probe/sprint/7.2", FIELDS, Map.of(DUE_DATE, "2031-03-05")));
        assertThat(changed.update().dueDate()).isEqualTo(LocalDate.of(2031, 3, 5));
        assertThat(changed.update().clear()).isEmpty();

        CallForm.Update cleared = CallForm.update(Surface.MCP, Map.of(
            "address", "dispatch://probe/sprint/7.2", "clear", List.of("fields.due_date")));
        assertThat(cleared.update().dueDate()).isNull();
        assertThat(cleared.update().clear()).containsExactly(TaskService.Clearable.DUE_DATE);
    }
}
