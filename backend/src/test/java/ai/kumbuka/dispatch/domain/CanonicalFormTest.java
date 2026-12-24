/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.contract.CanonicalFormTable;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The canonical form of a value (DEC-0060/C6) against the shared table of
 * canonical forms, row by row and byte for byte (REA-0026 D23). The table is
 * the copy in the test tree, {@code contract/canonical-forms.md}, as REA-0026
 * gives it, read by {@link CanonicalFormTable}; this class only reads it.
 */
class CanonicalFormTest {

    @Test
    void every_row_of_the_shared_table_comes_out_byte_for_byte() {
        List<CanonicalFormTable.Row> rows = CanonicalFormTable.rows();
        assertThat(rows).as("the table holds its 37 rows").hasSize(37);

        List<String> differing = new ArrayList<>();
        for (CanonicalFormTable.Row row : rows) {
            byte[] actual = CanonicalForm.of(row.type(), row.many(), row.input())
                .getBytes(StandardCharsets.UTF_8);
            if (!java.util.Arrays.equals(row.expected(), actual)) {
                differing.add("row " + row.number() + ": expected "
                    + HexFormat.ofDelimiter(" ").formatHex(row.expected()) + ", got "
                    + HexFormat.ofDelimiter(" ").formatHex(actual));
            }
        }
        assertThat(differing).as("rows whose canonical form differs from the table").isEmpty();
    }

    @Test
    void the_comparison_tells_a_form_that_differs() {
        byte[] row16 = CanonicalFormTable.expected("hex `22 c3 a9 22`");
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
}
