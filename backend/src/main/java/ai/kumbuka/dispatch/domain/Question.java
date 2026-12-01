/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * One question of the bundle an {@code ask} carries (REA-0010 D25, D34;
 * concept of process interaction, section 4a), and the bounds of a bundle.
 *
 * <p><strong>The bounds are parameters of the protocol</strong> (D25): hard,
 * the same for every tenant, and written here once. The form check of the
 * surface refuses a bundle beyond any of them, typed, before the call reaches
 * the kernel, so that no bundle meets a constraint of the store first. A
 * length counts as the store counts it, by {@code char_length}: in code
 * points, not in UTF-16 units ({@link #length}).
 *
 * <p>A question without a selection admits free text, whatever was asked:
 * the store holds no such question otherwise ({@code
 * ck_elicitation_question_free_text}).
 *
 * @param identifier       the asker's identifier of the question, unique in its bundle
 * @param text             what is asked
 * @param selection        how many of its options an answer chooses
 * @param required         whether an answer is required
 * @param freeTextAdmitted whether an answer may be free text; always for {@link Selection#NONE}
 * @param options          the options offered, in their order; none for {@link Selection#NONE}
 */
public record Question(String identifier, String text, Selection selection, boolean required,
                       boolean freeTextAdmitted, List<Option> options) {

    /** The fewest questions a bundle carries. */
    public static final int MIN_QUESTIONS = 1;

    /** The most questions a bundle carries. */
    public static final int MAX_QUESTIONS = 8;

    /** The fewest options a question with a selection offers. */
    public static final int MIN_OPTIONS = 2;

    /** The most options a question with a selection offers. */
    public static final int MAX_OPTIONS = 12;

    /** The most characters the text of a question has, as the store counts them. */
    public static final int MAX_TEXT = 2000;

    /** The most characters the label of an option has, as the store counts them. */
    public static final int MAX_LABEL = 200;

    /** The most characters an identifier of a question or an option has. */
    public static final int MAX_IDENTIFIER = 64;

    /** The form of an identifier of a question or an option (D34). */
    public static final Pattern IDENTIFIER_FORM =
        Pattern.compile("[A-Za-z0-9][A-Za-z0-9._-]{0," + (MAX_IDENTIFIER - 1) + "}");

    /** How many of its options an answer to a question chooses. */
    public enum Selection {
        /** None: the answer is free text. */
        NONE,
        /** Exactly one. */
        ONE,
        /** One or more. */
        MANY;

        /** The selection as the store and the surface write it. */
        public String wireName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * One option of a question.
     *
     * @param identifier the asker's identifier of the option, unique in its question
     * @param label      what the option says, distinct from the other labels of its question
     */
    public record Option(String identifier, String label) {
    }

    public Question {
        freeTextAdmitted = freeTextAdmitted || selection == Selection.NONE;
        options = List.copyOf(options);
    }

    /** The length of a text as the store counts it: in code points (D34). */
    public static int length(String text) {
        return text.codePointCount(0, text.length());
    }
}
