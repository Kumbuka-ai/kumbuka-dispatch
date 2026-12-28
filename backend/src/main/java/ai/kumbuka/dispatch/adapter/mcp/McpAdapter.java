/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.adapter.mcp;

import ai.kumbuka.dispatch.adapter.payload.AddedCallForm;
import ai.kumbuka.dispatch.adapter.payload.AddedCallGate;
import ai.kumbuka.dispatch.adapter.payload.AppendixCallForm;
import ai.kumbuka.dispatch.adapter.payload.CallForm;
import ai.kumbuka.dispatch.adapter.payload.CallRefusals;
import ai.kumbuka.dispatch.adapter.payload.CapabilitiesPayload;
import ai.kumbuka.dispatch.adapter.payload.DeclaredCalls;
import ai.kumbuka.dispatch.adapter.payload.DefinitionForm;
import ai.kumbuka.dispatch.adapter.payload.DeliveryCallForm;
import ai.kumbuka.dispatch.adapter.payload.EmptyPayload;
import ai.kumbuka.dispatch.adapter.payload.InitializePayload;
import ai.kumbuka.dispatch.adapter.payload.Payloads;
import ai.kumbuka.dispatch.adapter.payload.QueryCallForm;
import ai.kumbuka.dispatch.adapter.payload.ReadCallForm;
import ai.kumbuka.dispatch.adapter.payload.RpcErrorBodyPayload;
import ai.kumbuka.dispatch.adapter.payload.RpcErrorDataPayload;
import ai.kumbuka.dispatch.adapter.payload.RpcErrorPayload;
import ai.kumbuka.dispatch.adapter.payload.RpcResultPayload;
import ai.kumbuka.dispatch.adapter.payload.ServerInfoPayload;
import ai.kumbuka.dispatch.adapter.payload.TextContentPayload;
import ai.kumbuka.dispatch.adapter.payload.ToolListPayload;
import ai.kumbuka.dispatch.adapter.payload.ToolResultPayload;
import ai.kumbuka.dispatch.domain.Actor;
import ai.kumbuka.dispatch.domain.DispatchException;
import ai.kumbuka.dispatch.surface.AddedCall;
import ai.kumbuka.dispatch.surface.AddedCallSet;
import ai.kumbuka.dispatch.surface.CallerActor;
import ai.kumbuka.dispatch.surface.DeclaredCall;
import ai.kumbuka.dispatch.surface.DefinitionMembers;
import ai.kumbuka.dispatch.surface.PlatformLog;
import ai.kumbuka.dispatch.surface.ProcessVerb;
import ai.kumbuka.dispatch.surface.Refusal;
import ai.kumbuka.dispatch.surface.Surface;
import ai.kumbuka.dispatch.surface.SurfaceException;
import ai.kumbuka.dispatch.surface.Texts;
import ai.kumbuka.dispatch.surface.UnexpectedFailures;
import ai.kumbuka.dispatch.surface.VerbName;
import ai.kumbuka.dispatch.surface.VerbSurface;
import ai.kumbuka.dispatch.tenancy.TenantBound;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.arc.properties.IfBuildProperty;
import io.quarkus.security.Authenticated;
import io.quarkus.security.ForbiddenException;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jspecify.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The assistant surface: the declared calls as MCP tools, over JSON-RPC 2.0 at
 * {@code POST /mcp}, written by hand (C4.1).
 *
 * <p>The methods are {@code initialize}, {@code ping}, {@code tools/list} and
 * {@code tools/call}; a notification takes no answer and is acknowledged with
 * 202. {@code tools/list} is the declaration's projection ({@link McpTools});
 * {@code tools/call} checks the form of the tool's arguments with {@link
 * CallForm}, resolves the scope the call names through {@link VerbSurface},
 * and makes the call through {@link DeclaredCalls}, which checks the one
 * permission the call names: one call of the verb surface, as the REST surface
 * makes it. A call a build adds to an instance is listed and made alike, its
 * form checked by {@link AddedCallForm} and its permission by {@link
 * AddedCallGate} (REA-0029 D12 (3)).
 *
 * <h2>Two kinds of error, kept apart</h2>
 *
 * A fault of the protocol is a JSON-RPC error: an unknown method is -32601;
 * an unknown tool is -32602 with the declared tool names under {@code
 * data.accepts} and no part of the name that arrived (C4.3, DEC-0043 R19). A
 * refused call is a call that was made and answered: a tool result with {@code
 * isError: true} carrying the envelope of every refusal (C4.4).
 *
 * <p>This class is, with {@code RefusalMapper}, the outermost edge: it is
 * where a refusal of a tool call is caught and put into its envelope, and it
 * has the catch-all every adapter has (C8.2, C8.3).
 *
 * <p>Present only where the build says so: {@code kumbuka.local-mcp.enabled},
 * on unless set to {@code false} (C4.6). The declaration is not served here;
 * it is at {@code GET /api/declaration} and nowhere else (C5.1).
 */
@IfBuildProperty(name = "kumbuka.local-mcp.enabled", stringValue = "true", enableIfMissing = true)
@Path("/mcp")
@Authenticated
@TenantBound
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class McpAdapter {

    /** The revision of the MCP protocol this adapter speaks. */
    private static final String PROTOCOL_VERSION = "2025-06-18";

    /** The name this service gives itself in {@code initialize}. */
    private static final String SERVER_NAME = "kumbuka-dispatch";

    private static final String JSONRPC = "2.0";
    private static final String KEY_JSONRPC = "jsonrpc";
    private static final String KEY_ID = "id";
    private static final String KEY_PARAMS = "params";
    private static final String KEY_NAME = "name";
    private static final String KEY_ARGUMENTS = "arguments";
    private static final String ADDRESS = "address";

    /** JSON-RPC's own codes. Protocol faults only — a refused call is not one. */
    private static final int PARSE_ERROR = -32700;
    private static final int METHOD_NOT_FOUND = -32601;
    private static final int INVALID_PARAMS = -32602;

    @Inject DeclaredCalls calls;
    @Inject AddedCallGate addedGate;
    @Inject VerbSurface verbs;
    @Inject CallerActor caller;
    @Inject DefinitionMembers added;
    @Inject AddedCallSet addedCalls;
    @Inject ObjectMapper json;

    /** The service's version, from the build: the POM's version, never a literal (C4.5). */
    @Inject
    @ConfigProperty(name = "quarkus.application.version")
    String version;

    /**
     * One JSON-RPC request. The body is read here and not by the framework, so
     * that a body that is no JSON is answered in the protocol, as its parse
     * error with a null id, and not with the framework's bare 400 (C4.1, C7.2).
     */
    @POST
    public Response rpc(@Nullable String body) {
        Object read;
        try {
            read = body == null || body.isBlank() ? null : json.readValue(body, Object.class);
        } catch (JsonProcessingException unreadable) {
            // The caller's bytes, not a failure of ours: no id could be read,
            // so the answer carries none (JSON-RPC 2.0, section 5).
            return error(null, PARSE_ERROR, Texts.protocol().payloadUnreadable(), null);
        }
        if (!(read instanceof Map<?, ?> request) || !JSONRPC.equals(request.get(KEY_JSONRPC))) {
            return error(null, INVALID_PARAMS, Texts.protocol().envelopeRequired(), null);
        }
        Object id = request.get(KEY_ID);
        Object method = request.get("method");

        // A notification carries no id and takes no answer.
        if (id == null) {
            return Response.accepted().build();
        }

        return switch (method == null ? "" : method.toString()) {
            case "initialize" -> result(id, new InitializePayload(PROTOCOL_VERSION,
                new CapabilitiesPayload(new EmptyPayload()),
                new ServerInfoPayload(SERVER_NAME, version)));
            case "ping" -> result(id, new EmptyPayload());
            case "tools/list" -> result(id, new ToolListPayload(McpTools.declared(added,
                addedCalls.calls())));
            case "tools/call" -> call(id, request.get(KEY_PARAMS));
            // The method that arrived is the caller's and stays with it (DEC-0043 R19).
            default -> error(id, METHOD_NOT_FOUND, Texts.protocol().methodUnknown(), null);
        };
    }

    /**
     * One tool call. A name the service does not declare is a fault of the
     * protocol and answers as one; every other outcome is the call's, made and
     * answered, refused or not.
     */
    private Response call(Object id, @Nullable Object rawParams) {
        Map<?, ?> params = rawParams instanceof Map<?, ?> map ? map : Map.of();
        Object name = params.get(KEY_NAME);
        Optional<ProcessVerb> named = name == null ? Optional.empty()
            : ProcessVerb.byName(Surface.MCP, name.toString());
        Optional<AddedCall> partCall = name == null || named.isPresent() ? Optional.empty()
            : addedCalls.byName(Surface.MCP, name.toString());
        if (named.isEmpty() && partCall.isEmpty()) {
            // The name that arrived is the caller's and stays with it (DEC-0043 R19).
            return error(id, INVALID_PARAMS, Texts.protocol().toolUnknown(),
                new RpcErrorDataPayload(McpTools.names(addedCalls.calls())));
        }
        DeclaredCall verb = named.isPresent() ? named.get() : partCall.orElseThrow();
        VerbName call = verb.verbName(Surface.MCP);
        Map<String, Object> arguments = arguments(params.get(KEY_ARGUMENTS));
        try {
            return result(id, content(named.isPresent() ? make(named.get(), arguments)
                : makeAdded(partCall.orElseThrow(), arguments), false));
        } catch (ForbiddenException notPermitted) {
            // The scope was resolved before the call was made under its
            // permission, so the caller sees it (C1.3); the form was checked,
            // so an address the call names is in the grammar.
            Refusal refused = CallRefusals.ofPermission(verbs, caller.current(), verb,
                Surface.MCP, arguments.get(ADDRESS));
            PlatformLog.refused(PlatformLog.Reason.of(refused.code()));
            return refusal(id, refused);
        } catch (SurfaceException refused) {
            PlatformLog.refused(PlatformLog.Reason.of(refused.refusal().code()));
            return refusal(id, refused.refusal());
        } catch (DispatchException refused) {
            // DEBUG by its code, and WARN where the scope refused (C13.3): the
            // directory below logs nothing, so its line is written here.
            PlatformLog.domainRefused(refused.reason());
            if (refused.reason() == DispatchException.Reason.ADDED_CALL_REFUSED) {
                // A part refused the call it added with a reason of its own:
                // next is read for the caller, as for a refusal of the permission.
                return refusal(id, CallRefusals.ofAddedCall(verbs, caller.current(), refused, call,
                    Surface.MCP, arguments.get(ADDRESS)));
            }
            return refusal(id, CallRefusals.of(refused, call, Surface.MCP));
        } catch (WebApplicationException framework) {
            throw framework;
        } catch (RuntimeException failure) {
            return refusal(id, UnexpectedFailures.refuse(call, failure));
        }
    }

    /**
     * Makes one declared call: its form checked, the scope it names resolved
     * for the check order, and the call made under its permission.
     */
    private Object make(ProcessVerb verb, Map<String, Object> arguments) {
        return switch (verb) {
            case READ_DEFINITION -> {
                CallForm.ReadDefinition read = CallForm.readDefinition(Surface.MCP, arguments);
                Actor actor = caller.current();
                verbs.resolveScope(actor, read.scope());
                yield calls.readDefinition(actor, read.scope(), read);
            }
            case START -> {
                CallForm.Start start = CallForm.start(Surface.MCP, arguments, added);
                Actor actor = caller.current();
                verbs.resolveScope(actor, start.scope());
                yield calls.start(actor, start.scope(), start, Surface.MCP);
            }
            case DEFINE -> {
                DefinitionForm.Define define = DefinitionForm.define(Surface.MCP, arguments,
                    added);
                Actor actor = caller.current();
                verbs.resolveScope(actor, define.scope());
                yield calls.define(actor, define.scope(), define);
            }
            case ACTIVATE -> {
                DefinitionForm.Activate activate = DefinitionForm.activate(Surface.MCP,
                    arguments);
                Actor actor = caller.current();
                verbs.resolveScope(actor, activate.scope());
                yield calls.activate(actor, activate.scope(), activate);
            }
            case CONCLUDE, INSTANCE_WITHDRAW -> {
                CallForm.Close close = CallForm.close(verb, Surface.MCP, arguments);
                Actor actor = caller.current();
                verbs.resolveScope(actor, close.address().scope());
                yield verb == ProcessVerb.CONCLUDE
                    ? calls.conclude(actor, close.scope(), close, Surface.MCP)
                    : calls.instanceWithdraw(actor, close.scope(), close, Surface.MCP);
            }
            case REFERENCE_ATTACH, REFERENCE_DETACH -> {
                CallForm.Refer refer = CallForm.refer(verb, Surface.MCP, arguments);
                Actor actor = caller.current();
                verbs.resolveScope(actor, refer.address().scope());
                yield verb == ProcessVerb.REFERENCE_ATTACH
                    ? calls.referenceAttach(actor, refer.scope(), refer, Surface.MCP)
                    : calls.referenceDetach(actor, refer.scope(), refer, Surface.MCP);
            }
            case CREATE -> {
                CallForm.Create create = CallForm.create(Surface.MCP, arguments, added);
                Actor actor = caller.current();
                verbs.resolveScope(actor, create.scope());
                yield calls.create(actor, create.scope(), create, Surface.MCP);
            }
            case UPDATE -> {
                CallForm.Update update = CallForm.update(Surface.MCP, arguments);
                Actor actor = caller.current();
                verbs.resolveScope(actor, update.address().instance().scope());
                yield calls.update(actor, update.scope(), update, Surface.MCP);
            }
            case DELETE, SEND -> {
                CallForm.OnADraft onADraft = CallForm.onADraft(verb, Surface.MCP, arguments);
                Actor actor = caller.current();
                verbs.resolveScope(actor, onADraft.address().instance().scope());
                yield verb == ProcessVerb.DELETE ? calls.delete(actor, onADraft.scope(), onADraft)
                    : calls.send(actor, onADraft.scope(), onADraft, Surface.MCP);
            }
            case CLAIM, RENEW, RELEASE, DEFER -> hold(verb, arguments);
            case HOLD, RESUME, FAIL, REJECT, WITHDRAW, ASK, ANSWER -> interrupt(verb, arguments);
            case DELIVER, REWORK, ACCEPT -> deliver(verb, arguments);
            case READ, READ_TEXT, READ_OWN_TEXT, READ_FREE_FIELDS, READ_TRACE, READ_APPENDICES ->
                read(verb, arguments);
            case QUERY -> {
                QueryCallForm.Query query = QueryCallForm.query(Surface.MCP, arguments);
                yield calls.query(seeing(query.scope()), query.scope(), query, Surface.MCP);
            }
            case ANNOTATE, RELATE, UNRELATE, TAG_ATTACH, TAG_DETACH, APPENDIX_ATTACH ->
                besideTheWork(verb, arguments);
        };
    }

    /**
     * Makes a call a part added to an instance, as {@link #make} makes every
     * call: its form checked against its declaration, the scope it names
     * resolved, and the call made under the permission it declares (REA-0029
     * D12 (3)).
     */
    private Object makeAdded(AddedCall call, Map<String, Object> arguments) {
        AddedCallForm.Checked checked = AddedCallForm.check(call, Surface.MCP, arguments);
        return addedGate.make(seeing(checked.scope()), checked, Surface.MCP);
    }

    /**
     * Makes one of the calls on a sent task beside the work -- an addendum, an
     * appendix, a curation, a tag -- as {@link #make} makes every call.
     */
    private Object besideTheWork(ProcessVerb verb, Map<String, Object> arguments) {
        return switch (verb) {
            case ANNOTATE -> {
                CallForm.Annotate annotate = CallForm.annotate(Surface.MCP, arguments);
                yield calls.annotate(seeing(annotate.scope()), annotate.scope(), annotate,
                    Surface.MCP);
            }
            case RELATE -> {
                CallForm.Relate relate = CallForm.relate(Surface.MCP, arguments);
                yield calls.relate(seeing(relate.scope()), relate.scope(), relate,
                    Surface.MCP);
            }
            case UNRELATE -> {
                CallForm.OnADraft unrelate = CallForm.onADraft(verb, Surface.MCP, arguments);
                yield calls.unrelate(seeing(unrelate.scope()), unrelate.scope(), unrelate,
                    Surface.MCP);
            }
            case TAG_ATTACH, TAG_DETACH -> {
                CallForm.Tag tag = CallForm.tag(verb, Surface.MCP, arguments);
                Actor actor = seeing(tag.scope());
                yield verb == ProcessVerb.TAG_ATTACH
                    ? calls.tagAttach(actor, tag.scope(), tag, Surface.MCP)
                    : calls.tagDetach(actor, tag.scope(), tag, Surface.MCP);
            }
            case APPENDIX_ATTACH -> {
                AppendixCallForm.AppendixAttach attach =
                    AppendixCallForm.appendixAttach(Surface.MCP, arguments);
                yield calls.appendixAttach(seeing(attach.scope()), attach.scope(), attach,
                    Surface.MCP);
            }
            default -> throw new IllegalArgumentException(verb.call() + " stands in the work");
        };
    }

    /**
     * Makes one of the reads, as {@link #make} makes every call: the
     * scope it names resolved for reading, which neither a lock nor a missing
     * write right refuses.
     */
    private Object read(ProcessVerb verb, Map<String, Object> arguments) {
        return switch (verb) {
            case READ -> {
                ReadCallForm.Read read = ReadCallForm.read(verb, Surface.MCP, arguments);
                yield calls.read(seeing(read.scope()), read.scope(), read, Surface.MCP);
            }
            case READ_TEXT -> {
                ReadCallForm.ReadText read = ReadCallForm.readText(Surface.MCP, arguments);
                yield calls.readText(seeing(read.scope()), read.scope(), read);
            }
            case READ_OWN_TEXT -> {
                ReadCallForm.ReadOwnText read = ReadCallForm.readOwnText(Surface.MCP, arguments);
                yield calls.readOwnText(seeing(read.scope()), read.scope(), read);
            }
            case READ_FREE_FIELDS -> {
                ReadCallForm.Read read = ReadCallForm.read(verb, Surface.MCP, arguments);
                yield calls.readFreeFields(seeing(read.scope()), read.scope(), read, Surface.MCP);
            }
            case READ_TRACE -> {
                ReadCallForm.ReadTrace read = ReadCallForm.readTrace(Surface.MCP, arguments);
                yield calls.readTrace(seeing(read.scope()), read.scope(), read);
            }
            case READ_APPENDICES -> {
                ReadCallForm.ReadAppendices read = ReadCallForm.readAppendices(Surface.MCP,
                    arguments);
                yield calls.readAppendices(seeing(read.scope()), read.scope(), read);
            }
            default -> throw new IllegalArgumentException(verb.call() + " reads no object");
        };
    }

    /**
     * The caller, once the scope a call names is resolved for it, for reading:
     * a writing call decides the lock and the write right itself, after the
     * check of its permission (C8.7).
     */
    private Actor seeing(String scope) {
        Actor actor = caller.current();
        verbs.resolveScope(actor, scope);
        return actor;
    }

    /** Makes one of the calls that deliver a task and judge it, as {@link #make} makes every call. */
    private Object deliver(ProcessVerb verb, Map<String, Object> arguments) {
        return switch (verb) {
            case DELIVER -> {
                DeliveryCallForm.Deliver deliver = DeliveryCallForm.deliver(Surface.MCP,
                    arguments);
                yield calls.deliver(seeing(deliver.scope()), deliver.scope(), deliver,
                    Surface.MCP);
            }
            case REWORK -> {
                DeliveryCallForm.Rework rework = DeliveryCallForm.rework(Surface.MCP, arguments);
                yield calls.rework(seeing(rework.scope()), rework.scope(), rework,
                    Surface.MCP);
            }
            case ACCEPT -> {
                DeliveryCallForm.Accept accept = DeliveryCallForm.accept(Surface.MCP, arguments);
                yield calls.accept(seeing(accept.scope()), accept.scope(), accept,
                    Surface.MCP);
            }
            default -> throw new IllegalArgumentException(verb.call() + " delivers no task");
        };
    }

    /** Makes one of the calls that interrupt or close a task, as {@link #make} makes every call. */
    private Object interrupt(ProcessVerb verb, Map<String, Object> arguments) {
        return switch (verb) {
            case HOLD -> {
                CallForm.Hold hold = CallForm.hold(Surface.MCP, arguments);
                yield calls.hold(seeing(hold.scope()), hold.scope(), hold, Surface.MCP);
            }
            case RESUME -> {
                CallForm.Resume resume = CallForm.resume(Surface.MCP, arguments);
                yield calls.resume(seeing(resume.scope()), resume.scope(), resume,
                    Surface.MCP);
            }
            case FAIL -> {
                CallForm.Fail fail = CallForm.fail(Surface.MCP, arguments);
                yield calls.fail(seeing(fail.scope()), fail.scope(), fail, Surface.MCP);
            }
            case REJECT -> {
                CallForm.Reject reject = CallForm.reject(Surface.MCP, arguments);
                yield calls.reject(seeing(reject.scope()), reject.scope(), reject,
                    Surface.MCP);
            }
            case WITHDRAW -> {
                CallForm.Withdraw withdraw = CallForm.withdraw(Surface.MCP, arguments);
                yield calls.withdraw(seeing(withdraw.scope()), withdraw.scope(), withdraw,
                    Surface.MCP);
            }
            case ASK -> {
                CallForm.Ask ask = CallForm.ask(Surface.MCP, arguments);
                yield calls.ask(seeing(ask.scope()), ask.scope(), ask, Surface.MCP);
            }
            case ANSWER -> {
                CallForm.Answer answer = CallForm.answer(Surface.MCP, arguments);
                yield calls.answer(seeing(answer.scope()), answer.scope(), answer,
                    Surface.MCP);
            }
            default -> throw new IllegalArgumentException(verb.call()
                + " interrupts or closes no task");
        };
    }

    /** Makes one of the calls that hold a task, as {@link #make} makes every call. */
    private Object hold(ProcessVerb verb, Map<String, Object> arguments) {
        return switch (verb) {
            case CLAIM -> {
                CallForm.Claim claim = CallForm.claim(Surface.MCP, arguments);
                yield calls.claim(seeing(claim.scope()), claim.scope(), claim, Surface.MCP);
            }
            case RENEW -> {
                CallForm.Renew renew = CallForm.renew(Surface.MCP, arguments);
                yield calls.renew(seeing(renew.scope()), renew.scope(), renew, Surface.MCP);
            }
            case RELEASE -> {
                CallForm.Release release = CallForm.release(Surface.MCP, arguments);
                yield calls.release(seeing(release.scope()), release.scope(), release,
                    Surface.MCP);
            }
            case DEFER -> {
                CallForm.Defer defer = CallForm.defer(Surface.MCP, arguments);
                yield calls.defer(seeing(defer.scope()), defer.scope(), defer, Surface.MCP);
            }
            default -> throw new IllegalArgumentException(verb.call() + " holds no task");
        };
    }

    /** The arguments of a tool call; none where the envelope carries no object. */
    private static Map<String, Object> arguments(@Nullable Object raw) {
        Map<String, Object> arguments = new LinkedHashMap<>();
        if (raw instanceof Map<?, ?> map) {
            map.forEach((key, value) -> arguments.put(String.valueOf(key), value));
        }
        return arguments;
    }

    private Response refusal(Object id, Refusal refusal) {
        return result(id, content(Payloads.refusal(refusal), true));
    }

    /** The answer twice: as structured content, and as its JSON text for clients that read only text. */
    private ToolResultPayload content(Object payload, boolean isError) {
        return new ToolResultPayload(List.of(new TextContentPayload("text", asJson(payload))),
            payload, isError);
    }

    private String asJson(Object payload) {
        try {
            return json.writeValueAsString(payload);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("an answer could not be written as JSON", e);
        }
    }

    // ======================================================================
    // The JSON-RPC envelope
    // ======================================================================

    private static Response result(Object id, Object payload) {
        return Response.ok(new RpcResultPayload(JSONRPC, id, payload)).build();
    }

    private static Response error(@Nullable Object id, int code, String message,
                                  @Nullable RpcErrorDataPayload data) {
        return Response.ok(new RpcErrorPayload(JSONRPC, id,
            new RpcErrorBodyPayload(code, message, data))).build();
    }
}
