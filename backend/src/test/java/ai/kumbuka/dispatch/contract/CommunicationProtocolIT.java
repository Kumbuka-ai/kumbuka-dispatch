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
import ai.kumbuka.dispatch.surface.ReadWire;
import ai.kumbuka.dispatch.surface.SurfaceFixture;
import ai.kumbuka.dispatch.surface.TaskWire;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestIdentityAssociation;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import jakarta.annotation.Nullable;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

/**
 * The contract test of the communication protocol: the table of acts in
 * {@code docs/communication-protocol.md} is the expectation, and every row of
 * it is driven against the running service over REST (REA-0010 step 5,
 * TAR-0004 2.5 and 2.8, D27).
 *
 * <h2>Where the expectation comes from</h2>
 *
 * The document, read by {@link ProtocolTable}, and nothing of the service:
 * per act its permission, whether it carries the receipt and the conflict
 * token, its effect on the lease and on the holding, and the refusal a write
 * of the holder meets after a lapse, with a receipt that is not the youngest
 * of its holding, and in a state the act does not take. The meaning of each
 * value is the one the document gives under its table; a value the document
 * does not define fails the row. What the test knows beside the document is
 * how to make each act -- the state it is made in and its arguments -- and
 * which role of the interim source holds which permission ({@link #HOLDERS}).
 * The eleven acts of the holder protocol are written here as well ({@link
 * #ACTS}), so that a row the document drops is found missing and not silently
 * left undriven.
 *
 * <h2>What each row is held to</h2>
 *
 * For every row, each on a task of its own staged on the wire: a caller
 * without the permission is refused, and the act is made with what the row
 * says it carries; an act that carries the receipt is refused without it, one
 * that carries the conflict token is refused without that; the lease and the
 * holding are read by the holder before and after the act; the former
 * holder's write after the lapse of every lease of the task, the holder's
 * write with the receipt a repeated claim replaced, and the holder's write in
 * the wrong state each meet the code the row names, or, under a dash, are
 * made. Beside the table: a repeated claim under one key hands out a new
 * receipt and the earlier one is refused on the next write (TAR-0004 2.8); a
 * receipt held across a lapse and a new claim is refused; and the third lapse
 * parks the task.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class CommunicationProtocolIT {

    /** The acts of the holder protocol and the two that hand a task back, written here. */
    static final List<String> ACTS = List.of("claim", "renew", "release", "defer", "ask", "hold",
        "resume", "deliver", "fail", "answer", "rework");

    /**
     * Which realm role holds a permission of the table and which does not, as
     * the interim source of the service maps them: the console's role holds
     * the decision and the confirmation, the executor's the execution.
     */
    static final Map<String, Roles> HOLDERS = Map.of(
        "task.execute", new Roles(Role.EXECUTOR, Role.CONSOLE),
        "task.decide", new Roles(Role.CONSOLE, Role.EXECUTOR),
        "task.confirm", new Roles(Role.CONSOLE, Role.EXECUTOR));

    private static final String YES = "yes";
    private static final String NO = "no";
    private static final String RECEIPT = "receipt";
    private static final String FIELDS = "fields";
    private static final String STATE = "state";
    private static final String REASON = "reason";
    private static final String HOLDER = "holder";
    private static final String LEASE_END = "lease_expires_at";
    private static final String KEY_HEADER = "Idempotency-Key";
    private static final String RECEIPT_WRONG = "RECEIPT_WRONG";
    private static final String FIELDS_STATE = "fields.state";
    private static final String HANDS_ONE_OUT = "hands one out";

    @Inject TestIdentityAssociation identity;

    private String selector;

    /** The two roles a permission divides: the one that holds it and the one that does not. */
    record Roles(Role holds, Role lacks) {
    }

    /** The realm roles of the interim source the probes call under. */
    enum Role { CONSOLE, EXECUTOR, OTHER_EXECUTOR }

    /**
     * A task staged on the wire: its address, the receipt its holder holds
     * now and the one a repeated claim replaced, both absent where nobody
     * claimed it.
     */
    record Staged(String address, @Nullable String receipt, @Nullable String replaced) {
    }

    @BeforeEach
    void stage() {
        ReadWire.stage();
        selector = ReadWire.plant("protocol");
    }

    // -----------------------------------------------------------------------
    // The table
    // -----------------------------------------------------------------------

    @Test
    void the_table_names_every_act_of_the_holder_protocol_once_and_no_other() {
        assertThat(ProtocolTable.rows()).extracting(ProtocolTable.Row::act)
            .as("the table of acts in docs/communication-protocol.md names the nine acts of the "
                + "holder and the two that hand a task back to it, each once, and no other")
            .containsExactlyInAnyOrderElementsOf(ACTS);
    }

    @TestFactory
    Stream<DynamicTest> every_row_of_the_table_holds_on_the_wire() {
        return ProtocolTable.rows().stream()
            .map(row -> DynamicTest.dynamicTest(row.act(), () -> holds(row)));
    }

    private void holds(ProtocolTable.Row row) {
        if (!ACTS.contains(row.act())) {
            fail("the table names an act the holder protocol does not have: " + row.act());
        }
        Roles roles = HOLDERS.get(row.permission());
        assertThat(roles).as("%s names a permission of the protocol", row.act()).isNotNull();
        permitted(row, roles);
        carries(row, roles);
        leaseAndHolding(row, roles);
        afterTheLapse(row, roles);
        withAReplacedReceipt(row, roles);
        inTheWrongState(row, roles);
    }

    /** A caller without the permission is refused; the act with what it carries is made. */
    private void permitted(ProtocolTable.Row row, Roles roles) {
        Staged task = before(row.act(), false);
        as(roles.lacks());
        Response refused = act(row, task, task.receipt());
        assertThat(refused.statusCode()).as("%s by a caller without %s: %s", row.act(),
            row.permission(), refused.asString()).isEqualTo(403);
        assertThat(refused.jsonPath().getString(REASON)).isEqualTo("ROLE_INSUFFICIENT");
        as(roles.holds());
        made(row.act(), act(row, task, task.receipt()));
    }

    /** The receipt and the token: refused without them where the row says it carries them. */
    private void carries(ProtocolTable.Row row, Roles roles) {
        Staged task = before(row.act(), false);
        as(roles.holds());
        String token = YES.equals(row.token()) ? token(task) : null;
        if (YES.equals(row.receipt())) {
            Response missing = send(row.act(), task, null, token);
            assertThat(missing.statusCode()).as("%s without its receipt: %s", row.act(),
                missing.asString()).isEqualTo(400);
            assertThat(missing.jsonPath().getString(REASON)).isEqualTo("ARGUMENT_MISSING");
            assertThat(missing.jsonPath().getList("data.offenders", String.class))
                .containsExactly(RECEIPT);
        } else if (!NO.equals(row.receipt()) && !HANDS_ONE_OUT.equals(row.receipt())) {
            fail(row.act() + " states a receipt the protocol does not define: " + row.receipt());
        }
        if (YES.equals(row.token())) {
            Response missing = send(row.act(), task, receiptFor(row, task.receipt()), null);
            assertThat(missing.statusCode()).as("%s without its conflict token: %s", row.act(),
                missing.asString()).isEqualTo(428);
            assertThat(missing.jsonPath().getString(REASON)).isEqualTo("CONFLICT_TOKEN_MISSING");
            token = token(task);
        } else if (!NO.equals(row.token())) {
            fail(row.act() + " states a conflict token the protocol does not define: "
                + row.token());
        }
        Response made = made(row.act(), send(row.act(), task, receiptFor(row, task.receipt()),
            token));
        if (HANDS_ONE_OUT.equals(row.receipt())) {
            assertThat(made.jsonPath().getString(RECEIPT))
                .as("%s hands a receipt out", row.act()).matches("[A-Za-z0-9_-]{43}");
        } else {
            assertThat(made.jsonPath().getString(RECEIPT))
                .as("%s hands no receipt out", row.act()).isNull();
        }
    }

    /** The lease and the holding, read by the holder before and after the act. */
    private void leaseAndHolding(ProtocolTable.Row row, Roles roles) {
        Staged task = before(row.act(), false);
        Map<String, Object> before = readByTheHolder(task);
        as(roles.holds());
        made(row.act(), act(row, task, task.receipt()));
        Map<String, Object> after = readByTheHolder(task);
        switch (row.lease()) {
            case "begins" -> {
                assertThat(before).as("%s: no lease runs before it", row.act())
                    .doesNotContainKey(LEASE_END);
                assertThat(after).as("%s begins a lease", row.act()).containsKey(LEASE_END);
            }
            case "extends" -> assertThat(Instant.parse(String.valueOf(after.get(LEASE_END))))
                .as("%s extends the lease", row.act())
                .isAfter(Instant.parse(String.valueOf(before.get(LEASE_END))));
            case "ends" -> assertThat(after).as("%s ends the lease", row.act())
                .doesNotContainKey(LEASE_END);
            default -> fail(row.act() + " states a lease the protocol does not define: "
                + row.lease());
        }
        switch (row.holding()) {
            case "opens", "kept" -> assertThat(after.get(HOLDER))
                .as("%s: the claimant holds the task after it", row.act()).isEqualTo("self");
            case "ends" -> assertThat(after.get(HOLDER))
                .as("%s ends the holding", row.act()).isEqualTo("nobody");
            default -> fail(row.act() + " states a holding the protocol does not define: "
                + row.holding());
        }
    }

    /** The write after the lapse of every lease of the task. */
    private void afterTheLapse(ProtocolTable.Row row, Roles roles) {
        Staged task = before(row.act(), false);
        lapse(task.address());
        as(roles.holds());
        refusedOrMade(row, "after the lapse", act(row, task, task.receipt()), row.lapsed());
    }

    /** The holder's write with the receipt a repeated claim replaced. */
    private void withAReplacedReceipt(ProtocolTable.Row row, Roles roles) {
        Staged task = before(row.act(), true);
        as(roles.holds());
        refusedOrMade(row, "with the receipt a repeated claim replaced",
            act(row, task, task.replaced()), row.foreign());
    }

    /** The holder's write, with its youngest receipt and the token, in the wrong state. */
    private void inTheWrongState(ProtocolTable.Row row, Roles roles) {
        Staged task = in(row.wrongState().state());
        assertThat(readByTheHolder(task).get(STATE))
            .as("%s: the task stands in the wrong state the row names", row.act())
            .isEqualTo(row.wrongState().state());
        as(roles.holds());
        Response refused = act(row, task, task.receipt());
        assertThat(refused.jsonPath().getString(REASON))
            .as("%s in the state %s: %s", row.act(), row.wrongState().state(), refused.asString())
            .isEqualTo(row.wrongState().code());
        assertThat(refused.jsonPath().getString("data.state"))
            .as("the refusal names the state").isEqualTo(row.wrongState().state());
    }

    private void refusedOrMade(ProtocolTable.Row row, String what, Response response,
                               String code) {
        if (ProtocolTable.NONE.equals(code)) {
            made(row.act() + " " + what, response);
            return;
        }
        assertThat(response.jsonPath().getString(REASON))
            .as("%s %s: %s", row.act(), what, response.asString()).isEqualTo(code);
        assertThat(response.statusCode()).isEqualTo(409);
    }

    // -----------------------------------------------------------------------
    // Beside the table
    // -----------------------------------------------------------------------

    @Test
    void a_repeated_claim_under_one_key_hands_out_a_new_receipt_and_the_earlier_is_refused() {
        Staged task = sent();
        String key = "protocol-" + UUID.randomUUID();
        as(Role.EXECUTOR);
        String first = made("claim", claim(task.address(), key)).jsonPath().getString(RECEIPT);
        String second = made("the repeat", claim(task.address(), key)).jsonPath()
            .getString(RECEIPT);
        assertThat(second).as("the repeat hands out a new receipt").isNotEqualTo(first);

        Response earlier = renew(task.address(), first);
        assertThat(earlier.jsonPath().getString(REASON))
            .as("the earlier receipt is refused on the next write").isEqualTo(RECEIPT_WRONG);
        made("renew with the new receipt", renew(task.address(), second));
    }

    @Test
    void a_receipt_held_across_a_lapse_and_a_new_claim_is_refused() {
        Staged mine = claimed(sent());
        lapse(mine.address());
        as(Role.EXECUTOR);
        String again = made("the new claim", claim(mine.address(), null)).jsonPath()
            .getString(RECEIPT);
        assertThat(renew(mine.address(), mine.receipt()).jsonPath().getString(REASON))
            .as("the receipt of the lapsed holding, after a new claim by the same identity")
            .isEqualTo(RECEIPT_WRONG);
        made("renew with the new receipt", renew(mine.address(), again));

        Staged theirs = claimed(sent());
        lapse(theirs.address());
        as(Role.OTHER_EXECUTOR);
        made("another executor's claim", claim(theirs.address(), null));
        as(Role.EXECUTOR);
        assertThat(renew(theirs.address(), theirs.receipt()).jsonPath().getString(REASON))
            .as("the receipt of the lapsed holding, after another identity's claim")
            .isEqualTo("CLAIM_HELD");
    }

    @Test
    void the_third_lapse_parks_the_task_and_only_a_withdraw_leads_out() {
        Staged task = sent();
        for (int lapse = 1; lapse <= 3; lapse++) {
            claimed(task);
            lapse(task.address());
            Map<String, Object> read = readByTheHolder(task);
            assertThat(read).as("after lapse %s", lapse).containsEntry("lapse_count", lapse);
            assertThat(read.get(STATE)).as("after lapse %s", lapse)
                .isEqualTo(lapse < 3 ? "open" : "on_hold");
        }
        assertThat(readByTheHolder(task)).containsEntry("hold_reason", "external")
            .containsEntry("parked", true).containsEntry(HOLDER, "nobody");
        as(Role.EXECUTOR);
        assertThat(claim(task.address(), null).jsonPath().getString(REASON))
            .as("a parked task is not claimed").isEqualTo("TRANSITION_REFUSED");
        as(Role.CONSOLE);
        Response withdrawn = made("withdraw", TaskWire.rest("POST", task.address(), "withdraw",
            Map.of(), token(task)));
        assertThat(withdrawn.jsonPath().getString(FIELDS_STATE)).isEqualTo("closed");
    }

    // -----------------------------------------------------------------------
    // The acts, made on REST
    // -----------------------------------------------------------------------

    /**
     * One act of a row on a staged task, with the receipt given where the row
     * says the act carries one and the current token where it says so.
     */
    private Response act(ProtocolTable.Row row, Staged task, @Nullable String receipt) {
        return send(row.act(), task, receiptFor(row, receipt),
            YES.equals(row.token()) ? token(task) : null);
    }

    /** The receipt an act of a row is made with: the one given where it carries one. */
    private static @Nullable String receiptFor(ProtocolTable.Row row, @Nullable String receipt) {
        return YES.equals(row.receipt()) ? receipt : null;
    }

    /** One act on a staged task, with the receipt and the token given, each where not absent. */
    private Response send(String act, Staged task, @Nullable String receipt,
                          @Nullable String token) {
        Map<String, Object> body = new LinkedHashMap<>();
        if (receipt != null) {
            body.put(RECEIPT, receipt);
        }
        Map<String, Object> fields = fieldsOf(act);
        if (!fields.isEmpty()) {
            body.put(FIELDS, fields);
        }
        if ("renew".equals(act)) {
            body.put("duration", "PT2H");
        }
        return TaskWire.rest("POST", task.address(), act, body, token);
    }

    /** What an act writes under {@code fields}, the least each takes. */
    private static Map<String, Object> fieldsOf(String act) {
        return switch (act) {
            case "defer" -> Map.of("not_before", "2099-01-01T00:00:00Z");
            case "ask" -> Map.of("questions", List.of(Map.of("id", "q1",
                "text", "Which way?", "selection", "one", "required", true,
                "options", List.of(Map.of("id", "left", "label", "Left"),
                    Map.of("id", "right", "label", "Right")), "free_text", "not_allowed")));
            case "hold" -> Map.of(REASON, "dependency");
            case "deliver" -> Map.of("text", "the return of the protocol test");
            case "fail", "rework" -> Map.of("remark", "the remark of the protocol test");
            case "answer" -> Map.of("outcome", "declined");
            default -> Map.of();
        };
    }

    private static Response claim(String address, @Nullable String key) {
        RequestSpecification request = given().contentType(ContentType.JSON);
        if (key != null) {
            request = request.header(KEY_HEADER, key);
        }
        return request.post(InstanceWire.path(address) + ":claim");
    }

    private static Response renew(String address, String receipt) {
        return given().contentType(ContentType.JSON).body(Map.of(RECEIPT, receipt))
            .header("If-Match", "\"" + currentToken(address) + "\"")
            .post(InstanceWire.path(address) + ":renew");
    }

    private static Response made(String what, Response response) {
        assertThat(response.statusCode()).as("%s is made: %s", what, response.asString())
            .isEqualTo(200);
        return response;
    }

    // -----------------------------------------------------------------------
    // The staging
    // -----------------------------------------------------------------------

    /**
     * A task in the state an act is made in, held by the executor where the
     * act is the holder's or follows a claim; with the receipt a repeated
     * claim replaced where asked.
     */
    private Staged before(String act, boolean replace) {
        return switch (act) {
            case "claim" -> sent();
            case "resume" -> stepped(claimed(sent(), replace), "hold");
            case "answer" -> stepped(claimed(sent(), replace), "ask");
            case "rework" -> stepped(claimed(sent(), replace), "deliver");
            default -> claimed(sent(), replace);
        };
    }

    /** A task in a state the table names as wrong, the executor holding it where it can. */
    private Staged in(String state) {
        return switch (state) {
            case "draft" -> drafted();
            case "active" -> claimed(sent());
            case "on_hold" -> stepped(claimed(sent()), "hold");
            case "delivered" -> stepped(claimed(sent()), "deliver");
            default -> throw new IllegalStateException("the table names a wrong state the test "
                + "cannot stage: " + state);
        };
    }

    private Staged drafted() {
        as(Role.CONSOLE);
        Map<String, Object> started = ReadWire.started(selector, Map.of("title", "protocol"));
        return new Staged(String.valueOf(ReadWire.drafted(selector,
            String.valueOf(started.get(InstanceWire.ADDRESS)), Map.of("title", "a task"))
            .get(InstanceWire.ADDRESS)), null, null);
    }

    private Staged sent() {
        as(Role.CONSOLE);
        Map<String, Object> started = ReadWire.started(selector, Map.of("title", "protocol"));
        return new Staged(String.valueOf(ReadWire.sent(selector,
            String.valueOf(started.get(InstanceWire.ADDRESS)), Map.of("title", "a task"))
            .get(InstanceWire.ADDRESS)), null, null);
    }

    private Staged claimed(Staged task) {
        return claimed(task, false);
    }

    /** The task claimed by the executor; claimed twice under one key where asked. */
    private Staged claimed(Staged task, boolean replace) {
        as(Role.EXECUTOR);
        String key = replace ? "protocol-" + UUID.randomUUID() : null;
        String receipt = made("claim", claim(task.address(), key)).jsonPath().getString(RECEIPT);
        if (!replace) {
            return new Staged(task.address(), receipt, null);
        }
        String again = made("the repeated claim", claim(task.address(), key)).jsonPath()
            .getString(RECEIPT);
        return new Staged(task.address(), again, receipt);
    }

    /** The task moved on by its holder with one act. */
    private Staged stepped(Staged task, String act) {
        as(Role.EXECUTOR);
        made(act, send(act, task, task.receipt(), token(task)));
        return task;
    }

    // -----------------------------------------------------------------------
    // The reads and the clock
    // -----------------------------------------------------------------------

    /** The fields of the task as the executor that claims in this test reads them. */
    @SuppressWarnings("unchecked")
    private Map<String, Object> readByTheHolder(Staged task) {
        as(Role.EXECUTOR);
        Response read = ReadWire.rest(task.address(), null, Map.of());
        assertThat(read.statusCode()).as("the read: %s", read.asString()).isEqualTo(200);
        return (Map<String, Object>) (Map<?, ?>) read.jsonPath().getMap(FIELDS);
    }

    /** The conflict token of the task as it stands, read without changing the caller. */
    private String token(Staged task) {
        return currentToken(task.address());
    }

    private static String currentToken(String address) {
        return ReadWire.rest(address, null, Map.of()).jsonPath().getString("conflict_token");
    }

    /** Lets every lease of the task run out, as the clock would: its end a minute ago. */
    private static void lapse(String address) {
        PlatformFixture.run("UPDATE dispatch.lease SET expires_at = now() - interval '1 minute' "
            + "WHERE holding_id IN (SELECT id FROM dispatch.holding WHERE task_id = "
            + TaskWire.taskId(address) + ")");
    }

    private void as(Role role) {
        Consumer<TestIdentityAssociation> switching = switch (role) {
            case CONSOLE -> SurfaceFixture::asConsole;
            case EXECUTOR -> SurfaceFixture::asExecutor;
            case OTHER_EXECUTOR -> SurfaceFixture::asOtherExecutor;
        };
        switching.accept(identity);
    }
}
