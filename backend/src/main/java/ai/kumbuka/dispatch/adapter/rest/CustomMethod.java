/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.adapter.rest;

import ai.kumbuka.dispatch.surface.ProcessVerb;
import ai.kumbuka.dispatch.surface.Surface;
import ai.kumbuka.dispatch.surface.VerbName;
import jakarta.ws.rs.HttpMethod;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * The routes of the REST surface: one per call of the core, written by hand
 * (C3.1).
 *
 * <p>The calls are the core's of the declaration, under the same names
 * without the {@code dispatch_} prefix the assistant surface carries. The
 * routes are not generated from the declaration; {@code RestRouteFormTest}
 * holds the two together: every call of the core has its route here, in the
 * form its effect class names. A call a replaceable part added has none here:
 * the declaration carries it after the core's, and its route is the custom
 * method on the address of an instance that {@code ProcessResource} answers
 * for a name no route here holds. A route is keyed by the call's name rather than by the
 * declaration's constant, so that a route without a call is a name that
 * resolves to none, which the test sees.
 *
 * <h2>The path form</h2>
 *
 * {@code /api/{scope}/{selector}} for a collection, {@code
 * /api/{scope}/{selector}/{number}} for an instance and {@code
 * /api/{scope}/{selector}/{number}.{sub}} for a task, and a call that is not
 * the plain read, write or delete of what the path names as a custom method in
 * colon notation after the last segment. A path template takes the whole
 * segment it appears in, so the colon is split off by {@link #split} rather
 * than routed by the framework.
 */
public enum CustomMethod {

    /**
     * A read on the collection in colon notation (D33, D41): the plain GET on
     * it is {@code query}.
     */
    READ_DEFINITION("read_definition", HttpMethod.GET, Depth.COLLECTION, true),

    /** The plain GET on the collection: the listing of its tasks or its instances. */
    QUERY("query", HttpMethod.GET, Depth.COLLECTION, false),

    /**
     * A custom method on the collection: the plain POST on it is {@code
     * create}, which without a parent starts an instance with its first task.
     */
    START("start", HttpMethod.POST, Depth.COLLECTION, true),

    /**
     * The two calls of the versions of the type of a selector, custom methods
     * on the collection as {@code start} is (REA-0026 D28).
     */
    DEFINE("define", HttpMethod.POST, Depth.COLLECTION, true),
    ACTIVATE("activate", HttpMethod.POST, Depth.COLLECTION, true),

    CONCLUDE("conclude", HttpMethod.POST, Depth.ITEM, true),
    INSTANCE_WITHDRAW("instance_withdraw", HttpMethod.POST, Depth.ITEM, true),

    /**
     * A custom method on the instance rather than a POST or DELETE on a
     * collection of references: an ended reference stays with the act that
     * ended it, and a DELETE would promise that it goes.
     */
    REFERENCE_ATTACH("reference_attach", HttpMethod.POST, Depth.ITEM, true),
    REFERENCE_DETACH("reference_detach", HttpMethod.POST, Depth.ITEM, true),

    /**
     * The plain POST on the collection, with and without a parent in the
     * body: the parent names the instance the task joins, and without one the
     * call starts an instance with the task as its first (operator,
     * 2026-11-24).
     */
    CREATE("create", HttpMethod.POST, Depth.COLLECTION, false),

    /** The plain PATCH on the address of a task. */
    UPDATE("update", "PATCH", Depth.ITEM, false),

    /** The plain DELETE on the address of a task: the draft goes. */
    DELETE("delete", HttpMethod.DELETE, Depth.ITEM, false),

    SEND("send", HttpMethod.POST, Depth.ITEM, true),

    CLAIM("claim", HttpMethod.POST, Depth.ITEM, true),
    RENEW("renew", HttpMethod.POST, Depth.ITEM, true),
    RELEASE("release", HttpMethod.POST, Depth.ITEM, true),
    DEFER("defer", HttpMethod.POST, Depth.ITEM, true),
    HOLD("hold", HttpMethod.POST, Depth.ITEM, true),
    RESUME("resume", HttpMethod.POST, Depth.ITEM, true),
    FAIL("fail", HttpMethod.POST, Depth.ITEM, true),
    REJECT("reject", HttpMethod.POST, Depth.ITEM, true),

    /**
     * The withdraw of a task, on the address of a task; an instance is
     * withdrawn by {@code instance_withdraw} on its own address (D32).
     */
    WITHDRAW("withdraw", HttpMethod.POST, Depth.ITEM, true),

    ASK("ask", HttpMethod.POST, Depth.ITEM, true),
    ANSWER("answer", HttpMethod.POST, Depth.ITEM, true),
    DELIVER("deliver", HttpMethod.POST, Depth.ITEM, true),
    REWORK("rework", HttpMethod.POST, Depth.ITEM, true),
    ACCEPT("accept", HttpMethod.POST, Depth.ITEM, true),

    /** The plain GET on the address of a task or an instance: its head. */
    READ("read", HttpMethod.GET, Depth.ITEM, false),

    /** The reads that are no plain GET: a custom method by GET on the address read. */
    READ_TEXT("read_text", HttpMethod.GET, Depth.ITEM, true),
    READ_OWN_TEXT("read_own_text", HttpMethod.GET, Depth.ITEM, true),
    READ_FREE_FIELDS("read_free_fields", HttpMethod.GET, Depth.ITEM, true),
    READ_TRACE("read_trace", HttpMethod.GET, Depth.ITEM, true),
    READ_APPENDICES("read_appendices", HttpMethod.GET, Depth.ITEM, true),

    /**
     * The calls on a task that are no transition: an act each, a custom
     * method on the task rather than a POST or DELETE on a collection of its
     * tags or its curation, since an ended reference stays with its act.
     */
    ANNOTATE("annotate", HttpMethod.POST, Depth.ITEM, true),
    RELATE("relate", HttpMethod.POST, Depth.ITEM, true),
    UNRELATE("unrelate", HttpMethod.POST, Depth.ITEM, true),
    TAG_ATTACH("tag_attach", HttpMethod.POST, Depth.ITEM, true),
    TAG_DETACH("tag_detach", HttpMethod.POST, Depth.ITEM, true),

    /**
     * An appendix to a task: an act and a row each, a custom method on the
     * task rather than a POST on a collection of its appendices, since an
     * appendix is appended by its act and never changed or deleted (D46).
     */
    APPENDIX_ATTACH("appendix_attach", HttpMethod.POST, Depth.ITEM, true);

    /** Where a route acts. */
    public enum Depth {
        /** {@code /api/{scope}/{selector}}: a selector in a scope. */
        COLLECTION,
        /** {@code /api/{scope}/{selector}/{id}}: one object, an instance or a task. */
        ITEM
    }

    /** The separator of a custom method. It appears in no address part. */
    public static final char SEPARATOR = ':';

    private final String call;
    private final String method;
    private final Depth depth;
    private final boolean custom;

    CustomMethod(String call, String method, Depth depth, boolean custom) {
        this.call = call;
        this.method = method;
        this.depth = depth;
        this.custom = custom;
    }

    /** The call this route makes, by its name on this surface. */
    public String call() {
        return call;
    }

    public String method() {
        return method;
    }

    public Depth depth() {
        return depth;
    }

    /** Whether the call is named in colon notation after the address. */
    public boolean custom() {
        return custom;
    }

    /** The declared call this route makes. */
    public ProcessVerb verb() {
        return ProcessVerb.byName(Surface.REST, call).orElseThrow(() ->
            new IllegalStateException("the route " + call + " names no declared call"));
    }

    /**
     * The route a request takes, if there is one.
     *
     * @param verb the colon segment's verb; absent where the segment has none
     */
    public static Optional<CustomMethod> find(String method, Depth depth, @Nullable String verb) {
        return Arrays.stream(values())
            .filter(r -> r.method.equals(method) && r.depth == depth
                && (verb == null ? !r.custom : r.custom && r.call.equals(verb)))
            .findFirst();
    }

    /**
     * The route of a request, by its method and its path below the base;
     * empty where none takes it. For the edge, which words a refusal against
     * the call the request became.
     */
    public static Optional<CustomMethod> of(String method, String path) {
        return depthOf(path).flatMap(depth -> {
            String[] segments = segments(path);
            return find(method, depth, split(segments[segments.length - 1])[1]);
        });
    }

    /** The depth of a REST path: a collection, an object, or neither. */
    public static Optional<Depth> depthOf(String path) {
        String[] segments = segments(path);
        if (segments.length < 3 || !"api".equals(segments[0])) {
            return Optional.empty();
        }
        return switch (segments.length) {
            case 3 -> Optional.of(Depth.COLLECTION);
            case 4 -> Optional.of(Depth.ITEM);
            default -> Optional.empty();
        };
    }

    /**
     * The calls carried at one depth, by their names on a surface, for the
     * {@code data.accepts} of a verb refused there (C3.3).
     */
    public static List<VerbName> accepts(Depth depth, Surface surface) {
        return Arrays.stream(values())
            .filter(r -> r.depth == depth)
            .map(r -> r.verb().verbName(surface))
            .toList();
    }

    /** The methods the routes at one depth are reached with, for an {@code Allow}. */
    public static Optional<String> allow(Depth depth) {
        List<String> methods = Arrays.stream(values())
            .filter(r -> r.depth == depth)
            .map(CustomMethod::method)
            .distinct()
            .toList();
        return methods.isEmpty() ? Optional.empty() : Optional.of(String.join(", ", methods));
    }

    /**
     * A path segment taken apart at its last colon: the address part and the
     * verb, or the segment and null where it carries no colon.
     */
    public static @Nullable String[] split(String segment) {
        int at = segment.lastIndexOf(SEPARATOR);
        return at < 0
            ? new String[] {segment, null}
            : new String[] {segment.substring(0, at), segment.substring(at + 1)};
    }

    private static String[] segments(String path) {
        String relative = path.startsWith("/") ? path.substring(1) : path;
        if (relative.endsWith("/")) {
            relative = relative.substring(0, relative.length() - 1);
        }
        return relative.split("/", -1);
    }
}
