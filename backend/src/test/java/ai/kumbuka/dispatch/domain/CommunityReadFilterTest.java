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

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The read filter of the community build answers every value as it is given,
 * a single value and a whole list alike (DEC-0060/C11).
 */
class CommunityReadFilterTest {

    private static final Actor CALLER = new Actor("reader-one", DispatchPermission.TASK_EXECUTE);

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
}
