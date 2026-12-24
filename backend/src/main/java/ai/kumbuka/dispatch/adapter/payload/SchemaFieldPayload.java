/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.adapter.payload;

import com.fasterxml.jackson.annotation.JsonAnyGetter;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.jspecify.annotations.Nullable;

import java.util.Map;

/**
 * One control field of a schema: its name, its type, whether it holds a
 * list, the field it is a member of (REA-0026 D28; REA-0027 D22), and after
 * them the members a build added to it, as its additional store answered them
 * (REA-0027 D28 (2)).
 *
 * @param enumeration the name of the enumeration a choice field takes its
 *                    values from; absent for every other type
 * @param many        whether the field holds an ordered list of values of its
 *                    type; answered on every field, false as well as true
 * @param parent      the position in the schema of the field this one is a
 *                    member of; answered on a member only
 * @param added       the members a build added, by their declared names, each
 *                    written as a member of the entry itself after the members
 *                    above; none in the community build
 */
public record SchemaFieldPayload(
    @JsonProperty("name") String name,
    @JsonProperty("type") String type,
    @JsonProperty("enumeration") @Nullable String enumeration,
    @JsonProperty("many") boolean many,
    @JsonProperty("parent") @Nullable Integer parent,
    @JsonAnyGetter Map<String, Object> added) {
}
