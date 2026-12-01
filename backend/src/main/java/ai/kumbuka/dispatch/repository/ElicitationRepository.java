/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.repository;

import ai.kumbuka.dispatch.domain.Act;
import ai.kumbuka.dispatch.domain.ElicitationAnswer;
import ai.kumbuka.dispatch.domain.ElicitationAnswerOption;
import ai.kumbuka.dispatch.domain.ElicitationContent;
import ai.kumbuka.dispatch.domain.ElicitationOption;
import ai.kumbuka.dispatch.domain.ElicitationQuestion;
import ai.kumbuka.dispatch.tenancy.TenantBound;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Every statement the calls {@code ask} and {@code answer} issue against the
 * elicitation complex (V5, D20): {@code ask} writes {@code
 * elicitation_question}, {@code elicitation_option} and the texts of its
 * questions in {@code elicitation_content}; {@code answer} reads the youngest
 * bundle of its task and writes {@code elicitation_answer}, {@code
 * elicitation_answer_option} and the texts of its answers.
 *
 * <p>JPA lives in this package, refusals stay above it, and an absent row is
 * an empty {@link Optional}. Every statement goes through the ORM, so the
 * tenant discriminator applies to each, and through a transaction the tenancy
 * binding has bound, so the row-level security of the store applies as well.
 * Every read names the scope beside the tenant the discriminator adds. Nothing
 * here locks: both calls read and write under the lock of their task's row,
 * which {@link TaskRepository#lockTask} takes, and the reads of a task read
 * the texts of the complex without a lock.
 */
@ApplicationScoped
@TenantBound
public class ElicitationRepository {

    private static final String P_SCOPE = "scope";

    @Inject EntityManager em;

    /**
     * One text of the complex an act wrote, as the reads of a task read it.
     *
     * @param id          the text's surrogate
     * @param actId       the act that wrote it
     * @param kind        its kind, as the store names it: question, answer or addendum
     * @param body        the text
     * @param supplements the text of the complex an addendum supplements; absent but on one
     * @param question    the identifier of the question a question's text or an
     *                    answer's text belongs to; absent on an addendum
     */
    public record TextRow(long id, long actId, String kind, String body,
                          @Nullable Long supplements, @Nullable String question) {
    }

    /**
     * One option a question offers, as the read of a task names it: by its
     * identifier and its label.
     *
     * @param questionId the question that offers it
     * @param identifier the asker's identifier of the option
     * @param label      what the option says
     */
    public record OptionRow(long questionId, String identifier, String label) {
    }

    /** The options the questions of a bundle offer, by question and in their order. */
    @Transactional
    public List<OptionRow> optionsOf(UUID scopeId, Collection<Long> questionIds) {
        if (questionIds.isEmpty()) {
            return List.of();
        }
        return em.createQuery("""
                SELECT o.questionId, o.identifier, o.label FROM ElicitationOption o
                WHERE o.scopeId = :scope AND o.questionId IN :questions
                ORDER BY o.questionId, o.ordinal
                """, Object[].class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter("questions", questionIds)
            .getResultList()
            .stream()
            .map(row -> new OptionRow(((Number) row[0]).longValue(), (String) row[1],
                (String) row[2]))
            .toList();
    }

    /**
     * The texts of the complex these acts wrote, in the order of their acts
     * and of their writing, each with the identifier of its question.
     */
    @Transactional
    public List<TextRow> textsOf(UUID scopeId, Collection<Long> actIds) {
        if (actIds.isEmpty()) {
            return List.of();
        }
        return em.createQuery("""
                SELECT e.id, e.actId, e.kind, e.body, e.supplementsContentId,
                       q.identifier, aq.identifier
                FROM ElicitationContent e JOIN Act a ON a.id = e.actId
                LEFT JOIN ElicitationQuestion q ON q.id = e.questionId
                LEFT JOIN ElicitationAnswer an ON an.id = e.answerId
                LEFT JOIN ElicitationQuestion aq ON aq.id = an.questionId
                WHERE e.scopeId = :scope AND e.actId IN :acts
                ORDER BY a.sequence, e.id
                """, Object[].class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter("acts", actIds)
            .getResultList()
            .stream()
            .map(row -> new TextRow(((Number) row[0]).longValue(), ((Number) row[1]).longValue(),
                (String) row[2], (String) row[3], (Long) row[4],
                row[5] != null ? (String) row[5] : (String) row[6]))
            .toList();
    }

    /**
     * The youngest act {@code ask} of a task: the one whose bundle an {@code
     * answer} answers (data model A.5); empty where the task has none.
     */
    @Transactional
    public Optional<Act> youngestAsk(UUID scopeId, long taskId) {
        return em.createQuery("""
                SELECT a FROM Act a WHERE a.scopeId = :scope AND a.taskId = :task
                AND a.kind = 'ask' ORDER BY a.sequence DESC
                """, Act.class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter("task", taskId)
            .setMaxResults(1)
            .getResultList()
            .stream()
            .findFirst();
    }

    /** The questions of the bundle an act {@code ask} carries, in their order. */
    @Transactional
    public List<ElicitationQuestion> questions(UUID scopeId, long askActId) {
        return em.createQuery("""
                SELECT q FROM ElicitationQuestion q WHERE q.scopeId = :scope
                AND q.askActId = :ask ORDER BY q.ordinal
                """, ElicitationQuestion.class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter("ask", askActId)
            .getResultList();
    }

    /** The options the questions of a bundle offer, by question and in their order. */
    @Transactional
    public List<ElicitationOption> options(UUID scopeId, List<Long> questionIds) {
        return em.createQuery("""
                SELECT o FROM ElicitationOption o WHERE o.scopeId = :scope
                AND o.questionId IN :questions ORDER BY o.questionId, o.ordinal
                """, ElicitationOption.class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter("questions", questionIds)
            .getResultList();
    }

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

    /**
     * Writes the answer to one question and flushes at once, so that its
     * options and its text can name it by its surrogate.
     */
    @Transactional
    public ElicitationAnswer insertAnswer(ElicitationAnswer answer) {
        em.persist(answer);
        em.flush();
        return answer;
    }

    /** Writes the options an answer chooses, and flushes once after them. */
    @Transactional
    public void insertChoices(List<ElicitationAnswerOption> choices) {
        choices.forEach(em::persist);
        em.flush();
    }

    /** Writes the text of an answer, and flushes. */
    @Transactional
    public void insertText(ElicitationContent text) {
        em.persist(text);
        em.flush();
    }
}
