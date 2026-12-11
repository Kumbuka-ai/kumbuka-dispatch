/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.util.UUID;

/**
 * An element of the list in force of a control field of an instance, with
 * its typed value and the copies a listing walks: a row of {@code
 * dispatch.instance_field_member} of the store line (V10, REA-0026 D4, D22).
 *
 * <p>Never changed: the act that puts a list in force replaces the members of
 * its instance and field as a set, deleting the old rows and writing one per
 * element of the new list, in its own transaction.
 */
@Entity
@Table(name = "instance_field_member", schema = "dispatch")
public class InstanceFieldMember extends RuntimeRow {

    @Column(name = "instance_id", nullable = false, updatable = false)
    private Long instanceId;

    @Column(name = "control_field_id", nullable = false, updatable = false)
    private Long controlFieldId;

    @Column(name = "field_list_id", nullable = false, updatable = false)
    private Long fieldListId;

    @Column(name = "ordinal", nullable = false, updatable = false)
    private int ordinal;

    @Column(name = "value_type", nullable = false, updatable = false)
    private String valueType;

    @Embedded
    private TypedValue value;

    /** The selector of the instance, copied for the listing. */
    @Column(name = "selector_id", nullable = false, updatable = false)
    private Long selectorId;

    /** The number of the instance, copied for the listing. */
    @Column(name = "instance_number", nullable = false, updatable = false)
    private Long instanceNumber;

    /** The name of the control field, copied for the listing. */
    @Column(name = "field_name", nullable = false, updatable = false)
    private String fieldName;

    /** For the persistence provider only. */
    protected InstanceFieldMember() {
        // The provider fills every column from the row it reads.
    }

    /** An element of the list in force, with the copies of its instance and its field. */
    InstanceFieldMember(UUID scopeId, Instance instance, ControlField field,
                        FieldListElement element) {
        super(scopeId);
        this.instanceId = instance.id;
        this.controlFieldId = field.id();
        this.fieldListId = element.fieldListId();
        this.ordinal = element.ordinal();
        this.valueType = field.type();
        this.value = element.value();
        this.selectorId = instance.selectorId();
        this.instanceNumber = instance.number();
        this.fieldName = field.name();
    }
}
