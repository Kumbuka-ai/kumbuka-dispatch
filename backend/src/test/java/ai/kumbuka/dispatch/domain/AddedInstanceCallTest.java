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
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A call a replaceable part added is open on a running instance in the
 * states it names, and never on a closed one, whatever it names (REA-0029
 * D12 (3): on a closed instance no call is open). The declaration here names
 * {@code CLOSED}, which the start of the service refuses; it is built here
 * past that check, so that the rule of the kernel is observed on its own.
 *
 * <p>The name, the permission and the scope are the test's, written here.
 */
class AddedInstanceCallTest {

    private static final String SCOPE = "probe-scope";
    private static final InstanceAddress ADDRESS = new InstanceAddress(SCOPE, "probe-sel", 1);

    /** A call that names both states of an instance. */
    private static final AddedInstanceCall IN_EVERY_STATE = new AddedInstanceCall("probe_set",
        "example.probe.set", Set.of(Instance.State.RUNNING, Instance.State.CLOSED),
        () -> "set it");

    /** A caller holding every permission over every scope. */
    private static final Actor HOLDING_ALL = new Actor("probe-subject",
        Set.of(DispatchPermission.INSTANCE_READ), null, (permission, scope) -> true);

    @Test
    void a_call_that_names_the_closed_state_is_not_open_on_a_closed_instance() {
        assertThat(AddedInstanceCall.openTo(List.of(IN_EVERY_STATE), HOLDING_ALL, ADDRESS,
                Instance.State.RUNNING))
            .as("RED STATE, observed: on a running instance the call is open to the caller, so "
                + "its absence below is the closed state's")
            .containsExactly(IN_EVERY_STATE);
        assertThat(AddedInstanceCall.openTo(List.of(IN_EVERY_STATE), HOLDING_ALL, ADDRESS,
                Instance.State.CLOSED))
            .as("on a closed instance no call is open, whatever the declaration names")
            .isEmpty();
    }
}
