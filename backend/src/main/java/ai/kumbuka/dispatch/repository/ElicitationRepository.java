/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.repository;

import ai.kumbuka.dispatch.domain.ElicitationContent;
import ai.kumbuka.dispatch.domain.ElicitationOption;
import ai.kumbuka.dispatch.domain.ElicitationQuestion;
import ai.kumbuka.dispatch.tenancy.TenantBound;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;

import java.util.List;

/**
 * Every statement the call {@code ask} issues against the elicitation
 * complex: {@code elicitation_question}, {@code elicitation_option} and
 * {@code elicitation_content} (V5, D20).
 *
 * <p>JPA lives in this package, refusals stay above it. Every statement goes
 * through the ORM, so the tenant discriminator applies to each, and through a
 * transaction the tenancy binding has bound, so the row-level security of the
 * store applies as well. Nothing here locks: {@code ask} writes under the lock
 * of its task's row, which {@link TaskRepository#lockTask} takes.
 */
@ApplicationScoped
@TenantBound
public class ElicitationRepository {

    @Inject EntityManager em;

    /**
     * Writes a question of a bundle and flushes at once, so that its options
     * and its text can name it by its surrogate.
     */
    @Transactional
    public ElicitationQuestion insert(ElicitationQuestion question) {
        em.persist(question);
        em.flush();
        return question;
    }

    /** Writes the options and the text of a question, and flushes once after them. */
    @Transactional
    public void insert(List<ElicitationOption> options, ElicitationContent text) {
        options.forEach(em::persist);
        em.persist(text);
        em.flush();
    }
}
