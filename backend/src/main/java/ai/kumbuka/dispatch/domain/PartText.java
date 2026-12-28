/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

/**
 * The form of a text a replaceable part hands the core to answer to a caller
 * (REA-0029 D19 (2), (3)): the reason it refuses a call it added, the detail
 * of a source it names in the trace. One to a given number of characters,
 * counted as code points, and no control character. A text outside it is a
 * defect of the part, which the core answers as one, never with the text.
 */
public final class PartText {

    private PartText() {
    }

    /**
     * Whether a text has the form: 1 to {@code max} characters, none of them
     * a control character (Unicode category Cc).
     */
    public static boolean holds(String text, int max) {
        int length = text.codePointCount(0, text.length());
        return length >= 1 && length <= max
            && text.codePoints().noneMatch(Character::isISOControl);
    }
}
