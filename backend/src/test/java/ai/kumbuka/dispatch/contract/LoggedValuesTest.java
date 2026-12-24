/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.contract;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The check of the captured log lines the conformance probe of the control
 * fields makes ({@link LoggedValues}), on lines written here: a value refused
 * is found bare and as a JSON string, and not where a letter or a digit
 * touches it. Every line and every expectation is a literal of this class.
 */
class LoggedValuesTest {

    @Test
    void a_short_value_standing_bare_in_a_line_is_found() {
        assertThat(LoggedValues.carries("value P1W refused", "P1W")).isTrue();
        assertThat(LoggedValues.carries("refused: 24:00:00", "24:00:00")).isTrue();
        assertThat(LoggedValues.carries("24:00:00 is no time", "24:00:00")).isTrue();
        assertThat(LoggedValues.carries("[PT1.5M]", "PT1.5M")).isTrue();
        assertThat(LoggedValues.carries("at -PT1S, refused", "-PT1S")).isTrue();
        assertThat(LoggedValues.carries("P", "P")).isTrue();
    }

    @Test
    void a_value_as_the_json_string_it_was_sent_in_is_found() {
        assertThat(LoggedValues.carries("{\"one_duration\":\"P1W\"}", "P1W")).isTrue();
        assertThat(LoggedValues.carries("a\"24:00:00\"b", "24:00:00")).isTrue();
    }

    @Test
    void a_value_of_12_characters_or_more_is_found_wherever_it_stands() {
        assertThat(LoggedValues.carries("x2026-12-20T10:18:60Zx", "2026-12-20T10:18:60Z"))
            .isTrue();
        assertThat(LoggedValues.carries("at 12:00:00.12345", "12:00:00.1234")).isTrue();
        assertThat(LoggedValues.carries("at 12:00:00.123", "12:00:00.1234")).isFalse();
    }

    @Test
    void a_value_a_letter_or_a_digit_touches_is_not_found_bare() {
        assertThat(LoggedValues.carries("value P1WX refused", "P1W")).isFalse();
        assertThat(LoggedValues.carries("value xP1W refused", "P1W")).isFalse();
        assertThat(LoggedValues.carries("at 124:00:00", "24:00:00")).isFalse();
        assertThat(LoggedValues.carries("at 24:00:001", "24:00:00")).isFalse();
        assertThat(LoggedValues.carries("written: start on 17 in scope PT1S", "PT")).isFalse();
        assertThat(LoggedValues.carries("HTTP/1.1 400", "P")).isFalse();
    }
}
