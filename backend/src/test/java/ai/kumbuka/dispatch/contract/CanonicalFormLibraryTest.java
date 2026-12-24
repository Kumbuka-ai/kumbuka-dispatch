/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.contract;

import ai.kumbuka.dispatch.domain.CanonicalForm;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The canonical form of the community types as a public function of the
 * library (REA-0027 D28 (1)), called from outside its package as a build
 * calls it: every row of the copy of the shared table in the test tree comes
 * out byte for byte, rows 1 to 26 of annex A5 of REA-0026, the expectations
 * the literals of that table ({@link CanonicalFormTable}); and a type outside
 * the community catalogue is refused, since the function names none. Rows 27
 * to 37 of the annex are the time types {@code datetime}, {@code time} and
 * {@code duration}, which the community catalogue of the core does not carry
 * yet; they are not in the copy.
 */
class CanonicalFormLibraryTest {

    @Test
    void the_public_function_gives_every_row_of_the_table_byte_for_byte() {
        List<CanonicalFormTable.Row> rows = CanonicalFormTable.rows();
        assertThat(rows).extracting(CanonicalFormTable.Row::number)
            .as("rows 1 to 26 of the table, in their order")
            .containsExactly("1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11", "12",
                "13", "14", "15", "16", "17", "18", "19", "20", "21", "22", "23", "24", "25",
                "26");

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
    void a_type_outside_the_community_catalogue_is_refused() {
        assertThatThrownBy(() -> CanonicalForm.of("example_type", false, "a"))
            .as("the function names no type beyond the community catalogue")
            .isInstanceOf(IllegalArgumentException.class);
    }
}
