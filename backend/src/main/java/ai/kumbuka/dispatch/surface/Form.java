/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

/**
 * The forms an argument takes, as an {@code ARGUMENT_INVALID} refusal states
 * the one a value missed.
 *
 * <p>A closed set rather than a sentence handed in by the place that refuses:
 * each form is one declared message of {@link RefusalMessages}, so a refusal
 * can say only what is declared, and a value the caller sent has no way into
 * it (DEC-0043 R18).
 */
public enum Form {

    FIELDS_OBJECT(RefusalCode.Message.INVALID_FIELDS_OBJECT),
    STRING(RefusalCode.Message.INVALID_STRING),
    ONE_OF(RefusalCode.Message.INVALID_ONE_OF),
    LIST_OF_STRINGS(RefusalCode.Message.INVALID_LIST_OF_STRINGS),
    OBJECT(RefusalCode.Message.INVALID_OBJECT),
    BOOLEAN(RefusalCode.Message.INVALID_BOOLEAN),
    WHOLE_NUMBER_FROM_ONE(RefusalCode.Message.INVALID_WHOLE_NUMBER_FROM_ONE),
    PARENT_ELSEWHERE(RefusalCode.Message.INVALID_PARENT_ELSEWHERE),
    APPARATUS_PATTERN(RefusalCode.Message.INVALID_APPARATUS_PATTERN),
    STATE_FILTER(RefusalCode.Message.INVALID_STATE_FILTER),
    BRACKET_FILTER(RefusalCode.Message.INVALID_BRACKET_FILTER),
    ADDRESS_FILTER(RefusalCode.Message.INVALID_ADDRESS_FILTER),
    ADDRESS_FILTER_ELSEWHERE(RefusalCode.Message.INVALID_ADDRESS_FILTER_ELSEWHERE),
    LEASE_END(RefusalCode.Message.INVALID_LEASE_END),
    INSTANT(RefusalCode.Message.INVALID_INSTANT),
    INSTANT_RANGE(RefusalCode.Message.INVALID_INSTANT_RANGE),
    ADDRESS(RefusalCode.Message.INVALID_ADDRESS),
    SCOPE(RefusalCode.Message.INVALID_SCOPE),
    SELECTOR(RefusalCode.Message.INVALID_SELECTOR),
    CURATION_TARGET(RefusalCode.Message.INVALID_CURATION_TARGET),
    ADDENDUM_TARGET(RefusalCode.Message.INVALID_ADDENDUM_TARGET),
    ADDENDA_EXHAUSTED(RefusalCode.Message.INVALID_ADDENDA_EXHAUSTED),
    ONCE(RefusalCode.Message.INVALID_ONCE),
    IDEMPOTENCY_KEY(RefusalCode.Message.INVALID_IDEMPOTENCY_KEY),
    TAG_UNKNOWN(RefusalCode.Message.INVALID_TAG_UNKNOWN),
    TAG_WITHDRAWN(RefusalCode.Message.INVALID_TAG_WITHDRAWN),
    TAG_FILTER(RefusalCode.Message.INVALID_TAG_FILTER),
    INSTANCE_ADDRESS(RefusalCode.Message.INVALID_INSTANCE_ADDRESS),
    APPARATUS(RefusalCode.Message.INVALID_APPARATUS),
    CLEAR(RefusalCode.Message.INVALID_CLEAR),
    CLEAR_AND_VALUE(RefusalCode.Message.INVALID_CLEAR_AND_VALUE),
    ONLY_WITHOUT_PARENT(RefusalCode.Message.INVALID_ONLY_WITHOUT_PARENT),
    QUESTIONS(RefusalCode.Message.INVALID_QUESTIONS),
    OPTIONS(RefusalCode.Message.INVALID_OPTIONS),
    IDENTIFIER(RefusalCode.Message.INVALID_IDENTIFIER),
    QUESTION_TEXT(RefusalCode.Message.INVALID_QUESTION_TEXT),
    OPTION_LABEL(RefusalCode.Message.INVALID_OPTION_LABEL),
    SELECTION_NONE(RefusalCode.Message.INVALID_SELECTION_NONE),
    REPEATED(RefusalCode.Message.INVALID_REPEATED),
    ANSWERS(RefusalCode.Message.INVALID_ANSWERS),
    ANSWER_TEXT(RefusalCode.Message.INVALID_ANSWER_TEXT),
    ANSWERS_DECLINED(RefusalCode.Message.INVALID_ANSWERS_DECLINED),
    QUESTION_UNASKED(RefusalCode.Message.INVALID_QUESTION_UNASKED),
    ANSWER_REPEATED(RefusalCode.Message.INVALID_ANSWER_REPEATED),
    ANSWER_OPTIONS(RefusalCode.Message.INVALID_ANSWER_OPTIONS),
    CRITERIA(RefusalCode.Message.INVALID_CRITERIA),
    CRITERION_UNKNOWN(RefusalCode.Message.INVALID_CRITERION_UNKNOWN),
    CRITERION_REPEATED(RefusalCode.Message.INVALID_CRITERION_REPEATED),
    TEXT_EMPTY(RefusalCode.Message.INVALID_TEXT_EMPTY),
    OBJECT_ADDRESS(RefusalCode.Message.INVALID_OBJECT_ADDRESS),
    ADDRESS_OF_A_TASK(RefusalCode.Message.INVALID_ADDRESS_OF_A_TASK),
    ADDRESS_OF_AN_INSTANCE(RefusalCode.Message.INVALID_ADDRESS_OF_AN_INSTANCE),
    PART_OF_AN_INSTANCE(RefusalCode.Message.INVALID_PART_OF_AN_INSTANCE),
    OBJECT_FILTER(RefusalCode.Message.INVALID_OBJECT_FILTER),
    REFERENCE_PAIR(RefusalCode.Message.INVALID_REFERENCE_PAIR),
    FIELD_VALUE(RefusalCode.Message.INVALID_FIELD_VALUE),
    FIELD_UNPROJECTED(RefusalCode.Message.FILTER_FIELD_UNPROJECTED),
    PART_MEMBER(RefusalCode.Message.INVALID_PART_MEMBER),
    TITLE(RefusalCode.Message.INVALID_TITLE),
    DATE(RefusalCode.Message.INVALID_DATE),
    PARENT_POSITION(RefusalCode.Message.INVALID_PARENT_POSITION),
    ENUMERATION_MISSING(RefusalCode.Message.INVALID_ENUMERATION_MISSING),
    ENUMERATION_ON_TYPE(RefusalCode.Message.INVALID_ENUMERATION_ON_TYPE),
    ENUMERATION_UNDECLARED(RefusalCode.Message.INVALID_ENUMERATION_UNDECLARED),
    FIELD_UNDECLARED(RefusalCode.Message.INVALID_FIELD_UNDECLARED),
    NAME_REPEATED(RefusalCode.Message.INVALID_NAME_REPEATED),
    NAME_FORM(RefusalCode.Message.INVALID_NAME_FORM),
    ENUMERATION_VALUE(RefusalCode.Message.INVALID_ENUMERATION_VALUE);

    private final RefusalCode.Message message;

    Form(RefusalCode.Message message) {
        this.message = message;
    }

    /** The message that states this form. */
    public RefusalCode.Message message() {
        return message;
    }
}
