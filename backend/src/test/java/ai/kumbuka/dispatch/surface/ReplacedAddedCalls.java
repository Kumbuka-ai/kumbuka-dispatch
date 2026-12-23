/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import ai.kumbuka.dispatch.domain.AddedCallValues;
import ai.kumbuka.dispatch.domain.DispatchException;
import ai.kumbuka.dispatch.domain.Instance;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;

import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;

/**
 * A test double of the part that adds calls to an instance: it adds one call,
 * {@value #CALL}, which writes one value of the instance, the text field
 * {@value #FIELD}, whole, through the port, under the permission {@value
 * #PERMISSION}, which no member of the core's catalogue names (REA-0029 D12
 * (3): "a double that adds a call writing one value"). It records every call
 * it is handed, and refuses on demand, before it writes or after it.
 *
 * <p>An alternative without a priority, enabled only by the profile of the
 * build test of the part (REA-0026 D26). Its names and texts are the test's,
 * written here; none of them is read from the service.
 */
@Alternative
@ApplicationScoped
public class ReplacedAddedCalls implements AddedCalls {

    /** The name of the call on REST; on the assistant surface it is prefixed {@code dispatch_}. */
    public static final String CALL = "set_summary";

    /** The name of the permission the call checks; no member of the core's catalogue. */
    public static final String PERMISSION = "example.summary.set";

    /** The argument under {@code fields}, and the field of the instance it writes. */
    public static final String FIELD = "summary";

    /** What the call does, as the declaration and the tool list carry it. */
    public static final String DESCRIPTION = "Sets the summary of a running instance, "
        + "a text that replaces the summary in force.";

    /** What the argument is. */
    public static final String ARGUMENT = "the summary of the instance, a text";

    /** What the call does, as next names it. */
    public static final String NEXT = "set the summary of the instance";

    /** The path a refusal of the double names, never the value. */
    public static final String REFUSED_PATH = "fields." + FIELD;

    /** When the double refuses the call it is handed. */
    public enum Refusing {
        /** It does not: it writes the value. */
        NEVER,
        /** Before it writes anything. */
        BEFORE_WRITING,
        /** After it wrote the value through the port. */
        AFTER_WRITING
    }

    private final AtomicReference<Refusing> refusing = new AtomicReference<>(Refusing.NEVER);
    private final List<AddedCalls.Made> made = new CopyOnWriteArrayList<>();

    @Override
    public List<AddedCall> calls() {
        return List.of(new AddedCall(CALL, PERMISSION, EffectClass.ITEM_TRANSITION,
            () -> DESCRIPTION,
            List.of(Argument.field(FIELD, Argument.STRING, () -> ARGUMENT)),
            () -> NEXT, Set.of(Instance.State.RUNNING), Set.of()));
    }

    @Override
    public void make(Made call) {
        made.add(call);
        if (refusing.get() == Refusing.BEFORE_WRITING) {
            throw refused();
        }
        call.write(List.of(new AddedCallValues.Entry(FIELD, call.arguments().get(FIELD),
            AddedCallValues.Mode.WHOLE)));
        if (refusing.get() == Refusing.AFTER_WRITING) {
            throw refused();
        }
    }

    /** The double's own refusal: the value is not one it takes, named by its path alone. */
    private static DispatchException refused() {
        return new DispatchException(DispatchException.Reason.CONTRACT_FIELD_MISTYPED,
            List.of(REFUSED_PATH));
    }

    /** Refuses every call from now on as given, until the next reset. */
    void refuse(Refusing when) {
        refusing.set(when);
    }

    /** Every call handed to the double since the last reset, in their order. */
    List<AddedCalls.Made> made() {
        return List.copyOf(made);
    }

    /** Refuses nothing again and forgets the calls. */
    void reset() {
        refusing.set(Refusing.NEVER);
        made.clear();
    }
}
