/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * A test double of the read filter: it records every value it is asked to
 * filter, and answers {@link #REPLACED} in place of the value of the field
 * named {@link #FIELD}, every other value unchanged; and it records every
 * field it is asked whether the caller may list by, and refuses the names it
 * was armed with (REA-0027 D26). Armed with an action, it runs it once while
 * it is asked whether the caller may list by a field, before it answers: in a
 * thread of its own, so in transactions of its own, and waits until the
 * action has ended, so what the action wrote is committed when the question
 * is answered.
 *
 * <p>An alternative without a priority, enabled only by the profiles of
 * {@link ReplaceablePartsIT}, {@link ReadFilterSeamProfile} and
 * {@link DeliveriesFilterSeamIT} (REA-0026 D26).
 */
@Alternative
@ApplicationScoped
public class ReplacedReadFilter implements ControlFieldReadFilter {

    /** The field whose value the double replaces. */
    static final String FIELD = "amount";

    /** What the double answers in place of a value of {@link #FIELD}. */
    static final String REPLACED = "zz-replaced-by-the-filter";

    /**
     * One value the double was asked to filter.
     *
     * @param caller the subject of the facts it was told
     * @param rights the names of the rights of the facts it was told
     */
    record Call(String field, String type, boolean many, String caller, Set<String> rights,
                Object value) {
    }

    /**
     * One field the double was asked whether the caller may list by.
     *
     * @param types  the type of each declaration it was told, in their order
     * @param caller the subject of the facts it was told
     * @param rights the names of the rights of the facts it was told
     */
    record Listing(String field, List<String> types, String caller, Set<String> rights) {
    }

    private final List<Call> calls = new CopyOnWriteArrayList<>();
    private final List<Listing> listings = new CopyOnWriteArrayList<>();
    private final Set<String> refused = ConcurrentHashMap.newKeySet();
    private final AtomicReference<Runnable> during = new AtomicReference<>();

    @Override
    public Object answered(ControlField field, CallerFacts caller, Object value) {
        calls.add(new Call(field.name(), field.type(), field.many(), caller.subject(),
            caller.rights(), value));
        return FIELD.equals(field.name()) ? REPLACED : value;
    }

    @Override
    public boolean listable(List<ControlField> declarations, CallerFacts caller) {
        String name = declarations.get(0).name();
        listings.add(new Listing(name, declarations.stream().map(ControlField::type).toList(),
            caller.subject(), caller.rights()));
        Runnable action = during.getAndSet(null);
        if (action != null) {
            runApart(action);
        }
        return !refused.contains(name);
    }

    /**
     * Runs an action in a thread of its own and waits until it has ended; a
     * failure of the action fails the question, so the call that asked it.
     */
    private static void runApart(Runnable action) {
        AtomicReference<Throwable> failed = new AtomicReference<>();
        AtomicBoolean ended = new AtomicBoolean();
        Thread apart = new Thread(() -> {
            try {
                action.run();
                ended.set(true);
            } catch (RuntimeException | AssertionError failure) {
                failed.set(failure);
            }
        }, "read-filter-double-action");
        apart.start();
        try {
            apart.join(TimeUnit.MINUTES.toMillis(2));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("interrupted while the action ran", interrupted);
        }
        if (apart.isAlive()) {
            throw new IllegalStateException("the action did not end");
        }
        if (failed.get() != null) {
            throw new IllegalStateException("the action failed", failed.get());
        }
        if (!ended.get()) {
            throw new IllegalStateException("the action ended without completing");
        }
    }

    /**
     * Runs the action given once, the next time the double is asked whether
     * the caller may list by a field, before it answers.
     */
    void during(Runnable action) {
        during.set(action);
    }

    /** Lets no caller list by the fields named. */
    void refuse(String... names) {
        refused.addAll(List.of(names));
    }

    /** Every value asked about since the last reset, in the order asked. */
    List<Call> calls() {
        return List.copyOf(calls);
    }

    /** Every field asked about for a listing since the last reset, in the order asked. */
    List<Listing> listings() {
        return List.copyOf(listings);
    }

    /** Forgets the calls and an action not yet run, and lets every field be listed by again. */
    void reset() {
        calls.clear();
        listings.clear();
        refused.clear();
        during.set(null);
    }
}
