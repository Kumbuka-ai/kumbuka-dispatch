/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import org.jspecify.annotations.Nullable;

import java.util.Objects;

/**
 * One source a replaceable part names for an act {@code added_call}, as the
 * trace answers it under {@code value_sources} of the act's entry (REA-0029
 * D19 (3)): the field of the instance, optionally a task of the same
 * instance by its sub-number, and a detail. The core forms the task's
 * address and puts the task to the visibility of D12 (1).
 *
 * <p>The form is held here, so that a part cannot hand the core a source
 * outside it: a field in the name form of a control field, a sub-number from
 * 1, a detail of {@value #DETAIL_MAX} characters at most without a control
 * character ({@link PartText}). A source outside it is a defect of the part,
 * refused as it is made.
 *
 * @param field  the name of a field of the instance
 * @param task   the sub-number of a task of the same instance; absent where
 *               the source names none
 * @param detail what the source is, a text of the part, which names no task
 *               and no content of a tenant
 */
public record ValueSource(String field, @Nullable Integer task, String detail) {

    /** The most characters a detail has. */
    public static final int DETAIL_MAX = 200;

    public ValueSource {
        Objects.requireNonNull(field, "field");
        Objects.requireNonNull(detail, "detail");
        if (!ControlField.NAME_FORM.matcher(field).matches()) {
            throw new IllegalArgumentException("a source names a field by its name");
        }
        if (task != null && task < 1) {
            throw new IllegalArgumentException("a source names a task by its sub-number");
        }
        if (!PartText.holds(detail, DETAIL_MAX)) {
            throw new IllegalArgumentException("a detail is 1 to " + DETAIL_MAX
                + " characters without a control character");
        }
    }
}
