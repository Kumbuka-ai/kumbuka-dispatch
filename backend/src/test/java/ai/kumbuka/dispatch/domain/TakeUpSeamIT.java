/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.contract.Contract;
import ai.kumbuka.dispatch.platform.PlatformFixture;
import ai.kumbuka.dispatch.surface.InstanceWire;
import ai.kumbuka.dispatch.surface.Mcp;
import ai.kumbuka.dispatch.surface.ProbeCatalogue;
import ai.kumbuka.dispatch.surface.ReadWire;
import ai.kumbuka.dispatch.surface.SurfaceFixture;
import ai.kumbuka.dispatch.surface.TaskWire;
import ai.kumbuka.dispatch.surface.VerbSurface;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import ai.kumbuka.dispatch.tenancy.TenantContext;
import io.quarkus.arc.Arc;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.test.security.TestIdentityAssociation;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The build test of the part that admits a take-up (REA-0029 D12 (2), step
 * S5a; REA-0026 D26): the part replaced by {@link ReplacedTakeUpAdmission},
 * armed per subject, and {@code claim} made on REST, on the assistant surface
 * and, for the overlap, through the one entry of both surfaces.
 *
 * <ul>
 *   <li><b>R4</b> A refused take-up answers {@code ROLE_INSUFFICIENT} with
 *       the service's message, a hidden one {@code NOT_FOUND} as an absent
 *       task; neither leaves a holder, changes the state or the conflict
 *       token, and each writes exactly one act {@code take_up_refused} with
 *       the caller and the reason, which no answer and no log line
 *       carries.</li>
 *   <li><b>R5</b> A refused claim beside an admitted one on the same
 *       instance, the admitted one holding the locks: no deadlock, and the
 *       acts of the instance numbered without a gap and without a number
 *       twice.</li>
 *   <li><b>P4</b> The act that records a hidden or a refused take-up cannot
 *       be written: the claim is an unexpected failure on both surfaces and
 *       leaves the task as it was.</li>
 * </ul>
 *
 * <p>Runs against a real PostgreSQL under the runtime role; every expectation
 * is written here.
 */
@QuarkusTest
@TestProfile(TaskSeamProfile.class)
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class TakeUpSeamIT {

    private static final String REFUSED_REASON = "zz-refused-reason-5521: not for this caller";
    private static final String HIDDEN_REASON = "zz-hidden-reason-5522: not for this caller";
    private static final String TITLE = "title";
    private static final String KIND = "take_up_refused";

    @Inject TestIdentityAssociation identity;
    @Inject ReplacedTaskVisibility visibility;
    @Inject ReplacedTakeUpAdmission part;
    @Inject VerbSurface verbs;
    @Inject HoldingService holdings;
    @Inject TenantContext tenantContext;
    @Inject EntityManager em;

    private String selector;
    private String instance;

    @BeforeEach
    void stage() {
        PlatformFixture.grantDirectoryAccess();
        ReadWire.stage();
        visibility.reset();
        part.reset();
        SurfaceFixture.asConsole(identity);
        selector = TaskWire.plant("seam-take-up", "review").selector();
        instance = TaskWire.started(selector);
    }

    // -----------------------------------------------------------------------
    // R4
    // -----------------------------------------------------------------------

    @Test
    void a_refused_take_up_answers_role_insufficient_writes_one_act_and_changes_nothing() {
        String task = sent("refused");
        Map<String, Object> head = ReadWire.head(task);
        part.arm(SurfaceFixture.EXECUTOR, TakeUpDecision.refused(REFUSED_REASON));
        SurfaceFixture.asExecutor(identity);

        List<String> logged = new ArrayList<>();
        Response overRest = logged(logged, () -> TaskWire.rest("POST", task, "claim", Map.of(),
            null));
        Response overMcp = logged(logged, () -> Mcp.call("dispatch_claim",
            Map.of(InstanceWire.ADDRESS, task)));

        assertThat(overRest.statusCode()).as(overRest.asString()).isEqualTo(403);
        ProbeCatalogue.Seen rest = ProbeCatalogue.seenOnRest("claim", overRest);
        ProbeCatalogue.Seen mcp = ProbeCatalogue.seenOnMcp("dispatch_claim", overMcp);
        assertThat(List.of(rest.reason(), mcp.reason()))
            .as("RED STATE, expected before the seam: the claim is taken. Refused as a call "
                + "this caller may not make, on both surfaces")
            .containsExactly("ROLE_INSUFFICIENT", "ROLE_INSUFFICIENT");
        String pattern = Contract.messages().get("roleTakeUp")[1];
        assertThat(List.of(rest.message(), mcp.message()))
            .as("the service's own message, which names no rule")
            .containsExactly(pattern.replace("{call}", "claim"),
                pattern.replace("{call}", "dispatch_claim"));
        assertThat(List.of(rest.data(), mcp.data())).as("data names the call alone")
            .containsExactly(Map.of("attempted", "claim"),
                Map.of("attempted", "dispatch_claim"));
        assertUnchanged(task, head);
        assertThat(List.of(overRest.asString(), overMcp.asString()))
            .as("no answer carries the reason").noneMatch(body -> body.contains("zz-refused"));
        assertThat(logged).as("no log line carries the reason")
            .noneMatch(line -> line.contains("zz-refused"));
        assertThat(refusals(task)).as("one act take_up_refused for each of the two claims, "
                + "with the caller, the reason and the state the task stands in")
            .containsExactly(List.of(SurfaceFixture.EXECUTOR, REFUSED_REASON, "open"),
                List.of(SurfaceFixture.EXECUTOR, REFUSED_REASON, "open"));
        assertThat(part.calls()).as("the part was asked once for each claim, with the caller "
                + "and the task")
            .extracting(call -> List.of(call.caller().subject(), call.task().address()
                .complete()))
            .containsExactly(List.of(SurfaceFixture.EXECUTOR, task),
                List.of(SurfaceFixture.EXECUTOR, task));

        SurfaceFixture.asConsole(identity);
        assertThat(traced()).as("the trace answers the acts to its readers as every other")
            .contains(KIND);

        part.reset();
        SurfaceFixture.asExecutor(identity);
        assertThat(InstanceWire.answer(Mcp.call("dispatch_claim",
                Map.of(InstanceWire.ADDRESS, task))).get("receipt"))
            .as("RED STATE, observed: the same claim, admitted, takes the task up")
            .isNotNull();
    }

    @Test
    void a_hidden_take_up_answers_as_an_absent_task_and_writes_one_act() {
        String task = sent("hidden");
        Map<String, Object> head = ReadWire.head(task);
        part.arm(SurfaceFixture.EXECUTOR, TakeUpDecision.hidden(HIDDEN_REASON));
        SurfaceFixture.asExecutor(identity);
        String absent = instance + ".99";

        List<String> logged = new ArrayList<>();
        Response hiddenRest = logged(logged, () -> TaskWire.rest("POST", task, "claim",
            Map.of(), null));
        Response hiddenMcp = logged(logged, () -> Mcp.call("dispatch_claim",
            Map.of(InstanceWire.ADDRESS, task)));
        Response absentRest = TaskWire.rest("POST", absent, "claim", Map.of(), null);
        Response absentMcp = Mcp.call("dispatch_claim", Map.of(InstanceWire.ADDRESS, absent));

        List<String> offences = new ArrayList<>();
        TaskVisibilitySeamIT.compare(offences, "claim on REST",
            ProbeCatalogue.seenOnRest("claim", hiddenRest),
            ProbeCatalogue.seenOnRest("claim", absentRest));
        TaskVisibilitySeamIT.compare(offences, "claim on MCP",
            ProbeCatalogue.seenOnMcp("dispatch_claim", hiddenMcp),
            ProbeCatalogue.seenOnMcp("dispatch_claim", absentMcp));
        assertThat(offences).as("RED STATE, expected before the seam: the claim is taken. "
            + "Answered as a task the scope does not hold").isEmpty();
        assertUnchanged(task, head);
        assertThat(List.of(hiddenRest.asString(), hiddenMcp.asString()))
            .as("no answer carries the reason").noneMatch(body -> body.contains("zz-hidden"));
        assertThat(logged).as("no log line carries the reason")
            .noneMatch(line -> line.contains("zz-hidden"));
        assertThat(refusals(task)).as("one act take_up_refused for each of the two claims")
            .containsExactly(List.of(SurfaceFixture.EXECUTOR, HIDDEN_REASON, "open"),
                List.of(SurfaceFixture.EXECUTOR, HIDDEN_REASON, "open"));
    }

    /**
     * A repeat under the key of a claim that succeeded is a repeat: the part
     * is asked once, by the first claim, and not again by the repeat, which
     * answers the task the caller holds; the visibility is asked by both.
     */
    @Test
    void a_repeat_of_a_successful_claim_is_answered_without_asking_the_part_again() {
        String task = sent("repeated");
        SurfaceFixture.asExecutor(identity);
        Map<String, Object> keyed = Map.of(InstanceWire.ADDRESS, task,
            "idempotency_key", "repeat-" + InstanceWire.suffix());
        InstanceWire.answer(Mcp.call("dispatch_claim", keyed));
        part.arm(SurfaceFixture.EXECUTOR, TakeUpDecision.refused(REFUSED_REASON));
        visibility.reset();

        Map<String, Object> repeated = InstanceWire.answer(Mcp.call("dispatch_claim", keyed));

        assertThat(repeated.get("receipt")).as("the repeat answers the task with a receipt")
            .isNotNull();
        assertThat(part.calls()).as("RED STATE, expected before the seam: nobody asks. The "
            + "first claim asked once, the repeat did not").hasSize(1);
        assertThat(visibility.calls()).as("the visibility holds for the repeat as well")
            .anySatisfy(call -> assertThat(call.asked()).contains(task));
        assertThat(refusals(task)).as("and nothing was refused").isEmpty();
    }

    // -----------------------------------------------------------------------
    // P4: the record fails
    // -----------------------------------------------------------------------

    /**
     * Where writing the act {@code take_up_refused} fails in the store -- a
     * trigger the test lays on {@code dispatch.act} as the administrator, for
     * that kind and that task alone -- a hidden and a refused take-up are each
     * answered {@code UNEXPECTED_FAILURE} on both surfaces, never as a quiet
     * refusal: no act, no holder, the state and the token as they were, and
     * the reason in no answer and no log line.
     */
    @Test
    void a_take_up_whose_record_fails_is_an_unexpected_failure_and_writes_nothing() {
        for (TakeUpDecision decision : List.of(TakeUpDecision.hidden(HIDDEN_REASON),
                TakeUpDecision.refused(REFUSED_REASON))) {
            String task = sent("unrecorded " + decision.outcome());
            Map<String, Object> head = ReadWire.head(task);
            String trigger = "zz_unrecorded_" + InstanceWire.suffix().replace('-', '_');
            PlatformFixture.run("CREATE FUNCTION dispatch." + trigger + "() RETURNS trigger "
                    + "LANGUAGE plpgsql AS $$ BEGIN IF NEW.kind = '" + KIND + "' AND NEW.task_id = "
                    + TaskWire.taskId(task) + " THEN RAISE EXCEPTION 'the probe refuses the "
                    + "record'; END IF; RETURN NEW; END $$",
                "CREATE TRIGGER " + trigger + " BEFORE INSERT ON dispatch.act FOR EACH ROW "
                    + "EXECUTE FUNCTION dispatch." + trigger + "()");
            try {
                part.arm(SurfaceFixture.EXECUTOR, decision);
                SurfaceFixture.asExecutor(identity);
                List<String> logged = new ArrayList<>();
                Response overRest = logged(logged, () -> TaskWire.rest("POST", task, "claim",
                    Map.of(), null));
                Response overMcp = logged(logged, () -> Mcp.call("dispatch_claim",
                    Map.of(InstanceWire.ADDRESS, task)));

                assertThat(List.of(ProbeCatalogue.seenOnRest("claim", overRest).reason(),
                        ProbeCatalogue.seenOnMcp("dispatch_claim", overMcp).reason()))
                    .as("%s, its record failing: an unexpected failure on both surfaces",
                        decision.outcome())
                    .containsExactly("UNEXPECTED_FAILURE", "UNEXPECTED_FAILURE");
                assertThat(overRest.statusCode()).as(overRest.asString()).isEqualTo(500);
                assertUnchanged(task, head);
                assertThat(refusals(task)).as("no act take_up_refused").isEmpty();
                assertThat(List.of(overRest.asString(), overMcp.asString()))
                    .as("no answer carries the reason or the task")
                    .noneMatch(body -> body.contains("zz-") || body.contains(task));
                assertThat(logged).as("no log line carries the reason")
                    .noneMatch(line -> line.contains("zz-"));
            } finally {
                PlatformFixture.run("DROP TRIGGER " + trigger + " ON dispatch.act",
                    "DROP FUNCTION dispatch." + trigger + "()");
                part.reset();
            }
        }
    }

    // -----------------------------------------------------------------------
    // R5
    // -----------------------------------------------------------------------

    @Test
    void a_refused_claim_beside_an_admitted_one_neither_deadlocks_nor_breaks_the_sequence()
            throws Exception {
        part.arm(SurfaceFixture.OTHER_EXECUTOR, TakeUpDecision.refused(REFUSED_REASON));
        Actor admitted = new Actor(SurfaceFixture.EXECUTOR, DispatchPermission.TASK_EXECUTE);
        Actor refused = new Actor(SurfaceFixture.OTHER_EXECUTOR, DispatchPermission.TASK_EXECUTE);

        String first = sent("first");
        String second = sent("second");
        Overlap overlap = new Overlap.Stage(em, tenantContext, InstanceWire.TENANT).run(
            () -> holdings.claim(admitted, address(first), InstanceWire.SCOPE,
                new HoldingService.Claim(null, IdempotencyKey.NONE),
                provenance(admitted)),
            () -> verbs.claim(refused, address(second),
                new HoldingService.Claim(null, IdempotencyKey.NONE)));
        assertThat(overlap.waited()).as("the refused claim waited on the admitted one's locks")
            .isTrue();
        assertThat(overlap.second()).as("and was refused once they were released")
            .isInstanceOfSatisfying(DispatchException.class, raised ->
                assertThat(raised.reason().name()).isEqualTo("TAKE_UP_REFUSED"));

        ExecutorService threads = Executors.newFixedThreadPool(2);
        try {
            for (int round = 0; round < 8; round++) {
                String one = sent("taken " + round);
                String other = sent("refused " + round);
                CountDownLatch start = new CountDownLatch(1);
                Future<Object> taken = threads.submit(onItsOwn(start, () -> verbs.claim(admitted,
                    address(one), new HoldingService.Claim(null, IdempotencyKey.NONE))));
                Future<Object> turnedDown = threads.submit(onItsOwn(start, () -> verbs.claim(
                    refused, address(other), new HoldingService.Claim(null,
                        IdempotencyKey.NONE))));
                start.countDown();
                assertThat(taken.get(30, TimeUnit.SECONDS)).as("round %s: taken", round)
                    .isInstanceOf(TaskView.class);
                assertThat(turnedDown.get(30, TimeUnit.SECONDS)).as("round %s: refused", round)
                    .isInstanceOf(DispatchException.class);
            }
        } finally {
            threads.shutdownNow();
        }

        List<Map<String, Object>> sequences = InstanceWire.rows("SELECT sequence FROM "
            + "dispatch.act WHERE instance_id = ? ORDER BY sequence",
            InstanceWire.instanceId(instance));
        List<Integer> numbers = sequences.stream()
            .map(row -> ((Number) row.get("sequence")).intValue()).toList();
        List<Integer> expected = new ArrayList<>();
        for (int i = 1; i <= numbers.size(); i++) {
            expected.add(i);
        }
        assertThat(numbers).as("the acts of the instance numbered 1 to n, without a gap and "
            + "without a number twice").isEqualTo(expected);
        assertThat(InstanceWire.single("SELECT count(*) FROM dispatch.act WHERE instance_id = ? "
                + "AND kind = 'take_up_refused'", InstanceWire.instanceId(instance)))
            .as("one act take_up_refused for each refused claim").isEqualTo(9L);
    }

    // -----------------------------------------------------------------------

    private String sent(String title) {
        SurfaceFixture.asConsole(identity);
        return String.valueOf(ReadWire.sent(selector, instance, Map.of(TITLE, title))
            .get(InstanceWire.ADDRESS));
    }

    private static TaskAddress address(String complete) {
        long number = InstanceWire.number(complete.substring(0, complete.lastIndexOf('.')));
        String rest = complete.substring("dispatch://".length());
        String selectorOf = rest.split("/")[1];
        return new TaskAddress(new InstanceAddress(InstanceWire.SLUG, selectorOf, number),
            Integer.parseInt(complete.substring(complete.lastIndexOf('.') + 1)));
    }

    private static Provenance provenance(Actor actor) {
        return new Provenance(actor.subject(), null, DispatchPermission.TASK_EXECUTE,
            Provenance.Path.INTERFACE, null);
    }

    private Callable<Object> onItsOwn(CountDownLatch start, Callable<?> call) {
        return () -> {
            var request = Arc.container().requestContext();
            request.activate();
            try (AutoCloseable ignored = tenantContext.bind(InstanceWire.TENANT)) {
                start.await();
                return call.call();
            } catch (RuntimeException raised) {
                return raised;
            } finally {
                request.terminate();
            }
        };
    }

    /** The state, the holder and the token of the task stand as the head given shows them. */
    private void assertUnchanged(String task, Map<String, Object> head) {
        SurfaceFixture.asConsole(identity);
        Map<String, Object> now = ReadWire.head(task);
        assertThat(List.of(ReadWire.fields(now).get(InstanceWire.STATE),
                now.get(InstanceWire.TOKEN)))
            .as("the task stands open under the token it had")
            .containsExactly("open", head.get(InstanceWire.TOKEN));
        assertThat(InstanceWire.single("SELECT count(*) FROM dispatch.holding WHERE task_id = ?",
            TaskWire.taskId(task))).as("no holding").isZero();
        SurfaceFixture.asExecutor(identity);
    }

    /** Each act take_up_refused on the task: its actor, its reason and its state, by SQL. */
    private static List<List<Object>> refusals(String task) {
        return InstanceWire.rows("SELECT actor_subject, refusal_reason, to_state "
                + "FROM dispatch.act WHERE task_id = ? AND kind = 'take_up_refused' "
                + "ORDER BY sequence", TaskWire.taskId(task)).stream()
            .map(row -> List.of(row.get("actor_subject"), row.get("refusal_reason"),
                row.get("to_state")))
            .toList();
    }

    /** The kinds of the acts the trace of the instance answers, one page of all of them. */
    @SuppressWarnings("unchecked")
    private List<String> traced() {
        List<Map<String, Object>> objects = (List<Map<String, Object>>) InstanceWire.answer(
            InstanceWire.mcp(ReadWire.READ_TRACE, Map.of(InstanceWire.ADDRESS, instance,
                "page_size", 200))).get("objects");
        return objects.stream().map(act -> String.valueOf(act.get("kind"))).toList();
    }

    /** Runs the call and collects the text of every log line written meanwhile. */
    private static <T> T logged(List<String> lines, java.util.function.Supplier<T> call) {
        Handler capture = new Handler() {
            @Override
            public void publish(LogRecord logged) {
                lines.add(ai.kumbuka.dispatch.fixture.LogLines.text(logged));
            }

            @Override
            public void flush() {
                // nothing buffered
            }

            @Override
            public void close() {
                // nothing held
            }
        };
        Logger root = Logger.getLogger("");
        root.addHandler(capture);
        try {
            return call.get();
        } finally {
            root.removeHandler(capture);
        }
    }
}
