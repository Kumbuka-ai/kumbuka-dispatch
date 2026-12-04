/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * What a listing may be sorted by, and nothing else.
 *
 * <p>Two keys on both surfaces and for both objects: the address and the
 * instant of creation. The address sorts as the numbers it is made of, so
 * {@code 194.2} comes before {@code 194.18}; the instant of creation always
 * takes the address as its second key, so two objects created in the same
 * microsecond still stand in one order. A listing of instances sorts besides
 * by the value in force of one of its control fields, named {@code
 * fields.<name>}, with the address again as its last key (ADR-0049/C20, D41,
 * D42); which field is the listing's, and a key names none. Never the
 * technical identity: a UUID orders nothing a caller can name.
 */
public enum SortKey {

    /** {@code (number, sub)}, numerically. The default. */
    ID("id"),

    /** {@code created_at}, then {@code (number, sub)}. */
    CREATED_AT("created_at"),

    /**
     * The value in force of one control field of an instance, then its
     * number; an instance without a value for the field comes last in either
     * direction. Named on the wire with the field, {@code fields.<name>}.
     */
    FIELD("fields");

    /** The prefix of a sort by a control field on the wire. */
    public static final String FIELD_PREFIX = "fields.";

    private final String wireName;

    SortKey(String wireName) {
        this.wireName = wireName;
    }

    public String wireName() {
        return wireName;
    }

    /** Every key a caller names by itself, by its name on the wire. */
    public static List<String> wireNames() {
        return List.of(ID.wireName, CREATED_AT.wireName);
    }

    /**
     * The key a caller named, or {@link #ID} where it named none. A sort by a
     * control field is the listing's to read, with its field.
     *
     * @throws DispatchException {@code SORT_UNDECLARED} for a key not declared,
     *                           naming the argument {@code sort} and not the key
     */
    public static SortKey of(@Nullable String wireName) {
        if (wireName == null) {
            return ID;
        }
        for (SortKey key : List.of(ID, CREATED_AT)) {
            if (key.wireName.equals(wireName)) {
                return key;
            }
        }
        throw new DispatchException(DispatchException.Reason.SORT_UNDECLARED,
            "a listing sorts by " + String.join(", ", wireNames())
                + " and by nothing else.", List.of("sort"));
    }

    /** The direction of a sort. */
    public enum Direction {
        ASC("asc"),
        DESC("desc");

        private final String wireName;

        Direction(String wireName) {
            this.wireName = wireName;
        }

        public String wireName() {
            return wireName;
        }

        /** Every direction, by its name on the wire. */
        public static List<String> wireNames() {
            return java.util.Arrays.stream(values()).map(Direction::wireName).toList();
        }

        /** The direction a caller named, or {@link #ASC} where it named none. */
        public static Direction of(@Nullable String wireName) {
            if (wireName == null) {
                return ASC;
            }
            for (Direction d : values()) {
                if (d.wireName.equals(wireName)) {
                    return d;
                }
            }
            throw new DispatchException(DispatchException.Reason.SORT_UNDECLARED,
                "a listing sorts " + String.join(" or ", wireNames()) + ".",
                List.of("direction"));
        }
    }
}
