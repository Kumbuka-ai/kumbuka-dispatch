/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The read filter of the community build answers every value as it is given,
 * a single value and a whole list alike (DEC-0060/C11), and lets every field
 * be listed by; the source of the facts of the community build answers the
 * caller's subject and the names of its permissions, alike in every scope
 * (REA-0027 D26).
 */
class CommunityReadFilterTest {

    private static final CallerFacts CALLER = new CallerFacts("reader-one",
        Set.of(DispatchPermission.TASK_EXECUTE.wireName()));

    @Test
    void every_value_is_answered_as_it_is_given() {
        ControlFieldReadFilter filter = new CommunityControlFieldReadFilter();
        ControlField field = new ControlField();
        BigDecimal number = new BigDecimal("12.50");
        List<Object> list = List.of("a", "b");

        assertThat(filter.answered(field, CALLER, number)).as("the same value, scale and all")
            .isSameAs(number);
        assertThat(filter.answered(field, CALLER, list)).as("the same list").isSameAs(list);
    }

    @Test
    void every_field_may_be_listed_by_whoever_lists() {
        ControlFieldReadFilter filter = new CommunityControlFieldReadFilter();
        ControlField field = new ControlField();

        assertThat(filter.listable(List.of(field), CALLER)).isTrue();
        assertThat(filter.listable(List.of(field, new ControlField()),
            new CallerFacts("reader-two", Set.of()))).as("with no right named at all").isTrue();
    }

    @Test
    void the_facts_are_the_subject_and_the_names_of_the_permissions_in_every_scope() {
        CallerFactsSource source = new CommunityCallerFactsSource();
        Actor caller = new Actor("reader-one", DispatchPermission.INSTANCE_READ,
            DispatchPermission.TASK_EXECUTE);

        CallerFacts here = source.facts(caller, UUID.randomUUID(), "alpha");
        CallerFacts there = source.facts(caller, UUID.randomUUID(), "beta");

        assertThat(here.subject()).isEqualTo("reader-one");
        assertThat(here.rights()).as("the wire names of the permissions the caller holds")
            .containsExactlyInAnyOrder(DispatchPermission.INSTANCE_READ.wireName(),
                DispatchPermission.TASK_EXECUTE.wireName());
        assertThat(there).as("the same facts in another scope").isEqualTo(here);
    }
}
