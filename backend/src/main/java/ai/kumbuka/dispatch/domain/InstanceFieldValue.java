/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import jakarta.persistence.AttributeOverride;
import jakarta.persistence.AttributeOverrides;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import org.hibernate.annotations.DynamicUpdate;
import org.jspecify.annotations.Nullable;

import java.util.UUID;

/**
 * The value of a control field that holds for an instance: a row of {@code
 * dispatch.instance_field_value} of the store line, one per instance and field
 * (D18).
 *
 * <p>Written by {@code start} in its transaction, with the field value the
 * start act wrote and a copy of its typed value; a value written by the start
 * is in force without an acceptance, so the accepting act stays empty. An
 * {@code accept} writes the values of the delivery it accepts in its own
 * transaction: a field without a row takes one, and a field with one has its
 * projection carried forward to the value written, the accepting act and the
 * copy of the typed value. Deliveries of a field are ordered by their
 * acceptance, so the one accepted last is the one in force.
 *
 * <p>The instance and the field stay; the update names the changed columns of
 * the projection alone, the ones on which the runtime role holds {@code UPDATE}
 * (V4), and no row is ever deleted.
 */
@Entity
@DynamicUpdate
@Table(name = "instance_field_value", schema = "dispatch")
public class InstanceFieldValue extends RuntimeRow {

    @Column(name = "instance_id", nullable = false, updatable = false)
    private Long instanceId;

    @Column(name = "control_field_id", nullable = false, updatable = false)
    private Long controlFieldId;

    @Column(name = "field_value_id", nullable = false)
    private Long fieldValueId;

    /** Absent where the value in force is the one the start wrote. */
    @Column(name = "accepted_by_act_id")
    private @Nullable Long acceptedByActId;

    @Embedded
    @AttributeOverrides({
        @AttributeOverride(name = "booleanValue", column = @Column(name = "boolean_value")),
        @AttributeOverride(name = "numberValue", column = @Column(name = "number_value")),
        @AttributeOverride(name = "dateValue", column = @Column(name = "date_value")),
        @AttributeOverride(name = "textValue", column = @Column(name = "text_value")),
        @AttributeOverride(name = "choiceId", column = @Column(name = "choice_value_id"))
    })
    private TypedValue value;

    /** For the persistence provider only. */
    protected InstanceFieldValue() {
        // The provider fills every column from the row it reads.
    }

    /**
     * The value written for an instance, in force for it.
     *
     * @param acceptedBy the act that accepted the delivery that wrote it;
     *                   absent for a value the start wrote
     */
    InstanceFieldValue(UUID scopeId, long instanceId, FieldValue written,
                       @Nullable Long acceptedBy) {
        super(scopeId);
        this.instanceId = instanceId;
        this.controlFieldId = written.controlFieldId();
        this.fieldValueId = written.id();
        this.acceptedByActId = acceptedBy;
        this.value = written.value();
    }

    /**
     * Carries the projection forward to a value an acceptance puts in force:
     * the value written, the act that accepted it, and its typed copy.
     */
    void acceptedFrom(FieldValue written, long acceptedBy) {
        this.fieldValueId = written.id();
        this.acceptedByActId = acceptedBy;
        this.value = written.value();
    }
}
