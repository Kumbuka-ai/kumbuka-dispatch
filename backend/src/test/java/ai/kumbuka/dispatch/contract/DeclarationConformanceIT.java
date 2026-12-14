/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.contract;

import ai.kumbuka.dispatch.adapter.mcp.McpTools;
import ai.kumbuka.dispatch.surface.Argument;
import ai.kumbuka.dispatch.surface.DefinitionMembers;
import ai.kumbuka.dispatch.surface.Form;
import ai.kumbuka.dispatch.surface.ProcessVerb;
import ai.kumbuka.dispatch.surface.RefusalCode;
import ai.kumbuka.dispatch.surface.Surface;
import ai.kumbuka.dispatch.surface.SurfaceDeclaration;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The declaration against the catalogue of REA-0010 and the contract copy.
 *
 * <p>Every expected value here is a fixed value written from the
 * specification ({@link TargetSurface}) or read from the contract copy
 * ({@link Contract}), never from the declaration it checks; the declaration
 * is read as the service holds it, and its wire form is {@code
 * DeclarationEndpointIT}'s.
 *
 * <p>Dropped with the old kernel: {@code
 * the_sixteen_transitions_are_the_transitions_and_the_nine_are_not}, which
 * held a mark of a transition on each call and its binding to a row of the
 * old transition table: the declaration of the catalogue carries no such
 * mark, the catalogue counts fifteen transitions, and what is left of the
 * statement, that each transition of a task is a custom method on the task,
 * is {@link #the_fifteen_transitions_of_a_task_are_custom_methods_on_a_task}.
 * The transitions a state admits are held by {@code TransitionCallsIT} and
 * {@code HoldingCallsIT}.
 *
 * <p>RED STATE, observed: {@code metadata} written back under the fields of
 * {@code deliver} in {@link TargetSurface#ARGUMENTS} turns {@link
 * #every_call_takes_exactly_the_arguments_of_the_catalogue} red on {@code
 * dispatch_deliver}; a description over 500 characters stops the service at
 * start, and with it the build, which {@link
 * #a_description_over_the_budget_is_refused_by_the_start_up_guard} observes on
 * every build.
 */
// The texts a call answers with come from the message bundles, which the
// running application builds: this test runs with it.
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class DeclarationConformanceIT {

    @Inject DefinitionMembers added;

    private static final String REMARK = "remark";

    // =======================================================================
    // The calls of the catalogue, nothing missing, nothing extra
    // =======================================================================

    @Test
    void the_declaration_carries_the_calls_of_the_catalogue() {
        assertThat(ProcessVerb.names(Surface.REST))
            .as("the thirty-seven calls of the catalogue of REA-0010, the two of REA-0026, and "
                + "no other")
            .containsExactlyInAnyOrderElementsOf(TargetSurface.REST);
        assertThat(ProcessVerb.names(Surface.MCP))
            .as("on the assistant surface each is named dispatch_<verb>")
            .containsExactlyInAnyOrderElementsOf(TargetSurface.MCP);
        assertThat(McpTools.names())
            .as("and the tool list is exactly the declaration")
            .containsExactlyInAnyOrderElementsOf(TargetSurface.MCP);
    }

    @Test
    void the_fifteen_transitions_of_a_task_are_custom_methods_on_a_task() {
        assertThat(TargetSurface.TRANSITIONS).hasSize(15);
        for (String verb : TargetSurface.TRANSITIONS) {
            assertThat(call(verb).effectClass().name())
                .as("%s: a transition of a task is a POST on the task in colon notation", verb)
                .isEqualTo("ITEM_TRANSITION");
        }
    }

    // =======================================================================
    // The arguments of the catalogue and its decisions
    // =======================================================================

    @Test
    void every_call_takes_exactly_the_arguments_of_the_catalogue() {
        assertThat(TargetSurface.ARGUMENTS.keySet())
            .as("the table has a row for every call of the catalogue")
            .containsExactlyInAnyOrderElementsOf(TargetSurface.REST);
        for (ProcessVerb call : ProcessVerb.values()) {
            TargetSurface.Arguments expected = TargetSurface.ARGUMENTS.get(call.verb());
            assertThat(call.topArguments().stream().map(Argument::name).toList())
                .as("%s: what names the target and what is transport stands at the top",
                    call.call())
                .containsExactlyInAnyOrderElementsOf(expected.top());
            assertThat(call.fieldArguments().stream().map(Argument::name).toList())
                .as("%s: everything written stands under fields", call.call())
                .containsExactlyInAnyOrderElementsOf(expected.fields());
        }
    }

    @Test
    void no_call_takes_metadata_and_the_three_of_d15_take_free_fields() {
        for (ProcessVerb call : ProcessVerb.values()) {
            assertThat(call.field("metadata")).as("%s takes no metadata (D15)", call.call())
                .isEmpty();
            assertThat(call.argument("metadata")).as(call.call()).isEmpty();
        }
        for (String verb : List.of("create", "update", "deliver")) {
            assertThat(call(verb).field("free_fields"))
                .as("%s takes free fields under fields (D15, D38)", verb).isPresent();
        }
    }

    @Test
    void the_mandatory_arguments_are_the_ones_the_catalogue_names() {
        for (ProcessVerb call : ProcessVerb.values()) {
            call.field(REMARK).ifPresent(remark ->
                assertThat(remark.required())
                    .as("remark is mandatory on fail, reject and rework and optional "
                        + "elsewhere: %s", call.call())
                    .isEqualTo(TargetSurface.REMARK_REQUIRED.contains(call.verb())));
            call.argument("duration").ifPresent(duration ->
                assertThat(duration.required())
                    .as("a duration is optional everywhere: %s", call.call()).isFalse());
            assertThat(call.field("date"))
                .as("create takes no date, and nothing else does: %s", call.call()).isEmpty();
        }
        assertThat(TargetSurface.REMARK_REQUIRED)
            .allSatisfy(verb -> assertThat(call(verb).field(REMARK)).isPresent());
    }

    // =======================================================================
    // Descriptions
    // =======================================================================

    @Test
    void every_description_is_within_its_budget() {
        for (ProcessVerb call : ProcessVerb.values()) {
            assertThat(call.description().length())
                .as("%s: a description is at most 500 characters", call.call())
                .isLessThanOrEqualTo(500);
        }
        assertThat(SurfaceDeclaration.DESCRIPTION_BUDGET).isEqualTo(500);
    }

    @Test
    void a_description_over_the_budget_is_refused_by_the_start_up_guard() {
        assertThatThrownBy(() -> SurfaceDeclaration.requireWithinBudget("dispatch_probe",
                "x".repeat(501)))
            .as("RED STATE, observed: the guard the service runs at start refuses a "
                + "description of 501 characters, so a declaration that carried one would "
                + "not start and no test that boots it would pass")
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("501");
        SurfaceDeclaration.requireWithinBudget("dispatch_probe", "x".repeat(500));
    }

    @Test
    void the_texts_of_concept_section_3_5_stand_word_for_word() {
        assertThat(Contract.collapsed(call("claim").description()))
            .as("word for word; the paragraphs of the concept's code block are its layout")
            .isEqualTo(Contract.collapsed(TargetSurface.CLAIM_DESCRIPTION));
        assertThat(call("claim").description())
            .as("the sentence about the text (D39)")
            .contains(TargetSurface.THE_TEXT_SENTENCE);
    }

    @Test
    void every_description_is_the_contract_copy_s() {
        Map<String, String> described = Contract.describedCalls();
        assertThat(described.keySet())
            .as("the contract copy describes exactly the calls of the catalogue")
            .containsExactlyInAnyOrderElementsOf(TargetSurface.MCP);
        for (ProcessVerb call : ProcessVerb.values()) {
            assertThat(Contract.collapsed(call.description()))
                .as("%s carries the description the contract copy quotes", call.call())
                .isEqualTo(described.get(call.call()));
        }
    }

    // =======================================================================
    // The refusals
    // =======================================================================

    @Test
    void the_catalogue_of_reasons_is_the_contract_copy_s_table() {
        assertThat(Arrays.stream(RefusalCode.values()).map(Enum::name).toList())
            .as("every reason of the table is declared, and no other")
            .containsExactlyInAnyOrderElementsOf(Contract.declaredReasons());
        for (RefusalCode code : RefusalCode.values()) {
            assertThat(code.remedy())
                .as("the remedy of %s", code)
                .isEqualTo(Contract.remedyOf(code.name()));
        }
        Map<String, String[]> messages = Contract.messages();
        assertThat(Arrays.stream(RefusalCode.Message.values())
                .map(RefusalCode.Message::key).toList())
            .as("every message of the table is declared, and no other")
            .containsExactlyInAnyOrderElementsOf(messages.keySet());
        for (RefusalCode.Message message : RefusalCode.Message.values()) {
            assertThat(message.code().name())
                .as("the reason %s is raised under", message)
                .isEqualTo(messages.get(message.key())[0]);
            assertThat(message.template())
                .as("the template of %s", message)
                .isEqualTo(messages.get(message.key())[1]);
        }
    }

    @Test
    void every_form_an_argument_takes_is_a_message_of_its_own() {
        Map<String, String[]> messages = Contract.messages();
        for (Form form : Form.values()) {
            assertThat(form.message().code())
                .as("%s is a refusal of an argument's form, of the address grammar or of the "
                    + "body (C8.7)", form)
                .isIn(RefusalCode.ARGUMENT_INVALID, RefusalCode.ADDRESS_MALFORMED,
                    RefusalCode.PAYLOAD_MALFORMED);
            assertThat(messages).as("the contract states %s", form)
                .containsKey(form.message().key());
        }
    }

    @Test
    void the_declaration_is_servable() {
        SurfaceDeclaration.requireServable(added);
        assertThat(SurfaceDeclaration.calls()).hasSize(TargetSurface.REST.size());
    }

    /**
     * The calls on the tags of a task (catalogue, contract copy section 3.2a):
     * custom methods on the task that take no conflict token and leave it as
     * it is, so no token refuses them; they answer lean, without the tags, and
     * {@code read} answers the tags; the filter {@code tag} of {@code query} is
     * one optional token.
     */
    @Test
    void the_declaration_carries_the_calls_the_field_and_the_filter_of_the_tags() {
        for (String verb : TargetSurface.TAGS) {
            ProcessVerb call = call(verb);
            assertThat(call.effectClass().name()).as("%s: a write on an addressed task", verb)
                .isEqualTo("ITEM_TRANSITION");
            assertThat(call.argument("conflict_token")).as("%s takes no conflict token", verb)
                .isEmpty();
            assertThat(call.refusals().stream().map(Enum::name).toList())
                .as("%s: no token refuses it", verb)
                .doesNotContain("CONFLICT_TOKEN_MISSING", "CONFLICT_TOKEN_STALE")
                .contains("ARGUMENT_INVALID", "SCOPE_READ_ONLY", "NOT_FOUND");
            assertThat(call.answerShape().fields()).as("%s answers lean", verb)
                .contains("state").doesNotContain("tags");
        }
        assertThat(call("read").answerShape().fields()).as("read answers the tags")
            .contains("tags");
        Argument tag = call("query").declared("tag");
        assertThat(tag.required()).as("the filter tag is optional").isFalse();
        assertThat(tag.type()).as("one token, a string").isEqualTo("string");
    }

    /**
     * Every declared argument of every call is described, which is what makes
     * the start-up check of described arguments more than a possibility.
     */
    @Test
    void every_call_this_service_carries_describes_every_argument() {
        for (ProcessVerb verb : ProcessVerb.values()) {
            assertThat(verb.arguments())
                .as("%s declares arguments at all", verb.call())
                .isNotEmpty();
            for (Argument argument : verb.arguments()) {
                assertThat(argument.description())
                    .as("%s's argument '%s' is what an ARGUMENT_MISSING refusal reads out",
                        verb.call(), argument.name())
                    .isNotBlank();
            }
        }
    }

    /** The declared call of a REST name the catalogue gives. */
    private static ProcessVerb call(String verb) {
        Optional<ProcessVerb> declared = ProcessVerb.byName(Surface.REST, verb);
        assertThat(declared).as("%s is declared", verb).isPresent();
        return declared.orElseThrow();
    }
}
