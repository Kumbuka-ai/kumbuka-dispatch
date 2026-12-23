/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.repository.InstanceRepository;
import ai.kumbuka.dispatch.repository.TagRepository;
import ai.kumbuka.dispatch.repository.TaskRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The decisions of {@code query} on their own, against mocked repositories
 * (D40, D41, D42; ADR-0049): which stored states a state filter reads, how a
 * pattern of a role becomes a {@code LIKE}, how a page of tasks reads on in
 * the store until the derivation has admitted a full page and one more, how a
 * tag or an activity the scope does not declare lists nothing, which control
 * fields a listing of instances narrows and sorts by and what it refuses, and
 * how a page sorted by a control field follows the instances with a value by
 * those without one. The integration tests hold the same against the store.
 *
 * <p>Every expectation is written here from the order: the states a reader is
 * told, the escape {@code !}, the codes {@code FILTER_FIELD_UNKNOWN}, {@code
 * FILTER_VALUE_REFUSED} and {@code SORT_UNDECLARED} with the paths they name,
 * and the cursor of a field sort in its own version.
 */
class QueryServiceModuleTest {

    private static final UUID SCOPE = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    private static final Instant NOW = Instant.parse("2026-12-02T10:00:00Z");
    private static final Actor CAROL = new Actor("carol", DispatchPermission.INSTANCE_READ);
    private static final long SELECTOR = 5L;
    /** The field a number declares and the column its values are compared in. */
    private static final InstanceRepository.SortedBy ESTIMATE =
        new InstanceRepository.SortedBy("estimate", Set.of(41L), "value.numberValue");

    private TaskRepository tasks;
    private InstanceRepository instances;
    private TagRepository tags;
    private ReadService reads;
    private InstanceService instanceService;
    private QueryService service;
    private Instance instance;
    private final Map<Integer, String> stateOfSub = new HashMap<>();

    @BeforeEach
    void wire() {
        tasks = Mockito.mock(TaskRepository.class);
        instances = Mockito.mock(InstanceRepository.class);
        tags = Mockito.mock(TagRepository.class);
        reads = Mockito.mock(ReadService.class);
        instanceService = Mockito.mock(InstanceService.class);
        service = new QueryService(tasks, instances, tags, reads, instanceService,
            Clock.fixed(NOW, ZoneOffset.UTC));
        Selector selector = Mockito.mock(Selector.class);
        when(selector.id()).thenReturn(SELECTOR);
        when(instances.selector(SCOPE, "sprint")).thenReturn(Optional.of(selector));
        instance = Instance.started(SCOPE, SELECTOR, 4L, 21L, "a title", NOW.minusSeconds(600));
        instance.id = 77L;
        when(reads.entry(eq(CAROL), eq(SCOPE), any(), any(), eq(NOW))).thenAnswer(call -> {
            TaskAddress address = call.getArgument(2);
            Task task = call.getArgument(3);
            return new TaskView(task.id(), address, stateOfSub.get(task.sub()), null, "token",
                List.of());
        });
        when(tags.tokens(eq(SCOPE), any())).thenReturn(Map.of());
        when(instanceService.standing(eq(CAROL), any(), any())).thenAnswer(call -> {
            InstanceAddress address = call.getArgument(1);
            Instance listed = call.getArgument(2);
            return new InstanceView(listed.id, address, 1, listed.title().orElse(null),
                "running", null, "token", List.of());
        });
    }

    // -----------------------------------------------------------------------
    // Tasks
    // -----------------------------------------------------------------------

    @Test
    void a_state_reads_the_stored_states_the_derivation_tells_as_it() {
        assertThat(QueryService.storedStates(List.of("open")))
            .as("a task stored active whose hold lapsed is told open")
            .containsExactly("open", "active");
        assertThat(QueryService.storedStates(List.of("on_hold", "closed")))
            .as("and one parked after its lapses is told on_hold")
            .containsExactly("on_hold", "active", "closed");
        assertThat(QueryService.storedStates(List.of("delivered", "draft")))
            .containsExactly("delivered", "draft");
        assertThat(QueryService.storedStates(List.of())).as("no state is every state").isEmpty();
    }

    @Test
    void a_pattern_of_a_role_takes_the_star_for_any_run_and_escapes_the_rest() {
        assertThat(QueryService.like("dev-*")).isEqualTo("dev-%");
        assertThat(QueryService.like("ops_review")).as("the underscore stands for itself")
            .isEqualTo("ops!_review");
        assertThat(QueryService.like("a%b!*")).isEqualTo("a!%b!!%");
    }

    @Test
    void a_page_of_tasks_reads_on_in_the_store_until_the_derivation_admits_a_full_page() {
        stateOfSub.putAll(Map.of(1, "closed", 2, "open", 3, "closed", 4, "open", 5, "open",
            6, "closed"));
        List<Task> first = List.of(task(1, 301L), task(2, 302L), task(3, 303L));
        List<Task> second = List.of(task(4, 304L), task(5, 305L), task(6, 306L));
        when(tasks.listed(eq(SCOPE), any(), any(), any())).thenReturn(first, second);

        Page<Listing.Entry> page = service.query(CAROL, "probe", SCOPE, "sprint",
            taskQuery(new Listing.TaskFilter(List.of("open"), List.of(), List.of(), List.of(),
                null, null, null, null, null, false)));

        assertThat(page.objects()).extracting(entry -> entry.task().id())
            .as("the open tasks, two to a page, from both chunks the store read")
            .containsExactly(302L, 304L);
        ArgumentCaptor<PageCursor.Position> after = ArgumentCaptor.forClass(
            PageCursor.Position.class);
        ArgumentCaptor<TaskRepository.Narrowing> narrowing = ArgumentCaptor.forClass(
            TaskRepository.Narrowing.class);
        verify(tasks, times(2)).listed(eq(SCOPE), narrowing.capture(), any(), after.capture());
        assertThat(after.getAllValues()).as("the second read starts after the last row read")
            .containsExactly(null, new PageCursor.Position(4, 3, NOW.minusSeconds(300)));
        assertThat(narrowing.getValue().storedStates()).containsExactly("open", "active");
        assertThat(page.nextCursor()).as("an admitted task follows the page").isPresent();
        assertThat(PageCursor.decode(page.nextCursor().orElseThrow()).position())
            .as("the next page starts after the last task shown")
            .isEqualTo(new PageCursor.Position(4, 4, NOW.minusSeconds(300)));
    }

    @Test
    void a_page_of_tasks_ends_where_the_store_has_no_row_more() {
        stateOfSub.putAll(Map.of(1, "open", 2, "closed"));
        when(tasks.listed(eq(SCOPE), any(), any(), any()))
            .thenReturn(List.of(task(1, 301L), task(2, 302L)));

        Page<Listing.Entry> page = service.query(CAROL, "probe", SCOPE, "sprint",
            taskQuery(new Listing.TaskFilter(List.of("open"), List.of(), List.of(), List.of(),
                null, null, null, null, null, false)));

        assertThat(page.objects()).extracting(entry -> entry.task().id()).containsExactly(301L);
        assertThat(page.nextCursor()).isEmpty();
        verify(tasks, times(1)).listed(eq(SCOPE), any(), any(), any());
    }

    @Test
    void the_tags_of_a_page_are_read_at_once_and_shown_with_their_task() {
        stateOfSub.put(1, "open");
        when(tasks.listed(eq(SCOPE), any(), any(), any())).thenReturn(List.of(task(1, 301L)));
        when(tags.tokens(eq(SCOPE), eq(List.of(301L))))
            .thenReturn(Map.of(301L, List.of("alpha", "beta")));

        Page<Listing.Entry> page = service.query(CAROL, "probe", SCOPE, "sprint",
            taskQuery(Listing.TaskFilter.none()));

        assertThat(page.objects()).singleElement().satisfies(entry -> {
            assertThat(entry.tags()).containsExactly("alpha", "beta");
            assertThat(entry.fields()).containsEntry("tags", List.of("alpha", "beta"));
        });
    }

    @Test
    void due_until_and_overdue_narrow_in_the_store_overdue_by_the_current_day_in_utc() {
        stateOfSub.put(1, "open");
        Task due = task(1, 301L);
        due.due(LocalDate.of(2026, 12, 1));
        when(tasks.listed(eq(SCOPE), any(), any(), any())).thenReturn(List.of(due));

        Page<Listing.Entry> page = service.query(CAROL, "probe", SCOPE, "sprint",
            taskQuery(new Listing.TaskFilter(List.of(), List.of(), List.of(), List.of(), null,
                null, null, null, LocalDate.of(2026, 12, 31), true)));
        service.query(CAROL, "probe", SCOPE, "sprint", taskQuery(Listing.TaskFilter.none()));

        ArgumentCaptor<TaskRepository.Narrowing> narrowing = ArgumentCaptor.forClass(
            TaskRepository.Narrowing.class);
        verify(tasks, times(2)).listed(eq(SCOPE), narrowing.capture(), any(), any());
        TaskRepository.Narrowing dated = narrowing.getAllValues().get(0);
        assertThat(dated.dueUntil()).as("the day given, included in the store's comparison")
            .isEqualTo(LocalDate.of(2026, 12, 31));
        assertThat(dated.dueBefore()).as("the day of %s in UTC, by the service's clock", NOW)
            .isEqualTo(LocalDate.of(2026, 12, 2));
        TaskRepository.Narrowing plain = narrowing.getAllValues().get(1);
        assertThat(Arrays.asList(plain.dueUntil(), plain.dueBefore()))
            .as("RED STATE, observed: a listing without the two filters narrows by neither")
            .containsOnlyNulls();
        assertThat(page.objects()).singleElement().satisfies(entry -> {
            assertThat(entry.dueDate()).isEqualTo(LocalDate.of(2026, 12, 1));
            assertThat(entry.fields()).containsEntry("due_date", "2026-12-01");
        });
    }

    @Test
    void the_filter_of_a_cursor_carries_the_two_filters_of_the_due_date() {
        Listing.TaskFilter none = Listing.TaskFilter.none();
        Listing.TaskFilter until = new Listing.TaskFilter(List.of(), List.of(), List.of(),
            List.of(), null, null, null, null, LocalDate.of(2026, 12, 31), false);
        Listing.TaskFilter overdue = new Listing.TaskFilter(List.of(), List.of(), List.of(),
            List.of(), null, null, null, null, null, true);
        assertThat(List.of(none.canonical(), until.canonical(), overdue.canonical()))
            .as("a cursor of one listing is foreign to the others").doesNotHaveDuplicates();
        assertThat(QueryService.TASK_FILTERS).contains("due_until", "overdue");
    }

    @Test
    void a_tag_or_an_activity_the_scope_does_not_declare_lists_no_task() {
        when(tags.find(SCOPE, "unknown")).thenReturn(Optional.empty());
        when(tasks.activitiesNamed(SCOPE, SELECTOR, "unknown")).thenReturn(List.of());

        Page<Listing.Entry> byTag = service.query(CAROL, "probe", SCOPE, "sprint",
            taskQuery(new Listing.TaskFilter(List.of(), List.of(), List.of(), List.of(),
                "unknown", null, null, null, null, false)));
        Page<Listing.Entry> byActivity = service.query(CAROL, "probe", SCOPE, "sprint",
            taskQuery(new Listing.TaskFilter(List.of(), List.of(), List.of(), List.of(),
                null, "unknown", null, null, null, false)));

        assertThat(byTag.objects()).isEmpty();
        assertThat(byTag.nextCursor()).isEmpty();
        assertThat(byActivity.objects()).isEmpty();
        verify(tasks, never()).listed(any(), any(), any(), any());
    }

    @Test
    void a_selector_the_scope_does_not_declare_is_not_found() {
        when(instances.selector(SCOPE, "absent")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.query(CAROL, "probe", SCOPE, "absent",
                taskQuery(Listing.TaskFilter.none())))
            .isInstanceOfSatisfying(DispatchException.class, refused ->
                assertThat(refused.reason()).isEqualTo(DispatchException.Reason.NOT_FOUND));
    }

    // -----------------------------------------------------------------------
    // Instances
    // -----------------------------------------------------------------------

    @Test
    void a_field_no_version_declares_is_refused_naming_the_declared_ones_and_not_the_sent() {
        declare(field(1L, "estimate", "number"), field(2L, "due", "date"));

        assertThatThrownBy(() -> service.query(CAROL, "probe", SCOPE, "sprint",
                instanceQuery(Map.of("owner", "x"), null)))
            .isInstanceOfSatisfying(DispatchException.class, refused -> {
                assertThat(refused.reason())
                    .isEqualTo(DispatchException.Reason.FILTER_FIELD_UNKNOWN);
                assertThat(refused.offenders()).containsExactly("fields.estimate",
                    "fields.due");
                assertThat(refused.getMessage()).doesNotContain("owner");
            });
    }

    @Test
    void a_value_outside_the_type_of_its_field_is_refused_naming_the_field_and_not_the_value() {
        declare(field(3L, "estimate", "number"));

        assertThatThrownBy(() -> service.query(CAROL, "probe", SCOPE, "sprint",
                instanceQuery(Map.of("estimate", "abc"), null)))
            .isInstanceOfSatisfying(DispatchException.class, refused -> {
                assertThat(refused.reason())
                    .isEqualTo(DispatchException.Reason.FILTER_VALUE_REFUSED);
                assertThat(refused.offenders()).containsExactly("fields.estimate");
                assertThat(refused.getMessage()).doesNotContain("abc");
            });
    }

    @Test
    void a_name_declared_with_two_types_compares_a_value_in_each_type_it_fits() {
        declare(field(4L, "size", "number"), field(5L, "size", "text"),
            field(6L, "done", "boolean"));
        when(instances.listed(eq(SCOPE), any(), any(), any())).thenReturn(List.of());

        service.query(CAROL, "probe", SCOPE, "sprint", instanceQuery(Map.of("size", "3"), null));
        service.query(CAROL, "probe", SCOPE, "sprint", instanceQuery(Map.of("size", "abc",
            "done", "true"), null));

        ArgumentCaptor<InstanceRepository.Narrowing> narrowing = ArgumentCaptor.forClass(
            InstanceRepository.Narrowing.class);
        verify(instances, times(2)).listed(eq(SCOPE), narrowing.capture(), any(), any());
        assertThat(narrowing.getAllValues().get(0).fields()).containsExactly(
            new InstanceRepository.FieldMatch("size", Set.of(4L, 5L), List.of(
                new InstanceRepository.Typed("value.numberValue", new BigDecimal("3")),
                new InstanceRepository.Typed("value.textValue", "3"))));
        assertThat(narrowing.getAllValues().get(1).fields())
            .as("a value that fits one of the types is compared in that one")
            .containsExactlyInAnyOrder(
                new InstanceRepository.FieldMatch("size", Set.of(4L, 5L), List.of(
                    new InstanceRepository.Typed("value.textValue", "abc"))),
                new InstanceRepository.FieldMatch("done", Set.of(6L), List.of(
                    new InstanceRepository.Typed("value.booleanValue", Boolean.TRUE))));
    }

    @Test
    void a_sort_by_a_text_field_a_field_of_two_types_or_an_undeclared_one_is_undeclared() {
        declare(field(7L, "label", "text"), field(8L, "size", "number"),
            field(9L, "size", "date"));

        for (String sorted : List.of("label", "size", "nope")) {
            assertThatThrownBy(() -> service.query(CAROL, "probe", SCOPE, "sprint",
                    instanceQuery(Map.of(), sorted)))
                .as("a sort by fields.%s", sorted)
                .isInstanceOfSatisfying(DispatchException.class, refused -> {
                    assertThat(refused.reason())
                        .isEqualTo(DispatchException.Reason.SORT_UNDECLARED);
                    assertThat(refused.offenders()).containsExactly("sort");
                });
        }
    }

    /**
     * A field a version marks many is compared by membership in the list in
     * force; a name one version declares single and another marks many by
     * either; a secret reference like a ref (REA-0026 D31).
     *
     * <p>RED STATE, observed 2026-12-12 with the change taken out piece by
     * piece: without the mark a list field was compared with a value in force
     * as an alternative, and without {@code secret_ref} among the types the
     * secret was refused as {@code FILTER_VALUE_REFUSED}.
     */
    @Test
    void a_list_field_narrows_by_membership_and_a_name_declared_both_ways_by_either() {
        declare(many(field(10L, "tags", "text")), field(11L, "either", "text"),
            many(field(12L, "either", "text")), many(field(13L, "counts", "number")),
            field(14L, "secret", "secret_ref"));
        when(instances.listed(eq(SCOPE), any(), any(), any())).thenReturn(List.of());

        service.query(CAROL, "probe", SCOPE, "sprint", instanceQuery(Map.of("tags", "a",
            "either", "x", "counts", "2.50", "secret", "vault:s"), null));

        ArgumentCaptor<InstanceRepository.Narrowing> narrowing = ArgumentCaptor.forClass(
            InstanceRepository.Narrowing.class);
        verify(instances).listed(eq(SCOPE), narrowing.capture(), any(), any());
        assertThat(narrowing.getValue().fields()).containsExactlyInAnyOrder(
            new InstanceRepository.FieldMatch("tags", Set.of(10L), List.of(),
                List.of(new InstanceRepository.Member("text", "a"))),
            new InstanceRepository.FieldMatch("either", Set.of(11L, 12L),
                List.of(new InstanceRepository.Typed("value.textValue", "x")),
                List.of(new InstanceRepository.Member("text", "x"))),
            new InstanceRepository.FieldMatch("counts", Set.of(13L), List.of(),
                List.of(new InstanceRepository.Member("number", new BigDecimal("2.50")))),
            new InstanceRepository.FieldMatch("secret", Set.of(14L),
                List.of(new InstanceRepository.Typed("value.textValue", "vault:s"))));
    }

    /**
     * A sort by a field one version declares single and another marks many
     * is refused naming {@code sort} and the field (REA-0026 D32).
     *
     * <p>RED STATE, observed 2026-12-12 without the check of the mark: the
     * sort by the number was taken and raised nothing.
     */
    @Test
    void a_sort_by_a_field_a_version_marks_many_names_sort_and_the_field() {
        declare(field(15L, "counts", "number"), many(field(16L, "counts", "number")));

        assertThatThrownBy(() -> service.query(CAROL, "probe", SCOPE, "sprint",
                instanceQuery(Map.of(), "counts")))
            .isInstanceOfSatisfying(DispatchException.class, refused -> {
                assertThat(refused.reason()).isEqualTo(DispatchException.Reason.SORT_UNDECLARED);
                assertThat(refused.offenders()).containsExactly("sort", "fields.counts");
            });
    }

    @Test
    void a_field_sort_lists_the_instances_with_a_value_and_then_those_without_one() {
        declare(field(41L, "estimate", "number"));
        Instance valued = instance(11L, 1L);
        Instance firstUnvalued = instance(12L, 2L);
        Instance secondUnvalued = instance(13L, 3L);
        when(instances.valued(eq(SCOPE), any(), any(), any(), anyInt(), any()))
            .thenReturn(List.of(new InstanceRepository.Valued(valued, new BigDecimal("5.0"))));
        when(instances.unvalued(eq(SCOPE), any(), any(), eq(ESTIMATE), anyInt(), any()))
            .thenReturn(List.of(firstUnvalued, secondUnvalued));

        Page<Listing.Entry> page = service.query(CAROL, "probe", SCOPE, "sprint",
            instanceQuery(Map.of(), "estimate"));

        assertThat(page.objects()).extracting(entry -> entry.instance().id())
            .as("the instance with a value first, then the first without one")
            .containsExactly(11L, 12L);
        verify(instances).valued(eq(SCOPE), any(), any(), eq(ESTIMATE), eq(3), isNull());
        verify(instances).unvalued(eq(SCOPE), any(), any(), eq(ESTIMATE), eq(2), isNull());
        PageCursor next = PageCursor.decode(page.nextCursor().orElseThrow());
        assertThat(next.field()).as("the cursor of a field sort, in its own version")
            .isEqualTo(new PageCursor.FieldPosition(2L, null));
        assertThat(next.binding().sort()).isEqualTo("fields.estimate");

        service.query(CAROL, "probe", SCOPE, "sprint",
            instanceQuery(Map.of(), "estimate", page.nextCursor().orElseThrow()));
        verify(instances, times(1)).valued(any(), any(), any(), any(), anyInt(), any());
        verify(instances).unvalued(eq(SCOPE), any(), any(), eq(ESTIMATE), eq(3), eq(2L));
    }

    @Test
    void a_field_sort_whose_valued_part_fills_the_page_continues_after_the_last_value() {
        declare(field(41L, "estimate", "number"));
        when(instances.valued(eq(SCOPE), any(), any(), any(), anyInt(), any()))
            .thenReturn(List.of(
                new InstanceRepository.Valued(instance(11L, 1L), new BigDecimal("1")),
                new InstanceRepository.Valued(instance(12L, 2L), new BigDecimal("2.50")),
                new InstanceRepository.Valued(instance(13L, 3L), new BigDecimal("3"))));

        Page<Listing.Entry> page = service.query(CAROL, "probe", SCOPE, "sprint",
            instanceQuery(Map.of(), "estimate"));

        verify(instances, never()).unvalued(any(), any(), any(), any(), anyInt(), any());
        assertThat(PageCursor.decode(page.nextCursor().orElseThrow()).field())
            .isEqualTo(new PageCursor.FieldPosition(2L, "2.50"));

        service.query(CAROL, "probe", SCOPE, "sprint",
            instanceQuery(Map.of(), "estimate", page.nextCursor().orElseThrow()));
        verify(instances).valued(eq(SCOPE), any(), any(), any(), eq(3),
            eq(new InstanceRepository.ValuedAfter(2L, new BigDecimal("2.50"))));
    }

    /**
     * A sort and a filter by a name two versions declare are bound to both
     * declarations the read filter was asked about, by their surrogates, and
     * to no other (REA-0027 D26).
     */
    @Test
    void a_sort_and_a_filter_carry_every_declaration_of_their_name_from_the_one_reading() {
        declare(field(42L, "estimate", "number"), field(43L, "estimate", "number"),
            field(44L, "due", "date"));
        when(instances.valued(eq(SCOPE), any(), any(), any(), anyInt(), any()))
            .thenReturn(List.of());
        when(instances.unvalued(eq(SCOPE), any(), any(), any(), anyInt(), any()))
            .thenReturn(List.of());

        service.query(CAROL, "probe", SCOPE, "sprint",
            instanceQuery(Map.of("estimate", "5"), "estimate"));

        InstanceRepository.SortedBy sorted = new InstanceRepository.SortedBy("estimate",
            Set.of(42L, 43L), "value.numberValue");
        ArgumentCaptor<InstanceRepository.Narrowing> narrowing = ArgumentCaptor.forClass(
            InstanceRepository.Narrowing.class);
        verify(instances).valued(eq(SCOPE), narrowing.capture(), any(), eq(sorted), eq(3),
            isNull());
        verify(instances).unvalued(eq(SCOPE), any(), any(), eq(sorted), eq(3), isNull());
        assertThat(narrowing.getValue().fields()).containsExactly(
            new InstanceRepository.FieldMatch("estimate", Set.of(42L, 43L), List.of(
                new InstanceRepository.Typed("value.numberValue", new BigDecimal("5")))));
    }

    // -----------------------------------------------------------------------
    // Numbers beyond four bytes
    // -----------------------------------------------------------------------

    /**
     * The store holds the number of an instance as a BIGINT; a listing keeps
     * it so through its keyset, its cursor and its entries. RED STATE,
     * observed: with the number narrowed to an int on its way into the
     * cursor, both pages below failed with an ArithmeticException, which the
     * surface answers as UNEXPECTED_FAILURE.
     */
    @Test
    void a_listing_of_instances_keeps_a_number_beyond_four_bytes_in_its_keyset_and_cursor() {
        long beyond = Integer.MAX_VALUE + 2L;
        when(instances.listed(eq(SCOPE), any(), any(), any())).thenReturn(List.of(
            instance(11L, beyond), instance(12L, beyond + 1), instance(13L, beyond + 2)));

        Page<Listing.Entry> page = service.query(CAROL, "probe", SCOPE, "sprint",
            instanceQuery(Map.of(), null));

        assertThat(page.objects()).extracting(entry -> entry.instance().address().number())
            .as("the entries carry the numbers as the store holds them")
            .containsExactly(beyond, beyond + 1);
        String next = page.nextCursor().orElseThrow();
        assertThat(PageCursor.decode(next).position().number())
            .as("the cursor carries the last number shown").isEqualTo(beyond + 1);

        service.query(CAROL, "probe", SCOPE, "sprint", new Listing.Query(
            Listing.Listed.INSTANCE, Listing.TaskFilter.none(), Listing.InstanceFilter.none(),
            new PageRequest(2, SortKey.ID, SortKey.Direction.ASC, Optional.of(next)), null));
        ArgumentCaptor<PageCursor.Position> after = ArgumentCaptor.forClass(
            PageCursor.Position.class);
        verify(instances, times(2)).listed(eq(SCOPE), any(), any(), after.capture());
        assertThat(after.getAllValues().get(1).number())
            .as("and the next page's keyset starts after it").isEqualTo(beyond + 1);
    }

    @Test
    void a_listing_of_tasks_keeps_the_number_of_their_instance_beyond_four_bytes() {
        long beyond = Integer.MAX_VALUE + 2L;
        Instance far = instance(78L, beyond);
        stateOfSub.putAll(Map.of(1, "open", 2, "open", 3, "open"));
        List<Task> read = List.of(task(far, 1, 401L), task(far, 2, 402L), task(far, 3, 403L));
        when(tasks.listed(eq(SCOPE), any(), any(), any())).thenReturn(read);

        Page<Listing.Entry> page = service.query(CAROL, "probe", SCOPE, "sprint",
            taskQuery(Listing.TaskFilter.none()));

        assertThat(PageCursor.decode(page.nextCursor().orElseThrow()).position())
            .as("the cursor of the page carries the instance's number whole")
            .isEqualTo(new PageCursor.Position(beyond, 2, NOW));
        assertThat(page.objects()).extracting(entry -> entry.task().address().instance().number())
            .as("and its entries the address of each task with it")
            .containsExactly(beyond, beyond);
    }

    // -----------------------------------------------------------------------

    private Listing.Query taskQuery(Listing.TaskFilter filter) {
        return new Listing.Query(Listing.Listed.TASK, filter, Listing.InstanceFilter.none(),
            new PageRequest(2, SortKey.ID, SortKey.Direction.ASC, Optional.empty()), null);
    }

    private Listing.Query instanceQuery(Map<String, Object> fields, String sortField) {
        return instanceQuery(fields, sortField, null);
    }

    private Listing.Query instanceQuery(Map<String, Object> fields, String sortField,
                                        String after) {
        return new Listing.Query(Listing.Listed.INSTANCE, Listing.TaskFilter.none(),
            new Listing.InstanceFilter(null, null, null, fields),
            new PageRequest(2, sortField == null ? SortKey.ID : SortKey.FIELD,
                SortKey.Direction.ASC, Optional.ofNullable(after)), sortField);
    }

    private void declare(ControlField... fields) {
        when(instances.declaredFields(SCOPE, SELECTOR)).thenReturn(List.of(fields));
    }

    /** The field given, marked many. */
    private static ControlField many(ControlField field) {
        when(field.many()).thenReturn(true);
        return field;
    }

    /** A declaration of a field without a parent, by its surrogate, its name and its type. */
    private static ControlField field(long id, String name, String type) {
        ControlField field = Mockito.mock(ControlField.class);
        when(field.id()).thenReturn(id);
        when(field.name()).thenReturn(name);
        when(field.type()).thenReturn(type);
        when(field.enumerationId()).thenReturn(Optional.empty());
        return field;
    }

    private Task task(int sub, long id) {
        return task(instance, sub, id, NOW.minusSeconds(300));
    }

    private static Task task(Instance of, int sub, long id) {
        return task(of, sub, id, NOW);
    }

    private static Task task(Instance of, int sub, long id, Instant createdAt) {
        Task task = Task.drafted(SCOPE, of, sub, createdAt);
        try {
            Field field = RuntimeRow.class.getDeclaredField("id");
            field.setAccessible(true);
            field.set(task, id);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
        return task;
    }

    private static Instance instance(long id, long number) {
        Instance listed = Instance.started(SCOPE, SELECTOR, number, 21L, "instance " + number,
            NOW.minusSeconds(number));
        listed.id = id;
        return listed;
    }
}
