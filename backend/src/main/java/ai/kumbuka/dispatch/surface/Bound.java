/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import ai.kumbuka.dispatch.domain.Appendix;
import ai.kumbuka.dispatch.domain.EnumerationValue;
import ai.kumbuka.dispatch.domain.PageRequest;
import ai.kumbuka.dispatch.domain.Question;

/**
 * A declared bound on a value, as a text names it.
 *
 * <p>A placeholder type of DEC-0043 R18. An enum, so the set of bounds a text
 * can name is the set declared here, each taken from the constant the service
 * enforces; a number a caller sent has no way to become one.
 */
public enum Bound {

    /** The most tasks one page of a listing holds (ADR-0049). */
    PAGE_SIZE_MAX(PageRequest.MAX_PAGE_SIZE),

    /** The most questions a bundle of an {@code ask} carries (D25). */
    QUESTIONS_MAX(Question.MAX_QUESTIONS),

    /** The fewest questions a bundle of an {@code ask} carries (D25). */
    QUESTIONS_MIN(Question.MIN_QUESTIONS),

    /** The fewest options a question with a selection offers (D25). */
    OPTIONS_MIN(Question.MIN_OPTIONS),

    /** The most options a question with a selection offers (D25). */
    OPTIONS_MAX(Question.MAX_OPTIONS),

    /** The most characters the text of a question has (D25). */
    QUESTION_TEXT_MAX(Question.MAX_TEXT),

    /** The most characters the label of an option has (D25). */
    OPTION_LABEL_MAX(Question.MAX_LABEL),

    /** The most characters an identifier of a question or an option has (D34). */
    IDENTIFIER_MAX(Question.MAX_IDENTIFIER),

    /** The most entries an answer carries: one per question of its bundle at most (D36). */
    ANSWERS_MAX(Question.MAX_QUESTIONS),

    /** The most characters the title of an appendix has (D46). */
    APPENDIX_TITLE_MAX(Appendix.MAX_TITLE),

    /** The most characters a value of an enumeration has (V3). */
    ENUMERATION_VALUE_MAX(EnumerationValue.MAX_VALUE);

    private final int value;

    Bound(int value) {
        this.value = value;
    }

    public int value() {
        return value;
    }

    @Override
    public String toString() {
        return String.valueOf(value);
    }
}
