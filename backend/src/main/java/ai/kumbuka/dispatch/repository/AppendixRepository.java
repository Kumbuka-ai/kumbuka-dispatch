/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.repository;

import ai.kumbuka.dispatch.domain.Appendix;
import ai.kumbuka.dispatch.tenancy.TenantBound;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Every statement on {@code dispatch.appendix} of the store line: the insert
 * of an appendix, the next ordinal of a task, the number of its appendices,
 * the appendix an act wrote, and a page of the appendices of one task in the
 * order of their ordinal (REA-0010 D46).
 *
 * <p>JPA lives in this package, refusals stay above it, and an absent row is
 * an empty {@link Optional}. Every statement goes through the ORM, so the
 * tenant discriminator applies to each, and through a transaction the tenancy
 * binding has bound, so the row-level security of the store applies as well;
 * every one names the scope beside the tenant. No statement here locks: the
 * writer of an appendix holds the lock of the task's row before it asks for
 * the next ordinal.
 */
@ApplicationScoped
@TenantBound
public class AppendixRepository {

    private static final String P_SCOPE = "scope";
    private static final String P_TASK = "task";

    @Inject EntityManager em;

    /** Writes an appendix at once, so a refusal of the store falls in this call. */
    @Transactional
    public Appendix insert(Appendix appendix) {
        em.persist(appendix);
        em.flush();
        return appendix;
    }

    /**
     * The ordinal the next appendix of a task takes: one past the highest it
     * carries, 1 where it carries none. Read under the lock of the task's row
     * its writer holds, so that two writers of one task take n and n + 1.
     */
    @Transactional
    public long nextOrdinal(UUID scopeId, long taskId) {
        Long highest = em.createQuery("""
                SELECT MAX(p.ordinal) FROM Appendix p
                WHERE p.scopeId = :scope AND p.taskId = :task
                """, Long.class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter(P_TASK, taskId)
            .getSingleResult();
        return highest == null ? 1 : Math.addExact(highest, 1);
    }

    /** How many appendices a task carries; 0 where it carries none. */
    @Transactional
    public long count(UUID scopeId, long taskId) {
        return em.createQuery("""
                SELECT COUNT(p) FROM Appendix p
                WHERE p.scopeId = :scope AND p.taskId = :task
                """, Long.class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter(P_TASK, taskId)
            .getSingleResult();
    }

    /** The appendix an act {@code appendix_attach} wrote; empty where the act wrote none. */
    @Transactional
    public Optional<Appendix> ofAct(UUID scopeId, long actId) {
        return em.createQuery("""
                SELECT p FROM Appendix p WHERE p.scopeId = :scope AND p.actId = :act
                """, Appendix.class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter("act", actId)
            .getResultList()
            .stream()
            .findFirst();
    }

    /**
     * One page of the appendices of a task, in the order of their ordinal,
     * after the ordinal the page continues after: at most {@code rows}, which
     * the caller asks for as one more than the page holds, so that the
     * presence of the last says another page follows (ADR-0049, C9.3).
     *
     * @param after the ordinal of the last appendix of the page before; absent
     *              for the first page
     */
    @Transactional
    public List<Appendix> page(UUID scopeId, long taskId, @Nullable Long after, int rows) {
        return em.createQuery("""
                SELECT p FROM Appendix p
                WHERE p.scopeId = :scope AND p.taskId = :task AND p.ordinal > :after
                ORDER BY p.ordinal
                """, Appendix.class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter(P_TASK, taskId)
            .setParameter("after", after == null ? 0L : after)
            .setMaxResults(rows)
            .getResultList();
    }
}
