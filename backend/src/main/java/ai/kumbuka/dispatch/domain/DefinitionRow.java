/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.tenancy.StringUuidConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import org.hibernate.annotations.TenantId;
import org.jspecify.annotations.Nullable;

import java.util.Objects;
import java.util.UUID;

/**
 * The columns every row of the definition carries: its surrogate, drawn by the
 * store at the insert, its tenant and its scope. The head of the entities of a
 * definition version -- selector, version, activity, outcome label,
 * enumeration, enumeration value, control field and contract field -- which a
 * read of a definition maps and {@code define} writes (REA-0026 D28). No call
 * writes a selector; its counter is the one column {@code start} moves on.
 *
 * <p>The tenant is read by the persistence provider alone, which filters every
 * statement on it; the scope by the queries of the repository, which name it
 * beside the tenant in every statement.
 */
@MappedSuperclass
public abstract class DefinitionRow {

    /** Absent until the row is written: the store draws it at the insert. */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false, insertable = false)
    private @Nullable Long id;

    /** Absent until the row is written: the persistence provider sets the bound tenant. */
    @TenantId
    @Convert(converter = StringUuidConverter.class)
    @Column(name = "tenant_id", nullable = false, updatable = false)
    private @Nullable String tenantId;

    @Column(name = "scope_id", nullable = false, updatable = false)
    private UUID scopeId;

    /** For the persistence provider only. */
    protected DefinitionRow() {
        // The provider fills every column from the row it reads.
    }

    /** A new row of the scope given, under the bound tenant. */
    protected DefinitionRow(UUID scopeId) {
        this.scopeId = scopeId;
    }

    /** The row's surrogate, drawn by the store at the insert. */
    public Long id() {
        return Objects.requireNonNull(id, "a row has an id once it is written");
    }
}
