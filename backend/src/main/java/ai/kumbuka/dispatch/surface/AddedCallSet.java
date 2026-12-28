/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import ai.kumbuka.dispatch.domain.Act;
import ai.kumbuka.dispatch.domain.AddedInstanceCall;
import ai.kumbuka.dispatch.domain.AddedInstanceCalls;
import ai.kumbuka.dispatch.domain.InstanceAddress;
import ai.kumbuka.dispatch.domain.ValueSource;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * The calls the build adds to an instance, as the core carries them
 * (REA-0029 D12 (3)): read once from the replaceable part {@link AddedCalls}
 * when the bean is made, which the start-up check of the declaration does as
 * the service starts ({@link DeclarationGuard}), and handed from here to
 * every reader of the surface -- the declaration, the tool list, the routes
 * of REST, the dispatch of a tool call, and the kernel, which decides from
 * them which of them are open on an instance. The sources of the acts they
 * wrote it asks the part for at every page of a trace that shows one.
 */
@ApplicationScoped
public class AddedCallSet implements AddedInstanceCalls {

    private final AddedCalls part;
    private final List<AddedCall> calls;

    @Inject
    AddedCallSet(AddedCalls part) {
        this.part = part;
        this.calls = List.copyOf(part.calls());
    }

    /** The calls the build adds, in their declared order. */
    public List<AddedCall> calls() {
        return calls;
    }

    /** The call of this name on one surface; empty where the build adds none by it. */
    public Optional<AddedCall> byName(Surface surface, String name) {
        return calls.stream().filter(call -> call.on(surface).equals(name)).findFirst();
    }

    /** The names of the calls on one surface, in their declared order. */
    public List<VerbName> names(Surface surface) {
        return calls.stream().map(call -> call.verbName(surface)).toList();
    }

    @Override
    public List<AddedInstanceCall> instanceCalls() {
        return calls.stream().map(AddedCall::instanceCall).toList();
    }

    /** The sources the part names for the acts {@code added_call} of one page of a trace. */
    @Override
    public Map<Long, List<ValueSource>> sources(UUID scopeId, InstanceAddress instance,
                                                List<Act> acts) {
        return Objects.requireNonNull(part.sources(scopeId, instance, List.copyOf(acts)),
            "the part answers the sources it names");
    }

    /** Hands a call to the part, after the core decided what it decides first. */
    void make(AddedCalls.Made call) {
        part.make(call);
    }
}
