/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.adapter.payload;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;

/**
 * One appendix of a task as {@code read_appendices} answers it (D46): its
 * place, its title, its body with its media type, and the time and the
 * author of the act that appended it, the author as {@code read_trace} names
 * the actor of an act (D17).
 */
public record AppendixPayload(
    @JsonProperty("ordinal") long ordinal,
    @JsonProperty("title") String title,
    @JsonProperty("body") String body,
    @JsonProperty("media_type") String mediaType,
    @JsonProperty("at") Instant at,
    @JsonProperty("actor") String actor) {
}
