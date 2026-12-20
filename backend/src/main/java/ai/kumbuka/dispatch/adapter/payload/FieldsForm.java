/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.adapter.payload;

import ai.kumbuka.dispatch.domain.TaskAddress;
import ai.kumbuka.dispatch.surface.AddressParser;
import ai.kumbuka.dispatch.surface.Argument;
import ai.kumbuka.dispatch.surface.ArgumentPath;
import ai.kumbuka.dispatch.surface.Form;
import ai.kumbuka.dispatch.surface.ProcessVerb;
import ai.kumbuka.dispatch.surface.Refusal;
import ai.kumbuka.dispatch.surface.SurfaceException;
import ai.kumbuka.dispatch.surface.VerbName;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * The members of {@code fields} of one call, read one by one in their forms:
 * the half of the form check of a call that stands under {@code fields}, for
 * {@link CallForm} and {@link DeliveryCallForm} alike (C1.2).
 *
 * <p>Every refusal names the declared path of the member and never a value
 * the caller sent (DEC-0043 R18, R19). JSON {@code null} is a member not sent
 * (C7.4).
 *
 * @param verb    the call whose fields these are
 * @param call    the call as the caller's surface names it
 * @param members the members that arrived with a value
 */
record FieldsForm(ProcessVerb verb, VerbName call, Map<String, Object> members) {

    /** The first instant the store keeps, as an instant a call names is bounded. */
    private static final Instant FIRST_INSTANT = Instant.parse("0001-01-01T00:00:00Z");

    /** The first instant past what the store keeps. */
    private static final Instant BOUND_INSTANT = Instant.parse("+294276-01-01T00:00:00Z");

    /** The written form of a calendar day: four digits of the year, two of month and day. */
    private static final Pattern DAY = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");

    /** A role a task is addressed to, as the store's check holds it (D16, V4). */
    private static final Pattern ROLE = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._-]{0,127}");

    /**
     * The members of {@code fields} that arrived with a value, after refusing
     * a {@code fields} that is no object and a member the call does not
     * declare there. An absent {@code fields} is an empty one, so that a
     * required member of it is refused as missing.
     */
    static FieldsForm read(ProcessVerb verb, VerbName call, Map<String, Object> present) {
        return read(verb, call, present, List.of());
    }

    /**
     * The members of {@code fields} that arrived with a value, as {@link
     * #read(ProcessVerb, VerbName, Map)} reads them, where a build adds the
     * members given to the call under {@code fields} (REA-0029 D10): each of
     * them is a declared member, and the refusal of an undeclared one lists
     * them after the call's own.
     *
     * @param added the members the build adds to the call, each under {@code fields}
     */
    static FieldsForm read(ProcessVerb verb, VerbName call, Map<String, Object> present,
                           List<Argument> added) {
        Object raw = present.get(Argument.FIELDS);
        Map<String, Object> members = new LinkedHashMap<>();
        if (raw != null) {
            if (!(raw instanceof Map<?, ?> map)) {
                throw new SurfaceException(Refusal.argumentInvalid(call, ArgumentPath.FIELDS,
                    Form.FIELDS_OBJECT));
            }
            for (Map.Entry<?, ?> member : map.entrySet()) {
                if (member.getValue() == null) {
                    continue;
                }
                String name = String.valueOf(member.getKey());
                if (verb.field(name).isEmpty()
                        && added.stream().noneMatch(argument -> argument.name().equals(name))) {
                    List<Argument> accepts = new ArrayList<>(verb.fieldArguments());
                    accepts.addAll(added);
                    throw new SurfaceException(Refusal.argumentUnknown(call, true,
                        ArgumentPath.of(accepts)));
                }
                members.put(name, member.getValue());
            }
        }
        return new FieldsForm(verb, call, members);
    }

    /**
     * The members a build adds that arrived, by their declared names, in the
     * order the build declares them, unread (REA-0029 D10); empty where none
     * arrived.
     *
     * @param added the members the build adds, as {@link #read(ProcessVerb,
     *              VerbName, Map, List)} took them
     */
    Map<String, Object> added(List<Argument> added) {
        Map<String, Object> arrived = new LinkedHashMap<>();
        for (Argument member : added) {
            Object value = members.get(member.name());
            if (value != null) {
                arrived.put(member.name(), value);
            }
        }
        return arrived;
    }

    /** A required string. */
    String text(String name) {
        ArgumentPath path = ArgumentPath.of(verb.declaredField(name));
        String text = optionalText(name);
        if (text == null) {
            throw new SurfaceException(Refusal.argumentMissing(call, path));
        }
        return text;
    }

    /** A required string of at least one character. */
    String filled(String name) {
        String text = text(name);
        requireCharacter(name, text);
        return text;
    }

    /** An optional string of at least one character; absent where none arrived. */
    @Nullable String optionalFilled(String name) {
        String text = optionalText(name);
        if (text != null) {
            requireCharacter(name, text);
        }
        return text;
    }

    private void requireCharacter(String name, String text) {
        if (text.isEmpty()) {
            throw new SurfaceException(Refusal.argumentInvalid(call,
                ArgumentPath.of(verb.declaredField(name)), Form.TEXT_EMPTY));
        }
    }

    /** An optional string; absent where none arrived. */
    @Nullable String optionalText(String name) {
        Object value = members.get(name);
        if (value == null) {
            return null;
        }
        if (!(value instanceof String text)) {
            throw new SurfaceException(Refusal.argumentInvalid(call,
                ArgumentPath.of(verb.declaredField(name)), Form.STRING));
        }
        return text;
    }

    /** A required value of a closed set. */
    String oneOf(String name) {
        String value = optionalOneOf(name);
        if (value == null) {
            throw new SurfaceException(Refusal.argumentMissing(call,
                ArgumentPath.of(verb.declaredField(name))));
        }
        return value;
    }

    /** An optional value of a closed set; absent where none arrived. */
    @Nullable String optionalOneOf(String name) {
        Argument argument = verb.declaredField(name);
        String value = optionalText(name);
        if (value != null && !argument.valueNames().contains(value)) {
            throw new SurfaceException(Refusal.argumentInvalid(call,
                ArgumentPath.of(argument), Form.ONE_OF));
        }
        return value;
    }

    /** A list of strings, each obeying the argument's pattern; empty where none arrived. */
    List<String> list(String name) {
        Argument argument = verb.declaredField(name);
        Object value = members.get(name);
        if (value == null) {
            return List.of();
        }
        if (!(value instanceof List<?> list)) {
            throw new SurfaceException(Refusal.argumentInvalid(call,
                ArgumentPath.of(argument), Form.LIST_OF_STRINGS));
        }
        Pattern element = Pattern.compile(String.valueOf(argument.itemPattern()));
        List<String> read = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            if (!(list.get(i) instanceof String text) || !element.matcher(text).find()) {
                throw new SurfaceException(Refusal.argumentInvalid(call,
                    ArgumentPath.of(argument, i), Form.LIST_OF_STRINGS));
            }
            read.add(text);
        }
        return List.copyOf(read);
    }

    /** An object of the caller's own keys; empty where none arrived. */
    Map<String, Object> object(String name) {
        Map<String, Object> read = optionalObject(name);
        return read == null ? Map.of() : read;
    }

    /** An object of the caller's own keys; absent where none arrived. */
    @Nullable Map<String, Object> optionalObject(String name) {
        Object value = members.get(name);
        if (value == null) {
            return null;
        }
        if (!(value instanceof Map<?, ?> map)) {
            throw new SurfaceException(Refusal.argumentInvalid(call,
                ArgumentPath.of(verb.declaredField(name)), Form.OBJECT));
        }
        Map<String, Object> read = new LinkedHashMap<>();
        map.forEach((key, member) -> read.put(String.valueOf(key), member));
        return read;
    }

    /** An optional flag; false where none arrived. */
    boolean flag(String name) {
        Object value = members.get(name);
        if (value == null) {
            return false;
        }
        if (!(value instanceof Boolean flag)) {
            throw new SurfaceException(Refusal.argumentInvalid(call,
                ArgumentPath.of(verb.declaredField(name)), Form.BOOLEAN));
        }
        return flag;
    }

    /** A list of strings in the argument's pattern; absent where none arrived. */
    @Nullable List<String> optionalList(String name) {
        return has(name) ? list(name) : null;
    }

    /** Whether the member arrived with a value. */
    boolean has(String name) {
        return members.get(name) != null;
    }

    /** The role a task is addressed to, in the form the store holds; absent where none arrived. */
    @Nullable String apparatus() {
        String role = optionalText("apparatus");
        if (role != null && !ROLE.matcher(role).matches()) {
            throw new SurfaceException(Refusal.argumentInvalid(call,
                ArgumentPath.of(verb.declaredField("apparatus")), Form.APPARATUS));
        }
        return role;
    }

    /**
     * A required instant: ISO-8601 with its offset, from the year 1 up to
     * the year 294276, the range the store keeps.
     */
    Instant instant(String name) {
        ArgumentPath path = ArgumentPath.of(verb.declaredField(name));
        String text = text(name);
        Instant instant;
        try {
            instant = OffsetDateTime.parse(text).toInstant();
        } catch (DateTimeParseException unreadable) {
            throw new SurfaceException(Refusal.argumentInvalid(call, path, Form.INSTANT));
        }
        if (instant.isBefore(FIRST_INSTANT) || !instant.isBefore(BOUND_INSTANT)) {
            throw new SurfaceException(Refusal.argumentInvalid(call, path,
                Form.INSTANT_RANGE));
        }
        return instant;
    }

    /**
     * An optional calendar day, written {@code YYYY-MM-DD} from 0001-01-01 to
     * 9999-12-31 (D47); absent where none arrived.
     */
    @Nullable LocalDate optionalDate(String name) {
        String text = optionalText(name);
        if (text == null) {
            return null;
        }
        return day(text).orElseThrow(() -> new SurfaceException(
            Refusal.argumentInvalid(call, ArgumentPath.of(verb.declaredField(name)), Form.DATE)));
    }

    /**
     * A calendar day in its one written form, {@code YYYY-MM-DD}, from
     * 0001-01-01 to 9999-12-31, a day the calendar has; empty for every other
     * text, a day such as 2026-02-30 among them.
     */
    static Optional<LocalDate> day(String text) {
        if (!DAY.matcher(text).matches()) {
            return Optional.empty();
        }
        try {
            LocalDate day = LocalDate.parse(text);
            return day.getYear() >= 1 ? Optional.of(day) : Optional.empty();
        } catch (DateTimeParseException notADay) {
            return Optional.empty();
        }
    }

    /** The complete address of a task; absent where none arrived. */
    @Nullable TaskAddress task(String name) {
        String text = optionalText(name);
        if (text == null) {
            return null;
        }
        return AddressParser.taskOf(text).orElseThrow(() ->
            new SurfaceException(Refusal.argumentInvalid(call,
                ArgumentPath.of(verb.declaredField(name)), Form.ADDRESS)));
    }
}
