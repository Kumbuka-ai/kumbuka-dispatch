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
 * A filter by membership of a text, a ref or a secret reference compares the
 * digest in the very text of the expression the indexes of V10 are built over
 * (REA-0026 D19, D31): the planner matches the expression of an index by its
 * text, so a digest written otherwise -- md5, the cast without the doubled
 * backslash, another function -- would compare the same values and walk no
 * index.
 *
 * <p>The expectation is the migration's text: the definition of each of the
 * three indexes, read from {@code CREATE INDEX} to its semicolon. Whitespace
 * is the layout of the file and is not compared.
 *
 * <p>RED STATE, observed 2026-12-12 when this test was written: with the
 * digest written {@code sha256(replace(?, '\', '\')::bytea)}, one backslash
 * where V10 doubles it, all three indexes were reported without it.
 *
 * <p>Runs as a plain unit test: it reads a resource and needs no database.
 */
class MemberDigestStatementTest {

    private static final String V10 = "/db/store/V10__lists_secret_ref_and_activation.sql";

    /** The indexes of annex A1 over the digest of {@code text_value}, by their names in V10. */
    private static final List<String> DIGESTED = List.of("idx_instance_field_member_text",
        "idx_instance_field_member_ref", "idx_instance_field_member_secret_ref");

    @Test
    void the_digest_of_a_filter_is_the_expression_of_each_index_over_text_value() {
        String digest = collapsed(InstanceRepository.DIGEST.replace("?", "text_value"));
        for (String index : DIGESTED) {
            assertThat(collapsed(definition(index)))
                .as("the definition of %s carries the digest the filter compares", index)
                .contains("(" + digest + ")");
        }
        assertThat(collapsed(definition("idx_instance_field_member_number")))
            .as("RED STATE, observed: the index of a number carries no digest, so the "
                + "comparison above tells an index with it from one without")
            .doesNotContain(digest);
    }

    private static String collapsed(String text) {
        return text.replaceAll("\\s+", " ").trim();
    }

    /** The definition of one index of V10, from its {@code CREATE INDEX} to its semicolon. */
    private static String definition(String index) {
        try (InputStream in = MemberDigestStatementTest.class.getResourceAsStream(V10)) {
            assertThat(in).as("%s is on the classpath", V10).isNotNull();
            String migration = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            int begin = migration.indexOf("CREATE INDEX " + index + "\n");
            assertThat(begin).as("V10 creates %s", index).isNotNegative();
            return migration.substring(begin, migration.indexOf(';', begin));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
