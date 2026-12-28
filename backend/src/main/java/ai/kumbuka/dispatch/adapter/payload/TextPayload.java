/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.adapter.payload;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

/**
 * One part of the texts of a task or an instance, as {@code read_text} and
 * {@code read_own_text} answer it. The trace carries no text of a task or of
 * a caller: the one text in it is the {@code detail} of a source under {@code
 * value_sources}, formed by the part of the edition (1 to 200 characters
 * without a control character), and only where the part names sources
 * (REA-0029 D19 (3)).
 *
 * @param addenda how many addenda supplement the texts read
 */
public record TextPayload(
    @JsonProperty("address") String address,
    @JsonProperty("part") String part,
    @JsonProperty("texts") List<TextEntryPayload> texts,
    @JsonProperty("addenda") int addenda) {
}
