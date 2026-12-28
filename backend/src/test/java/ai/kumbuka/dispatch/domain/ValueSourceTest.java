/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The form of a source a part names for an act {@code added_call} (REA-0029
 * D19 (3)): a field by its name, a task by a sub-number from 1 or none, a
 * detail of 1 to 200 characters without a control character. A source
 * outside it is refused as it is made, and the refusal carries no part of the
 * detail. Every bound is the order's literal, written here.
 */
class ValueSourceTest {

    @Test
    void a_source_in_its_form_is_made() {
        assertThat(new ValueSource("probe_field", 1, "probe detail 2c9e"))
            .extracting(ValueSource::field, ValueSource::task, ValueSource::detail)
            .containsExactly("probe_field", 1, "probe detail 2c9e");
        assertThat(new ValueSource("probe_field", null, "d".repeat(200)).task()).isNull();
        assertThat(new ValueSource("f", null, "😀".repeat(200)).detail())
            .hasSize(400);
    }

    @Test
    void a_detail_outside_its_form_is_refused_without_the_detail() {
        for (String detail : List.of("", "zz-" + "d".repeat(198), "zz-first\nzz-second",
                "zz-tab\tzz", "zz-nul\u0000")) {
            assertThatThrownBy(() -> new ValueSource("probe_field", 1, detail))
                .as("%d characters", detail.length())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageNotContaining("zz-");
        }
    }

    @Test
    void a_field_outside_the_name_form_or_a_sub_number_below_one_is_refused() {
        for (String field : List.of("", "Probe", "1field", "probe field", "probe.field",
                "f" + "x".repeat(63))) {
            assertThatThrownBy(() -> new ValueSource(field, 1, "probe detail 2c9e"))
                .as(field).isInstanceOf(IllegalArgumentException.class);
        }
        for (int sub : List.of(0, -1)) {
            assertThatThrownBy(() -> new ValueSource("probe_field", sub, "probe detail 2c9e"))
                .isInstanceOf(IllegalArgumentException.class);
        }
    }
}
