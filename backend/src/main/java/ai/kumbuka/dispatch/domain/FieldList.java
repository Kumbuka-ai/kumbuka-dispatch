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
 * The list an act writes for one control field marked many, also when it
 * holds no element: a row of {@code dispatch.field_list} of the store line
 * (V10, REA-0026 D3, D22). An empty list is a row without elements, which a
 * field never written is not (DEC-0060/C4).
 *
 * <p>Written with its act and never changed (DEC-0056/C8, C9); the store
 * takes at most one list per act and field.
 */
@Entity
@Immutable
@Table(name = "field_list", schema = "dispatch")
public class FieldList extends RuntimeRow {

    @Column(name = "act_id", nullable = false, updatable = false)
    private Long actId;

    @Column(name = "control_field_id", nullable = false, updatable = false)
    private Long controlFieldId;

    @Column(name = "value_type", nullable = false, updatable = false)
    private String valueType;

    /** For the persistence provider only. */
    protected FieldList() {
        // The provider fills every column from the row it reads.
    }

    FieldList(UUID scopeId, long actId, ControlField field) {
        super(scopeId);
        this.actId = actId;
        this.controlFieldId = field.id();
        this.valueType = field.type();
    }

    /** The act that wrote the list. */
    public Long actId() {
        return actId;
    }

    /** The control field the list is written for. */
    public Long controlFieldId() {
        return controlFieldId;
    }
}
