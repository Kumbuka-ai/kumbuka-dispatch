/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.adapter.rest;

import ai.kumbuka.dispatch.adapter.payload.CallRefusals;
import ai.kumbuka.dispatch.adapter.payload.Payloads;
import ai.kumbuka.dispatch.domain.DispatchException;
import ai.kumbuka.dispatch.surface.AddedCallSet;
import ai.kumbuka.dispatch.surface.AddressParser;
import ai.kumbuka.dispatch.surface.CallerActor;
import ai.kumbuka.dispatch.surface.DeclaredCall;
import ai.kumbuka.dispatch.surface.PlatformLog;
import ai.kumbuka.dispatch.surface.Refusal;
import ai.kumbuka.dispatch.surface.RefusalCode;
import ai.kumbuka.dispatch.surface.Surface;
import ai.kumbuka.dispatch.surface.SurfaceException;
import ai.kumbuka.dispatch.surface.UnexpectedFailures;
import ai.kumbuka.dispatch.surface.VerbName;
import ai.kumbuka.dispatch.surface.VerbSurface;
import io.quarkus.security.ForbiddenException;
import jakarta.inject.Inject;
import jakarta.ws.rs.HttpMethod;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Request;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Every refusal of the REST surface, in its envelope and with its status: the
 * outermost edge, and with {@code McpAdapter} the only place a refusal is
 * caught (C8.2).
 *
 * <p>One mapper per type, nested here: the surface's refusals, which arrive
 * worded; the domain's, which are worded here against the call the request
 * became; a call the caller's permission does not reach; and everything else,
 * which is ours and answered as {@code UNEXPECTED_FAILURE} with a reference
 * (C8.3). The status of a refusal is its code's, from the catalogue.
 *
 * <p>The call a request became is read from the request itself: its method
 * and its path name the route ({@link CustomMethod#of}) or a call a build
 * adds to an instance ({@link AddedCallSet}), and the {@code
 * Kumbuka-Surface} header the vocabulary the call is named in (C14.4). A
 * request that names no route became no call, and its refusal says so.
 */
@Provider
public class RefusalMapper implements ExceptionMapper<SurfaceException> {

    @Override
    public Response toResponse(SurfaceException refused) {
        PlatformLog.refused(PlatformLog.Reason.of(refused.refusal().code()));
        return answer(refused.refusal(), refused.allow().orElse(null));
    }

    /** One refusal as an HTTP response: its code's status, its envelope, and for a 405 the methods. */
    static Response answer(Refusal refusal, @Nullable String allow) {
        Response.ResponseBuilder response = Response.status(refusal.code().status())
            .type(MediaType.APPLICATION_JSON)
            .entity(Payloads.refusal(refusal));
        if (allow != null) {
            response.header(HttpHeaders.ALLOW, allow);
        }
        return response.build();
    }

    /**
     * The surface a REST caller came through, for the names an answer gives
     * the calls: the assistant surface where {@code Kumbuka-Surface} says so,
     * this one otherwise. {@link SurfaceHeaderFilter} refused every other
     * value before the route was looked up.
     */
    static Surface surfaceOf(HttpHeaders http) {
        List<String> named = http.getRequestHeader(SurfaceHeaderFilter.SURFACE);
        return named == null || named.isEmpty() ? Surface.REST : Surface.MCP;
    }

    /**
     * The request a mapper answers, read once for the three mappers that word
     * a refusal against the call the request became. Each part is absent where
     * the mapper is handed an exception outside a request.
     */
    abstract static class OnTheRequest {

        @Context @Nullable Request request;
        @Context @Nullable UriInfo uri;
        @Context @Nullable HttpHeaders http;
        @Inject AddedCallSet addedCalls;

        /** The call the request became, as its surface names it; empty where it became none. */
        Optional<VerbName> call() {
            if (request == null || uri == null || http == null) {
                return Optional.empty();
            }
            Surface surface = surfaceOf(http);
            return declared().map(call -> call.verbName(surface));
        }

        /**
         * The declared call the request became: the call of its route, or a
         * call a build adds to an instance, which a POST in colon notation on
         * the address of an instance names (REA-0029 D12 (3)); empty where it
         * became none.
         */
        Optional<DeclaredCall> declared() {
            if (request == null || uri == null) {
                return Optional.empty();
            }
            Optional<DeclaredCall> routed = CustomMethod.of(request.getMethod(), uri.getPath())
                .map(CustomMethod::verb);
            if (routed.isPresent() || !HttpMethod.POST.equals(request.getMethod())
                    || depth().filter(CustomMethod.Depth.ITEM::equals).isEmpty()) {
                return routed;
            }
            String path = uri.getPath();
            int colon = path.lastIndexOf(CustomMethod.SEPARATOR);
            return colon > path.lastIndexOf('/')
                ? addedCalls.byName(Surface.REST, path.substring(colon + 1))
                    .map(DeclaredCall.class::cast)
                : Optional.empty();
        }

        /** The calls carried at a depth, as a refused verb lists them, those a build adds after. */
        List<VerbName> accepts(CustomMethod.Depth depth, Surface surface) {
            List<VerbName> accepts = new ArrayList<>(CustomMethod.accepts(depth, surface));
            if (depth == CustomMethod.Depth.ITEM) {
                accepts.addAll(addedCalls.names(surface));
            }
            return accepts;
        }

        /**
         * The complete address of the object the request's path names, a task
         * or an instance; empty where the path names a collection.
         */
        Optional<String> address() {
            if (uri == null || depth().filter(CustomMethod.Depth.ITEM::equals).isEmpty()) {
                return Optional.empty();
            }
            String path = uri.getPath().substring("/api/".length());
            int colon = path.lastIndexOf(':');
            int slash = path.lastIndexOf('/');
            return Optional.of(AddressParser.SCHEME + "://"
                + (colon > slash ? path.substring(0, colon) : path));
        }

        /** The depth of the address the request names; empty where it names none. */
        Optional<CustomMethod.Depth> depth() {
            return uri == null ? Optional.empty() : CustomMethod.depthOf(uri.getPath());
        }

        /** The surface the caller came through; this one where no request is known. */
        Surface surface() {
            return http == null ? Surface.REST : surfaceOf(http);
        }
    }

    /**
     * A refusal of the domain or of the platform's directory. Under a call it
     * is worded against that call, a call a part added that the part refused
     * with a reason of its own with the calls open on the instance, read for
     * the caller ({@link CallRefusals#ofAddedCall}); outside one only the
     * not-found class can be said, and anything else is ours.
     */
    @Provider
    public static class Domain extends OnTheRequest implements ExceptionMapper<DispatchException> {

        @Inject VerbSurface verbs;
        @Inject CallerActor caller;

        @Override
        public Response toResponse(DispatchException e) {
            // DEBUG by its code, and WARN where the scope refused (C13.3): the
            // directory below logs nothing, so its line is written here.
            PlatformLog.domainRefused(e.reason());
            Optional<VerbName> call = call();
            if (call.isPresent() && e.reason() == DispatchException.Reason.ADDED_CALL_REFUSED) {
                return answer(CallRefusals.ofAddedCall(verbs, caller.current(), e, call.get(),
                    surface(), address().orElse(null)), null);
            }
            if (call.isPresent()) {
                return answer(CallRefusals.of(e, call.get(), surface()), null);
            }
            return answer(RefusalCode.of(e.reason()) == RefusalCode.NOT_FOUND
                ? Refusal.notFound()
                : UnexpectedFailures.refuse(null, e), null);
        }
    }

    /**
     * A call the caller's permission does not reach, refused by the check at
     * {@code DeclaredCalls}, or at {@code AddedCallGate} for a call a build
     * adds to an instance, before the call was made: {@code
     * ROLE_INSUFFICIENT}, or {@code SCOPE_READ_ONLY} for a caller whose
     * permissions are read permissions only, a refusal of the service in the
     * platform's table and not the security layer's bare 403. The scope the call names was resolved
     * before, so a scope the caller may not see has answered {@code NOT_FOUND}
     * already (C1.3). A 403 outside a call is the security layer's and goes
     * back as it is.
     */
    @Provider
    public static class NotPermitted extends OnTheRequest
        implements ExceptionMapper<ForbiddenException> {

        @Inject VerbSurface verbs;
        @Inject CallerActor caller;

        @Override
        public Response toResponse(ForbiddenException e) {
            Optional<DeclaredCall> declared = declared();
            if (declared.isEmpty()) {
                return Response.status(Response.Status.FORBIDDEN).build();
            }
            Refusal refused = CallRefusals.ofPermission(verbs, caller.current(),
                declared.get(), surface(), address().orElse(null));
            PlatformLog.refused(PlatformLog.Reason.of(refused.code()));
            return answer(refused, null);
        }
    }

    /**
     * Everything that is no refusal (C8.3). A {@link WebApplicationException}
     * is the framework's own answer. A route that does not exist is {@code
     * NOT_FOUND}, byte for byte the one of an absent object; a method the route
     * does not take is {@code VERB_NOT_CARRIED} with the route's {@code Allow}
     * and the calls carried at the address (C3.3). Every other status of the
     * framework, the security layer's 401 and 403 among them, goes back
     * unchanged (the authentication exception of DEC-0042). Anything else is a
     * defect on our side, logged once with a reference and answered with it.
     */
    @Provider
    public static class Unexpected extends OnTheRequest implements ExceptionMapper<Throwable> {

        @Override
        public Response toResponse(Throwable failure) {
            if (failure instanceof WebApplicationException framework) {
                Response given = framework.getResponse();
                return switch (given.getStatus()) {
                    case 404 -> answer(Refusal.notFound(), null);
                    case 405 -> methodNotCarried(given);
                    default -> given;
                };
            }
            return answer(UnexpectedFailures.refuse(call().orElse(null), failure), null);
        }

        /**
         * The framework's 405 in the envelope: the calls carried at the address
         * where it is one, and the route's methods in {@code Allow}. The
         * framework's own {@code Allow} is taken where it sends one; where it
         * does not, the methods of the routes at that depth. A plain write the
         * address of a task or an instance takes, sent to the address of a
         * collection, is {@code ADDRESS_TRUNCATED}: the address lacks its
         * identifier (C8.7); every other method is {@code VERB_NOT_CARRIED}.
         */
        private Response methodNotCarried(Response given) {
            Optional<CustomMethod.Depth> depth = depth();
            Surface surface = surface();
            String allow = given.getHeaderString(HttpHeaders.ALLOW);
            if (allow == null) {
                allow = depth.flatMap(CustomMethod::allow).orElse(null);
            }
            List<VerbName> accepts = depth.map(at -> accepts(at, surface))
                .orElse(List.of());
            return answer(truncated() ? Refusal.addressTruncated(accepts)
                : Refusal.methodNotCarried(accepts), allow);
        }

        /**
         * Whether the request is a plain write of an object sent to the address
         * of a collection: no colon verb after the address, and a method that
         * the address of a task or an instance takes without one.
         */
        private boolean truncated() {
            if (request == null || uri == null
                    || depth().filter(CustomMethod.Depth.COLLECTION::equals).isEmpty()) {
                return false;
            }
            String path = uri.getPath();
            boolean custom = path.lastIndexOf(CustomMethod.SEPARATOR) > path.lastIndexOf('/');
            return !custom && !HttpMethod.GET.equals(request.getMethod())
                && CustomMethod.find(request.getMethod(), CustomMethod.Depth.ITEM, null).isPresent();
        }
    }
}
