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
import java.util.Map;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * No class of the community build names the port through which a call a
 * part added writes values of an instance (REA-0029 D12 (3), D15 (5)): the
 * community build adds no call, and the call that will use the port, with
 * its route, its tool and its check of the permission, is not built yet. So
 * the port is named in the code of the main tree by its own class alone, and
 * the writing of the act {@code added_call} by the port and the writer of
 * acts alone. A use without the name, by reflection or a lookup by type, is
 * not what this reads; the main tree makes none of either today.
 *
 * <p>Reads the code of the main tree, its comments removed, as the other
 * architecture guards do: a class named in a comment is a reference, not a
 * use. Runs as a plain unit test.
 */
class AddedCallPortReachTest {

    /** Each name, and the files of the main tree whose code may name it. */
    private static final Map<String, List<String>> NAMED_ONLY_BY = Map.of(
        "AddedCallValues", List.of("domain/AddedCallValues.java", "surface/AddedCalls.java"),
        "writeAddedCall", List.of("domain/AddedCallValues.java", "domain/ActService.java",
            "domain/InstanceValueRows.java"),
        "ADDED_CALL", List.of("domain/Act.java", "repository/InstanceRepository.java"),
        "addedCall", List.of("domain/Act.java", "domain/ActService.java",
            "repository/InstanceRepository.java"));

    @Test
    void the_port_and_the_act_added_call_are_named_by_their_own_files_alone() {
        Path root = SourceTree.root("main");
        List<String> offences = new ArrayList<>();
        for (Path file : SourceTree.files(root)) {
            String relative = root.resolve(SourceTree.BASE.replace('.', '/')).relativize(file)
                .toString().replace('\\', '/');
            offences.addAll(offences(relative, SourceTree.code(file)));
        }
        assertThat(offences)
            .as("no file of the main tree but the port's own and the writer's names the port "
                + "or the writing of the act added_call")
            .isEmpty();
    }

    @Test
    void a_use_from_another_file_is_reported_and_a_comment_is_not() {
        String planted = """
            /** Calls {@link AddedCallValues} one day. */
            class Planted {
                // AddedCallValues port;
                Object use(ai.kumbuka.dispatch.domain.AddedCallValues port) {
                    return port;
                }
            }
            """;
        assertThat(offences("surface/Planted.java", SourceTree.code(planted)))
            .as("RED STATE, observed: a class of the surface that takes the port is reported, "
                + "once, and its comments are not")
            .containsExactly("surface/Planted.java names AddedCallValues");
        assertThat(offences("domain/AddedCallValues.java", SourceTree.code(planted)))
            .as("the port's own file names itself").isEmpty();
    }

    /** The names a file's code uses although it is not among the files that may. */
    private static List<String> offences(String relative, String code) {
        List<String> offences = new ArrayList<>();
        NAMED_ONLY_BY.forEach((name, allowed) -> {
            if (!allowed.contains(relative)
                    && Pattern.compile("\\b" + name + "\\b").matcher(code).find()) {
                offences.add(relative + " names " + name);
            }
        });
        return offences;
    }
}
