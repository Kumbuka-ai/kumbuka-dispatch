/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import ai.kumbuka.dispatch.domain.DefinitionFixture;
import io.quarkus.test.security.TestIdentityAssociation;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Selectors whose versions declare fields marked many, and the calls that
 * put their lists in force: the start, a delivery of a task of the activity
 * {@code review}, and its acceptance (REA-0026 D4, D22; DEC-0056/C10).
 *
 * <p>Planted rather than defined through a call, as {@link DefinitionFixture}
 * plants every version a read is held against. Every value a test checks is
 * one it writes itself.
 */
public final class ListWire {

    /**
     * The seven types of the community part of the catalogue besides the
     * time types, in the order of DEC-0060/C1; the listing of the time types
     * (REA-0026 S9) is probed on selectors of their own, in {@code
     * ControlFieldConformanceIT}, {@code MemberProjectionIT} and {@code
     * MemberListingPlanIT}.
     */
    public static final List<String> TYPES = List.of("boolean", "number", "date", "text",
        "choice", "ref", "secret_ref");

    /** The values of the enumeration of a choice, in their order. */
    public static final List<String> LEVELS = List.of("low", "mid", "high");

    private static final String PREFIX = "dispatch_";
    private static final String TITLE = "title";
    private static final String VALUES = "values";

    private ListWire() {
    }

    /** A planted selector by its name, its surrogate and the version it was planted with. */
    public record Planted(String selector, long selectorId, long version) {
    }

    /**
     * A selector with an active seeded version that declares each type of
     * the catalogue as an optional single field {@code one_<type>} and an
     * optional field marked many {@code many_<type>}, the choices of the
     * enumeration low, mid, high; its start contract names them all, and so
     * does the result contract of its activity {@code review}.
     */
    public static Planted plant(String prefix) {
        DefinitionFixture plant = new DefinitionFixture(InstanceWire.TENANT, InstanceWire.SCOPE);
        String name = prefix + "-" + InstanceWire.suffix();
        long selector = plant.selector(name);
        long version = plant.version(selector, 1, "active", true, false, false);
        declare(plant, version, Map.of());
        return new Planted(name, selector, version);
    }

    /**
     * Declares in the version given the fields of {@link #plant}, each type
     * single and marked many, and the fields given by name, each a text,
     * single where its entry is false and marked many where it is true; with
     * the activity {@code review} whose result contract names them all.
     */
    public static void declare(DefinitionFixture plant, long version, Map<String, Boolean> texts) {
        long levels = plant.enumeration(version, "level", LEVELS);
        long review = plant.activity(version, "review", false, false, false, "text", false);
        Map<String, Long> fields = new LinkedHashMap<>();
        for (String prefix : List.of("one_", "many_")) {
            for (String type : TYPES) {
                fields.put(prefix + type, plant.field(version, prefix + type, type,
                    "choice".equals(type) ? levels : null, "many_".equals(prefix)));
            }
        }
        texts.forEach((name, many) -> fields.put(name, plant.field(version, name, "text", null,
            many)));
        for (long field : fields.values()) {
            plant.startField(version, field, false);
            plant.resultField(version, review, field, false);
        }
    }

    /** Starts an instance with the values given; answers its address. */
    public static String started(String selector, Map<String, Object> values) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put(TITLE, "a list probe");
        if (!values.isEmpty()) {
            fields.put(VALUES, values);
        }
        return String.valueOf(ReadWire.started(selector, fields).get(InstanceWire.ADDRESS));
    }

    /**
     * A task of the activity review in the instance, sent by the console,
     * claimed by an executor and delivered with the values given; answers the
     * delivery's answer, the console the caller again.
     */
    public static Map<String, Object> delivered(TestIdentityAssociation identity, String selector,
                                                String instance, Map<String, Object> values) {
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        String task = String.valueOf(ReadWire.sent(selector, instance,
            Map.of(TITLE, "a review", "activity", "review")).get(InstanceWire.ADDRESS));
        InstanceWire.as(identity, InstanceWire.EXECUTOR);
        Map<String, Object> claimed = InstanceWire.answer(InstanceWire.mcp(PREFIX + "claim",
            Map.of(InstanceWire.ADDRESS, task)));
        Map<String, Object> answer = InstanceWire.answer(InstanceWire.mcp(PREFIX + "deliver",
            TaskWire.on(claimed, Map.of("receipt", claimed.get("receipt"), InstanceWire.FIELDS,
                Map.of("text", "a return", VALUES, values)))));
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        return answer;
    }

    /** A delivery as {@link #delivered}, accepted by the console. */
    public static void accepted(TestIdentityAssociation identity, String selector,
                                String instance, Map<String, Object> values) {
        ReadWire.on(PREFIX + "accept", delivered(identity, selector, instance, values), Map.of());
    }
}
