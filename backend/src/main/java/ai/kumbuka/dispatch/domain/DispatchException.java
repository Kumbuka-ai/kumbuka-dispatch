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

/**
 * A typed refusal, naming what was refused and why.
 *
 * <p>Every refusal in this service carries a {@link Reason} rather than only a
 * message. A caller that has to match on prose is a caller that breaks when
 * somebody improves the wording, and an adapter that cannot tell "you may not
 * do that yet" from "that does not exist" cannot map either onto its own
 * protocol without guessing.
 *
 * <p>The message is for a human and names the specifics; the reason is for a
 * caller and is stable.
 */
public class DispatchException extends RuntimeException {

    public enum Reason {
        /** The verb is not permitted from the current status. */
        TRANSITION_NOT_PERMITTED,

        /**
         * The commission was taken up once, and the first take-up froze it:
         * a recall applies only before (DEC-0014, REQ-0035).
         *
         * <p>Its own reason rather than the transition refusal: the task IS
         * in the state the call applies in, and what refuses it is its
         * history, which no state shows. Told on the wire as the transition
         * refusal it is, with a sentence of its own.
         */
        CONTENT_FROZEN,

        /**
         * A bracket root with tasks under it, in any state, was to return to
         * draft: a root returns only while its bracket is empty.
         *
         * <p>Apart from {@link #CHILDREN_PRESENT}, which refuses deleting a
         * draft root and whose remedy is to send and close it; this root is
         * sent, and the way out is to withdraw it with its bracket.
         */
        BRACKET_OCCUPIED,
        /** The selector was never declared in this scope. */
        SELECTOR_NOT_DECLARED,
        /** The selector exists but was withdrawn. */
        SELECTOR_WITHDRAWN,
        /** A selector that has been used cannot be withdrawn. */
        SELECTOR_IN_USE,
        /**
         * An addendum was attached without its text.
         *
         * <p>Its own reason and not a malformed addendum, because the remedy
         * is different and a refusal is only worth anything if it carries
         * one: a malformed addendum is an address to correct, and this is an
         * argument to supply. Under the shared reason the caller
         * was told "a value given is not a value this call takes" and sent
         * looking at the address, which was right.
         */
        ADDENDUM_TEXT_MISSING,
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
         * The executing apparatus called the ratification verb.
         *
         * <p>Its own reason rather than a reuse of the transition refusal: the
         * transition IS permitted from this state, just not to this caller,
         * and an adapter that could not tell the two apart would report "you
         * cannot do that yet" where the truth is "not you, ever".
         *
         * <p>Raised besides, for the same reason, where an addendum comes from
         * another identity than the one that wrote the text it supplements:
         * the identity that sent the commission in force, and for an answer
         * the one that gave it (D17, D40).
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
        /** A claim duration was zero or negative. */
        CLAIM_DURATION_NOT_POSITIVE,
        /**
         * A lease would end at or after the year 294276, the last the store
         * keeps an instant in: the time of its act plus the duration named.
         */
        LEASE_END_INVALID,
        /** Metadata carried an assertion, or a URL carrying credentials. */
        METADATA_REFUSED,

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
         * An update arrived with no field set to write.
         *
         * <p>A form fault, not a state fault: an empty write is a call whose
         * verb is undefined, and it is refused rather than treated as a no-op.
         * A no-op would still rotate the conflict token, and a later reader
         * cannot distinguish that from a real one-field write it never made.
         */
        UPDATE_EMPTY,

        /**
         * A call that needs the receipt from the takeup arrived without one.
         *
         * <p>Split from {@link #CLAIM_REQUIRED}, which says the caller holds
         * no claim at all. This one says the claim may well be theirs and the
         * proof did not travel — a different thing for the caller to do about
         * it, and the surface contract declares a separate code for each.
         */
        RECEIPT_ABSENT,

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
         * The call would close a bracket root that has unfinished children.
         *
         * <p>Names each child and hands out a confirmation; the same call
         * repeated with it withdraws the children and closes the root.
         */
        CONFIRMATION_REQUIRED,

        /** The set of unfinished children changed since the confirmation was handed out. */
        CONFIRMATION_STALE,

        /**
         * A child was to be created under a bracket root that is still a
         * draft (TAR-0004 section 2): a bracket opens when its root is sent.
         */
        ROOT_UNSENT,

        /**
         * A child was to be created under a bracket root that is closed
         * (TAR-0004 section 2): a closed root has only closed children.
         */
        ROOT_CLOSED,

        /**
         * A draft bracket root was to be deleted while tasks stand under it
         * (TAR-0004 section 3). Names each of them; nothing is deleted along.
         */
        CHILDREN_PRESENT,

        /** An answer named none of the question's options, and free text was not admitted. */
        ANSWER_NOT_AN_OPTION,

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
        DRAFT_INCOMPLETE
    }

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

    public DispatchException(Reason reason, String message) {
        this(reason, message, List.of());
    }

    public DispatchException(Reason reason, String message, List<String> offenders) {
        this(reason, message, offenders, null);
    }

    /**
     * A refusal that hands out a confirmation.
     *
     * <p>Only {@link Reason#CONFIRMATION_REQUIRED} and {@link
     * Reason#CONFIRMATION_STALE} carry one: the value the caller repeats its
     * call with to confirm that the named tasks are to be withdrawn.
     */
    public DispatchException(Reason reason, String message, List<String> offenders,
                             @Nullable String confirmation) {
        this(reason, message, offenders, confirmation, null);
    }

    /**
     * A refusal about an instance that names it as it stands: its address, its
     * state, its conflict token and the calls open on it.
     */
    public DispatchException(Reason reason, String message, InstanceView standing) {
        this(reason, message, List.of(), null, standing, null);
    }

    /**
     * A refusal about a task that names it as it stands: its address, its
     * state, its conflict token and the calls open on it.
     */
    public DispatchException(Reason reason, String message, TaskView task) {
        this(reason, message, List.of(), null, null, task);
    }

    private DispatchException(Reason reason, String message, List<String> offenders,
                              @Nullable String confirmation, @Nullable InstanceView standing) {
        this(reason, message, offenders, confirmation, standing, null);
    }

    private DispatchException(Reason reason, String message, List<String> offenders,
                              @Nullable String confirmation, @Nullable InstanceView standing,
                              @Nullable TaskView task) {
        super(message);
        this.reason = reason;
        this.offenders = List.copyOf(offenders);
        this.confirmation = confirmation;
        this.standing = standing;
        this.task = task;
    }

    public Reason reason() {
        return reason;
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
