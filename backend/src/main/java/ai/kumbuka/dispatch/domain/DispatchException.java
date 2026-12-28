/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Objects;

/**
 * A typed refusal, naming what was refused and why.
 *
 * <p>Every refusal in this service carries a {@link Reason} rather than a
 * message. A caller that has to match on prose is a caller that breaks when
 * somebody improves the wording, and an adapter that cannot tell "you may not
 * do that yet" from "that does not exist" cannot map either onto its own
 * protocol without guessing.
 *
 * <p>A refusal carries no prose. What a caller reads is a text of the
 * service's bundles, which the adapter chooses by the reason and the call
 * (C12.1); the exception's own message is the reason's name, for a stack
 * trace, and names nothing the caller sent. The one text a refusal carries is
 * the reason a build gives for refusing a call it added ({@link
 * #addedCallRefused}), which the caller is told inside the bundle's message.
 */
public class DispatchException extends RuntimeException {

    public enum Reason {
        /** The verb is not permitted from the current status. */
        TRANSITION_NOT_PERMITTED,

        /** The selector was never declared in this scope. */
        SELECTOR_NOT_DECLARED,
        /**
         * Letter suffixes past `z` are deferred, so an addendum to a text that
         * carries twenty-six is refused rather than wrapped.
         */
        ADDENDUM_SUFFIX_EXHAUSTED,
        /** The scope could not be resolved against the platform's read contract. */
        SCOPE_UNRESOLVED,

        /**
         * The scope is of a kind this service does not serve.
         *
         * <p>A category statement and not a permission one. The platform's
         * read contract answers for every service, so it publishes private
         * scopes too; a private scope is a per-tenant container for memory
         * content and a task has no meaning in one. The caller is told
         * what the scheme carries, so that it stops rather than retries with
         * another token.
         *
         * <p>Declared under this name deliberately: the condition is the same
         * on every service behind the same contract, and a code that differed
         * per service would be two vocabularies for one condition (DEC-0042).
         */
        SCOPE_KIND_UNSUPPORTED,

        /**
         * The caller may read this scope but not write to it.
         *
         * <p>The write right is the platform's answer about the membership,
         * over a service channel. It is not about the task, not about the
         * caller's capacity, and not lifted by anything this service offers —
         * which is why it is its own reason rather than a reuse of the
         * transition refusal that would send the caller back to retry.
         */
        SCOPE_READ_ONLY,

        /**
         * The scope is locked, so it refuses every write.
         *
         * <p>Apart from {@link #SCOPE_READ_ONLY} because the remedies differ:
         * a lock is lifted where it was set, a missing write right is lifted
         * by whoever administers the membership. The platform derives the
         * write right as "not locked and …", so a locked scope also carries no
         * write right — the check order is what keeps this reason reachable,
         * and it is asserted rather than left to the reading order of a
         * method.
         */
        SCOPE_LOCKED,
        /** The session settings the read contract needs were not bound. */
        SESSION_NOT_BOUND,
        /** No task at that address. */
        NOT_FOUND,
        /** The caller has no subject, or does not hold the permission the call checks. */
        ACTOR_UNKNOWN,
        /**
         * An addendum came from another identity than the one that wrote the
         * text it supplements: the identity that sent the commission in force,
         * and for an answer the one that gave it (D17, D40).
         *
         * <p>Its own reason rather than a reuse of the transition refusal: the
         * call IS permitted from this state, just not to this caller, and an
         * adapter that could not tell the two apart would report "you cannot
         * do that yet" where the truth is "not you, ever".
         */
        RATIFICATION_NOT_PERMITTED,
        /**
         * A claim is required for what was asked, the caller holds none, and
         * nobody else holds the task either.
         */
        CLAIM_REQUIRED,
        /**
         * Another identity holds the task: a claim of it, or a holder's call
         * by a caller who does not hold it.
         */
        CLAIM_HELD,
        /** The receipt presented is not the youngest one of the caller's holding. */
        RECEIPT_MISMATCH,
        /**
         * A lease would end at or after the year 294276, the last the store
         * keeps an instant in: the time of its act plus the duration named.
         */
        LEASE_END_INVALID,

        /**
         * A listing was narrowed by a field this scheme does not filter on.
         *
         * <p>Refused rather than ignored. An ignored filter answers with the
         * full set, which looks exactly like a correct narrow answer and gives
         * the caller nothing to notice it by — the one failure mode of a
         * filter that is worse than an outright refusal.
         */
        FILTER_FIELD_UNKNOWN,

        /**
         * A declared filter field carried a value it cannot take.
         *
         * <p>Its own reason rather than a reuse of the one above: the caller
         * asked for the right thing in the wrong terms, and matching it
         * against nothing would answer "there is nothing here" to a question
         * that was never asked.
         */
        FILTER_VALUE_REFUSED,

        /**
         * A page size outside 1 to {@link PageRequest#MAX_PAGE_SIZE}.
         *
         * <p>Refused rather than clamped: a page silently cut to the bound
         * reads as the whole list.
         */
        PAGE_SIZE_REJECTED,

        /** A cursor this service did not hand out, in any version it reads. */
        CURSOR_MALFORMED,

        /**
         * A cursor handed out for another listing: another scope, selector,
         * filter, sort key or direction.
         *
         * <p>Its own reason rather than a malformed cursor, because the remedy
         * differs: the cursor is sound, and the call it came with is not the
         * one that produced it.
         */
        CURSOR_FOREIGN,

        /** A sort key or direction a listing does not declare. */
        SORT_UNDECLARED,

        /**
         * A curation named the task being curated as its own target.
         *
         * <p>Its own reason rather than a reuse of a filter refusal, which is
         * what it borrowed before. A surface has to word this one specifically
         * — the contract makes it {@code ARGUMENT_INVALID} on {@code into} —
         * and a reason shared with three other faults cannot be worded
         * specifically without reading the kernel's sentence, which is the one
         * thing a message may not do.
         */
        CURATION_TARGET_SELF,

        /**
         * The same idempotency key was presented for a different call.
         *
         * <p>The key says "this is the call I already made". Answering with
         * the first call's answer would discard this call's content silently,
         * so the only answer that cannot lose a write is a refusal.
         */
        IDEMPOTENCY_KEY_REUSED,


        /**
         * A former holder called after its lease ended.
         *
         * <p>Apart from {@link #CLAIM_REQUIRED} because the caller did hold
         * the task, and what it needs to learn is that its time ran out — not
         * that it never had the task. Raised by the task kernel only.
         */
        LEASE_LAPSED,

        /**
         * A claim arrived before the instant a {@code defer} named.
         *
         * <p>The concept names this reason {@code NOT_BEFORE}, after the
         * attribute. That spelling leads with the negation, which the form
         * rule of refusal reasons refuses for every reason added after it; the
         * subject here is the deferral, and its state is that it still runs.
         */
        DEFERRAL_PENDING,

        /**
         * The call would close an instance that has unfinished tasks.
         *
         * <p>Names each task and hands out a confirmation; the same call
         * repeated with it closes the instance with them.
         */
        CONFIRMATION_REQUIRED,

        /** The set of unfinished tasks changed since the confirmation was handed out. */
        CONFIRMATION_STALE,


        /**
         * A call that is fenced by the conflict token arrived without one.
         *
         * <p>The same condition the surface has refused under this name since
         * the conflict token existed; the task kernel checks the token itself
         * (concept section 2.3, check 5), so the reason moves into the
         * kernel's catalogue under the name it already carries on the wire.
         */
        CONFLICT_TOKEN_MISSING,

        /** The conflict token presented is not the one the task holds. */
        CONFLICT_TOKEN_STALE,

        /**
         * A tag was named by a token the task's scope does not declare, or
         * declares in a scope the caller may not see (sprint/210). The
         * vocabulary is the platform's; the refusal names the argument, never
         * the token.
         */
        TAG_UNKNOWN,

        /**
         * A tag the platform withdrew was to be attached: a withdrawn tag takes
         * no further task, and the tasks that carry it keep it.
         */
        TAG_WITHDRAWN,

        /**
         * A field the start contract of the version marks required did not
         * arrive (DEC-0056/C7). The offenders name the field by its path.
         */
        CONTRACT_FIELD_MISSING,

        /**
         * A field arrived that the start contract of the version does not name
         * (DEC-0056/C7, D9). Its name is the caller's and is not repeated: the
         * offenders name the fields the contract names instead.
         */
        CONTRACT_FIELD_UNDECLARED,

        /** A field value of another type than its field's (DEC-0056/C7, D8). */
        CONTRACT_FIELD_MISTYPED,

        /** A choice outside the enumeration of its field (DEC-0056/C7). */
        CONTRACT_VALUE_UNENUMERATED,

        /**
         * A part of an instance's return the version requires, or a label
         * requires, did not arrive: the verdict, the outcome label, or the
         * translation basis of a label. The offenders name the part.
         */
        RETURN_PART_MISSING,

        /** An outcome label that is no label of the instance's version. */
        RETURN_OUTCOME_UNDECLARED,

        /**
         * A translation basis arrived without an outcome label (REA-0010 D38,
         * data model A.5): a basis translates the result into its label, so it
         * stands with one or not at all. Its own reason rather than a part
         * missing, because nothing is missing: a part is there that may not be.
         */
        RETURN_BASIS_UNLABELLED,

        /**
         * A reference was to be ended that the instance does not carry, or
         * carries no longer: a reference ends once, and its ending stays.
         * Raised besides where an addendum names a part, a criterion or a
         * question the task carries no text of (D42); the offenders name the
         * argument.
         */
        REFERENCE_ABSENT,

        /** An act on an instance that is closed: a closed instance takes none. */
        INSTANCE_CLOSED,

        /**
         * A task was created in a version that declares more than one
         * activity, and named none (REA-0010 S5): only the one activity of a
         * version is taken without being named.
         */
        ACTIVITY_MISSING,

        /** An activity the version of the task's instance does not declare. */
        ACTIVITY_UNDECLARED,

        /**
         * The task a draft is to concern is no other task of the draft's own
         * instance: the store keys a concerned task to the same instance.
         */
        CONCERNS_UNRELATED,

        /**
         * A draft was to be sent that names no activity: a commission carries
         * one (REA-0010 S5), and a draft gains it by {@code update}.
         */
        DRAFT_INCOMPLETE,

        /**
         * A version was to be put in force that is or was in force, or is no
         * draft (REA-0026 D6, D29): a version enters force once, and going back
         * is a new version written with {@code define}. Carries the state of
         * the version.
         */
        VERSION_ACTIVATED,

        /**
         * A call reserved for a person came from an identity whose token does
         * not name it human: technical, internal, or no kind at all (REA-0026
         * D7, D29; DEC-0058/C1). Its own reason beside the permission, because
         * the caller holds the permission and still may not make the call.
         */
        IDENTITY_KIND_REFUSED,

        /**
         * A claim the part that admits a take-up refused for this caller
         * (REA-0029 D12 (2)): its own reason beside the permission, because the
         * caller holds the permission and the task stands open to it, and still
         * may not take it up. Carries nothing: the reason the part gave is
         * recorded with the act {@code take_up_refused} and never answered.
         */
        TAKE_UP_REFUSED,

        /**
         * A listing named a control field the read filter does not let this
         * caller list by (REA-0027 D26): its own reason beside the permission,
         * because the caller holds the permission to list and still may not
         * list by this field. Names the field by its path, beside {@code sort}
         * where the sort named it, and nothing of the value or the rule.
         */
        LISTING_REFUSED,

        /**
         * A call a build adds to an instance that the build refused with a
         * reason of its own (REA-0029 D19 (2)): its own reason beside the
         * permission, because the caller holds the permission the call
         * declares and the build still does not let it make the call. The one
         * refusal that carries a text: the build's reason, in its form, which
         * the caller is told in the message ({@link #addedCallRefused}).
         */
        ADDED_CALL_REFUSED
    }

    /** The most characters the reason of {@link Reason#ADDED_CALL_REFUSED} has. */
    public static final int ADDED_CALL_REASON_MAX = 500;

    private final transient Reason reason;
    private final transient List<String> offenders;
    /** The confirmation this refusal hands out; absent on every refusal but one. */
    private final transient @Nullable String confirmation;
    /**
     * The instance the refusal concerns, as it stands, for a refusal that
     * names its state and the calls open on it; absent on every other.
     */
    private final transient @Nullable InstanceView standing;
    /**
     * The task the refusal concerns, as it stands, for a refusal that names
     * its state and the calls open on it; absent on every other.
     */
    private final transient @Nullable TaskView task;
    /**
     * The state of the definition version the refusal concerns, for a
     * refusal of its activation; absent on every other.
     */
    private final transient @Nullable String versionState;
    /**
     * Whether a refusal of a listing's filter or sort concerns a field of no
     * type the listing compares (REA-0027 D24); false on every other refusal.
     */
    private final transient boolean unprojected;
    /**
     * The reason a build gave for refusing a call it added, in its form;
     * absent on every refusal but {@link Reason#ADDED_CALL_REFUSED}.
     */
    private final transient @Nullable String addedCallReason;

    public DispatchException(Reason reason) {
        this(reason, List.of());
    }

    /**
     * A refusal that is a failure of ours, with the developer's note on what
     * failed as its cause; the note reaches no caller and no log line.
     */
    public DispatchException(Reason reason, Throwable cause) {
        this(reason);
        initCause(cause);
    }

    public DispatchException(Reason reason, List<String> offenders) {
        this(reason, offenders, null);
    }

    /**
     * A refusal that hands out a confirmation.
     *
     * <p>Only {@link Reason#CONFIRMATION_REQUIRED} and {@link
     * Reason#CONFIRMATION_STALE} carry one: the value the caller repeats its
     * call with to confirm that the named tasks are to be withdrawn.
     */
    public DispatchException(Reason reason, List<String> offenders,
                             @Nullable String confirmation) {
        this(reason, offenders, confirmation, null);
    }

    /**
     * A refusal about an instance that names it as it stands: its address, its
     * state, its conflict token and the calls open on it.
     */
    public DispatchException(Reason reason, InstanceView standing) {
        this(reason, List.of(), null, standing, null);
    }

    /**
     * A refusal about a task that names it as it stands: its address, its
     * state, its conflict token and the calls open on it.
     */
    public DispatchException(Reason reason, TaskView task) {
        this(reason, List.of(), null, null, task);
    }

    private DispatchException(Reason reason, List<String> offenders,
                              @Nullable String confirmation, @Nullable InstanceView standing) {
        this(reason, offenders, confirmation, standing, null);
    }

    private DispatchException(Reason reason, List<String> offenders,
                              @Nullable String confirmation, @Nullable InstanceView standing,
                              @Nullable TaskView task) {
        this(reason, offenders, confirmation, standing, task, null);
    }

    private DispatchException(Reason reason, List<String> offenders,
                              @Nullable String confirmation, @Nullable InstanceView standing,
                              @Nullable TaskView task, @Nullable String versionState) {
        super(reason.name());
        this.reason = reason;
        this.offenders = List.copyOf(offenders);
        this.confirmation = confirmation;
        this.standing = standing;
        this.task = task;
        this.versionState = versionState;
        this.unprojected = false;
        this.addedCallReason = null;
    }

    /** A refusal of a listing's filter or sort by a field of no type the listing compares. */
    private DispatchException(Reason reason, List<String> offenders,
                              boolean unprojected) {
        super(reason.name());
        this.reason = reason;
        this.offenders = List.copyOf(offenders);
        this.confirmation = null;
        this.standing = null;
        this.task = null;
        this.versionState = null;
        this.unprojected = unprojected;
        this.addedCallReason = null;
    }

    /** A refusal of a call a build added, with the build's reason. */
    private DispatchException(String addedCallReason) {
        super(Reason.ADDED_CALL_REFUSED.name());
        this.reason = Reason.ADDED_CALL_REFUSED;
        this.offenders = List.of();
        this.confirmation = null;
        this.standing = null;
        this.task = null;
        this.versionState = null;
        this.unprojected = false;
        this.addedCallReason = addedCallReason;
    }

    /**
     * A call a build adds to an instance, refused by the build with a reason
     * of its own, {@link Reason#ADDED_CALL_REFUSED} (REA-0029 D19 (2)). The
     * reason has 1 to {@value #ADDED_CALL_REASON_MAX} characters, counted as
     * code points, and no control character; the exception's message is the
     * reason's name and never the text, so no stack trace and no log line
     * carries it.
     *
     * @throws IllegalArgumentException where the reason has not that form: a
     *                                  defect of the build, which the caller
     *                                  is told as an unexpected failure,
     *                                  never with the text
     */
    public static DispatchException addedCallRefused(String reason) {
        Objects.requireNonNull(reason, "reason");
        if (!PartText.holds(reason, ADDED_CALL_REASON_MAX)) {
            throw new IllegalArgumentException("a reason is 1 to " + ADDED_CALL_REASON_MAX
                + " characters without a control character");
        }
        return new DispatchException(reason);
    }

    /**
     * A listing by a control field the read filter does not let the caller
     * list by, {@link Reason#LISTING_REFUSED}, naming the field by its path
     * and nothing of the value or the rule (REA-0027 D26).
     *
     * @param offenders the path of the field, beside {@code sort} where the sort named it
     */
    public static DispatchException listingRefused(List<String> offenders) {
        return new DispatchException(Reason.LISTING_REFUSED, offenders);
    }

    /**
     * A refusal of the activation of a version, naming the version's state as
     * its read answers it.
     */
    public static DispatchException ofVersion(Reason reason, String state) {
        return new DispatchException(reason, List.of(), null, null, null, state);
    }

    /**
     * A filter of a listing under the name of a field that every version of
     * the selector declares with a type the listing does not compare, {@link
     * Reason#FILTER_VALUE_REFUSED} naming the field by its path and no value
     * (REA-0027 D24).
     */
    public static DispatchException unprojected(String path) {
        return new DispatchException(Reason.FILTER_VALUE_REFUSED, List.of(path), true);
    }

    /**
     * A sort of a listing by a field every version of the selector declares
     * with a type the listing does not compare, {@link Reason#SORT_UNDECLARED}
     * naming {@code sort} and the field by its path (REA-0027 D24).
     */
    public static DispatchException unprojectedSort(List<String> offenders) {
        return new DispatchException(Reason.SORT_UNDECLARED, offenders, true);
    }

    public Reason reason() {
        return reason;
    }

    /**
     * Whether the refusal of a filter or a sort concerns a field of no type a
     * listing compares, as {@link #unprojected} and {@link #unprojectedSort}
     * raise it.
     */
    public boolean unprojected() {
        return unprojected;
    }

    /** The reason a build gave for refusing a call it added, where the refusal is one. */
    public java.util.Optional<String> addedCallReason() {
        return java.util.Optional.ofNullable(addedCallReason);
    }

    /** The state of the definition version the refusal concerns, where it names one. */
    public java.util.Optional<String> versionState() {
        return java.util.Optional.ofNullable(versionState);
    }

    /**
     * The objects that caused the refusal, where naming them is the point.
     *
     * <p>A bracket that refuses to close because a sibling is unfinished must
     * say WHICH sibling. A refusal that only states the rule sends the reader
     * back to the store to work out what it was talking about, and the whole
     * value of checking at the transition rather than beside it is that the
     * answer is right there when the check runs.
     */
    public List<String> offenders() {
        return offenders;
    }

    /** The confirmation this refusal hands out, where it hands one out. */
    public java.util.Optional<String> confirmation() {
        return java.util.Optional.ofNullable(confirmation);
    }

    /** The instance the refusal concerns, as it stands, where the refusal names it. */
    public java.util.Optional<InstanceView> standing() {
        return java.util.Optional.ofNullable(standing);
    }

    /** The task the refusal concerns, as it stands, where the refusal names it. */
    public java.util.Optional<TaskView> task() {
        return java.util.Optional.ofNullable(task);
    }
}
