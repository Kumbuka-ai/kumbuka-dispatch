/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.adapter.payload;

import ai.kumbuka.dispatch.contract.TargetSurface;
import ai.kumbuka.dispatch.domain.DefinitionFixture;
import ai.kumbuka.dispatch.surface.Argument;
import ai.kumbuka.dispatch.surface.InstanceWire;
import ai.kumbuka.dispatch.surface.MatrixWire;
import ai.kumbuka.dispatch.surface.MatrixWire.Caller;
import ai.kumbuka.dispatch.surface.ProcessVerb;
import ai.kumbuka.dispatch.surface.ReadWire;
import ai.kumbuka.dispatch.surface.Refusal;
import ai.kumbuka.dispatch.surface.RefusalCode;
import ai.kumbuka.dispatch.surface.Surface;
import ai.kumbuka.dispatch.surface.UnexpectedFailures;
import ai.kumbuka.dispatch.surface.VerbName;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestIdentityAssociation;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The adapter's half of a call: what the form check refuses before anything
 * below it is called, how a call that passes it reaches the kernel, and how a
 * kernel refusal is told -- with the task as it stands.
 *
 * <p><strong>Refused before the kernel.</strong> Every one of the thirty-nine
 * calls of the catalogue is made on the assistant surface with its required
 * arguments in their forms, in a scope the directory does not know: whole,
 * it passes the form check and is answered {@code NOT_FOUND} by the
 * resolution of its scope, the first step below the form check (C1.3). With
 * an invented argument at the top or under {@code fields}, or without one of
 * its required arguments, the same call is refused by the form check and
 * never reaches the scope; nothing is written. The arguments are made from
 * the declaration, which here is the input and not the expectation: the
 * expectation, a refusal by the argument's name and never its value, is
 * DEC-0043 R17 to R19's and the shared code table's.
 *
 * <p><strong>Told with the task as it stands.</strong> On tasks staged in the
 * probing scope ({@link MatrixWire}): a kernel refusal names the call
 * attempted, the task's state and the calls open to the caller; a stale token
 * travels with the task's address, its fields, its current token and the
 * service (DEC-0041); a holder's call by a caller who holds nothing says who
 * holds the task. Where nothing that moves the work is open to the caller,
 * the answer says what the task waits for (C6.1); after a claim the read of
 * the commission stands first in {@code next} (D39), and the confirmer of a
 * delivered task is offered the read of the answer before its judgement.
 *
 * <p>Every expected code and status is the shared code table's; the steps of
 * {@code next} after a claim are the concept's ({@link
 * TargetSurface#FIRST_NEXT_CALL}, {@link TargetSurface#FIRST_NEXT_DOES}).
 *
 * <p>One case of the former method {@code
 * a_combination_the_kernel_would_meet_as_a_defect_is_refused_first} has no
 * subject: an {@code update} that names no field is no refusal of the new
 * kernel's form check, and refusing it would be a new rule. The other methods
 * of the former class stand here, rebuilt on the wire.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class CallBindingIT {

    private static final String NOWHERE = "zz-nowhere";
    private static final String TASK_ELSEWHERE = "dispatch://" + NOWHERE + "/sprint/7.1";
    private static final String INSTANCE_ELSEWHERE = "dispatch://" + NOWHERE + "/sprint/7";
    private static final String INVENTED = "zz-invented";
    private static final String REASON = "reason";
    private static final String DATA = "data";
    private static final String OFFENDERS = "offenders";
    private static final String ATTEMPTED = "attempted";
    private static final String STATE = "state";
    private static final String FIELDS = InstanceWire.FIELDS;
    private static final String RECEIPT = "receipt";
    private static final String DURATION = "duration";
    private static final String STALE = "2001-01-01T00:00:00Z";

    /** The acts on an instance and the read of its trace: they take an instance's address. */
    private static final List<String> ON_AN_INSTANCE = List.of("conclude", "instance_withdraw",
        "reference_attach", "reference_detach", "read_trace");

    @Inject TestIdentityAssociation identity;

    private String[] instance;

    @BeforeEach
    void stage() {
        MatrixWire.stage();
        instance = MatrixWire.instance(identity, "call-binding");
    }

    // =======================================================================
    // Refused before the kernel: nothing below is called
    // =======================================================================

    @Test
    void an_invented_argument_is_refused_by_name_at_either_level_for_every_call() {
        Caller.D.act(identity);
        Map<String, Long> before = DefinitionFixture.rowCounts();
        List<String> wrong = new ArrayList<>();
        for (ProcessVerb call : ProcessVerb.values()) {
            String reached = reason(call, complete(call));
            if (!RefusalCode.NOT_FOUND.name().equals(reached)) {
                wrong.add(call.call() + " whole reached " + reached + ", not the scope");
            }
            Map<String, Object> top = new LinkedHashMap<>(complete(call));
            top.put(INVENTED, "x");
            expectUnknown(call, top, wrong);
            if (call.hasFields()) {
                Map<String, Object> nested = new LinkedHashMap<>(complete(call));
                Map<String, Object> fields = new LinkedHashMap<>(fieldsOf(nested));
                fields.put(INVENTED, "x");
                nested.put(FIELDS, fields);
                expectUnknown(call, nested, wrong);
            }
        }
        assertThat(wrong)
            .as("a whole call reaches the scope, and one with an invented argument at either "
                + "level is refused by the form check before it, naming none of what arrived")
            .isEmpty();
        assertThat(DefinitionFixture.rowCounts()).as("nothing was written").isEqualTo(before);
    }

    @Test
    void a_missing_mandatory_argument_is_refused_by_the_surface_for_every_call() {
        Caller.D.act(identity);
        Map<String, Long> before = DefinitionFixture.rowCounts();
        List<String> wrong = new ArrayList<>();
        int refusals = 0;
        for (ProcessVerb call : ProcessVerb.values()) {
            for (Argument argument : call.arguments()) {
                if (!argument.required()) {
                    continue;
                }
                refusals++;
                Map<String, Object> without = new LinkedHashMap<>(complete(call));
                String path = argument.name();
                if (call.fieldArguments().contains(argument)) {
                    Map<String, Object> fields = new LinkedHashMap<>(fieldsOf(without));
                    fields.remove(argument.name());
                    without.put(FIELDS, fields);
                    path = FIELDS + "." + path;
                } else {
                    without.remove(argument.name());
                }
                Map<String, Object> refusal = InstanceWire.refusal(InstanceWire.mcp(call.call(),
                    without));
                String answered = refusal.get(REASON) + " " + data(refusal).get(OFFENDERS);
                String expected = RefusalCode.ARGUMENT_MISSING.name() + " " + List.of(path);
                if (!expected.equals(answered)) {
                    wrong.add(call.call() + " without " + path + ": " + answered);
                }
            }
        }
        assertThat(refusals).as("every call takes at least one required argument")
            .isGreaterThanOrEqualTo(TargetSurface.MCP.size());
        assertThat(wrong).as("a missing required argument is refused as missing, by its path")
            .isEmpty();
        assertThat(DefinitionFixture.rowCounts()).as("nothing was written").isEqualTo(before);
    }

    /**
     * The conflict token is the kernel's to handle (C1.1): a call without one
     * passes the form check and the scope, and the kernel refuses it as
     * {@code CONFLICT_TOKEN_MISSING}, 428, where the caller may see the task.
     */
    @Test
    void a_call_without_its_conflict_token_reaches_the_kernel() {
        MatrixWire.Staged draft = MatrixWire.situation(identity, instance, "draft", Caller.H);
        Map<String, Object> refused = InstanceWire.refusal(InstanceWire.mcp("dispatch_update",
            Map.of(InstanceWire.ADDRESS, draft.task(), FIELDS, Map.of("title", "another"))));
        assertThat(refused.get(REASON)).isEqualTo(RefusalCode.CONFLICT_TOKEN_MISSING.name());
        assertThat(data(refused)).containsEntry(ATTEMPTED, "dispatch_update");

        Response overRest = given().contentType(ContentType.JSON)
            .body(Map.of(FIELDS, Map.of("title", "another")))
            .patch(InstanceWire.path(draft.task()));
        assertThat(overRest.statusCode()).as(overRest.asString()).isEqualTo(428);
        assertThat(overRest.jsonPath().getString(REASON))
            .isEqualTo(RefusalCode.CONFLICT_TOKEN_MISSING.name());
        assertThat(overRest.jsonPath().getString("data.attempted")).isEqualTo("update");
    }

    @Test
    void an_address_whose_number_does_not_fit_is_refused_by_name_on_both_surfaces() {
        Caller.C.act(identity);
        for (String past : List.of("2147483648999.1", "7.99999999999")) {
            String address = "dispatch://" + InstanceWire.SLUG + "/sprint/" + past;
            Map<String, Object> overMcp = InstanceWire.refusal(InstanceWire.mcp("dispatch_read",
                Map.of(InstanceWire.ADDRESS, address)));
            assertThat(overMcp.get(REASON)).as(past)
                .isEqualTo(RefusalCode.ADDRESS_MALFORMED.name());
            assertThat(data(overMcp).get(OFFENDERS)).as(past)
                .isEqualTo(List.of(InstanceWire.ADDRESS));
            assertThat(String.valueOf(overMcp)).as("the value sent is not repeated")
                .doesNotContain(past);

            Response overRest = given().get(InstanceWire.path(address));
            assertThat(overRest.statusCode()).as(past).isEqualTo(400);
            assertThat(overRest.jsonPath().getString(REASON)).as(past)
                .isEqualTo(RefusalCode.ADDRESS_MALFORMED.name());
            assertThat(overRest.asString()).doesNotContain(past);
        }
    }

    @Test
    void a_lease_or_a_deferral_past_what_a_task_stores_is_refused_by_name() {
        MatrixWire.Staged open = MatrixWire.situation(identity, instance, "open", Caller.H);
        Caller.H.act(identity);
        Map<String, Object> lease = InstanceWire.refusal(InstanceWire.mcp("dispatch_claim",
            Map.of(InstanceWire.ADDRESS, open.task(), DURATION, "PT3000000000H")));
        assertThat(lease.get(REASON)).isEqualTo(RefusalCode.ARGUMENT_INVALID.name());
        assertThat(data(lease).get(OFFENDERS)).isEqualTo(List.of(DURATION));
        assertThat(String.valueOf(lease)).doesNotContain("3000000000");

        MatrixWire.Staged active = MatrixWire.situation(identity, instance, "active", Caller.H);
        Caller.H.act(identity);
        String token = InstanceWire.token(MatrixWire.read(active.task()));
        for (String notBefore : List.of("+1000000000-01-01T00:00:00Z", "-5000-01-01T00:00:00Z")) {
            Map<String, Object> deferral = InstanceWire.refusal(InstanceWire.mcp("dispatch_defer",
                Map.of(InstanceWire.ADDRESS, active.task(), RECEIPT, active.receipt(),
                    InstanceWire.TOKEN, token, FIELDS, Map.of("not_before", notBefore))));
            assertThat(deferral.get(REASON)).as(notBefore)
                .isEqualTo(RefusalCode.ARGUMENT_INVALID.name());
            assertThat(data(deferral).get(OFFENDERS)).isEqualTo(List.of("fields.not_before"));
            assertThat(String.valueOf(deferral)).doesNotContain(notBefore);
        }
    }

    /**
     * A lease of no length or of a negative one is a form fault the adapter
     * refuses before the scope is resolved, by the argument that carried it.
     */
    @Test
    void a_lease_of_no_length_or_a_negative_one_is_refused_by_name() {
        Caller.H.act(identity);
        for (String duration : List.of("PT0S", "-PT1H", "PT-5M")) {
            Map<String, Object> refused = InstanceWire.refusal(InstanceWire.mcp("dispatch_claim",
                Map.of(InstanceWire.ADDRESS, TASK_ELSEWHERE, DURATION, duration)));
            assertThat(refused.get(REASON)).as(duration)
                .isEqualTo(RefusalCode.ARGUMENT_INVALID.name());
            assertThat(data(refused).get(OFFENDERS)).as(duration).isEqualTo(List.of(DURATION));
            assertThat(String.valueOf(refused)).as(duration).doesNotContain(duration);
        }
    }

    @Test
    void a_combination_the_kernel_would_meet_as_a_defect_is_refused_first() {
        Caller.D.act(identity);
        assertThat(InstanceWire.refusal(InstanceWire.mcp("dispatch_hold", Map.of(
                InstanceWire.ADDRESS, TASK_ELSEWHERE, RECEIPT, "r",
                FIELDS, Map.of(REASON, "question")))).get(REASON))
            .as("a question puts a task on hold through ask, never through hold")
            .isEqualTo(RefusalCode.ARGUMENT_INVALID.name());
        assertThat(InstanceWire.refusal(InstanceWire.mcp("dispatch_ask", Map.of(
                InstanceWire.ADDRESS, TASK_ELSEWHERE, RECEIPT, "r", FIELDS, Map.of("questions",
                    List.of(Map.of("id", "q1", "text", "Which one?", "selection", "one",
                        "required", true)))))).get(REASON))
            .as("a question with a selection and no options could never be answered: its "
                + "options are missing")
            .isEqualTo(RefusalCode.ARGUMENT_MISSING.name());

        MatrixWire.Staged asked = MatrixWire.situation(identity, instance, "asked", Caller.H);
        Caller.C.act(identity);
        Map<String, Long> before = DefinitionFixture.rowCounts();
        assertThat(InstanceWire.refusal(InstanceWire.mcp("dispatch_answer", Map.of(
                InstanceWire.ADDRESS, asked.task(), InstanceWire.TOKEN,
                InstanceWire.token(MatrixWire.read(asked.task())), FIELDS, Map.of("outcome",
                    "declined", "answers", List.of(Map.of("question", "q1", "text", "yes"))))))
                .get(REASON))
            .as("a declined answer carries no answer to a question: refused by the rules of "
                + "the answer (D36), which the kernel applies under the lock, before the "
                + "store would meet the declined answer with rows as a defect")
            .isEqualTo(RefusalCode.ARGUMENT_INVALID.name());
        assertThat(DefinitionFixture.rowCounts()).as("and nothing was written").isEqualTo(before);
    }

    @Test
    void an_undeclared_filter_is_refused() {
        Caller.C.act(identity);
        Map<String, Object> refused = InstanceWire.refusal(InstanceWire.mcp("dispatch_query",
            Map.of("scope", InstanceWire.SLUG, "selector", instance[0], "holder", "self")));
        assertThat(refused.get(REASON)).isEqualTo(RefusalCode.ARGUMENT_UNKNOWN.name());
        assertThat(String.valueOf(refused)).doesNotContain("holder").doesNotContain("self");
    }

    // =======================================================================
    // What comes back
    // =======================================================================

    @Test
    void after_a_claim_read_text_stands_first_in_next_with_the_concept_s_sentence() {
        for (Caller holder : List.of(Caller.H, Caller.D)) {
            MatrixWire.Staged open = MatrixWire.situation(identity, instance, "open", holder);
            holder.act(identity);
            Map<String, Object> claimed = InstanceWire.answer(InstanceWire.mcp("dispatch_claim",
                Map.of(InstanceWire.ADDRESS, open.task())));
            List<Map<String, Object>> next = steps(claimed);
            assertThat(next.get(0).get("call")).as("the read %s's permission admits", holder)
                .isEqualTo(holder == Caller.H ? TargetSurface.FIRST_NEXT_CALL
                    : TargetSurface.FIRST_NEXT_CALL_EVERY_TEXT);
            assertThat(next.get(0).get("does")).isEqualTo(TargetSurface.FIRST_NEXT_DOES);
            assertThat(ReadWire.steps(claimed).subList(1, 3))
                .as("and after it the holder's calls").containsExactly("dispatch_renew",
                    "dispatch_release");
            assertThat(claimed.get(RECEIPT)).as("beside the receipt").isNotNull();
        }
    }

    @Test
    void the_commissioner_of_a_delivered_task_reads_the_answer_before_accepting() {
        MatrixWire.Staged delivered = MatrixWire.situation(identity, instance, "delivered",
            Caller.H);
        Caller.C.act(identity);
        assertThat(MatrixWire.next(MatrixWire.read(delivered.task())))
            .as("the read of the answer first, then the judgement, the withdraw, and the "
                + "appendix and the tag beside the work")
            .containsExactly("read_text", "rework", "accept", "withdraw", "appendix_attach",
                "tag_attach");
    }

    @Test
    void where_nothing_is_open_the_answer_says_what_the_task_waits_for() {
        MatrixWire.Staged active = MatrixWire.situation(identity, instance, "active", Caller.H);
        Caller.K.act(identity);
        Map<String, Object> read = MatrixWire.read(active.task());
        assertThat(MatrixWire.next(read)).as("another executor may only tag the task")
            .containsExactly("tag_attach");
        assertThat(String.valueOf(read.get("waiting_for")))
            .as("so the answer says what the task waits for").isNotBlank().isNotEqualTo("null");

        Caller.C.act(identity);
        assertThat(MatrixWire.read(active.task()))
            .as("the commissioner may withdraw it, and is told nothing it waits for")
            .doesNotContainKey("waiting_for");
    }

    /**
     * A stale token is told with the task as it stands (DEC-0041, C8.7): its
     * address, its fields, its current token and the service that holds it.
     */
    @Test
    void a_stale_conflict_token_is_refused_with_the_task_as_it_stands() {
        MatrixWire.Staged open = MatrixWire.situation(identity, instance, "open", Caller.H);
        Caller.C.act(identity);
        String current = InstanceWire.token(MatrixWire.read(open.task()));

        Response made = InstanceWire.mcp("dispatch_withdraw", Map.of(InstanceWire.ADDRESS,
            open.task(), InstanceWire.TOKEN, STALE));
        Map<String, Object> refused = InstanceWire.refusal(made);

        assertThat(refused.get(REASON)).isEqualTo(RefusalCode.CONFLICT_TOKEN_STALE.name());
        assertThat(data(refused)).containsEntry("conflict_token", current)
            .containsEntry(InstanceWire.ADDRESS, open.task())
            .containsEntry("service", "dispatch")
            .containsEntry(STATE, "open");
        assertThat(mapOf(data(refused).get(FIELDS))).as("the task's fields as a read answers them")
            .containsEntry(STATE, "open");
        assertThat(String.valueOf(refused.get("message"))).contains("data.conflict_token")
            .doesNotContain(current);
    }

    @Test
    void a_claim_before_a_deferral_has_passed_is_refused_as_deferral_pending() {
        MatrixWire.Staged deferred = MatrixWire.situation(identity, instance, "deferred",
            Caller.H);
        for (Caller executor : List.of(Caller.H, Caller.K)) {
            executor.act(identity);
            Map<String, Object> refused = InstanceWire.refusal(InstanceWire.mcp(
                "dispatch_claim", Map.of(InstanceWire.ADDRESS, deferred.task())));
            assertThat(refused.get(REASON)).as("%s", executor)
                .isEqualTo(RefusalCode.DEFERRAL_PENDING.name());
            assertThat(data(refused)).containsEntry(STATE, "open");
        }
    }

    /**
     * The holder's call by a caller who holds nothing is told by who holds the
     * task: another executor ({@code CLAIM_HELD}), or nobody, because nobody
     * does or the caller's own lease ended ({@code CLAIM_ABSENT}); each 409 and
     * each with the attempted call, the state and the calls open, and nothing
     * the task waits for (C8.6, C8.7).
     */
    @Test
    void a_holder_s_call_by_a_caller_who_holds_nothing_is_told_by_who_holds_the_task() {
        Map<String, String> told = new LinkedHashMap<>();
        told.put("active by another executor", released("active", Caller.K));
        told.put("open, held by nobody", released("open", Caller.H));
        told.put("lapsed, by its former holder", released("lapsed", Caller.H));
        assertThat(told).containsExactly(
            Map.entry("active by another executor", "CLAIM_HELD active"),
            Map.entry("open, held by nobody", "CLAIM_ABSENT open"),
            Map.entry("lapsed, by its former holder", "CLAIM_ABSENT open"));
    }

    /**
     * The one code no caller can raise on the wire, held to DEC-0042 here: a
     * kernel that fails with the caller's value in its own message, under a
     * call that carries it, answers with neither. The wire half is {@code
     * UnexpectedFailureIT}.
     */
    @Test
    void an_unexpected_failure_gives_back_no_value_the_call_carried() {
        String marker = "zzecho7319";
        Refusal refused = UnexpectedFailures.refuse(
            VerbName.of(ProcessVerb.CREATE, Surface.MCP),
            new IllegalStateException("broke on " + marker));

        assertThat(refused.code()).isEqualTo(RefusalCode.UNEXPECTED_FAILURE);
        assertThat(refused.code().status()).isEqualTo(500);
        assertThat(refused.message()).doesNotContain(marker);
        assertThat(String.valueOf(refused.data())).doesNotContain(marker);
        assertThat(Wire.data(refused).get("reference")).as("the reference to report")
            .asString().isNotBlank();
    }

    // =======================================================================

    /** A release by a caller of a task staged with H as its holder: its code and the state told. */
    private String released(String situation, Caller caller) {
        MatrixWire.Staged staged = MatrixWire.situation(identity, instance, situation, Caller.H);
        caller.act(identity);
        Response made = InstanceWire.mcp("dispatch_release", Map.of(InstanceWire.ADDRESS,
            staged.task(), RECEIPT, staged.receipt()));
        Map<String, Object> refused = InstanceWire.refusal(made);
        Map<String, Object> data = data(refused);
        assertThat(data).as(situation).containsEntry(ATTEMPTED, "dispatch_release")
            .containsKey("next").doesNotContainKey("waiting_for");
        assertThat(RefusalCode.valueOf(String.valueOf(refused.get(REASON))).status())
            .isEqualTo(409);
        return refused.get(REASON) + " " + data.get(STATE);
    }

    private void expectUnknown(ProcessVerb call, Map<String, Object> arguments,
                               List<String> wrong) {
        Response made = InstanceWire.mcp(call.call(), arguments);
        Map<String, Object> refusal = InstanceWire.refusal(made);
        if (!RefusalCode.ARGUMENT_UNKNOWN.name().equals(refusal.get(REASON))
                || made.asString().contains(INVENTED)
                || !(data(refusal).get("accepts") instanceof List<?> accepts && !accepts.isEmpty())) {
            wrong.add(call.call() + " with an invented argument: " + refusal);
        }
    }

    /** The code of a call on the assistant surface. */
    private static String reason(ProcessVerb call, Map<String, Object> arguments) {
        return String.valueOf(InstanceWire.refusal(InstanceWire.mcp(call.call(), arguments))
            .get(REASON));
    }

    /** A call's required arguments, each in its form, in the scope nobody knows. */
    private static Map<String, Object> complete(ProcessVerb call) {
        String name = call.call().substring(MatrixWire.PREFIX.length());
        Map<String, Object> arguments = new LinkedHashMap<>();
        call.topArguments().stream().filter(Argument::required)
            .forEach(argument -> arguments.put(argument.name(), valueFor(name, argument)));
        Map<String, Object> fields = new LinkedHashMap<>();
        call.fieldArguments().stream().filter(Argument::required)
            .forEach(argument -> fields.put(argument.name(), valueFor(name, argument)));
        if (!fields.isEmpty()) {
            arguments.put(FIELDS, fields);
        }
        return arguments;
    }

    private static Object valueFor(String call, Argument argument) {
        return switch (argument.name()) {
            case "address" -> ON_AN_INSTANCE.contains(call) ? INSTANCE_ELSEWHERE : TASK_ELSEWHERE;
            case "curated_in" -> "dispatch://" + NOWHERE + "/sprint/8.1";
            case "scope" -> NOWHERE;
            case "selector" -> "sprint";
            case "not_before" -> Instant.now().plus(1, ChronoUnit.DAYS).toString();
            case "questions" -> List.of(Map.of("id", "q1", "text", "Which one?",
                "selection", "none", "required", true));
            case "outcome" -> "declined";
            case "kind" -> "reference";
            case "value" -> "https://example.org/zz";
            case "tag" -> "team:alpha";
            default -> switch (argument.type()) {
                case Argument.BOOLEAN -> true;
                case Argument.INTEGER -> 1;
                default -> argument.values().isEmpty() ? "a " + argument.name()
                    : argument.valueNames().get(0);
            };
        };
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> fieldsOf(Map<String, Object> arguments) {
        Object fields = arguments.get(FIELDS);
        return fields instanceof Map ? (Map<String, Object>) fields : Map.of();
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> steps(Map<String, Object> answer) {
        return (List<Map<String, Object>>) answer.get(InstanceWire.NEXT);
    }

    private static Map<String, Object> data(Map<String, Object> refusal) {
        return mapOf(refusal.get(DATA));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> mapOf(@Nullable Object value) {
        return value instanceof Map ? (Map<String, Object>) value : Map.of();
    }
}
