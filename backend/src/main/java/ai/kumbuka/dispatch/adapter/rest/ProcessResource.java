/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.adapter.rest;

import ai.kumbuka.dispatch.adapter.payload.AddedCallForm;
import ai.kumbuka.dispatch.adapter.payload.AddedCallGate;
import ai.kumbuka.dispatch.adapter.payload.AddressPayload;
import ai.kumbuka.dispatch.adapter.payload.AppendixCallForm;
import ai.kumbuka.dispatch.adapter.payload.CallForm;
import ai.kumbuka.dispatch.adapter.payload.DeclaredCalls;
import ai.kumbuka.dispatch.adapter.payload.DefinitionForm;
import ai.kumbuka.dispatch.adapter.payload.DefinitionPayload;
import ai.kumbuka.dispatch.adapter.payload.DeliveryCallForm;
import ai.kumbuka.dispatch.adapter.payload.HeadPayload;
import ai.kumbuka.dispatch.adapter.payload.InstancePayload;
import ai.kumbuka.dispatch.adapter.payload.QueryCallForm;
import ai.kumbuka.dispatch.adapter.payload.ReadCallForm;
import ai.kumbuka.dispatch.adapter.payload.TaskPayload;
import ai.kumbuka.dispatch.domain.Actor;
import ai.kumbuka.dispatch.domain.TaskAddress;
import ai.kumbuka.dispatch.surface.AddedCall;
import ai.kumbuka.dispatch.surface.AddedCallSet;
import ai.kumbuka.dispatch.surface.AddressParser;
import ai.kumbuka.dispatch.surface.Argument;
import ai.kumbuka.dispatch.surface.ArgumentPath;
import ai.kumbuka.dispatch.surface.CallerActor;
import ai.kumbuka.dispatch.surface.DeclaredCall;
import ai.kumbuka.dispatch.surface.DefinitionMembers;
import ai.kumbuka.dispatch.surface.Form;
import ai.kumbuka.dispatch.surface.ProcessVerb;
import ai.kumbuka.dispatch.surface.Refusal;
import ai.kumbuka.dispatch.surface.Surface;
import ai.kumbuka.dispatch.surface.SurfaceException;
import ai.kumbuka.dispatch.surface.VerbName;
import ai.kumbuka.dispatch.surface.VerbSurface;
import ai.kumbuka.dispatch.tenancy.TenantBound;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.security.Authenticated;
import jakarta.inject.Inject;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HttpMethod;
import jakarta.ws.rs.PATCH;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import org.jspecify.annotations.Nullable;

import java.net.URI;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * The REST surface of the calls: the routes of {@link CustomMethod}, and
 * nothing else.
 *
 * <p>A request becomes a call: its name from the route, its arguments from
 * the path (the scope, the selector and the instance), the query, the body
 * and the {@code If-Match} header, handed as one map to the same form check
 * the assistant surface uses ({@link CallForm}), and made through {@link
 * DeclaredCalls}, which checks the one permission the call names. The checks
 * come in this order: first the scope it names is resolved for reading through
 * {@link VerbSurface}, so that a caller meets {@code NOT_FOUND} for a scope it
 * may not see, with or without the permission (C1.3); then the permission of
 * the call; and only then, for a call that writes, the lock of the scope and
 * the caller's write right, decided by the resolution for writing the call
 * itself makes (C8.7). A caller without the permission learns nothing of the
 * lock. It catches nothing: a refusal travels to {@link RefusalMapper}, which
 * reads the call from the request (C8.2).
 *
 * <p>A call a build adds to an instance ({@link AddedCallSet}) is a custom
 * method on the address of an instance, as the core's calls on an instance
 * are, checked in the same order, its permission by {@link AddedCallGate}
 * (REA-0029 D12 (3)).
 *
 * <p>A call names calls in the vocabulary of the surface its caller came
 * through: without the {@code Kumbuka-Surface} header that is this one; with
 * {@code Kumbuka-Surface: assistant} it is the assistant surface (C14.4). The
 * header is no argument of the call and grants nothing.
 */
@Path("/api/{scope}")
@Authenticated
@TenantBound
@Produces(MediaType.APPLICATION_JSON)
public class ProcessResource {

    /** A whole number as a query carries it, up to the digits a version can have. */
    private static final Pattern WHOLE = Pattern.compile("\\d{1,10}");

    /** The argument a closing takes its fence in; on this surface it arrives as {@code If-Match}. */
    private static final String CONFLICT_TOKEN = "conflict_token";

    /** The argument of an idempotency key; on this surface it arrives as its header. */
    private static final String IDEMPOTENCY_KEY = "idempotency_key";

    /** The header that carries the idempotency key on this surface (C10.3, C10.4). */
    private static final String IDEMPOTENCY_KEY_HEADER = "Idempotency-Key";

    /** The method of a field write. */
    private static final String METHOD_PATCH = "PATCH";

    /** The prefix of a value in force a listing narrows by, as a query carries it. */
    private static final String FIELD_PREFIX = Argument.FIELDS + ".";

    /** The argument and path parameter of the scope. */
    private static final String SCOPE = "scope";

    /** The argument and path parameter of the selector. */
    private static final String SELECTOR = "selector";

    /** The path parameter of an object in a collection. */
    private static final String ID = "id";

    /** The argument of an object's address; on this surface the path carries it. */
    private static final String ADDRESS = "address";

    /** The arguments the path or a header carries on this surface, never the body. */
    private static final java.util.Set<String> PATH_OR_HEADER = java.util.Set.of(SCOPE,
        SELECTOR, ADDRESS, CONFLICT_TOKEN, IDEMPOTENCY_KEY);

    /**
     * The custom methods on a sent task: its holding, its interruption and its
     * closing, and the calls beside the work.
     */
    private static final java.util.Set<ProcessVerb> ON_A_SENT_TASK = EnumSet.of(
        ProcessVerb.CLAIM, ProcessVerb.RENEW, ProcessVerb.RELEASE, ProcessVerb.DEFER,
        ProcessVerb.HOLD, ProcessVerb.RESUME, ProcessVerb.FAIL, ProcessVerb.REJECT,
        ProcessVerb.WITHDRAW, ProcessVerb.ASK, ProcessVerb.ANSWER, ProcessVerb.DELIVER,
        ProcessVerb.REWORK, ProcessVerb.ACCEPT, ProcessVerb.ANNOTATE, ProcessVerb.RELATE,
        ProcessVerb.UNRELATE, ProcessVerb.TAG_ATTACH, ProcessVerb.TAG_DETACH,
        ProcessVerb.APPENDIX_ATTACH);

    /** A body read as the arguments of a call: a JSON object. */
    private static final TypeReference<Map<String, Object>> OBJECT = new TypeReference<>() {
    };

    @Inject DeclaredCalls calls;
    @Inject AddedCallGate addedGate;
    @Inject VerbSurface verbs;
    @Inject CallerActor caller;
    @Inject DefinitionMembers added;
    @Inject AddedCallSet addedCalls;
    @Inject ObjectMapper json;

    /**
     * GET on a collection: {@code query} as the plain GET, and {@code
     * read_definition} with its colon verb (D33, D41). Every argument arrives
     * in the query, once; the values in force a listing of instances narrows
     * by arrive each as {@code fields.<name>}, the path the declaration gives
     * them (D42).
     */
    @GET
    @Path("{selector}")
    public Object collectionGet(@PathParam(SCOPE) String scope,
                                @PathParam(SELECTOR) String segment,
                                @Context HttpHeaders http, @Context UriInfo uri) {
        Surface surface = RefusalMapper.surfaceOf(http);
        String[] at = CustomMethod.split(segment);
        CustomMethod route = CustomMethod.find(HttpMethod.GET, CustomMethod.Depth.COLLECTION,
                at[1])
            .orElseThrow(() -> notHere(surface, CustomMethod.Depth.COLLECTION));
        ProcessVerb verb = route.verb();
        VerbName call = verb.verbName(surface);

        Map<String, Object> arguments = new LinkedHashMap<>();
        arguments.put(SCOPE, scope);
        arguments.put(SELECTOR, at[0]);
        Actor actor;
        if (verb == ProcessVerb.QUERY) {
            listed(verb, call, arguments, uri);
            QueryCallForm.Query query = QueryCallForm.query(surface, arguments);
            actor = caller.current();
            verbs.resolveScope(actor, query.scope());
            return calls.query(actor, query.scope(), query, surface);
        }
        queried(verb, call, arguments, uri);
        CallForm.ReadDefinition read = CallForm.readDefinition(surface, arguments);
        actor = caller.current();
        verbs.resolveScope(actor, read.scope());
        return calls.readDefinition(actor, read.scope(), read);
    }

    /**
     * Puts the arguments of the query of a listing beside those the path
     * carries, as {@link #queried} does, with each {@code fields.<name>} under
     * {@code fields} by its name.
     */
    private static void listed(ProcessVerb verb, VerbName call, Map<String, Object> arguments,
                               UriInfo uri) {
        Map<String, Object> fields = new LinkedHashMap<>();
        uri.getQueryParameters().forEach((name, values) -> {
            boolean field = name.startsWith(FIELD_PREFIX) && name.length() > FIELD_PREFIX.length();
            if (!field && arguments.containsKey(name)) {
                throw new SurfaceException(Refusal.valueGivenTwice(call));
            }
            if (values.size() > 1) {
                throw new SurfaceException(verb.argument(name)
                    .map(argument -> Refusal.argumentInvalid(call, ArgumentPath.of(argument),
                        Form.ONCE))
                    .orElseGet(() -> Refusal.valueGivenTwice(call)));
            }
            if (field) {
                fields.put(name.substring(FIELD_PREFIX.length()), values.get(0));
            } else {
                arguments.put(name, number(values.get(0)));
            }
        });
        if (!fields.isEmpty()) {
            if (arguments.containsKey(Argument.FIELDS)) {
                throw new SurfaceException(Refusal.valueGivenTwice(call));
            }
            arguments.put(Argument.FIELDS, fields);
        }
    }

    /**
     * GET on a task or an instance: {@code read} as the plain GET, and {@code
     * read_text}, {@code read_own_text}, {@code read_free_fields}, {@code
     * read_trace} and {@code read_appendices} with their colon verbs. The object is the one the path
     * names; every other argument arrives in the query, once. {@code read} and
     * {@code read_free_fields} answer with the object's conflict token as
     * {@code ETag}.
     */
    @GET
    @Path("{selector}/{id}")
    public Response itemGet(@PathParam(SCOPE) String scope,
                            @PathParam(SELECTOR) String selector,
                            @PathParam(ID) String segment,
                            @Context HttpHeaders http, @Context UriInfo uri) {
        Surface surface = RefusalMapper.surfaceOf(http);
        String[] at = CustomMethod.split(segment);
        CustomMethod route = CustomMethod.find(HttpMethod.GET, CustomMethod.Depth.ITEM, at[1])
            .orElseThrow(() -> notHere(surface, CustomMethod.Depth.ITEM));
        ProcessVerb verb = route.verb();
        Map<String, Object> arguments = new LinkedHashMap<>();
        arguments.put(ADDRESS, address(scope, selector, at[0]));
        queried(verb, verb.verbName(surface), arguments, uri);
        return switch (verb) {
            case READ, READ_FREE_FIELDS -> {
                ReadCallForm.Read read = ReadCallForm.read(verb, surface, arguments);
                Actor actor = reader(read.scope());
                HeadPayload head = verb == ProcessVerb.READ
                    ? calls.read(actor, read.scope(), read, surface)
                    : calls.readFreeFields(actor, read.scope(), read, surface);
                yield Response.ok(head).tag(head.conflictToken()).build();
            }
            case READ_TEXT -> {
                ReadCallForm.ReadText read = ReadCallForm.readText(surface, arguments);
                yield Response.ok(calls.readText(reader(read.scope()), read.scope(), read)).build();
            }
            case READ_OWN_TEXT -> {
                ReadCallForm.ReadOwnText read = ReadCallForm.readOwnText(surface, arguments);
                yield Response.ok(calls.readOwnText(reader(read.scope()), read.scope(),
                    read)).build();
            }
            case READ_TRACE -> {
                ReadCallForm.ReadTrace read = ReadCallForm.readTrace(surface, arguments);
                yield Response.ok(calls.readTrace(reader(read.scope()),
                    read.scope(), read)).build();
            }
            case READ_APPENDICES -> {
                ReadCallForm.ReadAppendices read = ReadCallForm.readAppendices(surface,
                    arguments);
                yield Response.ok(calls.readAppendices(
                    reader(read.scope()), read.scope(), read)).build();
            }
            default -> throw notHere(surface, CustomMethod.Depth.ITEM);
        };
    }

    /** The caller, once the scope a read names is resolved for reading. */
    private Actor reader(String scope) {
        Actor actor = caller.current();
        verbs.resolveScope(actor, scope);
        return actor;
    }

    /**
     * Puts the arguments of a query beside those the path carries: each once,
     * a whole number as a number. An argument the path carries as well, or one
     * the query names twice, is refused as given twice.
     */
    private static void queried(ProcessVerb verb, VerbName call, Map<String, Object> arguments,
                                UriInfo uri) {
        uri.getQueryParameters().forEach((name, values) -> {
            if (arguments.containsKey(name) || values.size() > 1) {
                throw new SurfaceException(verb.argument(name)
                    .map(argument -> Refusal.argumentInvalid(call, ArgumentPath.of(argument),
                        Form.ONCE))
                    .orElseGet(() -> Refusal.valueGivenTwice(call)));
            }
            arguments.put(name, number(values.get(0)));
        });
    }

    /**
     * POST on a collection: {@code create} as the plain POST, and {@code
     * start}, {@code define} and {@code activate} with their colon verbs.
     * {@code create} and {@code start} each answer 201 with what they created,
     * its address under {@code Location} and its conflict token as {@code
     * ETag}, as the platform's vocabulary answers a thing created. {@code
     * define} and {@code activate} answer 200 with the version as the read of
     * the definition answers it, without {@code Location} and {@code ETag}: a
     * version has no address and no conflict token (REA-0026 D28). {@code
     * create} takes its idempotency key from the header {@code
     * Idempotency-Key} and nowhere else (C10.4).
     */
    @POST
    @Path("{selector}")
    public Response collectionPost(@PathParam(SCOPE) String scope,
                                   @PathParam(SELECTOR) String segment,
                                   @Nullable String body, @Context HttpHeaders http,
                                   @Context UriInfo uri) {
        Surface surface = RefusalMapper.surfaceOf(http);
        String[] at = CustomMethod.split(segment);
        CustomMethod route = CustomMethod.find(HttpMethod.POST, CustomMethod.Depth.COLLECTION, at[1])
            .orElseThrow(() -> notHere(surface, CustomMethod.Depth.COLLECTION));
        ProcessVerb verb = route.verb();
        VerbName call = verb.verbName(surface);

        Map<String, Object> arguments = body(call, body);
        closedOutsideTheBody(verb, call, arguments, uri);
        Actor actor;
        if (verb == ProcessVerb.CREATE) {
            key(call, verb, http.getRequestHeader(IDEMPOTENCY_KEY_HEADER))
                .ifPresent(key -> arguments.put(IDEMPOTENCY_KEY, key));
            once(verb, call, arguments, SCOPE, scope);
            once(verb, call, arguments, SELECTOR, at[0]);
            CallForm.Create create = CallForm.create(surface, arguments, added);
            actor = caller.current();
            verbs.resolveScope(actor, create.scope());
            TaskPayload created = calls.create(actor, create.scope(), create, surface);
            return Response.created(URI.create(path(created.address())))
                .tag(created.conflictToken())
                .entity(created)
                .build();
        }
        once(verb, call, arguments, SCOPE, scope);
        once(verb, call, arguments, SELECTOR, at[0]);
        if (verb == ProcessVerb.DEFINE || verb == ProcessVerb.ACTIVATE) {
            return Response.ok(versions(verb, surface, arguments)).build();
        }

        CallForm.Start start = CallForm.start(surface, arguments, added);
        actor = caller.current();
        verbs.resolveScope(actor, start.scope());
        InstancePayload started = calls.start(actor, start.scope(), start, surface);
        return Response.created(URI.create("/api/" + start.scope() + "/" + start.selector()
                + "/" + started.fields().get("number")))
            .tag(started.conflictToken())
            .entity(started)
            .build();
    }

    /**
     * {@code define} and {@code activate}: each answers 200 with the version
     * as the read of the definition answers it, which has no address of its
     * own to name under {@code Location} (REA-0026 D28).
     */
    private DefinitionPayload versions(ProcessVerb verb, Surface surface,
                                       Map<String, Object> arguments) {
        if (verb == ProcessVerb.DEFINE) {
            DefinitionForm.Define define = DefinitionForm.define(surface, arguments, added);
            Actor actor = caller.current();
            verbs.resolveScope(actor, define.scope());
            return calls.define(actor, define.scope(), define);
        }
        DefinitionForm.Activate activate = DefinitionForm.activate(surface, arguments);
        Actor actor = caller.current();
        verbs.resolveScope(actor, activate.scope());
        return calls.activate(actor, activate.scope(), activate);
    }

    /**
     * PATCH on a task: {@code update}, the one call carried by this method.
     * The task is the one the path names; its conflict token arrives as {@code
     * If-Match} (C10.3). Answers the task, with its conflict token as {@code
     * ETag}.
     */
    @PATCH
    @Path("{selector}/{id}")
    public Response itemPatch(@PathParam(SCOPE) String scope,
                              @PathParam(SELECTOR) String selector,
                              @PathParam(ID) String segment,
                              @Nullable String body, @Context HttpHeaders http,
                              @Context UriInfo uri) {
        Surface surface = RefusalMapper.surfaceOf(http);
        String[] at = CustomMethod.split(segment);
        CustomMethod route = CustomMethod.find(METHOD_PATCH, CustomMethod.Depth.ITEM, at[1])
            .orElseThrow(() -> notHere(surface, CustomMethod.Depth.ITEM));
        ProcessVerb verb = route.verb();
        Map<String, Object> arguments = onATask(verb, surface,
            address(scope, selector, at[0]), body, http, uri);

        CallForm.Update update = CallForm.update(surface, arguments);
        Actor actor = caller.current();
        verbs.resolveScope(actor, update.address().instance().scope());
        TaskPayload updated = calls.update(actor, update.scope(), update, surface);
        return Response.ok(updated).tag(updated.conflictToken()).build();
    }

    /**
     * DELETE on a task: {@code delete}, the one call carried by this method.
     * The task is the one the path names; its conflict token arrives as {@code
     * If-Match}, and the call takes nothing else, so it reads no body.
     * Answers the address the draft had.
     */
    @DELETE
    @Path("{selector}/{id}")
    public AddressPayload itemDelete(@PathParam(SCOPE) String scope,
                                     @PathParam(SELECTOR) String selector,
                                     @PathParam(ID) String segment,
                                     @Context HttpHeaders http, @Context UriInfo uri) {
        Surface surface = RefusalMapper.surfaceOf(http);
        String[] at = CustomMethod.split(segment);
        CustomMethod route = CustomMethod.find(HttpMethod.DELETE, CustomMethod.Depth.ITEM, at[1])
            .orElseThrow(() -> notHere(surface, CustomMethod.Depth.ITEM));
        ProcessVerb verb = route.verb();
        Map<String, Object> arguments = onATask(verb, surface,
            address(scope, selector, at[0]), null, http, uri);

        CallForm.OnADraft delete = CallForm.onADraft(verb, surface, arguments);
        Actor actor = caller.current();
        verbs.resolveScope(actor, delete.address().instance().scope());
        return calls.delete(actor, delete.scope(), delete);
    }

    /**
     * POST on an object with a colon verb: on an instance {@code conclude},
     * {@code instance_withdraw}, {@code reference_attach} and {@code
     * reference_detach}, and on a task {@code send}, {@code claim}, {@code
     * renew}, {@code release}, {@code defer}, {@code hold}, {@code resume},
     * {@code fail}, {@code reject}, {@code withdraw}, {@code ask}, {@code
     * answer}, {@code deliver}, {@code rework} and {@code accept}, and on an
     * instance every call a build adds to it. The object is the one
     * the path names; every call that takes the conflict token takes it from
     * {@code If-Match} (C10.3). A call on a task at the address of an instance,
     * {@code withdraw} among them, is refused for its address, as every call
     * at an address it does not take. Answers the object, with its conflict
     * token as {@code ETag}.
     */
    @POST
    @Path("{selector}/{id}")
    public Response itemPost(@PathParam(SCOPE) String scope,
                             @PathParam(SELECTOR) String selector,
                             @PathParam(ID) String segment,
                             @Nullable String body, @Context HttpHeaders http,
                             @Context UriInfo uri) {
        Surface surface = RefusalMapper.surfaceOf(http);
        String[] at = CustomMethod.split(segment);
        Optional<CustomMethod> found = CustomMethod.find(HttpMethod.POST,
            CustomMethod.Depth.ITEM, at[1]);
        if (found.isEmpty()) {
            AddedCall partCall = Optional.ofNullable(at[1])
                .flatMap(name -> addedCalls.byName(Surface.REST, name))
                .orElseThrow(() -> notHere(surface, CustomMethod.Depth.ITEM));
            InstancePayload answered = onAnInstance(partCall, surface,
                address(scope, selector, at[0]), body, http, uri);
            return Response.ok(answered).tag(answered.conflictToken()).build();
        }
        ProcessVerb verb = found.get().verb();
        if (verb == ProcessVerb.SEND) {
            Map<String, Object> arguments = onATask(verb, surface,
                address(scope, selector, at[0]), body, http, uri);
            CallForm.OnADraft send = CallForm.onADraft(verb, surface, arguments);
            Actor actor = caller.current();
            verbs.resolveScope(actor, send.address().instance().scope());
            TaskPayload sent = calls.send(actor, send.scope(), send, surface);
            return Response.ok(sent).tag(sent.conflictToken()).build();
        }
        if (ON_A_SENT_TASK.contains(verb)) {
            TaskPayload answered = onASentTask(verb, surface, address(scope, selector, at[0]),
                body, http, uri);
            return Response.ok(answered).tag(answered.conflictToken()).build();
        }
        VerbName call = verb.verbName(surface);

        Map<String, Object> arguments = body(call, body);
        closedOutsideTheBody(verb, call, arguments, uri);
        once(verb, call, arguments, ADDRESS, address(scope, selector, at[0]));
        String fence = http.getHeaderString(HttpHeaders.IF_MATCH);
        if (fence != null && verb.argument(CONFLICT_TOKEN).isPresent()) {
            once(verb, call, arguments, CONFLICT_TOKEN, unquoted(fence));
        }

        Actor actor = caller.current();
        InstancePayload answered = switch (verb) {
            case CONCLUDE, INSTANCE_WITHDRAW -> {
                CallForm.Close close = CallForm.close(verb, surface, arguments);
                verbs.resolveScope(actor, close.address().scope());
                yield verb == ProcessVerb.CONCLUDE
                    ? calls.conclude(actor, close.scope(), close, surface)
                    : calls.instanceWithdraw(actor, close.scope(), close, surface);
            }
            case REFERENCE_ATTACH, REFERENCE_DETACH -> {
                CallForm.Refer refer = CallForm.refer(verb, surface, arguments);
                verbs.resolveScope(actor, refer.address().scope());
                yield verb == ProcessVerb.REFERENCE_ATTACH
                    ? calls.referenceAttach(actor, refer.scope(), refer, surface)
                    : calls.referenceDetach(actor, refer.scope(), refer, surface);
            }
            default -> throw notHere(surface, CustomMethod.Depth.ITEM);
        };
        return Response.ok(answered).tag(answered.conflictToken()).build();
    }

    /**
     * A call a build adds to an instance, a custom method on the address of
     * the instance as the core's are (REA-0029 D12 (3)): its arguments from
     * the body, the address from the path, and its idempotency key from the
     * header {@code Idempotency-Key} and nowhere else (C10.4); its form
     * checked against its declaration, the scope resolved for reading, and
     * the call made under the permission it declares.
     */
    private InstancePayload onAnInstance(AddedCall partCall, Surface surface, String address,
                                         @Nullable String body, HttpHeaders http,
                                         UriInfo uri) {
        VerbName call = partCall.verbName(surface);
        Map<String, Object> arguments = body(call, body);
        closedOutsideTheBody(partCall, call, arguments, uri);
        once(partCall, call, arguments, ADDRESS, address);
        key(call, partCall, http.getRequestHeader(IDEMPOTENCY_KEY_HEADER))
            .ifPresent(key -> arguments.put(IDEMPOTENCY_KEY, key));
        AddedCallForm.Checked checked = AddedCallForm.check(partCall, surface, arguments);
        Actor actor = caller.current();
        verbs.resolveScope(actor, checked.scope());
        return addedGate.make(actor, checked, surface);
    }

    /**
     * One of the calls on a sent task: {@code claim} with its idempotency key
     * from the header {@code Idempotency-Key} and nowhere else (C10.4), every
     * call that takes the conflict token with it from {@code If-Match}, and
     * every one with its receipt and the rest from the body.
     */
    private TaskPayload onASentTask(ProcessVerb verb, Surface surface, String address,
                                    @Nullable String body, HttpHeaders http, UriInfo uri) {
        Map<String, Object> arguments = onATask(verb, surface, address, body, http, uri);
        key(verb.verbName(surface), verb, http.getRequestHeader(IDEMPOTENCY_KEY_HEADER))
            .ifPresent(key -> arguments.put(IDEMPOTENCY_KEY, key));
        return switch (verb) {
            case CLAIM -> {
                CallForm.Claim claim = CallForm.claim(surface, arguments);
                yield calls.claim(writer(claim.address()), claim.scope(), claim, surface);
            }
            case RENEW -> {
                CallForm.Renew renew = CallForm.renew(surface, arguments);
                yield calls.renew(writer(renew.address()), renew.scope(), renew, surface);
            }
            case RELEASE -> {
                CallForm.Release release = CallForm.release(surface, arguments);
                yield calls.release(writer(release.address()), release.scope(), release, surface);
            }
            case DEFER -> {
                CallForm.Defer defer = CallForm.defer(surface, arguments);
                yield calls.defer(writer(defer.address()), defer.scope(), defer, surface);
            }
            case DELIVER -> {
                DeliveryCallForm.Deliver deliver = DeliveryCallForm.deliver(surface, arguments);
                yield calls.deliver(writer(deliver.address()), deliver.scope(), deliver, surface);
            }
            case REWORK -> {
                DeliveryCallForm.Rework rework = DeliveryCallForm.rework(surface, arguments);
                yield calls.rework(writer(rework.address()), rework.scope(), rework, surface);
            }
            case ACCEPT -> {
                DeliveryCallForm.Accept accept = DeliveryCallForm.accept(surface, arguments);
                yield calls.accept(writer(accept.address()), accept.scope(), accept, surface);
            }
            default -> interrupting(verb, surface, arguments);
        };
    }

    /** One of the calls that interrupt or close a sent task, as {@link #onASentTask} makes them. */
    private TaskPayload interrupting(ProcessVerb verb, Surface surface,
                                     Map<String, Object> arguments) {
        return switch (verb) {
            case HOLD -> {
                CallForm.Hold hold = CallForm.hold(surface, arguments);
                yield calls.hold(writer(hold.address()), hold.scope(), hold, surface);
            }
            case RESUME -> {
                CallForm.Resume resume = CallForm.resume(surface, arguments);
                yield calls.resume(writer(resume.address()), resume.scope(), resume, surface);
            }
            case FAIL -> {
                CallForm.Fail fail = CallForm.fail(surface, arguments);
                yield calls.fail(writer(fail.address()), fail.scope(), fail, surface);
            }
            case REJECT -> {
                CallForm.Reject reject = CallForm.reject(surface, arguments);
                yield calls.reject(writer(reject.address()), reject.scope(), reject, surface);
            }
            case WITHDRAW -> {
                CallForm.Withdraw withdraw = CallForm.withdraw(surface, arguments);
                yield calls.withdraw(writer(withdraw.address()), withdraw.scope(),
                    withdraw, surface);
            }
            case ASK -> {
                CallForm.Ask ask = CallForm.ask(surface, arguments);
                yield calls.ask(writer(ask.address()), ask.scope(), ask, surface);
            }
            case ANSWER -> {
                CallForm.Answer answer = CallForm.answer(surface, arguments);
                yield calls.answer(writer(answer.address()), answer.scope(), answer, surface);
            }
            default -> besideTheWork(verb, surface, arguments);
        };
    }

    /**
     * One of the calls on a sent task beside the work, as {@link #onASentTask}
     * makes them: an addendum, an appendix, a curation, a tag.
     */
    private TaskPayload besideTheWork(ProcessVerb verb, Surface surface,
                                      Map<String, Object> arguments) {
        return switch (verb) {
            case ANNOTATE -> {
                CallForm.Annotate annotate = CallForm.annotate(surface, arguments);
                yield calls.annotate(writer(annotate.address()), annotate.scope(),
                    annotate, surface);
            }
            case RELATE -> {
                CallForm.Relate relate = CallForm.relate(surface, arguments);
                yield calls.relate(writer(relate.address()), relate.scope(), relate, surface);
            }
            case UNRELATE -> {
                CallForm.OnADraft unrelate = CallForm.onADraft(verb, surface, arguments);
                yield calls.unrelate(writer(unrelate.address()), unrelate.scope(),
                    unrelate, surface);
            }
            case TAG_ATTACH, TAG_DETACH -> {
                CallForm.Tag tag = CallForm.tag(verb, surface, arguments);
                Actor actor = writer(tag.address());
                yield verb == ProcessVerb.TAG_ATTACH
                    ? calls.tagAttach(actor, tag.scope(), tag, surface)
                    : calls.tagDetach(actor, tag.scope(), tag, surface);
            }
            case APPENDIX_ATTACH -> {
                AppendixCallForm.AppendixAttach attach = AppendixCallForm.appendixAttach(surface,
                    arguments);
                yield calls.appendixAttach(writer(attach.address()), attach.scope(),
                    attach, surface);
            }
            default -> throw notHere(surface, CustomMethod.Depth.ITEM);
        };
    }

    /** The caller, once the scope of the task a writing call names is resolved for it. */
    private Actor writer(TaskAddress task) {
        Actor actor = caller.current();
        verbs.resolveScope(actor, task.instance().scope());
        return actor;
    }

    /**
     * The arguments of a call on a task: the body, closed against what the
     * call takes there, the address the path names, and the conflict token
     * of {@code If-Match} where the call takes one. A query is refused, since
     * the call takes nothing there.
     */
    private Map<String, Object> onATask(ProcessVerb verb, Surface surface, String address,
                                        @Nullable String body, HttpHeaders http, UriInfo uri) {
        VerbName call = verb.verbName(surface);
        Map<String, Object> arguments = body(call, body);
        closedOutsideTheBody(verb, call, arguments, uri);
        once(verb, call, arguments, ADDRESS, address);
        String fence = http.getHeaderString(HttpHeaders.IF_MATCH);
        if (fence != null && verb.argument(CONFLICT_TOKEN).isPresent()) {
            once(verb, call, arguments, CONFLICT_TOKEN, unquoted(fence));
        }
        return arguments;
    }

    /** The address of the object the path names. */
    private static String address(String scope, String selector, String id) {
        return AddressParser.SCHEME + "://" + scope + "/" + selector + "/" + id;
    }

    /**
     * Refuses an argument a call on this surface takes outside the body: any
     * query, and the idempotency key, which travels as {@code Idempotency-Key}
     * and nowhere else (C7.8, C10.4). The refusal lists what the body takes
     * and names nothing that arrived.
     */
    private static void closedOutsideTheBody(DeclaredCall verb, VerbName call,
                                             Map<String, Object> arguments, UriInfo uri) {
        if (!uri.getQueryParameters().isEmpty() || arguments.get(IDEMPOTENCY_KEY) != null) {
            List<ArgumentPath> accepts = new ArrayList<>();
            verb.topArguments().stream()
                .filter(argument -> !PATH_OR_HEADER.contains(argument.name()))
                .forEach(argument -> accepts.add(ArgumentPath.of(argument)));
            if (verb.hasFields()) {
                accepts.add(ArgumentPath.FIELDS);
            }
            throw new SurfaceException(Refusal.argumentUnknown(call, false, accepts));
        }
    }

    /**
     * The idempotency key the header {@code Idempotency-Key} carries for a
     * call that takes one: a header sent empty is an empty key, which the form
     * check refuses, and never no key; a header sent twice is refused as given
     * twice. Empty where the request carries no such header, or the call takes
     * no key.
     */
    static Optional<String> key(VerbName call, DeclaredCall verb, @Nullable List<String> sent) {
        if (verb.argument(IDEMPOTENCY_KEY).isEmpty() || sent == null || sent.isEmpty()) {
            return Optional.empty();
        }
        if (sent.size() > 1) {
            throw new SurfaceException(Refusal.argumentInvalid(call,
                ArgumentPath.of(verb.declared(IDEMPOTENCY_KEY)), Form.ONCE));
        }
        return Optional.of(sent.get(0).strip());
    }

    /** The REST path of a complete address. */
    private static String path(String address) {
        return "/api/" + address.substring((AddressParser.SCHEME + "://").length());
    }

    /**
     * A colon verb at an address that carries none of that name: {@code
     * VERB_NOT_CARRIED} 405 with {@code Allow} and the calls this address
     * carries under {@code data.accepts}, those a build adds to an instance
     * after the core's, and nothing of the verb that arrived (C3.3, DEC-0043
     * R19).
     */
    private SurfaceException notHere(Surface surface, CustomMethod.Depth depth) {
        List<VerbName> accepts = new ArrayList<>(CustomMethod.accepts(depth, surface));
        if (depth == CustomMethod.Depth.ITEM) {
            accepts.addAll(addedCalls.names(surface));
        }
        return new SurfaceException(Refusal.callUnknown(accepts),
            CustomMethod.allow(depth).orElse(null));
    }

    /**
     * The body of a call as its arguments: a JSON object, or none at all,
     * which is an empty one. Anything else is {@code PAYLOAD_MALFORMED} with
     * the call alone (C8.7).
     */
    private Map<String, Object> body(VerbName call, @Nullable String body) {
        Map<String, Object> arguments = new LinkedHashMap<>();
        if (body == null || body.isBlank()) {
            return arguments;
        }
        JsonNode parsed;
        try {
            parsed = json.readTree(body);
        } catch (JsonProcessingException notJson) {
            throw new SurfaceException(Refusal.payloadMalformed(call));
        }
        if (parsed == null || !parsed.isObject()) {
            throw new SurfaceException(Refusal.payloadMalformed(call));
        }
        arguments.putAll(json.convertValue(parsed, OBJECT));
        return arguments;
    }

    /**
     * Puts an argument the path or a header carries beside the body's; the
     * same argument in the body as well is refused, since a call takes each
     * argument once.
     */
    private static void once(DeclaredCall verb, VerbName call, Map<String, Object> arguments,
                             String name, String value) {
        if (arguments.get(name) != null) {
            throw new SurfaceException(Refusal.argumentInvalid(call,
                ArgumentPath.of(verb.declared(name)), Form.ONCE));
        }
        arguments.put(name, value);
    }

    /** An entity tag as a header carries it, without its quotes and its weak mark. */
    private static String unquoted(String tag) {
        String strong = tag.startsWith("W/") ? tag.substring(2) : tag;
        return strong.length() >= 2 && strong.startsWith("\"") && strong.endsWith("\"")
            ? strong.substring(1, strong.length() - 1) : strong;
    }

    /**
     * A query value as the call reads it: a whole number as a number, since a
     * query carries every value as text; any other value as it arrived, for
     * the form check to take or refuse.
     */
    private static Object number(String value) {
        return WHOLE.matcher(value).matches() ? (Object) Long.valueOf(value) : value;
    }
}
