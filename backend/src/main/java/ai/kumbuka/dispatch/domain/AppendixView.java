/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import java.time.Instant;

/**
 * One appendix of a task as {@code read_appendices} answers it (REA-0010
 * D46): its place, its title, its body with its media type, and the time and
 * the author of the act that appended it.
 *
 * @param ordinal   its place among the appendices of the task, from 1
 * @param title     its title
 * @param body      its text
 * @param mediaType the format of its text
 * @param at        the time of its act {@code appendix_attach}
 * @param actor     the subject of the identity that appended it, as {@code
 *                  read_trace} names the actor of an act (D17)
 */
public record AppendixView(long ordinal, String title, String body, String mediaType,
                           Instant at, String actor) {
}
