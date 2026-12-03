/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

/**
 * What {@code appendix_attach} answers (REA-0010 D46): the task as every
 * writing call on it answers it, and the ordinal of the appendix the call
 * appended, or of the one a repeat under the same key appended first.
 *
 * @param task    the task as it stands after the call
 * @param ordinal the place of the appendix among the appendices of the task
 */
public record Appended(TaskView task, long ordinal) {
}
