/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.contract;

import ai.kumbuka.dispatch.platform.PlatformFixture;
import ai.kumbuka.dispatch.surface.InstanceWire;
import ai.kumbuka.dispatch.surface.TaskWire;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestIdentityAssociation;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Commissioning and executing are capacities of an identity, not kinds of
 * caller (TAR-0004 section 3, REQ-0034 as amended 2026-11-17, REA-0010 D13),
 * on both transports of the calls.
 *
 * <p>An identity holding both runs a task from create to accept by itself:
 * its acceptance of its own delivery is admitted as any other with the
 * permission is, without a refusal and without a mark -- no answer carries
 * {@code self_accepted} -- and the trail names it as the actor of the act
 * {@code deliver} and of the act {@code accept}, read by SQL. An identity
 * holding the executing capacity alone never accepts, since it holds no
 * permission to confirm, and is refused alike on MCP and on REST.
 *
 * <p>RED STATE, observed against the kernel of v0.11.0 with this class copied
 * in: every call of the identity holding both was refused with {@code
 * ROLE_INSUFFICIENT}, so the two courses below failed at their first call.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class DualCapacityIT {

    private static final String SELF = "self_accepted";

    @Inject TestIdentityAssociation identity;

    private String selector;
    private String instance;

    @BeforeEach
    void stage() {
        PlatformFixture.grantDirectoryAccess();
        InstanceWire.as(identity, InstanceWire.CONSOLE, InstanceWire.EXECUTOR);
        selector = TaskWire.plant("dual-capacity", "review").selector();
        instance = TaskWire.started(selector);
    }

    @Test
    void one_identity_holding_both_runs_the_course_over_mcp_to_accept_unmarked() {
        String task = sent("alone, over mcp");
        Map<String, Object> claimed = InstanceWire.answer(InstanceWire.mcp("dispatch_claim",
            Map.of(InstanceWire.ADDRESS, task)));
        assertThat(steps(claimed)).as("after the claim it is the holder, and may deliver")
            .contains("dispatch_deliver");
        Map<String, Object> delivered = InstanceWire.answer(InstanceWire.mcp("dispatch_deliver",
            Map.of(InstanceWire.ADDRESS, task, "receipt", claimed.get("receipt"),
                InstanceWire.TOKEN, claimed.get(InstanceWire.TOKEN),
                InstanceWire.FIELDS, Map.of("text", "the answer"))));
        assertThat(steps(delivered)).as("on its own delivered answer, accept is open to it")
            .contains("dispatch_accept");

        Map<String, Object> accepted = InstanceWire.answer(InstanceWire.mcp("dispatch_accept",
            Map.of(InstanceWire.ADDRESS, task, InstanceWire.TOKEN,
                delivered.get(InstanceWire.TOKEN))));

        assertThat(fields(accepted)).containsEntry("resolution", "accepted")
            .as("no answer marks the acceptance (D13)").doesNotContainKey(SELF);
        assertThat(accepted.toString()).doesNotContain(SELF);
        assertActors(task);
    }

    @Test
    void one_identity_holding_both_runs_the_course_over_rest_to_accept_unmarked() {
        String task = sent("alone, over rest");
        Response claimed = given().contentType(ContentType.JSON)
            .body(Map.of("duration", "PT1H")).post(InstanceWire.path(task) + ":claim");
        assertThat(claimed.statusCode()).as(claimed.asString()).isEqualTo(200);
        Response delivered = given().contentType(ContentType.JSON)
            .header("If-Match", claimed.header("ETag"))
            .body(Map.of("receipt", claimed.jsonPath().getString("receipt"),
                InstanceWire.FIELDS, Map.of("text", "the answer")))
            .post(InstanceWire.path(task) + ":deliver");
        assertThat(delivered.statusCode()).as(delivered.asString()).isEqualTo(200);

        Response accepted = given().header("If-Match", delivered.header("ETag"))
            .post(InstanceWire.path(task) + ":accept");

        assertThat(accepted.statusCode()).as(accepted.asString()).isEqualTo(200);
        assertThat(accepted.jsonPath().getString("fields.resolution")).isEqualTo("accepted");
        assertThat(accepted.asString()).as("no answer marks the acceptance (D13)")
            .doesNotContain(SELF);
        assertActors(task);
    }

    @Test
    void an_identity_holding_the_executing_capacity_alone_never_accepts() {
        String task = sent("delivered by the executor");
        InstanceWire.as(identity, InstanceWire.EXECUTOR);
        Map<String, Object> claimed = InstanceWire.answer(InstanceWire.mcp("dispatch_claim",
            Map.of(InstanceWire.ADDRESS, task)));
        Map<String, Object> delivered = InstanceWire.answer(InstanceWire.mcp("dispatch_deliver",
            Map.of(InstanceWire.ADDRESS, task, "receipt", claimed.get("receipt"),
                InstanceWire.TOKEN, claimed.get(InstanceWire.TOKEN),
                InstanceWire.FIELDS, Map.of("text", "an answer"))));
        assertThat(steps(delivered)).as("accept is not listed").doesNotContain("dispatch_accept");

        Map<String, Object> overMcp = InstanceWire.refusal(InstanceWire.mcp("dispatch_accept",
            Map.of(InstanceWire.ADDRESS, task, InstanceWire.TOKEN,
                delivered.get(InstanceWire.TOKEN))));
        Response overRest = given().header("If-Match", "\"" + delivered.get(InstanceWire.TOKEN)
            + "\"").post(InstanceWire.path(task) + ":accept");

        assertThat(overMcp.get(InstanceWire.REASON)).isEqualTo("ROLE_INSUFFICIENT");
        assertThat(overRest.statusCode()).as(overRest.asString()).isEqualTo(403);
        assertThat(overRest.jsonPath().getString(InstanceWire.REASON))
            .isEqualTo("ROLE_INSUFFICIENT");
        assertThat(InstanceWire.rows("SELECT state FROM dispatch.task WHERE id = ?",
                TaskWire.taskId(task)))
            .as("and nothing was accepted").containsExactly(Map.of("state", "delivered"));
    }

    // -----------------------------------------------------------------------

    /** A task created and sent by the identity of the stage; answers its address. */
    private String sent(String title) {
        Map<String, Object> draft = InstanceWire.answer(InstanceWire.mcp(TaskWire.CREATE,
            TaskWire.create(selector, instance, Map.of("title", title))));
        return String.valueOf(InstanceWire.answer(InstanceWire.mcp(TaskWire.SEND,
            TaskWire.on(draft, Map.of()))).get(InstanceWire.ADDRESS));
    }

    /** The acts deliver and accept of the task both name the one identity as their actor. */
    private static void assertActors(String task) {
        assertThat(InstanceWire.rows("SELECT kind, actor_subject, permission FROM dispatch.act "
                + "WHERE task_id = ? AND kind IN ('deliver', 'accept') ORDER BY sequence",
                TaskWire.taskId(task)))
            .as("the trail names who delivered and who accepted (D13)")
            .containsExactly(
                Map.of("kind", "deliver", "actor_subject", InstanceWire.SUBJECT,
                    "permission", "dispatch.task.execute"),
                Map.of("kind", "accept", "actor_subject", InstanceWire.SUBJECT,
                    "permission", "dispatch.task.confirm"));
    }

    @SuppressWarnings("unchecked")
    private static List<String> steps(Map<String, Object> answer) {
        return ((List<Map<String, Object>>) answer.get(InstanceWire.NEXT)).stream()
            .map(step -> String.valueOf(step.get("call"))).toList();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> fields(Map<String, Object> answer) {
        return (Map<String, Object>) answer.get(InstanceWire.FIELDS);
    }
}
