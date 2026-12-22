/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.platform.PlatformFixture;
import ai.kumbuka.dispatch.surface.InstanceWire;
import ai.kumbuka.dispatch.surface.Mcp;
import ai.kumbuka.dispatch.surface.ProbeCatalogue;
import ai.kumbuka.dispatch.surface.ProcessVerb;
import ai.kumbuka.dispatch.surface.ReadWire;
import ai.kumbuka.dispatch.surface.Surface;
import ai.kumbuka.dispatch.surface.TaskWire;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.arc.ClientProxy;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.test.security.TestIdentityAssociation;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The build test of the part that decides whether a caller sees a task, at
 * the calls that name one (REA-0029 D12 (1), step S4a; REA-0026 D26): the
 * part replaced by {@link ReplacedTaskVisibility}, which hides the tasks it
 * is handed, and every call made on a hidden task and on a task the scope
 * does not hold, on REST and on the assistant surface.
 *
 * <ul>
 *   <li><b>R1</b> Every call of the declaration that is made on a task -- the
 *       reads of its head, its texts, its free fields and its appendices, the
 *       read of its own texts by its holder, and every act -- answers on a
 *       hidden open task exactly what it answers on an absent one, the body
 *       byte for byte but for a reference, and nothing is written. The calls
 *       are the declaration's ({@link ProcessVerb}); {@link ProbeCatalogue}
 *       supplies a request of each, and a declared call it does not carry
 *       turns this red, so a new call is never left out.</li>
 *   <li>A task a call names as a second task -- the task a draft concerns,
 *       the target of a curation -- answers, hidden, as one that is not
 *       there, and the call writes nothing.</li>
 *   <li><b>P3</b> The head of a task curated into a hidden task and the head
 *       of one curated into a task that is gone are the same: neither names
 *       its curation.</li>
 * </ul>
 *
 * <p>Every request carries the arguments of its form, with a conflict token
 * and a receipt no task holds, so that on a task the caller saw each would
 * meet another check than its lookup: a hidden task is refused before every
 * one of them. Runs against a real PostgreSQL under the runtime role; every
 * expectation is written here.
 */
@QuarkusTest
@TestProfile(TaskSeamProfile.class)
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class TaskVisibilitySeamIT {

    private static final String TITLE = "title";
    private static final String CONCERNS = "concerns";
    private static final String ABSENT_SUB = ".99";
    private static final String CURATED_IN = "curated_in";

    @Inject TestIdentityAssociation identity;
    @Inject ReplacedTaskVisibility part;
    @Inject ReplacedTakeUpAdmission admission;
    @Inject TaskVisibility injected;
    @Inject TakeUpAdmission injectedAdmission;

    private String selector;
    private String instance;

    @BeforeEach
    void stage() {
        PlatformFixture.grantDirectoryAccess();
        ReadWire.stage();
        part.reset();
        admission.reset();
        InstanceWire.as(identity, InstanceWire.CONSOLE, InstanceWire.EXECUTOR);
        selector = TaskWire.plant("seam-visible", "review").selector();
        instance = TaskWire.started(selector);
    }

    @Test
    void under_the_profile_the_parts_injected_are_the_doubles() {
        assertThat(List.of(ClientProxy.unwrap(injected).getClass(),
                ClientProxy.unwrap(injectedAdmission).getClass()))
            .as("the profile enables the doubles, and not the community defaults "
                + "CommunityTaskPartsIT finds")
            .containsExactly(ReplacedTaskVisibility.class, ReplacedTakeUpAdmission.class);
    }

    /**
     * R1: every call of the declaration on a task, on both surfaces, answers a
     * hidden task as an absent one and writes nothing; the part is asked, and
     * a claim never reaches the part that admits a take-up.
     */
    @Test
    void every_call_on_a_hidden_task_answers_as_on_an_absent_one_and_writes_nothing() {
        String hidden = sent("the hidden task");
        String absent = instance + ABSENT_SUB;
        part.hide(hidden);
        List<ProbeCatalogue.Call> onATask = declaredCallsOnATask();
        assertThat(onATask).as("the calls of the declaration made on a task").hasSize(28);

        Map<String, Long> before = DefinitionFixture.rowCounts();
        List<String> offences = new ArrayList<>();
        for (ProbeCatalogue.Call call : onATask) {
            compare(offences, call.name() + " on REST", rest(call, hidden), rest(call, absent));
            compare(offences, call.tool() + " on MCP", mcp(call, hidden), mcp(call, absent));
        }

        assertThat(offences)
            .as("RED STATE, expected before the seam: the hidden task is answered as the "
                + "task it is, by the check each call makes after its lookup")
            .isEmpty();
        assertThat(DefinitionFixture.rowCounts()).as("no call on the hidden task wrote anything")
            .isEqualTo(before);
        assertThat(part.calls()).as("the part was asked about the hidden task")
            .anySatisfy(call -> assertThat(call.asked()).contains(hidden));
        assertThat(admission.calls()).as("a claim of a task the caller does not see never "
            + "reaches the part that admits a take-up").isEmpty();

        part.reset();
        assertThat(mcp(declared("read"), hidden).body())
            .as("RED STATE, observed: the same task, seen, is read")
            .contains("the hidden task");
    }

    /**
     * The task a draft concerns, hidden, is refused at create and at update
     * as a task the instance does not hold, on both surfaces, and nothing is
     * written.
     */
    @Test
    void a_hidden_task_a_draft_concerns_answers_as_an_absent_one() {
        String hidden = sent("the concerned task");
        String absent = instance + ABSENT_SUB;
        Map<String, Object> draft = ReadWire.drafted(selector, instance, Map.of(TITLE, "a draft"));
        part.hide(hidden);
        Map<String, Long> before = DefinitionFixture.rowCounts();

        List<String> offences = new ArrayList<>();
        Function<String, Map<String, Object>> creating = concerned -> {
            Map<String, Object> arguments = TaskWire.create(selector, instance,
                Map.of(TITLE, "another draft", "activity", "review", CONCERNS, concerned));
            return arguments;
        };
        compare(offences, "create on MCP", seenOnMcp(Mcp.call(TaskWire.CREATE,
            creating.apply(hidden))), seenOnMcp(Mcp.call(TaskWire.CREATE,
            creating.apply(absent))));
        compare(offences, "create on REST", seenOnRest(createOnRest(hidden)),
            seenOnRest(createOnRest(absent)));
        Function<String, Map<String, Object>> updating = concerned -> TaskWire.on(draft,
            Map.of(InstanceWire.FIELDS, Map.of(CONCERNS, concerned)));
        compare(offences, "update on MCP", seenOnMcp(Mcp.call(TaskWire.UPDATE,
            updating.apply(hidden))), seenOnMcp(Mcp.call(TaskWire.UPDATE,
            updating.apply(absent))));
        compare(offences, "update on REST", seenOnRest(TaskWire.rest("PATCH",
                String.valueOf(draft.get(InstanceWire.ADDRESS)), null,
                Map.of(InstanceWire.FIELDS, Map.of(CONCERNS, hidden)),
                InstanceWire.token(draft))),
            seenOnRest(TaskWire.rest("PATCH", String.valueOf(draft.get(InstanceWire.ADDRESS)),
                null, Map.of(InstanceWire.FIELDS, Map.of(CONCERNS, absent)),
                InstanceWire.token(draft))));

        assertThat(offences).as("RED STATE, expected before the seam: the draft concerns the "
            + "hidden task").isEmpty();
        assertThat(DefinitionFixture.rowCounts()).as("nothing was written").isEqualTo(before);
        assertThat(Mcp.reason(Mcp.call(TaskWire.CREATE, creating.apply(absent))))
            .as("an absent task is refused as one the draft cannot concern")
            .isEqualTo("ARGUMENT_INVALID");
    }

    /**
     * The target of a curation, hidden, is refused as a task the scope does
     * not hold, on both surfaces, and the curated task keeps its token.
     */
    @Test
    void a_hidden_target_of_a_curation_answers_as_an_absent_one() {
        String hidden = sent("the target");
        String absent = instance + ABSENT_SUB;
        Map<String, Object> closed = InstanceWire.answer(Mcp.call("dispatch_withdraw",
            TaskWire.on(ReadWire.sent(selector, instance, Map.of(TITLE, "a closed task")),
                Map.of())));
        part.hide(hidden);
        Map<String, Long> before = DefinitionFixture.rowCounts();

        List<String> offences = new ArrayList<>();
        Function<String, Map<String, Object>> relating = target -> TaskWire.on(closed,
            Map.of(InstanceWire.FIELDS, Map.of("curated_in", target)));
        compare(offences, "relate on MCP", seenOnMcp(Mcp.call("dispatch_relate",
            relating.apply(hidden))), seenOnMcp(Mcp.call("dispatch_relate",
            relating.apply(absent))));
        String address = String.valueOf(closed.get(InstanceWire.ADDRESS));
        compare(offences, "relate on REST", seenOnRest(TaskWire.rest("POST", address, "relate",
                Map.of(InstanceWire.FIELDS, Map.of("curated_in", hidden)),
                InstanceWire.token(closed))),
            seenOnRest(TaskWire.rest("POST", address, "relate",
                Map.of(InstanceWire.FIELDS, Map.of("curated_in", absent)),
                InstanceWire.token(closed))));

        assertThat(offences).as("RED STATE, expected before the seam: the closed task is "
            + "curated into the hidden one").isEmpty();
        assertThat(DefinitionFixture.rowCounts()).as("nothing was written").isEqualTo(before);
        assertThat(ReadWire.head(address).get(InstanceWire.TOKEN))
            .as("the closed task keeps its token").isEqualTo(closed.get(InstanceWire.TOKEN));
    }

    /**
     * P3: the head of a task curated into a task the caller does not see and
     * the head of a task curated into a task that no longer is -- a draft,
     * deleted after the curation -- are the same, on both surfaces, but for
     * what tells the two curated tasks apart: neither names a curation, so a
     * hidden target cannot be told from an absent one.
     */
    @Test
    void a_hidden_curation_target_and_an_absent_one_give_the_same_head() {
        String target = sent("the target");
        Map<String, Object> draft = ReadWire.drafted(selector, instance,
            Map.of(TITLE, "a draft target"));
        String gone = String.valueOf(draft.get(InstanceWire.ADDRESS));
        String intoHidden = curated(target);
        String intoAbsent = curated(gone);
        InstanceWire.answer(Mcp.call(TaskWire.DELETE, TaskWire.on(draft, Map.of())));
        part.hide(target);

        for (boolean rest : List.of(false, true)) {
            Map<String, Object> hiddenHead = head(rest, intoHidden);
            Map<String, Object> absentHead = head(rest, intoAbsent);
            assertThat(List.of(ReadWire.fields(hiddenHead).containsKey(CURATED_IN),
                    ReadWire.fields(absentHead).containsKey(CURATED_IN)))
                .as("RED STATE, expected before the fix: the head of the task curated into the "
                    + "deleted draft names it, the one curated into the hidden task does not. "
                    + "On %s neither names a curation", rest ? "REST" : "MCP")
                .containsExactly(false, false);
            assertThat(normalised(hiddenHead, intoHidden))
                .as("on %s the two heads are the same but for the address, the sub, the "
                    + "token and the times of each curated task", rest ? "REST" : "MCP")
                .isEqualTo(normalised(absentHead, intoAbsent));
            assertThat(String.valueOf(hiddenHead)).doesNotContain(target);
            assertThat(String.valueOf(absentHead)).doesNotContain(gone);
        }
    }

    // -----------------------------------------------------------------------

    /**
     * A task of the planted selector, sent, withdrawn and so closed, and then
     * curated into the target given; answers its address.
     */
    private String curated(String target) {
        Map<String, Object> closed = InstanceWire.answer(Mcp.call("dispatch_withdraw",
            TaskWire.on(ReadWire.sent(selector, instance, Map.of(TITLE, "a curated task")),
                Map.of())));
        InstanceWire.answer(Mcp.call("dispatch_relate", TaskWire.on(closed,
            Map.of(InstanceWire.FIELDS, Map.of(CURATED_IN, target)))));
        return String.valueOf(closed.get(InstanceWire.ADDRESS));
    }

    /** The head of a task, on the surface given. */
    private static Map<String, Object> head(boolean rest, String address) {
        if (!rest) {
            return ReadWire.head(address);
        }
        Response read = ReadWire.rest(address, null, Map.of());
        assertThat(read.statusCode()).as(read.asString()).isEqualTo(200);
        return read.jsonPath().getMap("");
    }

    /**
     * A head as text with what tells one curated task from another taken out:
     * its own address, its sub and every instant, its conflict token among
     * them.
     */
    private static String normalised(Map<String, Object> head, String address) {
        return String.valueOf(head).replace(address, "<task>")
            .replaceAll("\\bsub=\\d+", "sub=<sub>")
            .replaceAll("\\d{4}-\\d{2}-\\d{2}T[0-9:.]+Z", "<instant>");
    }

    /**
     * The calls of the declaration made on a task, as {@link ProbeCatalogue}
     * makes them; a declared call it does not carry fails here.
     */
    static List<ProbeCatalogue.Call> declaredCallsOnATask() {
        List<String> declared = ProcessVerb.names(Surface.REST);
        assertThat(ProbeCatalogue.all()).extracting(ProbeCatalogue.Call::name)
            .as("the catalogue of the probes carries every call of the declaration, so a new "
                + "call is held here too")
            .containsExactlyInAnyOrderElementsOf(declared);
        return declared.stream().map(TaskVisibilitySeamIT::declared)
            .filter(call -> call.target() == ProbeCatalogue.Target.TASK)
            .toList();
    }

    private static ProbeCatalogue.Call declared(String name) {
        return ProbeCatalogue.all().stream().filter(call -> call.name().equals(name))
            .findFirst().orElseThrow();
    }

    /** A task of the planted selector, sent; answers its address. */
    private String sent(String title) {
        return String.valueOf(ReadWire.sent(selector, instance, Map.of(TITLE, title))
            .get(InstanceWire.ADDRESS));
    }

    private ProbeCatalogue.Seen rest(ProbeCatalogue.Call call, String address) {
        String path = InstanceWire.path(address) + (call.colon() == null ? ""
            : ":" + call.colon());
        return seenOnRest(ProbeCatalogue.restRequest(call, InstanceWire.SLUG, selector)
            .request(call.method(), path));
    }

    private ProbeCatalogue.Seen mcp(ProbeCatalogue.Call call, String address) {
        Map<String, Object> arguments = new LinkedHashMap<>(ProbeCatalogue.arguments(call,
            InstanceWire.SLUG, selector));
        arguments.put(InstanceWire.ADDRESS, address);
        return seenOnMcp(Mcp.call(call.tool(), arguments));
    }

    private Response createOnRest(String concerned) {
        return given().contentType(ContentType.JSON)
            .body(Map.of("parent", instance, InstanceWire.FIELDS, Map.of(TITLE, "another draft",
                "activity", "review", CONCERNS, concerned)))
            .post("/api/" + InstanceWire.SLUG + "/" + selector);
    }

    private static ProbeCatalogue.Seen seenOnRest(Response answer) {
        return ProbeCatalogue.seenOnRest("", answer);
    }

    private static ProbeCatalogue.Seen seenOnMcp(Response answer) {
        return ProbeCatalogue.seenOnMcp("", answer);
    }

    /**
     * Adds an offence where the two answers differ in their status or in
     * their body, a reference of a failure aside.
     */
    static void compare(List<String> offences, String what, ProbeCatalogue.Seen hidden,
                        ProbeCatalogue.Seen absent) {
        if (!absent.refused() || !"NOT_FOUND".equals(absent.reason())
                && !"ARGUMENT_INVALID".equals(absent.reason())) {
            offences.add(what + ": the absent task is not refused as one: " + absent.body());
            return;
        }
        if (hidden.status() != absent.status()
                || !normalised(hidden.body()).equals(normalised(absent.body()))) {
            offences.add(what + ": " + hidden.status() + " " + hidden.body() + " where an absent "
                + "task answers " + absent.status() + " " + absent.body());
        }
    }

    /** A body without the reference of a failure, which differs from one answer to the next. */
    private static String normalised(String body) {
        return body.replaceAll("\"reference\"\\s*:\\s*\"[^\"]*\"", "\"reference\":\"\"");
    }
}
