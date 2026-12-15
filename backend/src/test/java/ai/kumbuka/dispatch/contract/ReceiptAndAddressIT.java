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
import ai.kumbuka.dispatch.surface.SurfaceFixture;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestIdentityAssociation;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * What this service's answers carry beyond the shape every service shares
 * (C6.1, C6.3, C6.4).
 *
 * <p>The shared shape -- {@code address}, {@code fields},
 * {@code conflict_token}, {@code next} of {@code {call, does}}, a page as
 * {@code {objects, next_cursor}}, one complete address on both surfaces that
 * {@code read} takes, {@code attempted} in the caller's names -- is the
 * conformance kit's {@code AnswerShapeConformanceProbe}, over the calls of the
 * probe fixture. What stays here is this service's own:
 *
 * <ul>
 *   <li>A claim adds {@code receipt}, and an answer with nothing open to its
 *       caller says what it waits for (D39).</li>
 *   <li>Every address an answer carries is complete and taken by {@code read}
 *       unchanged, including the tasks a closing of an instance names under
 *       {@code data.children} and the task a stale conflict token names under
 *       {@code data.address}.</li>
 * </ul>
 *
 * <p>RED STATE, observed 2026-10-16 against the tree of the guards' commit, with
 * this class copied in: the refusal of a stale conflict token carried no
 * address, so the addresses an answer carries were one short.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class ReceiptAndAddressIT {

    private static final List<String> OBJECT = List.of(ConformanceStage.ADDRESS, "fields",
        "conflict_token", "next");
    private static final String NEXT = "next";
    private static final String WAITING_FOR = "waiting_for";
    private static final String DATA = "data";
    private static final String PREFIX = "dispatch_";

    @Inject TestIdentityAssociation identity;

    private String selector;
    private Map<String, Object> instance;

    @BeforeEach
    void stage() {
        selector = ConformanceStage.plant(identity, "answer-shape");
        instance = ConformanceStage.started(selector);
    }

    @Test
    void a_claim_adds_its_receipt_and_an_answer_with_nothing_open_says_what_it_waits_for() {
        String task = ConformanceStage.address(ConformanceStage.sent(selector, instance,
            "claimed"));
        SurfaceFixture.asExecutor(identity);
        Map<String, Object> claimed = ConformanceStage.claimed(task);
        assertObject(claimed);
        assertThat(String.valueOf(claimed.get(ConformanceStage.RECEIPT)))
            .as("a claim adds its receipt (C6.3)").isNotBlank();

        Map<String, Object> running = Mcp.answer(Mcp.call(ConformanceStage.READ,
            Map.of(ConformanceStage.ADDRESS, ConformanceStage.address(instance))));
        assertThat((List<?>) running.get(NEXT))
            .as("nothing on a running instance is open to an executor").isEmpty();
        assertThat(running).as("so the answer says what it waits for (C6.1)")
            .containsKey(WAITING_FOR).doesNotContainKey(ConformanceStage.RECEIPT);
        assertObject(running);
    }

    @Test
    void every_address_an_answer_carries_is_taken_by_read_unchanged() {
        Map<String, Object> sent = ConformanceStage.sent(selector, instance, "a task");
        String task = ConformanceStage.address(sent);
        Map<String, Object> unfinished = Mcp.refusal(Mcp.call("dispatch_conclude", Map.of(
            ConformanceStage.ADDRESS, ConformanceStage.address(instance), "conflict_token",
            InstanceWire.token(instance), "fields", Map.of("text", "concluded"))));
        assertThat(unfinished.get("reason")).isEqualTo("CHILDREN_UNFINISHED");

        SurfaceFixture.asExecutor(identity);
        ConformanceStage.claimed(task);
        SurfaceFixture.asConsole(identity);
        Map<String, Object> stale = Mcp.refusal(Mcp.call("dispatch_withdraw", Map.of(
            ConformanceStage.ADDRESS, task, "conflict_token", InstanceWire.token(sent))));
        assertThat(stale.get("reason")).isEqualTo("CONFLICT_TOKEN_STALE");

        List<String> addresses = new ArrayList<>();
        addresses.add(ConformanceStage.address(instance));
        addresses.add(task);
        addresses.addAll(addressesIn(unfinished));
        addresses.addAll(addressesIn(stale));
        assertThat(addresses).as("the instance, its task, the task the closing names, and the "
                + "task of the stale token")
            .hasSize(4);
        for (String address : addresses) {
            assertThat(address).as("complete (C6.4)").startsWith("dispatch://" + ConformanceStage.SCOPE
                + "/" + selector + "/");
            assertThat(Mcp.call(ConformanceStage.READ, Map.of(ConformanceStage.ADDRESS, address))
                .jsonPath().getBoolean("result.isError"))
                .as("read takes %s unchanged", address).isFalse();
        }
        SurfaceFixture.asOtherExecutor(identity);
        Response overRest = given().contentType(ContentType.JSON).body(Map.of("receipt", "x"))
            .post(ConformanceStage.path(task) + ":release");
        assertThat(overRest.jsonPath().getString(DATA + ".attempted"))
            .as("a refusal on REST names the call as REST names it").isEqualTo("release");
    }

    /** The members of an answer about one object (C6.1). */
    @SuppressWarnings("unchecked")
    static void assertObject(Map<String, Object> answer) {
        assertThat(answer).as("C6.1").containsKeys(OBJECT.toArray(String[]::new));
        assertThat(answer.get("fields")).isInstanceOf(Map.class);
        for (Map<String, Object> step : (List<Map<String, Object>>) answer.get(NEXT)) {
            assertThat(step).as("a step of next is {call, does}").containsOnlyKeys("call", "does");
        }
        Object state = ((Map<String, Object>) answer.get("fields")).get("state");
        if (((List<?>) answer.get(NEXT)).isEmpty() && !"closed".equals(state)) {
            assertThat(answer).as("where next is empty and the object is unfinished, "
                    + "waiting_for says why")
                .containsKey(WAITING_FOR);
        }
    }

    @SuppressWarnings("unchecked")
    private static List<String> addressesIn(Map<String, Object> refusal) {
        Map<String, Object> data = (Map<String, Object>) refusal.get(DATA);
        List<String> found = new ArrayList<>();
        if (data.get(ConformanceStage.ADDRESS) != null) {
            found.add(String.valueOf(data.get(ConformanceStage.ADDRESS)));
        }
        if (data.get("children") instanceof List<?> children) {
            for (Object child : children) {
                found.add(String.valueOf(child));
            }
        }
        return found;
    }
}
