/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import java.util.Objects;

/**
 * A task as the part that decides whether a caller sees it is asked about it
 * (REA-0029 D12): its complete address and its key in the store.
 *
 * @param address its complete address
 * @param id      its surrogate in the store
 */
public record TaskAsked(TaskAddress address, long id) {

    public TaskAsked {
        Objects.requireNonNull(address, "address");
    }
}
