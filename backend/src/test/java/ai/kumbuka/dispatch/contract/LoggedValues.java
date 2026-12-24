/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.contract;

import com.fasterxml.jackson.core.io.JsonStringEncoder;

import java.util.regex.Pattern;

/**
 * Whether a captured log line carries a value sent (REA-0026 S8): as the
 * JSON string it was sent in, or bare, the characters of the value with no
 * letter and no digit touching them on either side. So {@code P1W} is found
 * in {@code value P1W refused} and in {@code "P1W"}, and not in {@code
 * P1WX} or {@code xP1W}. A value of 12 characters or more is found wherever
 * it stands, touched or not, as the probe looked for it before.
 */
final class LoggedValues {

    private LoggedValues() {
    }

    /**
     * Whether the line carries the value: as a JSON string, bare, or, for a
     * value of 12 characters or more, anywhere.
     */
    static boolean carries(String line, String value) {
        return line.contains(json(value)) || bare(value).matcher(line).find()
            || value.length() >= 12 && line.contains(value);
    }

    /** The value as the JSON string that carries it, quotes included. */
    static String json(String value) {
        return "\"" + new String(JsonStringEncoder.getInstance().quoteAsString(value)) + "\"";
    }

    /** The value with no letter and no digit on either side of it. */
    private static Pattern bare(String value) {
        return Pattern.compile("(?<![\\p{L}\\p{N}])" + Pattern.quote(value)
            + "(?![\\p{L}\\p{N}])");
    }
}
