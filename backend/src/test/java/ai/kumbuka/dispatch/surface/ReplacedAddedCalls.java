/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import ai.kumbuka.dispatch.domain.Act;
import ai.kumbuka.dispatch.domain.AddedCallValues;
import ai.kumbuka.dispatch.domain.DispatchException;
import ai.kumbuka.dispatch.domain.Instance;
import ai.kumbuka.dispatch.domain.InstanceAddress;
import ai.kumbuka.dispatch.domain.ValueSource;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import org.jspecify.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

/**
 * A test double of the part that adds calls to an instance: it adds one call,
 * {@value #CALL}, which writes one value of the instance, the text field
 * {@value #FIELD}, whole, through the port, under the permission {@value
 * #PERMISSION}, which no member of the core's catalogue names (REA-0029 D12
 * (3): "a double that adds a call writing one value"); beside it the call
 * takes one optional argument of each further form a part may declare, which
 * the double does not write. It records every call it is handed, refuses on
 * demand, before it writes or after it, and on demand writes nothing. On
 * demand it refuses with a reason of its own ({@link AddedCalls.Made#refuse}),
 * after it wrote, and names the sources a supplier makes for every act {@code
 * added_call} of a page of the trace it is asked about, recording each page
 * asked (REA-0029 D19 (2), (3)).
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

    /**
     * The optional arguments beside it, one of each further form a part may
     * declare, which the double takes and does not write: a flag, a value of
     * a closed set, an object of the caller's own keys, and a list of texts.
     */
    public static final String FLAG = "urgent";
    public static final String KIND = "kind";
    public static final String MAP = "extras";
    public static final String LIST = "refs";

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
    private final AtomicBoolean writingNothing = new AtomicBoolean();
    private final AtomicReference<@Nullable String> reason = new AtomicReference<>();
    private final AtomicReference<Supplier<List<ValueSource>>> sources =
        new AtomicReference<>(List::of);
    private final List<AddedCalls.Made> made = new CopyOnWriteArrayList<>();
    private final List<List<Long>> asked = new CopyOnWriteArrayList<>();

    @Override
    public List<AddedCall> calls() {
        return List.of(new AddedCall(CALL, PERMISSION, EffectClass.ITEM_TRANSITION,
            () -> DESCRIPTION,
            List.of(Argument.field(FIELD, Argument.STRING, () -> ARGUMENT),
                Argument.field(FLAG, Argument.BOOLEAN, "false", () -> "whether it is urgent"),
                Argument.oneOf(KIND, Argument.Placement.FIELDS, Argument.UNSET,
                    List.of(Argument.value("short", () -> "a short summary"),
                        Argument.value("long", () -> "a long summary")),
                    () -> "the kind of the summary"),
                Argument.field(MAP, Argument.OBJECT, Argument.UNSET, () -> "extras of the caller"),
                Argument.fieldList(LIST, Argument.REFERENCE_PATTERN, () -> "references")),
            () -> NEXT, Set.of(Instance.State.RUNNING), Set.of()));
    }

    @Override
    public void make(Made call) {
        made.add(call);
        if (refusing.get() == Refusing.BEFORE_WRITING) {
            throw refused();
        }
        if (writingNothing.get()) {
            return;
        }
        call.write(List.of(new AddedCallValues.Entry(FIELD, call.arguments().get(FIELD),
            AddedCallValues.Mode.WHOLE)));
        if (refusing.get() == Refusing.AFTER_WRITING) {
            throw refused();
        }
        String given = reason.get();
        if (given != null) {
            call.refuse(given);
        }
    }

    /** The sources the supplier makes, for every act asked about; the page recorded. */
    @Override
    public Map<Long, List<ValueSource>> sources(UUID scopeId, InstanceAddress instance,
                                                List<Act> acts) {
        asked.add(acts.stream().map(Act::id).toList());
        Map<Long, List<ValueSource>> named = new LinkedHashMap<>();
        for (Act act : acts) {
            named.put(act.id(), sources.get().get());
        }
        return named;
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

    /**
     * Refuses every call from now on with the reason given, after it wrote the
     * value, until the next reset.
     */
    void refuseWith(String given) {
        reason.set(given);
    }

    /**
     * Names the sources the supplier makes for every act {@code added_call}
     * of every page asked from now on, until the next reset; the supplier runs
     * when the page is asked, so a source it cannot make fails there.
     */
    void nameSources(Supplier<List<ValueSource>> named) {
        sources.set(named);
    }

    /** The acts of every page the double was asked sources for, by their surrogates. */
    List<List<Long>> asked() {
        return List.copyOf(asked);
    }

    /** Makes every call from now on without writing, until the next reset. */
    void writeNothing() {
        writingNothing.set(true);
    }

    /** Every call handed to the double since the last reset, in their order. */
    List<AddedCalls.Made> made() {
        return List.copyOf(made);
    }

    /** Refuses nothing again, names no source, and forgets the calls and the pages. */
    void reset() {
        refusing.set(Refusing.NEVER);
        writingNothing.set(false);
        reason.set(null);
        sources.set(List::of);
        made.clear();
        asked.clear();
    }
}
