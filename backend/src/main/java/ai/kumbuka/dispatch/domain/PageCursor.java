/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import org.jspecify.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Where a listing continues: the listing it belongs to and the last object its
 * page handed out.
 *
 * <h2>Form, versions {@code v1} and {@code v2}</h2>
 *
 * Nine fields separated by {@code |}, base64url-encoded without padding:
 * the version, the scope mark, the selector, the filter fingerprint, the sort,
 * the direction, and three fields of the position of the last object. In
 * {@code v1}, the form of a sort by the address or by the instant of
 * creation, they are the number, the sub and the instant of creation of the
 * last object; in {@code v2}, the form of a sort of instances by a control
 * field, they are the number of the last instance, whether it was listed with
 * a value of the field or among the instances without one, and that value (D41,
 * D42). No signature and no secret: the cursor is opaque by convention, not by
 * cryptography, and what it carries is checked against the call it arrives
 * with, never trusted.
 *
 * <h2>What binds it</h2>
 *
 * A cursor continues one listing and no other: the same scope, selector,
 * filter, sort and direction. One that arrives with a different call is
 * refused as foreign rather than read as a position in another list, which
 * would answer a page that skips or repeats objects without a word. The scope
 * is carried as a mark of its technical identity rather than its name, so a
 * cursor of one tenant does not continue a listing of another tenant's scope
 * of the same name, and the identity itself does not reach the caller.
 *
 * <p>All three sort values of the last object travel, whatever the sort: they
 * are the keyset the next page starts after.
 *
 * @param binding  the listing the cursor belongs to
 * @param position the last object of a page sorted by the address or by
 *                 creation; absent on a cursor of a sort by a control field
 * @param field    the last instance of a page sorted by a control field;
 *                 absent on every other cursor
 */
public record PageCursor(Binding binding, @Nullable Position position,
                         @Nullable FieldPosition field) {

    /** The version of a sort by the address or by creation. */
    static final String VERSION = "v1";

    /** The version of a sort of instances by a control field. */
    static final String FIELD_VERSION = "v2";

    private static final String SEPARATOR = "|";
    private static final int FIELDS = 9;
    private static final int MARK_LENGTH = 16;

    /** The name of a control field a sort names, as the store's check holds it. */
    private static final Pattern FIELD_SORT = Pattern.compile(
        Pattern.quote(SortKey.FIELD_PREFIX) + "[a-z][a-z0-9_]{0,62}");

    /** The part of a page of a sort by a control field with a value of the field. */
    private static final String VALUED = "value";

    /** The part of a page of a sort by a control field without a value of the field. */
    private static final String UNVALUED = "none";

    /** The argument that carries a cursor, by its declared name. */
    static final String AFTER = "after";
    private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder DECODER = Base64.getUrlDecoder();

    /**
     * The listing a cursor belongs to.
     *
     * @param scope     the mark of the scope's technical identity
     * @param selector  the bracket kind
     * @param filter    the fingerprint of the filter
     * @param sort      the sort as the wire names it: {@code id}, {@code
     *                  created_at} or {@code fields.<name>}
     * @param direction the direction of the sort
     */
    public record Binding(String scope, String selector, String filter, String sort,
                          SortKey.Direction direction) {

        public Binding {
            Objects.requireNonNull(scope, "scope");
            Objects.requireNonNull(selector, "selector");
            Objects.requireNonNull(filter, "filter");
            Objects.requireNonNull(sort, "sort");
            Objects.requireNonNull(direction, "direction");
        }

        /**
         * The listing a call asks for, sorted by the address or by creation.
         *
         * @param filter the canonical text of the call's filter, of which only
         *               the fingerprint travels
         */
        public static Binding of(UUID scopeId, String selector, String filter,
                                 PageRequest page) {
            return of(scopeId, selector, filter, page, null);
        }

        /**
         * The listing a call asks for.
         *
         * @param filter the canonical text of the call's filter, of which only
         *               the fingerprint travels
         * @param field  the control field a listing of instances is sorted by;
         *               absent for every other sort
         */
        public static Binding of(UUID scopeId, String selector, String filter,
                                 PageRequest page, @Nullable String field) {
            String sort = field == null ? page.sort().wireName() : SortKey.FIELD_PREFIX + field;
            return new Binding(mark(scopeId.toString()), selector, mark(filter), sort,
                page.direction());
        }

        /**
         * What differs from another binding, as the declared arguments of a
         * listing that carry it, in a fixed order: every filter argument for a
         * filter that differs, since its fingerprint does not say which.
         */
        List<String> differences(Binding other, List<String> filters) {
            List<String> differ = new ArrayList<>();
            if (!scope.equals(other.scope)) {
                differ.add("scope");
            }
            if (!selector.equals(other.selector)) {
                differ.add("selector");
            }
            if (!filter.equals(other.filter)) {
                differ.addAll(filters);
            }
            if (!sort.equals(other.sort)) {
                differ.add("sort");
            }
            if (direction != other.direction) {
                differ.add("direction");
            }
            return differ;
        }
    }

    /**
     * The sort values of the last object of a page sorted by the address or
     * by creation: what the next page starts after.
     *
     * @param number the number of the instance, of the type the store holds
     *               it in; of an act, its sequence
     */
    public record Position(long number, int sub, Instant createdAt) {

        public Position {
            Objects.requireNonNull(createdAt, "createdAt");
        }
    }

    /**
     * The sort values of the last instance of a page sorted by a control
     * field: what the next page starts after.
     *
     * @param number the number of the instance
     * @param value  the value of the field the instance was listed with, as
     *               text in the form of its type; absent where it was listed
     *               among the instances without a value of the field
     */
    public record FieldPosition(long number, @Nullable String value) {

        /** Whether the instance was listed with a value of the field. */
        public boolean valued() {
            return value != null;
        }
    }

    public PageCursor {
        Objects.requireNonNull(binding, "binding");
        if ((position == null) == (field == null)) {
            throw new IllegalArgumentException("a cursor carries one position");
        }
    }

    /** A cursor of a page sorted by the address or by creation. */
    public PageCursor(Binding binding, Position position) {
        this(binding, position, null);
    }

    /** A cursor of a page of instances sorted by a control field. */
    public PageCursor(Binding binding, FieldPosition field) {
        this(binding, null, field);
    }

    /** The cursor as it travels. */
    public String encode() {
        String plain;
        if (field != null) {
            plain = String.join(SEPARATOR, FIELD_VERSION, binding.scope, binding.selector,
                binding.filter, binding.sort, binding.direction.wireName(),
                String.valueOf(field.number), field.valued() ? VALUED : UNVALUED,
                field.valued() ? field.value : "");
        } else {
            Position at = Objects.requireNonNull(position);
            plain = String.join(SEPARATOR, VERSION, binding.scope, binding.selector,
                binding.filter, binding.sort, binding.direction.wireName(),
                String.valueOf(at.number), String.valueOf(at.sub), at.createdAt.toString());
        }
        return ENCODER.encodeToString(plain.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Reads a cursor as a caller sent it.
     *
     * @throws DispatchException {@code CURSOR_MALFORMED} for anything this kernel
     *                           did not write, an earlier or later version included
     */
    public static PageCursor decode(String raw) {
        try {
            String plain = new String(DECODER.decode(raw), StandardCharsets.UTF_8);
            String[] f = plain.split("\\|", -1);
            if (f.length != FIELDS) {
                throw malformed();
            }
            if (VERSION.equals(f[0])) {
                return position(f);
            }
            if (FIELD_VERSION.equals(f[0])) {
                return field(f);
            }
            throw malformed();
        } catch (IllegalArgumentException | DateTimeParseException unreadable) {
            throw malformed();
        }
    }

    private static PageCursor position(String[] f) {
        if (!SortKey.wireNames().contains(f[4])) {
            throw malformed();
        }
        Binding binding = binding(f);
        long number = Long.parseLong(f[6]);
        int sub = Integer.parseInt(f[7]);
        if (number < 1 || sub < 0) {
            throw malformed();
        }
        return new PageCursor(binding, new Position(number, sub, Instant.parse(f[8])));
    }

    private static PageCursor field(String[] f) {
        if (!FIELD_SORT.matcher(f[4]).matches()) {
            throw malformed();
        }
        Binding binding = binding(f);
        long number = Long.parseLong(f[6]);
        if (number < 1) {
            throw malformed();
        }
        if (VALUED.equals(f[7]) && !f[8].isEmpty()) {
            return new PageCursor(binding, new FieldPosition(number, f[8]));
        }
        if (UNVALUED.equals(f[7]) && f[8].isEmpty()) {
            return new PageCursor(binding, new FieldPosition(number, null));
        }
        throw malformed();
    }

    private static Binding binding(String[] f) {
        Binding binding = new Binding(f[1], f[2], f[3], f[4], directionOf(f[5]));
        if (binding.scope.isEmpty() || binding.selector.isEmpty() || binding.filter.isEmpty()) {
            throw malformed();
        }
        return binding;
    }

    /**
     * The position this cursor continues from, where it belongs to the listing
     * {@code expected} describes, sorted by the address or by creation.
     *
     * @param filters the declared filter arguments of the listing, named where
     *                the filter differs
     * @throws DispatchException {@code CURSOR_FOREIGN}, naming what differs
     */
    public Position continuing(Binding expected, List<String> filters) {
        belongs(expected, filters);
        return Objects.requireNonNull(position,
            "a cursor of a sort by the address or by creation carries its position");
    }

    /**
     * The position this cursor continues from, where it belongs to the listing
     * {@code expected} describes, of instances sorted by a control field.
     *
     * @param filters the declared filter arguments of the listing, named where
     *                the filter differs
     * @throws DispatchException {@code CURSOR_FOREIGN}, naming what differs
     */
    public FieldPosition continuingField(Binding expected, List<String> filters) {
        belongs(expected, filters);
        return Objects.requireNonNull(field,
            "a cursor of a sort by a control field carries its position");
    }

    private void belongs(Binding expected, List<String> filters) {
        List<String> differ = binding.differences(expected, filters);
        if (!differ.isEmpty()) {
            throw new DispatchException(DispatchException.Reason.CURSOR_FOREIGN,
                "the cursor continues a listing with another " + String.join(", ", differ)
                    + " than the one asked for.",
                differ);
        }
    }

    private static SortKey.Direction directionOf(String wireName) {
        for (SortKey.Direction d : SortKey.Direction.values()) {
            if (d.wireName().equals(wireName)) {
                return d;
            }
        }
        throw malformed();
    }

    /**
     * The refusal names the argument and not the cursor sent: a refusal
     * repeats nothing the caller sent (DEC-0042, DEC-0043 R18).
     */
    static DispatchException malformed() {
        return new DispatchException(DispatchException.Reason.CURSOR_MALFORMED,
            "the cursor is not one this service handed out.", List.of(AFTER));
    }

    /** A short, stable, one-way mark of a value. */
    static String mark(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest(value.getBytes(StandardCharsets.UTF_8));
            return ENCODER.encodeToString(digest).substring(0, MARK_LENGTH);
        } catch (NoSuchAlgorithmException absent) {
            throw new IllegalStateException("SHA-256 is part of every Java platform", absent);
        }
    }
}
