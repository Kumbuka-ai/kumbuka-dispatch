/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.repository;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * A filter and a sort of a listing of instances are bound to the
 * declarations the read filter was asked about (REA-0027 D26): a field match
 * or a sort without a declaration is a mistake of its caller, refused where
 * it is built, and the declarations given are kept as given.
 *
 * <p>Runs as a plain unit test; every expectation is written here.
 */
class ListingBindingRecordsTest {

    private static final List<InstanceRepository.Typed> FIVE = List.of(
        new InstanceRepository.Typed("value.numberValue", new BigDecimal("5")));

    @Test
    void a_field_match_without_a_declaration_is_refused() {
        assertThatThrownBy(() -> new InstanceRepository.FieldMatch("estimate", Set.of(), FIVE))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new InstanceRepository.FieldMatch("tags", Set.of(), List.of(),
                List.of(new InstanceRepository.Member("text", "a"))))
            .as("also one that compares members alone")
            .isInstanceOf(IllegalArgumentException.class);
        assertThat(new InstanceRepository.FieldMatch("estimate", Set.of(7L, 9L), FIVE)
                .declarations())
            .as("the declarations given are kept").containsExactlyInAnyOrder(7L, 9L);
    }

    @Test
    void a_sort_without_a_declaration_is_refused() {
        assertThatThrownBy(() -> new InstanceRepository.SortedBy("estimate", Set.of(),
                "value.numberValue"))
            .isInstanceOf(IllegalArgumentException.class);
        assertThat(new InstanceRepository.SortedBy("estimate", Set.of(7L), "value.numberValue")
                .declarations())
            .as("the declarations given are kept").containsExactly(7L);
    }
}
