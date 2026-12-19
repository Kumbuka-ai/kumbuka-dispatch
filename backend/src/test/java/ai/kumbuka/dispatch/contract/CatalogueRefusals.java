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
import ai.kumbuka.dispatch.platform.PlatformFixture;
import ai.kumbuka.dispatch.surface.InstanceWire;
import ai.kumbuka.dispatch.surface.SurfaceFixture;
import ai.kumbuka.dispatch.surface.TaskWire;
import io.restassured.http.ContentType;
import io.restassured.response.Response;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Function;

import static io.restassured.RestAssured.given;

/**
 * Every refusal a call of the catalogue raises, provoked on the wire, each
 * with {@link CatalogueWire#MARKER} in a value the call sends: what {@code
 * CodeTableIT}, {@code EveryRefusalIT} and {@code RefusalEchoesNoValueIT}
 * hold, each its own statement about the same refusals.
 *
 * <p>Each case is written here by hand: the code it raises, the call, the
 * caller, and what makes the call wrong. Nothing is read from the catalogue
 * of codes or from the declaration; the code a case expects is what the case
 * is for, and a case that raised another one is reported by the test that
 * makes it. A refusal writes nothing, so each case stages its object once and
 * makes the call on every surface that carries it.
 *
 * <p>{@link #UNRAISED} is the written list of the codes that no call of this
 * wave raises, each with its reason: the codes of the shared table the service
 * does not have, and the codes it declares and no call reaches. A code is never
 * removed from the service to shorten it.
 */
public final class CatalogueRefusals {

    /**
     * The codes of the shared table and of the service that no call of the
     * catalogue raises, each with its reason.
     */
    public static final Map<String, String> UNRAISED = unraised();

    private static final String WITHDRAW = "withdraw";
    private static final String QUERY = "query";
    private static final String CREATE = "create";
    private static final String CLAIM = "claim";
    private static final String DELIVER = "deliver";
    private static final String ANNOTATE = "annotate";
    private static final String PAGE_SIZE = "page_size";
    private static final String AFTER = "after";
    private static final String APPARATUS = "apparatus";
    private static final String DEFINE = "define";
    private static final String ACTIVATE = "activate";

    private CatalogueRefusals() {
    }

    /** One case: the code it raises, what it does, and how it is staged and made. */
    public record Case(String code, String verb, String what, boolean overMcp, boolean overRest,
                       Function<Stage, Made> staging) {
    }

    /** A call staged for a case, made on either surface; the arguments it sends, as text. */
    public record Made(BiFunction<Boolean, Call, Response> maker, Call call, String sent) {

        Made(Call call) {
            this((rest, made) -> made.make(rest), call, call.arguments().toString());
        }

        Response make(boolean rest) {
            return maker.apply(rest, call);
        }
    }

    /** One refusal raised: its case, the surface, what was sent, and the answer. */
    public record Raised(Case of, boolean rest, String sent, Answer answer) {

        /** For the reader of a red run. */
        public String describe() {
            return of.code() + " by " + of.verb() + " (" + of.what() + ") over "
                + answer.describe();
        }
    }

    /** Every case made on every surface it is written for, on the stage given. */
    public static List<Raised> raiseAll(Stage stage) {
        List<Raised> raised = new ArrayList<>();
        for (Case one : cases()) {
            Made made = one.staging().apply(stage);
            for (boolean rest : new boolean[] {false, true}) {
                if (rest ? one.overRest() : one.overMcp()) {
                    raised.add(new Raised(one, rest, made.sent(),
                        CatalogueWire.answer(made.make(rest), rest)));
                }
            }
        }
        return raised;
    }

    /** The cases, in the order of the shared table, then this service's own codes. */
    public static List<Case> cases() {
        List<Case> cases = new ArrayList<>();
        cases.add(rest("PAYLOAD_MALFORMED", CREATE, "a body that is no JSON object",
            CatalogueRefusals::notAnObject));
        cases.add(both("ADDRESS_MALFORMED", "read", "an address out of the grammar",
            stage -> made(new Call("read", Map.of(CatalogueWire.ADDRESS, "dispatch://"
                + SurfaceFixture.SCOPE + "/" + stage.selector() + "/" + CatalogueWire.MARKER)))));
        cases.add(both("ARGUMENT_UNKNOWN", QUERY, "an argument the call does not declare",
            stage -> made(on(stage, QUERY, Caller.CONSOLE).with("zz_unknown",
                CatalogueWire.MARKER))));
        cases.add(both("ARGUMENT_MISSING", CREATE, "a draft without its title",
            stage -> made(on(stage, CREATE, Caller.CONSOLE).with(CatalogueWire.FIELDS,
                Map.of(CatalogueWire.TEXT, CatalogueWire.MARKER)))));
        cases.add(both("ARGUMENT_INVALID", CLAIM, "a lease that is no duration",
            stage -> made(on(stage, CLAIM, Caller.EXECUTOR).with("duration",
                CatalogueWire.MARKER))));
        cases.add(rest("HEADER_INVALID", QUERY, "a surface header of another value",
            CatalogueRefusals::wrongSurface));
        cases.add(rest("VERB_NOT_CARRIED", "send", "a verb at an address that does not carry it",
            CatalogueRefusals::notCarried));
        cases.add(rest("ADDRESS_TRUNCATED", "update", "a write of a task at the address of its "
            + "collection", CatalogueRefusals::truncated));
        cases.add(both("CONFLICT_TOKEN_MISSING", WITHDRAW, "a fenced call without its token",
            stage -> made(on(stage, WITHDRAW, Caller.CONSOLE).without(CatalogueWire.TOKEN)
                .withField(CatalogueWire.REMARK, CatalogueWire.MARKER))));
        cases.add(both("CONFLICT_TOKEN_STALE", WITHDRAW, "a token the task does not hold",
            stage -> made(on(stage, WITHDRAW, Caller.CONSOLE).with(CatalogueWire.TOKEN,
                CatalogueWire.MARKER))));
        cases.add(both("CONFLICT_TOKEN_STALE", "conclude", "a token the instance does not hold",
            stage -> made(on(stage, "conclude", Caller.CONSOLE).with(CatalogueWire.TOKEN,
                CatalogueWire.MARKER))));
        cases.add(both("CLAIM_HELD", DELIVER, "a holder's call on a task another holds",
            CatalogueRefusals::heldByAnother));
        cases.add(both("CLAIM_HELD", "read_own_text", "a read of the text another holds",
            CatalogueRefusals::textHeldByAnother));
        cases.add(both("CLAIM_ABSENT", "release", "a holder's call on a task nobody holds",
            CatalogueRefusals::heldByNobody));
        cases.add(both("CLAIM_ABSENT", "release", "a holder's call after the lease lapsed",
            CatalogueRefusals::lapsed));
        cases.add(both("RECEIPT_WRONG", "renew", "a receipt that is not the holder's",
            stage -> made(stage.claimed(Caller.CONSOLE, Caller.EXECUTOR), "renew",
                target -> target.withReceipt(CatalogueWire.MARKER))));
        cases.add(both("TRANSITION_REFUSED", WITHDRAW, "a call on a closed task",
            CatalogueRefusals::onAClosedTask));
        cases.add(both("TRANSITION_REFUSED", ANNOTATE, "an addendum after the delivery",
            CatalogueRefusals::addendumAfterDelivery));
        cases.add(both("TRANSITION_REFUSED", "reference_attach", "a call on a closed instance",
            CatalogueRefusals::onAClosedInstance));
        cases.add(both("ROLE_INSUFFICIENT", WITHDRAW, "a call whose right the caller lacks",
            stage -> made(on(stage, WITHDRAW, Caller.EXECUTOR)
                .withField(CatalogueWire.REMARK, CatalogueWire.MARKER))));
        cases.add(both("ROLE_INSUFFICIENT", ANNOTATE, "an addendum by another than the sender",
            CatalogueRefusals::notTheSender));
        cases.add(both("SCOPE_READ_ONLY", CREATE, "a write by a muted member",
            stage -> made(on(stage, CREATE, Caller.MUTED).with(CatalogueWire.FIELDS,
                Map.of(CatalogueWire.TITLE, CatalogueWire.MARKER)))));
        cases.add(both("PAGE_SIZE_REJECTED", QUERY, "a page size outside its bounds",
            stage -> made(on(stage, QUERY, Caller.CONSOLE).with(PAGE_SIZE, 0)
                .with(APPARATUS, CatalogueWire.MARKER))));
        cases.add(both("CURSOR_FOREIGN", QUERY, "a cursor of another listing",
            CatalogueRefusals::foreignCursor));
        cases.add(both("CURSOR_MALFORMED", QUERY, "a cursor the service did not hand out",
            stage -> made(on(stage, QUERY, Caller.CONSOLE).with(AFTER, CatalogueWire.MARKER))));
        cases.add(both("SORT_UNDECLARED", QUERY, "a sort the listing does not declare",
            stage -> made(on(stage, QUERY, Caller.CONSOLE).with("sort", CatalogueWire.MARKER))));
        cases.add(both("NOT_FOUND", "read", "an address in a scope nobody declared",
            stage -> made(new Call("read", Map.of(CatalogueWire.ADDRESS, "dispatch://"
                + CatalogueWire.MARKER + "/" + stage.selector() + "/1.1")))));
        cases.add(both("CHILDREN_UNFINISHED", "conclude", "a closing with an unfinished task",
            stage -> made(CatalogueWire.call("conclude", stage.unfinished(stage.target("conclude",
                Caller.CONSOLE))).with("confirmation", CatalogueWire.MARKER))));
        cases.add(both("OPTION_UNOFFERED", "answer", "an answer naming no option offered",
            CatalogueRefusals::unoffered));
        cases.add(both("DEFERRAL_PENDING", CLAIM, "a claim before the deferral passed",
            CatalogueRefusals::deferred));
        cases.add(both("IDEMPOTENCY_KEY_REUSED", CREATE, "a key spent on other arguments",
            CatalogueRefusals::keySpent));
        cases.add(both("SCOPE_LOCKED", CREATE, "a write in a locked scope",
            stage -> elsewhere(stage, SurfaceFixture.LOCKED_SCOPE)));
        cases.add(both("SCOPE_KIND_UNSUPPORTED", CREATE, "a call in a private scope",
            stage -> elsewhere(stage, SurfaceFixture.PRIVATE_SCOPE)));
        cases.add(both("ARGUMENT_INVALID", DEFINE, "a field of a type the build does not carry",
            stage -> made(on(stage, DEFINE, Caller.CONSOLE).withField("schema",
                List.of(Map.of("name", "amount", "type", CatalogueWire.MARKER))))));
        cases.add(both("TRANSITION_REFUSED", ACTIVATE, "an activation of the version in force",
            CatalogueRefusals::versionInForce));
        return cases;
    }

    // =======================================================================
    // The cases that stage more than one call
    // =======================================================================

    private static Made notAnObject(Stage stage) {
        stage.as(Caller.CONSOLE);
        String body = "[\"" + CatalogueWire.MARKER + "\"]";
        return raw(rest -> given().contentType(ContentType.JSON).body(body)
            .post("/api/" + SurfaceFixture.SCOPE + "/" + stage.selector()), body);
    }

    private static Made wrongSurface(Stage stage) {
        stage.as(Caller.CONSOLE);
        return raw(rest -> given().header("Kumbuka-Surface", CatalogueWire.MARKER)
            .get("/api/" + SurfaceFixture.SCOPE + "/" + stage.selector()), CatalogueWire.MARKER);
    }

    private static Made notCarried(Stage stage) {
        stage.as(Caller.CONSOLE);
        return raw(rest -> given().contentType(ContentType.JSON)
            .queryParam(CatalogueWire.REMARK, CatalogueWire.MARKER)
            .post("/api/" + SurfaceFixture.SCOPE + "/" + stage.selector() + ":send"),
            CatalogueWire.MARKER);
    }

    private static Made truncated(Stage stage) {
        stage.as(Caller.CONSOLE);
        return raw(rest -> given().contentType(ContentType.JSON)
            .body(Map.of(CatalogueWire.FIELDS, Map.of(CatalogueWire.TEXT, CatalogueWire.MARKER)))
            .patch("/api/" + SurfaceFixture.SCOPE + "/" + stage.selector()),
            CatalogueWire.MARKER);
    }

    private static Made heldByAnother(Stage stage) {
        Target held = stage.claimed(Caller.CONSOLE, Caller.OTHER_EXECUTOR);
        stage.as(Caller.EXECUTOR);
        return made(CatalogueWire.call(DELIVER, held.withReceipt(CatalogueWire.MARKER))
            .with(CatalogueWire.FIELDS, Map.of(CatalogueWire.TEXT, CatalogueWire.MARKER)));
    }

    private static Made textHeldByAnother(Stage stage) {
        Target held = stage.claimed(Caller.CONSOLE, Caller.OTHER_EXECUTOR);
        stage.as(Caller.EXECUTOR);
        return made(CatalogueWire.call("read_own_text", held));
    }

    private static Made heldByNobody(Stage stage) {
        Target sent = stage.target(CLAIM, Caller.EXECUTOR);
        return made(CatalogueWire.call("release", sent.withReceipt(CatalogueWire.MARKER))
            .withField(CatalogueWire.REMARK, CatalogueWire.MARKER));
    }

    private static Made lapsed(Stage stage) {
        Target held = stage.claimed(Caller.CONSOLE, Caller.EXECUTOR);
        PlatformFixture.run("UPDATE dispatch.lease SET expires_at = now() - interval '1 minute' "
            + "WHERE holding_id IN (SELECT id FROM dispatch.holding WHERE task_id = "
            + TaskWire.taskId(held.task()) + ")");
        return made(CatalogueWire.call("release", held)
            .withField(CatalogueWire.REMARK, CatalogueWire.MARKER));
    }

    private static Made onAClosedTask(Stage stage) {
        Target closed = stage.target("relate", Caller.CONSOLE);
        return made(CatalogueWire.call(WITHDRAW, closed)
            .withField(CatalogueWire.REMARK, CatalogueWire.MARKER));
    }

    private static Made addendumAfterDelivery(Stage stage) {
        Target delivered = stage.target("accept", Caller.CONSOLE);
        return made(CatalogueWire.call(ANNOTATE, delivered).with(CatalogueWire.FIELDS,
            Map.of(CatalogueWire.PART, CatalogueWire.DISPATCH, CatalogueWire.TEXT,
                CatalogueWire.MARKER)));
    }

    private static Made onAClosedInstance(Stage stage) {
        Target running = stage.target("instance_withdraw", Caller.CONSOLE);
        stage.moved("instance_withdraw", running);
        return made(CatalogueWire.call("reference_attach", running).with(CatalogueWire.FIELDS,
            Map.of("kind", "item", "value", CatalogueWire.MARKER)));
    }

    private static Made notTheSender(Stage stage) {
        Target held = stage.claimed(Caller.CONSOLE, Caller.EXECUTOR);
        stage.as(Caller.OTHER_CONSOLE);
        return made(CatalogueWire.call(ANNOTATE, held).with(CatalogueWire.FIELDS,
            Map.of(CatalogueWire.PART, CatalogueWire.DISPATCH, CatalogueWire.TEXT,
                CatalogueWire.MARKER)));
    }

    /**
     * {@code activate} of the version the stage planted, which the fill of
     * the marks puts in force at the first call that asks for it (REA-0026
     * D17, D27): a version that is in force enters force no second time.
     */
    private static Made versionInForce(Stage stage) {
        Target drafted = stage.target(ACTIVATE, Caller.CONSOLE);
        return made(CatalogueWire.call(ACTIVATE, drafted.withVersion(1)));
    }

    private static Made foreignCursor(Stage stage) {
        Call first = on(stage, QUERY, Caller.CONSOLE).with(PAGE_SIZE, 1);
        String cursor = String.valueOf(InstanceWire.answer(CatalogueWire.mcp(first))
            .get("next_cursor"));
        return made(first.with(AFTER, cursor).with("sort", "created_at")
            .with(APPARATUS, CatalogueWire.MARKER));
    }

    private static Made unoffered(Stage stage) {
        Target asked = stage.target("answer", Caller.CONSOLE);
        return made(CatalogueWire.call("answer", asked).with(CatalogueWire.FIELDS,
            Map.of("outcome", "answered", "answers", List.of(Map.of("question", "q1",
                "options", List.of(CatalogueWire.MARKER))))));
    }

    private static Made deferred(Stage stage) {
        Target held = stage.claimed(Caller.CONSOLE, Caller.EXECUTOR);
        stage.moved("defer", held);
        stage.as(Caller.OTHER_EXECUTOR);
        return made(CatalogueWire.call(CLAIM, held).with("idempotency_key", stage.freshKey()));
    }

    private static Made keySpent(Stage stage) {
        Call keyed = on(stage, CREATE, Caller.CONSOLE).with("idempotency_key", stage.freshKey());
        InstanceWire.answer(CatalogueWire.mcp(keyed));
        return made(keyed.with(CatalogueWire.FIELDS, Map.of(CatalogueWire.TITLE,
            "another title")));
    }

    private static Made elsewhere(Stage stage, String scope) {
        stage.as(Caller.CONSOLE);
        return made(new Call(CREATE, Map.of(CatalogueWire.SCOPE, scope,
            CatalogueWire.SELECTOR, SurfaceFixture.SELECTOR,
            CatalogueWire.FIELDS, Map.of(CatalogueWire.TITLE, CatalogueWire.MARKER))));
    }

    // =======================================================================

    /** The call of the catalogue staged for the caller given, by its arguments. */
    private static Call on(Stage stage, String verb, Caller caller) {
        return CatalogueWire.call(verb, stage.target(verb, caller));
    }

    private static Made made(Call call) {
        return new Made(call);
    }

    private static Made made(Target at, String verb, Function<Target, Target> changed) {
        return made(CatalogueWire.call(verb, changed.apply(at)));
    }

    private static Made raw(Function<Boolean, Response> request, String sent) {
        return new Made((rest, ignored) -> request.apply(rest), new Call("raw", Map.of()), sent);
    }

    private static Case both(String code, String verb, String what, Function<Stage, Made> staging) {
        return new Case(code, verb, what, true, true, staging);
    }

    private static Case rest(String code, String verb, String what, Function<Stage, Made> staging) {
        return new Case(code, verb, what, false, true, staging);
    }

    private static Map<String, String> unraised() {
        Map<String, String> unraised = new LinkedHashMap<>();
        unraised.put("VALUE_UNDECLARED", "not a code of this service: a value outside the "
            + "scope's vocabulary, a tag the platform does not declare or a value outside an "
            + "enumeration, is ARGUMENT_INVALID with its path in data.offenders");
        unraised.put("PREDICATE_UNKNOWN", "not a code of this service: a filter of query on a "
            + "field no version declares is ARGUMENT_UNKNOWN with the declared fields in "
            + "data.accepts");
        unraised.put("ADDRESS_OCCUPIED", "not a code of this service: no call names the "
            + "address of what it creates; the service allocates every number");
        unraised.put("PROCESS_RULE_VIOLATED", "not a code of this service: it carries no "
            + "process rule of an instance beside the permission of a call");
        unraised.put("ACTOR_DELEGATED", "not a code of this service: the one call reserved for "
            + "a person, activate, refuses an identity its token does not name human as "
            + "ROLE_INSUFFICIENT (REA-0026 D29)");
        unraised.put("DRAW_EMPTY", "not a code of this service: the draw left the surface with "
            + "claim_next, and claim takes the task its address names");
        unraised.put("SELECTOR_UNDECLARED", "no call raises it: a selector the scope does not "
            + "declare is resolved with the address on the store line and answers NOT_FOUND, as "
            + "an absent object does");
        unraised.put("SELECTOR_WITHDRAWN", "no call raises it: the store line keeps no "
            + "withdrawal of a selector");
        unraised.put("ROOT_UNSENT", "no call raises it: the bracket rule it states left with "
            + "the old kernel; a task joins an instance, and create in a closed one is "
            + "TRANSITION_REFUSED");
        unraised.put("ROOT_CLOSED", "no call raises it, for the same reason as ROOT_UNSENT");
        unraised.put("CHILDREN_PRESENT", "no call raises it: delete takes a draft task, and no "
            + "task stands under another");
        unraised.put("UNEXPECTED_FAILURE", "no rule a caller can break raises it; it is observed "
            + "in PlantedFailureIT, under a failure the test plants");
        return java.util.Collections.unmodifiableMap(unraised);
    }
}
