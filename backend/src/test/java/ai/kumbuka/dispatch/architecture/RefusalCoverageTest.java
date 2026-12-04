/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.architecture;

import ai.kumbuka.dispatch.surface.RefusalCode;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every code the service declares is raised by a test with a marked value
 * the refusal must not give back (C8.8).
 *
 * <p>The marked test raises each code on the wire with a value it then looks
 * for in the answer. A code it cannot raise there stands in {@link
 * #ELSEWHERE} with the test that raises it, and that test must name the code.
 * A declared code that no test raises is one nobody has seen answered: its
 * message, its data and its status are a claim. The register goes stale both
 * ways, and both are reported: a code the marked test raises is not also
 * registered elsewhere, and a registered test that names no such code is no
 * test of it.
 *
 * <p>A code the service declares and no call raises stands in {@link
 * #UNRAISED}, each with its reason (REA-0010 D45): the set of declared codes
 * is part of the interface and changes only with the contract, so such a code
 * stays declared, and a raise is never faked for it. The register is held both
 * ways as well: a code of it that a call raises -- the marked test names it in
 * a recorder call, a test is registered for it in {@link #ELSEWHERE}, or a
 * case of {@link #CASES} raises it -- is reported, and so is a code of it the
 * service does not declare.
 *
 * <p>To take this guard into another service, change the constants and the
 * import of the catalogue; the rule reads nothing else of the service.
 */
class RefusalCoverageTest {

    /** The test that raises every code it can with a marked value. */
    static final String MARKED = "contract/RefusalEchoesNoValueIT.java";

    /** The constant of the marked test that holds the marked value. */
    static final String MARKER = "MARKER";

    /** A code the marked test raises: the first argument of one of its two recorders. */
    static final Pattern RAISED = Pattern.compile(
        "\\b(?:mcp|recordRaised)\\(\\s*RefusalCode\\.([A-Z_]+)");

    /** The codes raised in another test, and that test. */
    static final Map<String, String> ELSEWHERE = Map.of(
        "UNEXPECTED_FAILURE", "surface/UnexpectedFailureIT.java");

    /** The cases that raise the codes of the catalogue on the wire, one {@code both} or {@code rest} each. */
    static final String CASES = "contract/CatalogueRefusals.java";

    /** A code a case raises: the first argument of one of its two case factories. */
    static final Pattern CASE = Pattern.compile("\\b(?:both|rest)\\(\\s*\"([A-Z_]+)\"");

    /**
     * The codes the service declares and no call raises, each with its reason
     * (REA-0010 D45; the same codes stand in {@code CatalogueRefusals.UNRAISED}
     * beside those of the shared table the service does not have).
     */
    static final Map<String, String> UNRAISED = Map.of(
        "ROOT_UNSENT", "the bracket rule it states left with the old kernel: a task joins an "
            + "instance, and a create in a closed one is TRANSITION_REFUSED",
        "ROOT_CLOSED", "the bracket rule it states left with the old kernel, as ROOT_UNSENT",
        "CHILDREN_PRESENT", "delete takes a draft task, and no task stands under another",
        "SELECTOR_UNDECLARED", "a selector the scope does not declare is resolved with the "
            + "address and answers NOT_FOUND, as an absent object does",
        "SELECTOR_WITHDRAWN", "the store line keeps no withdrawal of a selector");

    @Test
    void every_declared_code_is_raised_with_a_marked_value() {
        Path test = SourceTree.root("test").resolve(SourceTree.BASE.replace('.', '/'));
        String marked = SourceTree.code(test.resolve(MARKED));
        assertThat(marked).as("the marked test holds its marked value").contains(MARKER);
        Set<String> raised = raisedIn(marked);
        assertThat(offences(declared(), raised, ELSEWHERE, UNRAISED.keySet(), test))
            .as("a declared code no test raises is one nobody has seen answered: its message, "
                + "data and status are a claim (C8.8). Raise it in %s with the marked value, "
                + "register the test that raises it, or, where no call raises it, write it "
                + "into UNRAISED with its reason", MARKED)
            .isEmpty();
        assertThat(registerOffences(declared(), raised, ELSEWHERE,
                casesIn(SourceTree.code(test.resolve(CASES))), UNRAISED.keySet()))
            .as("a code written down as raised by no call is not raised, and is declared "
                + "(REA-0010 D45)")
            .isEmpty();
    }

    /** The red states of the register of codes no call raises, observed on every build. */
    @Test
    void the_check_reports_each_way_the_register_of_unraised_codes_goes_wrong() {
        Path test = SourceTree.root("test").resolve(SourceTree.BASE.replace('.', '/'));
        Set<String> declared = new LinkedHashSet<>(declared());
        Set<String> raised = raisedIn(SourceTree.code(test.resolve(MARKED)));
        Set<String> cases = casesIn(SourceTree.code(test.resolve(CASES)));
        Set<String> shortened = new LinkedHashSet<>(UNRAISED.keySet());
        shortened.remove("ROOT_CLOSED");

        assertThat(offences(declared, raised, ELSEWHERE, shortened, test))
            .as("RED STATE, observed: a declared code neither raised nor in the register is "
                + "reported")
            .containsExactly("ROOT_CLOSED is declared, the marked test names it as "
                + "RefusalCode.ROOT_CLOSED in no recorder call, and no other test is "
                + "registered for it");
        Set<String> withARaisedOne = new LinkedHashSet<>(UNRAISED.keySet());
        withARaisedOne.add("DEFERRAL_PENDING");
        withARaisedOne.add("UNEXPECTED_FAILURE");
        assertThat(registerOffences(declared, raised, ELSEWHERE, cases, withARaisedOne))
            .as("RED STATE, observed: a code of the register that a call raises, by the "
                + "marked test, a case or a test registered elsewhere, is reported")
            .containsExactly(
                "DEFERRAL_PENDING stands among the codes no call raises, and a call raises it",
                "UNEXPECTED_FAILURE stands among the codes no call raises, and a call raises it");
        Set<String> withAForeignOne = new LinkedHashSet<>(UNRAISED.keySet());
        withAForeignOne.add("PLANTED_NEVER_DECLARED");
        assertThat(registerOffences(declared, raised, ELSEWHERE, cases, withAForeignOne))
            .as("RED STATE, observed: a code of the register the service does not declare is "
                + "reported")
            .containsExactly("PLANTED_NEVER_DECLARED stands among the codes no call raises, "
                + "and the service does not declare it");
    }

    /** The red state, observed on every build. */
    @Test
    void the_check_reports_a_code_nobody_raises_and_a_register_gone_stale() {
        Path test = SourceTree.root("test").resolve(SourceTree.BASE.replace('.', '/'));
        Set<String> declared = new LinkedHashSet<>(declared());
        declared.add("PLANTED_NEVER_THROWN");
        Set<String> raised = raisedIn(SourceTree.code(test.resolve(MARKED)));
        Map<String, String> register = Map.of(
            "UNEXPECTED_FAILURE", "surface/UnexpectedFailureIT.java",
            "SCOPE_LOCKED", "surface/UnexpectedFailureIT.java");

        assertThat(offences(declared, raised, register, UNRAISED.keySet(), test))
            .as("RED STATE, observed: a planted code no path throws, and a register entry for "
                + "a code the marked test raises in a test that does not name it, must each "
                + "be reported")
            .containsExactlyInAnyOrder(
                "PLANTED_NEVER_THROWN is declared, the marked test names it as "
                    + "RefusalCode.PLANTED_NEVER_THROWN in no recorder call, and no other test "
                    + "is registered for it",
                "SCOPE_LOCKED is raised by the marked test and registered elsewhere too",
                "SCOPE_LOCKED is registered as raised by surface/UnexpectedFailureIT.java, "
                    + "which does not name it");
    }

    static List<String> offences(Set<String> declared, Set<String> raised,
                                 Map<String, String> register, Set<String> unraised,
                                 Path test) {
        List<String> offences = new ArrayList<>();
        for (String code : declared) {
            if (!raised.contains(code) && !register.containsKey(code)
                    && !unraised.contains(code)) {
                offences.add(code + " is declared, the marked test names it as RefusalCode."
                    + code + " in no recorder call, and no other test is registered for it");
            }
        }
        register.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry -> {
            String code = entry.getKey();
            if (raised.contains(code)) {
                offences.add(code + " is raised by the marked test and registered elsewhere too");
            }
            Path file = test.resolve(entry.getValue());
            if (!Files.exists(file) || !SourceTree.code(file).contains(code)) {
                offences.add(code + " is registered as raised by " + entry.getValue()
                    + ", which does not name it");
            }
        });
        return offences;
    }

    /**
     * What goes wrong with the register of codes no call raises: a code of it
     * a call raises, and a code of it the service does not declare.
     */
    static List<String> registerOffences(Set<String> declared, Set<String> raised,
                                         Map<String, String> elsewhere, Set<String> cases,
                                         Set<String> unraised) {
        List<String> offences = new ArrayList<>();
        for (String code : unraised) {
            if (raised.contains(code) || elsewhere.containsKey(code) || cases.contains(code)) {
                offences.add(code + " stands among the codes no call raises, and a call "
                    + "raises it");
            }
            if (!declared.contains(code)) {
                offences.add(code + " stands among the codes no call raises, and the service "
                    + "does not declare it");
            }
        }
        return offences;
    }

    private static Set<String> casesIn(String code) {
        Set<String> raised = new LinkedHashSet<>();
        Matcher m = CASE.matcher(code);
        while (m.find()) {
            raised.add(m.group(1));
        }
        return raised;
    }

    private static Set<String> raisedIn(String code) {
        Set<String> raised = new LinkedHashSet<>();
        Matcher m = RAISED.matcher(code);
        while (m.find()) {
            raised.add(m.group(1));
        }
        return raised;
    }

    /** The service binding: the codes of the catalogue. */
    private static Set<String> declared() {
        Set<String> declared = new LinkedHashSet<>();
        Arrays.stream(RefusalCode.values()).forEach(code -> declared.add(code.name()));
        return declared;
    }
}
