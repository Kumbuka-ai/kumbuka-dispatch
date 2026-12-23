/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import ai.kumbuka.dispatch.domain.Instance;

import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;

/**
 * One call a replaceable part adds to an instance, as the part declares it
 * (REA-0029 D12 (3); ADR-0053/C2, C10).
 *
 * @param name        the call's name on REST, in colon notation after the
 *                    address of an instance; on the assistant surface it is
 *                    prefixed {@code dispatch_}, as every call is
 * @param permission  the name of the one permission the call checks about its
 *                    caller, over the scope it addresses; a name the part
 *                    declares, never a member of the core's catalogue of
 *                    permissions (D15 (2))
 * @param effectClass the form its HTTP request takes, by the router's name
 * @param description what the call does, as the declaration and the tool list
 *                    carry it
 * @param fields      the arguments the call takes under {@code fields}, in
 *                    the form every call declares its arguments
 * @param next        what the call does, as {@code next} names it
 * @param states      the states of an instance in which the call is offered
 * @param refusals    the reasons the part refuses the call for beyond those
 *                    every call on an instance shares
 */
public record AddedCall(String name, String permission, EffectClass effectClass,
                        Supplier<String> description, List<Argument> fields,
                        Supplier<String> next, Set<Instance.State> states,
                        Set<RefusalCode> refusals) {

    public AddedCall {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(permission, "permission");
        Objects.requireNonNull(effectClass, "effectClass");
        Objects.requireNonNull(description, "description");
        Objects.requireNonNull(next, "next");
        fields = List.copyOf(fields);
        states = states.isEmpty() ? Set.of() : Set.copyOf(EnumSet.copyOf(states));
        refusals = refusals.isEmpty() ? Set.of() : Set.copyOf(EnumSet.copyOf(refusals));
    }
}
