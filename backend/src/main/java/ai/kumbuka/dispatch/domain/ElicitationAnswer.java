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
 * The answer an act {@code answer} gives to one question of a bundle: a row of
 * {@code dispatch.elicitation_answer} of the store line (V5, D20, D25).
 * Insert-only.
 *
 * <p>The options it chooses stand apart, in {@link ElicitationAnswerOption},
 * and its text in {@link ElicitationContent}. That {@code answer_act_id} names
 * an act of the kind {@code answer}, and that the question is one of the
 * youngest {@code ask} of the same task, is the service's to hold, which the
 * store leaves to it: the one call that writes an answer is {@code answer},
 * under the act it wrote, against the bundle it read under the task's lock.
 */
@Entity
@Immutable
@Table(name = "elicitation_answer", schema = "dispatch")
public class ElicitationAnswer extends RuntimeRow {

    @Column(name = "answer_act_id", nullable = false, updatable = false)
    private Long answerActId;

    @Column(name = "question_id", nullable = false, updatable = false)
    private Long questionId;

    /** For the persistence provider only. */
    protected ElicitationAnswer() {
        // The provider fills every column from the row it reads.
    }

    /**
     * The answer to one question.
     *
     * @param answerActId the act {@code answer} that gives it
     * @param questionId  the question it answers
     */
    ElicitationAnswer(UUID scopeId, long answerActId, long questionId) {
        super(scopeId);
        this.answerActId = answerActId;
        this.questionId = questionId;
    }

    /** The act {@code answer} that gives the answer. */
    public long answerActId() {
        return answerActId;
    }

    /** The question the answer answers. */
    public long questionId() {
        return questionId;
    }
}
