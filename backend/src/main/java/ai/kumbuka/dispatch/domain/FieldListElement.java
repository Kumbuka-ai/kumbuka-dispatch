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
import org.hibernate.annotations.Immutable;
import org.jspecify.annotations.Nullable;

import java.util.UUID;

/**
 * One element of a list, at its place, in the one typed column its type
 * names: a row of {@code dispatch.field_list_element} of the store line (V10,
 * REA-0026 D3). The community part writes no parent; the column is left to
 * the enterprise part and is not mapped here.
 *
 * <p>Written with the list of its act and never changed (DEC-0056/C8, C9).
 */
@Entity
@Immutable
@Table(name = "field_list_element", schema = "dispatch")
public class FieldListElement extends RuntimeRow {

    @Column(name = "field_list_id", nullable = false, updatable = false)
    private Long fieldListId;

    @Column(name = "control_field_id", nullable = false, updatable = false)
    private Long controlFieldId;

    @Column(name = "ordinal", nullable = false, updatable = false)
    private int ordinal;

    @Column(name = "value_type", nullable = false, updatable = false)
    private String valueType;

    /** Absent on every type but choice. */
    @Column(name = "enumeration_id", updatable = false)
    private @Nullable Long enumerationId;

    @Embedded
    private TypedValue value;

    /** For the persistence provider only. */
    protected FieldListElement() {
        // The provider fills every column from the row it reads.
    }

    /**
     * The element of a list at its place.
     *
     * @param ordinal its place in the list, from 0
     */
    FieldListElement(UUID scopeId, FieldList list, ControlField field, int ordinal,
                     TypedValue value) {
        super(scopeId);
        this.fieldListId = list.id();
        this.controlFieldId = field.id();
        this.ordinal = ordinal;
        this.valueType = field.type();
        this.enumerationId = field.enumerationId().orElse(null);
        this.value = value;
    }

    /** The list the element belongs to. */
    public Long fieldListId() {
        return fieldListId;
    }

    /** Its place in the list, from 0. */
    public int ordinal() {
        return ordinal;
    }

    /** The value in its typed column. */
    public TypedValue value() {
        return value;
    }
}
