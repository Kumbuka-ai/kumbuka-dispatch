/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import ai.kumbuka.dispatch.CounterProbe;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The thirty-seven calls of the catalogue of REA-0010 step 5, written by hand:
 * the name of each, the HTTP form it takes on REST, what its path names, and
 * the arguments a complete call of it carries. What the surface tests of the
 * calls on the wire hold the service to, and never read from the declaration
 * or the adapters they check.
 *
 * <p>The calls stand in the order of the catalogue: the fifteen transitions
 * of a task, the five acts on an instance, the nine calls on a task or a
 * selector that are no transition, the eight reads, and the two calls of the
 * versions of the type of a selector (REA-0026 D28). The form of each follows
 * ADR-0039: a call that is the plain read, write or delete of what its path
 * names takes the plain method; every other is a custom method in colon
 * notation on the task, the instance or the selector it acts on.
 *
 * <p>The complete arguments are the ones a call cannot do without, with a
 * value of the right shape, written from the catalogue and the decisions it
 * names (D12, D19, D25, D34, D36, D38, D39, D40): a probe that adds an
 * argument the call does not declare to them meets the closure of the call,
 * and not a refusal for an argument it left out.
 */
@CounterProbe
public final class WireCatalogue {

    /** The prefix every call carries on the assistant surface. */
    public static final String PREFIX = "dispatch_";

    /** The name of the level a call writes under. */
    public static final String FIELDS = "fields";

    private static final String POST = "POST";
    private static final String GET = "GET";
    private static final String ADDRESS = "address";
    private static final String RECEIPT = "receipt";
    private static final String REMARK = "remark";
    private static final String TEXT = "text";
    private static final String TITLE = "title";

    private static final String API = "/api/";
    private static final String ASK = "ask";
    private static final String DEFER = "defer";
    private static final String DELIVER = "deliver";
    private static final String FAIL = "fail";
    private static final String HOLD = "hold";
    private WireCatalogue() {
    }

    /** What the path of a call names. */
    public enum Target {
        /** {@code /api/<scope>/<selector>}: a selector in a scope. */
        SELECTOR,
        /** {@code /api/<scope>/<selector>/<number>.<sub>}: a task. */
        TASK,
        /** {@code /api/<scope>/<selector>/<number>}: an instance. */
        INSTANCE
    }

    /**
     * One call of the catalogue on the wire.
     *
     * @param verb   its name on REST; on the assistant surface it carries {@link #PREFIX}
     * @param method the HTTP method of its route
     * @param target what its path names
     * @param custom whether the route carries the verb in colon notation
     * @param fields whether the call takes a {@code fields} level
     */
    public record Call(String verb, String method, Target target, boolean custom,
                       boolean fields) {

        /** The name on the assistant surface. */
        public String tool() {
            return PREFIX + verb;
        }

        /** The route of the call, at the path given for what it names. */
        public String route(String path) {
            return custom ? path + ":" + verb : path;
        }

        /** {@code METHOD form}, the form with placeholders, as a route is compared. */
        public String form() {
            String path = switch (target) {
                case SELECTOR -> "/api/{scope}/{selector}";
                case TASK -> "/api/{scope}/{selector}/{number}.{sub}";
                case INSTANCE -> "/api/{scope}/{selector}/{number}";
            };
            return method + " " + route(path);
        }
    }

    /** The thirty-nine calls, in the order of the catalogue. */
    public static final List<Call> CALLS = List.of(
        onTask("send", false),
        onTask("claim", false),
        onTask("release", true),
        onTask(DEFER, true),
        onTask("renew", false),
        onTask(ASK, true),
        onTask("answer", true),
        onTask(HOLD, true),
        onTask("resume", false),
        onTask(DELIVER, true),
        onTask("rework", true),
        onTask("accept", false),
        onTask("reject", true),
        onTask(FAIL, true),
        onTask("withdraw", true),
        new Call("start", POST, Target.SELECTOR, true, true),
        onInstance("conclude"),
        onInstance("instance_withdraw"),
        onInstance("reference_attach"),
        onInstance("reference_detach"),
        new Call("create", POST, Target.SELECTOR, false, true),
        new Call("update", "PATCH", Target.TASK, false, true),
        new Call("delete", "DELETE", Target.TASK, false, false),
        onTask("annotate", true),
        onTask("relate", true),
        onTask("unrelate", false),
        onTask("tag_attach", true),
        onTask("tag_detach", true),
        onTask("appendix_attach", true),
        new Call("read", GET, Target.TASK, false, false),
        new Call("query", GET, Target.SELECTOR, false, false),
        new Call("read_trace", GET, Target.INSTANCE, true, false),
        new Call("read_definition", GET, Target.SELECTOR, true, false),
        new Call("read_free_fields", GET, Target.TASK, true, false),
        new Call("read_text", GET, Target.TASK, true, false),
        new Call("read_own_text", GET, Target.TASK, true, false),
        new Call("read_appendices", GET, Target.TASK, true, false),
        new Call("define", POST, Target.SELECTOR, true, true),
        new Call("activate", POST, Target.SELECTOR, true, false));

    /** The names of the thirty-nine calls on REST, in the order of the catalogue. */
    public static List<String> verbs() {
        return CALLS.stream().map(Call::verb).toList();
    }

    /** The names of the thirty-nine calls on the assistant surface. */
    public static List<String> tools() {
        return CALLS.stream().map(Call::tool).toList();
    }

    /** The calls whose path names a task or an instance: what the address of one carries. */
    public static List<String> itemVerbs() {
        return CALLS.stream().filter(call -> call.target() != Target.SELECTOR)
            .map(Call::verb).toList();
    }

    /**
     * Where a call is made: the scope and the selector of the planted
     * version, a task and an instance of it, by their complete addresses.
     */
    public record Place(String scope, String selector, String task, String instance) {

        /** The REST path of what a call names. */
        public String path(Call call) {
            return switch (call.target()) {
                case SELECTOR -> API + scope + "/" + selector;
                case TASK -> API + task.substring("dispatch://".length());
                case INSTANCE -> API + instance.substring("dispatch://".length());
            };
        }
    }

    /**
     * The arguments a complete call carries on the assistant surface: what
     * names its target, and every argument it cannot do without, with a
     * value of the right shape.
     */
    public static Map<String, Object> complete(Call call, Place place) {
        Map<String, Object> arguments = new LinkedHashMap<>();
        switch (call.target()) {
            case SELECTOR -> {
                arguments.put("scope", place.scope());
                arguments.put("selector", place.selector());
            }
            case TASK -> arguments.put(ADDRESS, place.task());
            case INSTANCE -> arguments.put(ADDRESS, place.instance());
        }
        arguments.putAll(top(call.verb()));
        Map<String, Object> fields = fields(call.verb(), place);
        if (!fields.isEmpty()) {
            arguments.put(FIELDS, fields);
        }
        return arguments;
    }

    /** The required arguments at the top level beside the target. */
    private static Map<String, Object> top(String verb) {
        return switch (verb) {
            case "renew", "release", DEFER, HOLD, "resume", FAIL, ASK, DELIVER ->
                Map.of(RECEIPT, "a-receipt");
            case "read_text", "read_own_text" -> Map.of("part", "dispatch");
            case "activate" -> Map.of("version", 1);
            default -> Map.of();
        };
    }

    /** The required arguments under {@code fields}. */
    private static Map<String, Object> fields(String verb, Place place) {
        return switch (verb) {
            case "start", "create" -> Map.of(TITLE, "a title");
            case "conclude", "instance_withdraw", DELIVER -> Map.of(TEXT, "a return");
            case "reference_attach", "reference_detach" ->
                Map.of("kind", "reference", "value", "ref:one");
            case DEFER -> Map.of("not_before", "2099-01-01T00:00:00Z");
            case HOLD -> Map.of("reason", "external");
            case FAIL, "reject", "rework" -> Map.of(REMARK, "a remark");
            case ASK -> Map.of("questions", List.of(question()));
            case "answer" -> Map.of("outcome", "declined");
            case "annotate" -> Map.of("part", "dispatch", TEXT, "an addendum");
            case "relate" -> Map.of("curated_in", place.task());
            case "tag_attach", "tag_detach" -> Map.of("tag", "a-tag");
            case "appendix_attach" -> Map.of(TITLE, "a title", "body", "an appendix");
            case "define" -> Map.of("verdict_required", false, "outcome_required", false);
            default -> Map.of();
        };
    }

    /**
     * One question of the form of D34: an identifier, a text, a selection,
     * whether it is required, its options, and whether it admits a text.
     */
    private static Map<String, Object> question() {
        Map<String, Object> question = new LinkedHashMap<>();
        question.put("id", "q1");
        question.put(TEXT, "Which one?");
        question.put("selection", "one");
        question.put("required", true);
        List<Map<String, Object>> options = new ArrayList<>();
        options.add(Map.of("id", "a", "label", "A"));
        options.add(Map.of("id", "b", "label", "B"));
        question.put("options", options);
        question.put("free_text", "not_allowed");
        return question;
    }

    private static Call onTask(String verb, boolean fields) {
        return new Call(verb, POST, Target.TASK, true, fields);
    }

    private static Call onInstance(String verb) {
        return new Call(verb, POST, Target.INSTANCE, true, true);
    }
}
