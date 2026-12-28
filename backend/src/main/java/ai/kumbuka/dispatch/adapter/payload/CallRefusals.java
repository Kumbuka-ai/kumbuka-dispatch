/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.adapter.payload;

import ai.kumbuka.dispatch.domain.Actor;
import ai.kumbuka.dispatch.domain.DispatchException;
import ai.kumbuka.dispatch.domain.InstanceView;
import ai.kumbuka.dispatch.domain.TaskView;
import ai.kumbuka.dispatch.surface.Argument;
import ai.kumbuka.dispatch.surface.EffectClass;
import ai.kumbuka.dispatch.surface.ArgumentName;
import ai.kumbuka.dispatch.surface.ArgumentPath;
import ai.kumbuka.dispatch.surface.DeclaredCall;
import ai.kumbuka.dispatch.surface.Form;
import ai.kumbuka.dispatch.surface.NextList;
import ai.kumbuka.dispatch.surface.ProcessVerb;
import ai.kumbuka.dispatch.surface.Refusal;
import ai.kumbuka.dispatch.surface.RefusalCode;
import ai.kumbuka.dispatch.surface.Surface;
import ai.kumbuka.dispatch.surface.UnexpectedFailures;
import ai.kumbuka.dispatch.surface.VerbName;
import ai.kumbuka.dispatch.surface.VerbSurface;
import org.jspecify.annotations.Nullable;

import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * A refusal of the domain or of the platform's directory under a call, as the
 * caller is told it. Both edges word it here, after they caught it (C8.2).
 *
 * <p>The domain's message is discarded; the caller reads a declared message.
 * Three causes are one {@code NOT_FOUND}, byte for byte: nothing at the
 * address, a scope the caller may not see, and a caller holding no permission
 * of this service at all, who sees no scope of it (status classes of C8.7,
 * REQ-0017). A scope of a kind this service does not serve is said as such;
 * so are a locked scope and one the caller may only read. A refusal of an act
 * on an instance carries what the domain hands with it: the instance as it
 * stands, the paths of the fields or parts concerned, or the unfinished tasks
 * with the confirmation handed out now; a refusal of the return of a {@code
 * deliver} is worded against the result contract of the task's activity. A
 * refusal of a call on a task carries
 * the task as it stands, or the paths of the fields of its draft concerned;
 * one of a claim or of a holder's call says why the caller does not hold the
 * task -- another holds it, nobody does, or the caller's lease lapsed -- or
 * that its receipt is not the youngest, or that a deferral runs, with the task
 * as it stands and never the receipt; a lease that would end past what the
 * store keeps names the duration. A repeat under a spent key is said as such
 * and names nothing of the key. A read of one's own text by a caller who
 * neither holds the task nor commissioned it is refused as a read of the text
 * an executor holds, for the same three reasons. A page size, a cursor and a
 * sort a trace does not take are said by their declared names, never their
 * values. The activation of a version that is or was in force is said with
 * the version's state and the call that writes a new one; an activation by an
 * identity the token does not name human, as a call reserved for a person.
 * A call a part added that the part refused with a reason of its own is said
 * with the reason and the calls open on the instance ({@link #ofAddedCall}).
 * Every other reason is a defect of ours under this call.
 */
public final class CallRefusals {

    /** The name this service goes by in a stale-token refusal (DEC-0041). */
    private static final String SERVICE = "dispatch";

    /** The effect classes of the calls that name an object: a task or an instance. */
    private static final Set<EffectClass> ON_AN_OBJECT = EnumSet.of(EffectClass.ITEM_READ,
        EffectClass.ITEM_READ_CALL, EffectClass.ITEM_TRANSITION, EffectClass.ITEM_DELETE,
        EffectClass.FIELD_WRITE);

    private CallRefusals() {
    }

    /**
     * The refusal of a call whose permission the caller does not hold (C8.7,
     * REA-0010 D45), of the core's or of one a part added alike (REA-0029 D15
     * (2)). A caller whose permissions are read permissions only,
     * refused a call that declares another, is refused {@code SCOPE_READ_ONLY}
     * with the call alone. Any other caller is refused {@code
     * ROLE_INSUFFICIENT}: where the call names an object, with the calls open
     * to the caller on it as {@code next} ({@link VerbSurface#openOn}); where
     * it names none, the call alone. The object is read for {@code next} only
     * for a caller holding {@code dispatch.instance.read} over the scope the
     * address names, and its steps of the core are those whose permission the
     * caller holds over that scope; for any other caller, and where the scope
     * holds no such object, {@code next} is empty, so the refusal says no more
     * of an object the caller may not read than of an absent one (C8.7).
     *
     * @param address the complete address the call names; absent for a call on a collection
     */
    public static Refusal ofPermission(VerbSurface verbs, Actor actor, DeclaredCall verb,
                                       Surface surface, @Nullable Object address) {
        VerbName call = verb.verbName(surface);
        if (actor.readsOnly() && !verb.readPermission()) {
            return Refusal.scopeReadOnly(call);
        }
        if (!ON_AN_OBJECT.contains(verb.effectClass()) || address == null) {
            return Refusal.ofPermission(call);
        }
        return Refusal.ofPermission(call, verbs.openOn(actor, address.toString(), surface));
    }

    /**
     * The refusal of a call a part added that the part refused with a reason
     * of its own, {@code ADDED_CALL_REFUSED} (REA-0029 D19 (2)): {@code
     * ROLE_INSUFFICIENT} with a message naming the call and the reason, and
     * as {@code next} the calls open to the caller on the instance, read as
     * for a refusal of the permission ({@link #ofPermission}, {@link
     * VerbSurface#openOn}) after the transaction of the call rolled back.
     * Both edges answer it here; the reason travels in the message alone.
     *
     * @param address the complete address of the instance the call names
     */
    public static Refusal ofAddedCall(VerbSurface verbs, Actor actor, DispatchException refused,
                                      VerbName call, Surface surface, @Nullable Object address) {
        Optional<String> reason = refused.addedCallReason();
        if (reason.isEmpty() || address == null) {
            return UnexpectedFailures.refuse(call, refused);
        }
        return Refusal.addedCallRefused(call, reason.get(),
            verbs.openOn(actor, address.toString(), surface));
    }

    /**
     * A refusal of the domain, worded against the call it refused.
     *
     * @param surface the surface the caller came through, which names the
     *                calls a refusal lists as open
     */
    public static Refusal of(DispatchException refused, VerbName call, Surface surface) {
        return switch (refused.reason()) {
            case NOT_FOUND, SCOPE_UNRESOLVED, ACTOR_UNKNOWN -> Refusal.notFound();
            case SCOPE_KIND_UNSUPPORTED -> Refusal.scopeKindUnsupported(call);
            case SCOPE_LOCKED -> Refusal.scopeLocked(call);
            case SCOPE_READ_ONLY -> Refusal.scopeReadOnly(call);
            case INSTANCE_CLOSED -> standing(refused)
                .map(at -> Refusal.instanceClosed(call, situation(at, surface)))
                .orElseGet(() -> UnexpectedFailures.refuse(call, refused));
            case CONFLICT_TOKEN_MISSING -> Refusal.conflictTokenMissing(call);
            case CONFLICT_TOKEN_STALE -> refused.task()
                .map(task -> Refusal.conflictTokenStale(call, NextList.situation(task, surface),
                    task.address().complete(), task.fields(), task.conflictToken(), SERVICE))
                .or(() -> standing(refused)
                    .map(at -> Refusal.instanceTokenStale(call, situation(at, surface),
                        at.address().complete(), at.fields(), at.conflictToken(), SERVICE)))
                .orElseGet(() -> UnexpectedFailures.refuse(call, refused));
            case TRANSITION_NOT_PERMITTED -> refused.task()
                .map(task -> ofState(call, task, surface))
                .orElseGet(() -> UnexpectedFailures.refuse(call, refused));
            case RATIFICATION_NOT_PERMITTED -> refused.task()
                .map(task -> is(call, surface, ProcessVerb.APPENDIX_ATTACH)
                    ? Refusal.notTheAppender(call, NextList.situation(task, surface))
                    : Refusal.notTheAuthor(call, NextList.situation(task, surface)))
                .orElseGet(() -> UnexpectedFailures.refuse(call, refused));
            case TAG_UNKNOWN -> field(refused, call, surface, "tag", Form.TAG_UNKNOWN);
            case TAG_WITHDRAWN -> field(refused, call, surface, "tag", Form.TAG_WITHDRAWN);
            case CURATION_TARGET_SELF -> field(refused, call, surface, "curated_in",
                Form.CURATION_TARGET);
            case ADDENDUM_SUFFIX_EXHAUSTED -> field(refused, call, surface, "part",
                Form.ADDENDA_EXHAUSTED);
            case FILTER_FIELD_UNKNOWN -> Refusal.filterFieldUndeclared(call, refused.offenders());
            case FILTER_VALUE_REFUSED -> ProcessVerb.byName(surface, call.toString())
                .flatMap(verb -> verb.argument(Argument.FIELDS))
                .map(fields -> Refusal.argumentInvalid(call, ArgumentPath.of(fields),
                    refused.unprojected() ? Form.FIELD_UNPROJECTED : Form.FIELD_VALUE,
                    refused.offenders()))
                .orElseGet(() -> UnexpectedFailures.refuse(call, refused));
            case CLAIM_HELD -> unheld(refused, call, surface, Refusal.Unheld.OTHER);
            case CLAIM_REQUIRED -> unheld(refused, call, surface, Refusal.Unheld.NOBODY);
            case LEASE_LAPSED -> unheld(refused, call, surface, Refusal.Unheld.LAPSED);
            case RECEIPT_MISMATCH -> refused.task()
                .map(task -> Refusal.receiptWrong(call, NextList.situation(task, surface)))
                .orElseGet(() -> UnexpectedFailures.refuse(call, refused));
            case DEFERRAL_PENDING -> refused.task()
                .map(task -> Refusal.deferralPending(call, NextList.situation(task, surface)))
                .orElseGet(() -> UnexpectedFailures.refuse(call, refused));
            case LEASE_END_INVALID -> ProcessVerb.byName(surface, call.toString())
                .flatMap(verb -> verb.argument("duration"))
                .map(duration -> Refusal.argumentInvalid(call, ArgumentPath.of(duration),
                    Form.LEASE_END))
                .orElseGet(() -> UnexpectedFailures.refuse(call, refused));
            case DRAFT_INCOMPLETE -> refused.task()
                .map(task -> Refusal.draftIncomplete(call, NextList.situation(task, surface),
                    ProcessVerb.UPDATE.verbName(surface)))
                .orElseGet(() -> UnexpectedFailures.refuse(call, refused));
            case IDEMPOTENCY_KEY_REUSED -> Refusal.idempotencyKeyReused(call);
            case VERSION_ACTIVATED -> refused.versionState()
                .map(state -> Refusal.versionActivated(call, state,
                    ProcessVerb.DEFINE.verbName(surface)))
                .orElseGet(() -> UnexpectedFailures.refuse(call, refused));
            case IDENTITY_KIND_REFUSED -> Refusal.ofPerson(call);
            case TAKE_UP_REFUSED -> Refusal.takeUpRefused(call);
            case LISTING_REFUSED -> Refusal.listingRefused(call, refused.offenders());
            case ACTIVITY_MISSING -> Refusal.ofDraft(call, RefusalCode.Message.ACTIVITY_MISSING,
                refused.offenders());
            case ACTIVITY_UNDECLARED -> Refusal.ofDraft(call,
                RefusalCode.Message.ACTIVITY_UNDECLARED, refused.offenders());
            case CONCERNS_UNRELATED -> Refusal.ofDraft(call,
                RefusalCode.Message.CONCERNS_UNRELATED, refused.offenders());
            case CONFIRMATION_REQUIRED, CONFIRMATION_STALE -> refused.confirmation()
                .map(confirmation -> Refusal.tasksUnfinished(call, refused.offenders(),
                    confirmation,
                    refused.reason() == DispatchException.Reason.CONFIRMATION_STALE))
                .orElseGet(() -> UnexpectedFailures.refuse(call, refused));
            case CONTRACT_FIELD_MISSING -> contract(call, contractRule(call, surface,
                RefusalCode.Message.DEFINITION_ENTRY_MISSING,
                RefusalCode.Message.RESULT_FIELD_MISSING,
                RefusalCode.Message.CONTRACT_FIELD_MISSING), refused);
            case CONTRACT_FIELD_UNDECLARED -> contract(call, contractRule(call, surface,
                RefusalCode.Message.DEFINITION_ENTRY_UNDECLARED,
                RefusalCode.Message.RESULT_FIELD_UNDECLARED,
                RefusalCode.Message.CONTRACT_FIELD_UNDECLARED), refused);
            case CONTRACT_FIELD_MISTYPED -> contract(call, contractRule(call, surface,
                RefusalCode.Message.DEFINITION_ENTRY_MISTYPED,
                RefusalCode.Message.CONTRACT_FIELD_MISTYPED,
                RefusalCode.Message.CONTRACT_FIELD_MISTYPED), refused);
            case CONTRACT_VALUE_UNENUMERATED -> contract(call, contractRule(call, surface,
                RefusalCode.Message.DEFINITION_ENTRY_UNENUMERATED,
                RefusalCode.Message.CONTRACT_VALUE_UNENUMERATED,
                RefusalCode.Message.CONTRACT_VALUE_UNENUMERATED), refused);
            case RETURN_PART_MISSING -> contract(call, delivers(call, surface)
                ? RefusalCode.Message.DELIVERY_PART_MISSING
                : RefusalCode.Message.RETURN_PART_MISSING, refused);
            case RETURN_OUTCOME_UNDECLARED -> contract(call, delivers(call, surface)
                ? RefusalCode.Message.DELIVERY_OUTCOME_UNDECLARED
                : RefusalCode.Message.RETURN_OUTCOME_UNDECLARED, refused);
            case RETURN_BASIS_UNLABELLED -> contract(call,
                RefusalCode.Message.RETURN_BASIS_UNLABELLED, refused);
            case REFERENCE_ABSENT -> is(call, surface, ProcessVerb.ANNOTATE)
                ? field(refused, call, surface, "part", Form.ADDENDUM_TARGET)
                : contract(call, RefusalCode.Message.REFERENCE_ABSENT, refused);
            case PAGE_SIZE_REJECTED -> Refusal.pageSizeRejected(call, refused.offenders());
            case CURSOR_MALFORMED -> Refusal.cursorMalformed(call, call, refused.offenders());
            case CURSOR_FOREIGN -> foreign(refused, call, surface);
            case SORT_UNDECLARED -> sortUndeclared(refused, call, surface);
            default -> UnexpectedFailures.refuse(call, refused);
        };
    }

    /**
     * A sort a call does not take: of {@code query} by a field a version
     * marks many, which the kernel names beside {@code sort} (REA-0026 D32),
     * or by anything else it does not take, a field of a type the listing
     * does not compare named beside {@code sort} as well (REA-0027 D24); of
     * every other call by its keys.
     */
    private static Refusal sortUndeclared(DispatchException refused, VerbName call,
                                          Surface surface) {
        if (!is(call, surface, ProcessVerb.QUERY)) {
            return Refusal.sortUndeclared(call, refused.offenders());
        }
        return refused.offenders().size() > 1 && !refused.unprojected()
            ? Refusal.sortUndeclaredOfAList(call, refused.offenders())
            : Refusal.sortUndeclaredOfAListing(call, refused.offenders());
    }

    /**
     * A refusal by state: of an addendum to a delivered task, worded as the
     * rework that sends the answer back (TAR-0004 section 2.5); of every other
     * call by its situation.
     */
    private static Refusal ofState(VerbName call, TaskView task, Surface surface) {
        Refusal.Situation at = NextList.situation(task, surface);
        if (is(call, surface, ProcessVerb.ANNOTATE) && "delivered".equals(task.state())) {
            return Refusal.addendumAfterDelivery(call, at,
                ProcessVerb.REWORK.verbName(surface));
        }
        return Refusal.ofState(call, at, task.closed());
    }

    /**
     * A kernel refusal of the value of one declared argument under {@code
     * fields}, worded by the form it takes; the paths the kernel gives travel
     * in {@code data.offenders}.
     */
    private static Refusal field(DispatchException refused, VerbName call, Surface surface,
                                 String name, Form form) {
        return ProcessVerb.byName(surface, call.toString())
            .flatMap(verb -> verb.field(name))
            .map(argument -> Refusal.argumentInvalid(call, ArgumentPath.of(argument), form,
                refused.offenders()))
            .orElseGet(() -> UnexpectedFailures.refuse(call, refused));
    }

    /** Whether the refused call is the one named. */
    private static boolean is(VerbName call, Surface surface, ProcessVerb verb) {
        return ProcessVerb.byName(surface, call.toString()).filter(verb::equals).isPresent();
    }

    /**
     * A cursor of another listing: the arguments whose values differ from the
     * listing that handed it out, each by its declared name. The scope, the
     * selector and the instance a trace continues are all named by its
     * address, so a difference in any of them names {@code address}.
     */
    private static Refusal foreign(DispatchException refused, VerbName call, Surface surface) {
        return ProcessVerb.byName(surface, call.toString())
            .flatMap(verb -> verb.argument("after").map(after -> {
                Argument address = verb.declared("address");
                List<ArgumentName> differs = refused.offenders().stream()
                    .map(name -> verb.argument(name).orElse(address))
                    .distinct()
                    .map(ArgumentName::of)
                    .toList();
                return Refusal.cursorForeign(call, differs, ArgumentPath.of(after));
            }))
            .orElseGet(() -> UnexpectedFailures.refuse(call, refused));
    }

    private static Optional<InstanceView> standing(DispatchException refused) {
        return refused.standing();
    }

    /**
     * A holder's call, or a claim, by a caller who does not hold the task: the
     * task as it stands, its state and the calls open, and why. A read of the
     * caller's own text is worded as a read of the text an executor holds.
     */
    private static Refusal unheld(DispatchException refused, VerbName call, Surface surface,
                                  Refusal.Unheld why) {
        boolean reading = ProcessVerb.byName(surface, call.toString())
            .filter(ProcessVerb.READ_OWN_TEXT::equals)
            .isPresent();
        return refused.task()
            .map(task -> Refusal.notTheHolder(call, NextList.situation(task, surface), why,
                reading))
            .orElseGet(() -> UnexpectedFailures.refuse(call, refused));
    }

    private static Refusal contract(VerbName call, RefusalCode.Message rule,
                                    DispatchException refused) {
        return Refusal.ofContract(call, rule, refused.offenders());
    }

    /**
     * The rule a contract refusal code is worded by for the refused call: of
     * {@code define} against an entry of the version it declares, which the
     * type check of the definition names by its position (REA-0027 D7, D22);
     * of {@code deliver} against the result contract; of every other call
     * against the start contract.
     */
    private static RefusalCode.Message contractRule(VerbName call, Surface surface,
                                                    RefusalCode.Message ofDefine,
                                                    RefusalCode.Message ofDelivery,
                                                    RefusalCode.Message ofStart) {
        if (is(call, surface, ProcessVerb.DEFINE)) {
            return ofDefine;
        }
        return delivers(call, surface) ? ofDelivery : ofStart;
    }

    /**
     * Whether the refused call is {@code deliver}, whose return is held to the
     * result contract of the task's activity, not to the start contract or
     * the version, and is worded so.
     */
    private static boolean delivers(VerbName call, Surface surface) {
        return ProcessVerb.byName(surface, call.toString())
            .filter(ProcessVerb.DELIVER::equals)
            .isPresent();
    }

    /** Where the instance stands, for the caller: its state and the calls open to it. */
    private static Refusal.Situation situation(InstanceView at, Surface surface) {
        return new Refusal.Situation(at.state(), NextList.of(at, surface), null);
    }
}
