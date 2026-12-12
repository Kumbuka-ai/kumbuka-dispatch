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

import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

/**
 * An act on a definition version: a row of {@code dispatch.definition_act} of
 * the store line, appended by {@code define} and by {@code activate}, one each
 * (REA-0026 D28).
 *
 * <p>Carries the provenance an act on an instance carries (DEC-0053): who made
 * the call, on whose behalf, by which permission, by which path and at which
 * authentication level, derived by the server and never accepted from a
 * caller. Written once, at the insert, and never changed: the runtime role
 * holds no {@code UPDATE} on the table.
 */
@Entity
@Immutable
@Table(name = "definition_act", schema = "dispatch")
public class DefinitionAct extends DefinitionRow {

    /** The two kinds of act on a version, as the store names them. */
    public enum Kind {
        DEFINE, ACTIVATE;

        /** The kind as the store writes it. */
        public String wireName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    @Column(name = "definition_version_id", nullable = false)
    private Long definitionVersionId;

    /** The place of this act among the acts of its version, from 1. */
    @Column(name = "sequence", nullable = false)
    private int sequence;

    @Column(name = "kind", nullable = false)
    private String kind;

    @Column(name = "actor_subject", nullable = false)
    private String actorSubject;

    /** Absent where the person acted directly. */
    @Column(name = "actor_owner_subject")
    private @Nullable String actorOwnerSubject;

    @Column(name = "permission")
    private String permission;

    @Column(name = "path")
    private String path;

    /** Absent where the call carried no authentication level. */
    @Column(name = "authentication_level")
    private @Nullable String authenticationLevel;

    @Column(name = "at", nullable = false)
    private Instant at;

    /** For the persistence provider only. */
    protected DefinitionAct() {
        // The provider fills every column from the row it reads.
    }

    /**
     * An act of the kind given on a version, at its place among the acts of
     * the version and at its instant.
     *
     * @param sequence the place among the acts of the version, from 1
     */
    DefinitionAct(UUID scopeId, DefinitionVersion version, int sequence, Kind kind,
                  Provenance provenance, Instant at) {
        super(scopeId);
        this.definitionVersionId = version.id();
        this.sequence = sequence;
        this.kind = kind.wireName();
        this.actorSubject = provenance.actorSubject();
        this.actorOwnerSubject = provenance.actorOwnerSubject();
        this.permission = provenance.permission().wireName();
        this.path = provenance.path().wireName();
        this.authenticationLevel = provenance.authenticationLevel();
        this.at = at;
    }

    /** The place of this act among the acts of its version, from 1. */
    public int sequence() {
        return sequence;
    }
}
