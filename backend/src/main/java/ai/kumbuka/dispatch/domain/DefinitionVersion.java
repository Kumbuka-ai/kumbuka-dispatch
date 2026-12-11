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
import org.hibernate.annotations.DynamicUpdate;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * One numbered version of the type a selector declares: a row of {@code
 * dispatch.definition_version} of the store line.
 *
 * <p>A version enters the store as a seed, by the copy of the cut-over or by a
 * migration of the installation, or as a draft written by {@code define}
 * (REA-0026 D6, D28). Which version of a selector is in force is decided by
 * its two marks alone: a version is in force while it carries a mark of
 * activation and no mark of leaving force (REA-0026 D27). The seed mark of the
 * copy is no part of that decision and is not mapped: {@code define} leaves
 * it at the store's default.
 *
 * <p>The state is written in step with the marks and read by no selection:
 * {@code define} writes {@code draft}, {@code activate} sets the version that
 * leaves force to {@code retired} and the one it puts in force to {@code
 * active}, so that the unique index of the store on the active version of a
 * selector stays its guard that at most one version is in force. The state
 * and the two marks are the only columns a call changes, the ones the runtime
 * role may change, and the update names them alone.
 */
@Entity
@DynamicUpdate
@Table(name = "definition_version", schema = "dispatch")
public class DefinitionVersion extends DefinitionRow {

    /** The state of a version that is no draft and is in force. */
    static final String STATE_ACTIVE = "active";

    /** The state of a version written by {@code define} and not yet put in force. */
    static final String STATE_DRAFT = "draft";

    /** The state of a version that left force. */
    static final String STATE_RETIRED = "retired";

    @Column(name = "selector_id", nullable = false, updatable = false)
    private Long selectorId;

    @Column(name = "version", nullable = false, updatable = false)
    private int version;

    @Column(name = "verdict_required", nullable = false, updatable = false)
    private boolean verdictRequired;

    @Column(name = "outcome_required", nullable = false, updatable = false)
    private boolean outcomeRequired;

    @Column(name = "state", nullable = false)
    private String state;

    /** Absent while the version was never put in force, or is not yet marked. */
    @Column(name = "activated_at")
    private @Nullable Instant activatedAt;

    /** Absent while the version has not left force. */
    @Column(name = "left_force_at")
    private @Nullable Instant leftForceAt;

    /** For the persistence provider only. */
    protected DefinitionVersion() {
        // The provider fills every column from the row it reads.
    }

    private DefinitionVersion(UUID scopeId, long selectorId, int version,
                              boolean verdictRequired, boolean outcomeRequired) {
        super(scopeId);
        this.selectorId = selectorId;
        this.version = version;
        this.verdictRequired = verdictRequired;
        this.outcomeRequired = outcomeRequired;
        this.state = STATE_DRAFT;
    }

    /**
     * A draft of a selector at the number {@code define} assigned it, without
     * a mark (REA-0026 D27, D28).
     */
    static DefinitionVersion draft(UUID scopeId, long selectorId, int version,
                                   boolean verdictRequired, boolean outcomeRequired) {
        return new DefinitionVersion(scopeId, selectorId, version, verdictRequired,
            outcomeRequired);
    }

    /** The selector whose type the version declares. */
    public long selectorId() {
        return selectorId;
    }

    /** The number of the version within its selector, from 1. */
    public int version() {
        return version;
    }

    /** Whether a return of an instance of this version needs a verdict. */
    public boolean verdictRequired() {
        return verdictRequired;
    }

    /** Whether a return of an instance of this version needs an outcome label. */
    public boolean outcomeRequired() {
        return outcomeRequired;
    }

    /** The state as the store names it: draft, active or retired. */
    public String state() {
        return state;
    }

    /** When the version was put in force; empty where it never was. */
    public Optional<Instant> activatedAt() {
        return Optional.ofNullable(activatedAt);
    }

    /**
     * Whether the version is a draft that was never in force, the one kind of
     * version {@code activate} puts in force (REA-0026 D6, D29).
     */
    boolean activatable() {
        return STATE_DRAFT.equals(state) && activatedAt == null && leftForceAt == null;
    }

    /** Puts the version in force at the instant given, and its state to active. */
    void activate(Instant at) {
        this.activatedAt = at;
        this.state = STATE_ACTIVE;
    }

    /** Whether the version is in force: activated and not yet out of force (REA-0026 D27). */
    boolean inForce() {
        return activatedAt != null && leftForceAt == null;
    }

    /** Whether the state names the version active, which the store admits for one version. */
    boolean active() {
        return STATE_ACTIVE.equals(state);
    }

    /** Takes the version out of force at the instant given, and its state to retired. */
    void leaveForce(Instant at) {
        this.leftForceAt = at;
        retire();
    }

    /**
     * Sets the state to retired and leaves the marks as they stand: for a
     * version whose state still names it active while its marks hold it out
     * of force, as a store filled before the first activation may hold one.
     */
    void retire() {
        this.state = STATE_RETIRED;
    }
}
