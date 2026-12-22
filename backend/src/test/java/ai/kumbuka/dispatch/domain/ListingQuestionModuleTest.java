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
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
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
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The second question of the read filter in {@code query} of instances, on its
 * own against mocked repositories (REA-0027 D26, D14): whether the caller may
 * list by each field the call names, asked with every declaration of the name
 * and the facts of the call, once per name, in the order the checks take the
 * names up, before the value, the type, the cursor or a row is read; a field
 * refused answers {@code LISTING_REFUSED} with its path and nothing else.
 *
 * <p>The filter and the source of the facts are recording doubles; every
 * expectation is written here from the order. The integration test {@code
 * ReadFilterSeamIT} holds the same on both surfaces against the store.
 */
class ListingQuestionModuleTest {

    private static final UUID SCOPE = UUID.fromString("00000000-0000-0000-0000-0000000000a2");
    private static final String SCOPE_NAME = "probe";
    private static final Instant NOW = Instant.parse("2026-12-22T10:00:00Z");
    private static final Actor CAROL = new Actor("carol", DispatchPermission.INSTANCE_READ);
    private static final long SELECTOR = 5L;
    private static final String OUTSIDE = "zz-right-outside-the-catalogue";
    private static final String SENT = "zz-sent-value-6610";

    private InstanceRepository instances;
    private QueryService service;
    private final Filter filter = new Filter();
    private final Source source = new Source();

    @BeforeEach
    void wire() {
        TaskRepository tasks = Mockito.mock(TaskRepository.class);
        instances = Mockito.mock(InstanceRepository.class);
        TagRepository tags = Mockito.mock(TagRepository.class);
        ReadService reads = Mockito.mock(ReadService.class);
        InstanceService instanceService = Mockito.mock(InstanceService.class);
        service = new QueryService(tasks, instances, tags, reads, instanceService,
            Clock.fixed(NOW, ZoneOffset.UTC));
        service.readFilter = filter;
        service.factsSource = source;
        Selector selector = Mockito.mock(Selector.class);
        when(selector.id()).thenReturn(SELECTOR);
        when(instances.selector(SCOPE, "sprint")).thenReturn(Optional.of(selector));
        when(instances.listed(eq(SCOPE), any(), any(), any())).thenReturn(List.of());
        when(instances.valued(eq(SCOPE), any(), any(), any(), anyInt(), any()))
            .thenReturn(List.of());
        when(instances.unvalued(eq(SCOPE), any(), any(), any(), anyInt(), any()))
            .thenReturn(List.of());
        when(tasks.listed(eq(SCOPE), any(), any(), any())).thenReturn(List.of());
        when(instanceService.standing(any(), any(), any())).thenReturn(null);
    }

    @Test
    void each_name_is_asked_once_with_every_declaration_and_the_facts_in_the_order_of_the_checks() {
        declare(field("amount", "number"), field("note", "text"),
            field("due", "date"), field("tags", "text"), field("amount", "text"),
            field("due", "date"));

        assertThatThrownBy(() -> service.query(CAROL, SCOPE_NAME, SCOPE, "sprint",
                instanceQuery(values("note", "x", "amount", "3"), List.of("tags"),
                    List.of("due"), "amount", null)))
            .as("the list under tags is refused as it always was, after every name was asked")
            .isInstanceOfSatisfying(DispatchException.class, refused -> assertThat(
                refused.reason()).isEqualTo(DispatchException.Reason.FILTER_VALUE_REFUSED));
        assertThat(filter.asked).as("RED STATE, expected before the question: nothing is asked. "
                + "The names under fields with a value, with a list, with a null, then the sort; "
                + "amount, named twice, asked once; each with every declaration of its name")
            .containsExactly(List.of("note", "text"), List.of("amount", "number", "text"),
                List.of("tags", "text"), List.of("due", "date", "date"));
        assertThat(filter.facts).as("told the facts the source answered")
            .allSatisfy(facts -> {
                assertThat(facts.subject()).isEqualTo("carol");
                assertThat(facts.rights()).containsExactlyInAnyOrder(
                    DispatchPermission.INSTANCE_READ.wireName(), OUTSIDE);
            });
        assertThat(source.asked).as("the source asked once, with the caller and the scope "
            + "addressed").containsExactly(List.of("carol", SCOPE.toString(), SCOPE_NAME));
    }

    @Test
    void a_field_refused_answers_listing_refused_before_its_value_its_type_the_cursor_or_a_row() {
        declare(field("amount", "number"), many(field("tags", "text")),
            field("note", "record"));
        filter.refuse("amount", "tags", "note");

        List<String> offences = new ArrayList<>();
        refusedAt(offences, "a value", instanceQuery(values("amount", "3"), List.of(),
            List.of(), null, null), "fields.amount");
        refusedAt(offences, "a malformed value", instanceQuery(values("amount", SENT),
            List.of(), List.of(), null, null), "fields.amount");
        refusedAt(offences, "a list", instanceQuery(values(), List.of("amount"), List.of(),
            null, null), "fields.amount");
        refusedAt(offences, "a null", instanceQuery(values(), List.of(), List.of("amount"),
            null, null), "fields.amount");
        refusedAt(offences, "a null of a field marked many", instanceQuery(values(), List.of(),
            List.of("tags"), null, null), "fields.tags");
        refusedAt(offences, "a field of no type the listing compares", instanceQuery(
            values("note", SENT), List.of(), List.of(), null, null), "fields.note");
        refusedAt(offences, "the sort", instanceQuery(values(), List.of(), List.of(), "amount",
            null), "sort", "fields.amount");
        refusedAt(offences, "the sort by a field marked many", instanceQuery(values(), List.of(),
            List.of(), "tags", null), "sort", "fields.tags");
        refusedAt(offences, "both", instanceQuery(values("amount", "3"), List.of(), List.of(),
            "amount", null), "fields.amount");
        refusedAt(offences, "a cursor", instanceQuery(values(), List.of(), List.of(), "amount",
            SENT), "sort", "fields.amount");
        refusedAt(offences, "a cursor of an unsorted listing", instanceQuery(values("amount", "3"),
            List.of(), List.of(), null, SENT), "fields.amount");

        assertThat(offences).as("RED STATE, expected before the question: the value, the type "
            + "and the cursor are refused by their own checks, or the rows are read").isEmpty();
        verify(instances, never()).listed(any(), any(), any(), any());
        verify(instances, never()).valued(any(), any(), any(), any(), anyInt(), any());
        verify(instances, never()).unvalued(any(), any(), any(), any(), anyInt(), any());
        verify(instances, never()).enumerationValues(any(), any());
    }

    @Test
    void of_two_fields_the_second_refused_is_the_one_named() {
        declare(field("amount", "number"), field("due", "date"));
        filter.refuse("due");

        assertThatThrownBy(() -> service.query(CAROL, SCOPE_NAME, SCOPE, "sprint",
                instanceQuery(values("amount", "3", "due", "2026-01-01"), List.of(), List.of(),
                    null, null)))
            .isInstanceOfSatisfying(DispatchException.class, refused -> {
                assertThat(refused.reason())
                    .isEqualTo(DispatchException.Reason.LISTING_REFUSED);
                assertThat(refused.offenders()).containsExactly("fields.due");
            });
        assertThat(filter.asked).extracting(asked -> asked.get(0))
            .containsExactly("amount", "due");
    }

    @Test
    void nothing_is_asked_without_a_field_of_a_listing_of_tasks_or_for_an_undeclared_name() {
        declare(field("amount", "number"));

        service.query(CAROL, SCOPE_NAME, SCOPE, "sprint", instanceQuery(values(), List.of(),
            List.of(), null, null));
        service.query(CAROL, SCOPE_NAME, SCOPE, "sprint", new Listing.Query(Listing.Listed.TASK,
            Listing.TaskFilter.none(), Listing.InstanceFilter.none(),
            new PageRequest(2, SortKey.ID, SortKey.Direction.ASC, Optional.empty()), null));
        assertThatThrownBy(() -> service.query(CAROL, SCOPE_NAME, SCOPE, "sprint",
                instanceQuery(values("owner", "x"), List.of(), List.of(), null, null)))
            .as("an undeclared name stays the refusal it is")
            .isInstanceOfSatisfying(DispatchException.class, refused -> assertThat(
                refused.reason()).isEqualTo(DispatchException.Reason.FILTER_FIELD_UNKNOWN));
        assertThatThrownBy(() -> service.query(CAROL, SCOPE_NAME, SCOPE, "sprint",
                instanceQuery(values(), List.of(), List.of(), "owner", null)))
            .isInstanceOfSatisfying(DispatchException.class, refused -> assertThat(
                refused.reason()).isEqualTo(DispatchException.Reason.SORT_UNDECLARED));

        assertThat(filter.asked).as("the filter not asked").isEmpty();
        assertThat(source.asked).as("and the source not asked").isEmpty();
    }

    @Test
    void a_source_that_answers_none_or_another_subject_fails_the_listing_without_a_value() {
        declare(field("amount", "number"));
        for (CallerFacts answer : new CallerFacts[] {null,
                new CallerFacts("zz-foreign-subject-6611", Set.of(OUTSIDE))}) {
            source.answer = answer;
            source.armed = true;
            assertThatThrownBy(() -> service.query(CAROL, SCOPE_NAME, SCOPE, "sprint",
                    instanceQuery(values("amount", SENT), List.of(), List.of(), null, null)))
                .as("RED STATE, expected before the source: the listing goes on")
                .isInstanceOfSatisfying(IllegalStateException.class, failed ->
                    assertThat(failed.getMessage()).doesNotContain("zz-", "carol", OUTSIDE));
        }
        assertThat(filter.asked).as("the filter is not asked with facts it was not given")
            .isEmpty();
        verify(instances, never()).listed(any(), any(), any(), any());
    }

    // -----------------------------------------------------------------------

    private void refusedAt(List<String> offences, String what, Listing.Query query,
                           String... offenders) {
        try {
            service.query(CAROL, SCOPE_NAME, SCOPE, "sprint", query);
            offences.add(what + ": answered");
        } catch (DispatchException refused) {
            String seen = refused.reason() + " " + refused.offenders();
            String expected = DispatchException.Reason.LISTING_REFUSED + " " + List.of(offenders);
            if (!expected.equals(seen)) {
                offences.add(what + ": " + seen);
            }
            if (refused.getMessage().contains(SENT)) {
                offences.add(what + ": the refusal carries the value");
            }
        }
    }

    private static Map<String, Object> values(Object... pairs) {
        Map<String, Object> values = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            values.put((String) pairs[i], pairs[i + 1]);
        }
        return values;
    }

    private static Listing.Query instanceQuery(Map<String, Object> fields, List<String> composite,
                                               List<String> unset, @Nullable String sortField,
                                               @Nullable String after) {
        return new Listing.Query(Listing.Listed.INSTANCE, Listing.TaskFilter.none(),
            new Listing.InstanceFilter(null, null, null, fields, composite, unset),
            new PageRequest(2, sortField == null ? SortKey.ID : SortKey.FIELD,
                SortKey.Direction.ASC, Optional.ofNullable(after)), sortField);
    }

    private void declare(ControlField... fields) {
        when(instances.declaredFields(SCOPE, SELECTOR)).thenReturn(List.of(fields));
    }

    private static ControlField many(ControlField field) {
        when(field.many()).thenReturn(true);
        return field;
    }

    private static ControlField field(String name, String type) {
        ControlField field = Mockito.mock(ControlField.class);
        when(field.name()).thenReturn(name);
        when(field.type()).thenReturn(type);
        when(field.enumerationId()).thenReturn(Optional.empty());
        when(field.parentFieldId()).thenReturn(Optional.empty());
        return field;
    }

    /** A filter that records what it is asked and refuses the names it is armed with. */
    private static final class Filter implements ControlFieldReadFilter {

        final List<List<String>> asked = new ArrayList<>();
        final List<CallerFacts> facts = new ArrayList<>();
        private final Set<String> refused = new HashSet<>();

        void refuse(String... names) {
            refused.addAll(List.of(names));
        }

        @Override
        public Object answered(ControlField field, CallerFacts caller, Object value) {
            return value;
        }

        @Override
        public boolean listable(List<ControlField> declarations, CallerFacts caller) {
            List<String> question = new ArrayList<>();
            question.add(declarations.get(0).name());
            declarations.forEach(declaration -> question.add(declaration.type()));
            asked.add(question);
            facts.add(caller);
            return !refused.contains(declarations.get(0).name());
        }
    }

    /**
     * A source that answers the caller's subject, the names of its permissions
     * and one name outside the catalogue, or what it was armed with.
     */
    private static final class Source implements CallerFactsSource {

        final List<List<String>> asked = new ArrayList<>();
        @Nullable CallerFacts answer;
        boolean armed;

        @Override
        public @Nullable CallerFacts facts(Actor caller, UUID scopeId, String scope) {
            asked.add(List.of(caller.subject(), scopeId.toString(), scope));
            if (armed) {
                return answer;
            }
            Set<String> rights = new HashSet<>(Set.of(OUTSIDE));
            caller.permissions().forEach(permission -> rights.add(permission.wireName()));
            return new CallerFacts(caller.subject(), rights);
        }
    }
}
