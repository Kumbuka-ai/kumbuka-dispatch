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

import java.util.UUID;

/**
 * The status a delivery reports for one criterion of the commission it
 * delivers: a row of {@code dispatch.delivery_criterion} of the store line,
 * one per delivery and criterion. Its evidence, where given, is content of
 * the kind {@code criterion_evidence} hung on this row. That the criterion
 * belongs to the commission in force is the service's to hold (D21); the
 * store's key does not bind it. Insert-only.
 */
@Entity
@Immutable
@Table(name = "delivery_criterion", schema = "dispatch")
public class DeliveryCriterion extends RuntimeRow {

    @Column(name = "delivery_id", nullable = false, updatable = false)
    private Long deliveryId;

    @Column(name = "commission_criterion_id", nullable = false, updatable = false)
    private Long commissionCriterionId;

    @Column(name = "status", nullable = false, updatable = false)
    private String status;

    /** For the persistence provider only. */
    protected DeliveryCriterion() {
        // The provider fills every column from the row it reads.
    }

    DeliveryCriterion(UUID scopeId, long deliveryId, long commissionCriterionId, String status) {
        super(scopeId);
        this.deliveryId = deliveryId;
        this.commissionCriterionId = commissionCriterionId;
        this.status = status;
    }
}
