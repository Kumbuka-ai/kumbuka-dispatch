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
 * A field value of an act, checked: the field it is written for, and the
 * tree the type check admitted for it (REA-0027 D7) -- a value for a field
 * not marked many, a list of values for one marked many, members for a field
 * that has members declared under it.
 *
 * @param field the field of the version the value is written for
 * @param tree  the value as the type check admitted it
 */
public record CheckedField(ControlField field, CheckedNode tree) {

    /** The one value of a field not marked many, where the tree is a value. */
    public TypedValue value() {
        if (field.many() || !(tree instanceof CheckedNode.Value one)) {
            throw new IllegalStateException("a field not marked many has one value");
        }
        return one.value();
    }

    /**
     * The typed values of a field without members: its one value, or every
     * element of its list in the order given, none for an empty list.
     */
    public List<TypedValue> values() {
        return switch (tree) {
            case CheckedNode.Value one -> List.of(one.value());
            case CheckedNode.Items items -> items.items().stream().map(CheckedField::flat).toList();
            case CheckedNode.Members ignored ->
                throw new IllegalStateException("a field with members has no flat values");
        };
    }

    private static TypedValue flat(CheckedNode item) {
        if (item instanceof CheckedNode.Value one) {
            return one.value();
        }
        throw new IllegalStateException("a list of values holds values");
    }
}
