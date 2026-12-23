/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import ai.kumbuka.dispatch.domain.Act;
import ai.kumbuka.dispatch.domain.Actor;
import ai.kumbuka.dispatch.domain.AddedCallValues;
import ai.kumbuka.dispatch.domain.DispatchPermission;
import ai.kumbuka.dispatch.domain.Instance;
import ai.kumbuka.dispatch.domain.InstanceAddress;
import ai.kumbuka.dispatch.domain.Provenance;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The handover of a call a part added (REA-0029 D12 (3), D15 (2)): the part
 * writes through it, and it writes through the port with the call's declared
 * name and the name of the permission the part declared as the provenance of
 * the act, over the interface, by the caller; one call writes one act at
 * most. The port is mocked; the names are the test's, written here.
 */
class AddedCallHandoverModuleTest {

    private static final UUID SCOPE = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    private static final InstanceAddress INSTANCE = new InstanceAddress("probe", "sprint", 7);
    private static final Actor ADA = new Actor("ada", DispatchPermission.INSTANCE_READ);

    private static final AddedCall CALL = new AddedCall("probe_set", "example.probe.set",
        EffectClass.ITEM_TRANSITION, () -> "Sets a value.",
        List.of(Argument.field("probe_value", Argument.STRING, () -> "a value")),
        () -> "set it", Set.of(Instance.State.RUNNING), Set.of());

    @Test
    void the_part_writes_with_the_call_s_name_and_its_permission_once_at_most() {
        AddedCallValues port = mock(AddedCallValues.class);
        Act act = mock(Act.class);
        when(port.write(any(), any(), any(), any(), any(), any()))
            .thenReturn(new AddedCallValues.Written(act, List.of()));
        AddedCalls.Made made = new AddedCalls.Made(CALL, ADA, INSTANCE, SCOPE,
            Map.of("probe_value", "v"), port);
        List<AddedCallValues.Entry> entries = List.of(new AddedCallValues.Entry("probe_value",
            "v", AddedCallValues.Mode.WHOLE));

        assertThat(made.act()).as("no act before the part writes").isEmpty();
        made.write(entries);

        ArgumentCaptor<Provenance.Named> provenance =
            ArgumentCaptor.forClass(Provenance.Named.class);
        verify(port).write(eq(ADA), eq(INSTANCE), eq(SCOPE), eq("probe_set"), eq(entries),
            provenance.capture());
        assertThat(provenance.getValue()).isEqualTo(new Provenance.Named("ada", null,
            "example.probe.set", Provenance.Path.INTERFACE, null));
        assertThat(made.act()).containsSame(act);

        assertThatThrownBy(() -> made.write(entries))
            .isInstanceOf(IllegalStateException.class)
            .hasMessage("a call writes one act at most");
        verify(port, times(1)).write(any(), any(), any(), any(), any(), any());
    }

    @Test
    void a_write_the_port_refused_is_not_tried_a_second_time() {
        AddedCallValues port = mock(AddedCallValues.class);
        when(port.write(any(), any(), any(), any(), any(), any()))
            .thenThrow(new IllegalArgumentException("a field is named by one entry at most"));
        AddedCalls.Made made = new AddedCalls.Made(CALL, ADA, INSTANCE, SCOPE, Map.of(), port);

        assertThatThrownBy(() -> made.write(List.of()))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> made.write(List.of()))
            .isInstanceOf(IllegalStateException.class)
            .hasMessage("a call writes one act at most");
        assertThat(made.act()).isEmpty();
    }

    @Test
    void the_part_reads_the_call_the_caller_the_instance_and_the_arguments() {
        AddedCalls.Made made = new AddedCalls.Made(CALL, ADA, INSTANCE, SCOPE,
            Map.of("probe_value", "v"), mock(AddedCallValues.class));

        assertThat(List.of(made.call(), made.actor(), made.instance(), made.scopeId(),
            made.arguments())).containsExactly(CALL, ADA, INSTANCE, SCOPE,
            Map.of("probe_value", "v"));
    }
}
