/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.contract;

import ai.kumbuka.dispatch.surface.Mcp;
import ai.kumbuka.dispatch.surface.ReadWire;
import ai.kumbuka.dispatch.surface.SurfaceFixture;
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

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * JSON {@code null} on an argument is the argument not sent (DEC-0043 R17):
 * every call made once with {@code null} and once without the argument
 * answers alike, on the assistant surface and on REST.
 *
 * <p>Two halves. The first walks the thirty-nine calls of the catalogue and
 * every argument each takes from the table of {@link TargetSurface} -- the
 * expectation is written by hand from the catalogue of REA-0010 and its
 * decisions, never read from the declaration -- and compares the two answers
 * byte for byte, as the identity that holds both realm roles, whom every call
 * admits. The calls are aimed where nothing can be written, at a task
 * or an instance that does not exist or a scope that does not, so the two
 * answers can be equal at all; what they prove is that a {@code null} passes
 * the checks of the arguments exactly as an absence does: a required one is
 * refused as missing either way, and an optional one goes on to the same
 * refusal of the address. The second half shows the fallback is taken where it
 * matters: a listing, a claim's lease and a draft that starts an instance,
 * each with the arguments {@code null} and left out, on a planted selector.
 *
 * <p>REST carries arguments in the body only on POST and PATCH; a query
 * string, a path or a header cannot carry a {@code null}, so the calls reached
 * by GET and DELETE, and the arguments REST takes from the path ({@code
 * scope}, {@code selector}, {@code address}) or a header ({@code
 * conflict_token} as {@code If-Match}, an idempotency key as {@code
 * Idempotency-Key}), are compared on the assistant surface alone.
 *
 * <p>RED STATE, observed 2026-10-15: with the line in {@code CallPayload}
 * that drops a {@code null} removed, this turns red on every call over MCP,
 * each for the undeclared name sent as {@code null}, which is then refused as
 * {@code ARGUMENT_UNKNOWN} where its absence goes on to the refusal of the
 * address.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class NullIsAbsentIT {

    /** A scope nobody is a member of. */
    private static final String NO_SCOPE = "zz-no-such-scope";

    private static final String FIELDS = "fields";
    private static final String SCOPE = "scope";
    private static final String SELECTOR = "selector";
    private static final String ADDRESS = "address";
    private static final String TOKEN = "conflict_token";
    private static final String UNDECLARED = "zz_undeclared";
    private static final String LEASE_END = "lease_expires_at";
    private static final String KEY = "idempotency_key";

    /** The calls that take the address of an instance, not of a task (D39, D32, D12). */
    private static final List<String> ON_AN_INSTANCE = List.of("conclude", "instance_withdraw",
        "reference_attach", "reference_detach", "read_trace");

    /** The calls REST reaches by GET or DELETE: no body. */
    private static final List<String> WITHOUT_A_BODY = List.of("read", "read_text",
        "read_own_text", "read_free_fields", "read_trace", "query", "read_definition", "delete",
        "read_appendices");

    /**
     * The optional arguments a complete call leaves out, since each excludes
     * another it carries: a parent beside the trigger and references of the
     * short form (D30), a filter of instances in a listing of tasks, an
     * addendum to an answer beside one to a criterion, a path cleared beside
     * its value, and a cursor no listing handed out. Each is still compared,
     * sent as {@code null} against left out.
     */
    private static final List<String> LEFT_OUT = List.of("query.reference",
        "query.reference_kind", "query.fields", "query.after", "read_trace.after",
        "read_appendices.after", "annotate.fields.question", "update.clear", "create.parent");

    /** The calls REST makes on the collection of a selector. */
    private static final List<String> ON_THE_COLLECTION = List.of("create", "start", "define",
        "activate");

    @Inject TestIdentityAssociation identity;

    private String selector;

    @BeforeEach
    void stage() {
        selector = ConformanceStage.plant(identity, "null-is-absent");
    }

    // =======================================================================
    // Every call, every argument: null and absent answer alike
    // =======================================================================

    @Test
    void every_argument_sent_as_null_answers_as_the_argument_left_out_on_both_surfaces() {
        assertThat(TargetSurface.ARGUMENTS.keySet()).as("the thirty-nine calls of the catalogue")
            .containsExactlyInAnyOrderElementsOf(TargetSurface.REST);
        SurfaceFixture.asBoth(identity);
        List<String> differing = new ArrayList<>();
        List<String> notAimed = new ArrayList<>();
        for (Map.Entry<String, TargetSurface.Arguments> call : TargetSurface.ARGUMENTS.entrySet()) {
            String verb = call.getKey();
            String reason = Mcp.reason(Mcp.call("dispatch_" + verb, complete(verb)));
            if (!"NOT_FOUND".equals(reason)) {
                notAimed.add(verb + " answers " + reason);
            }
            for (String name : call.getValue().top()) {
                compare(verb, name, false, differing);
            }
            for (String name : call.getValue().fields()) {
                compare(verb, name, true, differing);
            }
            compare(verb, UNDECLARED, false, differing);
            if (!call.getValue().fields().isEmpty()) {
                compare(verb, UNDECLARED, true, differing);
                compareFieldsObject(verb, differing);
            }
        }
        assertThat(notAimed).as("every complete call passes its arguments and goes on to the "
            + "refusal of its address, so null and absent are compared where it matters")
            .isEmpty();
        assertThat(differing).as("calls whose answer differs between null and absent")
            .isEmpty();
    }

    private void compare(String verb, String name, boolean underFields, List<String> differing) {
        Map<String, Object> absent = complete(verb);
        Map<String, Object> nulled = complete(verb);
        if (underFields) {
            fieldsOf(nulled).put(name, null);
            fieldsOf(absent).remove(name);
        } else {
            nulled.put(name, null);
            absent.remove(name);
        }
        String where = verb + (underFields ? " fields." : " ") + name;
        differ(where + " over MCP", mcp(verb, absent), mcp(verb, nulled), differing);
        if (!WITHOUT_A_BODY.contains(verb) && (underFields || inTheBody(name))) {
            differ(where + " over REST", rest(verb, absent), rest(verb, nulled), differing);
        }
    }

    private void compareFieldsObject(String verb, List<String> differing) {
        Map<String, Object> absent = complete(verb);
        absent.remove(FIELDS);
        Map<String, Object> nulled = complete(verb);
        nulled.put(FIELDS, null);
        differ(verb + " fields over MCP", mcp(verb, absent), mcp(verb, nulled), differing);
    }

    private static void differ(String where, String absent, String nulled,
                               List<String> differing) {
        if (!absent.equals(nulled)) {
            differing.add(where + ": " + absent + " / " + nulled);
        }
    }

    // =======================================================================
    // The fallback is taken: a listing, a lease, a draft
    // =======================================================================

    @Test
    void a_listing_with_every_optional_argument_null_is_the_listing_with_none() {
        ReadWire.sent(selector, ConformanceStage.address(ConformanceStage.started(selector)),
            Map.of(ConformanceStage.TITLE, "listed"));
        Map<String, Object> plain = collection(ConformanceStage.SCOPE);
        Map<String, Object> nulled = collection(ConformanceStage.SCOPE);
        for (String name : TargetSurface.ARGUMENTS.get("query").top()) {
            nulled.putIfAbsent(name, null);
        }
        Response withNulls = Mcp.call("dispatch_query", nulled);
        assertThat((List<?>) Mcp.answer(withNulls).get("objects")).as("the task is listed")
            .hasSize(1);
        assertThat(withNulls.asString()).isEqualTo(Mcp.call("dispatch_query", plain).asString());
    }

    @Test
    void a_claim_with_a_null_duration_holds_for_the_fallback_of_thirty_minutes() {
        Map<String, Object> instance = ConformanceStage.started(selector);
        String first = ConformanceStage.address(ConformanceStage.sent(selector, instance,
            "first"));
        String second = ConformanceStage.address(ConformanceStage.sent(selector, instance,
            "second"));
        SurfaceFixture.asExecutor(identity);

        Map<String, Object> nulled = new LinkedHashMap<>();
        nulled.put(ADDRESS, first);
        nulled.put("duration", null);
        nulled.put(KEY, null);
        Instant before = Instant.now();
        Map<String, Object> withNull = Mcp.answer(Mcp.call(ConformanceStage.CLAIM, nulled));
        Map<String, Object> without = ConformanceStage.claimed(second);

        Duration held = Duration.between(before, Instant.parse(Mcp.field(withNull, LEASE_END)));
        assertThat(held).isBetween(Duration.ofMinutes(29), Duration.ofMinutes(31));
        assertThat(Duration.between(Instant.parse(Mcp.field(withNull, LEASE_END)),
                Instant.parse(Mcp.field(without, LEASE_END))).abs())
            .isLessThan(Duration.ofMinutes(1));
    }

    @Test
    void a_draft_created_with_its_optional_arguments_null_is_the_draft_created_without() {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put(ConformanceStage.TITLE, "a draft");
        for (String name : TargetSurface.ARGUMENTS.get("create").fields()) {
            fields.putIfAbsent(name, null);
        }
        Map<String, Object> nulled = collection(ConformanceStage.SCOPE);
        nulled.put("parent", null);
        nulled.put(KEY, null);
        nulled.put(FIELDS, fields);

        Map<String, Object> withNull = Mcp.answer(Mcp.call(TaskWire.CREATE, nulled));
        Map<String, Object> without = Mcp.answer(Mcp.call(TaskWire.CREATE,
            with(collection(ConformanceStage.SCOPE), FIELDS,
                Map.of(ConformanceStage.TITLE, "a draft"))));

        assertThat(withoutItsPlace(ReadWire.head(ConformanceStage.address(withNull))))
            .as("without a parent, each starts an instance and is its first task, alike")
            .isEqualTo(withoutItsPlace(ReadWire.head(ConformanceStage.address(without))));
        assertThat(ConformanceStage.address(withNull)).as("the first task of its instance (D24)")
            .endsWith(".1");
    }

    // -----------------------------------------------------------------------

    /**
     * A complete call aimed where nothing can be written: a task or an
     * instance that does not exist in the probing scope for the calls on an
     * object, a scope nobody belongs to for the calls on a selector.
     */
    private Map<String, Object> complete(String verb) {
        TargetSurface.Arguments declared = TargetSurface.ARGUMENTS.get(verb);
        Map<String, Object> call = new LinkedHashMap<>();
        for (String name : declared.top()) {
            if (!LEFT_OUT.contains(verb + "." + name)) {
                call.put(name, valueFor(verb, name));
            }
        }
        if (!declared.fields().isEmpty()) {
            Map<String, Object> fields = new LinkedHashMap<>();
            for (String name : declared.fields()) {
                if (!LEFT_OUT.contains(verb + "." + FIELDS + "." + name)) {
                    fields.put(name, valueFor(verb, FIELDS + "." + name));
                }
            }
            call.put(FIELDS, fields);
        }
        return call;
    }

    private Object valueFor(String verb, String name) {
        return switch (name) {
            case SCOPE -> NO_SCOPE;
            case SELECTOR -> selector;
            case ADDRESS -> address(verb);
            case "parent" -> "dispatch://" + NO_SCOPE + "/" + selector + "/999999";
            case TOKEN -> "2026-01-01T00:00:00.000001Z";
            case "receipt", "confirmation", KEY, "after" -> "x";
            case "duration" -> "PT1H";
            case "part" -> "dispatch";
            case "page_size" -> 10;
            case "sort" -> "id";
            case "direction" -> "asc";
            case "object" -> "task";
            case "state" -> "open";
            case "version" -> 1;
            case FIELDS, "fields.values", "fields.free_fields" -> Map.of("amount", 1);
            default -> fieldValue(verb, name);
        };
    }

    /** The value of an argument under {@code fields}, or of a filter, by its form. */
    private static Object fieldValue(String verb, String name) {
        return switch (name) {
            case "fields.not_before" -> "2030-01-01T00:00:00Z";
            case "fields.reason" -> "external";
            case "fields.questions" -> List.of(Map.of("id", "q1", "text", "Which?",
                "selection", "none", "required", true));
            case "fields.human_required" -> false;
            case "fields.outcome" -> "answer".equals(verb) ? "declined" : ReadWire.LABEL;
            case "fields.answers" -> List.of();
            case "fields.verdict", "verdict" -> "green";
            case "fields.criteria" -> "deliver".equals(verb)
                ? List.of(Map.of("criterion", "c1", "status", "met")) : List.of("a criterion");
            case "fields.items", "fields.references" -> List.of("an-object");
            case "fields.kind", "reference_kind" -> "item";
            case "fields.part" -> "dispatch";
            case "fields.criterion" -> "c1";
            case "fields.curated_in", "fields.concerns" ->
                "dispatch://" + ConformanceStage.SCOPE + "/a/1.1";
            case "bracket" -> "1";
            case "fields.activity", "activity" -> "review";
            case "fields.apparatus", "apparatus" -> "code";
            case "tag", "fields.tag" -> "component:probe";
            case "fields.due_date", "due_until" -> "2031-03-04";
            case "overdue" -> "true";
            case "fields.verdict_required", "fields.outcome_required" -> false;
            case "fields.outcome_labels", "fields.schema", "fields.enumerations",
                 "fields.activities", "fields.start_contract" -> List.of();
            default -> "a value";
        };
    }

    /**
     * The address a call names: an instance or a task no call made, under the
     * planted selector of the probing scope, and for the filter of a listing
     * one under the scope the listing names.
     */
    private String address(String verb) {
        if ("query".equals(verb)) {
            return "dispatch://" + NO_SCOPE + "/" + selector + "/999999.1";
        }
        return ON_AN_INSTANCE.contains(verb) ? instanceNowhere()
            : ConformanceStage.nowhere(selector);
    }

    /** An instance no call started, under the planted selector of the probing scope. */
    private String instanceNowhere() {
        String task = ConformanceStage.nowhere(selector);
        return task.substring(0, task.lastIndexOf('.'));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> fieldsOf(Map<String, Object> call) {
        Map<String, Object> fields = new LinkedHashMap<>((Map<String, Object>) call.get(FIELDS));
        call.put(FIELDS, fields);
        return fields;
    }

    /**
     * Whether REST carries a top-level argument in its body: not
     * what the path names, nor what travels in a header.
     */
    private static boolean inTheBody(String name) {
        return !List.of(SCOPE, SELECTOR, ADDRESS, TOKEN, KEY).contains(name);
    }

    private static String mcp(String verb, Map<String, Object> call) {
        return Mcp.call("dispatch_" + verb, call).asString();
    }

    /** The call over REST: the path from the target, the token in If-Match, the rest in the body. */
    private String rest(String verb, Map<String, Object> call) {
        Map<String, Object> body = new LinkedHashMap<>(call);
        String path;
        if (ON_THE_COLLECTION.contains(verb)) {
            body.remove(SCOPE);
            body.remove(SELECTOR);
            path = "/api/" + NO_SCOPE + "/" + selector + ("create".equals(verb) ? "" : ":" + verb);
        } else {
            path = ConformanceStage.path(String.valueOf(body.remove(ADDRESS)))
                + ("update".equals(verb) ? "" : ":" + verb);
        }
        var request = given().contentType(ContentType.JSON);
        body.remove(KEY);
        Object token = body.remove(TOKEN);
        if (token != null) {
            request = request.header("If-Match", "\"" + token + "\"");
        }
        request = request.body(body);
        return ("update".equals(verb) ? request.patch(path) : request.post(path)).asString();
    }

    private Map<String, Object> collection(String scope) {
        Map<String, Object> call = new LinkedHashMap<>();
        call.put(SCOPE, scope);
        call.put(SELECTOR, selector);
        return call;
    }

    private static Map<String, Object> with(Map<String, Object> call, String name, Object value) {
        Map<String, Object> more = new LinkedHashMap<>(call);
        more.put(name, value);
        return more;
    }

    /** The head of a task, without the number of the instance it was given. */
    private static Map<String, Object> withoutItsPlace(Map<String, Object> answer) {
        Map<String, Object> fields = new LinkedHashMap<>(ReadWire.fields(answer));
        fields.remove("number");
        return fields;
    }
}
