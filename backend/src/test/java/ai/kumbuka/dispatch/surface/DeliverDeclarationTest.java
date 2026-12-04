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

import java.util.List;
import java.util.Map;
import java.util.Objects;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.groups.Tuple.tuple;

/**
 * What {@code dispatch_deliver}, {@code dispatch_rework} and {@code
 * dispatch_accept} declare, held against lists written here from the order
 * (REA-0010 D35, D38), never read from the declaration: one permission each,
 * the arguments of {@code deliver} under {@code fields} with {@code criteria}
 * and the members of a report, {@code status} and {@code verdict} with their
 * values; that the service declares exactly twenty-four calls, these three
 * the last; and that the twenty-one before them keep their names and their
 * order. The permissions and the arguments of those twenty-one are {@code
 * AnswerDeclarationTest}'s.
 *
 * <p>The texts live in the message bundles of the running service, so the
 * descriptions of the arguments and of the values are held by {@code
 * DeliverCallsIT} against the served declaration.
 */
class DeliverDeclarationTest {

    private static final String ADDRESS = "address";
    private static final String TOKEN = "conflict_token";
    private static final String RECEIPT = "receipt";
    private static final String STRING = "string";
    private static final String OBJECT = "object";

    @Test
    void deliver_declares_one_permission_the_holder_s_arguments_on_top_and_the_return_under_fields() {
        ProcessVerb deliver = ProcessVerb.DELIVER;
        assertThat(List.of(deliver.call(), deliver.verb())).containsExactly("dispatch_deliver",
            "deliver");
        assertThat(deliver.permissions()).containsExactly(DispatchPermission.TASK_EXECUTE);
        assertThat(deliver.effectClass()).isEqualTo(EffectClass.ITEM_TRANSITION);
        assertThat(deliver.topArguments()).extracting(Argument::name)
            .as("a holder's call with its receipt and the token")
            .containsExactly(ADDRESS, RECEIPT, TOKEN);
        assertThat(deliver.fieldArguments()).extracting(Argument::name, Argument::type,
                Argument::required)
            .as("the names of conclude, start and create, and no metadata (D15, D38)")
            .containsExactly(
                tuple("text", STRING, true),
                tuple("verdict", STRING, false),
                tuple("outcome", STRING, false),
                tuple("translation_basis", STRING, false),
                tuple("criteria", "array", false),
                tuple("values", OBJECT, false),
                tuple("free_fields", OBJECT, false));
        assertThat(deliver.declaredField("verdict").valueNames())
            .containsExactly("green", "red", "question");
        assertThat(deliver.declaredField("verdict").values()).as("each value described")
            .hasSize(3);
        assertThat(deliver.fieldArguments()).filteredOn(argument -> !argument.required())
            .as("an optional part takes no default")
            .allMatch(argument -> Argument.UNSET.equals(argument.fallback()));
        assertThat(deliver.refusals()).contains(RefusalCode.CLAIM_HELD, RefusalCode.CLAIM_ABSENT,
                RefusalCode.RECEIPT_WRONG, RefusalCode.TRANSITION_REFUSED,
                RefusalCode.CONFLICT_TOKEN_MISSING, RefusalCode.CONFLICT_TOKEN_STALE,
                RefusalCode.ARGUMENT_MISSING, RefusalCode.ARGUMENT_INVALID,
                RefusalCode.ARGUMENT_UNKNOWN, RefusalCode.ROLE_INSUFFICIENT)
            .doesNotContain(RefusalCode.OPTION_UNOFFERED, RefusalCode.CHILDREN_UNFINISHED);
    }

    @Test
    void a_report_on_a_criterion_declares_criterion_status_and_evidence_with_its_items() {
        Argument criteria = ProcessVerb.DELIVER.declaredField("criteria");
        Argument.Elements report = Objects.requireNonNull(criteria.elements(),
            "criteria declares the members of a report (D35)");
        assertThat(report.members()).extracting(Argument::name, Argument::type,
                Argument::required, Argument::placement)
            .containsExactly(
                tuple("criterion", STRING, true, Argument.Placement.FIELDS),
                tuple("status", STRING, true, Argument.Placement.FIELDS),
                tuple("evidence", STRING, false, Argument.Placement.FIELDS));
        assertThat(report.member("status").valueNames())
            .containsExactly("met", "not_met", "not_applicable");
        assertThat(report.member("status").values()).as("each value described").hasSize(3);
        assertThat(report.minItems()).as("a delivery may report on no criterion").isNull();

        Map<String, Object> declared = SurfaceDeclaration.argumentAsMap(new Argument(
                criteria.name(), criteria.type(), criteria.required(), criteria.placement(),
                () -> "the reports", null, List.of(), criteria.fallback(),
                new Argument.Elements(List.of(
                    Argument.member("criterion", STRING, true, () -> "the criterion"),
                    Argument.memberOneOf("status", true, List.of(
                            Argument.value("met", () -> "met"),
                            Argument.value("not_met", () -> "missed"),
                            Argument.value("not_applicable", () -> "outside")),
                        () -> "the status"),
                    Argument.member("evidence", STRING, false, () -> "the evidence")),
                    report.minItems())), true);
        assertThat(declared.keySet())
            .as("a list of objects is declared with its items, without a default")
            .containsExactly("name", "type", "required", "placement", "description", "items");
    }

    @Test
    void rework_and_accept_declare_the_permission_to_confirm_and_no_receipt() {
        assertThat(ProcessVerb.REWORK.permissions())
            .containsExactly(DispatchPermission.TASK_CONFIRM);
        assertThat(ProcessVerb.ACCEPT.permissions())
            .containsExactly(DispatchPermission.TASK_CONFIRM);
        assertThat(ProcessVerb.REWORK.arguments()).extracting(Argument::name, Argument::required)
            .as("rework takes the address, the token and its remark (D38)")
            .containsExactly(tuple(ADDRESS, true), tuple(TOKEN, false), tuple("remark", true));
        assertThat(ProcessVerb.ACCEPT.arguments()).extracting(Argument::name)
            .as("accept takes nothing beside the address and the token (D38)")
            .containsExactly(ADDRESS, TOKEN);
        assertThat(ProcessVerb.ACCEPT.hasFields()).isFalse();
        for (ProcessVerb judging : List.of(ProcessVerb.REWORK, ProcessVerb.ACCEPT)) {
            assertThat(judging.effectClass()).isEqualTo(EffectClass.ITEM_TRANSITION);
            assertThat(judging.refusals()).as("%s is no holder's call", judging.call())
                .contains(RefusalCode.TRANSITION_REFUSED, RefusalCode.CONFLICT_TOKEN_MISSING,
                    RefusalCode.CONFLICT_TOKEN_STALE)
                .doesNotContain(RefusalCode.CLAIM_HELD, RefusalCode.CLAIM_ABSENT,
                    RefusalCode.RECEIPT_WRONG);
        }
    }

    @Test
    void the_twenty_four_calls_up_to_t9_keep_their_order_the_three_of_t9_their_last() {
        assertThat(ProcessVerb.names(Surface.MCP))
            .as("twenty-four calls up to T9, in their order; the five reads of T10 follow")
            .startsWith("dispatch_read_definition", "dispatch_start", "dispatch_conclude",
                "dispatch_instance_withdraw", "dispatch_reference_attach",
                "dispatch_reference_detach", "dispatch_create", "dispatch_update",
                "dispatch_delete", "dispatch_send", "dispatch_claim", "dispatch_renew",
                "dispatch_release", "dispatch_defer", "dispatch_hold", "dispatch_resume",
                "dispatch_fail", "dispatch_reject", "dispatch_withdraw", "dispatch_ask",
                "dispatch_answer", "dispatch_deliver", "dispatch_rework", "dispatch_accept");
        assertThat(ProcessVerb.names(Surface.REST).subList(0, 24))
            .as("the same names on REST, unprefixed").endsWith("deliver", "rework", "accept");
    }
}
