/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.contract;

import ai.kumbuka.dispatch.contract.CatalogueRefusals.Raised;
import ai.kumbuka.dispatch.contract.CatalogueWire.Answer;
import ai.kumbuka.dispatch.contract.CatalogueWire.Call;
import ai.kumbuka.dispatch.contract.CatalogueWire.Caller;
import ai.kumbuka.dispatch.contract.CatalogueWire.Stage;
import ai.kumbuka.dispatch.contract.CatalogueWire.Target;
import ai.kumbuka.dispatch.surface.InstanceWire;
import ai.kumbuka.dispatch.surface.RefusalCode;
import ai.kumbuka.dispatch.surface.SurfaceFixture;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestIdentityAssociation;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * No refusal returns a value the caller sent (DEC-0042), in its message or in
 * its {@code data}, and no refusal and no hint repeats the caller's input or
 * the tenant's vocabulary (DEC-0043 R18, R19).
 *
 * <p>Every code a call of the catalogue raises is raised by {@link
 * CatalogueRefusals} with {@link CatalogueWire#MARKER} in a value of the
 * refused call -- where the code is about that value, as the value it refuses
 * -- and the whole answer is searched for it. The marker is a DNS label, a
 * selector's shape and an apparatus pattern at once, so it passes every check
 * of form it need not fail and reaches the refusal the case is about. The
 * only part of an answer exempt is the object as the caller's own read would
 * answer it, which a stale conflict token carries under DEC-0041: its {@code
 * address} and its {@code fields}. Every code of the service is raised so, or
 * stands in the written list of the codes no call raises, with its reason;
 * and every code raised is one the declaration names for the call it refused.
 *
 * <p>The second case puts the marker where the cases of the codes do not: as
 * the name of an undeclared argument at both levels, of an undeclared call on
 * both surfaces and of an undeclared protocol method, as a scope, a selector,
 * an address and a parent, as the value of every closed set and of a list,
 * and into the title, the text and the question of a task whose {@code next}
 * and {@code waiting_for} are read in each state they speak in. No message
 * names the scope or the selector the caller named either, and no member of
 * {@code data} but the addresses of {@code data.children} and the object a
 * stale token carries.
 *
 * <p>Dropped with the old kernel: the cases of {@code ROOT_CLOSED}, {@code
 * ROOT_UNSENT}, {@code CHILDREN_PRESENT} and {@code SELECTOR_WITHDRAWN}, which
 * no call raises any more (the reasons stand in {@link
 * CatalogueRefusals#UNRAISED}), and the {@code metadata} of a delivery, which
 * no call takes (D15; the free fields of a refused delivery carry the marker
 * here instead, as its name and its value).
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class RefusalEchoesNoValueIT {

    private static final String MARKER = CatalogueWire.MARKER;
    private static final String QUERY = "query";
    private static final String CHILDREN = "children";

    @Inject TestIdentityAssociation identity;

    private Stage stage;

    @BeforeEach
    void stage() {
        stage = new Stage(identity);
    }

    // =======================================================================
    // Every code, with the marker in the call
    // =======================================================================

    @Test
    void no_refusal_of_the_catalogue_returns_a_value_the_caller_sent() {
        List<Raised> raised = CatalogueRefusals.raiseAll(stage);
        Map<String, List<Raised>> marked = new LinkedHashMap<>();
        List<String> echoing = new ArrayList<>();
        for (Raised one : raised) {
            assertThat(one.answer().reason()).as(one.describe()).isEqualTo(one.of().code());
            if (one.sent().contains(MARKER)) {
                marked.computeIfAbsent(one.of().code(), code -> new ArrayList<>()).add(one);
                if (echoes(one.answer())) {
                    echoing.add(one.describe());
                }
            }
        }
        assertThat(echoing).as("refusals that give back the value the caller sent").isEmpty();

        Set<RefusalCode> recorded = EnumSet.noneOf(RefusalCode.class);
        recordRaised(RefusalCode.PAYLOAD_MALFORMED, marked, recorded);
        recordRaised(RefusalCode.ADDRESS_MALFORMED, marked, recorded);
        recordRaised(RefusalCode.ARGUMENT_UNKNOWN, marked, recorded);
        recordRaised(RefusalCode.ARGUMENT_MISSING, marked, recorded);
        recordRaised(RefusalCode.ARGUMENT_INVALID, marked, recorded);
        recordRaised(RefusalCode.HEADER_INVALID, marked, recorded);
        recordRaised(RefusalCode.PAGE_SIZE_REJECTED, marked, recorded);
        recordRaised(RefusalCode.CURSOR_MALFORMED, marked, recorded);
        recordRaised(RefusalCode.CURSOR_FOREIGN, marked, recorded);
        recordRaised(RefusalCode.SORT_UNDECLARED, marked, recorded);
        recordRaised(RefusalCode.ROLE_INSUFFICIENT, marked, recorded);
        recordRaised(RefusalCode.SCOPE_READ_ONLY, marked, recorded);
        recordRaised(RefusalCode.NOT_FOUND, marked, recorded);
        recordRaised(RefusalCode.VERB_NOT_CARRIED, marked, recorded);
        recordRaised(RefusalCode.TRANSITION_REFUSED, marked, recorded);
        recordRaised(RefusalCode.CLAIM_ABSENT, marked, recorded);
        recordRaised(RefusalCode.CLAIM_HELD, marked, recorded);
        recordRaised(RefusalCode.RECEIPT_WRONG, marked, recorded);
        recordRaised(RefusalCode.CHILDREN_UNFINISHED, marked, recorded);
        recordRaised(RefusalCode.OPTION_UNOFFERED, marked, recorded);
        recordRaised(RefusalCode.DEFERRAL_PENDING, marked, recorded);
        recordRaised(RefusalCode.IDEMPOTENCY_KEY_REUSED, marked, recorded);
        recordRaised(RefusalCode.SCOPE_LOCKED, marked, recorded);
        recordRaised(RefusalCode.CONFLICT_TOKEN_STALE, marked, recorded);
        recordRaised(RefusalCode.SCOPE_KIND_UNSUPPORTED, marked, recorded);
        recordRaised(RefusalCode.CONFLICT_TOKEN_MISSING, marked, recorded);
        Set<String> covered = new TreeSet<>(CatalogueRefusals.UNRAISED.keySet());
        recorded.forEach(code -> covered.add(code.name()));
        assertThat(Arrays.stream(RefusalCode.values()).map(Enum::name)
                .filter(code -> !covered.contains(code)))
            .as("every code of the service is raised here with the marker in its call, or "
                + "stands in the written list of the codes no call raises")
            .isEmpty();
        assertThat(marked.keySet()).as("and no code is raised here that the list above misses")
            .allSatisfy(code -> assertThat(covered).contains(code));

        Map<String, Object> planted = new LinkedHashMap<>(raised.get(0).answer().envelope());
        planted.put("message", "the body " + MARKER + " is no object");
        assertThat(echoes(new Answer(true, 400, "PAYLOAD_MALFORMED", planted,
                planted.toString())))
            .as("RED STATE, observed: a refusal that quotes the marker is reported").isTrue();
    }

    @Test
    void every_code_raised_is_one_the_declaration_names_for_its_call() {
        Map<String, List<String>> declared = new LinkedHashMap<>();
        for (Map<String, Object> call : given().get("/api/declaration").jsonPath()
                .<Map<String, Object>>getList("calls")) {
            declared.put(String.valueOf(call.get("identity")),
                ((List<?>) call.get("refusals")).stream().map(String::valueOf).toList());
        }
        List<String> undeclared = new ArrayList<>();
        for (Raised one : CatalogueRefusals.raiseAll(stage)) {
            if (!declared.get(CatalogueWire.PREFIX + one.of().verb())
                    .contains(one.of().code())) {
                undeclared.add(one.of().verb() + " " + one.of().code());
            }
        }
        assertThat(undeclared).as("refusals the declaration does not name for their call")
            .isEmpty();
        assertThat(declared.get(CatalogueWire.PREFIX + "read"))
            .as("RED STATE, observed: a code no read raises is not among the declared ones, so "
                + "the comparison can tell one apart")
            .doesNotContain("CONFLICT_TOKEN_STALE");
    }

    // =======================================================================
    // DEC-0043 R18, R19: the marker in every other place a caller can put one
    // =======================================================================

    @Test
    void no_refusal_and_no_hint_repeats_the_callers_input_or_the_tenants_vocabulary() {
        List<String> answers = new ArrayList<>();
        answers.addAll(names());
        answers.addAll(addresses());
        answers.addAll(closedSets());
        answers.addAll(hints());

        assertThat(answers).as("the cases were made").hasSizeGreaterThan(30);
        assertThat(answers.stream().filter(answer -> answer.contains(MARKER)).toList())
            .as("answers that repeat what the caller put in").isEmpty();
        assertThat(answers.stream().filter(this::namesTheScopeOrTheSelector).toList())
            .as("answers whose message or data names the scope or the selector").isEmpty();
        assertThat(namesTheScopeOrTheSelector("{\"reason\":\"NOT_FOUND\",\"message\":\"nothing "
                + "under " + SurfaceFixture.SCOPE + "\"}"))
            .as("RED STATE, observed: a message that names the scope is reported").isTrue();
    }

    /** The marker as a name the caller made up. */
    private List<String> names() {
        stage.as(Caller.CONSOLE);
        Target draft = stage.target("update", Caller.CONSOLE);
        Call query = CatalogueWire.call(QUERY, draft);
        return List.of(
            refused(query.with(MARKER, "x")),
            refused(CatalogueWire.call("update", draft).withField(MARKER, "x")),
            InstanceWire.mcp(MARKER, Map.of()).asString(),
            InstanceWire.mcp(CatalogueWire.PREFIX + MARKER, Map.of()).asString(),
            InstanceWire.rpc(MARKER, Map.of()).asString(),
            InstanceWire.rpc("tools/" + MARKER, Map.of()).asString(),
            given().contentType(ContentType.JSON).post(collection() + ":" + MARKER).asString(),
            given().contentType(ContentType.JSON)
                .post(InstanceWire.path(draft.task()) + ":" + MARKER).asString(),
            given().get("/api/" + MARKER + "/" + MARKER + ":" + MARKER).asString(),
            given().contentType(ContentType.JSON).body(Map.of(MARKER, "x")).post(collection())
                .asString(),
            given().contentType(ContentType.JSON).header("Kumbuka-Surface", MARKER)
                .post(collection()).asString());
    }

    /** The marker as a scope, a selector, an address and a parent. */
    private List<String> addresses() {
        Target sent = stage.target("read", Caller.CONSOLE);
        String task = sent.task();
        return List.of(
            refused(new Call(QUERY, Map.of(CatalogueWire.SCOPE, MARKER,
                CatalogueWire.SELECTOR, stage.selector()))),
            refused(new Call(QUERY, Map.of(CatalogueWire.SCOPE, SurfaceFixture.SCOPE,
                CatalogueWire.SELECTOR, MARKER))),
            refused(new Call("read", Map.of(CatalogueWire.ADDRESS,
                "dispatch://" + SurfaceFixture.SCOPE + "/" + MARKER + "/1.1"))),
            refused(new Call("read", Map.of(CatalogueWire.ADDRESS, task + MARKER))),
            refused(CatalogueWire.call("create", sent).with("parent", MARKER)),
            refused(CatalogueWire.call("create", sent).with("parent",
                "dispatch://" + SurfaceFixture.SCOPE + "/" + MARKER + "/1")));
    }

    /** The marker as the value of every closed set, and as one of several values. */
    private List<String> closedSets() {
        Call query = CatalogueWire.call(QUERY, stage.target(QUERY, Caller.CONSOLE));
        List<String> answers = new ArrayList<>();
        for (String argument : List.of("sort", "direction", "object", "page_size", "after",
                "reference_kind", "verdict")) {
            answers.add(refused(query.with(argument, MARKER)));
        }
        answers.add(refused(query.with("state", "open," + MARKER)));
        answers.add(refused(query.with("bracket", "1," + MARKER)));
        answers.add(refused(query.with("tag", MARKER + ",x")));
        answers.add(refused(query.with("address", stage.instance() + ".1," + MARKER)));
        Target sent = stage.target("read_text", Caller.CONSOLE);
        answers.add(refused(CatalogueWire.call("read_text", sent).with("part", MARKER)));
        answers.add(refused(CatalogueWire.call("withdraw", sent).withField("remark",
            List.of(MARKER))));
        Target held = stage.target("hold", Caller.EXECUTOR);
        answers.add(refused(CatalogueWire.call("hold", held).withField("reason", MARKER)));
        answers.add(refused(CatalogueWire.call("ask", held).withField("questions",
            List.of(Map.of("id", MARKER, "text", MARKER, "selection", MARKER)))));
        answers.add(refused(CatalogueWire.call("deliver", held).withField("verdict", MARKER)));
        answers.add(freeFieldsOfADelivery(held));
        answers.add(refused(CatalogueWire.call("claim", held).with("duration", MARKER)));
        Target asked = stage.target("answer", Caller.CONSOLE);
        answers.add(refused(CatalogueWire.call("answer", asked).withField("outcome", MARKER)));
        Target running = stage.target("reference_attach", Caller.CONSOLE);
        answers.add(refused(CatalogueWire.call("reference_attach", running)
            .withField("kind", MARKER)));
        return answers;
    }

    /**
     * A delivery refused for its missing {@code text}, whose free fields carry
     * the marker as a name and as a value.
     */
    private static String freeFieldsOfADelivery(Target held) {
        String refusal = refused(CatalogueWire.call("deliver", held).with(CatalogueWire.FIELDS,
            Map.of("free_fields", Map.of(MARKER, MARKER))));
        assertThat(refusal).as("RED PROBE: the refused delivery gives its free fields back")
            .contains(MARKER);
        return refusal;
    }

    /** The hints of a task that carries the marker in its title, its text and its question. */
    private List<String> hints() {
        stage.as(Caller.CONSOLE);
        Map<String, Object> created = InstanceWire.answer(CatalogueWire.mcp(new Call("create",
            Map.of(CatalogueWire.SCOPE, SurfaceFixture.SCOPE, CatalogueWire.SELECTOR,
                stage.selector(), "parent", stage.instance(), CatalogueWire.FIELDS,
                Map.of(CatalogueWire.TITLE, MARKER, CatalogueWire.TEXT, MARKER,
                    "apparatus", MARKER, "free_fields", Map.of(MARKER, MARKER))))));
        String task = String.valueOf(created.get(CatalogueWire.ADDRESS));
        List<String> answers = new ArrayList<>();
        answers.add(hintsOf(created));
        Map<String, Object> sent = InstanceWire.answer(CatalogueWire.mcp(new Call("send",
            Map.of(CatalogueWire.ADDRESS, task, CatalogueWire.TOKEN,
                created.get(CatalogueWire.TOKEN)))));
        answers.add(hintsOf(sent));
        stage.as(Caller.EXECUTOR);
        Map<String, Object> claimed = InstanceWire.answer(CatalogueWire.mcp(new Call("claim",
            Map.of(CatalogueWire.ADDRESS, task))));
        Map<String, Object> question = new LinkedHashMap<>(CatalogueWire.question());
        question.put(CatalogueWire.TEXT, MARKER);
        question.put("options", List.of(Map.of("id", "a", "label", MARKER),
            Map.of("id", "b", "label", "other")));
        Map<String, Object> asked = InstanceWire.answer(CatalogueWire.mcp(new Call("ask",
            Map.of(CatalogueWire.ADDRESS, task, CatalogueWire.RECEIPT,
                claimed.get(CatalogueWire.RECEIPT), CatalogueWire.TOKEN,
                claimed.get(CatalogueWire.TOKEN), CatalogueWire.FIELDS,
                Map.of("questions", List.of(question), "human_required", true)))));
        answers.add(hintsOf(asked));
        answers.add(hintsOf(read(task)));
        stage.as(Caller.CONSOLE);
        answers.add(hintsOf(read(task)));
        return answers;
    }

    // =======================================================================
    // The checks
    // =======================================================================

    /**
     * Whether an answer gives the marker back, outside the object a stale
     * conflict token carries as the caller's own read would answer it
     * (DEC-0041), which DEC-0043 R18 does not bind.
     */
    static boolean echoes(Answer answer) {
        Map<String, Object> data = new LinkedHashMap<>(answer.data());
        if ("CONFLICT_TOKEN_STALE".equals(answer.reason())) {
            data.remove(CatalogueWire.ADDRESS);
            data.remove(CatalogueWire.FIELDS);
        }
        return (answer.reason() + " " + answer.message() + " " + data).contains(MARKER);
    }

    /**
     * Whether the message of a refused answer names the scope or the selector,
     * or a member of its {@code data} but the addresses of {@code
     * data.children} names the scope.
     */
    private boolean namesTheScopeOrTheSelector(String answer) {
        if (!answer.startsWith("{")) {
            return answer.contains(SurfaceFixture.SCOPE);
        }
        io.restassured.path.json.JsonPath json = io.restassured.path.json.JsonPath.from(answer);
        Object structured = json.get("result.structuredContent");
        Map<String, Object> envelope = json.getMap(structured instanceof Map<?, ?>
            ? "result.structuredContent" : "$");
        if (envelope == null || !envelope.containsKey("message")) {
            return false;
        }
        String message = String.valueOf(envelope.get("message"));
        Map<Object, Object> data = envelope.get("data") instanceof Map<?, ?> members
            ? new LinkedHashMap<>(members) : new LinkedHashMap<>();
        data.remove(CHILDREN);
        return message.contains(SurfaceFixture.SCOPE) || message.contains(stage.selector())
            || String.valueOf(data).contains(SurfaceFixture.SCOPE);
    }

    /** Holds that a code was raised with the marker in its call, and records it. */
    private static void recordRaised(RefusalCode code, Map<String, List<Raised>> marked,
                                     Set<RefusalCode> recorded) {
        assertThat(marked.get(code.name()))
            .as("%s is raised with the marker in the call it refuses", code).isNotEmpty();
        recorded.add(code);
    }

    /** The answer of a call that is refused, as the caller receives it, over MCP. */
    private static String refused(Call call) {
        Answer answer = CatalogueWire.made(call, false);
        assertThat(answer.admitted()).as("%s is refused: %s", call, answer.body())
            .isFalse();
        return answer.body();
    }

    /** What an answer says of its own accord: its next steps and what it waits for. */
    private static String hintsOf(Map<String, Object> answer) {
        return answer.get("next") + " " + answer.get("waiting_for");
    }

    private static Map<String, Object> read(String address) {
        return InstanceWire.answer(CatalogueWire.mcp(new Call("read",
            Map.of(CatalogueWire.ADDRESS, address))));
    }

    private String collection() {
        return "/api/" + SurfaceFixture.SCOPE + "/" + stage.selector();
    }
}
