/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The facts of one call (REA-0027 D26): asked of the source the first time
 * they are needed, with the caller and the scope addressed, and kept for the
 * rest of the call; an answer that is absent or names another subject fails
 * the call with a message that carries nothing of the answer or the caller.
 */
class CallerFactsOnceTest {

    private static final UUID SCOPE = UUID.fromString("00000000-0000-0000-0000-0000000000a3");
    private static final Actor CALLER = new Actor("reader-one", DispatchPermission.INSTANCE_READ);
    private static final String OUTSIDE = "zz-right-outside-the-catalogue";

    @Test
    void the_source_is_asked_once_and_not_before_the_facts_are_needed() {
        List<String> asked = new ArrayList<>();
        CallerFactsOnce once = new CallerFactsOnce((caller, scopeId, scope) -> {
            asked.add(caller.subject() + " " + scopeId + " " + scope);
            return new CallerFacts(caller.subject(), Set.of(OUTSIDE));
        }, CALLER, SCOPE, "probe");

        assertThat(asked).as("not asked where nothing needs the facts").isEmpty();
        CallerFacts first = once.get();
        CallerFacts second = once.get();

        assertThat(second).isSameAs(first);
        assertThat(first.rights()).as("handed on as answered, a name outside the catalogue "
            + "included").containsExactly(OUTSIDE);
        assertThat(asked).as("asked once, with the caller and the scope addressed")
            .containsExactly("reader-one " + SCOPE + " probe");
    }

    @Test
    void an_answer_that_is_absent_or_names_another_subject_fails_without_a_value() {
        for (CallerFacts answer : new CallerFacts[] {null,
                new CallerFacts("zz-foreign-subject-6612", Set.of(OUTSIDE))}) {
            CallerFactsOnce once = new CallerFactsOnce((caller, scopeId, scope) -> answer,
                CALLER, SCOPE, "probe");
            assertThatThrownBy(once::get)
                .isInstanceOfSatisfying(IllegalStateException.class, failed ->
                    assertThat(failed.getMessage())
                        .doesNotContain("zz-", "reader-one", SCOPE.toString()));
        }
    }

    @Test
    void the_facts_hold_their_rights_unchanged() {
        Set<String> rights = new java.util.HashSet<>(Set.of(OUTSIDE));
        CallerFacts facts = new CallerFacts("reader-one", rights);
        rights.add("another");

        assertThat(facts.rights()).containsExactly(OUTSIDE);
        assertThatThrownBy(() -> facts.rights().add("another"))
            .isInstanceOf(UnsupportedOperationException.class);
    }
}
