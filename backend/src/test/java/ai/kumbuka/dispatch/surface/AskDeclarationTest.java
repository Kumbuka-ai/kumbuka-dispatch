/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import ai.kumbuka.dispatch.domain.DispatchPermission;
import ai.kumbuka.dispatch.domain.Question;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What {@code dispatch_ask} declares of its bundle, held against a list
 * written here from the order (D25, D34, D35), never read from the
 * declaration: the members of a question and of an option, the values of
 * {@code selection} and {@code free_text}, the bound a member carries, and the
 * bounds of the protocol; and that no other call declares elements, so the
 * nineteen calls before it keep their declaration.
 *
 * <p>The texts live in the message bundles of the running service, so the
 * descriptions -- which name the bounds without a member of their own -- are
 * held by {@code AskCallsIT} against the served declaration.
 */
class AskDeclarationTest {

    @Test
    void ask_declares_its_arguments_with_the_receipt_on_top_and_the_bundle_under_fields() {
        ProcessVerb ask = ProcessVerb.ASK;
        assertThat(ask.call()).isEqualTo("dispatch_ask");
        assertThat(ask.permissions()).containsExactly(DispatchPermission.TASK_EXECUTE);
        assertThat(ask.effectClass()).isEqualTo(EffectClass.ITEM_TRANSITION);
        assertThat(ask.topArguments()).extracting(Argument::name)
            .containsExactly("address", "receipt", "conflict_token");
        assertThat(ask.fieldArguments()).extracting(Argument::name, Argument::type,
                Argument::required)
            .containsExactly(org.assertj.core.groups.Tuple.tuple("questions", "array", true),
                org.assertj.core.groups.Tuple.tuple("human_required", "boolean", false));
        assertThat(ask.declaredField("human_required").fallback())
            .as("false when left out").isEqualTo("false");
        assertThat(ask.refusals()).contains(RefusalCode.CLAIM_HELD, RefusalCode.CLAIM_ABSENT,
            RefusalCode.RECEIPT_WRONG, RefusalCode.CONFLICT_TOKEN_MISSING,
            RefusalCode.CONFLICT_TOKEN_STALE, RefusalCode.TRANSITION_REFUSED,
            RefusalCode.ARGUMENT_MISSING, RefusalCode.ARGUMENT_INVALID,
            RefusalCode.ARGUMENT_UNKNOWN);
    }

    @Test
    void a_question_and_an_option_declare_the_members_of_d34_with_their_values() {
        Argument.Elements question = elements(ProcessVerb.ASK.declaredField("questions"));
        assertThat(question.members()).extracting(Argument::name, Argument::type,
                Argument::required)
            .containsExactly(
                org.assertj.core.groups.Tuple.tuple("id", "string", true),
                org.assertj.core.groups.Tuple.tuple("text", "string", true),
                org.assertj.core.groups.Tuple.tuple("selection", "string", true),
                org.assertj.core.groups.Tuple.tuple("required", "boolean", true),
                org.assertj.core.groups.Tuple.tuple("options", "array", false),
                org.assertj.core.groups.Tuple.tuple("free_text", "string", false));
        assertThat(question.minItems()).as("questions carries no min_items: the top-level "
            + "argument has no such member in the shape of the test tree").isNull();
        assertThat(question.member("selection").valueNames())
            .containsExactly("none", "one", "many");
        assertThat(question.member("free_text").valueNames())
            .containsExactly("allowed", "not_allowed");
        assertThat(question.members()).filteredOn(m -> !m.required())
            .extracting(Argument::fallback)
            .as("free_text and options take no default (D34)")
            .containsOnly(Argument.UNSET);

        Argument.Elements option = elements(question.member("options"));
        assertThat(option.members()).extracting(Argument::name, Argument::type,
                Argument::required)
            .containsExactly(org.assertj.core.groups.Tuple.tuple("id", "string", true),
                org.assertj.core.groups.Tuple.tuple("label", "string", true));
        assertThat(option.minItems()).as("at least two options").isEqualTo(2);
        assertThat(option.members()).allMatch(m -> m.elements() == null);
    }

    @Test
    void the_bounds_of_a_bundle_are_those_of_d25_and_d34() {
        assertThat(List.of(Question.MIN_QUESTIONS, Question.MAX_QUESTIONS, Question.MIN_OPTIONS,
                Question.MAX_OPTIONS, Question.MAX_TEXT, Question.MAX_LABEL,
                Question.MAX_IDENTIFIER))
            .containsExactly(1, 8, 2, 12, 2000, 200, 64);
        assertThat(List.of(Bound.QUESTIONS_MAX, Bound.OPTIONS_MAX, Bound.QUESTION_TEXT_MAX,
                Bound.OPTION_LABEL_MAX, Bound.IDENTIFIER_MAX)).extracting(Bound::value)
            .as("the texts name the bounds the service enforces")
            .containsExactly(8, 12, 2000, 200, 64);
        assertThat(Question.IDENTIFIER_FORM.matcher("a").matches()).isTrue();
        assertThat(Question.IDENTIFIER_FORM.matcher("A0._-z").matches()).isTrue();
        assertThat(Question.IDENTIFIER_FORM.matcher("x".repeat(64)).matches()).isTrue();
        assertThat(Question.IDENTIFIER_FORM.matcher("x".repeat(65)).matches()).isFalse();
        assertThat(Question.IDENTIFIER_FORM.matcher("-a").matches()).isFalse();
        assertThat(Question.IDENTIFIER_FORM.matcher("").matches()).isFalse();
    }

    @Test
    void no_call_but_ask_and_answer_declares_elements_so_the_nineteen_keep_their_declaration() {
        List<String> withElements = new ArrayList<>();
        for (ProcessVerb verb : ProcessVerb.values()) {
            for (Argument argument : verb.arguments()) {
                if (argument.elements() != null) {
                    withElements.add(verb.call() + " " + argument.name());
                }
            }
        }
        assertThat(withElements).as("answer joins with T8 (D35, D36), deliver with T9 (D38); "
                + "the five reads of T10, the six calls of T11 and the two of T14 declare no "
                + "elements; define of REA-0026 (D28) declares the lists of objects a version "
                + "is read in")
            .containsExactly("dispatch_ask questions", "dispatch_answer answers",
                "dispatch_deliver criteria", "dispatch_define schema",
                "dispatch_define enumerations", "dispatch_define activities",
                "dispatch_define start_contract");
        assertThat(ProcessVerb.values()).hasSize(39);
    }

    @Test
    void an_argument_without_elements_is_declared_with_the_members_it_had_and_a_list_of_objects_with_items() {
        Argument plain = Argument.top("address", Argument.STRING, () -> "the address");
        assertThat(SurfaceDeclaration.argumentAsMap(plain, true).keySet())
            .as("the members an argument of the nineteen calls carried before D35")
            .containsExactly("name", "type", "required", "placement", "description");
        Argument list = Argument.fieldList("items", "\\S", () -> "the items");
        assertThat(SurfaceDeclaration.argumentAsMap(list, true).keySet())
            .containsExactly("name", "type", "required", "placement", "description",
                "item_pattern");

        Argument nested = Argument.fieldObjects("questions", List.of(
            Argument.member("id", Argument.STRING, true, () -> "the id"),
            Argument.memberObjects("options", 2, List.of(
                Argument.member("label", Argument.STRING, true, () -> "the label")),
                () -> "the options")), () -> "the questions");
        Map<String, Object> declared = SurfaceDeclaration.argumentAsMap(nested, true);
        assertThat(declared.keySet()).containsExactly("name", "type", "required", "placement",
            "description", "items");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> members = (List<Map<String, Object>>) declared.get("items");
        assertThat(members.get(0)).as("a member names no placement")
            .containsOnlyKeys("name", "type", "required", "description");
        assertThat(members.get(1)).containsEntry("min_items", 2).containsKey("items")
            .doesNotContainKey("placement");
    }

    @Test
    @SuppressWarnings("unchecked")
    void the_shape_of_the_test_tree_takes_items_and_closes_their_members() {
        Argument nested = Argument.fieldObjects("questions", List.of(
            Argument.memberOneOf("selection", true, List.of(
                Argument.value("none", () -> "free text alone")), () -> "how many"),
            Argument.memberObjects("options", 2, List.of(
                Argument.member("label", Argument.STRING, true, () -> "the label")),
                () -> "the options")), () -> "the questions");
        Map<String, Object> declaration = declarationWith(
            SurfaceDeclaration.argumentAsMap(nested, true));
        assertThat(ai.kumbuka.guards.statics.declaration.DeclarationShape.violations(declaration))
            .as("an argument with items, two levels deep, conforms").isEmpty();

        Map<String, Object> argument = (Map<String, Object>) ((List<Map<String, Object>>)
            ((List<Map<String, Object>>) declaration.get("calls")).get(0).get("arguments"))
            .get(0);
        ((List<Map<String, Object>>) argument.get("items")).get(0).put("placement", "FIELDS");
        assertThat(ai.kumbuka.guards.statics.declaration.DeclarationShape.violations(declaration))
            .as("a member that names a placement is outside the shape")
            .containsExactly("$.calls[0].arguments[0].items[0]: 'placement' is not a member of "
                + "this level");
    }

    /** A declaration of the contract shape with one call carrying the argument given. */
    private static Map<String, Object> declarationWith(Map<String, Object> argument) {
        Map<String, Object> call = new java.util.LinkedHashMap<>();
        call.put("identity", "thing_ask");
        call.put("call", "thing_ask");
        call.put("rest_name", "ask");
        call.put("effect_class", "ITEM_TRANSITION");
        call.put("description", "asks");
        call.put("arguments", new ArrayList<>(List.of(new java.util.LinkedHashMap<>(argument))));
        call.put("answer", Map.of());
        call.put("refusals", List.of("NOT_FOUND"));
        Map<String, Object> declaration = new java.util.LinkedHashMap<>();
        declaration.put("version", "sha256:" + "0".repeat(64));
        declaration.put("shape_version", "3");
        declaration.put("service", "thing");
        declaration.put("scheme", "thing");
        declaration.put("address_form", "thing://<scope>/<selector>/<id>");
        declaration.put("effect_classes", List.of("ITEM_TRANSITION"));
        declaration.put("rule_carrying", List.of());
        declaration.put("calls", new ArrayList<>(List.of(call)));
        Map<String, Object> reason = new java.util.LinkedHashMap<>();
        reason.put("reason", "NOT_FOUND");
        reason.put("message_pattern", "nothing is there");
        reason.put("messages", List.of(Map.of("key", "notFound", "template", "nothing is there")));
        reason.put("remedy", "Read the address again.");
        declaration.put("reasons", List.of(reason));
        declaration.put("rule_carrying", List.of());
        return declaration;
    }

    private static Argument.Elements elements(Argument argument) {
        Argument.Elements elements = argument.elements();
        assertThat(elements).as("%s declares elements", argument.name()).isNotNull();
        return elements;
    }
}
