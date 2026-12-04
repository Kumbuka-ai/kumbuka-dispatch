/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.adapter.payload;

import com.fasterxml.jackson.annotation.JsonProperty;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Map;

/**
 * A task or an instance as {@code read} and {@code read_free_fields} answer
 * it (C6.1): its complete address, under {@code fields} its head or its
 * documents of free fields, its conflict token, the calls open to the caller,
 * and what it waits for where none is open and it is unfinished. The content
 * of {@code fields} is the one mapping of the object the domain makes.
 *
 * @param next       the calls open to the caller; empty where none is
 * @param waitingFor what the object waits for; absent where a call is open to
 *                   the caller, or the object is closed and finished
 */
public record HeadPayload(
    @JsonProperty("address") String address,
    @JsonProperty("fields") Map<String, Object> fields,
    @JsonProperty("conflict_token") String conflictToken,
    @JsonProperty("next") List<NextStepPayload> next,
    @JsonProperty("waiting_for") @Nullable String waitingFor) {
}
