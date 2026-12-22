/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import org.jspecify.annotations.Nullable;

import java.util.Objects;

/**
 * The answer of the part that admits a take-up (REA-0029 D12 (2)): admitted,
 * hidden or refused, and for the two that refuse a reason of at most {@value
 * #REASON_MAX} characters.
 *
 * <p>The reason is recorded with the act {@code take_up_refused} and never
 * answered to the caller, nor written to a log line; {@link #toString} names
 * whether there is one, never the text, so a record that holds a decision does
 * not carry it into a line either. That the reason names no task and no
 * content of a tenant, and says why in the words of the part that decided, is
 * the duty of the build that replaces the part: the core checks that it is
 * there and how long it is, and nothing else.
 *
 * @param outcome what the part decided
 * @param reason  why the take-up is hidden or refused, 1 to {@value
 *                #REASON_MAX} characters; absent where it is admitted
 */
public record TakeUpDecision(Outcome outcome, @Nullable String reason) {

    /** The most characters a reason holds, as the store checks it. */
    public static final int REASON_MAX = 500;

    private static final TakeUpDecision ADMITTED = new TakeUpDecision(Outcome.ADMITTED, null);

    /** What the part decided. */
    public enum Outcome {

        /** The take-up goes ahead. */
        ADMITTED,

        /** The task answers the caller as one the scope does not hold. */
        HIDDEN,

        /** The take-up is refused as one this caller may not make. */
        REFUSED
    }

    public TakeUpDecision {
        Objects.requireNonNull(outcome, "outcome");
        if ((outcome == Outcome.ADMITTED) != (reason == null)) {
            throw new IllegalArgumentException("a reason goes with a hidden or a refused "
                + "take-up, and with no other");
        }
        if (reason != null && (reason.isEmpty() || reason.length() > REASON_MAX)) {
            throw new IllegalArgumentException("a reason holds 1 to " + REASON_MAX
                + " characters");
        }
    }

    /** The take-up goes ahead. */
    public static TakeUpDecision admitted() {
        return ADMITTED;
    }

    /** The task answers the caller as one the scope does not hold, for the reason given. */
    public static TakeUpDecision hidden(String reason) {
        return new TakeUpDecision(Outcome.HIDDEN, reason);
    }

    /** The take-up is refused as one this caller may not make, for the reason given. */
    public static TakeUpDecision refused(String reason) {
        return new TakeUpDecision(Outcome.REFUSED, reason);
    }

    /** Whether the take-up goes ahead. */
    public boolean admits() {
        return outcome == Outcome.ADMITTED;
    }

    /** The outcome and whether a reason is there; never the reason. */
    @Override
    public String toString() {
        return "TakeUpDecision[outcome=" + outcome + ", reason="
            + (reason == null ? "absent" : "present") + "]";
    }
}
