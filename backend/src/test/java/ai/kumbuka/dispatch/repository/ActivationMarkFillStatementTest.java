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
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The fill the service runs under the tenant of a call is the statement of
 * V10 section 6 with the predicate of the design of the service and the predicates of D35
 * and nothing else (D17, D27, D35): V10 is the source outside the service,
 * and every difference from it is named here, each with the decision that
 * admits it.
 *
 * <p>Two expectations, both written outside the service. The statement of
 * V10 section 6 is held here word for word, so that a change to the deployed
 * migration turns this test red before any comparison is made with it. And
 * the service's statement must be that section, read between its two marker
 * lines, with exactly the edits listed in {@link #EDITS} applied, each of
 * which must meet its place in the section exactly once. Whitespace is the
 * layout of either text and is not compared, and neither is the semicolon
 * that ends a statement of a migration file and is no part of one sent alone.
 *
 * <p>RED STATE, observed 2026-12-11 when the comparison was first written:
 * compared with the semicolon, the two differed in that character alone. And
 * observed 2026-12-12 when it was rewritten for D35: the statement as S4 built
 * it, V10 with the edits of D27 alone, is no longer the service's statement.
 *
 * <p>Runs as a plain unit test: it reads a resource and needs no database.
 */
class ActivationMarkFillStatementTest {

    private static final String V10 = "/db/store/V10__lists_secret_ref_and_activation.sql";
    private static final String FILL_BEGIN = "-- >>> activation mark fill\n";
    private static final String FILL_END = "\n-- <<< activation mark fill";

    /** The statement of V10 section 6 as it was deployed; it never changes. */
    private static final String V10_SECTION = """
        UPDATE dispatch.definition_version v
           SET activated_at  = coalesce(v.activated_at, now()),
               left_force_at = CASE WHEN v.left_force_at IS NULL AND v.version < h.highest
                                    THEN now() ELSE v.left_force_at END
          FROM (SELECT d.tenant_id, d.scope_id, d.selector_id, max(d.version) AS highest
                  FROM dispatch.definition_version d
                 GROUP BY d.tenant_id, d.scope_id, d.selector_id) h
         WHERE h.tenant_id = v.tenant_id AND h.scope_id = v.scope_id
           AND h.selector_id = v.selector_id
           AND (v.activated_at IS NULL OR (v.left_force_at IS NULL AND v.version < h.highest));
        """;

    /** One admitted difference: the text of V10 at its place, what replaces it, and why. */
    private record Edit(String decision, String from, String to) {
    }

    /** The predicate of D27, at its two places: the version marked, and the highest counted. */
    private static final List<Edit> D27 = List.of(
        new Edit("D27: a draft does not count as the highest version",
            "FROM dispatch.definition_version d GROUP BY",
            "FROM dispatch.definition_version d WHERE d.state <> 'draft' GROUP BY"),
        new Edit("D27: a draft takes no mark",
            "AND h.selector_id = v.selector_id AND (",
            "AND h.selector_id = v.selector_id AND v.state <> 'draft' AND ("));

    /**
     * The predicates of D35: the highest is the highest waiting version, only a
     * waiting version is changed, and a waiting version takes the mark of
     * leaving force where its selector holds a version in force.
     */
    private static final List<Edit> D35 = List.of(
        new Edit("D35: the highest counted is the highest waiting version",
            "WHERE d.state <> 'draft' GROUP BY",
            "WHERE d.state <> 'draft' AND d.activated_at IS NULL GROUP BY"),
        new Edit("D35: only a waiting version is changed",
            "AND v.state <> 'draft' AND (",
            "AND v.state <> 'draft' AND v.activated_at IS NULL AND ("),
        new Edit("D35: a waiting version below a version in force leaves force",
            "WHEN v.left_force_at IS NULL AND v.version < h.highest THEN",
            "WHEN v.left_force_at IS NULL AND (v.version < h.highest OR EXISTS (SELECT 1 FROM "
                + "dispatch.definition_version f WHERE f.tenant_id = v.tenant_id AND f.scope_id "
                + "= v.scope_id AND f.selector_id = v.selector_id AND f.activated_at IS NOT NULL "
                + "AND f.left_force_at IS NULL)) THEN"));

    /** Every admitted difference, in the order they are applied. */
    private static final List<Edit> EDITS = concat(D27, D35);

    @Test
    void section_6_of_v10_is_the_statement_as_deployed() {
        assertThat(collapsed(section()))
            .as("the fill of V10 section 6 is unchanged: V10 is deployed and never edited")
            .isEqualTo(collapsed(V10_SECTION));
    }

    @Test
    void the_fill_is_the_statement_of_v10_with_the_predicates_of_d27_and_d35_and_nothing_else() {
        String service = collapsed(DefinitionRepository.FILL);
        assertThat(service)
            .as("and with the edits named, the statement of V10 section 6 is the service's fill, "
                + "word for word")
            .isEqualTo(edited(collapsed(section()), EDITS));
        assertThat(service)
            .as("RED STATE, observed: the statement as S4 built it, V10 with the predicate of "
                + "D27 alone, is not the service's fill, so the comparison above sees the "
                + "predicates of D35")
            .isNotEqualTo(edited(collapsed(section()), D27));
        assertThat(service)
            .as("and V10 unedited is not it either").isNotEqualTo(collapsed(section()));
    }

    /** The text with each edit applied, each meeting its place exactly once. */
    private static String edited(String text, List<Edit> edits) {
        String rest = text;
        for (Edit edit : edits) {
            String from = collapsed(edit.from());
            int at = rest.indexOf(from);
            assertThat(at).as("%s meets its place: %s", edit.decision(), from).isNotNegative();
            assertThat(rest.indexOf(from, at + 1)).as("%s meets it once", edit.decision())
                .isNegative();
            rest = rest.substring(0, at) + collapsed(edit.to()) + rest.substring(at + from.length());
        }
        return rest;
    }

    private static List<Edit> concat(List<Edit> first, List<Edit> second) {
        List<Edit> all = new ArrayList<>(first);
        all.addAll(second);
        return List.copyOf(all);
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
