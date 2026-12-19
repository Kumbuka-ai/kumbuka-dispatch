/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.architecture;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The community code names none of the members an enterprise build adds to
 * the creation of a task and the start of an instance (REA-0029 D10;
 * ADR-0018/C12): the core hands every added member on unread, by the name the
 * build declares, so no string literal of the Java code of the main tree, its
 * comments removed, is one of those names.
 *
 * <p>Runs as a plain unit test: it reads sources and needs no database.
 */
class AddedMemberNamesAbsenceTest {

    /** A Java string literal that is the name of a member an enterprise build adds. */
    private static final Pattern MEMBER_LITERAL = Pattern.compile(
        "\"(step|round|eligibility|release_chain|run)\"");

    @Test
    void the_main_tree_names_no_member_an_enterprise_build_adds() {
        List<Path> sources = SourceTree.files(SourceTree.root("main"));
        assertThat(sources).as("the code must have been found, or the search would pass for "
            + "want of looking").isNotEmpty();

        List<String> offenders = new ArrayList<>();
        sources.forEach(file -> offenders.addAll(offences(file.getFileName().toString(),
            SourceTree.code(file))));
        assertThat(offenders)
            .as("the members an enterprise build adds to create and start are declared by that "
                + "build and handed on unread (REA-0029 D10); take the name out of the "
                + "community code")
            .isEmpty();
    }

    @Test
    void the_check_reports_a_member_named_in_a_literal_and_not_in_a_comment() {
        assertThat(offences("Planted.java", SourceTree.code(
                "final class Planted { String a = \"step\"; String b = \"release_chain\"; }")))
            .as("RED STATE, observed: a planted literal is reported for each name")
            .containsExactly("Planted.java names the member step",
                "Planted.java names the member release_chain");
        assertThat(offences("Documented.java", SourceTree.code(
                "/** The \"run\" of a step. */ final class Documented { int round() { return 1; } }")))
            .as("RED STATE, observed: a comment and an identifier are not a member")
            .isEmpty();
    }

    private static List<String> offences(String file, String code) {
        List<String> found = new ArrayList<>();
        Matcher literal = MEMBER_LITERAL.matcher(code);
        while (literal.find()) {
            found.add(file + " names the member " + literal.group(1));
        }
        return found;
    }
}
