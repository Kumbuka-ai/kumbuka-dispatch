/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import java.util.List;

import io.quarkus.qute.i18n.Message;
import io.quarkus.qute.i18n.MessageBundle;

/**
 * The message of every refusal, one method per message.
 *
 * A message states what happened and may state a finding in the negative
 * (DEC-0043 R21). Its placeholders take only the platform's vocabulary
 * (R18): a call's name, an argument's path or name, a declared bound, or a
 * list of one of them. The texts are in {@code messages/refusal.properties}.
 */
@MessageBundle("refusal")
public interface RefusalMessages {

    @Message
    String notFound();

    @Message
    String stateDoesNotAllow(VerbName call, List<VerbName> calls);

    @Message
    String stateNothingOpen(VerbName call);

    @Message
    String stateClosed(VerbName call);

    @Message
    String addendumAfterDelivery(VerbName call, VerbName rework);

    @Message
    String roleAuthor(VerbName call);

    @Message
    String roleAppender(VerbName call);

    @Message
    String rolePermission();

    @Message
    String holderOther(VerbName call);

    @Message
    String holderNobody(VerbName call);

    @Message
    String holderLapsed(VerbName call);

    @Message
    String textHolderOther(VerbName call);

    @Message
    String textHolderNobody(VerbName call);

    @Message
    String textHolderLapsed(VerbName call);

    @Message
    String receiptWrong(VerbName call);

    @Message
    String rootUnsent(VerbName call);

    @Message
    String rootClosed(VerbName call);

    @Message
    String childrenPresent(VerbName call);

    @Message
    String deferralPending(VerbName call);

    @Message
    String claimDurationInvalid(VerbName call);

    @Message
    String pageSizeRejected(VerbName call, Bound max);

    @Message
    String cursorMalformed(VerbName query);

    @Message
    String cursorForeign(VerbName call, List<ArgumentName> differs);

    @Message
    String sortUndeclared(VerbName call);

    @Message
    String argumentUnknown(VerbName call, List<ArgumentPath> accepts);

    @Message
    String argumentUnknownUnderFields(VerbName call, List<ArgumentPath> accepts);

    @Message
    String callUnknown(List<VerbName> accepts);

    @Message
    String methodNotCarried();

    @Message
    String addressTruncated();

    @Message
    String argumentMissing(VerbName call, ArgumentPath path);

    @Message
    String invalidFieldsObject(VerbName call, ArgumentPath path);

    @Message
    String invalidString(VerbName call, ArgumentPath path);

    @Message
    String invalidOneOf(VerbName call, ArgumentPath path);

    @Message
    String invalidListOfStrings(VerbName call, ArgumentPath path);

    @Message
    String invalidObject(VerbName call, ArgumentPath path);

    @Message
    String invalidBoolean(VerbName call, ArgumentPath path);

    @Message
    String invalidWholeNumberFromOne(VerbName call, ArgumentPath path);

    @Message
    String invalidParentElsewhere(VerbName call, ArgumentPath path);

    @Message
    String invalidApparatusPattern(VerbName call, ArgumentPath path);

    @Message
    String invalidStateFilter(VerbName call, ArgumentPath path);

    @Message
    String invalidBracketFilter(VerbName call, ArgumentPath path);

    @Message
    String invalidAddressFilter(VerbName call, ArgumentPath path);

    @Message
    String invalidAddressFilterElsewhere(VerbName call, ArgumentPath path);

    @Message
    String invalidLeaseEnd(VerbName call, ArgumentPath path);

    @Message
    String invalidInstant(VerbName call, ArgumentPath path);

    @Message
    String invalidInstantRange(VerbName call, ArgumentPath path);

    @Message
    String invalidAddress(VerbName call, ArgumentPath path);

    @Message
    String invalidScope(VerbName call, ArgumentPath path);

    @Message
    String invalidSelector(VerbName call, ArgumentPath path);

    @Message
    String invalidCurationTarget(VerbName call, ArgumentPath path);

    @Message
    String invalidAddendumTarget(VerbName call, ArgumentPath path);

    @Message
    String invalidAddendaExhausted(VerbName call, ArgumentPath path);

    @Message
    String optionUnoffered(VerbName call);

    @Message
    String freeTextUnoffered(VerbName call);

    @Message
    String invalidOnce(VerbName call, ArgumentPath path);

    @Message
    String invalidIdempotencyKey(VerbName call, ArgumentPath path);

    @Message
    String invalidTagUnknown(VerbName call, ArgumentPath path);

    @Message
    String invalidTagWithdrawn(VerbName call, ArgumentPath path);

    @Message
    String invalidTagFilter(VerbName call, ArgumentPath path);

    @Message
    String invalidBody(VerbName call);

    @Message
    String headerInvalid();

    @Message
    String invalidInRequest(ArgumentPath path);

    @Message
    String scopeReserved();

    @Message
    String valueGivenTwice(VerbName call);

    @Message
    String conflictTokenStale(VerbName call);

    @Message
    String selectorUnknown();

    @Message
    String selectorWithdrawn();

    @Message
    String conflictTokenMissing(VerbName call);

    @Message
    String scopeKindUnsupported();

    @Message
    String scopeReadOnly();

    @Message
    String scopeLocked();

    @Message
    String idempotencyKeyReused();

    @Message
    String unexpectedFailure(VerbName call);

    @Message
    String unexpectedFailureOfRequest();

    @Message
    String instanceClosed(VerbName call);

    @Message
    String tasksUnfinished(VerbName call);

    @Message
    String tasksConfirmationStale(VerbName call);

    @Message
    String instanceTokenStale(VerbName call);

    @Message
    String contractFieldMissing(VerbName call);

    @Message
    String contractFieldUndeclared(VerbName call);

    @Message
    String contractFieldMistyped(VerbName call);

    @Message
    String contractValueUnenumerated(VerbName call);

    @Message
    String returnPartMissing(VerbName call);

    @Message
    String returnOutcomeUndeclared(VerbName call);

    @Message
    String referenceAbsent(VerbName call);

    @Message
    String invalidInstanceAddress(VerbName call, ArgumentPath path);

    @Message
    String invalidApparatus(VerbName call, ArgumentPath path);

    @Message
    String invalidClear(VerbName call, ArgumentPath path);

    @Message
    String invalidClearAndValue(VerbName call, ArgumentPath path);

    @Message
    String invalidOnlyWithoutParent(VerbName call, ArgumentPath path);

    @Message
    String invalidQuestions(VerbName call, ArgumentPath path, Bound min, Bound max);

    @Message
    String invalidOptions(VerbName call, ArgumentPath path, Bound min, Bound max);

    @Message
    String invalidIdentifier(VerbName call, ArgumentPath path, Bound max);

    @Message
    String invalidQuestionText(VerbName call, ArgumentPath path, Bound max);

    @Message
    String invalidOptionLabel(VerbName call, ArgumentPath path, Bound max);

    @Message
    String invalidSelectionNone(VerbName call, ArgumentPath path);

    @Message
    String invalidRepeated(VerbName call, ArgumentPath path);

    @Message
    String invalidAnswers(VerbName call, ArgumentPath path, Bound max);

    @Message
    String invalidAnswerText(VerbName call, ArgumentPath path);

    @Message
    String invalidAnswersDeclined(VerbName call, ArgumentPath path);

    @Message
    String invalidQuestionUnasked(VerbName call, ArgumentPath path);

    @Message
    String invalidAnswerRepeated(VerbName call, ArgumentPath path);

    @Message
    String invalidAnswerOptions(VerbName call, ArgumentPath path);

    @Message
    String argumentMissingRequired(VerbName call, ArgumentPath path, ArgumentPath question);

    @Message
    String activityMissing(VerbName call);

    @Message
    String activityUndeclared(VerbName call);

    @Message
    String concernsUnrelated(VerbName call);

    @Message
    String draftIncomplete(VerbName call, VerbName update);

    @Message
    String returnBasisUnlabelled(VerbName call);

    @Message
    String deliveryPartMissing(VerbName call);

    @Message
    String deliveryOutcomeUndeclared(VerbName call);

    @Message
    String resultFieldMissing(VerbName call);

    @Message
    String resultFieldUndeclared(VerbName call);

    @Message
    String definitionEntryMissing(VerbName call);

    @Message
    String definitionEntryUndeclared(VerbName call);

    @Message
    String definitionEntryMistyped(VerbName call);

    @Message
    String definitionEntryUnenumerated(VerbName call);

    @Message
    String criterionUnreported(VerbName call, ArgumentPath path, ArgumentPath criterion);

    @Message
    String invalidCriteria(VerbName call, ArgumentPath path);

    @Message
    String invalidCriterionUnknown(VerbName call, ArgumentPath path);

    @Message
    String invalidCriterionRepeated(VerbName call, ArgumentPath path);

    @Message
    String invalidTextEmpty(VerbName call, ArgumentPath path);

    @Message
    String invalidObjectAddress(VerbName call, ArgumentPath path);

    @Message
    String invalidAddressOfATask(VerbName call, ArgumentPath path);

    @Message
    String invalidAddressOfAnInstance(VerbName call, ArgumentPath path);

    @Message
    String invalidPartOfAnInstance(VerbName call, ArgumentPath path);

    @Message
    String invalidObjectFilter(VerbName call, ArgumentPath path);

    @Message
    String invalidReferencePair(VerbName call, ArgumentPath path);

    @Message
    String invalidFieldValue(VerbName call, ArgumentPath path);

    @Message
    String filterFieldUnprojected(VerbName call, ArgumentPath path);

    @Message
    String invalidPartMember(VerbName call, ArgumentPath path);

    @Message
    String invalidTitle(VerbName call, ArgumentPath path, Bound max);

    @Message
    String invalidDate(VerbName call, ArgumentPath path);

    @Message
    String invalidParentPosition(VerbName call, ArgumentPath path);

    @Message
    String invalidEnumerationMissing(VerbName call, ArgumentPath path);

    @Message
    String invalidEnumerationOnType(VerbName call, ArgumentPath path);

    @Message
    String invalidEnumerationUndeclared(VerbName call, ArgumentPath path);

    @Message
    String invalidFieldUndeclared(VerbName call, ArgumentPath path);

    @Message
    String invalidNameRepeated(VerbName call, ArgumentPath path);

    @Message
    String invalidNameForm(VerbName call, ArgumentPath path);

    @Message
    String invalidEnumerationValue(VerbName call, ArgumentPath path, Bound max);

    @Message
    String versionActivated(VerbName call, VerbName define);

    @Message
    String rolePerson(VerbName call);

    @Message
    String roleTakeUp(VerbName call);

    @Message
    String roleListing(VerbName call);

    @Message
    String roleAddedCall(VerbName call, String reason);

    @Message
    String filterFieldUndeclared(VerbName call);

    @Message
    String sortUndeclaredOfAListing(VerbName call);

    @Message
    String sortUndeclaredOfAList(VerbName call);
}
