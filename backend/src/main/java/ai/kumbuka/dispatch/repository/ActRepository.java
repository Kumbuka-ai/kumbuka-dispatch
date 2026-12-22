/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.repository;

import ai.kumbuka.dispatch.domain.Act;
import ai.kumbuka.dispatch.domain.Instance;
import ai.kumbuka.dispatch.domain.PageCursor;
import ai.kumbuka.dispatch.domain.PageRequest;
import ai.kumbuka.dispatch.tenancy.TenantBound;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.TypedQuery;
import jakarta.transaction.Transactional;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Every statement the writing of an act issues against {@code instance} and
 * {@code act} of the store line, and the reads of the acts the reads of a
 * task or an instance make: the acts of a task in their order, the acts of an
 * instance a page at a time, and the lease each act started.
 *
 * <p>JPA lives in this package, refusals stay above it, and an absent row is
 * an empty {@link Optional}. Every statement goes through the ORM, so the
 * tenant discriminator applies to each, and through a transaction the tenancy
 * binding has bound, so the row-level security of the store applies as well.
 * No read here locks.
 */
@ApplicationScoped
@TenantBound
public class ActRepository {

    private static final String P_SCOPE = "scope";
    private static final String P_INSTANCE = "instance";
    private static final String P_ACTS = "acts";

    /**
     * The lease an act started on a holding: the act, and the end of the lease.
     *
     * @param actId     the act that started it
     * @param expiresAt the end of the lease
     */
    public record LeaseEnd(long actId, Instant expiresAt) {
    }

    @Inject EntityManager em;

    /**
     * The instance in a scope, locked for the caller's transaction, as the row
     * stands under the lock: see {@link #underLock}.
     *
     * <p>The lock is what serialises the writers of one instance: a second
     * writer waits here until the first one's transaction ends, and then reads
     * the sequence the first one wrote.
     */
    @Transactional
    public Optional<Instance> lockInstance(UUID scopeId, long instanceId) {
        return em.createQuery("""
                SELECT i FROM Instance i WHERE i.id = :instance AND i.scopeId = :scope
                """, Instance.class)
            .setParameter(P_INSTANCE, instanceId)
            .setParameter(P_SCOPE, scopeId)
            .setLockMode(LockModeType.PESSIMISTIC_WRITE)
            .getResultList()
            .stream()
            .findFirst()
            .map(this::underLock);
    }

    /** The highest sequence among the acts of an instance; 0 where it has none. */
    @Transactional
    public int lastSequence(UUID scopeId, long instanceId) {
        Integer last = em.createQuery("""
                SELECT MAX(a.sequence) FROM Act a
                WHERE a.instanceId = :instance AND a.scopeId = :scope
                """, Integer.class)
            .setParameter(P_INSTANCE, instanceId)
            .setParameter(P_SCOPE, scopeId)
            .getSingleResult();
        return last == null ? 0 : last;
    }

    /** The time of the last act of an instance; empty where it has none. */
    @Transactional
    public Optional<Instant> lastAt(UUID scopeId, long instanceId) {
        return Optional.ofNullable(em.createQuery("""
                SELECT MAX(a.at) FROM Act a
                WHERE a.instanceId = :instance AND a.scopeId = :scope
                """, Instant.class)
            .setParameter(P_INSTANCE, instanceId)
            .setParameter(P_SCOPE, scopeId)
            .getSingleResult());
    }

    /**
     * The time of the last act on an instance itself, about no task of it: the
     * instance's conflict token. Empty where none stands.
     */
    @Transactional
    public Optional<Instant> lastInstanceAt(UUID scopeId, long instanceId) {
        return Optional.ofNullable(em.createQuery("""
                SELECT MAX(a.at) FROM Act a
                WHERE a.instanceId = :instance AND a.scopeId = :scope AND a.taskId IS NULL
                """, Instant.class)
            .setParameter(P_INSTANCE, instanceId)
            .setParameter(P_SCOPE, scopeId)
            .getSingleResult());
    }

    /**
     * The time of the last act on a task but a {@code tag}, an {@code untag},
     * an {@code appendix_attach} or a {@code take_up_refused}: its conflict
     * token from its first send on (D29 with the line of the catalogue on
     * tags, which leave the token as it stands, D46 on appendices, which do
     * the same, and REA-0029 D12 (2) on a refused take-up, which changes
     * nothing of the task). Empty where the task has no such act, as a draft
     * never sent.
     */
    @Transactional
    public Optional<Instant> lastTaskAt(UUID scopeId, long taskId) {
        return Optional.ofNullable(em.createQuery("""
                SELECT MAX(a.at) FROM Act a WHERE a.taskId = :task AND a.scopeId = :scope
                  AND a.kind NOT IN ('tag', 'untag', 'appendix_attach', 'take_up_refused')
                """, Instant.class)
            .setParameter("task", taskId)
            .setParameter(P_SCOPE, scopeId)
            .getSingleResult());
    }

    /** Appends an act and writes it at once, so a refusal of the store falls in this call. */
    @Transactional
    public Act append(Act act) {
        em.persist(act);
        em.flush();
        return act;
    }

    /** The act of this surrogate in one scope, if there is one. */
    @Transactional
    public Optional<Act> find(UUID scopeId, long actId) {
        return em.createQuery("""
                SELECT a FROM Act a WHERE a.id = :act AND a.scopeId = :scope
                """, Act.class)
            .setParameter("act", actId)
            .setParameter(P_SCOPE, scopeId)
            .getResultList()
            .stream()
            .findFirst();
    }

    /** The acts on a task, in the order of their sequence; empty for a draft never sent. */
    @Transactional
    public List<Act> ofTask(UUID scopeId, long taskId) {
        return em.createQuery("""
                SELECT a FROM Act a WHERE a.scopeId = :scope AND a.taskId = :task
                ORDER BY a.sequence
                """, Act.class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter("task", taskId)
            .getResultList();
    }

    /**
     * The youngest act on an instance itself, about no task of it, of one of
     * the kinds named; empty where it has none.
     *
     * @param kinds the kinds as the store writes them
     */
    @Transactional
    public Optional<Act> youngestOnInstance(UUID scopeId, long instanceId, List<String> kinds) {
        return em.createQuery("""
                SELECT a FROM Act a
                WHERE a.scopeId = :scope AND a.instanceId = :instance AND a.taskId IS NULL
                  AND a.kind IN :kinds
                ORDER BY a.sequence DESC
                """, Act.class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter(P_INSTANCE, instanceId)
            .setParameter("kinds", kinds)
            .setMaxResults(1)
            .getResultList()
            .stream()
            .findFirst();
    }

    /** The acts of these surrogates in one scope, in the order of their sequence. */
    @Transactional
    public List<Act> byIds(UUID scopeId, Collection<Long> actIds) {
        if (actIds.isEmpty()) {
            return List.of();
        }
        return em.createQuery("""
                SELECT a FROM Act a WHERE a.scopeId = :scope AND a.id IN :acts
                ORDER BY a.sequence
                """, Act.class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter(P_ACTS, actIds)
            .getResultList();
    }

    /** The leases these acts started, each with its end; an act that started none has no row. */
    @Transactional
    public List<LeaseEnd> leasesStartedBy(UUID scopeId, Collection<Long> actIds) {
        if (actIds.isEmpty()) {
            return List.of();
        }
        return em.createQuery("""
                SELECT l.actId, l.expiresAt FROM Lease l
                WHERE l.scopeId = :scope AND l.actId IN :acts
                """, Object[].class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter(P_ACTS, actIds)
            .getResultList()
            .stream()
            .map(row -> new LeaseEnd(((Number) row[0]).longValue(), (Instant) row[1]))
            .toList();
    }

    /**
     * One page of the acts of an instance, in the order and after the
     * position the page names (ADR-0049, C9.3): one act more than the page
     * holds, whose presence says that another page follows.
     *
     * @param after the position the page continues after; absent for the first page
     */
    @Transactional
    public List<Act> trace(UUID scopeId, long instanceId, PageRequest page,
                           PageCursor.@Nullable Position after) {
        KeysetClause keyset = KeysetClause.ofActs(page);
        TypedQuery<Act> query = em.createQuery("""
                SELECT a FROM Act a WHERE a.scopeId = :scope AND a.instanceId = :instance
                """ + (after == null ? "" : keyset.after()) + keyset.orderBy(), Act.class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter(P_INSTANCE, instanceId)
            .setMaxResults(KeysetClause.rowsRead(page));
        if (after != null) {
            keyset.bind(query, after);
        }
        return query.getResultList();
    }

    /**
     * The row as it stands under the lock just taken, also where this
     * transaction read it before: the persistence context would otherwise
     * answer the object it holds, read before the lock.
     */
    private <T> T underLock(T entity) {
        em.refresh(entity);
        return entity;
    }
}
