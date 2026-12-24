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
 * acceptance, so the one accepted last is the one in force. An {@code
 * added_call} writes its values in its own transaction in the same way, a
 * field with a row carried forward to the value it wrote, and leaves the
 * accepting act empty, as the start does (REA-0029 D12 (3)).
 *
 * <p>The instance and the field stay; the update names the changed columns of
 * the projection alone, the ones on which the runtime role holds {@code UPDATE}
 * (V4, the place of a choice of V7, and the three columns of the time types
 * of V15), and no row is ever deleted.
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

    /** Absent where the value in force is one the start or an {@code added_call} wrote. */
    @Column(name = "accepted_by_act_id")
    private @Nullable Long acceptedByActId;

    @Embedded
    @AttributeOverrides({
        @AttributeOverride(name = "booleanValue", column = @Column(name = "boolean_value")),
        @AttributeOverride(name = "numberValue", column = @Column(name = "number_value")),
        @AttributeOverride(name = "dateValue", column = @Column(name = "date_value")),
        @AttributeOverride(name = "textValue", column = @Column(name = "text_value")),
        @AttributeOverride(name = "choiceId", column = @Column(name = "choice_value_id")),
        @AttributeOverride(name = "datetimeValue", column = @Column(name = "datetime_value")),
        @AttributeOverride(name = "timeValue", column = @Column(name = "time_value")),
        @AttributeOverride(name = "durationValue", column = @Column(name = "duration_value"))
    })
    private TypedValue value;

    /**
     * The selector of the instance, copied for the listing (V7). Absent on a
     * row the service did not write, until the fill of V7 runs over it.
     */
    @Column(name = "selector_id", updatable = false)
    private @Nullable Long selectorId;

    /** The number of the instance, copied for the listing (V7); absent as above. */
    @Column(name = "instance_number", updatable = false)
    private @Nullable Long instanceNumber;

    /** The name of the control field, copied for the listing (V7); absent as above. */
    @Column(name = "field_name", updatable = false)
    private @Nullable String fieldName;

    /**
     * The place in its enumeration of the value a choice names, copied for
     * the listing's order (V7, D42); absent for every other type, and as above.
     */
    @Column(name = "choice_ordinal")
    private @Nullable Integer choiceOrdinal;

    /** For the persistence provider only. */
    protected InstanceFieldValue() {
        // The provider fills every column from the row it reads.
    }

    /**
     * The value written for an instance, in force for it, with the copies the
     * listing walks: the selector and the number of the instance, the name of
     * the field, and the place of a choice in its enumeration (V7).
     *
     * @param copy       the field's name and the place of the value's choice
     * @param acceptedBy the act that accepted the delivery that wrote it;
     *                   absent for a value the start wrote
     */
    InstanceFieldValue(UUID scopeId, Instance instance, FieldValue written, Copy copy,
                       @Nullable Long acceptedBy) {
        super(scopeId);
        this.instanceId = instance.id;
        this.controlFieldId = written.controlFieldId();
        this.fieldValueId = written.id();
        this.acceptedByActId = acceptedBy;
        this.value = written.value();
        this.selectorId = instance.selectorId();
        this.instanceNumber = instance.number();
        this.fieldName = copy.fieldName();
        this.choiceOrdinal = copy.choiceOrdinal();
    }

    /**
     * What a value in force copies of its definition for the listing.
     *
     * @param fieldName     the name of the value's control field
     * @param choiceOrdinal the place in its enumeration of the value a choice
     *                      names; absent for every other type
     */
    record Copy(String fieldName, @Nullable Integer choiceOrdinal) {
    }

    /**
     * Carries the projection forward to a value an acceptance puts in force:
     * the value written, the act that accepted it, its typed copy, and the
     * place of a choice in its enumeration.
     */
    void acceptedFrom(FieldValue written, long acceptedBy, @Nullable Integer choiceOrdinal) {
        this.fieldValueId = written.id();
        this.acceptedByActId = acceptedBy;
        this.value = written.value();
        this.choiceOrdinal = choiceOrdinal;
    }

    /**
     * Carries the projection forward to a value an act puts in force without
     * an acceptance, an {@code added_call} (REA-0029 D12 (3)): the value
     * written, no accepting act, its typed copy, and the place of a choice in
     * its enumeration.
     */
    void writtenFrom(FieldValue written, @Nullable Integer choiceOrdinal) {
        this.fieldValueId = written.id();
        this.acceptedByActId = null;
        this.value = written.value();
        this.choiceOrdinal = choiceOrdinal;
    }
}
