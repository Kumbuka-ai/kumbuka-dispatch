/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import org.jspecify.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;

/**
 * The thirty-seven calls of the catalogue of REA-0010 and the two of the
 * versions of the type of a selector of REA-0026 (D28), each with a request of
 * the form its call takes, on both surfaces: what the tests that hold a
 * statement for every call share.
 *
 * <p>Written here, not read from the declaration or the routes of the
 * service, because those are what the tests that use it check: the name of
 * each call, whether it reads (the six permissions {@code instance.read*} of
 * the catalogue are the reads, every other permission writes), what it is
 * made on (a selector in a scope, a task or an instance), its REST route
 * (the plain method on what the path names, or a custom method in colon
 * notation), and the smallest set of arguments that passes the form check of
 * the call. Whether that set reaches the call is not assumed: a test that
 * meets a form refusal where it expects the call's next check fails, and
 * names the call.
 *
 * <p>Each request is made on an object that may or may not be there: the
 * statements the users of this hold are decided before an object is looked
 * at (the form, the scope, a fault below the adapter).
 */
public final class ProbeCatalogue {

    /** The member of the assistant surface's answer that carries what REST puts in the body. */
    private static final String STRUCTURED = "result.structuredContent";

    /** The header that names the assistant's vocabulary on REST (C14.4). */
    public static final String SURFACE_HEADER = "Kumbuka-Surface";

    /** The value of {@link #SURFACE_HEADER} that names the assistant's vocabulary. */
    public static final String ASSISTANT = "assistant";

    private static final String PREFIX = "dispatch_";
    private static final String SCHEME = "dispatch://";
    private static final String POST = "POST";
    private static final String GET = "GET";
    private static final String ADDRESS = "address";
    private static final String TOKEN = "conflict_token";
    private static final String RECEIPT = "receipt";
    private static final String REMARK = "remark";
    private static final String TEXT = "text";
    private static final String TITLE = "title";
    private static final String PART = "part";
    private static final String TAG = "tag";
    private static final String KIND = "kind";
    private static final String VALUE = "value";
    private static final String CURATED_IN = "curated_in";

    /** A conflict token and a receipt of the right form, which no object holds. */
    private static final String SOME_TOKEN = "1";
    private static final String SOME_RECEIPT = "00000000-0000-0000-0000-00000000beef";

    /** The number of the instance and of the task a request is made on. */
    public static final String INSTANCE_NUMBER = "907";
    public static final String TASK_ID = INSTANCE_NUMBER + ".1";

    private ProbeCatalogue() {
    }

    /** What a call is made on. */
    public enum Target {
        /** {@code scope} and {@code selector}; on REST the collection path. */
        COLLECTION,
        /** The complete address of a task; on REST its path. */
        TASK,
        /** The complete address of an instance; on REST its path. */
        INSTANCE
    }

    /**
     * One call of the catalogue.
     *
     * @param name   the call's name on REST; on the assistant surface it carries {@code dispatch_}
     * @param reads  whether it reads and writes nothing
     * @param target what it is made on
     * @param method its HTTP method
     * @param colon  its custom method after the path, or null for the plain method
     * @param top    its arguments at the top level, beside the target and the conflict token
     * @param token  whether it takes the conflict token
     * @param fields its arguments under {@code fields}; empty where it takes none
     */
    public record Call(String name, boolean reads, Target target, String method,
                       @Nullable String colon, Map<String, Object> top, boolean token,
                       Map<String, Object> fields) {

        /** The call's name on the assistant surface. */
        public String tool() {
            return PREFIX + name;
        }

        /** Whether its REST route carries a body. */
        public boolean takesABody() {
            return POST.equals(method) || "PATCH".equals(method);
        }
    }

    /** The calls of the catalogue, in its order: thirty-nine. */
    public static List<Call> all() {
        return CALLS;
    }

    /** The calls of the catalogue that write: every one but the reads. */
    public static List<Call> writes() {
        return CALLS.stream().filter(call -> !call.reads()).toList();
    }

    /** The calls of the catalogue that read. */
    public static List<Call> reads() {
        return CALLS.stream().filter(Call::reads).toList();
    }

    private static final List<Call> CALLS = List.of(
        holder("send", Map.of(), true, Map.of()),
        holder("claim", Map.of(), false, Map.of()),
        holder("release", Map.of(RECEIPT, SOME_RECEIPT), false, Map.of()),
        holder("defer", Map.of(RECEIPT, SOME_RECEIPT), true,
            Map.of("not_before", "2031-01-01T00:00:00Z")),
        holder("renew", Map.of(RECEIPT, SOME_RECEIPT), true, Map.of()),
        holder("ask", Map.of(RECEIPT, SOME_RECEIPT), true, Map.of("questions", List.of(Map.of(
            "id", "q1", TEXT, "Which one?", "selection", "one", "required", true,
            "free_text", "not_allowed",
            "options", List.of(Map.of("id", "a", "label", "A"),
                Map.of("id", "b", "label", "B")))))),
        holder("hold", Map.of(RECEIPT, SOME_RECEIPT), true, Map.of("reason", "external")),
        holder("resume", Map.of(RECEIPT, SOME_RECEIPT), true, Map.of()),
        holder("deliver", Map.of(RECEIPT, SOME_RECEIPT), true, Map.of(TEXT, "the return")),
        holder("fail", Map.of(RECEIPT, SOME_RECEIPT), true, Map.of(REMARK, "a remark")),
        holder("answer", Map.of(), true, Map.of("outcome", "declined")),
        holder("rework", Map.of(), true, Map.of(REMARK, "a remark")),
        holder("accept", Map.of(), true, Map.of()),
        holder("reject", Map.of(), true, Map.of(REMARK, "a remark")),
        holder("withdraw", Map.of(), true, Map.of()),
        new Call("start", false, Target.COLLECTION, POST, "start", Map.of(), false,
            Map.of(TITLE, "an instance")),
        closing("conclude"),
        closing("instance_withdraw"),
        new Call("reference_attach", false, Target.INSTANCE, POST, "reference_attach",
            Map.of(), false, Map.of(KIND, "reference", VALUE, "https://example.org/a")),
        new Call("reference_detach", false, Target.INSTANCE, POST, "reference_detach",
            Map.of(), false, Map.of(KIND, "reference", VALUE, "https://example.org/a")),
        new Call("create", false, Target.COLLECTION, POST, null, Map.of(), false,
            Map.of(TITLE, "a task")),
        new Call("update", false, Target.TASK, "PATCH", null, Map.of(), true,
            Map.of(TITLE, "another title")),
        new Call("delete", false, Target.TASK, "DELETE", null, Map.of(), true, Map.of()),
        holder("annotate", Map.of(), true, Map.of(PART, "dispatch", TEXT, "an addendum")),
        holder("relate", Map.of(), true, Map.of(CURATED_IN, "the second task of the instance")),
        holder("unrelate", Map.of(), true, Map.of()),
        holder("tag_attach", Map.of(), false, Map.of(TAG, "probe-tag")),
        holder("tag_detach", Map.of(), false, Map.of(TAG, "probe-tag")),
        holder("appendix_attach", Map.of(), false, Map.of(TITLE, "an appendix",
            "body", "a record")),
        new Call("read", true, Target.TASK, GET, null, Map.of(), false, Map.of()),
        new Call("query", true, Target.COLLECTION, GET, null, Map.of("object", "instance"), false,
            Map.of()),
        new Call("read_trace", true, Target.INSTANCE, GET, "read_trace", Map.of(), false,
            Map.of()),
        new Call("read_definition", true, Target.COLLECTION, GET, "read_definition", Map.of(),
            false, Map.of()),
        new Call("read_free_fields", true, Target.TASK, GET, "read_free_fields", Map.of(),
            false, Map.of()),
        new Call("read_text", true, Target.TASK, GET, "read_text", Map.of(PART, "dispatch"),
            false, Map.of()),
        new Call("read_own_text", true, Target.TASK, GET, "read_own_text",
            Map.of(PART, "dispatch"), false, Map.of()),
        new Call("read_appendices", true, Target.TASK, GET, "read_appendices", Map.of(),
            false, Map.of()),
        new Call("define", false, Target.COLLECTION, POST, "define", Map.of(), false,
            Map.of("verdict_required", false, "outcome_required", false)),
        new Call("activate", false, Target.COLLECTION, POST, "activate", Map.of("version", 1),
            false, Map.of()));

    /** A custom method on a task, by POST. */
    private static Call holder(String name, Map<String, Object> top, boolean token,
                               Map<String, Object> fields) {
        return new Call(name, false, Target.TASK, POST, name, top, token, fields);
    }

    /** One of the two closings of an instance. */
    private static Call closing(String name) {
        return new Call(name, false, Target.INSTANCE, POST, name, Map.of(), true,
            Map.of(TEXT, "the return"));
    }

    // -----------------------------------------------------------------------
    // The requests
    // -----------------------------------------------------------------------

    /** The complete address of the task a call is made on, in a scope and a selector. */
    public static String taskAddress(String scope, String selector) {
        return SCHEME + scope + "/" + selector + "/" + TASK_ID;
    }

    /** The complete address of the instance a call is made on. */
    public static String instanceAddress(String scope, String selector) {
        return SCHEME + scope + "/" + selector + "/" + INSTANCE_NUMBER;
    }

    /**
     * The arguments of a call on the assistant surface, in a scope and a
     * selector: the target, the conflict token where the call takes one, its
     * own arguments, and its fields where it takes any.
     */
    public static Map<String, Object> arguments(Call call, String scope, String selector) {
        Map<String, Object> arguments = new LinkedHashMap<>();
        switch (call.target()) {
            case COLLECTION -> {
                arguments.put("scope", scope);
                arguments.put("selector", selector);
            }
            case TASK -> arguments.put(ADDRESS, taskAddress(scope, selector));
            case INSTANCE -> arguments.put(ADDRESS, instanceAddress(scope, selector));
        }
        if (call.token()) {
            arguments.put(TOKEN, SOME_TOKEN);
        }
        arguments.putAll(call.top());
        if (!call.fields().isEmpty()) {
            arguments.put(InstanceWire.FIELDS, fields(call, scope, selector));
        }
        return arguments;
    }

    /** The fields of a call; the task {@code relate} names is an address in the same selector. */
    private static Map<String, Object> fields(Call call, String scope, String selector) {
        Map<String, Object> fields = new LinkedHashMap<>(call.fields());
        fields.computeIfPresent(CURATED_IN, (name, value) ->
            SCHEME + scope + "/" + selector + "/" + INSTANCE_NUMBER + ".2");
        return fields;
    }

    /** The call made on the assistant surface, as the current test identity. */
    public static Response mcp(Call call, String scope, String selector) {
        return Mcp.call(call.tool(), arguments(call, scope, selector));
    }

    /** The REST path of a call in a scope and a selector, its custom method included. */
    public static String path(Call call, String scope, String selector) {
        String base = "/api/" + scope + "/" + selector;
        String at = switch (call.target()) {
            case COLLECTION -> base;
            case TASK -> base + "/" + TASK_ID;
            case INSTANCE -> base + "/" + INSTANCE_NUMBER;
        };
        return call.colon() == null ? at : at + ":" + call.colon();
    }

    /**
     * The REST request of a call: its route, the conflict token as {@code
     * If-Match}, its own arguments in the query of a GET and in the body
     * otherwise, and its fields in the body.
     */
    public static RequestSpecification restRequest(Call call, String scope, String selector) {
        RequestSpecification request = given().contentType(ContentType.JSON);
        if (call.token()) {
            request = request.header("If-Match", "\"" + SOME_TOKEN + "\"");
        }
        if (!call.takesABody()) {
            for (Map.Entry<String, Object> argument : call.top().entrySet()) {
                request = request.queryParam(argument.getKey(), argument.getValue());
            }
            return request;
        }
        Map<String, Object> body = new LinkedHashMap<>(call.top());
        if (!call.fields().isEmpty()) {
            body.put(InstanceWire.FIELDS, fields(call, scope, selector));
        }
        return body.isEmpty() ? request : request.body(body);
    }

    /** The call made on the REST surface, as the current test identity. */
    public static Response rest(Call call, String scope, String selector) {
        return restRequest(call, scope, selector)
            .request(call.method(), path(call, scope, selector));
    }

    // -----------------------------------------------------------------------
    // The answers
    // -----------------------------------------------------------------------

    /**
     * An answer as the tests read it, alike on both surfaces.
     *
     * @param refused whether it is a refusal: a status of 400 or more on REST,
     *                {@code isError} on the assistant surface
     * @param status  the HTTP status; on the assistant surface the status the
     *                transport carried, which is 200 for a refused call
     * @param reason  the refusal's code; null where the call was answered
     * @param message the refusal's message; null where the call was answered
     * @param data    the refusal's {@code data}; null where there is none
     * @param body    the whole body, as the wire carried it
     */
    public record Seen(String call, boolean refused, int status, @Nullable String reason,
                       @Nullable String message, @Nullable Map<String, Object> data,
                       String body) {
    }

    /** A REST answer, read. */
    public static Seen seenOnRest(String call, Response answer) {
        boolean refused = answer.statusCode() >= 400;
        return new Seen(call, refused, answer.statusCode(),
            refused ? answer.jsonPath().getString(InstanceWire.REASON) : null,
            refused ? answer.jsonPath().getString("message") : null,
            refused ? object(answer, "data") : null, answer.asString());
    }

    /** An answer of the assistant surface, read. */
    public static Seen seenOnMcp(String call, Response answer) {
        boolean refused = Boolean.TRUE.equals(answer.jsonPath().get("result.isError"));
        return new Seen(call, refused, answer.statusCode(),
            refused ? answer.jsonPath().getString(STRUCTURED + "." + InstanceWire.REASON) : null,
            refused ? answer.jsonPath().getString(STRUCTURED + ".message") : null,
            refused ? object(answer, STRUCTURED + ".data") : null, answer.asString());
    }

    @SuppressWarnings("unchecked")
    private static @Nullable Map<String, Object> object(Response answer, String path) {
        Object value = answer.jsonPath().get(path);
        return value instanceof Map<?, ?> map ? (Map<String, Object>) map : null;
    }
}
