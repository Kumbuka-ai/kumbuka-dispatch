/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.repository.ActRepository;
import ai.kumbuka.dispatch.repository.DefinitionRepository;
import ai.kumbuka.dispatch.repository.InstanceRepository;
import ai.kumbuka.dispatch.tenancy.TenantBound;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import org.jspecify.annotations.Nullable;

import java.time.Clock;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * The acts on an instance (REA-0010, catalogue "Acts on an instance"): {@code
 * start} creates one, {@code conclude} and {@code instance_withdraw} close it with its
 * return, and {@code reference_attach} and {@code reference_detach} set and
 * end a reference of a running one.
 *
 * <p>Every act is written by the writer of acts, under the lock of the
 * instance's row, and every act on an existing instance decides on the row as
 * it stands under that lock: a closed instance takes none of them. A closing
 * compares the conflict token it is handed with the instance's under the same
 * lock (C10.2); the token is the time of the instance's last act about no
 * task (operator, 2026-11-24).
 *
 * <p>Closing an instance with unfinished tasks is refused first, and hands out
 * a confirmation computed from the set of those tasks; the same call with that
 * confirmation writes the closing act, then for each unfinished task a {@code
 * withdraw} that refers to the closing act, ends the hold that stands on the
 * task as a {@code withdraw} of the task ends it (D27) and closes the task as
 * withdrawn, and then closes the instance, all in one transaction and under the
 * permission of the closing call (TAR-0004 2.3; the operator's answer of
 * 2026-11-24). The closing act comes first because the store refers to it by
 * key. No closed instance holds an unfinished task.
 *
 * <p>Nothing here checks the caller's permission: the call checked it before
 * it was made, and the provenance it hands in names it. The actor is read for
 * the calls the answer names as open.
 *
 * <p>Logs nothing (DEC-0051, C4).
 */
@ApplicationScoped
@TenantBound
public class InstanceService {

    private final InstanceRepository instances;
    private final DefinitionRepository definitions;
    private final ActRepository actRows;
    private final ActService acts;
    private final TransitionService transitions;
    private final Clock clock;
    private final InstanceValueRows values;

    /**
     * The check of the members the build adds to {@code create} and {@code
     * start}, injected beside the constructor's parts; the community default
     * where the service is built by hand (REA-0029 D10).
     */
    @Inject AddedMembersCheck addedCheck = new CommunityAddedMembersCheck();

    /** The additional store of the added members, as {@link #addedCheck} is injected. */
    @Inject AddedMembersStorage addedStorage = new CommunityAddedMembersStorage();

    /**
     * The calls the build adds to an instance, for the calls open on it, as
     * {@link #addedCheck} is injected; none where the service is built by hand
     * (REA-0029 D12 (3)).
     */
    @Inject AddedInstanceCalls addedCalls = List::of;

    @Inject
    InstanceService(InstanceRepository instances, DefinitionRepository definitions,
                    ActRepository actRows, ActService acts, TransitionService transitions,
                    Clock clock, ControlFieldTypeCheck typeCheck,
                    ControlFieldAdditionalStorage storage) {
        this.instances = instances;
        this.definitions = definitions;
        this.actRows = actRows;
        this.acts = acts;
        this.transitions = transitions;
        this.clock = clock;
        this.values = new InstanceValueRows(instances, typeCheck, storage);
    }

    /**
     * What a start hands in.
     *
     * @param title      the instance's title, never changed (D19)
     * @param input      the input text; absent where the start carries none
     * @param trigger    the trigger reference, stored and never resolved (D4);
     *                   absent where the start carries none
     * @param items      the worklist items the instance serves (D12)
     * @param references the other objects outside the service it serves (D12)
     * @param values     the field values of the start contract, by field name
     * @param added      the members the build adds to the start of an instance that
     *                   arrived, unread (REA-0029 D10); none of the creation of a task
     */
    public record Start(String title, @Nullable String input, @Nullable String trigger,
                        List<String> items, List<String> references,
                        Map<String, Object> values, AddedMembers added) {

        public Start {
            items = List.copyOf(items);
            references = List.copyOf(references);
            values = java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(values));
        }

        /** A start that carries no added member. */
        public Start(String title, @Nullable String input, @Nullable String trigger,
                     List<String> items, List<String> references, Map<String, Object> values) {
            this(title, input, trigger, items, references, values, AddedMembers.none());
        }
    }

    /**
     * What a closing hands in.
     *
     * @param conflictToken    the token of the caller's last read; absent where
     *                         none arrived, which is refused
     * @param confirmation     the confirmation a refusal handed out; absent
     *                         where none arrived
     * @param text             the text of the return
     * @param verdict          the verdict; absent where none is given
     * @param outcome          the outcome label; absent where none is given
     * @param translationBasis the translation basis of the label; absent where
     *                         none is given
     */
    public record Closing(@Nullable String conflictToken, @Nullable String confirmation,
                         String text, @Nullable String verdict, @Nullable String outcome,
                         @Nullable String translationBasis) {
    }

    /**
     * Starts an instance of a selector, bound to the version in force: its
     * title, its start act with the input text, its trigger, its references
     * and its field values, and the projection of those values, in one
     * transaction. The values are checked by the type check the build
     * carries, and the act with its values is handed to the additional store
     * the build carries after its rows are written, in the same transaction
     * (REA-0026 D26).
     *
     * <p>Before anything is read or written the check of the added members is
     * asked once, with the members the build adds to the start that arrived,
     * and its first refusal refuses the start; after everything is written
     * the instance and those members are handed to the additional store of
     * the added members, in the same transaction, whose failure rolls the
     * start back (REA-0029 D10).
     *
     * @param scope    the scope's name, for the address
     * @param scopeId  the scope as the directory resolved it
     * <p>The version in force is the one the marks of its selector name, read
     * after the fill of the marks of the bound tenant (REA-0026 D17, D27, D35): a
     * start made after an activation is bound to the version it put in force,
     * one made before keeps its own.
     *
     * @throws DispatchException {@code NOT_FOUND} where the selector has no
     *         version in force; {@code IDENTITY_KIND_REFUSED} or a refusal of a
     *         member by the check of the added members; a refusal of the start
     *         contract
     */
    @Transactional
    public InstanceView start(Actor actor, String scope, UUID scopeId, String selector,
                              Start start, Provenance provenance) {
        refuseAdded(new AddedMembersAct(AddedMembersAct.Verb.START, scopeId, selector, null,
            actor.subject(), actor.kind(), start.added()));
        Begun begun = begin(actor, scope, scopeId, selector, start, provenance);
        addedStorage.storeInstance(begun.placed(), start.added().instance());
        return begun.view();
    }

    /**
     * An instance begun: as its start answers it, and as the additional store
     * of the added members is handed it.
     */
    record Begun(InstanceView view, PlacedInstance placed) {
    }

    /**
     * Writes the instance of a start, its act, its references and its values,
     * without asking the check of the added members and without handing them
     * to their additional store: {@link #start} does both around it, and the
     * short form of {@code create}, which starts an instance, does both for
     * the whole create (REA-0029 D10).
     */
    Begun begin(Actor actor, String scope, UUID scopeId, String selector, Start start,
                Provenance provenance) {
        definitions.fillMarks();
        DefinitionRepository.Declared declared = definitions.selected(scopeId, selector, null)
            .orElseThrow(InstanceService::absent);
        List<CheckedField> checked = values.checked(declared, start.values());

        Selector counter = instances.lockSelector(scopeId, selector)
            .orElseThrow(InstanceService::absent);
        long number = counter.takeNumber();
        Instance instance = instances.insert(Instance.started(scopeId, declared.version()
            .selectorId(), number, declared.version().id(), start.title(),
            ActService.timeAfter(clock.instant(), null)));

        Act act = acts.write(scopeId, instance.id, Act.Kind.START, Act.State.RUNNING, null,
            provenance);
        if (start.input() != null) {
            instances.insert(new Content(scopeId, act.id(), Content.Kind.INSTANCE_INPUT,
                start.input()));
        }
        if (start.trigger() != null) {
            refer(scopeId, instance, ExternalReference.Kind.TRIGGER, start.trigger(), act);
        }
        for (String item : new LinkedHashSet<>(start.items())) {
            refer(scopeId, instance, ExternalReference.Kind.ITEM, item, act);
        }
        for (String reference : new LinkedHashSet<>(start.references())) {
            refer(scopeId, instance, ExternalReference.Kind.REFERENCE, reference, act);
        }
        values.write(scopeId, instance, act, declared, checked);
        InstanceAddress address = new InstanceAddress(scope, selector, number);
        return new Begun(view(actor, address, instance, declared.version().version()),
            placed(scopeId, address, instance));
    }

    /**
     * Refuses a call where the check of the added members does not admit the
     * kind of the caller's identity for it, as {@code activate} refuses a
     * caller who is not a person, naming no member and no value; otherwise by
     * the first refusal the check answers for it, by its contract refusal code
     * and the path of the member, never its value (REA-0029 D10; in the form
     * of REA-0027 D7; DEC-0059/C13).
     *
     * @throws DispatchException {@code IDENTITY_KIND_REFUSED}, or the first
     *         refusal of the check
     */
    void refuseAdded(AddedMembersAct act) {
        if (!addedCheck.admitsKind(act)) {
            throw new DispatchException(DispatchException.Reason.IDENTITY_KIND_REFUSED);
        }
        List<MemberRefusal> refusals = addedCheck.refusals(act);
        if (refusals.isEmpty()) {
            return;
        }
        MemberRefusal refusal = refusals.get(0);
        if (!act.members().all().containsKey(refusal.member())) {
            throw new IllegalStateException("a refusal of the check of the added members names "
                + "a member the call carries");
        }
        DispatchException.Reason reason = switch (refusal.code()) {
            case CONTRACT_FIELD_UNDECLARED -> DispatchException.Reason.CONTRACT_FIELD_UNDECLARED;
            case CONTRACT_FIELD_MISSING -> DispatchException.Reason.CONTRACT_FIELD_MISSING;
            case CONTRACT_FIELD_MISTYPED -> DispatchException.Reason.CONTRACT_FIELD_MISTYPED;
            case CONTRACT_VALUE_UNENUMERATED ->
                DispatchException.Reason.CONTRACT_VALUE_UNENUMERATED;
        };
        throw new DispatchException(reason, List.of(refusal.path()));
    }

    /** An instance written, as the additional store and the reader of the added members take it. */
    static PlacedInstance placed(UUID scopeId, InstanceAddress address, Instance instance) {
        return new PlacedInstance(UUID.fromString(Objects.requireNonNull(instance.tenantId,
            "an instance written carries its tenant")), scopeId, address, instance.id);
    }

    /**
     * Puts a value written for a field of an instance in force, in the
     * transaction of the act that does so (D18), as {@link
     * InstanceValueRows#project} does.
     *
     * @param accepting the act that accepted the delivery that wrote the
     *                  value; absent for a value the start wrote
     */
    void project(UUID scopeId, long instanceId, FieldValue written, @Nullable Act accepting) {
        values.project(scopeId, instanceId, written, accepting);
    }

    /**
     * Writes the list of a field marked many or with members under the act
     * that writes it (REA-0026 D3, D22; REA-0027 D2, D24, D25).
     */
    void writeList(UUID scopeId, Act act, FieldTree tree, CheckedField checked) {
        values.writeList(scopeId, act, tree, checked);
    }

    /**
     * Puts every list an accepted delivery wrote in force for its instance,
     * in the transaction of the accepting act (REA-0026 D4, D22).
     */
    void projectLists(UUID scopeId, long instanceId, Act accepted) {
        values.projectLists(scopeId, instanceId, accepted,
            instance -> declared(scopeId, instance));
    }

    /**
     * Closes a running instance with its return: {@code concluded} or {@code
     * withdrawn}, by a closing act of that kind.
     *
     * @throws DispatchException {@code NOT_FOUND}, {@code INSTANCE_CLOSED},
     *         {@code CONFLICT_TOKEN_MISSING}, {@code CONFLICT_TOKEN_STALE}, a
     *         refusal of the return, {@code CONFIRMATION_REQUIRED} or {@code
     *         CONFIRMATION_STALE}
     */
    @Transactional
    public InstanceView close(Actor actor, InstanceAddress address, UUID scopeId,
                              Instance.Resolution how, Closing closing,
                              Provenance provenance) {
        Instance instance = running(actor, address, scopeId);
        DefinitionRepository.Declared declared = definitions.bound(scopeId,
                instance.definitionVersionId())
            .orElseThrow(InstanceService::unbound);
        int version = declared.version().version();
        requireToken(actor, address, instance, version, closing.conflictToken());
        ContractCheck.Return checked = ContractCheck.closing(declared, closing.verdict(),
            closing.outcome(), closing.translationBasis());

        Act.Kind kind = how == Instance.Resolution.CONCLUDED ? Act.Kind.CONCLUDE
            : Act.Kind.WITHDRAW;
        List<Task> unfinished = instances.lockUnfinishedTasks(scopeId, instance.id);
        requireConfirmed(kind, address, instance, unfinished, closing.confirmation());

        Act closed = acts.write(scopeId, instance.id, kind, Act.State.CLOSED, null, provenance);
        for (Task task : unfinished) {
            Act cascaded = acts.write(scopeId, instance.id, Act.Kind.WITHDRAW, Act.State.CLOSED,
                task.id(), provenance, closed.id());
            transitions.endHold(scopeId, task, cascaded.id());
            task.withdraw();
        }
        instances.insert(new InstanceReturn(scopeId, closed.id(), checked.verdict(),
            checked.outcomeLabelId()));
        instances.insert(new Content(scopeId, closed.id(), Content.Kind.INSTANCE_RETURN,
            closing.text()));
        if (closing.translationBasis() != null) {
            instances.insert(new Content(scopeId, closed.id(),
                Content.Kind.INSTANCE_TRANSLATION_BASIS, closing.translationBasis()));
        }
        instance.close(how);
        instances.flush();
        return view(actor, address, instance, version);
    }

    /**
     * Sets a reference of a running instance by an act of the kind {@code
     * refer}. A reference the instance already carries is set once: the call
     * writes nothing and answers the instance.
     *
     * @throws DispatchException {@code NOT_FOUND} or {@code INSTANCE_CLOSED}
     */
    @Transactional
    public InstanceView attach(Actor actor, InstanceAddress address, UUID scopeId,
                               ExternalReference.Kind kind, String value,
                               Provenance provenance) {
        Instance instance = running(actor, address, scopeId);
        if (instances.currentReference(scopeId, instance.id, kind, value).isEmpty()) {
            Act act = acts.write(scopeId, instance.id, Act.Kind.REFER, Act.State.RUNNING, null,
                provenance);
            refer(scopeId, instance, kind, value, act);
        }
        return view(actor, address, instance, versionOf(scopeId, instance));
    }

    /**
     * Ends a reference of a running instance by an act of the kind {@code
     * unrefer}, which stands in the reference's column; the reference stays.
     *
     * @throws DispatchException {@code NOT_FOUND}, {@code INSTANCE_CLOSED} or
     *         {@code REFERENCE_ABSENT} where the instance carries no such
     *         reference, or carries it no longer
     */
    @Transactional
    public InstanceView detach(Actor actor, InstanceAddress address, UUID scopeId,
                               ExternalReference.Kind kind, String value,
                               Provenance provenance) {
        Instance instance = running(actor, address, scopeId);
        ExternalReference reference = instances.currentReference(scopeId, instance.id, kind,
                value)
            .orElseThrow(() -> new DispatchException(DispatchException.Reason.REFERENCE_ABSENT,
                List.of("fields.value")));
        Act act = acts.write(scopeId, instance.id, Act.Kind.UNREFER, Act.State.RUNNING, null,
            provenance);
        reference.endBy(act.id());
        instances.flush();
        return view(actor, address, instance, versionOf(scopeId, instance));
    }

    // ======================================================================

    /** The instance at an address, locked, where it runs; refused where it is closed. */
    private Instance running(Actor actor, InstanceAddress address, UUID scopeId) {
        Instance instance = instances.lockInstance(scopeId, address.selector(), address.number())
            .orElseThrow(InstanceService::absent);
        if (!instance.running()) {
            throw new DispatchException(DispatchException.Reason.INSTANCE_CLOSED,
                view(actor, address, instance, versionOf(scopeId, instance)));
        }
        return instance;
    }

    private void requireToken(Actor actor, InstanceAddress address, Instance instance,
                              int version, @Nullable String presented) {
        if (presented == null) {
            throw new DispatchException(DispatchException.Reason.CONFLICT_TOKEN_MISSING);
        }
        InstanceView standing = view(actor, address, instance, version);
        if (!standing.conflictToken().equals(presented)) {
            throw new DispatchException(DispatchException.Reason.CONFLICT_TOKEN_STALE, standing);
        }
    }

    private static void requireConfirmed(Act.Kind kind, InstanceAddress address,
                                         Instance instance, List<Task> unfinished,
                                         @Nullable String presented) {
        if (unfinished.isEmpty()) {
            return;
        }
        String expected = Confirmation.of(kind, instance.id,
            unfinished.stream().map(Task::id).toList());
        if (expected.equals(presented)) {
            return;
        }
        List<String> children = unfinished.stream().map(task -> address.task(task.sub()))
            .toList();
        throw new DispatchException(presented == null
                ? DispatchException.Reason.CONFIRMATION_REQUIRED
                : DispatchException.Reason.CONFIRMATION_STALE,
            children, expected);
    }

    private void refer(UUID scopeId, Instance instance, ExternalReference.Kind kind,
                       String value, Act act) {
        instances.insert(new ExternalReference(scopeId, instance.id, kind, value, act.id()));
    }

    /**
     * An instance as an act on it answers it to the caller, read without a
     * lock: for the calls open to the caller on it. Empty where the scope
     * holds no such instance.
     */
    @Transactional
    public Optional<InstanceView> standingOf(Actor actor, InstanceAddress address,
                                             UUID scopeId) {
        return instances.findInstance(scopeId, address.selector(), address.number())
            .map(instance -> standing(actor, address, instance));
    }

    /**
     * The instance as it stands now, for a refusal of a call on a task of it
     * that names the instance: a task created under a closed instance.
     */
    InstanceView standing(Actor actor, InstanceAddress address, Instance instance) {
        return view(actor, address, instance, versionOf(instance.scopeId, instance));
    }

    /** What the version an instance is bound to declares: the contracts a delivery is held to. */
    DefinitionRepository.Declared declared(UUID scopeId, Instance instance) {
        return definitions.bound(scopeId, instance.definitionVersionId())
            .orElseThrow(InstanceService::unbound);
    }

    private int versionOf(UUID scopeId, Instance instance) {
        return definitions.version(scopeId, instance.definitionVersionId())
            .map(DefinitionVersion::version)
            .orElseThrow(InstanceService::unbound);
    }

    /** The instance as it stands now, with its conflict token and the calls open to the actor. */
    private InstanceView view(Actor actor, InstanceAddress address, Instance instance,
                              int version) {
        String token = actRows.lastInstanceAt(instance.scopeId, instance.id)
            .map(Object::toString)
            .orElse("");
        return new InstanceView(instance.id, address, version, instance.title().orElse(null),
            instance.state(), instance.resolution().orElse(null), token,
            InstanceCall.openTo(actor, instance.running()),
            AddedInstanceCall.openTo(addedCalls.instanceCalls(), actor, address,
                instance.running() ? Instance.State.RUNNING : Instance.State.CLOSED));
    }

    private static DispatchException absent() {
        return new DispatchException(DispatchException.Reason.NOT_FOUND);
    }

    /**
     * The internal error of an instance whose version is not there: every
     * instance the store keeps is bound to a version.
     */
    private static IllegalStateException unbound() {
        return new IllegalStateException("an instance is bound to a version");
    }
}
