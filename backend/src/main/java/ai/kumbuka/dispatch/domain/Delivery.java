/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;
import org.jspecify.annotations.Nullable;

import java.util.UUID;

/**
 * The delivery an act {@code deliver} makes on a task: a row of {@code
 * dispatch.delivery} of the store line, one per act (data model A.5
 * "Delivery and return"), with its verdict and the outcome label it names,
 * each where given. The label is one of the activity of the task's
 * commission (I4), which the service checks before the row is written.
 * Insert-only.
 */
@Entity
@Immutable
@Table(name = "delivery", schema = "dispatch")
public class Delivery extends RuntimeRow {

    @Column(name = "act_id", nullable = false, updatable = false)
    private Long actId;

    /** Absent where the delivery gives no verdict. */
    @Column(name = "verdict", updatable = false)
    private @Nullable String verdict;

    /** Absent where the delivery names no outcome label. */
    @Column(name = "outcome_label_id", updatable = false)
    private @Nullable Long outcomeLabelId;

    /** For the persistence provider only. */
    protected Delivery() {
        // The provider fills every column from the row it reads.
    }

    Delivery(UUID scopeId, long actId, @Nullable String verdict, @Nullable Long outcomeLabelId) {
        super(scopeId);
        this.actId = actId;
        this.verdict = verdict;
        this.outcomeLabelId = outcomeLabelId;
    }
}
