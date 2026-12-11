/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.adapter.payload.SerialisationCustomizer;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The canonical form of a value (DEC-0060/C6) against the shared table of
 * canonical forms, row by row and byte for byte (REA-0026 D23). The table is
 * the copy in the test tree, {@code contract/canonical-forms.md}, as REA-0026
 * gives it; this class only reads it.
 *
 * <p>An input that is one code span is the JSON form of the value, read by
 * the mapper the service sets up, as the wire reads it. An input written out
 * in words is the text of its code spans and of the code points it names, in
 * their order. An expectation in a code span is its UTF-8 bytes; one marked
 * {@code hex} is the bytes it lists.
 */
class CanonicalFormTest {

    private static final Pattern ROW = Pattern.compile(
        "^\\|\\s*(\\d+)\\s*\\|\\s*(\\S+)\\s*\\|\\s*(ja|nein)\\s*\\|(.*)\\|(.*)\\|\\s*$");
    private static final Pattern ONE_SPAN = Pattern.compile("^`([^`]*)`$");
    private static final Pattern WORDS = Pattern.compile("`([^`]*)`|U\\+([0-9A-F]{4,6})");

    @Test
    void every_row_of_the_shared_table_comes_out_byte_for_byte() throws IOException {
        ObjectMapper wire = new ObjectMapper();
        new SerialisationCustomizer().customize(wire);
        List<String> rows = rows();
        assertThat(rows).as("the table holds its 26 rows").hasSize(26);

        List<String> differing = new ArrayList<>();
        for (String line : rows) {
            Matcher row = ROW.matcher(line);
            assertThat(row.matches()).as("a row of five cells: %s", line).isTrue();
            Object input = input(wire, row.group(4).trim());
            byte[] expected = expected(row.group(5).trim());
            byte[] actual = CanonicalForm.of(row.group(2), "ja".equals(row.group(3)), input)
                .getBytes(StandardCharsets.UTF_8);
            if (!java.util.Arrays.equals(expected, actual)) {
                differing.add("row " + row.group(1) + ": expected "
                    + HexFormat.ofDelimiter(" ").formatHex(expected) + ", got "
                    + HexFormat.ofDelimiter(" ").formatHex(actual));
            }
        }
        assertThat(differing).as("rows whose canonical form differs from the table").isEmpty();
    }

    @Test
    void the_comparison_tells_a_form_that_differs() {
        byte[] row16 = expected("hex `22 c3 a9 22`");
        byte[] unnormalised = "\"e\u0301\"".getBytes(StandardCharsets.UTF_8);
        assertThat(java.util.Arrays.equals(row16, unnormalised))
            .as("RED STATE, observed: the text of row 16 as stored, without NFC, differs from "
                + "its row, so a form that skipped the normalisation would be reported")
            .isFalse();
        assertThat(java.util.Arrays.equals(row16,
                CanonicalForm.of("text", false, "e\u0301").getBytes(StandardCharsets.UTF_8)))
            .as("and the canonical form of the same text is its row")
            .isTrue();
    }

    /** The rows of the copy of the table, without its head. */
    private static List<String> rows() throws IOException {
        try (InputStream in = CanonicalFormTest.class.getClassLoader()
                .getResourceAsStream("contract/canonical-forms.md")) {
            assertThat(in).as("the copy of the table must be on the test classpath").isNotNull();
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).lines()
                .filter(line -> line.matches("^\\|\\s*\\d+\\s*\\|.*"))
                .toList();
        }
    }

    private static Object input(ObjectMapper wire, String cell) throws IOException {
        Matcher span = ONE_SPAN.matcher(cell);
        if (span.matches()) {
            return wire.readValue(span.group(1), Object.class);
        }
        StringBuilder text = new StringBuilder();
        Matcher words = WORDS.matcher(cell);
        while (words.find()) {
            if (words.group(1) != null) {
                text.append(words.group(1));
            } else {
                text.appendCodePoint(Integer.parseInt(words.group(2), 16));
            }
        }
        return text.toString();
    }

    private static byte[] expected(String cell) {
        if (cell.startsWith("hex ")) {
            Matcher span = ONE_SPAN.matcher(cell.substring(4).trim());
            assertThat(span.matches()).as("hex in one code span: %s", cell).isTrue();
            return HexFormat.ofDelimiter(" ").parseHex(span.group(1));
        }
        Matcher span = ONE_SPAN.matcher(cell);
        assertThat(span.matches()).as("an expectation in one code span: %s", cell).isTrue();
        return span.group(1).getBytes(StandardCharsets.UTF_8);
    }
}
