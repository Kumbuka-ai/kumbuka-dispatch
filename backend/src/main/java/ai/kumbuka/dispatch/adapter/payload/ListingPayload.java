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
 * One page of {@code query} (ADR-0049, C9.2): the objects listed, each an
 * entry of C6.1, and the cursor of the next page, and nothing else.
 *
 * @param nextCursor the cursor of the next page; absent on the last page
 */
public record ListingPayload(
    @JsonProperty("objects") List<HeadPayload> objects,
    @JsonProperty("next_cursor") @Nullable String nextCursor) {
}
