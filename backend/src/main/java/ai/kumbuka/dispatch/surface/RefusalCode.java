/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import ai.kumbuka.dispatch.domain.DispatchException;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The catalogue of refusals: every code this service can answer with, its
 * HTTP status, the messages raised under it and the remedy (C8.5).
 *
 * <p><strong>A code not in this enum cannot be returned.</strong> Each code
 * carries its status, so the status of a refusal is a fact of the catalogue and
 * not a choice a mapper makes; {@link RefusalCatalogueGuard} refuses the start
 * of a service whose catalogue misses a message or a remedy for a code.
 *
 * <p>The codes and statuses are the platform's table (C8.7) wherever the table
 * names the condition. The codes beyond it are this service's own and are
 * declared here with their statuses; {@code SharedCodeTableTest} holds the two
 * apart.
 *
 * <p>These are the caller's vocabulary, not the kernel's. The kernel's {@link
 * DispatchException.Reason} says what the domain refused; {@link #of} says what
 * the caller is told, in one switch with no default, so a reason added to the
 * kernel is a compile error here rather than a refusal that escapes as an
 * unexpected failure. Several kernel reasons map onto one code, and that is
 * the point: the kernel tells an unresolved scope from a missing task because
 * it decides differently; a caller must not be able to.
 */
public enum RefusalCode {

    /** The body is no JSON object. */
    PAYLOAD_MALFORMED(400),

    /** An address, a scope or a bracket kind is not in the grammar. */
    ADDRESS_MALFORMED(400),

    /**
     * A write the address of a task or an instance takes, sent to the address
     * of a collection, which names no object: the address lacks its
     * identifier (C8.7).
     */
    ADDRESS_TRUNCATED(405),

    /** An argument the call does not declare, at any depth. Nothing was written. */
    ARGUMENT_UNKNOWN(400),

    /** An argument the call requires did not arrive. */
    ARGUMENT_MISSING(400),

    /** An argument arrived with a value outside its declared form. */
    ARGUMENT_INVALID(400),

    /**
     * {@code Kumbuka-Surface} arrived with a value other than {@code assistant},
     * or twice. Decided after authentication and before anything else (C14.4).
     */
    HEADER_INVALID(400),

    /** A page size outside 1 to 200, or no whole number (ADR-0049). */
    PAGE_SIZE_REJECTED(400),

    /** A cursor this service did not hand out. */
    CURSOR_MALFORMED(400),

    /** A cursor handed out for another listing. */
    CURSOR_FOREIGN(400),

    /** A sort a listing does not declare. */
    SORT_UNDECLARED(400),

    /**
     * The call belongs to another part. Decided after the address is
     * resolved: an object the caller cannot see is {@link #NOT_FOUND}.
     */
    ROLE_INSUFFICIENT(403),

    /** The caller may read this scope and may not write to it. */
    SCOPE_READ_ONLY(403),

    /**
     * Nothing is visible at the address given: absent, invisible and
     * unroutable answer alike, byte for byte and with no {@code data}.
     */
    NOT_FOUND(404),

    /** A verb this service does not carry, or does not carry at this address. */
    VERB_NOT_CARRIED(405),

    /** The task's state does not permit the call. */
    TRANSITION_REFUSED(409),

    /**
     * The call is the holder's, and the caller holds no claim on the task:
     * nobody holds it, or the caller's own lease on it ended, whatever
     * receipt the call carried.
     */
    CLAIM_ABSENT(409),

    /** The call is the holder's, and another executor holds the task. */
    CLAIM_HELD(409),

    /** A receipt arrived, the caller's hold stands, and it is not that hold's receipt. */
    RECEIPT_WRONG(409),

    /** The call would close an instance with unfinished tasks. */
    CHILDREN_UNFINISHED(409),

    /**
     * A child is created only under a root that was sent; this one is a draft.
     * Raised by no call of the catalogue (REA-0010), like the two codes after
     * it: the bracket rule they state left with the old kernel, and a code
     * stays declared until the contract changes its set.
     */
    ROOT_UNSENT(409),

    /** A child is created only under a root that is not closed; this one is. */
    ROOT_CLOSED(409),

    /** A draft root is deleted only while no task stands under it. */
    CHILDREN_PRESENT(409),

    /**
     * The answer names an option the question does not offer, or free text
     * the question does not admit. Decided against the question the task
     * holds, so after the address is resolved.
     */
    OPTION_UNOFFERED(409),

    /** A claim on a task deferred until an instant that has not come. */
    DEFERRAL_PENDING(409),

    /** The same idempotency key, a different call. */
    IDEMPOTENCY_KEY_REUSED(409),

    /** The scope is locked, and a locked scope refuses every write. */
    SCOPE_LOCKED(409),

    /** The token presented is not the one the task holds. */
    CONFLICT_TOKEN_STALE(412),

    /** The bracket kind is not declared in this scope. */
    SELECTOR_UNDECLARED(422),

    /**
     * The bracket kind was declared in this scope and is withdrawn. Raised by
     * no call of the catalogue (REA-0010); declared until the contract changes
     * the set of codes.
     */
    SELECTOR_WITHDRAWN(422),

    /** The scope is of a kind this service does not carry tasks in. */
    SCOPE_KIND_UNSUPPORTED(422),

    /** The call is fenced by the conflict token and arrived without one. */
    CONFLICT_TOKEN_MISSING(428),

    /** A defect on our side, reported as one, with a reference. */
    UNEXPECTED_FAILURE(500);

    private final int status;

    RefusalCode(int status) {
        this.status = status;
    }

    /** The HTTP status this code answers with on the REST surface. */
    public int status() {
        return status;
    }

    /**
     * The code a kernel refusal is told as.
     *
     * <p>The kernel tells the three causes of a holder's call without a hold
     * apart: another holds the task ({@code CLAIM_HELD}, told as {@link
     * #CLAIM_HELD}), nobody does ({@code CLAIM_REQUIRED}), or the caller's own
     * lease ended ({@code LEASE_LAPSED}); the last two are told as {@link
     * #CLAIM_ABSENT}, each with its own message.
     */
    public static RefusalCode of(DispatchException.Reason reason) {
        return switch (reason) {
            case NOT_FOUND, SCOPE_UNRESOLVED -> NOT_FOUND;
            case TRANSITION_NOT_PERMITTED -> TRANSITION_REFUSED;
            case RATIFICATION_NOT_PERMITTED, ACTOR_UNKNOWN -> ROLE_INSUFFICIENT;
            case CLAIM_HELD -> CLAIM_HELD;
            case CLAIM_REQUIRED, LEASE_LAPSED -> CLAIM_ABSENT;
            case RECEIPT_MISMATCH -> RECEIPT_WRONG;
            case CONFIRMATION_REQUIRED, CONFIRMATION_STALE -> CHILDREN_UNFINISHED;
            case DEFERRAL_PENDING -> DEFERRAL_PENDING;
            case PAGE_SIZE_REJECTED -> PAGE_SIZE_REJECTED;
            case CURSOR_MALFORMED -> CURSOR_MALFORMED;
            case CURSOR_FOREIGN -> CURSOR_FOREIGN;
            case SORT_UNDECLARED -> SORT_UNDECLARED;
            case SELECTOR_NOT_DECLARED -> SELECTOR_UNDECLARED;
            case SCOPE_KIND_UNSUPPORTED -> SCOPE_KIND_UNSUPPORTED;
            case SCOPE_READ_ONLY -> SCOPE_READ_ONLY;
            case SCOPE_LOCKED -> SCOPE_LOCKED;
            case LEASE_END_INVALID, ADDENDUM_SUFFIX_EXHAUSTED, FILTER_VALUE_REFUSED,
                 CURATION_TARGET_SELF, TAG_UNKNOWN, TAG_WITHDRAWN -> ARGUMENT_INVALID;
            case IDEMPOTENCY_KEY_REUSED -> IDEMPOTENCY_KEY_REUSED;
            case FILTER_FIELD_UNKNOWN -> ARGUMENT_UNKNOWN;
            case CONFLICT_TOKEN_MISSING -> CONFLICT_TOKEN_MISSING;
            case CONFLICT_TOKEN_STALE -> CONFLICT_TOKEN_STALE;
            case SESSION_NOT_BOUND -> UNEXPECTED_FAILURE;
            case CONTRACT_FIELD_MISSING, RETURN_PART_MISSING -> ARGUMENT_MISSING;
            case CONTRACT_FIELD_UNDECLARED -> ARGUMENT_UNKNOWN;
            case CONTRACT_FIELD_MISTYPED, CONTRACT_VALUE_UNENUMERATED, RETURN_OUTCOME_UNDECLARED,
                 RETURN_BASIS_UNLABELLED, REFERENCE_ABSENT -> ARGUMENT_INVALID;
            case INSTANCE_CLOSED, DRAFT_INCOMPLETE, VERSION_ACTIVATED -> TRANSITION_REFUSED;
            case IDENTITY_KIND_REFUSED, TAKE_UP_REFUSED, LISTING_REFUSED, ADDED_CALL_REFUSED ->
                ROLE_INSUFFICIENT;
            case ACTIVITY_MISSING -> ARGUMENT_MISSING;
            case ACTIVITY_UNDECLARED, CONCERNS_UNRELATED -> ARGUMENT_INVALID;
        };
    }

    /** What the caller does next: an instruction, from the remedy bundle. */
    public String remedy() {
        RefusalRemedies remedies = Texts.remedies();
        return switch (this) {
            case PAYLOAD_MALFORMED -> remedies.payloadMalformed();
            case ADDRESS_MALFORMED -> remedies.addressMalformed();
            case ADDRESS_TRUNCATED -> remedies.addressTruncated();
            case ARGUMENT_UNKNOWN -> remedies.argumentUnknown();
            case ARGUMENT_MISSING -> remedies.argumentMissing();
            case ARGUMENT_INVALID -> remedies.argumentInvalid();
            case HEADER_INVALID -> remedies.headerInvalid();
            case PAGE_SIZE_REJECTED -> remedies.pageSizeRejected();
            case CURSOR_MALFORMED -> remedies.cursorMalformed();
            case CURSOR_FOREIGN -> remedies.cursorForeign();
            case SORT_UNDECLARED -> remedies.sortUndeclared();
            case ROLE_INSUFFICIENT -> remedies.roleInsufficient();
            case SCOPE_READ_ONLY -> remedies.scopeReadOnly();
            case NOT_FOUND -> remedies.notFound();
            case VERB_NOT_CARRIED -> remedies.verbNotCarried();
            case TRANSITION_REFUSED -> remedies.transitionRefused();
            case CLAIM_ABSENT -> remedies.claimAbsent();
            case CLAIM_HELD -> remedies.claimHeld();
            case RECEIPT_WRONG -> remedies.receiptWrong();
            case CHILDREN_UNFINISHED -> remedies.childrenUnfinished();
            case ROOT_UNSENT -> remedies.rootUnsent();
            case ROOT_CLOSED -> remedies.rootClosed();
            case CHILDREN_PRESENT -> remedies.childrenPresent();
            case OPTION_UNOFFERED -> remedies.optionUnoffered();
            case DEFERRAL_PENDING -> remedies.deferralPending();
            case IDEMPOTENCY_KEY_REUSED -> remedies.idempotencyKeyReused();
            case SCOPE_LOCKED -> remedies.scopeLocked();
            case CONFLICT_TOKEN_STALE -> remedies.conflictTokenStale();
            case SELECTOR_UNDECLARED -> remedies.selectorUndeclared();
            case SELECTOR_WITHDRAWN -> remedies.selectorWithdrawn();
            case SCOPE_KIND_UNSUPPORTED -> remedies.scopeKindUnsupported();
            case CONFLICT_TOKEN_MISSING -> remedies.conflictTokenMissing();
            case UNEXPECTED_FAILURE -> remedies.unexpectedFailure();
        };
    }

    /** The messages raised under this code, in declaration order. */
    public List<Message> messages() {
        return Arrays.stream(Message.values()).filter(m -> m.code() == this).toList();
    }

    /**
     * One declared code: its messages and its remedy.
     *
     * @param remedy what the caller does next, worded as the act to take
     *               (DEC-0042, DEC-0043 R21). Declared, not sent: on the wire
     *               {@code data.next} carries the calls
     */
    public record Declared(RefusalCode code, List<Message> messages, String remedy) {

        public Declared {
            messages = List.copyOf(messages);
        }
    }

    /** The catalogue, by code. Built when asked: it reads the bundles. */
    public static Map<RefusalCode, Declared> catalogue() {
        Map<RefusalCode, Declared> declared = new LinkedHashMap<>();
        for (RefusalCode code : values()) {
            declared.put(code, new Declared(code, code.messages(), code.remedy()));
        }
        return java.util.Collections.unmodifiableMap(declared);
    }

    /**
     * One declared message: the code it is raised under, and the key of its
     * method in {@link RefusalMessages}, which is its key in the bundle file.
     */
    public enum Message {

        NOT_FOUND(RefusalCode.NOT_FOUND, "notFound"),
        STATE_DOES_NOT_ALLOW(RefusalCode.TRANSITION_REFUSED, "stateDoesNotAllow"),
        STATE_NOTHING_OPEN(RefusalCode.TRANSITION_REFUSED, "stateNothingOpen"),
        STATE_CLOSED(RefusalCode.TRANSITION_REFUSED, "stateClosed"),
        ADDENDUM_AFTER_DELIVERY(RefusalCode.TRANSITION_REFUSED, "addendumAfterDelivery"),
        HOLDER_NOBODY(RefusalCode.CLAIM_ABSENT, "holderNobody"),
        TEXT_HOLDER_NOBODY(RefusalCode.CLAIM_ABSENT, "textHolderNobody"),
        ROLE_AUTHOR(RefusalCode.ROLE_INSUFFICIENT, "roleAuthor"),
        ROLE_APPENDER(RefusalCode.ROLE_INSUFFICIENT, "roleAppender"),
        ROLE_PERMISSION(RefusalCode.ROLE_INSUFFICIENT, "rolePermission"),
        ROLE_PERSON(RefusalCode.ROLE_INSUFFICIENT, "rolePerson"),
        ROLE_TAKE_UP(RefusalCode.ROLE_INSUFFICIENT, "roleTakeUp"),
        ROLE_LISTING(RefusalCode.ROLE_INSUFFICIENT, "roleListing"),
        ROLE_ADDED_CALL(RefusalCode.ROLE_INSUFFICIENT, "roleAddedCall"),
        HOLDER_OTHER(RefusalCode.CLAIM_HELD, "holderOther"),
        TEXT_HOLDER_OTHER(RefusalCode.CLAIM_HELD, "textHolderOther"),
        HOLDER_LAPSED(RefusalCode.CLAIM_ABSENT, "holderLapsed"),
        TEXT_HOLDER_LAPSED(RefusalCode.CLAIM_ABSENT, "textHolderLapsed"),
        RECEIPT_WRONG(RefusalCode.RECEIPT_WRONG, "receiptWrong"),
        ROOT_UNSENT(RefusalCode.ROOT_UNSENT, "rootUnsent"),
        ROOT_CLOSED(RefusalCode.ROOT_CLOSED, "rootClosed"),
        CHILDREN_PRESENT(RefusalCode.CHILDREN_PRESENT, "childrenPresent"),
        OPTION_UNOFFERED(RefusalCode.OPTION_UNOFFERED, "optionUnoffered"),
        FREE_TEXT_UNOFFERED(RefusalCode.OPTION_UNOFFERED, "freeTextUnoffered"),
        DEFERRAL_PENDING(RefusalCode.DEFERRAL_PENDING, "deferralPending"),
        CLAIM_DURATION_INVALID(RefusalCode.ARGUMENT_INVALID, "claimDurationInvalid"),
        PAGE_SIZE_REJECTED(RefusalCode.PAGE_SIZE_REJECTED, "pageSizeRejected"),
        CURSOR_MALFORMED(RefusalCode.CURSOR_MALFORMED, "cursorMalformed"),
        CURSOR_FOREIGN(RefusalCode.CURSOR_FOREIGN, "cursorForeign"),
        SORT_UNDECLARED(RefusalCode.SORT_UNDECLARED, "sortUndeclared"),
        ARGUMENT_UNKNOWN(RefusalCode.ARGUMENT_UNKNOWN, "argumentUnknown"),
        ARGUMENT_UNKNOWN_UNDER_FIELDS(RefusalCode.ARGUMENT_UNKNOWN, "argumentUnknownUnderFields"),
        CALL_UNKNOWN(RefusalCode.VERB_NOT_CARRIED, "callUnknown"),
        METHOD_NOT_CARRIED(RefusalCode.VERB_NOT_CARRIED, "methodNotCarried"),
        ADDRESS_TRUNCATED(RefusalCode.ADDRESS_TRUNCATED, "addressTruncated"),
        ARGUMENT_MISSING(RefusalCode.ARGUMENT_MISSING, "argumentMissing"),
        CONFLICT_TOKEN_MISSING(RefusalCode.CONFLICT_TOKEN_MISSING, "conflictTokenMissing"),
        INVALID_FIELDS_OBJECT(RefusalCode.ARGUMENT_INVALID, "invalidFieldsObject"),
        INVALID_STRING(RefusalCode.ARGUMENT_INVALID, "invalidString"),
        INVALID_ONE_OF(RefusalCode.ARGUMENT_INVALID, "invalidOneOf"),
        INVALID_LIST_OF_STRINGS(RefusalCode.ARGUMENT_INVALID, "invalidListOfStrings"),
        INVALID_OBJECT(RefusalCode.ARGUMENT_INVALID, "invalidObject"),
        INVALID_BOOLEAN(RefusalCode.ARGUMENT_INVALID, "invalidBoolean"),
        INVALID_WHOLE_NUMBER_FROM_ONE(RefusalCode.ARGUMENT_INVALID, "invalidWholeNumberFromOne"),
        INVALID_PARENT_ELSEWHERE(RefusalCode.ARGUMENT_INVALID, "invalidParentElsewhere"),
        INVALID_APPARATUS_PATTERN(RefusalCode.ARGUMENT_INVALID, "invalidApparatusPattern"),
        INVALID_STATE_FILTER(RefusalCode.ARGUMENT_INVALID, "invalidStateFilter"),
        INVALID_BRACKET_FILTER(RefusalCode.ARGUMENT_INVALID, "invalidBracketFilter"),
        INVALID_ADDRESS_FILTER(RefusalCode.ARGUMENT_INVALID, "invalidAddressFilter"),
        INVALID_ADDRESS_FILTER_ELSEWHERE(RefusalCode.ARGUMENT_INVALID, "invalidAddressFilterElsewhere"),
        INVALID_LEASE_END(RefusalCode.ARGUMENT_INVALID, "invalidLeaseEnd"),
        INVALID_INSTANT(RefusalCode.ARGUMENT_INVALID, "invalidInstant"),
        INVALID_INSTANT_RANGE(RefusalCode.ARGUMENT_INVALID, "invalidInstantRange"),
        INVALID_ADDRESS(RefusalCode.ADDRESS_MALFORMED, "invalidAddress"),
        INVALID_SCOPE(RefusalCode.ADDRESS_MALFORMED, "invalidScope"),
        INVALID_SELECTOR(RefusalCode.ADDRESS_MALFORMED, "invalidSelector"),
        INVALID_CURATION_TARGET(RefusalCode.ARGUMENT_INVALID, "invalidCurationTarget"),
        INVALID_ADDENDUM_TARGET(RefusalCode.ARGUMENT_INVALID, "invalidAddendumTarget"),
        INVALID_ADDENDA_EXHAUSTED(RefusalCode.ARGUMENT_INVALID, "invalidAddendaExhausted"),
        INVALID_ONCE(RefusalCode.ARGUMENT_INVALID, "invalidOnce"),
        INVALID_IDEMPOTENCY_KEY(RefusalCode.ARGUMENT_INVALID, "invalidIdempotencyKey"),
        INVALID_TAG_UNKNOWN(RefusalCode.ARGUMENT_INVALID, "invalidTagUnknown"),
        INVALID_TAG_WITHDRAWN(RefusalCode.ARGUMENT_INVALID, "invalidTagWithdrawn"),
        INVALID_TAG_FILTER(RefusalCode.ARGUMENT_INVALID, "invalidTagFilter"),
        INVALID_BODY(RefusalCode.PAYLOAD_MALFORMED, "invalidBody"),
        HEADER_INVALID(RefusalCode.HEADER_INVALID, "headerInvalid"),
        INVALID_IN_REQUEST(RefusalCode.ADDRESS_MALFORMED, "invalidInRequest"),
        SCOPE_RESERVED(RefusalCode.ADDRESS_MALFORMED, "scopeReserved"),
        VALUE_GIVEN_TWICE(RefusalCode.ARGUMENT_INVALID, "valueGivenTwice"),
        CONFLICT_TOKEN_STALE(RefusalCode.CONFLICT_TOKEN_STALE, "conflictTokenStale"),
        SELECTOR_UNKNOWN(RefusalCode.SELECTOR_UNDECLARED, "selectorUnknown"),
        SELECTOR_WITHDRAWN(RefusalCode.SELECTOR_WITHDRAWN, "selectorWithdrawn"),
        SCOPE_KIND_UNSUPPORTED(RefusalCode.SCOPE_KIND_UNSUPPORTED, "scopeKindUnsupported"),
        SCOPE_READ_ONLY(RefusalCode.SCOPE_READ_ONLY, "scopeReadOnly"),
        SCOPE_LOCKED(RefusalCode.SCOPE_LOCKED, "scopeLocked"),
        IDEMPOTENCY_KEY_REUSED(RefusalCode.IDEMPOTENCY_KEY_REUSED, "idempotencyKeyReused"),
        UNEXPECTED_FAILURE(RefusalCode.UNEXPECTED_FAILURE, "unexpectedFailure"),
        UNEXPECTED_FAILURE_OF_REQUEST(RefusalCode.UNEXPECTED_FAILURE, "unexpectedFailureOfRequest"),
        INSTANCE_CLOSED(RefusalCode.TRANSITION_REFUSED, "instanceClosed"),
        TASKS_UNFINISHED(RefusalCode.CHILDREN_UNFINISHED, "tasksUnfinished"),
        TASKS_CONFIRMATION_STALE(RefusalCode.CHILDREN_UNFINISHED, "tasksConfirmationStale"),
        INSTANCE_TOKEN_STALE(RefusalCode.CONFLICT_TOKEN_STALE, "instanceTokenStale"),
        CONTRACT_FIELD_MISSING(RefusalCode.ARGUMENT_MISSING, "contractFieldMissing"),
        CONTRACT_FIELD_UNDECLARED(RefusalCode.ARGUMENT_UNKNOWN, "contractFieldUndeclared"),
        CONTRACT_FIELD_MISTYPED(RefusalCode.ARGUMENT_INVALID, "contractFieldMistyped"),
        CONTRACT_VALUE_UNENUMERATED(RefusalCode.ARGUMENT_INVALID, "contractValueUnenumerated"),
        RETURN_PART_MISSING(RefusalCode.ARGUMENT_MISSING, "returnPartMissing"),
        RETURN_OUTCOME_UNDECLARED(RefusalCode.ARGUMENT_INVALID, "returnOutcomeUndeclared"),
        REFERENCE_ABSENT(RefusalCode.ARGUMENT_INVALID, "referenceAbsent"),
        INVALID_INSTANCE_ADDRESS(RefusalCode.ADDRESS_MALFORMED, "invalidInstanceAddress"),
        INVALID_APPARATUS(RefusalCode.ARGUMENT_INVALID, "invalidApparatus"),
        INVALID_CLEAR(RefusalCode.ARGUMENT_INVALID, "invalidClear"),
        INVALID_CLEAR_AND_VALUE(RefusalCode.ARGUMENT_INVALID, "invalidClearAndValue"),
        INVALID_ONLY_WITHOUT_PARENT(RefusalCode.ARGUMENT_INVALID, "invalidOnlyWithoutParent"),
        INVALID_QUESTIONS(RefusalCode.ARGUMENT_INVALID, "invalidQuestions"),
        INVALID_OPTIONS(RefusalCode.ARGUMENT_INVALID, "invalidOptions"),
        INVALID_IDENTIFIER(RefusalCode.ARGUMENT_INVALID, "invalidIdentifier"),
        INVALID_QUESTION_TEXT(RefusalCode.ARGUMENT_INVALID, "invalidQuestionText"),
        INVALID_OPTION_LABEL(RefusalCode.ARGUMENT_INVALID, "invalidOptionLabel"),
        INVALID_SELECTION_NONE(RefusalCode.ARGUMENT_INVALID, "invalidSelectionNone"),
        INVALID_REPEATED(RefusalCode.ARGUMENT_INVALID, "invalidRepeated"),
        INVALID_ANSWERS(RefusalCode.ARGUMENT_INVALID, "invalidAnswers"),
        INVALID_ANSWER_TEXT(RefusalCode.ARGUMENT_INVALID, "invalidAnswerText"),
        INVALID_ANSWERS_DECLINED(RefusalCode.ARGUMENT_INVALID, "invalidAnswersDeclined"),
        INVALID_QUESTION_UNASKED(RefusalCode.ARGUMENT_INVALID, "invalidQuestionUnasked"),
        INVALID_ANSWER_REPEATED(RefusalCode.ARGUMENT_INVALID, "invalidAnswerRepeated"),
        INVALID_ANSWER_OPTIONS(RefusalCode.ARGUMENT_INVALID, "invalidAnswerOptions"),
        ARGUMENT_MISSING_REQUIRED(RefusalCode.ARGUMENT_MISSING, "argumentMissingRequired"),
        ACTIVITY_MISSING(RefusalCode.ARGUMENT_MISSING, "activityMissing"),
        ACTIVITY_UNDECLARED(RefusalCode.ARGUMENT_INVALID, "activityUndeclared"),
        CONCERNS_UNRELATED(RefusalCode.ARGUMENT_INVALID, "concernsUnrelated"),
        DRAFT_INCOMPLETE(RefusalCode.TRANSITION_REFUSED, "draftIncomplete"),
        VERSION_ACTIVATED(RefusalCode.TRANSITION_REFUSED, "versionActivated"),
        RETURN_BASIS_UNLABELLED(RefusalCode.ARGUMENT_INVALID, "returnBasisUnlabelled"),
        DELIVERY_PART_MISSING(RefusalCode.ARGUMENT_MISSING, "deliveryPartMissing"),
        DELIVERY_OUTCOME_UNDECLARED(RefusalCode.ARGUMENT_INVALID, "deliveryOutcomeUndeclared"),
        RESULT_FIELD_MISSING(RefusalCode.ARGUMENT_MISSING, "resultFieldMissing"),
        RESULT_FIELD_UNDECLARED(RefusalCode.ARGUMENT_UNKNOWN, "resultFieldUndeclared"),
        DEFINITION_ENTRY_MISSING(RefusalCode.ARGUMENT_MISSING, "definitionEntryMissing"),
        DEFINITION_ENTRY_UNDECLARED(RefusalCode.ARGUMENT_UNKNOWN, "definitionEntryUndeclared"),
        DEFINITION_ENTRY_MISTYPED(RefusalCode.ARGUMENT_INVALID, "definitionEntryMistyped"),
        DEFINITION_ENTRY_UNENUMERATED(RefusalCode.ARGUMENT_INVALID,
            "definitionEntryUnenumerated"),
        CRITERION_UNREPORTED(RefusalCode.ARGUMENT_MISSING, "criterionUnreported"),
        INVALID_CRITERIA(RefusalCode.ARGUMENT_INVALID, "invalidCriteria"),
        INVALID_CRITERION_UNKNOWN(RefusalCode.ARGUMENT_INVALID, "invalidCriterionUnknown"),
        INVALID_CRITERION_REPEATED(RefusalCode.ARGUMENT_INVALID, "invalidCriterionRepeated"),
        INVALID_TEXT_EMPTY(RefusalCode.ARGUMENT_INVALID, "invalidTextEmpty"),
        INVALID_OBJECT_ADDRESS(RefusalCode.ADDRESS_MALFORMED, "invalidObjectAddress"),
        INVALID_ADDRESS_OF_A_TASK(RefusalCode.ARGUMENT_INVALID, "invalidAddressOfATask"),
        INVALID_ADDRESS_OF_AN_INSTANCE(RefusalCode.ARGUMENT_INVALID, "invalidAddressOfAnInstance"),
        INVALID_PART_OF_AN_INSTANCE(RefusalCode.ARGUMENT_INVALID, "invalidPartOfAnInstance"),
        INVALID_OBJECT_FILTER(RefusalCode.ARGUMENT_INVALID, "invalidObjectFilter"),
        INVALID_REFERENCE_PAIR(RefusalCode.ARGUMENT_INVALID, "invalidReferencePair"),
        INVALID_FIELD_VALUE(RefusalCode.ARGUMENT_INVALID, "invalidFieldValue"),
        FILTER_FIELD_UNPROJECTED(RefusalCode.ARGUMENT_INVALID, "filterFieldUnprojected"),
        INVALID_PART_MEMBER(RefusalCode.ARGUMENT_INVALID, "invalidPartMember"),
        INVALID_TITLE(RefusalCode.ARGUMENT_INVALID, "invalidTitle"),
        INVALID_DATE(RefusalCode.ARGUMENT_INVALID, "invalidDate"),
        INVALID_PARENT_POSITION(RefusalCode.ARGUMENT_INVALID, "invalidParentPosition"),
        INVALID_ENUMERATION_MISSING(RefusalCode.ARGUMENT_INVALID, "invalidEnumerationMissing"),
        INVALID_ENUMERATION_ON_TYPE(RefusalCode.ARGUMENT_INVALID, "invalidEnumerationOnType"),
        INVALID_ENUMERATION_UNDECLARED(RefusalCode.ARGUMENT_INVALID,
            "invalidEnumerationUndeclared"),
        INVALID_FIELD_UNDECLARED(RefusalCode.ARGUMENT_INVALID, "invalidFieldUndeclared"),
        INVALID_NAME_REPEATED(RefusalCode.ARGUMENT_INVALID, "invalidNameRepeated"),
        INVALID_NAME_FORM(RefusalCode.ARGUMENT_INVALID, "invalidNameForm"),
        INVALID_ENUMERATION_VALUE(RefusalCode.ARGUMENT_INVALID, "invalidEnumerationValue"),
        FILTER_FIELD_UNDECLARED(RefusalCode.ARGUMENT_UNKNOWN, "filterFieldUndeclared"),
        SORT_UNDECLARED_OF_A_LISTING(RefusalCode.SORT_UNDECLARED, "sortUndeclaredOfAListing"),
        SORT_UNDECLARED_OF_A_LIST(RefusalCode.SORT_UNDECLARED, "sortUndeclaredOfAList");

        private final RefusalCode code;
        private final String key;

        Message(RefusalCode code, String key) {
            this.code = code;
            this.key = key;
        }

        public RefusalCode code() {
            return code;
        }

        /** The key of the message in {@code messages/refusal.properties}. */
        public String key() {
            return key;
        }

        /** The message as its file holds it, placeholders and all. */
        public String template() {
            return BundleFile.template("refusal", key);
        }
    }
}
