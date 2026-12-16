/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import ai.kumbuka.dispatch.domain.DefinitionFixture;
import ai.kumbuka.dispatch.fixture.LogLines;
import ai.kumbuka.dispatch.platform.PlatformFixture;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestIdentityAssociation;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.LogRecord;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The five calls that interrupt and close a task on the verb surface: who may
 * make them on each surface, what the surface offers, the form of their
 * arguments, the withdraw of a task at its address, and what the log keeps of
 * them.
 *
 * <p>Every expectation is written here from the order and the interim mapping
 * of the design of the service: the executor's realm role holds {@code dispatch.task.execute}
 * and the console's does not; the console's holds {@code
 * dispatch.task.withdraw} and the executor's does not; the tool list and the
 * declaration name the calls the service offers and no other,
 * {@code dispatch_instance_withdraw} and {@code dispatch_withdraw} two of them,
 * the five new ones custom methods on a task; a hold names its reason, one of
 * {@code dependency} and {@code external}, and a fail and a reject their
 * remark; and no log line carries a receipt, a remark, a title or a role.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class TransitionCallsIT {

    private static final String PREFIX = "dispatch_";
    private static final String HOLD = "hold";
    private static final String RESUME = "resume";
    private static final String FAIL = "fail";
    private static final String REJECT = "reject";
    private static final String WITHDRAW = "withdraw";
    private static final String RECEIPT = "receipt";
    private static final String REASON = "reason";
    private static final String REMARK = "remark";
    private static final String OFFENDERS = "offenders";
    private static final String TRANSITION = "ITEM_TRANSITION";

    private static final List<String> OFFERED = List.of(PREFIX + "read_definition",
        PREFIX + "start", PREFIX + "conclude", PREFIX + "instance_withdraw",
        PREFIX + "reference_attach", PREFIX + "reference_detach", PREFIX + "create",
        PREFIX + "update", PREFIX + "delete", PREFIX + "send", PREFIX + "claim",
        PREFIX + "renew", PREFIX + "release", PREFIX + "defer", PREFIX + HOLD, PREFIX + RESUME,
        PREFIX + FAIL, PREFIX + REJECT, PREFIX + WITHDRAW, PREFIX + "ask", PREFIX + "answer",
        PREFIX + "deliver", PREFIX + "rework", PREFIX + "accept", PREFIX + "read",
        PREFIX + "read_text", PREFIX + "read_own_text", PREFIX + "read_free_fields",
        PREFIX + "read_trace", PREFIX + "query", PREFIX + "annotate", PREFIX + "relate",
        PREFIX + "unrelate", PREFIX + "tag_attach", PREFIX + "tag_detach",
        PREFIX + "appendix_attach", PREFIX + "read_appendices", PREFIX + "define",
        PREFIX + "activate");

    private static final String TITLE = "zz-title-6114";
    private static final String ROLE = "zz-role-6114";
    private static final String MARKED = "zz-remark-6114";

    @Inject TestIdentityAssociation identity;

    private TaskWire.Planted planted;
    private String instance;

    @BeforeEach
    void stage() {
        PlatformFixture.grantDirectoryAccess();
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        planted = TaskWire.plant("transition-calls", "review");
        instance = TaskWire.started(planted.selector());
    }

    // -----------------------------------------------------------------------
    // Who may
    // -----------------------------------------------------------------------

    @Test
    void the_executor_holds_resumes_fails_and_rejects_on_both_surfaces_and_the_console_none() {
        for (boolean rest : List.of(false, true)) {
            String task = sent("executed");
            Map<String, Object> claimed = claimed(task);
            String receipt = String.valueOf(claimed.get(RECEIPT));

            Map<String, Object> held = admitted(task, HOLD, InstanceWire.EXECUTOR,
                Map.of(RECEIPT, receipt, InstanceWire.FIELDS, Map.of(REASON, "dependency")),
                InstanceWire.token(claimed), rest);
            assertThat(fields(held)).containsEntry(InstanceWire.STATE, "on_hold")
                .containsEntry("hold_reason", "dependency");
            Map<String, Object> resumed = admitted(task, RESUME, InstanceWire.EXECUTOR,
                Map.of(RECEIPT, receipt), InstanceWire.token(held), rest);
            assertThat(fields(resumed)).containsKey("lease_expires_at");
            Map<String, Object> failed = admitted(task, FAIL, InstanceWire.EXECUTOR,
                Map.of(RECEIPT, receipt, InstanceWire.FIELDS, Map.of(REMARK, "it broke")),
                InstanceWire.token(resumed), rest);
            assertThat(fields(failed)).containsEntry("resolution", "failed");

            String offered = sent("declined");
            Map<String, Object> rejected = admitted(offered, REJECT, InstanceWire.EXECUTOR,
                Map.of(InstanceWire.FIELDS, Map.of(REMARK, "not ours")), tokenOf(offered), rest);
            assertThat(fields(rejected)).containsEntry("resolution", "rejected");
        }
    }

    @Test
    void the_console_withdraws_a_task_on_both_surfaces_and_the_executor_does_not() {
        for (boolean rest : List.of(false, true)) {
            String task = sent("withdrawn");
            Map<String, Object> withdrawn = admitted(task, WITHDRAW, InstanceWire.CONSOLE,
                Map.of(), tokenOf(task), rest);
            assertThat(fields(withdrawn)).containsEntry(InstanceWire.STATE, "closed")
                .containsEntry("resolution", "withdrawn");
            assertThat(withdrawn.get(InstanceWire.ADDRESS)).as("the task, at its address")
                .isEqualTo(task);
        }
    }

    // -----------------------------------------------------------------------
    // What the surface offers
    // -----------------------------------------------------------------------

    @Test
    void the_tool_list_and_the_declaration_name_exactly_the_calls_offered() {
        assertThat(InstanceWire.rpc("tools/list", Map.of()).jsonPath()
                .getList("result.tools.name", String.class))
            .as("tools/list offers the thirty-nine tools: the fourteen of T2 to T5, the closing "
                + "of an instance as dispatch_instance_withdraw, the five of T6, ask and "
                + "answer, deliver, rework and accept, the five reads of T10, the six of T11, "
                + "the two of T14, define and activate of REA-0026, and no other")
            .containsExactlyElementsOf(OFFERED);
        Response declaration = given().get("/api/declaration");
        assertThat(declaration.jsonPath().getList("calls.identity", String.class))
            .as("and the declaration names the thirty-nine calls, the two withdraws apart")
            .containsExactlyElementsOf(OFFERED)
            .contains(PREFIX + "instance_withdraw", PREFIX + WITHDRAW);
        assertThat(declaration.jsonPath().getList("calls.effect_class", String.class)
                .subList(14, 19))
            .as("each of the five a custom method on a task")
            .containsExactly(TRANSITION, TRANSITION, TRANSITION, TRANSITION, TRANSITION);
        assertThat(declaration.jsonPath().getList("calls.rest_name", String.class).subList(14, 19))
            .containsExactly(HOLD, RESUME, FAIL, REJECT, WITHDRAW);
    }

    // -----------------------------------------------------------------------
    // The form of the arguments
    // -----------------------------------------------------------------------

    @Test
    void a_hold_names_a_reason_of_its_two_and_a_fail_and_a_reject_their_remark() {
        String offered = sent("forms-reject");
        String task = sent("forms");
        Map<String, Object> claimed = claimed(task);
        String receipt = String.valueOf(claimed.get(RECEIPT));
        String token = InstanceWire.token(claimed);
        Map<String, Long> before = DefinitionFixture.rowCounts();

        refused(task, HOLD, Map.of(RECEIPT, receipt, InstanceWire.TOKEN, token),
            "ARGUMENT_MISSING", "fields.reason");
        for (String reason : List.of("question", "zz-unknown-6114")) {
            Response answer = InstanceWire.mcp(PREFIX + HOLD, Map.of(InstanceWire.ADDRESS, task,
                RECEIPT, receipt, InstanceWire.TOKEN, token,
                InstanceWire.FIELDS, Map.of(REASON, reason)));
            Map<String, Object> refusal = InstanceWire.refusal(answer);
            assertThat(refusal.get(InstanceWire.REASON)).as(reason).isEqualTo("ARGUMENT_INVALID");
            assertThat(InstanceWire.data(refusal).get(OFFENDERS))
                .isEqualTo(List.of("fields.reason"));
            assertThat(answer.asString()).as("the value sent is not repeated")
                .doesNotContain("zz-unknown-6114");
        }
        refused(task, FAIL, Map.of(RECEIPT, receipt, InstanceWire.TOKEN, token),
            "ARGUMENT_MISSING", "fields.remark");
        refused(offered, REJECT, Map.of(InstanceWire.TOKEN, tokenOf(offered)),
            "ARGUMENT_MISSING", "fields.remark");
        assertThat(DefinitionFixture.rowCounts()).as("no refused call wrote anything")
            .isEqualTo(before);

        assertThat(InstanceWire.answer(InstanceWire.mcp(PREFIX + HOLD, Map.of(
                InstanceWire.ADDRESS, task, RECEIPT, receipt, InstanceWire.TOKEN, token,
                InstanceWire.FIELDS, Map.of(REASON, "external")))).get(InstanceWire.FIELDS))
            .as("RED STATE, observed: a hold with a reason of its two is taken")
            .isNotNull();
    }

    @Test
    void a_resume_duration_that_is_no_positive_iso_8601_duration_is_refused_on_both_surfaces() {
        String task = sent("durations");
        Map<String, Object> claimed = claimed(task);
        String receipt = String.valueOf(claimed.get(RECEIPT));
        InstanceWire.as(identity, InstanceWire.EXECUTOR);
        Map<String, Object> held = InstanceWire.answer(InstanceWire.mcp(PREFIX + HOLD, Map.of(
            InstanceWire.ADDRESS, task, RECEIPT, receipt, InstanceWire.TOKEN,
            InstanceWire.token(claimed), InstanceWire.FIELDS, Map.of(REASON, "external"))));
        Map<String, Long> before = DefinitionFixture.rowCounts();

        for (String duration : List.of("PT0S", "-PT1M", "2h")) {
            Map<String, Object> overMcp = InstanceWire.refusal(InstanceWire.mcp(PREFIX + RESUME,
                Map.of(InstanceWire.ADDRESS, task, RECEIPT, receipt,
                    InstanceWire.TOKEN, InstanceWire.token(held), "duration", duration)));
            assertThat(overMcp.get(InstanceWire.REASON)).as(duration).isEqualTo("ARGUMENT_INVALID");
            assertThat(InstanceWire.data(overMcp).get(OFFENDERS)).isEqualTo(List.of("duration"));
            Response overRest = post(task, RESUME, Map.of(RECEIPT, receipt, "duration", duration),
                InstanceWire.token(held));
            assertThat(overRest.statusCode()).as(duration).isEqualTo(400);
        }
        assertThat(DefinitionFixture.rowCounts()).isEqualTo(before);
        assertThat(InstanceWire.answer(InstanceWire.mcp(PREFIX + RESUME, Map.of(
                InstanceWire.ADDRESS, task, RECEIPT, receipt, InstanceWire.TOKEN,
                InstanceWire.token(held), "duration", "PT2H"))).get(InstanceWire.FIELDS))
            .as("RED STATE, observed: a positive duration of the form is taken").isNotNull();
    }

    // -----------------------------------------------------------------------
    // The withdraw of a task, at its address
    // -----------------------------------------------------------------------

    @Test
    void withdraw_on_the_address_of_a_task_closes_the_task_and_leaves_its_instance_running() {
        String task = sent("withdraw-at-task");
        InstanceWire.as(identity, InstanceWire.CONSOLE);

        Response withdrawn = post(task, WITHDRAW, Map.of(InstanceWire.FIELDS,
            Map.of(REMARK, "given up")), tokenOf(task));

        assertThat(withdrawn.statusCode()).as(withdrawn.asString()).isEqualTo(200);
        assertThat(withdrawn.header("ETag")).as("its token as the entity tag")
            .isEqualTo("\"" + withdrawn.jsonPath().getString(InstanceWire.TOKEN) + "\"");
        assertThat(InstanceWire.rows("SELECT state, resolution FROM dispatch.task WHERE id = ?",
                TaskWire.taskId(task)))
            .containsExactly(Map.of(InstanceWire.STATE, "closed", "resolution", "withdrawn"));
        assertThat(InstanceWire.rows("SELECT state FROM dispatch.instance WHERE id = ?",
                InstanceWire.instanceId(instance)))
            .as("the instance stays running").containsExactly(Map.of(InstanceWire.STATE,
                "running"));
    }

    // -----------------------------------------------------------------------
    // What the log keeps
    // -----------------------------------------------------------------------

    @Test
    void no_log_line_carries_a_receipt_a_remark_a_title_or_a_role() {
        List<String> receipts = new ArrayList<>();
        List<LogRecord> lines = LogLines.of(PlatformLog.class, () -> {
            InstanceWire.as(identity, InstanceWire.CONSOLE, InstanceWire.EXECUTOR);
            Map<String, Object> draft = InstanceWire.answer(InstanceWire.mcp(TaskWire.CREATE,
                TaskWire.create(planted.selector(), instance,
                    Map.of("title", TITLE, "apparatus", ROLE))));
            String task = String.valueOf(InstanceWire.answer(InstanceWire.mcp(TaskWire.SEND,
                TaskWire.on(draft, Map.of()))).get(InstanceWire.ADDRESS));
            Map<String, Object> claimed = InstanceWire.answer(InstanceWire.mcp(PREFIX + "claim",
                Map.of(InstanceWire.ADDRESS, task)));
            receipts.add(String.valueOf(claimed.get(RECEIPT)));
            Map<String, Object> held = InstanceWire.answer(InstanceWire.mcp(PREFIX + HOLD,
                Map.of(InstanceWire.ADDRESS, task, RECEIPT, receipts.get(0), InstanceWire.TOKEN,
                    InstanceWire.token(claimed), InstanceWire.FIELDS,
                    Map.of(REASON, "dependency", REMARK, MARKED))));
            InstanceWire.refusal(InstanceWire.mcp(PREFIX + FAIL, Map.of(InstanceWire.ADDRESS,
                task, RECEIPT, "zz-wrong-receipt-6114", InstanceWire.TOKEN,
                InstanceWire.token(held), InstanceWire.FIELDS, Map.of(REMARK, MARKED))));
            Map<String, Object> resumed = InstanceWire.answer(InstanceWire.mcp(PREFIX + RESUME,
                Map.of(InstanceWire.ADDRESS, task, RECEIPT, receipts.get(0), InstanceWire.TOKEN,
                    InstanceWire.token(held))));
            InstanceWire.answer(InstanceWire.mcp(PREFIX + WITHDRAW, Map.of(InstanceWire.ADDRESS,
                task, InstanceWire.TOKEN, InstanceWire.token(resumed), InstanceWire.FIELDS,
                Map.of(REMARK, MARKED))));
        });

        assertThat(lines).extracting(LogLines::text)
            .as("RED STATE, observed: the capture sees the lines of the writes, one per call, "
                + "so its emptiness below is no capture that saw nothing")
            .filteredOn(line -> line.startsWith("written: "))
            .hasSize(6);
        assertThat(lines).extracting(LogLines::text)
            .as("no line carries a receipt, a remark, a title or a role (DEC-0051)")
            .noneMatch(line -> line.contains(receipts.get(0)) || line.contains("zz-wrong-receipt")
                || line.contains(MARKED) || line.contains(TITLE) || line.contains(ROLE));
        assertThat(given().get("/q/metrics").statusCode())
            .as("the service keeps no metric, so no metric can carry any of them")
            .isEqualTo(404);
    }

    // -----------------------------------------------------------------------

    /** A task created and sent by the console; answers its address. */
    private String sent(String title) {
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        Map<String, Object> draft = InstanceWire.answer(InstanceWire.mcp(TaskWire.CREATE,
            TaskWire.create(planted.selector(), instance, Map.of("title", title))));
        return String.valueOf(InstanceWire.answer(InstanceWire.mcp(TaskWire.SEND,
            TaskWire.on(draft, Map.of()))).get(InstanceWire.ADDRESS));
    }

    /** The task claimed by the executor; answers the claim's answer. */
    private Map<String, Object> claimed(String task) {
        InstanceWire.as(identity, InstanceWire.EXECUTOR);
        return InstanceWire.answer(InstanceWire.mcp(PREFIX + "claim",
            Map.of(InstanceWire.ADDRESS, task)));
    }

    /** The conflict token of a task, the time of its last act, read by SQL. */
    private static String tokenOf(String task) {
        return ((java.sql.Timestamp) InstanceWire.rows("SELECT max(at) AS at FROM dispatch.act "
            + "WHERE task_id = ?", TaskWire.taskId(task)).get(0).get("at")).toInstant().toString();
    }

    /**
     * One call on a task by the caller of the other role, refused, and then by
     * the role named, answered; answers that answer.
     */
    private Map<String, Object> admitted(String task, String call, String role,
                                         Map<String, Object> arguments, @Nullable String token,
                                         boolean rest) {
        InstanceWire.as(identity, InstanceWire.CONSOLE.equals(role) ? InstanceWire.EXECUTOR
            : InstanceWire.CONSOLE);
        Response refused = make(task, call, arguments, token, rest);
        if (rest) {
            assertThat(refused.statusCode()).as("%s over REST by the other role", call)
                .isEqualTo(403);
            assertThat(refused.jsonPath().getString(InstanceWire.REASON))
                .isEqualTo("ROLE_INSUFFICIENT");
            assertThat(refused.jsonPath().getString("data.attempted")).isEqualTo(call);
        } else {
            Map<String, Object> envelope = InstanceWire.refusal(refused);
            assertThat(envelope.get(InstanceWire.REASON)).as("%s over MCP by the other role", call)
                .isEqualTo("ROLE_INSUFFICIENT");
            assertThat(InstanceWire.data(envelope).get(InstanceWire.ATTEMPTED))
                .isEqualTo(PREFIX + call);
        }
        InstanceWire.as(identity, role);
        Response answered = make(task, call, arguments, token, rest);
        if (rest) {
            assertThat(answered.statusCode()).as("%s over REST: %s", call, answered.asString())
                .isEqualTo(200);
            assertThat(answered.header("ETag")).as("its token as the entity tag")
                .contains(answered.jsonPath().getString(InstanceWire.TOKEN));
            return InstanceWire.object(answered, "$");
        }
        return InstanceWire.answer(answered);
    }

    /** A call on MCP refused with a code, naming one offender. */
    private static void refused(String task, String call, Map<String, Object> arguments,
                                String code, String offender) {
        Map<String, Object> withAddress = new LinkedHashMap<>(arguments);
        withAddress.put(InstanceWire.ADDRESS, task);
        Map<String, Object> refusal = InstanceWire.refusal(InstanceWire.mcp(PREFIX + call,
            withAddress));
        assertThat(refusal.get(InstanceWire.REASON)).as(call).isEqualTo(code);
        assertThat(InstanceWire.data(refusal).get(OFFENDERS)).isEqualTo(List.of(offender));
    }

    private static Response make(String task, String call, Map<String, Object> arguments,
                                 @Nullable String token, boolean rest) {
        if (rest) {
            return post(task, call, arguments, token);
        }
        Map<String, Object> withAddress = new LinkedHashMap<>(arguments);
        withAddress.put(InstanceWire.ADDRESS, task);
        if (token != null) {
            withAddress.put(InstanceWire.TOKEN, token);
        }
        return InstanceWire.mcp(PREFIX + call, withAddress);
    }

    /** A POST on the REST path of a task with a colon verb, the token in If-Match. */
    private static Response post(String task, String call, Map<String, Object> body,
                                 @Nullable String token) {
        RequestSpecification request = given().contentType(ContentType.JSON);
        if (!body.isEmpty()) {
            request = request.body(body);
        }
        if (token != null) {
            request = request.header("If-Match", "\"" + token + "\"");
        }
        return request.post(InstanceWire.path(task) + ":" + call);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> fields(Map<String, Object> answer) {
        return (Map<String, Object>) answer.get(InstanceWire.FIELDS);
    }
}
