/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.contract;

import ai.kumbuka.dispatch.contract.CatalogueRefusals.Case;
import ai.kumbuka.dispatch.contract.CatalogueRefusals.Raised;
import ai.kumbuka.dispatch.contract.CatalogueWire.Answer;
import ai.kumbuka.dispatch.contract.CatalogueWire.Call;
import ai.kumbuka.dispatch.contract.CatalogueWire.Caller;
import ai.kumbuka.dispatch.contract.CatalogueWire.Stage;
import ai.kumbuka.dispatch.contract.CatalogueWire.Target;
import ai.kumbuka.dispatch.surface.SurfaceFixture;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestIdentityAssociation;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every code a call of the catalogue raises, raised on the wire, in the shape
 * TAR-0004 section 7 fixes: the call as it was made, the reason, the state of
 * the object where the refusal concerns one the caller sees, and the way out.
 *
 * <p>The expectation comes from the test copy of the contract ({@code
 * contract/assistant-surface.md}, section 5): each message is one of the
 * patterns the copy declares for its reason; {@code data.attempted} names the
 * call as the caller's surface names it; a refusal decided before the object
 * is read -- an argument, a header, a route, a scope, a page -- names no
 * state, and one about an object the caller sees ({@link #WITH_STATE}) carries
 * its state in {@code data.state} and the calls open in {@code data.next}; no
 * message names a complete address, where a message of the grammar gives its
 * form with placeholders. Every code is raised by {@link
 * CatalogueRefusals}; the codes no call raises stand in its written list with
 * their reason. The three refusals every call raises for its form and its
 * address -- an argument it does not declare, a required one missing, and an
 * object nobody can see -- are raised here for each of the thirty-seven calls,
 * on both surfaces where the surface can carry the fault.
 *
 * <p>The methods of the old class are each a case of {@link CatalogueRefusals}
 * now, but these, dropped with the old kernel: {@code
 * a_recall_after_the_first_take_up_names_the_state_the_cause_and_the_way_out}
 * and {@code a_recall_of_a_root_with_a_task_under_it_names_the_bracket}, whose
 * call the catalogue no longer knows ({@code ToolNameTest#the_tool_list_is_the_catalogue});
 * the half of {@code
 * an_addendum_outside_the_work_names_recall_on_an_open_task_and_rework_after_delivery}
 * that named {@code recall} (its other half is the case of an addendum after
 * the delivery, and {@code
 * AnnotateCallsIT#an_addendum_is_taken_while_the_work_runs_and_refused_in_open_delivered_and_closed}
 * carries the open task); {@code
 * a_root_with_unfinished_children_closes_only_on_its_confirmation}, whose
 * bracket the store line does not have ({@code CHILDREN_UNFINISHED} is the
 * closing of an instance with an unfinished task now, which closes only on its
 * confirmation: carried by {@code
 * TaskBracketIT#closing_an_instance_with_unfinished_tasks_needs_a_confirmation_and_then_withdraws_them},
 * and refused as the case of {@link CatalogueRefusals} for it, made here by
 * {@link #every_refusal_names_the_call_the_reason_the_state_and_the_way_out}
 * and by {@code CodeTableIT#every_code_raised_answers_the_status_and_the_members_of_its_row});
 * and {@code
 * an_undeclared_bracket_kind_is_refused_naming_no_bracket_kind}, since no call
 * raises {@code SELECTOR_UNDECLARED} (see the written list). The messages the
 * old methods quoted are the patterns of the contract copy here, matched for
 * every refusal.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class EveryRefusalIT {

    private static final String ATTEMPTED = "attempted";
    private static final String STATE = "state";
    private static final String NEXT = "next";
    private static final String NOT_FOUND = "NOT_FOUND";
    private static final String UNKNOWN = "ARGUMENT_UNKNOWN";
    private static final String MISSING = "ARGUMENT_MISSING";

    /** The refusals about an object the caller sees: its state and the way out. */
    static final Set<String> WITH_STATE = Set.of("TRANSITION_REFUSED", "CLAIM_HELD",
        "CLAIM_ABSENT", "RECEIPT_WRONG", "DEFERRAL_PENDING", "CONFLICT_TOKEN_STALE");

    /** The refusals decided before the object is read: no state. */
    static final Set<String> BEFORE_THE_OBJECT = Set.of("PAYLOAD_MALFORMED",
        "ADDRESS_MALFORMED", UNKNOWN, MISSING, "ARGUMENT_INVALID", "HEADER_INVALID",
        "VERB_NOT_CARRIED", "CONFLICT_TOKEN_MISSING", "PAGE_SIZE_REJECTED", "CURSOR_FOREIGN",
        "CURSOR_MALFORMED", "SORT_UNDECLARED", NOT_FOUND, "SCOPE_READ_ONLY", "SCOPE_LOCKED",
        "SCOPE_KIND_UNSUPPORTED", "IDEMPOTENCY_KEY_REUSED");

    /** A complete address of an object, as against the form of one ({@code dispatch://<scope>}). */
    private static final Pattern AN_ADDRESS = Pattern.compile("dispatch://[a-z0-9]");

    /** A placeholder of a pattern once its names are taken out: one value, or a list. */
    private static final Pattern PLACEHOLDER = Pattern.compile("[\u0000\u0001]");

    @Inject TestIdentityAssociation identity;

    private Stage stage;

    @BeforeEach
    void stage() {
        stage = new Stage(identity);
    }

    // =======================================================================
    // Every code, in its shape
    // =======================================================================

    @Test
    void every_refusal_names_the_call_the_reason_the_state_and_the_way_out() {
        List<Raised> raised = CatalogueRefusals.raiseAll(stage);
        List<String> offences = new ArrayList<>();
        for (Raised one : raised) {
            offences.addAll(offences(one.of().code(), one.of().verb(), one.answer()));
        }
        assertThat(offences)
            .as("every refusal names its call, its reason in a message of the contract, the "
                + "state where it concerns an object the caller sees and the way out, and no "
                + "address")
            .isEmpty();

        Raised refused = raised.stream()
            .filter(one -> "TRANSITION_REFUSED".equals(one.of().code()) && !one.rest())
            .findFirst().orElseThrow();
        Map<String, Object> planted = new LinkedHashMap<>(refused.answer().envelope());
        planted.put("message", "dispatch_withdraw failed at " + SurfaceFixture.address("1.1"));
        planted.put("data", Map.of(ATTEMPTED, "withdraw"));
        assertThat(offences("TRANSITION_REFUSED", "withdraw", new Answer(false, 200,
                "TRANSITION_REFUSED", planted, planted.toString())))
            .as("RED STATE, observed: a refusal with a message of no pattern that names an "
                + "address, the call named as the other surface names it, and neither state "
                + "nor way out, is reported for each")
            .containsExactly(
                "TRANSITION_REFUSED by withdraw over MCP: a message of no pattern of its reason: "
                    + planted.get("message"),
                "TRANSITION_REFUSED by withdraw over MCP: the message names an address",
                "TRANSITION_REFUSED by withdraw over MCP: attempted is withdraw",
                "TRANSITION_REFUSED by withdraw over MCP: carries no state",
                "TRANSITION_REFUSED by withdraw over MCP: carries no next");
    }

    @Test
    void every_call_of_the_catalogue_raises_its_form_refusals_and_not_found() {
        Target nowhere = Target.nowhere("probe-scope-nowhere", stage.selector());
        stage.as(Caller.BOTH);
        List<String> offences = new ArrayList<>();
        Map<String, Set<String>> raised = new LinkedHashMap<>();
        for (String verb : CatalogueWire.CALLS) {
            Call call = CatalogueWire.call(verb, nowhere);
            for (boolean rest : new boolean[] {false, true}) {
                offences.addAll(expect(NOT_FOUND, verb, CatalogueWire.made(call, rest), raised));
                offences.addAll(expect(UNKNOWN, verb, CatalogueWire.made(
                    call.with("zz_unknown", CatalogueWire.MARKER), rest), raised));
            }
            offences.addAll(expect(MISSING, verb, CatalogueWire.made(new Call(verb, Map.of()),
                false), raised));
        }
        assertThat(offences)
            .as("each call refuses an argument it does not declare and a required one missing, "
                + "and answers an object nobody can see as not found, in the shape of its reason")
            .isEmpty();
        assertThat(raised).as("each of the thirty-seven calls raised the three").hasSize(37)
            .allSatisfy((verb, codes) -> assertThat(codes).as(verb)
                .containsExactlyInAnyOrder(NOT_FOUND, UNKNOWN, MISSING));
    }

    @Test
    void every_reason_of_the_contract_is_raised_by_a_call_or_written_down_as_unraised() {
        Set<String> raised = new TreeSet<>();
        CatalogueRefusals.cases().stream().map(Case::code).forEach(raised::add);
        assertThat(Contract.declaredReasons().stream()
                .filter(reason -> !raised.contains(reason)
                    && !CatalogueRefusals.UNRAISED.containsKey(reason)))
            .as("every reason the contract copy declares is raised by a case, or stands in the "
                + "written list of the codes no call raises, with its reason")
            .isEmpty();
        assertThat(CatalogueRefusals.UNRAISED.values()).as("each with its reason")
            .allSatisfy(reason -> assertThat(reason).isNotBlank());
    }

    // =======================================================================
    // The checks
    // =======================================================================

    /** One of the form refusals of a call, in its shape; records the code raised. */
    private static List<String> expect(String code, String verb, Answer answer,
                                       Map<String, Set<String>> raised) {
        raised.computeIfAbsent(verb, v -> new TreeSet<>()).add(String.valueOf(answer.reason()));
        List<String> found = new ArrayList<>(offences(code, verb, answer));
        if (NOT_FOUND.equals(code) && answer.carriesData()) {
            found.add(verb + ": NOT_FOUND carries data");
        }
        if (!NOT_FOUND.equals(code) && !answer.data().containsKey(ATTEMPTED)) {
            found.add(verb + ": " + code + " carries no attempted");
        }
        return found;
    }

    /** What one refusal says otherwise than the contract shapes it; empty where it does. */
    static List<String> offences(String code, String verb, Answer answer) {
        String at = code + " by " + verb + " over " + (answer.rest() ? "REST" : "MCP");
        List<String> found = new ArrayList<>();
        if (!code.equals(answer.reason())) {
            found.add(at + ": raised " + answer.reason() + ": " + answer.describe());
            return found;
        }
        if (patterns(code).stream().noneMatch(p -> p.matcher(answer.message()).matches())) {
            found.add(at + ": a message of no pattern of its reason: " + answer.message());
        }
        if (AN_ADDRESS.matcher(answer.message()).find()) {
            found.add(at + ": the message names an address");
        }
        Map<String, Object> data = answer.data();
        Object attempted = data.get(ATTEMPTED);
        if (attempted != null && !answer.named(verb).equals(attempted)) {
            found.add(at + ": attempted is " + attempted);
        }
        if (WITH_STATE.contains(code)) {
            for (String member : List.of(STATE, NEXT)) {
                if (!data.containsKey(member)) {
                    found.add(at + ": carries no " + member);
                }
            }
        } else if (BEFORE_THE_OBJECT.contains(code) && data.containsKey(STATE)) {
            found.add(at + ": carries a state, decided before the object");
        }
        return found;
    }

    /**
     * The patterns the contract copy declares for a reason, each as an
     * expression: its text literally, each placeholder any text, and each
     * list any text or none.
     */
    static List<Pattern> patterns(String reason) {
        List<Pattern> patterns = new ArrayList<>();
        Contract.messages().forEach((key, row) -> {
            if (reason.equals(row[0])) {
                String template = row[1].replaceAll("\\{#each[^}]*}.*?\\{/each}", "\u0001")
                    .replaceAll("\\{[^}]+}", "\u0000");
                StringBuilder expression = new StringBuilder();
                Matcher placeholder = PLACEHOLDER.matcher(template);
                int from = 0;
                while (placeholder.find()) {
                    expression.append(Pattern.quote(template.substring(from, placeholder.start())))
                        .append(placeholder.group().equals("\u0001") ? ".*?" : ".+?");
                    from = placeholder.end();
                }
                expression.append(Pattern.quote(template.substring(from)));
                patterns.add(Pattern.compile(expression.toString(), Pattern.DOTALL));
            }
        });
        return patterns;
    }
}
