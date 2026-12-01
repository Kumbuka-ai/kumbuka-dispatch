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
 * <p>Mapped with the kind an {@code ask} writes: the text of one question,
 * hung on the act {@code ask} and on its question, as plain text. The texts of
 * a bundle stand here and never in {@code content}. Answers and addenda are
 * the kinds of other acts and are mapped by the change that writes them.
 */
@Entity
@Immutable
@Table(name = "elicitation_content", schema = "dispatch")
public class ElicitationContent extends RuntimeRow {

    /** The kinds of text of the complex this service writes, as the store names them. */
    public enum Kind {
        QUESTION;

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

    @Column(name = "media_type", nullable = false, updatable = false)
    private String mediaType;

    @Column(name = "body", nullable = false, updatable = false)
    private String body;

    /** For the persistence provider only. */
    protected ElicitationContent() {
        // The provider fills every column from the row it reads.
    }

    private ElicitationContent(UUID scopeId, long actId, Kind kind, long questionId,
                               String body) {
        super(scopeId);
        this.actId = actId;
        this.kind = kind.wireName();
        this.questionId = questionId;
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
        return new ElicitationContent(scopeId, askActId, Kind.QUESTION, questionId, text);
    }
}
