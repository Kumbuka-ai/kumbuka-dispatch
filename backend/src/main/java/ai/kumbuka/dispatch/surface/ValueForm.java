/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * A form a build may answer in place of the value of a control field
 * (REA-0027 D29 (2)), as the declaration carries it: the JSON object answered
 * in place of the value, and what it says. The core names none.
 *
 * @param form the object answered in place of a value, by its members in their order
 * @param text what the form says to a reader of an answer
 */
public record ValueForm(Map<String, Object> form, Supplier<String> text) {

    public ValueForm {
        form = Collections.unmodifiableMap(new LinkedHashMap<>(form));
    }

    /** What the form says to a reader of an answer. */
    public String description() {
        return text.get();
    }
}
