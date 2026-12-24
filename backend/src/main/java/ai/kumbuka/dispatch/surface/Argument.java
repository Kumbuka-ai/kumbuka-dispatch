/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * One argument of one call, and where it travels.
 *
 * <p>The placement is the part that is easy to read as decoration and is not.
 * DEC-0040 puts what the call <em>writes</em> under {@code fields} and what
 * chooses the target or carries the transport at the top level (concept
 * section 3.1). The split is what lets a caller see, from the shape of its own
 * call, which half of it lands in the task — and it is what lets the schema be
 * closed at both levels instead of only the outer one, which is how {@code
 * draft} once reached the service and was dropped.
 *
 * @param name        the argument's name on the wire
 * @param type        its JSON Schema type
 * @param required    whether the call refuses without it
 * @param placement   top level, or nested under {@code fields}
 * @param text        what it is: a reference to its text in {@code
 *                    messages/argument.properties}, read when the text is
 *                    needed and never when the declaration is built
 * @param itemPattern for an {@link #ARRAY} argument, the regular expression
 *                    every element obeys, and for a {@link #STRING} argument
 *                    whose values are open beyond those it names, the one its
 *                    value obeys; absent for every other argument. It travels into the
 *                    published schema so a conforming client can refuse a
 *                    malformed element before sending it; the surface enforces
 *                    the same rule
 * @param values      the closed set of values a {@link #STRING} argument takes,
 *                    each with what it means, or empty where it takes any
 *                    string. Published as the schema's {@code enum} and
 *                    enforced by the surface
 * @param fallback    the value an optional argument takes when it is left out
 *                    or sent as {@code null} (DEC-0043 R17), as the
 *                    declaration publishes it; absent for a required argument
 * @param elements    for an {@link #ARRAY} argument whose elements are objects,
 *                    the members of an element (REA-0010 D35, C5.4), published
 *                    as {@code items}; absent for every other argument
 */
public record Argument(String name, String type, boolean required, Placement placement,
                       Supplier<String> text, @Nullable String itemPattern, List<Value> values,
                       @Nullable String fallback, @Nullable Elements elements) {

    /**
     * The members of each element of a list of objects, and the fewest
     * elements the list holds where it is bounded below (D35). A member has
     * the form of an argument without a placement of its own: it stands where
     * its list stands. A member that is itself a list of objects carries its
     * elements again.
     *
     * @param members  the members of an element, in their declared order
     * @param minItems the fewest elements the list holds; absent where the
     *                 declaration names no such bound as a member
     */
    public record Elements(List<Argument> members, @Nullable Integer minItems) {

        public Elements {
            members = List.copyOf(members);
        }

        /** The declared member of this name; a defect where there is none. */
        public Argument member(String name) {
            return members.stream().filter(m -> m.name().equals(name)).findFirst()
                .orElseThrow(() -> new IllegalStateException("no member " + name));
        }
    }

    /**
     * One value of a closed set, and what choosing it means.
     *
     * @param name the value on the wire
     * @param text what the value selects, in {@code messages/value.properties}
     */
    public record Value(String name, Supplier<String> text) {

        /** What the value selects, from its bundle. */
        public String description() {
            return text.get();
        }
    }

    /** What the argument is, from its bundle. */
    public String description() {
        return text.get();
    }

    /**
     * The JSON Schema type of nearly every argument: an address, a receipt and
     * a conflict token are opaque to the caller, and a typed shape would
     * invite it to construct one.
     */
    public static final String STRING = "string";

    /** A list: of strings, the references of a start, or of objects, the questions of an ask. */
    public static final String ARRAY = "array";

    /** An object of the caller's own keys: free fields, or the values of a start. */
    public static final String OBJECT = "object";

    /** A yes or no: whether the bundle of an ask needs a person's answer. */
    public static final String BOOLEAN = "boolean";

    /** A whole number: the page bound of a listing. */
    public static final String INTEGER = "integer";

    /**
     * The fallback of an optional argument that sets nothing when it is left
     * out: the call proceeds as if the argument did not exist. Published as a
     * {@code default} of JSON {@code null}; the description says what the
     * call does then.
     */
    public static final String UNSET = "";

    /** The one nested object a call may carry, by the name DEC-0040 gives it. */
    public static final String FIELDS = "fields";

    /** Where an argument sits in the call. */
    public enum Placement {

        /**
         * Names the target, or carries a transport artefact: scope, selector,
         * address, parent, duration, receipt, conflict token, idempotency key,
         * confirmation, and the filters and page bound of a listing.
         */
        TOP,

        /**
         * Under {@code fields}: everything the call writes into the task.
         *
         * <p>Its own object rather than a naming convention at the top level,
         * because a nested object is a place a schema can be closed.
         */
        FIELDS
    }

    public Argument {
        values = List.copyOf(values);
        if (required && fallback != null) {
            throw new IllegalArgumentException(name + " is required and declares a fallback");
        }
        if (!required && fallback == null) {
            throw new IllegalArgumentException(name + " is optional and declares no fallback: "
                + "DEC-0043 R17 has every optional argument name the value it takes when left "
                + "out or sent as null");
        }
    }

    /** A required top-level argument. */
    public static Argument top(String name, String type, Supplier<String> description) {
        return new Argument(name, type, true, Placement.TOP, description, null, List.of(),
            null, null);
    }

    /** An optional top-level argument and the value it takes when left out or null. */
    public static Argument top(String name, String type, String fallback,
                               Supplier<String> description) {
        return new Argument(name, type, false, Placement.TOP, description, null, List.of(),
            fallback, null);
    }

    /** A required argument under {@code fields}. */
    public static Argument field(String name, String type, Supplier<String> description) {
        return new Argument(name, type, true, Placement.FIELDS, description, null, List.of(),
            null, null);
    }

    /** An optional argument under {@code fields} and the value it takes when left out or null. */
    public static Argument field(String name, String type, String fallback,
                                 Supplier<String> description) {
        return new Argument(name, type, false, Placement.FIELDS, description, null, List.of(),
            fallback, null);
    }

    /**
     * A required list of objects under {@code fields}, each element with the
     * members given: the questions of an ask (D35).
     */
    public static Argument fieldObjects(String name, List<Argument> members,
                                        Supplier<String> description) {
        return new Argument(name, ARRAY, true, Placement.FIELDS, description, null, List.of(),
            null, new Elements(members, null));
    }

    /**
     * An optional list of objects under {@code fields}, each element with the
     * members given, and without a value it takes when left out, which its
     * description names: the entries of an answer (D35, D36).
     */
    public static Argument optionalFieldObjects(String name, List<Argument> members,
                                                Supplier<String> description) {
        return new Argument(name, ARRAY, false, Placement.FIELDS, description, null, List.of(),
            UNSET, new Elements(members, null));
    }

    /**
     * A member of the elements of a list of objects; required, or optional
     * without a value it takes when left out, which its description names.
     */
    public static Argument member(String name, String type, boolean required,
                                  Supplier<String> description) {
        return new Argument(name, type, required, Placement.FIELDS, description, null,
            List.of(), required ? null : UNSET, null);
    }

    /**
     * An optional member and the value it takes when it is left out or sent
     * as null, declared as its {@code default}: the mark {@code many} of a
     * field of a schema, read as false when absent (REA-0026 D28).
     */
    public static Argument member(String name, String type, String fallback,
                                  Supplier<String> description) {
        return new Argument(name, type, false, Placement.FIELDS, description, null, List.of(),
            fallback, null);
    }

    /**
     * An optional member that is a list of objects again, with its own
     * members and no bound on its number of elements: the result contract of
     * an activity.
     */
    public static Argument memberObjects(String name, List<Argument> members,
                                         Supplier<String> description) {
        return new Argument(name, ARRAY, false, Placement.FIELDS, description, null, List.of(),
            UNSET, new Elements(members, null));
    }

    /**
     * An optional list of strings under {@code fields} whose elements take any
     * text; left out or null, the list is empty: the outcome labels of a
     * version.
     */
    public static Argument fieldStrings(String name, Supplier<String> description) {
        return new Argument(name, ARRAY, false, Placement.FIELDS, description, null, List.of(),
            UNSET, null);
    }

    /** A member that takes one of a closed set of values; required, or optional as above. */
    public static Argument memberOneOf(String name, boolean required, List<Value> values,
                                       Supplier<String> description) {
        return new Argument(name, STRING, required, Placement.FIELDS, description, null, values,
            required ? null : UNSET, null);
    }

    /**
     * An optional member that is a list of objects again, with its own
     * members and the fewest elements it holds: the options of a question.
     */
    public static Argument memberObjects(String name, int minItems, List<Argument> members,
                                         Supplier<String> description) {
        return new Argument(name, ARRAY, false, Placement.FIELDS, description, null, List.of(),
            UNSET, new Elements(members, minItems));
    }

    /** A required top-level list of strings, every element of which obeys one pattern. */
    public static Argument topList(String name, String itemPattern, Supplier<String> description) {
        return new Argument(name, ARRAY, true, Placement.TOP, description, itemPattern,
            List.of(), null, null);
    }

    /**
     * An optional top-level list of strings, every element of which obeys one
     * pattern, and the value it takes when left out or null.
     */
    public static Argument topList(String name, String itemPattern, String fallback,
                                   Supplier<String> description) {
        return new Argument(name, ARRAY, false, Placement.TOP, description, itemPattern,
            List.of(), fallback, null);
    }

    /**
     * The pattern of a path in {@code clear} (C7.7): one of the fields of a
     * draft an update may empty. The title of a task stays.
     */
    public static final String CLEAR_PATTERN =
        "^fields\\.(apparatus|activity|concerns|criteria|free_fields|text|due_date)$";

    /**
     * An optional list of strings under {@code fields}, every element of which
     * obeys one pattern; left out or null, the list is empty.
     */
    public static Argument fieldList(String name, String itemPattern,
                                     Supplier<String> description) {
        return new Argument(name, ARRAY, false, Placement.FIELDS, description, itemPattern,
            List.of(), UNSET, null);
    }

    /**
     * The pattern of a reference to an object outside the service: any text
     * with a character that is no white space. The service stores it and never
     * resolves it (D4, D12), so its form is the caller's.
     */
    public static final String REFERENCE_PATTERN = "\\S";

    /** A string that takes one of a closed set of values; fallback null where it is required. */
    public static Argument oneOf(String name, Placement placement, @Nullable String fallback,
                                 List<Value> values, Supplier<String> description) {
        return new Argument(name, STRING, fallback == null, placement, description, null,
            values, fallback, null);
    }

    /**
     * An optional top-level string that takes one of its named values or a
     * value of a form one of them names, such as {@code fields.<name>}: the
     * pattern every value obeys travels as its {@code item_pattern}, and the
     * tool schema carries the pattern and leaves the values open (C4.7); the
     * surface decides the rest in its check order.
     */
    public static Argument openOneOf(String name, String fallback, List<Value> values,
                                     String pattern, Supplier<String> description) {
        return new Argument(name, STRING, false, Placement.TOP, description, pattern, values,
            fallback, null);
    }

    /**
     * The pattern of the sort of a listing: the address, the instant of
     * creation, or a control field by its name (D41, D42).
     */
    public static final String SORT_PATTERN = "^(id|created_at|fields\\.[a-z][a-z0-9_]{0,62})$";

    /** One value of a closed set. */
    public static Value value(String name, Supplier<String> description) {
        return new Value(name, description);
    }

    /**
     * This list of objects with the members given added to its elements,
     * after the members it declares: the members a build adds to an entry
     * of {@code define} ({@link DefinitionMembers}).
     *
     * @throws IllegalStateException where this argument has no elements, or
     *                               where an added member repeats the name of
     *                               a member of its element
     */
    public Argument adding(List<Argument> added) {
        if (elements == null) {
            throw new IllegalStateException(name + " has no elements to add members to");
        }
        if (added.isEmpty()) {
            return this;
        }
        List<Argument> members = new ArrayList<>(elements.members());
        for (Argument member : added) {
            if (members.stream().anyMatch(declared -> declared.name().equals(member.name()))) {
                throw new IllegalStateException("an element of " + name
                    + " declares a member twice: " + member.name());
            }
            members.add(member);
        }
        return new Argument(name, type, required, placement, text, itemPattern, values,
            fallback, new Elements(members, elements.minItems()));
    }

    /**
     * This argument with the member of its elements named described by
     * another text, everything else as it stands; the description of an
     * entry's member that a build extends (REA-0027 D28 (3)).
     *
     * @throws IllegalStateException where its elements have no member of that name
     */
    public Argument describingMember(String member, Supplier<String> description) {
        if (elements == null) {
            throw new IllegalStateException(name + " has no elements to describe a member of");
        }
        Argument described = elements.member(member);
        List<Argument> members = elements.members().stream()
            .map(declared -> declared == described
                ? new Argument(declared.name(), declared.type(), declared.required(),
                    declared.placement(), description, declared.itemPattern(),
                    declared.values(), declared.fallback(), declared.elements())
                : declared)
            .toList();
        return new Argument(name, type, required, placement, text, itemPattern, values,
            fallback, new Elements(members, elements.minItems()));
    }

    /** The names of the closed set of values, in their declared order; empty where there is none. */
    public List<String> valueNames() {
        return values.stream().map(Value::name).toList();
    }

    public boolean isField() {
        return placement == Placement.FIELDS;
    }
}
