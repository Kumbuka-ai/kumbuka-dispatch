/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import ai.kumbuka.dispatch.domain.Actor;
import ai.kumbuka.dispatch.domain.AddedCallValues;
import ai.kumbuka.dispatch.domain.DispatchException;
import ai.kumbuka.dispatch.domain.DispatchPermission;
import ai.kumbuka.dispatch.domain.Instance;
import ai.kumbuka.dispatch.domain.InstanceAddress;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * The refusal of a call a part added with a reason of the part's (REA-0029
 * D19 (2)): {@code refuse} always throws; a reason of 1 to 500 characters
 * without a control character travels in the refusal, and one outside that
 * form is a defect of the part, whose failure carries no part of the reason.
 * Every reason and every bound is the order's literal, written here.
 */
class AddedCallRefusalModuleTest {

    private static final AddedCall CALL = new AddedCall("probe_set", "example.probe.set",
        EffectClass.ITEM_TRANSITION, () -> "Sets a value.",
        List.of(Argument.field("probe_value", Argument.STRING, () -> "a value")),
        () -> "set it", Set.of(Instance.State.RUNNING), Set.of());

    @Test
    void a_reason_in_its_form_travels_in_the_refusal() {
        for (String reason : List.of("probe reason 7f3a", "z", "x".repeat(500),
                "😀".repeat(500), "probe, with \"quotes\" and <brackets>")) {
            assertThatThrownBy(() -> made().refuse(reason))
                .isInstanceOf(DispatchException.class)
                .satisfies(refused -> {
                    DispatchException typed = (DispatchException) refused;
                    assertThat(typed.reason()).isEqualTo(DispatchException.Reason.ADDED_CALL_REFUSED);
                    assertThat(typed.addedCallReason()).contains(reason);
                })
                .hasMessageNotContaining(reason);
        }
    }

    @Test
    void a_reason_outside_its_form_is_a_defect_without_the_reason() {
        for (String reason : List.of("", "zz-" + "x".repeat(498), "zz-first\nzz-second",
                "zz-tab\tzz-tab", "zz-nul\u0000", "zz-del\u007f", "zz-c1\u0085")) {
            assertThatThrownBy(() -> made().refuse(reason))
                .as("%d characters", reason.length())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageNotContaining("zz-");
        }
    }

    @Test
    void a_refusal_writes_nothing_through_the_port() {
        AddedCallValues port = mock(AddedCallValues.class);
        AddedCalls.Made made = new AddedCalls.Made(CALL,
            new Actor("ada", DispatchPermission.INSTANCE_READ),
            new InstanceAddress("probe", "sprint", 7), UUID.randomUUID(), Map.of(), port);

        assertThatThrownBy(() -> made.refuse("probe reason 7f3a"))
            .isInstanceOf(DispatchException.class);
        verifyNoInteractions(port);
        assertThat(made.act()).isEmpty();
    }

    private static AddedCalls.Made made() {
        return new AddedCalls.Made(CALL, new Actor("ada", DispatchPermission.INSTANCE_READ),
            new InstanceAddress("probe", "sprint", 7), UUID.randomUUID(), Map.of(),
            mock(AddedCallValues.class));
    }
}
