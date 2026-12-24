/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import ai.kumbuka.dispatch.domain.Actor;
import ai.kumbuka.dispatch.domain.AddedCallService;
import ai.kumbuka.dispatch.domain.AddedCallValues;
import ai.kumbuka.dispatch.domain.Appended;
import ai.kumbuka.dispatch.domain.AppendixService;
import ai.kumbuka.dispatch.domain.AppendixView;
import ai.kumbuka.dispatch.domain.DefinitionService;
import ai.kumbuka.dispatch.domain.DefinitionView;
import ai.kumbuka.dispatch.domain.DeliveryCall;
import ai.kumbuka.dispatch.domain.DeliveryService;
import ai.kumbuka.dispatch.domain.DispatchPermission;
import ai.kumbuka.dispatch.domain.ExternalReference;
import ai.kumbuka.dispatch.domain.FreeFieldsView;
import ai.kumbuka.dispatch.domain.HoldingService;
import ai.kumbuka.dispatch.domain.IdempotencyKey;
import ai.kumbuka.dispatch.domain.Instance;
import ai.kumbuka.dispatch.domain.InstanceAddress;
import ai.kumbuka.dispatch.domain.InstanceHeadView;
import ai.kumbuka.dispatch.domain.InstanceService;
import ai.kumbuka.dispatch.domain.InstanceView;
import ai.kumbuka.dispatch.domain.Listing;
import ai.kumbuka.dispatch.domain.Page;
import ai.kumbuka.dispatch.domain.PageRequest;
import ai.kumbuka.dispatch.domain.Provenance;
import ai.kumbuka.dispatch.domain.QueryService;
import ai.kumbuka.dispatch.domain.ReadService;
import ai.kumbuka.dispatch.domain.TaskAddress;
import ai.kumbuka.dispatch.domain.TaskHeadView;
import ai.kumbuka.dispatch.domain.TaskService;
import ai.kumbuka.dispatch.domain.TakeUpService;
import ai.kumbuka.dispatch.domain.TaskView;
import ai.kumbuka.dispatch.domain.TextPart;
import ai.kumbuka.dispatch.domain.TextView;
import ai.kumbuka.dispatch.domain.TraceEntryView;
import ai.kumbuka.dispatch.domain.TransitionService;
import ai.kumbuka.dispatch.platform.Access;
import ai.kumbuka.dispatch.platform.ScopeDirectory;
import ai.kumbuka.dispatch.tenancy.TenantBound;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import org.jspecify.annotations.Nullable;

import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The one entry of both surfaces into the kernel (C1.1).
 *
 * <p>The adapter reads a call, checks its form against the declaration and
 * calls one method of this class, which resolves the scope the caller names
 * and, for a call of the core, makes exactly one call of the kernel in one
 * transaction (C1.4); {@code claim} alone makes its one call outside a
 * transaction, since the kernel records a refused take-up after the claim's
 * own transaction has ended (see there). Nothing here decides whether an act
 * is permitted. A call a replaceable part added is the one call whose act is
 * composed here of more than one call of the kernel, in one transaction: the
 * kernel locks the instance and holds the key before the part writes its act
 * and writes the key after it ({@link #added}), since the part stands between
 * the two.
 *
 * <p>Each call enters this class in the same change that declares it in
 * {@link ProcessVerb}; a call is never offered before it is bound here. A
 * call a part declares in {@link AddedCalls} enters by {@link #added}, the
 * one method every such call takes.
 * {@code read_definition}, the five reads of a task and an instance and
 * {@code query} write no act, resolve their scope for reading, and so write
 * no log line of a completed write; {@code read_definition} writes only the
 * marks of activation the store still waits for (REA-0026 D17, D27). {@code
 * define} and {@code activate} write one line each, naming the call, the
 * version's technical address and the scope's id, and never a selector, a
 * name or a value the version declares. Nor does a line name a filter, a tag
 * token, a reference, the target of a curation, or the title or the body of
 * an appendix. Every act on an instance writes one, naming the call, the
 * instance's technical address and the scope's id, and every call on a task
 * one naming the task's technical address, and nothing a caller or a tenant
 * chose (C13.3, D23): no receipt, no remark, no title, no role, of an
 * {@code ask} no text, label or identifier of its bundle, of an {@code
 * answer} no text, label or identifier it names, and of a {@code deliver} no
 * return, basis, evidence, label, identifier of a criterion, value or free
 * field. The lines of
 * the refusals carry their codes
 * alone, so no title, label, field name, value or text reaches the log
 * (DEC-0051).
 *
 * <p>Every act a call writes here records where it comes from, derived from
 * the verified identity and never from the call: the subject of the token as
 * its actor (D17), the one permission the call checked, the path {@code
 * interface}, and no authentication level, which a call over an interface
 * does not carry. Until delegated identities exist, identity and owner
 * coincide, and the act names no owner beside its actor (REA-0010 section 1).
 */
@ApplicationScoped
@TenantBound
public class VerbSurface {

    @Inject DefinitionService definitions;
    @Inject InstanceService instances;
    @Inject TaskService tasks;
    @Inject HoldingService holdings;
    @Inject TakeUpService takeUps;
    @Inject TransitionService transitions;
    @Inject DeliveryService deliveries;
    @Inject ReadService reads;
    @Inject QueryService queries;
    @Inject AppendixService appendices;
    @Inject AddedCallService addedCalls;
    @Inject AddedCallValues port;
    @Inject AddedCallSet added;
    @Inject ScopeDirectory scopes;

    /**
     * A version of a selector's definition, behind the scope it names: a
     * scope the caller may not see answers {@code NOT_FOUND} as an absent
     * definition does.
     *
     * @param version the number of the version; absent for the one in force
     */
    @Transactional
    public DefinitionView readDefinition(Actor actor, String scope, String selector,
                                         @Nullable Integer version) {
        UUID scopeId = resolve(actor, scope, Access.READ).scopeId();
        return definitions.read(scopeId, selector, version);
    }

    /**
     * {@code define}: a complete version of the type of a selector, written as
     * a draft (REA-0026 D6, D28).
     */
    @Transactional
    public DefinitionView define(Actor actor, String scope, String selector,
                                 DefinitionService.Define content) {
        ScopeDirectory.ScopeAccess resolved = resolve(actor, scope, Access.WRITE);
        return written(ProcessVerb.DEFINE, resolved, definitions.define(resolved.scopeId(),
            resolved.slug(), selector, content, provenance(actor, ProcessVerb.DEFINE)));
    }

    /**
     * {@code activate}: a draft of a selector put in force, and the version in
     * force before it taken out of force (REA-0026 D6, D29).
     */
    @Transactional
    public DefinitionView activate(Actor actor, String scope, String selector, int version) {
        ScopeDirectory.ScopeAccess resolved = resolve(actor, scope, Access.WRITE);
        return written(ProcessVerb.ACTIVATE, resolved, definitions.activate(actor,
            resolved.scopeId(), selector, version, provenance(actor, ProcessVerb.ACTIVATE)));
    }

    /** {@code start}: an instance of a selector, bound to the version in force. */
    @Transactional
    public InstanceView start(Actor actor, String scope, String selector,
                              InstanceService.Start start) {
        ScopeDirectory.ScopeAccess resolved = resolve(actor, scope, Access.WRITE);
        return written(ProcessVerb.START, resolved, instances.start(actor, scope,
            resolved.scopeId(), selector, start, provenance(actor, ProcessVerb.START)));
    }

    /** {@code conclude} and {@code instance_withdraw}: closes a running instance with its return. */
    @Transactional
    public InstanceView close(Actor actor, ProcessVerb verb, InstanceAddress address,
                              InstanceService.Closing closing) {
        Instance.Resolution how = switch (verb) {
            case CONCLUDE -> Instance.Resolution.CONCLUDED;
            case INSTANCE_WITHDRAW -> Instance.Resolution.WITHDRAWN;
            default -> throw new IllegalArgumentException(verb.call() + " closes no instance");
        };
        ScopeDirectory.ScopeAccess resolved = resolve(actor, address.scope(), Access.WRITE);
        return written(verb, resolved, instances.close(actor, address, resolved.scopeId(), how,
            closing, provenance(actor, verb)));
    }

    /** {@code reference_attach}: sets a reference of a running instance. */
    @Transactional
    public InstanceView attach(Actor actor, InstanceAddress address,
                               ExternalReference.Kind kind, String value) {
        ScopeDirectory.ScopeAccess resolved = resolve(actor, address.scope(), Access.WRITE);
        return written(ProcessVerb.REFERENCE_ATTACH, resolved, instances.attach(actor, address,
            resolved.scopeId(), kind, value, provenance(actor, ProcessVerb.REFERENCE_ATTACH)));
    }

    /** {@code reference_detach}: ends a reference of a running instance. */
    @Transactional
    public InstanceView detach(Actor actor, InstanceAddress address,
                               ExternalReference.Kind kind, String value) {
        ScopeDirectory.ScopeAccess resolved = resolve(actor, address.scope(), Access.WRITE);
        return written(ProcessVerb.REFERENCE_DETACH, resolved, instances.detach(actor, address,
            resolved.scopeId(), kind, value, provenance(actor, ProcessVerb.REFERENCE_DETACH)));
    }

    /** {@code create}: a task in draft, in a running instance or the first of a new one. */
    @Transactional
    public TaskView create(Actor actor, String scope, String selector, TaskService.Create create) {
        ScopeDirectory.ScopeAccess resolved = resolve(actor, scope, Access.WRITE);
        return written(ProcessVerb.CREATE, resolved, tasks.create(actor, scope,
            resolved.scopeId(), selector, create, provenance(actor, ProcessVerb.CREATE)));
    }

    /** {@code update}: changes the draft of a task. */
    @Transactional
    public TaskView update(Actor actor, TaskAddress address, TaskService.Update update) {
        ScopeDirectory.ScopeAccess resolved = resolve(actor, address.instance().scope(),
            Access.WRITE);
        return written(ProcessVerb.UPDATE, resolved,
            tasks.update(actor, address, resolved.scopeId(), update));
    }

    /** {@code delete}: deletes a task in draft; answers it as it stood. */
    @Transactional
    public TaskView delete(Actor actor, TaskAddress address, @Nullable String conflictToken) {
        ScopeDirectory.ScopeAccess resolved = resolve(actor, address.instance().scope(),
            Access.WRITE);
        return written(ProcessVerb.DELETE, resolved,
            tasks.delete(actor, address, resolved.scopeId(), conflictToken));
    }

    /** {@code send}: makes the draft of a task its commission. */
    @Transactional
    public TaskView send(Actor actor, TaskAddress address, @Nullable String conflictToken) {
        ScopeDirectory.ScopeAccess resolved = resolve(actor, address.instance().scope(),
            Access.WRITE);
        return written(ProcessVerb.SEND, resolved, tasks.send(actor, address,
            resolved.scopeId(), conflictToken, provenance(actor, ProcessVerb.SEND)));
    }

    /**
     * {@code claim}: takes an open task up, with a receipt and a lease. The
     * one call made outside a transaction of this class: the kernel's claim
     * runs in a transaction of its own, and a take-up the part that admits it
     * hid or refused is recorded in a second one after it (REA-0029 D12 (2)),
     * which a transaction around both would block. The scope is resolved
     * before, in a transaction of its own.
     */
    public TaskView claim(Actor actor, TaskAddress address, HoldingService.Claim claim) {
        ScopeDirectory.ScopeAccess resolved = resolve(actor, address.instance().scope(),
            Access.WRITE);
        return written(ProcessVerb.CLAIM, resolved, takeUps.claim(actor, address,
            resolved.scopeId(), claim, provenance(actor, ProcessVerb.CLAIM)));
    }

    /** {@code renew}: extends the holder's lease. */
    @Transactional
    public TaskView renew(Actor actor, TaskAddress address, HoldingService.Renew renew) {
        ScopeDirectory.ScopeAccess resolved = resolve(actor, address.instance().scope(),
            Access.WRITE);
        return written(ProcessVerb.RENEW, resolved, holdings.renew(actor, address,
            resolved.scopeId(), renew, provenance(actor, ProcessVerb.RENEW)));
    }

    /** {@code release}: gives the task back. */
    @Transactional
    public TaskView release(Actor actor, TaskAddress address, HoldingService.Release release) {
        ScopeDirectory.ScopeAccess resolved = resolve(actor, address.instance().scope(),
            Access.WRITE);
        return written(ProcessVerb.RELEASE, resolved, holdings.release(actor, address,
            resolved.scopeId(), release, provenance(actor, ProcessVerb.RELEASE)));
    }

    /** {@code defer}: gives the task back until an instant. */
    @Transactional
    public TaskView defer(Actor actor, TaskAddress address, HoldingService.Defer defer) {
        ScopeDirectory.ScopeAccess resolved = resolve(actor, address.instance().scope(),
            Access.WRITE);
        return written(ProcessVerb.DEFER, resolved, holdings.defer(actor, address,
            resolved.scopeId(), defer, provenance(actor, ProcessVerb.DEFER)));
    }

    /** {@code hold}: puts the holder's active task on hold. */
    @Transactional
    public TaskView hold(Actor actor, TaskAddress address, TransitionService.Hold hold) {
        ScopeDirectory.ScopeAccess resolved = resolve(actor, address.instance().scope(),
            Access.WRITE);
        return written(ProcessVerb.HOLD, resolved, transitions.hold(actor, address,
            resolved.scopeId(), hold, provenance(actor, ProcessVerb.HOLD)));
    }

    /** {@code ask}: puts the holder's active task on hold for a bundle of questions. */
    @Transactional
    public TaskView ask(Actor actor, TaskAddress address, TransitionService.Ask ask) {
        ScopeDirectory.ScopeAccess resolved = resolve(actor, address.instance().scope(),
            Access.WRITE);
        return written(ProcessVerb.ASK, resolved, transitions.ask(actor, address,
            resolved.scopeId(), ask, provenance(actor, ProcessVerb.ASK)));
    }

    /**
     * {@code answer}: answers the bundle a task waits on and gives the task
     * back to its holder, with a fresh lease.
     */
    @Transactional
    public TaskView answer(Actor actor, TaskAddress address, TransitionService.Answer answer) {
        ScopeDirectory.ScopeAccess resolved = resolve(actor, address.instance().scope(),
            Access.WRITE);
        return written(ProcessVerb.ANSWER, resolved, transitions.answer(actor, address,
            resolved.scopeId(), answer, provenance(actor, ProcessVerb.ANSWER)));
    }

    /** {@code resume}: continues the holder's task on hold, with a fresh lease. */
    @Transactional
    public TaskView resume(Actor actor, TaskAddress address, TransitionService.Resume resume) {
        ScopeDirectory.ScopeAccess resolved = resolve(actor, address.instance().scope(),
            Access.WRITE);
        return written(ProcessVerb.RESUME, resolved, transitions.resume(actor, address,
            resolved.scopeId(), resume, provenance(actor, ProcessVerb.RESUME)));
    }

    /** {@code fail}: closes the holder's task as failed. */
    @Transactional
    public TaskView fail(Actor actor, TaskAddress address, TransitionService.Fail fail) {
        ScopeDirectory.ScopeAccess resolved = resolve(actor, address.instance().scope(),
            Access.WRITE);
        return written(ProcessVerb.FAIL, resolved, transitions.fail(actor, address,
            resolved.scopeId(), fail, provenance(actor, ProcessVerb.FAIL)));
    }

    /** {@code reject}: declines an open task. */
    @Transactional
    public TaskView reject(Actor actor, TaskAddress address, TransitionService.Reject reject) {
        ScopeDirectory.ScopeAccess resolved = resolve(actor, address.instance().scope(),
            Access.WRITE);
        return written(ProcessVerb.REJECT, resolved, transitions.reject(actor, address,
            resolved.scopeId(), reject, provenance(actor, ProcessVerb.REJECT)));
    }

    /** {@code deliver}: delivers the holder's active task with its return. */
    @Transactional
    public TaskView deliver(Actor actor, TaskAddress address, DeliveryCall.Deliver deliver) {
        ScopeDirectory.ScopeAccess resolved = resolve(actor, address.instance().scope(),
            Access.WRITE);
        return written(ProcessVerb.DELIVER, resolved, deliveries.deliver(actor, address,
            resolved.scopeId(), deliver, provenance(actor, ProcessVerb.DELIVER)));
    }

    /** {@code rework}: sends a delivered task back to its holder, with a fresh lease. */
    @Transactional
    public TaskView rework(Actor actor, TaskAddress address, DeliveryCall.Rework rework) {
        ScopeDirectory.ScopeAccess resolved = resolve(actor, address.instance().scope(),
            Access.WRITE);
        return written(ProcessVerb.REWORK, resolved, deliveries.rework(actor, address,
            resolved.scopeId(), rework, provenance(actor, ProcessVerb.REWORK)));
    }

    /** {@code accept}: accepts a delivered task and closes it. */
    @Transactional
    public TaskView accept(Actor actor, TaskAddress address, DeliveryCall.Accept accept) {
        ScopeDirectory.ScopeAccess resolved = resolve(actor, address.instance().scope(),
            Access.WRITE);
        return written(ProcessVerb.ACCEPT, resolved, deliveries.accept(actor, address,
            resolved.scopeId(), accept, provenance(actor, ProcessVerb.ACCEPT)));
    }

    /** {@code withdraw}: withdraws a task and closes it. */
    @Transactional
    public TaskView withdraw(Actor actor, TaskAddress address,
                             TransitionService.Withdraw withdraw) {
        ScopeDirectory.ScopeAccess resolved = resolve(actor, address.instance().scope(),
            Access.WRITE);
        return written(ProcessVerb.WITHDRAW, resolved, transitions.withdraw(actor, address,
            resolved.scopeId(), withdraw, provenance(actor, ProcessVerb.WITHDRAW)));
    }

    /** {@code read} of a task: its head, without its texts and its free fields. */
    @Transactional
    public TaskHeadView readTask(Actor actor, TaskAddress address) {
        return reads.task(actor, address, readable(actor, address.instance().scope()));
    }

    /** {@code read} of an instance: its head, without its texts and its free fields. */
    @Transactional
    public InstanceHeadView readInstance(Actor actor, InstanceAddress address) {
        return reads.instance(actor, address, readable(actor, address.scope()));
    }

    /** {@code read_text} of a task: one part of its texts. */
    @Transactional
    public TextView readTaskText(Actor actor, TaskAddress address, TextPart part) {
        return reads.taskText(actor, address, readable(actor, address.instance().scope()),
            part);
    }

    /** {@code read_text} of an instance: its input or its return. */
    @Transactional
    public TextView readInstanceText(Actor actor, InstanceAddress address, TextPart part) {
        return reads.instanceText(address, readable(actor, address.scope()), part);
    }

    /** {@code read_own_text}: one part of the texts of a task its caller holds or commissioned. */
    @Transactional
    public TextView readOwnText(Actor actor, TaskAddress address, TextPart part) {
        return reads.ownTaskText(actor, address, readable(actor, address.instance().scope()),
            part);
    }

    /** {@code read_free_fields} of a task: the documents of its commission and its return. */
    @Transactional
    public FreeFieldsView<TaskView> readTaskFreeFields(Actor actor, TaskAddress address) {
        return reads.taskFreeFields(actor, address, readable(actor, address.instance().scope()));
    }

    /** {@code read_free_fields} of an instance: the documents of its start and its return. */
    @Transactional
    public FreeFieldsView<InstanceView> readInstanceFreeFields(Actor actor,
                                                               InstanceAddress address) {
        return reads.instanceFreeFields(actor, address, readable(actor, address.scope()));
    }

    /** {@code read_trace}: one page of the acts of an instance. */
    @Transactional
    public Page<TraceEntryView> readTrace(Actor actor, InstanceAddress address,
                                          PageRequest page) {
        return reads.trace(actor, address, readable(actor, address.scope()), page);
    }

    /** {@code query}: one page of the tasks or the instances of a selector. */
    @Transactional
    public Page<Listing.Entry> query(Actor actor, String scope, String selector,
                                     Listing.Query query) {
        return queries.query(actor, scope, readable(actor, scope), selector, query);
    }

    /** {@code tag_attach}: a tag of the scope on a task. */
    @Transactional
    public TaskView tagAttach(Actor actor, TaskAddress address, String token) {
        ScopeDirectory.ScopeAccess resolved = resolve(actor, address.instance().scope(),
            Access.WRITE);
        return written(ProcessVerb.TAG_ATTACH, resolved, tasks.tagAttach(actor, address,
            resolved.scopeId(), token, provenance(actor, ProcessVerb.TAG_ATTACH)));
    }

    /** {@code tag_detach}: ends a tag of a task. */
    @Transactional
    public TaskView tagDetach(Actor actor, TaskAddress address, String token) {
        ScopeDirectory.ScopeAccess resolved = resolve(actor, address.instance().scope(),
            Access.WRITE);
        return written(ProcessVerb.TAG_DETACH, resolved, tasks.tagDetach(actor, address,
            resolved.scopeId(), token, provenance(actor, ProcessVerb.TAG_DETACH)));
    }

    /** {@code appendix_attach}: an appendix to a task, with the ordinal it took. */
    @Transactional
    public Appended appendixAttach(Actor actor, TaskAddress address,
                                   AppendixService.Attach attach) {
        ScopeDirectory.ScopeAccess resolved = resolve(actor, address.instance().scope(),
            Access.WRITE);
        Appended appended = appendices.attach(actor, address, resolved.scopeId(), attach,
            provenance(actor, ProcessVerb.APPENDIX_ATTACH));
        written(ProcessVerb.APPENDIX_ATTACH, resolved, appended.task());
        return appended;
    }

    /** {@code read_appendices}: one page of the appendices of a task. */
    @Transactional
    public Page<AppendixView> readAppendices(Actor actor, TaskAddress address,
                                             PageRequest page) {
        return appendices.read(actor, address, readable(actor, address.instance().scope()),
            page);
    }

    /** {@code annotate}: an addendum to the commission or to an answer of a task. */
    @Transactional
    public TaskView annotate(Actor actor, TaskAddress address, TaskService.Annotate annotate) {
        ScopeDirectory.ScopeAccess resolved = resolve(actor, address.instance().scope(),
            Access.WRITE);
        return written(ProcessVerb.ANNOTATE, resolved, tasks.annotate(actor, address,
            resolved.scopeId(), annotate, provenance(actor, ProcessVerb.ANNOTATE)));
    }

    /**
     * {@code relate}: the task a closed task was curated into. The scope of
     * the target is resolved for reading as the caller sees it, so a target
     * in a scope the caller may not see answers {@code NOT_FOUND}.
     */
    @Transactional
    public TaskView relate(Actor actor, TaskAddress address, @Nullable String conflictToken,
                           TaskAddress target) {
        ScopeDirectory.ScopeAccess resolved = resolve(actor, address.instance().scope(),
            Access.WRITE);
        UUID targetScope = readable(actor, target.instance().scope());
        return written(ProcessVerb.RELATE, resolved, tasks.relate(actor, address,
            resolved.scopeId(), new TaskService.Relate(conflictToken, target, targetScope),
            provenance(actor, ProcessVerb.RELATE)));
    }

    /** {@code unrelate}: ends the curation of a closed task. */
    @Transactional
    public TaskView unrelate(Actor actor, TaskAddress address, @Nullable String conflictToken) {
        ScopeDirectory.ScopeAccess resolved = resolve(actor, address.instance().scope(),
            Access.WRITE);
        return written(ProcessVerb.UNRELATE, resolved, tasks.unrelate(actor, address,
            resolved.scopeId(), conflictToken, provenance(actor, ProcessVerb.UNRELATE)));
    }

    /**
     * A call a replaceable part added to an instance (REA-0029 D12 (3), D15
     * (5)), its form checked, the scope it names resolved for reading and its
     * permission checked by the adapter. Here, in one transaction: the scope
     * resolved for writing, the instance locked, the idempotency key held
     * against the call's name, the instance and the canonical text of its
     * arguments, numbers compared exactly, and only then the call handed to the part with the scope
     * resolved, the instance and the arguments; then the key written, hung on
     * the act the call wrote. A repeat under a spent key with the same
     * arguments answers the instance and is not handed to the part. A refusal
     * of the part or of the port writes nothing: no act, no value, no key.
     * An answered call, a repeat among them, writes the line {@code written}
     * as the core's calls do, naming the call, the instance's technical
     * address and the scope's id, and none of the arguments.
     *
     * @param arguments the arguments under {@code fields} that passed the form
     *                  check, by their declared names
     */
    @Transactional
    public InstanceView added(Actor actor, AddedCall call, InstanceAddress address,
                              Map<String, Object> arguments, IdempotencyKey key) {
        ScopeDirectory.ScopeAccess resolved = resolve(actor, address.scope(), Access.WRITE);
        String digest = AddedCallService.digest(call.name(), address, arguments);
        Optional<InstanceView> repeated = addedCalls.repeated(actor, address,
            resolved.scopeId(), key, digest);
        if (repeated.isPresent()) {
            return written(call, resolved, repeated.get());
        }
        AddedCalls.Made made = new AddedCalls.Made(call, actor, address, resolved.scopeId(),
            arguments, port);
        added.make(made);
        return written(call, resolved, addedCalls.made(actor, address, resolved.scopeId(), key,
            made.act().orElse(null), digest));
    }

    /**
     * The calls open to the caller on the object a call names, for the {@code
     * next} of a refusal of the call's permission (C8.7, REA-0010 D45). The
     * object is read only for a caller holding {@code dispatch.instance.read}
     * over the scope the address names, by the same check as {@code read}
     * makes; for any other caller this answers none, as where the scope holds
     * no such object, so the refusal says no more about an object the caller
     * may not read than about an absent one. For a caller holding it, the
     * calls of the core named are those whose permission it holds over that
     * scope, of a task and of an instance alike, and the calls a part added
     * those open to it in the instance's state; none where the address names
     * no object the scope holds. Writes nothing.
     *
     * <p>Only the refusal is narrowed so: the {@code next} of an answered
     * call is chosen as before.
     *
     * @param address the complete address the call names, a task's or an instance's
     */
    @Transactional
    public List<NextList.Step> openOn(Actor actor, String address, Surface surface) {
        Optional<TaskAddress> task = AddressParser.taskOf(address);
        if (task.isPresent()) {
            String scope = task.get().instance().scope();
            UUID scopeId = readable(actor, scope);
            return overScope(actor, scope)
                .flatMap(reader -> holdings.standing(reader, task.get(), scopeId))
                .map(view -> NextList.ofTask(view.open(), surface))
                .orElse(List.of());
        }
        return AddressParser.instanceOf(address)
            .flatMap(instance -> {
                UUID scopeId = readable(actor, instance.scope());
                return overScope(actor, instance.scope())
                    .flatMap(reader -> instances.standingOf(reader, instance, scopeId));
            })
            .map(view -> NextList.of(view, surface))
            .orElse(List.of());
    }

    /**
     * The caller narrowed to the permissions of the core it holds over the
     * scope named, each asked as the check of a call asks it ({@code
     * ScopePermission}); empty where it does not hold {@code
     * dispatch.instance.read} over the scope. What it holds by name stays its
     * own, as a call a part added asks it over the scope already.
     */
    private static Optional<Actor> overScope(Actor actor, String scope) {
        if (!actor.holds(DispatchPermission.INSTANCE_READ.wireName(), scope)) {
            return Optional.empty();
        }
        Set<DispatchPermission> held = EnumSet.noneOf(DispatchPermission.class);
        for (DispatchPermission permission : DispatchPermission.values()) {
            if (actor.holds(permission.wireName(), scope)) {
                held.add(permission);
            }
        }
        return Optional.of(new Actor(actor.subject(), held, actor.kind(), actor.named()));
    }

    /**
     * Resolves a scope a call names, for reading, and makes no call: for the
     * check order, which answers a scope the caller may not see before the
     * caller's permission (C1.3). The adapter resolves the scope through here
     * before it makes the call under the call's permission, so that a caller
     * without the permission meets {@code NOT_FOUND} for a scope it may not
     * see and the permission refusal only for one it may.
     *
     * <p>A writing call is resolved here too, for reading: the lock of the
     * scope and the caller's write right are object rules, decided after the
     * permission the call declares, by the resolution the call itself makes
     * for writing (C8.7, "Permission before object rules"). A caller lacking
     * the permission is refused for it and learns nothing of the lock.
     */
    @Transactional
    public void resolveScope(Actor actor, String scope) {
        resolve(actor, scope, Access.READ);
    }

    /**
     * The one way to a scope: the platform's directory decides whether the
     * caller may see it and, for a write, whether it may write to it.
     */
    private ScopeDirectory.ScopeAccess resolve(Actor actor, String scope, Access access) {
        return scopes.resolve(actor.subject(), scope, access);
    }

    /** The scope a read names, resolved for reading: a read writes nothing and logs no write. */
    private UUID readable(Actor actor, String scope) {
        return resolve(actor, scope, Access.READ).scopeId();
    }

    /** The line of a completed write, and the instance it wrote. */
    private static InstanceView written(ProcessVerb verb, ScopeDirectory.ScopeAccess scope,
                                        InstanceView instance) {
        PlatformLog.written(verb.verbName(Surface.MCP),
            PlatformLog.TechnicalAddress.of(instance), PlatformLog.ScopeId.of(scope));
        return instance;
    }

    /** The line of a completed write of a call a part added, and the instance it wrote. */
    private static InstanceView written(AddedCall call, ScopeDirectory.ScopeAccess scope,
                                        InstanceView instance) {
        PlatformLog.written(call.verbName(Surface.MCP),
            PlatformLog.TechnicalAddress.of(instance), PlatformLog.ScopeId.of(scope));
        return instance;
    }

    /** The line of a completed write, and the version it wrote. */
    private static DefinitionView written(ProcessVerb verb, ScopeDirectory.ScopeAccess scope,
                                          DefinitionView version) {
        PlatformLog.written(verb.verbName(Surface.MCP),
            PlatformLog.TechnicalAddress.of(version), PlatformLog.ScopeId.of(scope));
        return version;
    }

    /** The line of a completed write, and the task it wrote. */
    private static TaskView written(ProcessVerb verb, ScopeDirectory.ScopeAccess scope,
                                    TaskView task) {
        PlatformLog.written(verb.verbName(Surface.MCP),
            PlatformLog.TechnicalAddress.of(task), PlatformLog.ScopeId.of(scope));
        return task;
    }

    /** Where the acts of a call come from: its actor, its permission, its path. */
    private static Provenance provenance(Actor actor, ProcessVerb verb) {
        return new Provenance(actor.subject(), null, verb.permissions().get(0),
            Provenance.Path.INTERFACE, null);
    }
}
