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

/**
 * One page of the appendices of a task, and exactly that (ADR-0049, C9.2,
 * D46): the appendices, and the cursor of the next page, absent on the last,
 * which is the only sign that it is the last.
 *
 * @param nextCursor absent on the last page
 */
public record AppendicesPayload(
    @JsonProperty("objects") List<AppendixPayload> objects,
    @JsonProperty("next_cursor") @Nullable String nextCursor) {
}
