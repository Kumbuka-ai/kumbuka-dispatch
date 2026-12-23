/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.adapter.mcp;

import ai.kumbuka.dispatch.adapter.payload.SchemaPayload;
import ai.kumbuka.dispatch.adapter.payload.ToolPayload;
import ai.kumbuka.dispatch.surface.AddedCall;
import ai.kumbuka.dispatch.surface.Argument;
import ai.kumbuka.dispatch.surface.DeclaredCall;
import ai.kumbuka.dispatch.surface.DefinitionMembers;
import ai.kumbuka.dispatch.surface.ProcessVerb;
import ai.kumbuka.dispatch.surface.Texts;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The tools of the assistant surface, generated from the declaration (C4.2,
 * ADR-0039): one per declared call, the calls a build adds to an instance
 * after the core's, and none while no call is bound.
 *
 * <p><strong>Generated, not written.</strong> Names, descriptions and schemas
 * are a projection of {@link ProcessVerb} and of the calls a build adds
 * ({@link AddedCall}) into the shape {@code tools/list} asks for: a tool is
 * named by its call's identity, {@code dispatch_<verb>}.
 * The tests that hold this list take their expected values from the target
 * and the concept document, written into the tests by hand, so generating here
 * removes a copy without making those tests circular.
 *
 * <h2>Two levels, both closed</h2>
 *
 * The schema has an inner {@code fields} object wherever the call writes
 * anything, and {@code additionalProperties: false} stands on both. The value
 * of {@code free_fields} is the caller's own keys and is an object with no
 * declared members; it is a value under a closed level, not a level. The
 * elements of a list of objects -- the questions of an ask, the options of a
 * question -- are a closed level of their own, as their declaration names
 * them under {@code items} (D35).
 */
public final class McpTools {

    private static final String OBJECT = "object";

    private McpTools() {
    }

    /**
     * The declared calls as tools, in the order of the declaration, with the
     * members the build adds to {@code define}, {@code create} and {@code
     * start} ({@link DefinitionMembers}).
     */
    public static List<ToolPayload> declared(DefinitionMembers added) {
        return declared(added, List.of());
    }

    /**
     * The declared calls as tools, as {@link #declared(DefinitionMembers)}
     * lists them, and after them the calls the build adds to an instance,
     * each as a core call is (REA-0029 D12 (3)).
     *
     * @param calls the calls the build adds to an instance, in their order
     */
    public static List<ToolPayload> declared(DefinitionMembers added, List<AddedCall> calls) {
        List<ToolPayload> tools = new ArrayList<>(Arrays.stream(ProcessVerb.values())
            .map(verb -> new ToolPayload(verb.call(), verb.description(),
                schemaOf(verb, verb.arguments(added))))
            .toList());
        for (AddedCall call : calls) {
            tools.add(new ToolPayload(call.call(), call.description(),
                schemaOf(call, call.arguments())));
        }
        return List.copyOf(tools);
    }

    /** The tool names, in the order of the declaration: each the identity of its call. */
    public static List<String> names() {
        return names(List.of());
    }

    /**
     * The tool names, in the order of the declaration, with the calls the
     * build adds to an instance after the core's.
     */
    public static List<String> names(List<AddedCall> calls) {
        List<String> names = new ArrayList<>(Arrays.stream(ProcessVerb.values())
            .map(ProcessVerb::call).toList());
        calls.forEach(call -> names.add(call.call()));
        return List.copyOf(names);
    }

    /**
     * The input schema of one call: top-level arguments, plus {@code fields}
     * where it writes, with the arguments it takes in the build.
     */
    private static SchemaPayload schemaOf(DeclaredCall call, List<Argument> arguments) {
        Map<String, SchemaPayload> properties = new LinkedHashMap<>();
        List<String> required = new ArrayList<>();
        for (Argument argument : call.topArguments()) {
            properties.put(argument.name(), property(argument));
            if (argument.required()) {
                required.add(argument.name());
            }
        }
        if (call.hasFields()) {
            properties.put(Argument.FIELDS, fieldsSchema(arguments));
            if (call.fieldArguments().stream().anyMatch(Argument::required)) {
                required.add(Argument.FIELDS);
            }
        }
        return closedObject(properties, required, null);
    }

    /** The inner object: everything the call writes into the task, closed in its own right. */
    private static SchemaPayload fieldsSchema(List<Argument> arguments) {
        Map<String, SchemaPayload> properties = new LinkedHashMap<>();
        List<String> required = new ArrayList<>();
        for (Argument argument : arguments.stream().filter(Argument::isField).toList()) {
            properties.put(argument.name(), property(argument));
            if (argument.required()) {
                required.add(argument.name());
            }
        }
        return closedObject(properties, required, Texts.arguments().fields());
    }

    /**
     * One argument's schema: its type and description, the closed set of its
     * values where it has one, and for a list the rule every element obeys —
     * the same rule the surface enforces, read from the declaration. A list of
     * objects projects the members of its elements as a closed object, with
     * the members it declares required and nothing beyond its declaration
     * (D35, C4.7); its fewest elements are those its declaration names, or
     * one for a required list.
     */
    static SchemaPayload property(Argument argument) {
        boolean list = Argument.ARRAY.equals(argument.type());
        Argument.Elements elements = argument.elements();
        SchemaPayload items = null;
        Integer minItems = list && argument.required() ? 1 : null;
        if (elements != null) {
            Map<String, SchemaPayload> properties = new LinkedHashMap<>();
            List<String> required = new ArrayList<>();
            for (Argument member : elements.members()) {
                properties.put(member.name(), property(member));
                if (member.required()) {
                    required.add(member.name());
                }
            }
            items = closedObject(properties, required, null);
            if (elements.minItems() != null) {
                minItems = elements.minItems();
            }
        } else if (list) {
            items = new SchemaPayload(Argument.STRING, null, null, null, null, null,
                argument.itemPattern(), null, null);
        }
        if (!list && argument.itemPattern() != null) {
            // A value open beyond the ones it names: the pattern stands for
            // them all, and an enumeration would refuse the open ones (C4.7).
            return new SchemaPayload(argument.type(), null, null, null, null, null,
                argument.itemPattern(), null, argument.description());
        }
        return new SchemaPayload(argument.type(), null, null, null, items, minItems, null,
            argument.values().isEmpty() ? null : argument.valueNames(),
            argument.description());
    }

    /** A JSON Schema object with {@code additionalProperties} closed. */
    private static SchemaPayload closedObject(Map<String, SchemaPayload> properties,
                                              List<String> required,
                                              @Nullable String description) {
        return new SchemaPayload(OBJECT, properties, List.copyOf(required), false, null, null,
            null, null, description);
    }
}
