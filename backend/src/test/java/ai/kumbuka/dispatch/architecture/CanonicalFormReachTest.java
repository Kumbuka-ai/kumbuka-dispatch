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
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The canonical form of the community types is a public function of the
 * library and no path of the service calls it before the audit hooks
 * (REA-0026 D23, REA-0027 D28 (1)): no file of the main tree but its own
 * names {@code CanonicalForm} in its code.
 *
 * <p>A call without the name, by reflection or a lookup by type, is not what
 * this reads; the main tree makes none of either today. Reads the code of the
 * main tree, its comments removed, as the other architecture guards do. Runs
 * as a plain unit test.
 */
class CanonicalFormReachTest {

    private static final String OWN = "domain/CanonicalForm.java";
    private static final Pattern NAME = Pattern.compile("\\bCanonicalForm\\b");

    @Test
    void no_file_of_the_main_tree_but_its_own_names_the_canonical_form() {
        Path root = SourceTree.root("main");
        List<Path> files = SourceTree.files(root);
        assertThat(files).as("the main tree must have been found").isNotEmpty();
        List<String> offences = new ArrayList<>();
        for (Path file : files) {
            String relative = root.resolve(SourceTree.BASE.replace('.', '/')).relativize(file)
                .toString().replace('\\', '/');
            offences.addAll(offences(relative, SourceTree.code(file)));
        }
        assertThat(offences).as("no production path calls the canonical form").isEmpty();
    }

    @Test
    void a_call_from_another_file_is_reported_and_a_comment_is_not() {
        String planted = """
            /** Commits {@link CanonicalForm} one day. */
            class Planted {
                // CanonicalForm.of
                String use() {
                    return ai.kumbuka.dispatch.domain.CanonicalForm.of("text", false, "a");
                }
            }
            """;
        assertThat(offences("surface/Planted.java", SourceTree.code(planted)))
            .as("RED STATE, observed: a class that calls the function is reported, once, and "
                + "its comments are not")
            .containsExactly("surface/Planted.java names CanonicalForm");
        assertThat(offences(OWN, SourceTree.code(planted)))
            .as("its own file names it").isEmpty();
    }

    /** The name, where a file other than its own uses it in its code. */
    private static List<String> offences(String relative, String code) {
        return !OWN.equals(relative) && NAME.matcher(code).find()
            ? List.of(relative + " names CanonicalForm") : List.of();
    }
}
