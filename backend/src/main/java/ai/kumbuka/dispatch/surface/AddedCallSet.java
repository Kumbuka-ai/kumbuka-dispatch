/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import ai.kumbuka.dispatch.domain.AddedInstanceCall;
import ai.kumbuka.dispatch.domain.AddedInstanceCalls;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.util.List;
import java.util.Optional;

/**
 * The calls the build adds to an instance, as the core carries them
 * (REA-0029 D12 (3)): read once from the replaceable part {@link AddedCalls}
 * when the bean is made, which the start-up check of the declaration does as
 * the service starts ({@link DeclarationGuard}), and handed from here to
 * every reader of the surface -- the declaration, the tool list, the routes
 * of REST, the dispatch of a tool call, and the kernel, which decides from
 * them which of them are open on an instance.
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

    /** Hands a call to the part, after the core decided what it decides first. */
    void make(AddedCalls.Made call) {
        part.make(call);
    }
}
