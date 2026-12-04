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

import java.util.Locale;
import java.util.UUID;

/**
 * A question of the bundle an act {@code ask} carries: a row of {@code
 * dispatch.elicitation_question} of the store line (V5, D20, D25), by the
 * identifier the asker gave it and its place in the bundle, from 1.
 * Insert-only.
 *
 * <p>Its text stands apart, in {@link ElicitationContent}, and its options in
 * {@link ElicitationOption}. That {@code ask_act_id} names an act of the kind
 * {@code ask} is the service's to hold, which the store leaves to it: the one
 * call that writes a question is {@code ask}, under the act it wrote.
 */
@Entity
@Immutable
@Table(name = "elicitation_question", schema = "dispatch")
public class ElicitationQuestion extends RuntimeRow {

    @Column(name = "ask_act_id", nullable = false, updatable = false)
    private Long askActId;

    @Column(name = "identifier", nullable = false, updatable = false)
    private String identifier;

    @Column(name = "ordinal", nullable = false, updatable = false)
    private int ordinal;

    @Column(name = "selection", nullable = false, updatable = false)
    private String selection;

    @Column(name = "free_text_admitted", nullable = false, updatable = false)
    private boolean freeTextAdmitted;

    @Column(name = "required", nullable = false, updatable = false)
    private boolean required;

    /** For the persistence provider only. */
    protected ElicitationQuestion() {
        // The provider fills every column from the row it reads.
    }

    /**
     * A question of a bundle, at its place.
     *
     * @param askActId the act {@code ask} that carries the bundle
     * @param ordinal  the place of the question in its bundle, from 1
     */
    ElicitationQuestion(UUID scopeId, long askActId, int ordinal, Question question) {
        super(scopeId);
        this.askActId = askActId;
        this.identifier = question.identifier();
        this.ordinal = ordinal;
        this.selection = question.selection().wireName();
        this.freeTextAdmitted = question.freeTextAdmitted();
        this.required = question.required();
    }

    /** The act {@code ask} whose bundle the question belongs to. */
    public long askActId() {
        return askActId;
    }

    /** The place of the question in its bundle, from 1. */
    public int ordinal() {
        return ordinal;
    }

    /** The asker's identifier of the question, unique in its bundle. */
    public String identifier() {
        return identifier;
    }

    /** How many of its options an answer chooses, as the store writes it. */
    public Question.Selection selection() {
        return Question.Selection.valueOf(selection.toUpperCase(Locale.ROOT));
    }

    /** Whether an answer may be free text; always for a question without a selection. */
    public boolean freeTextAdmitted() {
        return freeTextAdmitted;
    }

    /** Whether the question needs an answer. */
    public boolean required() {
        return required;
    }
}
