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
import java.util.Optional;
import java.util.UUID;

/**
 * A caller's spent idempotency key: a row of {@code
 * dispatch.idempotency_key} of the store line (C10.4, data model "Idempotency
 * keys", REA-0010 D30). It holds what the first call targeted and the digest
 * of its arguments, and no answer: a repeat answers the object the first call
 * created or described as it stands now, and writes no second act.
 *
 * <p>Mapped with what a {@code create}, a {@code claim}, an {@code annotate},
 * an {@code appendix_attach} and a call a replaceable part added write: the
 * caller, the key, the task a create created or the act a claim, an addendum,
 * an appendix or an added call wrote,
 * the digest of the call's canonical arguments and the instant it was first
 * spent. A row is never changed. It hangs on the task and
 * not on its draft, so a repeat after the send still finds the task; the
 * delete of a draft empties {@code task_id} by the store's own key, and an
 * empty task means the draft the first call created is gone. A row older than
 * twenty-four hours counts as absent and is deleted when its caller next
 * writes a key.
 */
@Entity
@Immutable
@Table(name = "idempotency_key", schema = "dispatch")
public class IdempotencyRecord extends RuntimeRow {

    @Column(name = "caller_subject", nullable = false, updatable = false)
    private String callerSubject;

    @Column(name = "idempotency_key", nullable = false, updatable = false)
    private String idempotencyKey;

    /** Absent once the draft the first call created was deleted, and on the key of a claim. */
    @Column(name = "task_id", updatable = false)
    private @Nullable Long taskId;

    /**
     * Absent but on the key of a claim, an addendum, an appendix or an added
     * call that wrote an act: the act the first call wrote.
     */
    @Column(name = "act_id", updatable = false)
    private @Nullable Long actId;

    /** Absent on a row written before the digest existed; this service writes it always. */
    @Column(name = "argument_digest", updatable = false)
    private @Nullable String argumentDigest;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** For the persistence provider only. */
    protected IdempotencyRecord() {
        // The provider fills every column from the row it reads.
    }

    IdempotencyRecord(UUID scopeId, String callerSubject, String key, long taskId,
                      String argumentDigest, Instant createdAt) {
        this(scopeId, callerSubject, key, argumentDigest, createdAt);
        this.taskId = taskId;
    }

    private IdempotencyRecord(UUID scopeId, String callerSubject, String key,
                              String argumentDigest, Instant createdAt) {
        super(scopeId);
        this.callerSubject = callerSubject;
        this.idempotencyKey = key;
        this.argumentDigest = argumentDigest;
        this.createdAt = createdAt;
    }

    /**
     * The key of a claim, hung on the act {@code claim} the first call wrote
     * (TAR-0004 2.8, D30), with the digest of its arguments.
     */
    static IdempotencyRecord ofClaim(UUID scopeId, String callerSubject, String key, long actId,
                                     String argumentDigest, Instant createdAt) {
        IdempotencyRecord claimKey = new IdempotencyRecord(scopeId, callerSubject, key,
            argumentDigest, createdAt);
        claimKey.actId = actId;
        return claimKey;
    }

    /**
     * The key of an addendum, hung on the act {@code annotate} the first call
     * wrote (D30, I17), with the digest of its arguments: a key names at most
     * one such act per caller.
     */
    static IdempotencyRecord ofAddendum(UUID scopeId, String callerSubject, String key,
                                        long actId, String argumentDigest, Instant createdAt) {
        return ofClaim(scopeId, callerSubject, key, actId, argumentDigest, createdAt);
    }

    /**
     * The key of an appendix, hung on the act {@code appendix_attach} the
     * first call wrote (D30, D46), with the digest of its arguments: a key
     * names at most one such act per caller.
     */
    static IdempotencyRecord ofAppendix(UUID scopeId, String callerSubject, String key,
                                        long actId, String argumentDigest, Instant createdAt) {
        return ofClaim(scopeId, callerSubject, key, actId, argumentDigest, createdAt);
    }

    /**
     * The key of a call a replaceable part added to an instance, hung on the
     * act {@code added_call} the first call wrote, with the digest of its
     * arguments; on no act where the call wrote none (REA-0029 D15 (5)).
     */
    static IdempotencyRecord ofAddedCall(UUID scopeId, String callerSubject, String key,
                                         @Nullable Long actId, String argumentDigest,
                                         Instant createdAt) {
        IdempotencyRecord addedKey = new IdempotencyRecord(scopeId, callerSubject, key,
            argumentDigest, createdAt);
        addedKey.actId = actId;
        return addedKey;
    }

    /** The task the first call created; empty once that draft was deleted, and for a claim. */
    public Optional<Long> taskId() {
        return Optional.ofNullable(taskId);
    }

    /**
     * The act the first call wrote, a claim, an addendum, an appendix or an
     * added call; empty on the key of a create, and of an added call that
     * wrote no act.
     */
    public Optional<Long> actId() {
        return Optional.ofNullable(actId);
    }

    /** Whether the arguments of a repeat are the ones of the first call. */
    public boolean sameArguments(String digest) {
        return digest.equals(argumentDigest);
    }
}
