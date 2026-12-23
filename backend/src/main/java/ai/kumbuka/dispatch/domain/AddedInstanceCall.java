/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;

/**
 * A call a replaceable part added to an instance, as far as the kernel
 * decides whether it is open to a caller (REA-0029 D12 (3)): beside the
 * calls of {@link InstanceCall}, from the instance's state and the caller's
 * permission, and nothing else.
 *
 * @param name       the call's name, as the part declared it
 * @param permission the name of the one permission it checks, over the scope
 *                   of the instance
 * @param states     the states of an instance in which it is offered
 * @param does       what the call does, the sentence {@code next} names it with
 */
public record AddedInstanceCall(String name, String permission, Set<Instance.State> states,
                                Supplier<String> does) {

    public AddedInstanceCall {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(permission, "permission");
        Objects.requireNonNull(does, "does");
        states = states.isEmpty() ? Set.of() : Set.copyOf(EnumSet.copyOf(states));
    }

    /**
     * The calls of those given open to an actor on an instance: in a state
     * each names, for an actor holding its permission over the scope of the
     * instance, in their order. None on a closed instance, whatever a call
     * names, as none of {@link InstanceCall} is.
     */
    static List<AddedInstanceCall> openTo(List<AddedInstanceCall> added, Actor actor,
                                          InstanceAddress address, Instance.State state) {
        if (state == Instance.State.CLOSED) {
            return List.of();
        }
        return added.stream()
            .filter(call -> call.states.contains(state)
                && actor.holds(call.permission, address.scope()))
            .toList();
    }
}
