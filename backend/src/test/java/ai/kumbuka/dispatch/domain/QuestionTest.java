/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A question of a bundle (D25, D34): a length counts code points, as the
 * store's {@code char_length} does, and a question answered in free text
 * alone admits free text whatever was asked.
 */
class QuestionTest {

    private static final String GRIN = new String(Character.toChars(0x1F600));

    @Test
    void a_length_counts_code_points_and_not_utf_16_units() {
        String text = GRIN.repeat(1000);
        assertThat(text.length()).as("two UTF-16 units each").isEqualTo(2000);
        assertThat(Question.length(text)).isEqualTo(1000);
        assertThat(Question.length("a" + GRIN)).isEqualTo(2);
    }

    @Test
    void a_question_answered_in_free_text_alone_admits_free_text() {
        assertThat(new Question("q", "t", Question.Selection.NONE, true, false, List.of())
            .freeTextAdmitted()).isTrue();
        assertThat(new Question("q", "t", Question.Selection.ONE, true, false, List.of())
            .freeTextAdmitted()).isFalse();
        assertThat(Question.Selection.MANY.wireName()).isEqualTo("many");
    }
}
