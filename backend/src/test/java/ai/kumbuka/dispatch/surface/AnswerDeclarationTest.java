/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import ai.kumbuka.dispatch.domain.DispatchPermission;
import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.groups.Tuple.tuple;

/**
 * What {@code dispatch_answer} declares, held against a list written here from
 * the order (D35, D36), never read from the declaration: one permission, the
 * address and the token on top, {@code outcome} with its two values and {@code
 * answers} with the members of an entry under {@code fields}; that it is the
 * twenty-first call the service declares; and that the twenty before it keep
 * their names, permissions and arguments as T2 to T7 declared them.
 *
 * <p>The texts live in the message bundles of the running service, so the
 * descriptions -- which name the bounds without a member of their own -- are
 * held by {@code AnswerCallsIT} against the served declaration.
 */
class AnswerDeclarationTest {

    private static final String ADDRESS = "address";
    private static final String TOKEN = "conflict_token";
    private static final String RECEIPT = "receipt";
    private static final String REMARK = "remark";
    private static final String SCOPE = "scope";
    private static final String SELECTOR = "selector";
    private static final String TITLE = "title";
    private static final String TEXT = "text";
    private static final String DURATION = "duration";

    @Test
    void answer_declares_one_permission_the_token_on_top_and_outcome_and_answers_under_fields() {
        ProcessVerb answer = ProcessVerb.ANSWER;
        assertThat(List.of(answer.call(), answer.verb())).containsExactly("dispatch_answer",
            "answer");
        assertThat(answer.permissions()).containsExactly(DispatchPermission.TASK_DECIDE);
        assertThat(answer.effectClass()).isEqualTo(EffectClass.ITEM_TRANSITION);
        assertThat(answer.topArguments()).extracting(Argument::name)
            .as("no receipt: answer is no holder's call").containsExactly(ADDRESS, TOKEN);
        assertThat(answer.fieldArguments()).extracting(Argument::name, Argument::type,
                Argument::required)
            .containsExactly(tuple("outcome", "string", true), tuple("answers", "array", false));
        assertThat(answer.declaredField("outcome").valueNames())
            .containsExactly("answered", "declined");
        assertThat(answer.declaredField("outcome").values()).as("each value described")
            .hasSize(2);
        assertThat(answer.declaredField("answers").fallback()).as("no default").isEqualTo(
            Argument.UNSET);
        assertThat(answer.refusals()).contains(RefusalCode.OPTION_UNOFFERED,
                RefusalCode.TRANSITION_REFUSED, RefusalCode.CONFLICT_TOKEN_MISSING,
                RefusalCode.CONFLICT_TOKEN_STALE, RefusalCode.ARGUMENT_MISSING,
                RefusalCode.ARGUMENT_INVALID, RefusalCode.ARGUMENT_UNKNOWN,
                RefusalCode.ROLE_INSUFFICIENT)
            .doesNotContain(RefusalCode.CLAIM_HELD, RefusalCode.CLAIM_ABSENT,
                RefusalCode.RECEIPT_WRONG);
    }

    @Test
    void an_entry_declares_question_options_and_text_as_d36_names_them() {
        Argument.Elements entry = Objects.requireNonNull(
            ProcessVerb.ANSWER.declaredField("answers").elements(),
            "answers declares the members of an entry");
        assertThat(entry.members()).extracting(Argument::name, Argument::type,
                Argument::required, Argument::placement)
            .containsExactly(
                tuple("question", "string", true, Argument.Placement.FIELDS),
                tuple("options", "array", false, Argument.Placement.FIELDS),
                tuple(TEXT, "string", false, Argument.Placement.FIELDS));
        assertThat(entry.minItems()).as("an answered bundle may carry an empty list").isNull();
        assertThat(entry.members())
            .as("an option is named by its identifier or a label alike, so the service and "
                + "not a pattern refuses a label as unoffered")
            .allMatch(member -> member.elements() == null)
            .allMatch(member -> member.itemPattern() == null);
        assertThat(Bound.ANSWERS_MAX.value()).as("one entry per question at most").isEqualTo(8);
    }

    @Test
    void answer_is_the_twenty_first_call_and_the_twenty_before_it_are_as_they_were() {
        assertThat(ProcessVerb.names(Surface.MCP).get(20))
            .as("answer the twenty-first call; how many follow it is DeliverDeclarationTest's")
            .isEqualTo("dispatch_answer");
        Map<String, Tuple> declared = new LinkedHashMap<>();
        for (ProcessVerb verb : Arrays.copyOf(ProcessVerb.values(), 20)) {
            declared.put(verb.verb(), tuple(verb.permissions(),
                verb.arguments().stream().map(Argument::name).toList()));
        }
        assertThat(declared).as("the twenty of T2 to T7, unchanged").isEqualTo(twenty());
    }

    // -----------------------------------------------------------------------

    /** The twenty calls of T2 to T7, each with its permission and its arguments in order. */
    private static Map<String, Tuple> twenty() {
        Map<String, Tuple> calls = new LinkedHashMap<>();
        calls.put("read_definition", call(DispatchPermission.INSTANCE_READ, SCOPE, SELECTOR,
            "version"));
        calls.put("start", call(DispatchPermission.INSTANCE_START, SCOPE, SELECTOR, TITLE,
            "input", "trigger", "items", "references", "values"));
        List<String> closing = List.of(ADDRESS, TOKEN, "confirmation", TEXT, "verdict",
            "outcome", "translation_basis");
        calls.put("conclude", tuple(List.of(DispatchPermission.INSTANCE_CONCLUDE), closing));
        calls.put("instance_withdraw", tuple(List.of(DispatchPermission.INSTANCE_WITHDRAW),
            closing));
        calls.put("reference_attach", call(DispatchPermission.INSTANCE_REFER, ADDRESS, "kind",
            "value"));
        calls.put("reference_detach", call(DispatchPermission.INSTANCE_REFER, ADDRESS, "kind",
            "value"));
        calls.put("create", call(DispatchPermission.TASK_COMMISSION, SCOPE, SELECTOR, "parent",
            "idempotency_key", TITLE, "apparatus", "activity", "concerns", "criteria",
            "free_fields", TEXT, "trigger", "references", "due_date"));
        calls.put("update", call(DispatchPermission.TASK_COMMISSION, ADDRESS, TOKEN, "clear",
            TITLE, "apparatus", "activity", "concerns", "criteria", "free_fields", TEXT,
            "due_date"));
        calls.put("delete", call(DispatchPermission.TASK_COMMISSION, ADDRESS, TOKEN));
        calls.put("send", call(DispatchPermission.TASK_COMMISSION, ADDRESS, TOKEN));
        calls.put("claim", call(DispatchPermission.TASK_EXECUTE, ADDRESS, DURATION,
            "idempotency_key"));
        calls.put("renew", call(DispatchPermission.TASK_EXECUTE, ADDRESS, RECEIPT, TOKEN,
            DURATION));
        calls.put("release", call(DispatchPermission.TASK_EXECUTE, ADDRESS, RECEIPT, REMARK));
        calls.put("defer", call(DispatchPermission.TASK_EXECUTE, ADDRESS, RECEIPT, TOKEN,
            "not_before", REMARK));
        calls.put("hold", call(DispatchPermission.TASK_EXECUTE, ADDRESS, RECEIPT, TOKEN,
            "reason", REMARK));
        calls.put("resume", call(DispatchPermission.TASK_EXECUTE, ADDRESS, RECEIPT, TOKEN,
            DURATION));
        calls.put("fail", call(DispatchPermission.TASK_EXECUTE, ADDRESS, RECEIPT, TOKEN, REMARK));
        calls.put("reject", call(DispatchPermission.TASK_EXECUTE, ADDRESS, TOKEN, REMARK));
        calls.put("withdraw", call(DispatchPermission.TASK_WITHDRAW, ADDRESS, TOKEN, REMARK));
        calls.put("ask", call(DispatchPermission.TASK_EXECUTE, ADDRESS, RECEIPT, TOKEN,
            "questions", "human_required"));
        return calls;
    }

    private static Tuple call(DispatchPermission permission, String... arguments) {
        return tuple(List.of(permission), List.of(arguments));
    }
}
