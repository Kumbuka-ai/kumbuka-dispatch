/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import ai.kumbuka.dispatch.domain.DispatchException.Reason;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The code a kernel reason is told as (C8.7), for the reasons whose telling
 * changed when the reasons no call raises left the kernel: the transition
 * refusal stands alone under {@code TRANSITION_REFUSED}, an undeclared
 * selector alone under {@code SELECTOR_UNDECLARED}, and the six refusals of a
 * value under {@code ARGUMENT_INVALID}.
 *
 * <p>The expected codes are written here from the platform's table and the
 * service's own codes, never read from the mapping.
 */
class RefusalCodeTest {

    @Test
    void a_transition_the_state_does_not_permit_is_told_as_a_refused_transition() {
        assertThat(RefusalCode.of(Reason.TRANSITION_NOT_PERMITTED))
            .isEqualTo(RefusalCode.TRANSITION_REFUSED);
    }

    @Test
    void a_selector_the_scope_does_not_declare_is_told_as_undeclared() {
        assertThat(RefusalCode.of(Reason.SELECTOR_NOT_DECLARED))
            .isEqualTo(RefusalCode.SELECTOR_UNDECLARED);
    }

    @Test
    void a_value_the_kernel_refuses_is_told_as_an_invalid_argument() {
        List<Reason> values = List.of(Reason.LEASE_END_INVALID, Reason.ADDENDUM_SUFFIX_EXHAUSTED,
            Reason.FILTER_VALUE_REFUSED, Reason.CURATION_TARGET_SELF, Reason.TAG_UNKNOWN,
            Reason.TAG_WITHDRAWN);
        assertThat(values).allSatisfy(reason -> assertThat(RefusalCode.of(reason))
            .as("%s", reason).isEqualTo(RefusalCode.ARGUMENT_INVALID));
    }
}
