/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;
import org.jspecify.annotations.Nullable;

import java.util.Optional;
import java.util.UUID;

/**
 * One element of a list, at its place: a row of {@code
 * dispatch.field_list_element} of the store line (V10, V11; REA-0026 D3,
 * REA-0027 D2). An element of the kind value holds one value in the typed
 * column its type names; one of the kind record or list holds none and is
 * the parent of its children. An element at the top of its list has neither
 * parent nor member; a nested one has both, its member being the declaration
 * whose type it carries. The column {@code typed_field_id} the store derives
 * from these is not mapped.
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

    @Convert(converter = ElementKindConverter.class)
    @Column(name = "node_kind", nullable = false, updatable = false)
    private ElementKind kind;

    /** Absent on an element at the top of its list. */
    @Column(name = "member_field_id", updatable = false)
    private @Nullable Long memberFieldId;

    /** Absent on an element at the top of its list. */
    @Column(name = "parent_element_id", updatable = false)
    private @Nullable Long parentElementId;

    @Column(name = "value_type", nullable = false, updatable = false)
    private String valueType;

    /** Absent on every type but choice. */
    @Column(name = "enumeration_id", updatable = false)
    private @Nullable Long enumerationId;

    /** Absent on an element of the kind record or list. */
    @Embedded
    private @Nullable TypedValue value;

    /** For the persistence provider only. */
    protected FieldListElement() {
        // The provider fills every column from the row it reads.
    }

    /**
     * An element of a list at its place, of the type and enumeration of its
     * declaration.
     *
     * @param declaration the field of the list for an element at the top, the
     *                    member it holds for a nested one
     * @param parent      the element it is a child of, written before it; absent at the top
     * @param ordinal     its place among the children of its parent, or at the top, from 0
     * @param value       its value, for the kind value; absent for the other kinds
     */
    FieldListElement(UUID scopeId, FieldList list, ControlField declaration,
                     @Nullable FieldListElement parent, int ordinal, ElementKind kind,
                     @Nullable TypedValue value) {
        super(scopeId);
        if ((kind == ElementKind.VALUE) != (value != null)) {
            throw new IllegalStateException("an element of the kind value holds one value, "
                + "and one of another kind none");
        }
        this.fieldListId = list.id();
        this.controlFieldId = list.controlFieldId();
        this.ordinal = ordinal;
        this.kind = kind;
        this.memberFieldId = parent == null ? null : declaration.id();
        this.parentElementId = parent == null ? null : parent.id();
        this.valueType = declaration.type();
        this.enumerationId = declaration.enumerationId().orElse(null);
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

    /** Its kind: value, record or list. */
    public ElementKind kind() {
        return kind;
    }

    /** The element it is a child of; empty at the top of its list. */
    public Optional<Long> parentElementId() {
        return Optional.ofNullable(parentElementId);
    }

    /**
     * The member it holds a value of; empty at the top of its list, where the
     * field of the list is its declaration.
     */
    public Optional<Long> memberFieldId() {
        return Optional.ofNullable(memberFieldId);
    }

    /** The value in its typed column, of an element of the kind value. */
    public TypedValue value() {
        if (value == null) {
            throw new IllegalStateException("an element of the kind value holds a value");
        }
        return value;
    }
}
