/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import ai.kumbuka.dispatch.platform.PlatformFixture;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestIdentityAssociation;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * No answer of the surface carries a uuid (D39): not a lean answer, not the
 * head of a task or of an instance -- which names no {@code identity} any
 * more, since the store holds no uuid of a task or an instance --, not a part
 * of a text, not the documents of free fields, not an entry of the trace, and
 * not a refusal. A caller has no path from a uuid to anything, so the surface
 * hands out none.
 *
 * <p>The shape of a uuid is matched in every body, on both surfaces; the red
 * state is observed on every run against a body that carries one.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class NoUuidAtSurfaceIT {

    private static final Pattern UUID_SHAPE = Pattern.compile(
        "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");
    private static final String PART = "part";

    @Inject TestIdentityAssociation identity;

    @BeforeEach
    void stage() {
        PlatformFixture.grantDirectoryAccess();
        InstanceWire.as(identity, InstanceWire.CONSOLE, InstanceWire.EXECUTOR);
    }

    @Test
    void no_answer_of_a_call_or_a_read_carries_a_uuid_not_even_as_an_identity() {
        String selector = ReadWire.plant("no-uuid");
        List<Response> answers = new ArrayList<>();
        Response started = InstanceWire.mcp("dispatch_start", InstanceWire.startArguments(
            selector, Map.of("title", "an instance", "input", "an input")));
        answers.add(started);
        String instance = String.valueOf(InstanceWire.answer(started).get(InstanceWire.ADDRESS));
        Map<String, Object> draft = ReadWire.drafted(selector, instance,
            Map.of("title", "a task", "text", "a commission", "free_fields", Map.of("k", "v")));
        Response sent = InstanceWire.mcp(TaskWire.SEND, TaskWire.on(draft, Map.of()));
        answers.add(sent);
        String task = String.valueOf(InstanceWire.answer(sent).get(InstanceWire.ADDRESS));
        answers.add(InstanceWire.mcp("dispatch_claim", Map.of(InstanceWire.ADDRESS, task)));

        for (String address : List.of(task, instance)) {
            answers.add(InstanceWire.mcp(ReadWire.READ, Map.of(InstanceWire.ADDRESS, address)));
            answers.add(ReadWire.rest(address, null, Map.of()));
            answers.add(InstanceWire.mcp(ReadWire.READ_FREE_FIELDS,
                Map.of(InstanceWire.ADDRESS, address)));
        }
        answers.add(ReadWire.text(ReadWire.READ_TEXT, task, "dispatch"));
        answers.add(ReadWire.text(ReadWire.READ_OWN_TEXT, task, "input"));
        answers.add(ReadWire.rest(task, "read_text", Map.of(PART, "dispatch")));
        answers.add(InstanceWire.mcp(ReadWire.READ_TRACE, Map.of(InstanceWire.ADDRESS, instance)));
        answers.add(ReadWire.rest(instance, "read_trace", Map.of()));

        for (Response answer : answers) {
            assertThat(answer.statusCode()).as(answer.asString()).isEqualTo(200);
            assertNoUuid(answer.asString());
            assertThat(answer.asString()).as("no head names an identity")
                .doesNotContain("\"identity\"");
        }
        assertThat(ReadWire.fields(ReadWire.head(task))).doesNotContainKey("identity");
    }

    @Test
    void a_refusal_carries_no_uuid() {
        Response refused = given().accept("application/json")
            .get("/api/no-such-scope/sprint/1.0");
        assertThat(refused.statusCode()).isEqualTo(404);
        assertNoUuid(refused.asString());
        Response overMcp = InstanceWire.mcp(ReadWire.READ,
            Map.of(InstanceWire.ADDRESS, "dispatch://no-such-scope/sprint/1.0"));
        assertNoUuid(overMcp.asString());
    }

    @Test
    void the_check_reports_a_body_that_carries_a_uuid() {
        assertThat(UUID_SHAPE.matcher("{\"identity\":\"dispatch://"
                + "0b0e8f84-6d3f-4f33-9a1e-6a1d4c0f2b11\"}").find())
            .as("RED STATE, observed: a body carrying a uuid as an identity is found by the "
                + "check every answer above passes")
            .isTrue();
    }

    private static void assertNoUuid(String body) {
        assertThat(UUID_SHAPE.matcher(body).find())
            .as("no answer carries a uuid. Body was:%n%s", body)
            .isFalse();
    }
}
