/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import ai.kumbuka.dispatch.domain.DispatchPermission;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.groups.Tuple.tuple;

/**
 * The declaration of the five reads (REA-0010 D15, D39; ADR-0049; C5.4): the
 * thirty-seven calls in their order, each read with its one permission, its
 * effect class, its arguments with their placement, requiredness and fallback,
 * the closed sets of {@code part}, {@code sort} and {@code direction} each
 * value described, the refusals it may name, and descriptions that name no
 * call the service does not offer.
 *
 * <p>Every expectation is written here from the order and from D39, never read
 * from the declaration: the names of the calls, of the arguments and of the
 * values, the permissions and the codes. The descriptions are read as the
 * bundle file holds them, which is the one place they are written.
 */
class ReadDeclarationTest {

    private static final String PREFIX = "dispatch_";
    private static final String ADDRESS = "address";
    private static final String PART = "part";

    /**
     * The thirty-nine calls, in their order: the twenty-four up to T9, the
     * reads of T10, the six of T11, the two of T14, then the two of the path
     * for versions of REA-0026 (D28).
     */
    private static final List<String> THIRTY_NINE = List.of("read_definition", "start",
        "conclude", "instance_withdraw", "reference_attach", "reference_detach", "create",
        "update", "delete", "send", "claim", "renew", "release", "defer", "hold", "resume",
        "fail", "reject", "withdraw", "ask", "answer", "deliver", "rework", "accept", "read",
        "read_text", "read_own_text", "read_free_fields", "read_trace", "query", "annotate",
        "relate", "unrelate", "tag_attach", "tag_detach", "appendix_attach", "read_appendices",
        "define", "activate");

    /** The codes every read may name, as C8.7 and the order list them. */
    private static final Set<RefusalCode> EVERY_READ = EnumSet.of(RefusalCode.ADDRESS_MALFORMED,
        RefusalCode.ARGUMENT_UNKNOWN, RefusalCode.ARGUMENT_MISSING, RefusalCode.ARGUMENT_INVALID,
        RefusalCode.HEADER_INVALID, RefusalCode.ROLE_INSUFFICIENT, RefusalCode.NOT_FOUND,
        RefusalCode.VERB_NOT_CARRIED, RefusalCode.SCOPE_KIND_UNSUPPORTED,
        RefusalCode.UNEXPECTED_FAILURE);

    @Test
    void the_service_declares_thirty_nine_calls_the_six_of_t11_after_the_five_reads() {
        assertThat(ProcessVerb.names(Surface.REST)).containsExactlyElementsOf(THIRTY_NINE);
        assertThat(ProcessVerb.names(Surface.MCP))
            .containsExactlyElementsOf(THIRTY_NINE.stream().map(name -> PREFIX + name).toList());
    }

    @Test
    void each_read_checks_its_one_permission_and_has_the_form_of_its_effect_class() {
        assertThat(List.of(ProcessVerb.READ, ProcessVerb.READ_TEXT, ProcessVerb.READ_OWN_TEXT,
                ProcessVerb.READ_FREE_FIELDS, ProcessVerb.READ_TRACE))
            .extracting(verb -> verb.permissions().get(0).wireName(), ProcessVerb::effectClass,
                verb -> verb.permissions().size())
            .containsExactly(
                tuple("dispatch.instance.read", EffectClass.ITEM_READ, 1),
                tuple("dispatch.instance.read-text", EffectClass.ITEM_READ_CALL, 1),
                tuple("dispatch.instance.read-text-own", EffectClass.ITEM_READ_CALL, 1),
                tuple("dispatch.instance.read-free-fields", EffectClass.ITEM_READ_CALL, 1),
                tuple("dispatch.instance.read", EffectClass.ITEM_READ_CALL, 1));
        assertThat(DispatchPermission.values()).extracting(DispatchPermission::wireName)
            .as("the catalogue names the two permissions of D15 and D39 and none it retired")
            .contains("dispatch.instance.read-free-fields", "dispatch.instance.read-text-own")
            .doesNotContain("dispatch.instance.read-metadata",
                "dispatch.instance.read-text-as-holder",
                "dispatch.instance.read-text-as-commissioner");
    }

    @Test
    void each_read_takes_the_arguments_d39_names_at_the_top_and_nothing_under_fields() {
        assertThat(ProcessVerb.READ.arguments()).extracting(Argument::name, Argument::required)
            .containsExactly(tuple(ADDRESS, true));
        assertThat(ProcessVerb.READ_FREE_FIELDS.arguments())
            .extracting(Argument::name, Argument::required).containsExactly(tuple(ADDRESS, true));
        assertThat(ProcessVerb.READ_TEXT.arguments()).extracting(Argument::name, Argument::required)
            .containsExactly(tuple(ADDRESS, true), tuple(PART, true));
        assertThat(ProcessVerb.READ_OWN_TEXT.arguments())
            .extracting(Argument::name, Argument::required)
            .containsExactly(tuple(ADDRESS, true), tuple(PART, true));
        assertThat(ProcessVerb.READ_TRACE.arguments())
            .extracting(Argument::name, Argument::type, Argument::required, Argument::fallback)
            .as("the page of ADR-0049: 50 by default, id and asc where none is named")
            .containsExactly(tuple(ADDRESS, Argument.STRING, true, null),
                tuple("page_size", Argument.INTEGER, false, "50"),
                tuple("after", Argument.STRING, false, Argument.UNSET),
                tuple("sort", Argument.STRING, false, "id"),
                tuple("direction", Argument.STRING, false, "asc"));
        for (ProcessVerb read : reads()) {
            assertThat(read.hasFields()).as("%s writes nothing under fields", read.call())
                .isFalse();
            assertThat(read.reads()).as("%s reads", read.call()).isTrue();
        }
        assertThat(ProcessVerb.READ_DEFINITION.reads()).isTrue();
        assertThat(ProcessVerb.ACCEPT.reads()).isFalse();
    }

    @Test
    void part_sort_and_direction_declare_their_values_each_described() {
        assertThat(ProcessVerb.READ_TEXT.declared(PART).valueNames())
            .containsExactly("dispatch", "return", "thread", "addenda", "input");
        assertThat(ProcessVerb.READ_OWN_TEXT.declared(PART).valueNames())
            .containsExactly("dispatch", "return", "thread", "addenda", "input");
        assertThat(ProcessVerb.READ_TRACE.declared("sort").valueNames())
            .containsExactly("id", "created_at");
        assertThat(ProcessVerb.READ_TRACE.declared("direction").valueNames())
            .containsExactly("asc", "desc");

        Map<String, String> described = Map.of(
            "readTextPartDispatch", "dispatch", "readTextPartReturn", "return",
            "readTextPartThread", "thread", "readTextPartAddenda", "addenda",
            "readTextPartInput", "input", "traceSortId", "id",
            "traceSortCreatedAt", "created_at", "directionAsc", "asc", "directionDesc", "desc");
        described.forEach((key, value) -> assertThat(BundleFile.template("value", key))
            .as("the value %s is described", value).isNotBlank());
        for (String key : List.of("readAddress", "readTextPart", "tracePageSize", "traceAfter",
                "traceSort", "traceDirection", "instanceAddress", ADDRESS)) {
            assertThat(BundleFile.template("argument", key)).as("the argument %s is described",
                key).isNotBlank();
        }
    }

    @Test
    void a_read_names_no_lock_no_write_right_and_no_body_and_its_own_refusals_besides() {
        for (ProcessVerb read : reads()) {
            assertThat(read.refusals()).as(read.call()).containsAll(EVERY_READ)
                .doesNotContain(RefusalCode.SCOPE_LOCKED, RefusalCode.SCOPE_READ_ONLY,
                    RefusalCode.PAYLOAD_MALFORMED, RefusalCode.TRANSITION_REFUSED,
                    RefusalCode.CONFLICT_TOKEN_MISSING);
        }
        assertThat(ProcessVerb.READ.refusals()).containsExactlyInAnyOrderElementsOf(EVERY_READ);
        assertThat(ProcessVerb.READ_TEXT.refusals())
            .containsExactlyInAnyOrderElementsOf(EVERY_READ);
        assertThat(ProcessVerb.READ_FREE_FIELDS.refusals())
            .containsExactlyInAnyOrderElementsOf(EVERY_READ);
        assertThat(ProcessVerb.READ_OWN_TEXT.refusals())
            .as("the existing reasons of a text read by one who does not hold the task")
            .containsAll(EVERY_READ).contains(RefusalCode.CLAIM_HELD, RefusalCode.CLAIM_ABSENT)
            .hasSize(EVERY_READ.size() + 2);
        assertThat(ProcessVerb.READ_TRACE.refusals()).as("the paging codes of ADR-0049")
            .containsAll(EVERY_READ)
            .contains(RefusalCode.PAGE_SIZE_REJECTED, RefusalCode.CURSOR_MALFORMED,
                RefusalCode.CURSOR_FOREIGN, RefusalCode.SORT_UNDECLARED)
            .hasSize(EVERY_READ.size() + 4);
    }

    @Test
    void the_descriptions_follow_d39_and_name_only_calls_the_service_offers() {
        String read = BundleFile.template("tool", "read");
        String readText = BundleFile.template("tool", "readText");
        assertThat(read).as("dispatch_read names a task and an instance")
            .contains("task").contains("instance");
        assertThat(readText).as("dispatch_read_text names the five parts and the read of one's own")
            .contains("\"dispatch\"", "\"return\"", "\"thread\"", "\"addenda\"", "\"input\"",
                "dispatch_read_own_text");
        Pattern named = Pattern.compile("dispatch_[a-z_]+");
        List<String> unoffered = new ArrayList<>();
        List<String> overBudget = new ArrayList<>();
        for (String key : List.of("read", "readText", "readOwnText", "readFreeFields",
                "readTrace", "claim", "query", "annotate", "relate", "unrelate", "tagAttach",
                "tagDetach", "send", "defer", "appendixAttach", "readAppendices")) {
            String description = BundleFile.template("tool", key);
            assertThat(description.toLowerCase(java.util.Locale.ROOT))
                .as("no description names metadata, a uuid or recall").doesNotContain("metadata")
                .doesNotContain("uuid").doesNotContain("recall");
            if (description.length() > 500) {
                overBudget.add(key + " " + description.length());
            }
            Matcher call = named.matcher(description);
            while (call.find()) {
                if (!THIRTY_NINE.contains(call.group().substring(PREFIX.length()))) {
                    unoffered.add(call.group());
                }
            }
        }
        assertThat(unoffered).as("every call a description of a read, of claim or of a call of "
                + "T11 or T14 names is offered")
            .isEmpty();
        assertThat(overBudget).as("every description within the budget of 500 characters")
            .isEmpty();
    }

    @Test
    void the_check_of_the_descriptions_reports_a_call_the_service_does_not_offer() {
        Matcher call = Pattern.compile("dispatch_[a-z_]+")
            .matcher("The texts come back to draft with dispatch_recall.");
        assertThat(call.find()).isTrue();
        assertThat(THIRTY_NINE).as("RED STATE, observed: a description naming dispatch_recall, "
                + "which the service does not offer, is reported by the check above")
            .doesNotContain(call.group().substring(PREFIX.length()));
    }

    private static List<ProcessVerb> reads() {
        return List.of(ProcessVerb.READ, ProcessVerb.READ_TEXT, ProcessVerb.READ_OWN_TEXT,
            ProcessVerb.READ_FREE_FIELDS, ProcessVerb.READ_TRACE);
    }
}
