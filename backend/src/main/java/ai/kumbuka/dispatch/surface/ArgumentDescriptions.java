/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import io.quarkus.qute.i18n.Message;
import io.quarkus.qute.i18n.MessageBundle;

/**
 * The description of every argument. An optional argument's description
 * names its fallback and says that null has the same effect as leaving it
 * out (DEC-0043 R17); every one is worded positively (R21).
 */
@MessageBundle("argument")
public interface ArgumentDescriptions {

    @Message
    String scope();

    @Message
    String selector();

    @Message
    String address();

    @Message
    String receipt();

    @Message
    String duration();

    @Message
    String remarkRequired();

    @Message
    String remarkOptional();

    @Message
    String fields();

    @Message
    String claimIdempotencyKey();

    @Message
    String createIdempotencyKey();

    @Message
    String annotateIdempotencyKey();

    @Message
    String deferNotBefore();

    @Message
    String askQuestions(Bound min, Bound max);

    @Message
    String askIdentifier(Bound max);

    @Message
    String askText(Bound max);

    @Message
    String askSelection();

    @Message
    String askRequired();

    @Message
    String askOptions(Bound min, Bound max);

    @Message
    String askLabel(Bound max);

    @Message
    String askFreeText();

    @Message
    String askHumanRequired();

    @Message
    String answerOutcome();

    @Message
    String answerAnswers(Bound max);

    @Message
    String answerQuestion();

    @Message
    String answerOptions();

    @Message
    String answerText();

    @Message
    String holdReason();

    @Message
    String deliverText();

    @Message
    String deliverVerdict();

    @Message
    String deliverOutcome();

    @Message
    String deliverTranslationBasis();

    @Message
    String deliverCriteria();

    @Message
    String deliverCriterion();

    @Message
    String deliverStatus();

    @Message
    String deliverEvidence();

    @Message
    String deliverValues();

    @Message
    String deliverFreeFields();

    @Message
    String createParent();

    @Message
    String createTitle();

    @Message
    String createApparatus();

    @Message
    String createText();

    @Message
    String updateTitle();

    @Message
    String updateApparatus();

    @Message
    String updateText();

    @Message
    String createDueDate();

    @Message
    String updateDueDate();

    @Message
    String readTextPart();

    @Message
    String queryState();

    @Message
    String queryApparatus();

    @Message
    String queryBracket();

    @Message
    String queryAddress();

    @Message
    String queryPageSize();

    @Message
    String queryAfter();

    @Message
    String querySort();

    @Message
    String queryDirection();

    @Message
    String annotateText();

    @Message
    String annotatePart();

    @Message
    String relateCuratedIn();

    @Message
    String queryTag();

    @Message
    String tagAttachTag();

    @Message
    String tagDetachTag();

    @Message
    String appendixAttachIdempotencyKey();

    @Message
    String addedCallIdempotencyKey();

    @Message
    String appendixAttachTitle(Bound max);

    @Message
    String appendixAttachBody();

    @Message
    String appendicesPageSize();

    @Message
    String appendicesAfter();

    @Message
    String readDefinitionVersion();

    @Message
    String startTitle();

    @Message
    String startInput();

    @Message
    String startTrigger();

    @Message
    String startItems();

    @Message
    String startReferences();

    @Message
    String startValues();

    @Message
    String instanceAddress();

    @Message
    String instanceConflictToken();

    @Message
    String instanceConfirmation();

    @Message
    String returnText();

    @Message
    String returnVerdict();

    @Message
    String returnOutcome();

    @Message
    String returnTranslationBasis();

    @Message
    String referenceKind();

    @Message
    String attachValue();

    @Message
    String detachValue();

    @Message
    String createActivity();

    @Message
    String createConcerns();

    @Message
    String createCriteria();

    @Message
    String createFreeFields();

    @Message
    String createTrigger();

    @Message
    String createReferences();

    @Message
    String updateActivity();

    @Message
    String updateConcerns();

    @Message
    String updateCriteria();

    @Message
    String updateFreeFields();

    @Message
    String updateClear();

    @Message
    String draftConflictToken();

    @Message
    String readAddress();

    @Message
    String tracePageSize();

    @Message
    String traceAfter();

    @Message
    String traceSort();

    @Message
    String traceDirection();

    @Message
    String queryObject();

    @Message
    String queryActivity();

    @Message
    String queryVerdict();

    @Message
    String queryOutcome();

    @Message
    String queryDueUntil();

    @Message
    String queryOverdue();

    @Message
    String queryReference();

    @Message
    String queryReferenceKind();

    @Message
    String queryFields();

    @Message
    String annotateCriterion();

    @Message
    String annotateQuestion();

    @Message
    String defineVerdictRequired();

    @Message
    String defineOutcomeRequired();

    @Message
    String defineOutcomeLabels();

    @Message
    String defineSchema();

    @Message
    String defineFieldName();

    @Message
    String defineFieldType();

    @Message
    String defineFieldTypesBeyond();

    @Message
    String defineFieldEnumeration();

    @Message
    String defineFieldMany();

    @Message
    String defineFieldParent();

    @Message
    String defineEnumerations();

    @Message
    String defineEnumerationName();

    @Message
    String defineEnumerationValues();

    @Message
    String defineActivities();

    @Message
    String defineActivityName();

    @Message
    String defineActivityVerdictRequired();

    @Message
    String defineActivityOutcomeRequired();

    @Message
    String defineActivityCriteriaRequired();

    @Message
    String defineActivityOutcomeLabels();

    @Message
    String defineActivityResultContract();

    @Message
    String defineActivityInputKind();

    @Message
    String defineActivityMayAsk();

    @Message
    String defineStartContract();

    @Message
    String defineContractField();

    @Message
    String defineContractRequired();

    @Message
    String activateVersion();
}
