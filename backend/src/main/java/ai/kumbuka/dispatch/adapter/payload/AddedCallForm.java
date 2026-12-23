/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.adapter.payload;

import ai.kumbuka.dispatch.domain.IdempotencyKey;
import ai.kumbuka.dispatch.domain.InstanceAddress;
import ai.kumbuka.dispatch.surface.AddedCall;
import ai.kumbuka.dispatch.surface.Argument;
import ai.kumbuka.dispatch.surface.ArgumentPath;
import ai.kumbuka.dispatch.surface.Form;
import ai.kumbuka.dispatch.surface.Refusal;
import ai.kumbuka.dispatch.surface.Surface;
import ai.kumbuka.dispatch.surface.SurfaceException;
import ai.kumbuka.dispatch.surface.VerbName;
import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * The form check of a call a replaceable part added to an instance, against
 * its declaration (REA-0029 D12 (3); C1.2, C7.8), for both surfaces: the
 * check of every core call, read from the arguments the call declares.
 *
 * <p>At the top level the address of an instance and an idempotency key; an
 * argument the call does not declare is refused as {@code ARGUMENT_UNKNOWN}
 * with what the call accepts and never what arrived (DEC-0043 R4, R19). Under
 * {@code fields} each argument the part declares: one it does not declare is
 * refused alike, a required one that is missing as {@code ARGUMENT_MISSING},
 * and one of another type than its declaration as {@code ARGUMENT_INVALID},
 * by its path and never its value. JSON {@code null} is an argument not sent
 * (C7.4). Which forms a part may declare is held at the start of the service
 * ({@link ai.kumbuka.dispatch.surface.SurfaceDeclaration#requireServableAdded}).
 */
public final class AddedCallForm {

    private AddedCallForm() {
    }

    /**
     * The arguments of a call a part added, checked.
     *
     * @param call      the call, as the part declared it
     * @param address   the instance the call is made on
     * @param arguments the arguments under {@code fields} that arrived, by their
     *                  declared names
     * @param key       the caller's idempotency key, or none
     */
    public record Checked(AddedCall call, InstanceAddress address, Map<String, Object> arguments,
                          IdempotencyKey key) implements CallForm.InScope {

        public Checked {
            arguments = Collections.unmodifiableMap(new LinkedHashMap<>(arguments));
        }

        @Override
        public String scope() {
            return address.scope();
        }
    }

    /** Reads the arguments of a call a part added, or refuses their form. */
    public static Checked check(AddedCall call, Surface surface, Map<String, Object> given) {
        VerbName name = call.verbName(surface);
        Map<String, Object> present = CallForm.closed(call, name, given);
        InstanceAddress address = CallForm.address(call, name, present);
        IdempotencyKey key = IdempotencyKey.of(CallForm.idempotencyKey(call, name, present));
        return new Checked(call, address, fields(call, name, present), key);
    }

    /** The members of {@code fields} that arrived, each in the form its declaration names. */
    private static Map<String, Object> fields(AddedCall call, VerbName name,
                                              Map<String, Object> present) {
        Map<String, Object> members = arrived(call, name, present.get(Argument.FIELDS));
        for (Argument argument : call.fieldArguments()) {
            Object value = members.get(argument.name());
            if (value != null) {
                requireForm(name, argument, value);
            } else if (argument.required()) {
                throw new SurfaceException(Refusal.argumentMissing(name,
                    ArgumentPath.of(argument)));
            }
        }
        return members;
    }

    /**
     * The members of {@code fields} that arrived with a value, after refusing
     * a {@code fields} that is no object and a member the call does not
     * declare there; none where {@code fields} is absent.
     */
    private static Map<String, Object> arrived(AddedCall call, VerbName name,
                                               @Nullable Object raw) {
        Map<String, Object> members = new LinkedHashMap<>();
        if (raw == null) {
            return members;
        }
        if (!(raw instanceof Map<?, ?> map)) {
            throw new SurfaceException(Refusal.argumentInvalid(name, ArgumentPath.FIELDS,
                Form.FIELDS_OBJECT));
        }
        for (Map.Entry<?, ?> member : map.entrySet()) {
            String field = String.valueOf(member.getKey());
            if (member.getValue() != null && call.field(field).isEmpty()) {
                throw new SurfaceException(Refusal.argumentUnknown(name, true,
                    ArgumentPath.of(call.fieldArguments())));
            }
            if (member.getValue() != null) {
                members.put(field, member.getValue());
            }
        }
        return members;
    }

    /** Refuses a value of another form than the declaration of its argument names. */
    private static void requireForm(VerbName name, Argument argument, Object value) {
        ArgumentPath path = ArgumentPath.of(argument);
        switch (argument.type()) {
            case Argument.STRING -> {
                if (!(value instanceof String text)) {
                    throw new SurfaceException(Refusal.argumentInvalid(name, path, Form.STRING));
                }
                if (!argument.values().isEmpty() && !argument.valueNames().contains(text)) {
                    throw new SurfaceException(Refusal.argumentInvalid(name, path, Form.ONE_OF));
                }
            }
            case Argument.BOOLEAN -> {
                if (!(value instanceof Boolean)) {
                    throw new SurfaceException(Refusal.argumentInvalid(name, path, Form.BOOLEAN));
                }
            }
            case Argument.OBJECT -> {
                if (!(value instanceof Map<?, ?>)) {
                    throw new SurfaceException(Refusal.argumentInvalid(name, path, Form.OBJECT));
                }
            }
            case Argument.ARRAY -> requireTexts(name, argument, value);
            default -> throw new IllegalStateException(argument.name()
                + " is declared in a form the start of the service refuses");
        }
    }

    /** Refuses a list that is no list of texts, each in the pattern its declaration names. */
    private static void requireTexts(VerbName name, Argument argument, Object value) {
        if (!(value instanceof List<?> list)) {
            throw new SurfaceException(Refusal.argumentInvalid(name, ArgumentPath.of(argument),
                Form.LIST_OF_STRINGS));
        }
        Pattern element = argument.itemPattern() == null ? null
            : Pattern.compile(argument.itemPattern());
        for (int i = 0; i < list.size(); i++) {
            if (!(list.get(i) instanceof String text)
                    || element != null && !element.matcher(text).find()) {
                throw new SurfaceException(Refusal.argumentInvalid(name,
                    ArgumentPath.of(argument, i), Form.LIST_OF_STRINGS));
            }
        }
    }
}
