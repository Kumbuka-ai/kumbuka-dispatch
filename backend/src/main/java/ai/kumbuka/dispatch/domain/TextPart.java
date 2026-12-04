/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/**
 * The parts of the texts a read names (D19, D39): a task carries all five,
 * an instance {@link #INPUT} and {@link #RETURN} alone.
 */
public enum TextPart {

    /** The commission, or the draft, with the text of each criterion. */
    DISPATCH,

    /** The return in force: of a task its delivery, of an instance its closing's. */
    RETURN,

    /** The questions, answers, remarks and earlier returns of a task, in the order of the acts. */
    THREAD,

    /** The addenda to the texts of a task, in the order of the acts. */
    ADDENDA,

    /** The input text of an instance, which a task reads as its instance's (D19). */
    INPUT;

    /** The part as the wire names it. */
    public String wireName() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** Whether an instance carries the part. */
    public boolean ofAnInstance() {
        return this == INPUT || this == RETURN;
    }

    /** The part of this name on the wire; empty where there is none. */
    public static Optional<TextPart> of(String wireName) {
        return Arrays.stream(values()).filter(part -> part.wireName().equals(wireName))
            .findFirst();
    }
}
