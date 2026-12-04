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

import java.util.Locale;
import java.util.UUID;

/**
 * A text of the elicitation complex: a row of {@code
 * dispatch.elicitation_content} of the store line (V5, D20), hung on the act
 * that wrote it. Insert-only, and never evaluated.
 *
 * <p>Mapped with the kinds an {@code ask} and an {@code answer} write: the
 * text of one question, hung on the act {@code ask} and on its question, and
 * the text of one answer, hung on the act {@code answer} and on its answer,
 * each as plain text. The texts of a bundle and of its answer stand here and
 * never in {@code content}; an answer without a text writes none, not even an
 * empty one (D37). An addendum is the text an {@code annotate} writes on its
 * act: it supplements the text of an answer, or where the answer carries none
 * the text of the question it answers (D37), by the column that names it.
 */
@Entity
@Immutable
@Table(name = "elicitation_content", schema = "dispatch")
public class ElicitationContent extends RuntimeRow {

    /** The kinds of text of the complex this service writes, as the store names them. */
    public enum Kind {
        QUESTION, ANSWER, ADDENDUM;

        /** The kind as the store writes it. */
        public String wireName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    @Column(name = "act_id", nullable = false, updatable = false)
    private Long actId;

    @Column(name = "kind", nullable = false, updatable = false)
    private String kind;

    /** Absent but on the text of a question. */
    @Column(name = "question_id", updatable = false)
    private @Nullable Long questionId;

    /** Absent but on the text of an answer. */
    @Column(name = "answer_id", updatable = false)
    private @Nullable Long answerId;

    /** Absent but on an addendum: the text of the complex it supplements. */
    @Column(name = "supplements_content_id", updatable = false)
    private @Nullable Long supplementsContentId;

    @Column(name = "media_type", nullable = false, updatable = false)
    private String mediaType;

    @Column(name = "body", nullable = false, updatable = false)
    private String body;

    /** For the persistence provider only. */
    protected ElicitationContent() {
        // The provider fills every column from the row it reads.
    }

    /**
     * A text of the complex on the act that wrote it.
     *
     * @param questionId the question the text belongs to; absent but for {@link Kind#QUESTION}
     * @param answerId   the answer the text belongs to; absent but for {@link Kind#ANSWER}
     */
    private ElicitationContent(UUID scopeId, long actId, Kind kind, @Nullable Long questionId,
                               @Nullable Long answerId, String body) {
        super(scopeId);
        this.actId = actId;
        this.kind = kind.wireName();
        this.questionId = questionId;
        this.answerId = answerId;
        this.mediaType = Content.PLAIN;
        this.body = body;
    }

    /**
     * The text of a question, written by the act {@code ask} that carries it.
     *
     * @param askActId   the act {@code ask}
     * @param questionId the question the text belongs to
     */
    static ElicitationContent question(UUID scopeId, long askActId, long questionId,
                                       String text) {
        return new ElicitationContent(scopeId, askActId, Kind.QUESTION, questionId, null, text);
    }

    /**
     * The text of an answer, written by the act {@code answer} that gives it.
     *
     * @param answer the answer the text belongs to, written by that act
     */
    static ElicitationContent answer(UUID scopeId, ElicitationAnswer answer, String text) {
        return new ElicitationContent(scopeId, answer.answerActId(), Kind.ANSWER, null,
            answer.id(), text);
    }

    /**
     * An addendum, written by the act {@code annotate}: it supplements the
     * text of an answer, or the text of the question an answer without a text
     * answers (D37).
     *
     * @param supplements the text of the complex it supplements
     */
    static ElicitationContent addendum(UUID scopeId, long actId, long supplements, String text) {
        ElicitationContent addendum = new ElicitationContent(scopeId, actId, Kind.ADDENDUM, null,
            null, text);
        addendum.supplementsContentId = supplements;
        return addendum;
    }
}
