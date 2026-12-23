/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.adapter.payload;

import ai.kumbuka.dispatch.domain.Actor;
import ai.kumbuka.dispatch.domain.DispatchPermission;
import ai.kumbuka.dispatch.domain.ScopePermission;
import ai.kumbuka.dispatch.surface.ProcessVerb;
import ai.kumbuka.dispatch.surface.Surface;
import ai.kumbuka.dispatch.surface.VerbSurface;
import io.quarkus.security.PermissionsAllowed;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

/**
 * The declared calls, one method each, and the one permission each checks
 * about its caller (DEC-0052, ADR-0053/C10): the method makes its call only
 * for a caller holding it, and checks nothing else about the caller.
 *
 * <p>Each method checks its permission over the scope the call addresses, a
 * {@link ScopePermission} built from its parameter {@code scope}, which the
 * adapter passes as the call's form names it ({@link CallForm.InScope}).
 *
 * <p>One method per call rather than one for all, because the permission is
 * the call's: a single method would check one for every call or none. Both
 * adapters make every call of the core here, once they have checked its form
 * and resolved the scope it names, and every call a replaceable part added at
 * {@link AddedCallGate}, whose permission is a name known only when the build
 * runs; it is the part of the adapter both surfaces share, as
 * the form check is (C1.2, C27.1). A caller without the permission is refused
 * before the call is made, with the security layer's exception, which the
 * adapter's edge answers through {@link CallRefusals#ofPermission}: as {@code
 * SCOPE_READ_ONLY} where the caller holds read permissions only and the call
 * declares another, and as {@code ROLE_INSUFFICIENT} for every other caller
 * (C8.7). The scope is resolved by then, so a scope the caller may not see has
 * already answered {@code NOT_FOUND} (C1.3); the lock of the scope and the
 * write right are decided only after this check, by the call itself.
 *
 * <p>An act on an instance answers the instance, and a call on a task the
 * task, each with the calls open on it named on the surface the caller came
 * through (C6.2); {@code delete} answers the address the draft had. A read
 * answers what it reads, of a task or of an instance as its address names.
 */
@ApplicationScoped
public class DeclaredCalls {

    /** The parameter every call's permission is checked over: the scope the call addresses. */
    private static final String SCOPE = "scope";

    @Inject VerbSurface verbs;

    /** {@code read_definition}, under {@code dispatch.instance.read}. */
    @PermissionsAllowed(value = DispatchPermission.Name.INSTANCE_READ,
        permission = ScopePermission.class, params = SCOPE)
    public DefinitionPayload readDefinition(Actor actor, String scope,
                                            CallForm.ReadDefinition call) {
        return Payloads.definition(
            verbs.readDefinition(actor, call.scope(), call.selector(), call.version()));
    }

    /** {@code define}, under {@code dispatch.schema.manage}. */
    @PermissionsAllowed(value = DispatchPermission.Name.SCHEMA_MANAGE,
        permission = ScopePermission.class, params = SCOPE)
    public DefinitionPayload define(Actor actor, String scope, DefinitionForm.Define call) {
        return Payloads.definition(
            verbs.define(actor, call.scope(), call.selector(), call.content()));
    }

    /** {@code activate}, under {@code dispatch.schema.manage}. */
    @PermissionsAllowed(value = DispatchPermission.Name.SCHEMA_MANAGE,
        permission = ScopePermission.class, params = SCOPE)
    public DefinitionPayload activate(Actor actor, String scope, DefinitionForm.Activate call) {
        return Payloads.definition(
            verbs.activate(actor, call.scope(), call.selector(), call.version()));
    }

    /** {@code start}, under {@code dispatch.instance.start}. */
    @PermissionsAllowed(value = DispatchPermission.Name.INSTANCE_START,
        permission = ScopePermission.class, params = SCOPE)
    public InstancePayload start(Actor actor, String scope, CallForm.Start call, Surface surface) {
        return Payloads.instance(
            verbs.start(actor, call.scope(), call.selector(), call.start()), surface);
    }

    /** {@code conclude}, under {@code dispatch.instance.conclude}. */
    @PermissionsAllowed(value = DispatchPermission.Name.INSTANCE_CONCLUDE,
        permission = ScopePermission.class, params = SCOPE)
    public InstancePayload conclude(Actor actor, String scope, CallForm.Close call,
                                    Surface surface) {
        return Payloads.instance(
            verbs.close(actor, ProcessVerb.CONCLUDE, call.address(), call.closing()), surface);
    }

    /** {@code instance_withdraw}, under {@code dispatch.instance.withdraw}. */
    @PermissionsAllowed(value = DispatchPermission.Name.INSTANCE_WITHDRAW,
        permission = ScopePermission.class, params = SCOPE)
    public InstancePayload instanceWithdraw(Actor actor, String scope, CallForm.Close call,
                                            Surface surface) {
        return Payloads.instance(verbs.close(actor, ProcessVerb.INSTANCE_WITHDRAW,
            call.address(), call.closing()), surface);
    }

    /** {@code reference_attach}, under {@code dispatch.instance.refer}. */
    @PermissionsAllowed(value = DispatchPermission.Name.INSTANCE_REFER,
        permission = ScopePermission.class, params = SCOPE)
    public InstancePayload referenceAttach(Actor actor, String scope, CallForm.Refer call,
                                           Surface surface) {
        return Payloads.instance(
            verbs.attach(actor, call.address(), call.kind(), call.value()), surface);
    }

    /** {@code reference_detach}, under {@code dispatch.instance.refer}. */
    @PermissionsAllowed(value = DispatchPermission.Name.INSTANCE_REFER,
        permission = ScopePermission.class, params = SCOPE)
    public InstancePayload referenceDetach(Actor actor, String scope, CallForm.Refer call,
                                           Surface surface) {
        return Payloads.instance(
            verbs.detach(actor, call.address(), call.kind(), call.value()), surface);
    }

    /** {@code create}, with and without a parent, under {@code dispatch.task.commission}. */
    @PermissionsAllowed(value = DispatchPermission.Name.TASK_COMMISSION,
        permission = ScopePermission.class, params = SCOPE)
    public TaskPayload create(Actor actor, String scope, CallForm.Create call, Surface surface) {
        return Payloads.task(verbs.create(actor, call.scope(), call.selector(), call.create()),
            surface);
    }

    /** {@code update}, under {@code dispatch.task.commission}. */
    @PermissionsAllowed(value = DispatchPermission.Name.TASK_COMMISSION,
        permission = ScopePermission.class, params = SCOPE)
    public TaskPayload update(Actor actor, String scope, CallForm.Update call, Surface surface) {
        return Payloads.task(verbs.update(actor, call.address(), call.update()), surface);
    }

    /** {@code delete}, under {@code dispatch.task.commission}. */
    @PermissionsAllowed(value = DispatchPermission.Name.TASK_COMMISSION,
        permission = ScopePermission.class, params = SCOPE)
    public AddressPayload delete(Actor actor, String scope, CallForm.OnADraft call) {
        return Payloads.deleted(verbs.delete(actor, call.address(), call.conflictToken()));
    }

    /** {@code send}, under {@code dispatch.task.commission}. */
    @PermissionsAllowed(value = DispatchPermission.Name.TASK_COMMISSION,
        permission = ScopePermission.class, params = SCOPE)
    public TaskPayload send(Actor actor, String scope, CallForm.OnADraft call, Surface surface) {
        return Payloads.task(verbs.send(actor, call.address(), call.conflictToken()), surface);
    }

    /** {@code claim}, under {@code dispatch.task.execute}. */
    @PermissionsAllowed(value = DispatchPermission.Name.TASK_EXECUTE,
        permission = ScopePermission.class, params = SCOPE)
    public TaskPayload claim(Actor actor, String scope, CallForm.Claim call, Surface surface) {
        return Payloads.task(verbs.claim(actor, call.address(), call.claim()), surface);
    }

    /** {@code renew}, under {@code dispatch.task.execute}. */
    @PermissionsAllowed(value = DispatchPermission.Name.TASK_EXECUTE,
        permission = ScopePermission.class, params = SCOPE)
    public TaskPayload renew(Actor actor, String scope, CallForm.Renew call, Surface surface) {
        return Payloads.task(verbs.renew(actor, call.address(), call.renew()), surface);
    }

    /** {@code release}, under {@code dispatch.task.execute}. */
    @PermissionsAllowed(value = DispatchPermission.Name.TASK_EXECUTE,
        permission = ScopePermission.class, params = SCOPE)
    public TaskPayload release(Actor actor, String scope, CallForm.Release call, Surface surface) {
        return Payloads.task(verbs.release(actor, call.address(), call.release()), surface);
    }

    /** {@code defer}, under {@code dispatch.task.execute}. */
    @PermissionsAllowed(value = DispatchPermission.Name.TASK_EXECUTE,
        permission = ScopePermission.class, params = SCOPE)
    public TaskPayload defer(Actor actor, String scope, CallForm.Defer call, Surface surface) {
        return Payloads.task(verbs.defer(actor, call.address(), call.defer()), surface);
    }

    /** {@code hold}, under {@code dispatch.task.execute}. */
    @PermissionsAllowed(value = DispatchPermission.Name.TASK_EXECUTE,
        permission = ScopePermission.class, params = SCOPE)
    public TaskPayload hold(Actor actor, String scope, CallForm.Hold call, Surface surface) {
        return Payloads.task(verbs.hold(actor, call.address(), call.hold()), surface);
    }

    /** {@code resume}, under {@code dispatch.task.execute}. */
    @PermissionsAllowed(value = DispatchPermission.Name.TASK_EXECUTE,
        permission = ScopePermission.class, params = SCOPE)
    public TaskPayload resume(Actor actor, String scope, CallForm.Resume call, Surface surface) {
        return Payloads.task(verbs.resume(actor, call.address(), call.resume()), surface);
    }

    /** {@code fail}, under {@code dispatch.task.execute}. */
    @PermissionsAllowed(value = DispatchPermission.Name.TASK_EXECUTE,
        permission = ScopePermission.class, params = SCOPE)
    public TaskPayload fail(Actor actor, String scope, CallForm.Fail call, Surface surface) {
        return Payloads.task(verbs.fail(actor, call.address(), call.fail()), surface);
    }

    /** {@code reject}, under {@code dispatch.task.execute}. */
    @PermissionsAllowed(value = DispatchPermission.Name.TASK_EXECUTE,
        permission = ScopePermission.class, params = SCOPE)
    public TaskPayload reject(Actor actor, String scope, CallForm.Reject call, Surface surface) {
        return Payloads.task(verbs.reject(actor, call.address(), call.reject()), surface);
    }

    /** {@code ask}, under {@code dispatch.task.execute}. */
    @PermissionsAllowed(value = DispatchPermission.Name.TASK_EXECUTE,
        permission = ScopePermission.class, params = SCOPE)
    public TaskPayload ask(Actor actor, String scope, CallForm.Ask call, Surface surface) {
        return Payloads.task(verbs.ask(actor, call.address(), call.ask()), surface);
    }

    /** {@code answer}, under {@code dispatch.task.decide}. */
    @PermissionsAllowed(value = DispatchPermission.Name.TASK_DECIDE,
        permission = ScopePermission.class, params = SCOPE)
    public TaskPayload answer(Actor actor, String scope, CallForm.Answer call, Surface surface) {
        return Payloads.task(verbs.answer(actor, call.address(), call.answer()), surface);
    }

    /** {@code deliver}, under {@code dispatch.task.execute}. */
    @PermissionsAllowed(value = DispatchPermission.Name.TASK_EXECUTE,
        permission = ScopePermission.class, params = SCOPE)
    public TaskPayload deliver(Actor actor, String scope, DeliveryCallForm.Deliver call,
                               Surface surface) {
        return Payloads.task(verbs.deliver(actor, call.address(), call.deliver()), surface);
    }

    /** {@code rework}, under {@code dispatch.task.confirm}. */
    @PermissionsAllowed(value = DispatchPermission.Name.TASK_CONFIRM,
        permission = ScopePermission.class, params = SCOPE)
    public TaskPayload rework(Actor actor, String scope, DeliveryCallForm.Rework call,
                              Surface surface) {
        return Payloads.task(verbs.rework(actor, call.address(), call.rework()), surface);
    }

    /** {@code accept}, under {@code dispatch.task.confirm}. */
    @PermissionsAllowed(value = DispatchPermission.Name.TASK_CONFIRM,
        permission = ScopePermission.class, params = SCOPE)
    public TaskPayload accept(Actor actor, String scope, DeliveryCallForm.Accept call,
                              Surface surface) {
        return Payloads.task(verbs.accept(actor, call.address(), call.accept()), surface);
    }

    /** {@code withdraw} of a task, under {@code dispatch.task.withdraw}. */
    @PermissionsAllowed(value = DispatchPermission.Name.TASK_WITHDRAW,
        permission = ScopePermission.class, params = SCOPE)
    public TaskPayload withdraw(Actor actor, String scope, CallForm.Withdraw call,
                                Surface surface) {
        return Payloads.task(verbs.withdraw(actor, call.address(), call.withdraw()), surface);
    }

    /** {@code read} of a task or an instance, under {@code dispatch.instance.read}. */
    @PermissionsAllowed(value = DispatchPermission.Name.INSTANCE_READ,
        permission = ScopePermission.class, params = SCOPE)
    public HeadPayload read(Actor actor, String scope, ReadCallForm.Read call, Surface surface) {
        return switch (call.target()) {
            case ReadCallForm.OnATask task ->
                Payloads.head(verbs.readTask(actor, task.address()), surface);
            case ReadCallForm.OnAnInstance instance ->
                Payloads.head(verbs.readInstance(actor, instance.address()), surface);
        };
    }

    /** {@code read_text} of a task or an instance, under {@code dispatch.instance.read-text}. */
    @PermissionsAllowed(value = DispatchPermission.Name.INSTANCE_READ_TEXT,
        permission = ScopePermission.class, params = SCOPE)
    public TextPayload readText(Actor actor, String scope, ReadCallForm.ReadText call) {
        return Payloads.text(switch (call.target()) {
            case ReadCallForm.OnATask task -> verbs.readTaskText(actor, task.address(),
                call.part());
            case ReadCallForm.OnAnInstance instance -> verbs.readInstanceText(actor,
                instance.address(), call.part());
        });
    }

    /** {@code read_own_text} of a task, under {@code dispatch.instance.read-text-own}. */
    @PermissionsAllowed(value = DispatchPermission.Name.INSTANCE_READ_TEXT_OWN,
        permission = ScopePermission.class, params = SCOPE)
    public TextPayload readOwnText(Actor actor, String scope, ReadCallForm.ReadOwnText call) {
        return Payloads.text(verbs.readOwnText(actor, call.address(), call.part()));
    }

    /**
     * {@code read_free_fields} of a task or an instance, under {@code
     * dispatch.instance.read-free-fields}.
     */
    @PermissionsAllowed(value = DispatchPermission.Name.INSTANCE_READ_FREE_FIELDS,
        permission = ScopePermission.class, params = SCOPE)
    public HeadPayload readFreeFields(Actor actor, String scope, ReadCallForm.Read call,
                                      Surface surface) {
        return switch (call.target()) {
            case ReadCallForm.OnATask task ->
                Payloads.taskFreeFields(verbs.readTaskFreeFields(actor, task.address()), surface);
            case ReadCallForm.OnAnInstance instance -> Payloads.instanceFreeFields(
                verbs.readInstanceFreeFields(actor, instance.address()), surface);
        };
    }

    /** {@code read_trace} of an instance, under {@code dispatch.instance.read}. */
    @PermissionsAllowed(value = DispatchPermission.Name.INSTANCE_READ,
        permission = ScopePermission.class, params = SCOPE)
    public TracePayload readTrace(Actor actor, String scope, ReadCallForm.ReadTrace call) {
        return Payloads.trace(verbs.readTrace(actor, call.address(), call.page()));
    }

    /**
     * {@code query}, under {@code dispatch.instance.read}: the listing itself
     * holds the control of the instances it answers, so a filter or a sort
     * by a control field asks for nothing more (DEC-0056/C23 in this wave).
     */
    @PermissionsAllowed(value = DispatchPermission.Name.INSTANCE_READ,
        permission = ScopePermission.class, params = SCOPE)
    public ListingPayload query(Actor actor, String scope, QueryCallForm.Query call,
                                Surface surface) {
        return Payloads.listing(verbs.query(actor, call.scope(), call.selector(), call.query()),
            surface);
    }

    /** {@code tag_attach}, under {@code dispatch.task.tag}. */
    @PermissionsAllowed(value = DispatchPermission.Name.TASK_TAG,
        permission = ScopePermission.class, params = SCOPE)
    public TaskPayload tagAttach(Actor actor, String scope, CallForm.Tag call, Surface surface) {
        return Payloads.task(verbs.tagAttach(actor, call.address(), call.token()), surface);
    }

    /** {@code tag_detach}, under {@code dispatch.task.tag}. */
    @PermissionsAllowed(value = DispatchPermission.Name.TASK_TAG,
        permission = ScopePermission.class, params = SCOPE)
    public TaskPayload tagDetach(Actor actor, String scope, CallForm.Tag call, Surface surface) {
        return Payloads.task(verbs.tagDetach(actor, call.address(), call.token()), surface);
    }

    /** {@code appendix_attach}, under {@code dispatch.task.appendix-attach}. */
    @PermissionsAllowed(value = DispatchPermission.Name.TASK_APPENDIX_ATTACH,
        permission = ScopePermission.class, params = SCOPE)
    public TaskPayload appendixAttach(Actor actor, String scope,
                                      AppendixCallForm.AppendixAttach call,
                                      Surface surface) {
        return Payloads.appended(verbs.appendixAttach(actor, call.address(), call.attach()),
            surface);
    }

    /** {@code read_appendices} of a task, under {@code dispatch.instance.read-text}. */
    @PermissionsAllowed(value = DispatchPermission.Name.INSTANCE_READ_TEXT,
        permission = ScopePermission.class, params = SCOPE)
    public AppendicesPayload readAppendices(Actor actor, String scope,
                                            ReadCallForm.ReadAppendices call) {
        return Payloads.appendices(verbs.readAppendices(actor, call.address(), call.page()));
    }

    /** {@code annotate}, under {@code dispatch.task.commission}. */
    @PermissionsAllowed(value = DispatchPermission.Name.TASK_COMMISSION,
        permission = ScopePermission.class, params = SCOPE)
    public TaskPayload annotate(Actor actor, String scope, CallForm.Annotate call,
                                Surface surface) {
        return Payloads.task(verbs.annotate(actor, call.address(), call.annotate()), surface);
    }

    /** {@code relate}, under {@code dispatch.task.commission}. */
    @PermissionsAllowed(value = DispatchPermission.Name.TASK_COMMISSION,
        permission = ScopePermission.class, params = SCOPE)
    public TaskPayload relate(Actor actor, String scope, CallForm.Relate call, Surface surface) {
        return Payloads.task(verbs.relate(actor, call.address(), call.conflictToken(),
            call.curatedIn()), surface);
    }

    /** {@code unrelate}, under {@code dispatch.task.commission}. */
    @PermissionsAllowed(value = DispatchPermission.Name.TASK_COMMISSION,
        permission = ScopePermission.class, params = SCOPE)
    public TaskPayload unrelate(Actor actor, String scope, CallForm.OnADraft call,
                                Surface surface) {
        return Payloads.task(verbs.unrelate(actor, call.address(), call.conflictToken()),
            surface);
    }
}
