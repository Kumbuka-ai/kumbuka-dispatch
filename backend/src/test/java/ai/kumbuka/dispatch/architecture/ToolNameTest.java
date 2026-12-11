/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.architecture;

import ai.kumbuka.dispatch.adapter.mcp.McpTools;
import ai.kumbuka.dispatch.surface.ProcessVerb;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A tool is named {@code <service>_<verb>} and that name is the declaration's
 * identity of the call (C4.2, DEC-0043 R1).
 *
 * <p>The rule is stated over three names per call: the identity the
 * declaration publishes, the name the call carries on REST, and the tool name
 * the assistant surface lists. It holds when the tool name equals the identity
 * and the identity is the scheme, an underscore and the REST name. A tool list
 * of bare verbs, the shape measured in a sibling service, breaks it twice.
 *
 * <p>That the tool list on the wire is the declaration is {@code McpProtocolIT}'s
 * to observe; this reads the names the declaration holds, which needs no
 * container. The one service-specific part is {@link #declared()}.
 *
 * <p>Beside the form of each name, the set of names: the tool list and the
 * identities of the declaration are the thirty-seven calls of the catalogue of
 * REA-0010 and the two calls of the path for versions of REA-0026 (D28),
 * nothing more and nothing less. {@link #CATALOGUE} is written here
 * from the catalogue, call by call, and never read from the declaration or the
 * tool list, so a call that joins or leaves the surface without the catalogue
 * is reported.
 */
class ToolNameTest {

    /** The scheme of this service, as its addresses and tools carry it. */
    private static final String SCHEME = "dispatch";

    /** A verb as the platform writes one: lower case, words joined by underscores. */
    private static final Pattern VERB = Pattern.compile("[a-z]+(_[a-z]+)*");

    /**
     * The calls of the catalogue of REA-0010, as tools: fifteen transitions of
     * a task, five acts on an instance, and seventeen calls that are no
     * transition, two of them the appendices of D46; and the two calls of the
     * path for versions of REA-0026 (D28). {@code recall} is none of them: it
     * left the surface with the fifth step of the dispatch wave.
     */
    static final List<String> CATALOGUE = List.of(
        // Transitions of a task
        "dispatch_send", "dispatch_claim", "dispatch_release", "dispatch_defer",
        "dispatch_renew", "dispatch_ask", "dispatch_hold", "dispatch_resume",
        "dispatch_deliver", "dispatch_fail", "dispatch_answer", "dispatch_rework",
        "dispatch_accept", "dispatch_reject", "dispatch_withdraw",
        // Acts on an instance
        "dispatch_start", "dispatch_conclude", "dispatch_instance_withdraw",
        "dispatch_reference_attach", "dispatch_reference_detach",
        // Calls that are not transitions
        "dispatch_create", "dispatch_update", "dispatch_delete", "dispatch_annotate",
        "dispatch_relate", "dispatch_unrelate", "dispatch_tag_attach", "dispatch_tag_detach",
        "dispatch_read", "dispatch_query", "dispatch_read_trace", "dispatch_read_definition",
        "dispatch_read_free_fields", "dispatch_read_text", "dispatch_read_own_text",
        "dispatch_appendix_attach", "dispatch_read_appendices",
        // The path for versions of the type of a selector (REA-0026 D28)
        "dispatch_define", "dispatch_activate");

    /** One call's three names. */
    record Names(String identity, String restName, String toolName) {
    }

    @Test
    void every_tool_is_named_by_the_identity_of_its_call() {
        assertThat(offenders(SCHEME, declared()))
            .as("a tool is named <service>_<verb>, and that name is the identity the "
                + "declaration publishes for the call (DEC-0043 R1). A router that takes the "
                + "declaration names the tool by the identity; a tool list that differs is a "
                + "second vocabulary for one call")
            .isEmpty();
    }

    /** The red state, observed on every build: bare verbs and a foreign prefix. */
    @Test
    void the_check_reports_a_bare_verb_and_a_foreign_prefix() {
        List<Names> planted = List.of(
            new Names(SCHEME + "_send", "send", "send"),
            new Names("other_claim", "claim", "other_claim"),
            new Names(SCHEME + "_read", "read", SCHEME + "_read"));

        assertThat(offenders(SCHEME, planted))
            .as("RED STATE, observed: a tool listed by its bare verb, and an identity under "
                + "another scheme, must each be reported; the conforming call must not")
            .containsExactly(
                "send: tool name 'send' is not the identity '" + SCHEME + "_send'",
                "claim: identity 'other_claim' is not '" + SCHEME + "_claim'");
    }

    @Test
    void the_catalogue_names_thirty_nine_calls_once_each() {
        assertThat(CATALOGUE).as("the catalogue of REA-0010 names thirty-seven calls, and "
                + "REA-0026 adds define and activate")
            .hasSize(39).doesNotHaveDuplicates();
    }

    @Test
    void the_tool_list_is_the_catalogue() {
        assertThat(differences(CATALOGUE, McpTools.names()))
            .as("the assistant surface lists the calls of the catalogue, nothing more and "
                + "nothing less: a tool that is no call of the catalogue is offered and "
                + "cannot be meant, and a call of the catalogue without a tool is not offered")
            .isEmpty();
    }

    @Test
    void the_identities_of_the_declaration_are_the_catalogue() {
        List<String> identities = Arrays.stream(ProcessVerb.values()).map(ProcessVerb::call)
            .toList();
        assertThat(differences(CATALOGUE, identities))
            .as("the declaration declares the calls of the catalogue, nothing more and "
                + "nothing less; the router takes the declaration as it stands")
            .isEmpty();
    }

    /** The red state, observed on every build: an added, a missing and a doubled name. */
    @Test
    void the_comparison_reports_an_added_a_missing_and_a_doubled_name() {
        List<String> listed = new ArrayList<>(CATALOGUE);
        listed.remove("dispatch_read_trace");
        listed.add("dispatch_recall");
        listed.add("dispatch_send");

        assertThat(differences(CATALOGUE, listed))
            .as("RED STATE, observed: a name outside the catalogue, a call of the catalogue "
                + "the list lacks, and a name listed twice must each be reported")
            .containsExactly(
                "dispatch_recall is listed and is no call of the catalogue",
                "dispatch_send is listed more than once",
                "dispatch_read_trace is a call of the catalogue and is not listed");
    }

    /**
     * Every way {@code listed} differs from {@code catalogue}: a name it adds,
     * a name it carries twice, and a call of the catalogue it lacks.
     */
    static List<String> differences(List<String> catalogue, List<String> listed) {
        List<String> found = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (String name : listed) {
            if (!catalogue.contains(name)) {
                found.add(name + " is listed and is no call of the catalogue");
            } else if (!seen.add(name)) {
                found.add(name + " is listed more than once");
            }
        }
        catalogue.stream().filter(call -> !listed.contains(call))
            .forEach(call -> found.add(call + " is a call of the catalogue and is not listed"));
        return found;
    }

    static List<String> offenders(String scheme, List<Names> calls) {
        List<String> offenders = new ArrayList<>();
        for (Names call : calls) {
            String expected = scheme + "_" + call.restName();
            if (!VERB.matcher(call.restName()).matches()) {
                offenders.add(call.restName() + ": REST name is not a verb");
            } else if (!call.identity().equals(expected)) {
                offenders.add(call.restName() + ": identity '" + call.identity()
                    + "' is not '" + expected + "'");
            } else if (!call.toolName().equals(call.identity())) {
                offenders.add(call.restName() + ": tool name '" + call.toolName()
                    + "' is not the identity '" + call.identity() + "'");
            }
        }
        return offenders;
    }

    /**
     * The service binding: the three names of every declared call, the tool
     * name as the assistant surface lists it, in the order of the declaration.
     */
    private static List<Names> declared() {
        List<String> tools = McpTools.names();
        ProcessVerb[] verbs = ProcessVerb.values();
        assertThat(tools).as("one tool per declared call").hasSize(verbs.length);
        List<Names> names = new ArrayList<>();
        for (int i = 0; i < verbs.length; i++) {
            names.add(new Names(verbs[i].call(), verbs[i].verb(), tools.get(i)));
        }
        return names;
    }
}
