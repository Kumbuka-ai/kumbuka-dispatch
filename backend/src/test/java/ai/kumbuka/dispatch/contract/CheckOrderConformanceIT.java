/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.contract;

import ai.kumbuka.dispatch.contract.CatalogueWire.Answer;
import ai.kumbuka.dispatch.contract.CatalogueWire.Call;
import ai.kumbuka.dispatch.contract.CatalogueWire.Caller;
import ai.kumbuka.dispatch.contract.CatalogueWire.Stage;
import ai.kumbuka.dispatch.contract.CatalogueWire.Target;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The check order: grammar, then the scope's visibility, then the vocabulary,
 * then the object (C1.3, DEC-0042). A scope the caller cannot see answers
 * {@code NOT_FOUND} whatever else is wrong with the call, grammar and form
 * excepted.
 *
 * <p>Each of the thirty-seven calls of the catalogue is made on a scope of
 * another tenant, with every further defect that is decided after the scope:
 * a stale conflict token or none where the call is fenced, a receipt that is
 * not the holder's where the call is a holder's, a selector the scope does not
 * declare where the call names a collection, and each by the console and by
 * an executor, so that each call
 * is made by the part whose right it does not hold as well. Each answers
 * {@code NOT_FOUND} without {@code data}, on both surfaces: answering the
 * defect instead would tell the caller the scope is there. The expectation is
 * this order of the contract, written here; the calls are made in the form
 * the catalogue gives them ({@link CatalogueWire}). The grammar case and the
 * form cases stand beside them: an address out of the grammar, an argument
 * the call does not declare and a cursor out of its form are refused as such,
 * in the same bytes whether the scope is visible or not, which says nothing
 * about any scope. The old class counted a cursor the service did not hand
 * out among the defects decided after the scope; the service decides it with
 * the form, before the scope, and {@link
 * #a_cursor_out_of_its_form_is_refused_alike_whether_the_scope_is_there_or_not}
 * holds that this tells the caller nothing about the scope.
 *
 * <p>The old {@code an_invisible_scope_answers_not_found_whatever_else_the_call_gets_wrong}
 * made seven calls of the old kernel on a bracket address; it is rebuilt as
 * {@link #every_call_on_an_invisible_scope_answers_not_found_whatever_else_it_gets_wrong}
 * over the thirty-nine. No method was dropped.
 *
 * <p>RED STATE, observed 2026-10-16 against the tree of the guards' commit, with
 * this class copied in: a call without its conflict token on an invisible scope
 * was refused for the missing token before the scope was looked at, and an
 * address out of the grammar was refused as an invalid argument.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class CheckOrderConformanceIT {

    private static final String INVISIBLE = CatalogueWire.INVISIBLE_SCOPE;
    private static final String NOT_FOUND = "NOT_FOUND";
    private static final String REASON = "reason";
    private static final String PARENT = "parent";
    private static final String UNDECLARED = "undeclared-kind";

    @Inject TestIdentityAssociation identity;

    private Stage stage;

    @BeforeEach
    void stage() {
        stage = new Stage(identity);
        CatalogueWire.stageInvisibleScope();
        SurfaceFixture.asConsole(identity);
    }

    @Test
    void every_call_on_an_invisible_scope_answers_not_found_whatever_else_it_gets_wrong() {
        Target invisible = Target.nowhere(INVISIBLE, stage.selector());
        List<String> offences = new ArrayList<>();
        int made = 0;
        for (Caller caller : List.of(Caller.CONSOLE, Caller.EXECUTOR)) {
            stage.as(caller);
            for (String verb : CatalogueWire.CALLS) {
                for (Call call : defective(CatalogueWire.call(verb, invisible))) {
                    for (boolean rest : new boolean[] {false, true}) {
                        Answer answer = CatalogueWire.made(call, rest);
                        made++;
                        if (!NOT_FOUND.equals(answer.reason()) || answer.carriesData()
                                || rest && answer.status() != 404) {
                            offences.add(caller + " " + call + ": " + answer.describe());
                        }
                    }
                }
            }
        }
        assertThat(offences)
            .as("every call on a scope the caller cannot see answers NOT_FOUND 404 without "
                + "data, whatever else it gets wrong and whoever makes it")
            .isEmpty();
        assertThat(made).as("each of the thirty-nine calls, by both parts, on both surfaces")
            .isGreaterThanOrEqualTo(39 * 2 * 2);

        stage.as(Caller.CONSOLE);
        Answer visible = CatalogueWire.made(CatalogueWire.call("withdraw", stage.nowhere())
            .without(CatalogueWire.TOKEN).with(CatalogueWire.ADDRESS,
                stage.target("withdraw", Caller.CONSOLE).task()), true);
        assertThat(visible.reason())
            .as("RED STATE, observed: the same defect on a scope the caller sees is answered "
                + "as the defect, so the answers above are the scope's")
            .isEqualTo("CONFLICT_TOKEN_MISSING");
    }

    /**
     * The call with each defect decided after the scope that its form can
     * carry: as it is, with a stale token and a receipt not the holder's;
     * without its token where it is fenced; and on a collection with a
     * selector the scope does not declare, and of a listing a cursor of none.
     */
    private static List<Call> defective(Call call) {
        List<Call> calls = new ArrayList<>(List.of(call));
        if (call.arguments().containsKey(CatalogueWire.TOKEN)) {
            calls.add(call.without(CatalogueWire.TOKEN));
        }
        if (call.arguments().containsKey(CatalogueWire.SELECTOR)) {
            Call undeclared = call.with(CatalogueWire.SELECTOR, UNDECLARED);
            calls.add(call.arguments().containsKey(PARENT) ? undeclared.with(PARENT,
                "dispatch://" + INVISIBLE + "/" + UNDECLARED + "/1") : undeclared);
        }
        return calls;
    }

    /**
     * A cursor the service did not hand out is refused for its form before
     * the scope is resolved, as an argument the call does not declare is: the
     * same bytes on a scope the caller cannot see and on one it sees, so the
     * refusal says nothing about the scope.
     */
    @Test
    void a_cursor_out_of_its_form_is_refused_alike_whether_the_scope_is_there_or_not() {
        for (String verb : List.of("query", "read_trace", "read_appendices")) {
            Call hidden = CatalogueWire.call(verb, Target.nowhere(INVISIBLE, stage.selector()))
                .with("after", "no-cursor");
            Call seen = CatalogueWire.call(verb, stage.nowhere()).with("after", "no-cursor");
            for (boolean rest : new boolean[] {false, true}) {
                Answer onTheHidden = CatalogueWire.made(hidden, rest);
                assertThat(onTheHidden.reason()).as("%s, rest=%s", verb, rest)
                    .isEqualTo("CURSOR_MALFORMED");
                assertThat(onTheHidden.body()).as("%s, rest=%s: the same bytes", verb, rest)
                    .isEqualTo(CatalogueWire.made(seen, rest).body());
            }
        }
    }

    @Test
    void grammar_is_decided_before_the_scope_and_says_nothing_about_it() {
        Response overMcp = Mcp.call("dispatch_read",
            Map.of("address", "dispatch://" + INVISIBLE + "/" + stage.selector() + "/1x"));
        assertThat(Mcp.reason(overMcp)).isEqualTo("ADDRESS_MALFORMED");

        Response visible = Mcp.call("dispatch_read", Map.of("address",
            "dispatch://" + SurfaceFixture.SCOPE + "/" + stage.selector() + "/1x"));
        assertThat(Mcp.refusal(overMcp))
            .as("the same refusal whether the scope is visible or not")
            .isEqualTo(Mcp.refusal(visible));
    }

    @Test
    void a_scope_named_like_a_literal_path_is_refused_before_the_route() {
        for (String reserved : List.of("declaration", "whoami")) {
            String collection = "/api/" + reserved + "/" + SurfaceFixture.SELECTOR;
            Map<String, Response> refused = new LinkedHashMap<>();
            refused.put("create", given().contentType(ContentType.JSON)
                .body(Map.of("fields", Map.of("title", "t", "apparatus", "code")))
                .post(collection));
            refused.put("read", given().get(collection + "/1.0"));
            refused.put("a verb not carried", given().post(collection + "/1.0:invented"));
            refused.put("a method not carried", given().put(collection + "/1.0"));
            refused.forEach((what, answer) -> {
                assertThat(answer.statusCode()).as("%s under %s: %s", what, reserved,
                    answer.asString()).isEqualTo(400);
                assertThat(answer.jsonPath().getString(REASON)).as("%s under %s", what, reserved)
                    .isEqualTo("ADDRESS_MALFORMED");
                assertThat(answer.jsonPath().getMap("$")).as("%s under %s: no data", what,
                    reserved).doesNotContainKey("data");
            });
            assertThat(Mcp.reason(Mcp.call("dispatch_read", Map.of("address",
                    "dispatch://" + reserved + "/" + SurfaceFixture.SELECTOR + "/1.0"))))
                .as("and the address grammar refuses it on MCP").isEqualTo("ADDRESS_MALFORMED");
        }
    }

    /**
     * The form of a body is checked before any scope is resolved (C1.2, C1.3):
     * an argument the call does not declare, on a scope the caller cannot see,
     * is {@code ARGUMENT_UNKNOWN} 400 with {@code data.accepts}, not {@code
     * NOT_FOUND}. The refusal says nothing about the scope; it is the same
     * whether the scope is there or not.
     *
     * <p>RED STATE, observed with the scope resolved before the form check: the
     * REST surface answered {@code NOT_FOUND} 404.
     */
    @Test
    void a_form_fault_on_an_invisible_scope_is_decided_before_the_scope() {
        Map<String, Object> fields = Map.of("title", "t", "apparatus", "code");
        Response overRest = given().contentType(ContentType.JSON)
            .body(Map.of("bogus", "x", "fields", fields))
            .post("/api/" + INVISIBLE + "/" + SurfaceFixture.SELECTOR);
        assertThat(overRest.statusCode()).as(overRest.asString()).isEqualTo(400);
        assertThat(overRest.jsonPath().getString(REASON)).isEqualTo("ARGUMENT_UNKNOWN");
        assertThat(overRest.jsonPath().getList("data.accepts", String.class)).isNotEmpty();

        Response overMcp = Mcp.call("dispatch_create", Map.of("scope", INVISIBLE,
            "selector", SurfaceFixture.SELECTOR, "bogus", "x", "fields", fields));
        assertThat(Mcp.reason(overMcp)).isEqualTo("ARGUMENT_UNKNOWN");
        assertThat(Mcp.refusal(overMcp)).containsKey("data");

        Response visible = given().contentType(ContentType.JSON)
            .body(Map.of("bogus", "x", "fields", fields))
            .post("/api/" + SurfaceFixture.SCOPE + "/" + SurfaceFixture.SELECTOR);
        assertThat(overRest.asString()).as("the same refusal whether the scope is there or not")
            .isEqualTo(visible.asString());
    }

    /**
     * A literal path with a trailing slash is a path below a reserved name:
     * {@code ADDRESS_MALFORMED} 400 with no {@code data} and the message of a
     * reserved name, while the two literal paths answer as they do. The four
     * answers are held here, so that a path normalisation of the framework
     * cannot change one of them unseen (C3.2).
     *
     * <p>RED STATE, observed with the path split without its limit, which drops
     * the empty segment: {@code /api/declaration/} was not refused and answered
     * 200 with the declaration.
     */
    @Test
    void a_literal_path_with_a_trailing_slash_is_below_the_reserved_name() {
        for (String literal : List.of("declaration", "whoami")) {
            Response bare = given().get("/api/" + literal);
            assertThat(bare.statusCode()).as("/api/%s: %s", literal, bare.asString())
                .isEqualTo(200);

            Response slashed = given().get("/api/" + literal + "/");
            assertThat(slashed.statusCode()).as("/api/%s/: %s", literal, slashed.asString())
                .isEqualTo(400);
            assertThat(slashed.jsonPath().getString(REASON)).isEqualTo("ADDRESS_MALFORMED");
            assertThat(slashed.jsonPath().getMap("$")).as("no data").doesNotContainKey("data");
            assertThat(slashed.jsonPath().getString("message"))
                .as("the message of a reserved name")
                .isEqualTo(given().get("/api/" + literal + "/sprint").jsonPath()
                    .getString("message"));
        }
    }

    /**
     * The permission before the lock (C8.7, "Permission before object rules"):
     * in the locked scope, which both callers see, a create by the executor,
     * who does not hold the permission a create declares, is refused for the
     * permission, {@code ROLE_INSUFFICIENT} 403, and learns nothing of the
     * lock; a create by the console, which holds it, is refused by the lock,
     * {@code SCOPE_LOCKED} 409. Both surfaces; neither code is unreachable.
     */
    @Test
    void in_a_locked_scope_the_permission_is_decided_before_the_lock() {
        SurfaceFixture.asExecutor(identity);
        assertRefused(createdInTheLockedScope(), 403, "ROLE_INSUFFICIENT",
            "the executor lacks the permission of a create, which is decided before the lock");
        SurfaceFixture.asConsole(identity);
        assertRefused(createdInTheLockedScope(), 409, "SCOPE_LOCKED",
            "the console holds the permission, and the lock refuses the write");
    }

    /**
     * The same order for a caller whose permissions are read permissions only
     * (C8.7, the row {@code SCOPE_READ_ONLY}): in the locked scope its create
     * is refused for the permission, {@code SCOPE_READ_ONLY} 403, never
     * {@code SCOPE_LOCKED}. Both surfaces.
     */
    @Test
    void in_a_locked_scope_a_reader_is_refused_scope_read_only_before_the_lock() {
        SurfaceFixture.asReader(identity);
        assertRefused(createdInTheLockedScope(), 403, "SCOPE_READ_ONLY",
            "the reader holds read permissions only, which is decided before the lock");
    }

    /** A create in the locked scope, over REST and over MCP, as the current identity. */
    private static List<Response> createdInTheLockedScope() {
        Map<String, Object> fields = Map.of("title", "created in the locked scope");
        Response rest = given().contentType(ContentType.JSON).body(Map.of("fields", fields))
            .post("/api/" + SurfaceFixture.LOCKED_SCOPE + "/" + SurfaceFixture.SELECTOR);
        Response mcp = Mcp.call("dispatch_create", Map.of("scope", SurfaceFixture.LOCKED_SCOPE,
            "selector", SurfaceFixture.SELECTOR, "fields", fields));
        return List.of(rest, mcp);
    }

    private static void assertRefused(List<Response> answers, int status, String code,
                                      String why) {
        Response rest = answers.get(0);
        assertThat(rest.statusCode()).as("REST: %s; %s", why, rest.asString()).isEqualTo(status);
        assertThat(rest.jsonPath().getString(REASON)).as("REST: %s", why).isEqualTo(code);
        assertThat(Mcp.reason(answers.get(1))).as("MCP: %s", why).isEqualTo(code);
    }

    /**
     * A route the service does not carry answers in the envelope (C3.3, C8.3):
     * the framework's 404 as {@code NOT_FOUND} without {@code data}, its 405 as
     * {@code VERB_NOT_CARRIED} with {@code Allow} and {@code data.accepts}. The
     * security layer's 401 is handed back as it is: the authentication
     * exception of DEC-0042.
     *
     * <p>RED STATE, observed against the catch-all that handed every exception
     * of the framework back: the 404 and the 405 came without the envelope.
     */
    @Test
    void a_route_the_framework_does_not_carry_answers_in_the_envelope() {
        Response nothing = given().get("/api/nothing");
        assertThat(nothing.statusCode()).as(nothing.asString()).isEqualTo(404);
        assertThat(nothing.jsonPath().getString(REASON)).isEqualTo("NOT_FOUND");
        assertThat(nothing.jsonPath().getMap("$")).as("no data").doesNotContainKey("data");

        Response put = given().contentType(ContentType.JSON).body(Map.of())
            .put("/api/" + SurfaceFixture.SCOPE + "/" + SurfaceFixture.SELECTOR + "/200");
        assertThat(put.statusCode()).as(put.asString()).isEqualTo(405);
        assertThat(put.jsonPath().getString(REASON)).isEqualTo("VERB_NOT_CARRIED");
        assertThat(put.header("Allow")).as("the methods the route carries").isNotBlank();
        assertThat(put.jsonPath().getList("data.accepts", String.class))
            .as("the verbs carried at the address").isNotEmpty();

        identity.setTestIdentity(null);
        Response unauthenticated = given().get(SurfaceFixture.collection());
        assertThat(unauthenticated.statusCode()).isEqualTo(401);
        assertThat(unauthenticated.asString()).as("the challenge, not the envelope")
            .doesNotContain("\"reason\"");
    }
}
