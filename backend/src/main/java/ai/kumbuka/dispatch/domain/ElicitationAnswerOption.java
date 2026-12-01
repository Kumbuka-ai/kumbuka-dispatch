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
 * An option an answer chooses: a row of {@code
 * dispatch.elicitation_answer_option} of the store line (V5, D25). Insert-only.
 *
 * <p>It names the question of its answer beside the option, and the store
 * keys both to that one question; the service names an option only among the
 * options of the question it answers, so no row meets that key as a refusal.
 */
@Entity
@Immutable
@Table(name = "elicitation_answer_option", schema = "dispatch")
public class ElicitationAnswerOption extends RuntimeRow {

    @Column(name = "answer_id", nullable = false, updatable = false)
    private Long answerId;

    @Column(name = "question_id", nullable = false, updatable = false)
    private Long questionId;

    @Column(name = "option_id", nullable = false, updatable = false)
    private Long optionId;

    /** For the persistence provider only. */
    protected ElicitationAnswerOption() {
        // The provider fills every column from the row it reads.
    }

    /**
     * An option chosen by an answer.
     *
     * @param answer   the answer that chooses it
     * @param optionId the option, one of the question the answer answers
     */
    ElicitationAnswerOption(UUID scopeId, ElicitationAnswer answer, long optionId) {
        super(scopeId);
        this.answerId = answer.id();
        this.questionId = answer.questionId();
        this.optionId = optionId;
    }

    /** The answer that chooses the option. */
    public long answerId() {
        return answerId;
    }

    /** The option chosen. */
    public long optionId() {
        return optionId;
    }
}
