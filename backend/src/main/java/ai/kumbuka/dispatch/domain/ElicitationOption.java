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
 * An option a question of a bundle offers: a row of {@code
 * dispatch.elicitation_option} of the store line (V5, D25), by the identifier
 * the asker gave it, its label and its place among the options of its
 * question, from 1. Insert-only. Its label is a system field (D23): no log
 * line carries it.
 */
@Entity
@Immutable
@Table(name = "elicitation_option", schema = "dispatch")
public class ElicitationOption extends RuntimeRow {

    @Column(name = "question_id", nullable = false, updatable = false)
    private Long questionId;

    @Column(name = "identifier", nullable = false, updatable = false)
    private String identifier;

    @Column(name = "label", nullable = false, updatable = false)
    private String label;

    @Column(name = "ordinal", nullable = false, updatable = false)
    private int ordinal;

    /** For the persistence provider only. */
    protected ElicitationOption() {
        // The provider fills every column from the row it reads.
    }

    /**
     * An option of a question, at its place.
     *
     * @param questionId the question that offers it
     * @param ordinal    the place of the option among those of its question, from 1
     */
    ElicitationOption(UUID scopeId, long questionId, int ordinal, Question.Option option) {
        super(scopeId);
        this.questionId = questionId;
        this.identifier = option.identifier();
        this.label = option.label();
        this.ordinal = ordinal;
    }

    /** The question that offers the option. */
    public long questionId() {
        return questionId;
    }

    /** The place of the option among those of its question, from 1. */
    public int ordinal() {
        return ordinal;
    }

    /** The asker's identifier of the option, unique in its question. */
    public String identifier() {
        return identifier;
    }
}
