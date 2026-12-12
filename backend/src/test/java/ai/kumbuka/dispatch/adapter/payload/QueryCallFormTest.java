/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.adapter.payload;

import ai.kumbuka.dispatch.domain.DispatchException;
import ai.kumbuka.dispatch.domain.InstanceAddress;
import ai.kumbuka.dispatch.domain.Listing;
import ai.kumbuka.dispatch.domain.PageRequest;
import ai.kumbuka.dispatch.domain.SortKey;
import ai.kumbuka.dispatch.domain.TaskAddress;
import ai.kumbuka.dispatch.surface.Surface;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The form of {@code query} where it is taken (D40, D41, D42; ADR-0049): the
 * defaults of a call that names nothing -- tasks, 50 to a page, sorted by id,
 * ascending; the filters of a listing of tasks, comma-separated values each an
 * alternative; the filters of a listing of instances, control field values by
 * name with a {@code null} as a value not sent (C7.4); and a sort of instances
 * by a control field. Every expectation is written here from D40 to D42 and
 * ADR-0049.
 *
 * <p>The refusals of a form -- a value at its position, a filter of the other
 * object, a reference without its kind, a value under {@code fields} that is
 * no scalar, a sort by a field of tasks, a page size outside its bounds --
 * speak through the message bundles of the running service and are held with
 * their paths, and without the value sent, by the listing refusal ITs; here
 * the one refusal of the form that is the kernel's own, a cursor this service
 * did not hand out.
 */
class QueryCallFormTest {

    private static final String SCOPE = "probe";
    private static final String SELECTOR = "sprint";

    private static Map<String, Object> call(Object... pairs) {
        Map<String, Object> given = new LinkedHashMap<>();
        given.put("scope", SCOPE);
        given.put("selector", SELECTOR);
        for (int i = 0; i < pairs.length; i += 2) {
            given.put((String) pairs[i], pairs[i + 1]);
        }
        return given;
    }

    @Test
    void a_call_that_names_nothing_lists_tasks_fifty_to_a_page_by_id_ascending() {
        QueryCallForm.Query read = QueryCallForm.query(Surface.MCP, call("state", null,
            "after", null));

        assertThat(read.scope()).isEqualTo(SCOPE);
        assertThat(read.selector()).isEqualTo(SELECTOR);
        assertThat(read.query().object()).isEqualTo(Listing.Listed.TASK);
        assertThat(read.query().tasks()).as("null is a filter not sent")
            .isEqualTo(Listing.TaskFilter.none());
        assertThat(read.query().instances()).isEqualTo(Listing.InstanceFilter.none());
        assertThat(read.query().page()).isEqualTo(new PageRequest(50, SortKey.ID,
            SortKey.Direction.ASC, Optional.empty()));
        assertThat(read.query().sortField()).isNull();
    }

    @Test
    void the_filters_of_tasks_take_comma_separated_alternatives_in_their_forms() {
        QueryCallForm.Query read = QueryCallForm.query(Surface.REST, call(
            "state", "open, on_hold", "apparatus", "dev-*,ops.review", "bracket", "7,12",
            "address", "dispatch://probe/sprint/7.2,dispatch://probe/sprint/12.1",
            "tag", "team:alpha", "activity", "review", "verdict", "green",
            "outcome", "done", "page_size", 200L, "sort", "created_at",
            "direction", "desc"));

        Listing.TaskFilter tasks = read.query().tasks();
        assertThat(tasks.states()).containsExactly("open", "on_hold");
        assertThat(tasks.apparatus()).containsExactly("dev-*", "ops.review");
        assertThat(tasks.brackets()).containsExactly(7L, 12L);
        assertThat(tasks.addresses()).containsExactly(
            new TaskAddress(new InstanceAddress(SCOPE, SELECTOR, 7), 2),
            new TaskAddress(new InstanceAddress(SCOPE, SELECTOR, 12), 1));
        assertThat(tasks.tag()).isEqualTo("team:alpha");
        assertThat(tasks.activity()).isEqualTo("review");
        assertThat(tasks.verdict()).isEqualTo("green");
        assertThat(tasks.outcome()).isEqualTo("done");
        assertThat(read.query().page()).isEqualTo(new PageRequest(200, SortKey.CREATED_AT,
            SortKey.Direction.DESC, Optional.empty()));
    }

    @Test
    void due_until_reads_a_calendar_day_and_overdue_its_one_value_true() {
        QueryCallForm.Query read = QueryCallForm.query(Surface.REST, call(
            "due_until", "2031-03-04", "overdue", "true"));

        Listing.TaskFilter tasks = read.query().tasks();
        assertThat(tasks.dueUntil()).isEqualTo(LocalDate.of(2031, 3, 4));
        assertThat(tasks.overdue()).isTrue();
        assertThat(QueryCallForm.query(Surface.MCP, call("due_until", null, "overdue", null))
                .query().tasks())
            .as("RED STATE, observed: null is a filter not sent, so the filter above stands by "
                + "the two values").isEqualTo(Listing.TaskFilter.none());
    }

    @Test
    void a_bracket_a_query_string_carries_as_a_whole_number_is_one_bracket() {
        assertThat(QueryCallForm.query(Surface.REST, call("bracket", 7L)).query().tasks()
            .brackets()).containsExactly(7L);
        assertThat(QueryCallForm.query(Surface.MCP, call("page_size", 1)).query().page()
            .pageSize()).as("the smallest page").isEqualTo(1);
    }

    @Test
    void the_filters_of_instances_take_control_field_values_by_name_and_a_field_sort() {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("estimate", 3L);
        fields.put("label", "urgent");
        fields.put("done", Boolean.TRUE);
        fields.put("unsent", null);
        QueryCallForm.Query read = QueryCallForm.query(Surface.MCP, call("object", "instance",
            "state", "running", "reference", "item-17", "reference_kind", "item",
            "fields", fields, "sort", "fields.estimate", "direction", "desc"));

        assertThat(read.query().object()).isEqualTo(Listing.Listed.INSTANCE);
        assertThat(read.query().tasks()).isEqualTo(Listing.TaskFilter.none());
        Listing.InstanceFilter instances = read.query().instances();
        assertThat(instances.state()).isEqualTo("running");
        assertThat(instances.reference()).isEqualTo("item-17");
        assertThat(instances.referenceKind()).isEqualTo("item");
        assertThat(instances.fields()).as("a null under fields is a value not sent")
            .containsExactly(Map.entry("estimate", 3L), Map.entry("label", "urgent"),
                Map.entry("done", Boolean.TRUE));
        assertThat(read.query().sortField()).isEqualTo("estimate");
        assertThat(read.query().page().sort()).isEqualTo(SortKey.FIELD);
        assertThat(read.query().page().direction()).isEqualTo(SortKey.Direction.DESC);
    }

    /**
     * The names of control fields sent with a null and with a list or an
     * object are handed on apart from the values: whether such a name is
     * declared and whether its field is marked many is the kernel's to decide,
     * which names a declared field by its path and an undeclared one nowhere
     * (C7.4, C7.8, REA-0026 D31).
     *
     * <p>RED STATE, observed 2026-12-12 against the form that refused a list
     * or an object itself: the call took the form's refusal, whose message a
     * plain unit test cannot word without the container, and threw.
     */
    @Test
    void a_null_and_a_composite_under_fields_are_handed_on_by_their_names() {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("estimate", 3L);
        fields.put("tags", List.of("a"));
        fields.put("shape", Map.of("of", "a"));
        fields.put("unsent", null);
        Listing.InstanceFilter instances = QueryCallForm.query(Surface.MCP, call("object",
            "instance", "fields", fields)).query().instances();

        assertThat(instances.fields()).containsExactly(Map.entry("estimate", 3L));
        assertThat(instances.composite()).containsExactly("tags", "shape");
        assertThat(instances.unset()).containsExactly("unsent");
    }

    @Test
    void a_listing_of_instances_without_filters_takes_its_defaults() {
        QueryCallForm.Query read = QueryCallForm.query(Surface.MCP, call("object", "instance",
            "sort", "created_at"));
        assertThat(read.query().instances()).isEqualTo(Listing.InstanceFilter.none());
        assertThat(read.query().sortField()).isNull();
        assertThat(read.query().page().sort()).isEqualTo(SortKey.CREATED_AT);
    }

    @Test
    void a_cursor_this_service_did_not_hand_out_is_refused_naming_after_and_nothing_sent() {
        String sent = "v1-sent-by-the-caller";
        assertThatThrownBy(() -> QueryCallForm.query(Surface.MCP, call("after", sent)))
            .isInstanceOfSatisfying(DispatchException.class, refused -> {
                assertThat(refused.reason()).isEqualTo(DispatchException.Reason.CURSOR_MALFORMED);
                assertThat(refused.offenders()).isEqualTo(List.of("after"));
                assertThat(refused.getMessage()).doesNotContain(sent);
            });
    }
}
