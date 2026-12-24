/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import java.util.UUID;

/**
 * The selector {@code define} writes a version of, with its scope, as the
 * type check of the definition is told it beside the version (REA-0027 D29
 * (2)).
 *
 * @param scopeId  the scope, as the directory resolved it
 * @param scope    the scope's name, as the directory resolved it
 * @param selector the selector, by its name
 */
public record DefinedSelector(UUID scopeId, String scope, String selector) {
}
