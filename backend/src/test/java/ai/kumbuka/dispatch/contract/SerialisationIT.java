/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.contract;

import ai.kumbuka.dispatch.surface.InstanceWire;
import ai.kumbuka.dispatch.surface.Mcp;
import ai.kumbuka.dispatch.surface.ReadWire;
import ai.kumbuka.dispatch.surface.SurfaceFixture;
import ai.kumbuka.dispatch.surface.TaskWire;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestIdentityAssociation;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * How an answer is written (C7.2, C7.3): a member with no value is absent, and
 * an instant is ISO-8601 in UTC, to the microsecond at most.
 *
 * <p>A set of answers is collected over both surfaces -- a started instance, a
 * created draft and its read, the send, a claimed task with its lease, its
 * text, a deferral given to the nanosecond, a page of tasks, the trace of the
 * instance, and refusals -- and every node of every answer is walked: no
 * member is {@code null}, and every member that names an instant has the one
 * form. The members that name an instant are written here from contract copy
 * section 4 and D39: the end of a lease, the instant of a deferral, the time
 * of an act, of a text and of a value, its acceptance, and a lapse.
 *
 * <p>RED STATE, observed 2026-10-16 against this change before its serialiser
 * was applied last: Jackson's own module for {@code java.time} replaced it, and
 * a deferral written to the nanosecond came back to the nanosecond.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class SerialisationIT {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Pattern INSTANT = Pattern.compile(
        "\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d{1,6})?Z");
    private static final List<String> INSTANT_MEMBERS = List.of("lease_expires_at",
        "not_before", "created_at", "at", "written_at", "accepted_at", "lapsed_at");
    private static final String NOT_BEFORE = "not_before";

    @Inject TestIdentityAssociation identity;

    private String selector;

    @BeforeEach
    void stage() {
        selector = ConformanceStage.plant(identity, "serialisation");
    }

    @Test
    void no_member_is_null_and_every_instant_has_the_one_form() throws Exception {
        List<String> answers = new ArrayList<>();
        Response start = InstanceWire.mcp("dispatch_start", InstanceWire.startArguments(selector,
            Map.of(ConformanceStage.TITLE, "written", "values", Map.of("amount", 2))));
        answers.add(start.asString());
        Map<String, Object> instance = Mcp.answer(start);
        String instanceAddress = ConformanceStage.address(instance);

        Response created = InstanceWire.mcp(TaskWire.CREATE, TaskWire.create(selector,
            instanceAddress, Map.of(ConformanceStage.TITLE, "drafted", "activity", "review",
                "text", "the commission")));
        answers.add(created.asString());
        Map<String, Object> draft = Mcp.answer(created);
        String task = ConformanceStage.address(draft);
        answers.add(given().get(ConformanceStage.path(task)).asString());
        answers.add(InstanceWire.mcp(TaskWire.SEND, TaskWire.on(draft, Map.of())).asString());

        SurfaceFixture.asExecutor(identity);
        Response claimed = Mcp.call(ConformanceStage.CLAIM, Map.of(ConformanceStage.ADDRESS, task,
            "duration", "PT2H"));
        answers.add(claimed.asString());
        Map<String, Object> holding = Mcp.answer(claimed);
        answers.add(ReadWire.text(ReadWire.READ_OWN_TEXT, task, "dispatch").asString());
        answers.add(Mcp.call("dispatch_defer", TaskWire.on(holding, Map.of(
            ConformanceStage.RECEIPT, holding.get(ConformanceStage.RECEIPT),
            "fields", Map.of(NOT_BEFORE, "2099-01-01T00:00:00.123456789Z")))).asString());
        answers.add(given().queryParam(ConformanceStage.ADDRESS, task)
            .get(ConformanceStage.collection(selector)).asString());
        answers.add(Mcp.call(ReadWire.READ_TRACE, Map.of(ConformanceStage.ADDRESS,
            instanceAddress)).asString());
        answers.add(Mcp.call(ReadWire.READ, Map.of(ConformanceStage.ADDRESS, instanceAddress))
            .asString());
        answers.add(Mcp.call(ReadWire.READ, Map.of(ConformanceStage.ADDRESS,
            ConformanceStage.nowhere(selector))).asString());
        answers.add(Mcp.call("dispatch_renew", Map.of(ConformanceStage.ADDRESS, task,
            ConformanceStage.RECEIPT, "not-the-receipt")).asString());

        List<String> offences = new ArrayList<>();
        for (String answer : answers) {
            walk(JSON.readTree(answer), "$", offences);
        }
        assertThat(offences).as("members with no value, and instants of another form").isEmpty();
        assertThat(answers).as("the lease, the deferral, an act and a value were written at all")
            .anySatisfy(a -> assertThat(a).contains("lease_expires_at"))
            .anySatisfy(a -> assertThat(a).contains("\"" + NOT_BEFORE + "\":\"2099-01-01T00:00:00"))
            .anySatisfy(a -> assertThat(a).contains("\"at\":"))
            .anySatisfy(a -> assertThat(a).contains("written_at"));
    }

    @Test
    void not_found_carries_no_data_member_at_all() {
        Response answer = given().get(ConformanceStage.path(ConformanceStage.nowhere(selector)));
        assertThat(answer.statusCode()).isEqualTo(404);
        assertThat(answer.jsonPath().getMap("$")).containsOnlyKeys("reason", "message");
        assertThat(answer.asString()).doesNotContain("null");
    }

    private static void walk(JsonNode node, String path, List<String> offences) {
        if (node.isNull()) {
            offences.add(path + " is null");
            return;
        }
        if (node.isObject()) {
            Iterator<Map.Entry<String, JsonNode>> members = node.fields();
            while (members.hasNext()) {
                Map.Entry<String, JsonNode> member = members.next();
                String at = path + "." + member.getKey();
                if (INSTANT_MEMBERS.contains(member.getKey()) && member.getValue().isTextual()
                        && !INSTANT.matcher(member.getValue().asText()).matches()) {
                    offences.add(at + " is " + member.getValue().asText());
                }
                walk(member.getValue(), at, offences);
            }
        } else if (node.isArray()) {
            for (int i = 0; i < node.size(); i++) {
                walk(node.get(i), path + "[" + i + "]", offences);
            }
        }
    }
}
