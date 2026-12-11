/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import java.util.List;

/**
 * A field value of an act, checked and typed: the field it is written for,
 * and its typed values -- the one value of a field not marked many, every
 * element of the list of a field marked many in the order given, none for an
 * empty list.
 *
 * @param field  the field of the version the value is written for
 * @param values the typed values, in the order given
 */
public record CheckedField(ControlField field, List<TypedValue> values) {

    public CheckedField {
        values = List.copyOf(values);
    }

    /** The one value of a field not marked many. */
    public TypedValue value() {
        if (field.many() || values.size() != 1) {
            throw new IllegalStateException("a field not marked many has one value");
        }
        return values.get(0);
    }
}
