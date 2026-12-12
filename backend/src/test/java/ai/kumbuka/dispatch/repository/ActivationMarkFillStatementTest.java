/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.repository;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The fill the service runs under the tenant of a call is the statement of
 * V10 section 6 with the one predicate of REA-0026 D27 and nothing else: a
 * version in state {@code draft} takes no mark and does not count as the
 * highest version of its selector (D17, D27).
 *
 * <p>The expectation is the migration's text, read between its two marker
 * lines, and the two lines of the predicate written here; nothing is read off
 * the statement but the statement itself. Whitespace is the layout of either
 * text and is not compared, and neither is the semicolon that ends a statement
 * of a migration file and is no part of one sent alone.
 *
 * <p>RED STATE, observed 2026-12-11 when this test was written: compared with
 * the semicolon, the two differed in that character alone.
 *
 * <p>Runs as a plain unit test: it reads a resource and needs no database.
 */
class ActivationMarkFillStatementTest {

    private static final String V10 = "/db/store/V10__lists_secret_ref_and_activation.sql";
    private static final String FILL_BEGIN = "-- >>> activation mark fill\n";
    private static final String FILL_END = "\n-- <<< activation mark fill";

    /** The predicate of D27, at its two places: the version marked, and the highest counted. */
    private static final List<String> PREDICATE = List.of(
        "WHERE d.state <> 'draft'", "AND v.state <> 'draft'");

    @Test
    void the_fill_is_the_statement_of_v10_with_the_predicate_of_d27_and_nothing_else() {
        String service = DefinitionRepository.FILL;
        for (String predicate : PREDICATE) {
            assertThat(service).as("the service's fill carries the predicate: %s", predicate)
                .contains(predicate);
        }
        assertThat(collapsed(without(service, PREDICATE)))
            .as("and without it, it is the statement of V10 section 6 word for word")
            .isEqualTo(collapsed(section()));
        assertThat(collapsed(service))
            .as("RED STATE, observed: with the predicate the two differ, so the comparison "
                + "above sees a change of one word")
            .isNotEqualTo(collapsed(section()));
    }

    private static String without(String statement, List<String> predicate) {
        String rest = statement;
        for (String part : predicate) {
            rest = rest.replace(part, "");
        }
        return rest;
    }

    private static String collapsed(String text) {
        String collapsed = text.replaceAll("\\s+", " ").trim();
        return collapsed.endsWith(";") ? collapsed.substring(0, collapsed.length() - 1)
            : collapsed;
    }

    /** The statement between the two marker lines of V10. */
    private static String section() {
        try (InputStream in = ActivationMarkFillStatementTest.class.getResourceAsStream(V10)) {
            assertThat(in).as("%s is on the classpath", V10).isNotNull();
            String migration = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            int begin = migration.indexOf(FILL_BEGIN);
            int end = migration.indexOf(FILL_END);
            assertThat(begin).as("the migration marks the start of the fill").isNotNegative();
            assertThat(end).as("and its end").isGreaterThan(begin);
            return migration.substring(begin + FILL_BEGIN.length(), end);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
