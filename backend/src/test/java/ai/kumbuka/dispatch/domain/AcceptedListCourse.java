/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.surface.InstanceWire;
import ai.kumbuka.dispatch.surface.ReadWire;
import io.restassured.response.Response;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What the probes of the lists and records in force after an acceptance
 * share (REA-0029 D17): the read of an instance on both surfaces, by field,
 * and the mark {@code values_in_force} of the acts of an instance as the
 * runtime role reads it.
 *
 * <p>Every expectation stays with the test that uses this.
 */
final class AcceptedListCourse {

    private static final String VALUES = "values";
    private static final String FIELD = "field";

    private AcceptedListCourse() {
    }

    /** The surfaces a read of an instance is made on. */
    enum Surface { MCP, REST }

    /**
     * The entries of the values in force {@code read} answers for the
     * instance on the surface given, by field, each as the wire carries it.
     */
    @SuppressWarnings("unchecked")
    static Map<String, Map<String, Object>> read(String instance, Surface surface) {
        List<Map<String, Object>> values;
        if (surface == Surface.MCP) {
            values = (List<Map<String, Object>>) ReadWire.fields(ReadWire.head(instance))
                .get(VALUES);
        } else {
            Response overRest = ReadWire.rest(instance, null, Map.of());
            if (overRest.statusCode() != 200) {
                throw new AssertionError("read over REST: " + overRest.asString());
            }
            values = overRest.jsonPath().getList(InstanceWire.FIELDS + "." + VALUES);
        }
        Map<String, Map<String, Object>> byField = new LinkedHashMap<>();
        for (Map<String, Object> value : values) {
            byField.put(String.valueOf(value.get(FIELD)), value);
        }
        return byField;
    }

    /** The elements of a list of numbers as plain decimals, whatever the wire made of them. */
    static List<@Nullable String> decimals(@Nullable Object list) {
        if (!(list instanceof List<?> elements)) {
            return List.of(String.valueOf(list));
        }
        List<@Nullable String> decimals = new ArrayList<>();
        elements.forEach(element -> decimals.add(AcceptanceCourse.decimal(element)));
        return decimals;
    }

    /**
     * Every act of the instance as its kind and its mark {@code
     * values_in_force}, in the order of the sequence, read as the service's
     * runtime role under the tenant of the probes, its row level security in
     * force.
     */
    static List<String> marks(String instance) {
        return AddedCallFixture.runtimeRows("SELECT kind || ' ' || values_in_force::text "
            + "FROM dispatch.act WHERE instance_id = ? ORDER BY sequence",
            InstanceWire.instanceId(instance));
    }
}
