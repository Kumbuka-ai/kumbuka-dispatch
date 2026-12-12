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
 * One value of an {@link Enumeration}, by its text and its place in the list:
 * a row of {@code dispatch.enumeration_value} of the store line.
 *
 * <p>Written once, by {@code define}, and never changed.
 */
@Entity
@Immutable
@Table(name = "enumeration_value", schema = "dispatch")
public class EnumerationValue extends DefinitionRow {

    /** The most characters a value has, as the store's check holds it (V3). */
    public static final int MAX_VALUE = 200;

    @Column(name = "enumeration_id", nullable = false)
    private Long enumerationId;

    @Column(name = "value", nullable = false)
    private String value;

    @Column(name = "ordinal", nullable = false)
    private int ordinal;

    /** For the persistence provider only. */
    protected EnumerationValue() {
        // The provider fills every column from the row it reads.
    }

    /** A value of an enumeration at its place, from 1. */
    EnumerationValue(UUID scopeId, Enumeration enumeration, String value, int ordinal) {
        super(scopeId);
        this.enumerationId = enumeration.id();
        this.value = value;
        this.ordinal = ordinal;
    }

    /** The enumeration the value belongs to. */
    public Long enumerationId() {
        return enumerationId;
    }

    public String value() {
        return value;
    }
}
