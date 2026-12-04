/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import org.jspecify.annotations.Nullable;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * What the plain tests of the transitions of a task share: the eleven
 * situations of a task, built from the rows the store holds through the
 * derivation of the state a reader is told ({@link EffectiveState}), the
 * callers that take part, and the calls the kernel offers a caller there
 * ({@link TaskCall}), by their names on the wire.
 *
 * <p>Every expectation stays with the test that uses this. Here stands only
 * what each situation is as the store holds it -- the stored state, the hold
 * reason, the holdings with the end of their youngest lease, and whether a
 * deferral runs -- and, written from the catalogue "Transitions of a task" and
 * D27, whether the executor H holds the task there: while its lease runs, while
 * the task waits on hold and is not parked, and while it is delivered; never
 * after a lapse, never on a parked task.
 */
final class MatrixSituations {

    /** The instant every situation is decided at. */
    static final Instant NOW = Instant.parse("2026-12-03T08:00:00Z");

    /** The commissioner: what the console's realm role stands for, of the calls on a task. */
    static final Actor C = new Actor("commissioner-c", DispatchPermission.TASK_COMMISSION,
        DispatchPermission.TASK_DECIDE, DispatchPermission.TASK_CONFIRM,
        DispatchPermission.TASK_WITHDRAW);

    /** The executor that holds or held the task. */
    static final Actor H = new Actor("executor-h", DispatchPermission.TASK_EXECUTE);

    /** Another executor, that never held it. */
    static final Actor K = new Actor("executor-k", DispatchPermission.TASK_EXECUTE);

    /** H's identity, holding the permissions of both roles: the person who works alone. */
    static final Actor D = new Actor("executor-h", DispatchPermission.TASK_COMMISSION,
        DispatchPermission.TASK_DECIDE, DispatchPermission.TASK_CONFIRM,
        DispatchPermission.TASK_WITHDRAW, DispatchPermission.TASK_EXECUTE);

    /** The fifteen transitions of the catalogue "Transitions of a task", in its order. */
    static final List<String> TRANSITIONS = List.of("send", "claim", "release", "defer",
        "renew", "ask", "answer", "hold", "resume", "deliver", "rework", "accept", "reject",
        "fail", "withdraw");

    /** The eleven situations, in the order of the matrices. */
    static final List<String> SITUATIONS = List.of("draft", "open", "deferred", "active",
        "lapsed", "asked", "waiting", "blocked", "parked", "delivered", "closed");

    private static final String ON_HOLD = "on_hold";
    private static final String ACTIVE = "active";

    private static final EffectiveState.Line RUNNING = new EffectiveState.Line(false,
        NOW.plus(Duration.ofMinutes(10)));
    private static final EffectiveState.Line LAPSED = new EffectiveState.Line(false,
        NOW.minus(Duration.ofMinutes(1)));
    private static final EffectiveState.Line WAITING = new EffectiveState.Line(false,
        NOW.minus(Duration.ofHours(1)));
    private static final EffectiveState.Line ENDED = new EffectiveState.Line(true,
        NOW.minus(Duration.ofHours(1)));

    /**
     * One situation as the store holds it.
     *
     * @param stored     the stored state
     * @param holdReason the stored hold reason
     * @param holdings   the task's holdings, oldest first
     * @param pending    whether a deferral runs until an instant that has not come
     * @param heldByH    whether H holds the task there
     */
    record Stored(String stored, @Nullable String holdReason, List<EffectiveState.Line> holdings,
                  boolean pending, boolean heldByH) {
    }

    private static final Map<String, Stored> STORED = Map.ofEntries(
        Map.entry("draft", new Stored("draft", null, List.of(), false, false)),
        Map.entry("open", new Stored("open", null, List.of(), false, false)),
        Map.entry("deferred", new Stored("open", null, List.of(ENDED), true, false)),
        Map.entry(ACTIVE, new Stored(ACTIVE, null, List.of(RUNNING), false, true)),
        Map.entry("lapsed", new Stored(ACTIVE, null, List.of(LAPSED), false, false)),
        Map.entry("asked", new Stored(ON_HOLD, "question", List.of(WAITING), false, true)),
        Map.entry("waiting", new Stored(ON_HOLD, "dependency", List.of(WAITING), false, true)),
        Map.entry("blocked", new Stored(ON_HOLD, "external", List.of(WAITING), false, true)),
        Map.entry("parked", new Stored(ACTIVE, null, List.of(LAPSED, LAPSED, LAPSED), false,
            false)),
        Map.entry("delivered", new Stored("delivered", null, List.of(WAITING), false, true)),
        Map.entry("closed", new Stored("closed", null, List.of(ENDED), false, false)));

    private MatrixSituations() {
    }

    /** A situation as the store holds it. */
    static Stored stored(String situation) {
        Stored stored = STORED.get(situation);
        if (stored == null) {
            throw new IllegalArgumentException("no such situation: " + situation);
        }
        return stored;
    }

    /** The state a reader is told in a situation, at {@link #NOW}. */
    static EffectiveState state(String situation) {
        Stored stored = stored(situation);
        return EffectiveState.of(stored.stored(), stored.holdReason(), false, stored.holdings(),
            NOW);
    }

    /**
     * The transitions the kernel offers a caller in a situation, by their
     * names on the wire, in the kernel's order. The caller holds the task
     * where H does and it is H's identity; the commissioner's part beside its
     * permissions opens no transition.
     */
    static List<String> offered(String situation, Actor caller) {
        Stored stored = stored(situation);
        EffectiveState state = state(situation);
        boolean holder = stored.heldByH() && H.subject().equals(caller.subject());
        return TaskCall.openTo(caller, state.state(), state.holdReason(),
                new TaskCall.Part(holder, false), stored.pending()).stream()
            .map(call -> call.name().toLowerCase(Locale.ROOT))
            .filter(TRANSITIONS::contains)
            .toList();
    }
}
