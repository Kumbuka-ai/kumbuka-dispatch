/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import ai.kumbuka.dispatch.domain.DispatchPermission;
import ai.kumbuka.dispatch.domain.Question;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

/**
 * The calls of the verb surface: what each is named, the permission it checks
 * about its caller, the form its HTTP request takes, what it answers and the
 * arguments it takes.
 *
 * <p><strong>Thirty-nine calls are declared.</strong> The service is rebuilt on the
 * store line, and a call is declared in the same change that binds it to the
 * new kernel, never before: a call declared without a binding would be offered
 * and could not be made. {@code read_definition} came first; the acts on an
 * instance follow it -- {@code start}, {@code conclude}, {@code
 * instance_withdraw}, {@code reference_attach} and {@code reference_detach}
 * (REA-0010, catalogue "Acts on an instance") -- and then the draft and the
 * commission of a task: {@code create}, {@code update}, {@code delete} and
 * {@code send} (catalogues "Calls that are not transitions" and "Transitions
 * of a task"), the holding of a task: {@code claim}, {@code renew}, {@code
 * release} and {@code defer}, and its interruption and closing: {@code hold},
 * {@code resume}, {@code fail}, {@code reject} and {@code withdraw} (catalogue
 * "Transitions of a task"), {@code ask}, which puts a task on hold for a
 * bundle of questions, and {@code answer}, which answers that bundle and gives
 * the task back to its holder; {@code deliver}, which hands the return of a
 * task in, and {@code rework} and {@code accept}, which judge it. {@code
 * withdraw} is the task's; the instance is
 * withdrawn by {@code instance_withdraw}, whose act in the trail is {@code
 * withdraw} (D32). The five reads close the list (D39): {@code read}, the
 * control of a task or an instance without text and free fields; {@code
 * read_text} and {@code read_own_text}, one named part of the texts; {@code
 * read_free_fields}, the documents of free fields of one object; and {@code
 * read_trace}, the acts of an instance a page at a time. No read writes.
 * Six calls follow them (D40, D41, D42): {@code query}, which lists the tasks
 * or the instances of a selector a page at a time; {@code annotate}, the
 * commissioner's addendum to the commission or to an answer; {@code relate}
 * and {@code unrelate}, the curation of a closed task; and {@code tag_attach}
 * and {@code tag_detach}, the tags of a task. Two calls close the list
 * (D46): {@code appendix_attach}, which appends an appendix to a task, and
 * {@code read_appendices}, which reads them. {@code read_definition} reads on
 * the collection with its call in colon notation, under {@code
 * COLLECTION_READ_CALL}, since {@code query} takes the plain GET there. The
 * path for versions of the type of a selector closes the list (REA-0026 D6,
 * D28): {@code define}, which writes a version as a draft, and {@code
 * activate}, which puts a draft in force, both in colon notation on the
 * collection, as {@code start} is.
 *
 * <p><strong>This is the single source of the core's calls.</strong> The MCP
 * tool list, the input schemas, the closure of every call's arguments and the
 * declaration read them from here, and after them the calls a build adds to an
 * instance, which {@link AddedCalls} declares ({@link AddedCallSet}); the REST
 * routes of the core's calls are written by hand and {@code RestRouteFormTest}
 * holds them to this list. The shape is a plain value type with no framework
 * and no adapter import, because the router takes the same declaration.
 *
 * <h2>Permissions</h2>
 *
 * Every call names the one permission it checks about its caller, and checks
 * nothing else about the caller (ADR-0053/C10, {@link #permissions}).
 *
 * <h2>Descriptions</h2>
 *
 * Each is at most {@link SurfaceDeclaration#DESCRIPTION_BUDGET} characters,
 * and what explains one argument stands at that argument. Every text is in
 * {@code messages/tool.properties}, {@code argument.properties} and {@code
 * value.properties}; a call holds the references to them and no text.
 */
public enum ProcessVerb implements DeclaredCall {

    /**
     * Reads a version of a selector's definition, by its number or the one in
     * force: its schema with its enumerations, its activities with their
     * result contracts, its start contract, and the enumerations of the
     * platform's system fields (DEC-0056/C5, C6). It writes nothing but the
     * marks of activation the store still waits for (REA-0026 D17, D27).
     */
    READ_DEFINITION("read_definition", DispatchPermission.INSTANCE_READ,
        EffectClass.COLLECTION_READ_CALL, AnswerShape.DEFINITION,
        () -> Texts.tools().readDefinition(),
        List.of(
            Argument.top(Name.SCOPE, Argument.STRING, () -> Texts.arguments().scope()),
            Argument.top(Name.SELECTOR, Argument.STRING, () -> Texts.arguments().selector()),
            Argument.top(Name.VERSION, Argument.INTEGER, Argument.UNSET,
                () -> Texts.arguments().readDefinitionVersion()))),

    /**
     * Starts an instance of a selector, bound to the version in force, with
     * its title, an input text, a trigger reference, references and the field
     * values of the start contract (D4, D12, D18, D19).
     */
    START("start", DispatchPermission.INSTANCE_START, EffectClass.COLLECTION_COMPOUND,
        AnswerShape.INSTANCE, () -> Texts.tools().start(),
        List.of(
            Argument.top(Name.SCOPE, Argument.STRING, () -> Texts.arguments().scope()),
            Argument.top(Name.SELECTOR, Argument.STRING, () -> Texts.arguments().selector()),
            Argument.field(Name.TITLE, Argument.STRING, () -> Texts.arguments().startTitle()),
            Argument.field("input", Argument.STRING, Argument.UNSET,
                () -> Texts.arguments().startInput()),
            Argument.field("trigger", Argument.STRING, Argument.UNSET,
                () -> Texts.arguments().startTrigger()),
            Argument.fieldList("items", Argument.REFERENCE_PATTERN,
                () -> Texts.arguments().startItems()),
            Argument.fieldList("references", Argument.REFERENCE_PATTERN,
                () -> Texts.arguments().startReferences()),
            Argument.field(Name.VALUES, Argument.OBJECT, Argument.UNSET,
                () -> Texts.arguments().startValues()))),

    /** Closes a running instance as concluded, with its return. */
    CONCLUDE("conclude", DispatchPermission.INSTANCE_CONCLUDE, EffectClass.ITEM_TRANSITION,
        AnswerShape.INSTANCE, () -> Texts.tools().conclude(), closing()),

    /**
     * Closes a running instance as withdrawn, with its return; the act it
     * writes in the trail is {@code withdraw} (D32).
     */
    INSTANCE_WITHDRAW("instance_withdraw", DispatchPermission.INSTANCE_WITHDRAW,
        EffectClass.ITEM_TRANSITION, AnswerShape.INSTANCE,
        () -> Texts.tools().instanceWithdraw(), closing()),

    /** Sets a reference of a running instance, by an act of the kind refer (D12). */
    REFERENCE_ATTACH("reference_attach", DispatchPermission.INSTANCE_REFER,
        EffectClass.ITEM_TRANSITION, AnswerShape.INSTANCE,
        () -> Texts.tools().referenceAttach(),
        reference(() -> Texts.arguments().attachValue())),

    /** Ends a reference of a running instance, by an act of the kind unrefer (D12, D22). */
    REFERENCE_DETACH("reference_detach", DispatchPermission.INSTANCE_REFER,
        EffectClass.ITEM_TRANSITION, AnswerShape.INSTANCE,
        () -> Texts.tools().referenceDetach(),
        reference(() -> Texts.arguments().detachValue())),

    /**
     * Creates a task as a draft: in a running instance with a parent, or
     * without one as the first task of an instance it starts. Writes no act.
     */
    CREATE("create", DispatchPermission.TASK_COMMISSION, EffectClass.CREATE, AnswerShape.TASK,
        () -> Texts.tools().create(),
        List.of(
            Argument.top(Name.SCOPE, Argument.STRING, () -> Texts.arguments().scope()),
            Argument.top(Name.SELECTOR, Argument.STRING, () -> Texts.arguments().selector()),
            Argument.top("parent", Argument.STRING, Argument.UNSET,
                () -> Texts.arguments().createParent()),
            Argument.top(Name.IDEMPOTENCY_KEY, Argument.STRING, Argument.UNSET,
                () -> Texts.arguments().createIdempotencyKey()),
            Argument.field(Name.TITLE, Argument.STRING, () -> Texts.arguments().createTitle()),
            Argument.field(Name.APPARATUS, Argument.STRING, Argument.UNSET,
                () -> Texts.arguments().createApparatus()),
            Argument.field(Name.ACTIVITY, Argument.STRING, Argument.UNSET,
                () -> Texts.arguments().createActivity()),
            Argument.field("concerns", Argument.STRING, Argument.UNSET,
                () -> Texts.arguments().createConcerns()),
            Argument.fieldList(Name.CRITERIA, Argument.REFERENCE_PATTERN,
                () -> Texts.arguments().createCriteria()),
            Argument.field(Name.FREE_FIELDS, Argument.OBJECT, Argument.UNSET,
                () -> Texts.arguments().createFreeFields()),
            Argument.field(Name.TEXT, Argument.STRING, Argument.UNSET,
                () -> Texts.arguments().createText()),
            Argument.field("trigger", Argument.STRING, Argument.UNSET,
                () -> Texts.arguments().createTrigger()),
            Argument.fieldList("references", Argument.REFERENCE_PATTERN,
                () -> Texts.arguments().createReferences()),
            Argument.field(Name.DUE_DATE, Argument.STRING, Argument.UNSET,
                () -> Texts.arguments().createDueDate()))),

    /** Changes the draft of a task, under its conflict token, with {@code clear} (C7.7). */
    UPDATE("update", DispatchPermission.TASK_COMMISSION, EffectClass.FIELD_WRITE,
        AnswerShape.TASK, () -> Texts.tools().update(),
        List.of(
            Argument.top(Name.ADDRESS, Argument.STRING, () -> Texts.arguments().address()),
            Argument.top(Name.CONFLICT_TOKEN, Argument.STRING, Argument.UNSET,
                () -> Texts.arguments().draftConflictToken()),
            Argument.topList("clear", Argument.CLEAR_PATTERN, Argument.UNSET,
                () -> Texts.arguments().updateClear()),
            Argument.field(Name.TITLE, Argument.STRING, Argument.UNSET,
                () -> Texts.arguments().updateTitle()),
            Argument.field(Name.APPARATUS, Argument.STRING, Argument.UNSET,
                () -> Texts.arguments().updateApparatus()),
            Argument.field(Name.ACTIVITY, Argument.STRING, Argument.UNSET,
                () -> Texts.arguments().updateActivity()),
            Argument.field("concerns", Argument.STRING, Argument.UNSET,
                () -> Texts.arguments().updateConcerns()),
            Argument.fieldList(Name.CRITERIA, Argument.REFERENCE_PATTERN,
                () -> Texts.arguments().updateCriteria()),
            Argument.field(Name.FREE_FIELDS, Argument.OBJECT, Argument.UNSET,
                () -> Texts.arguments().updateFreeFields()),
            Argument.field(Name.TEXT, Argument.STRING, Argument.UNSET,
                () -> Texts.arguments().updateText()),
            Argument.field(Name.DUE_DATE, Argument.STRING, Argument.UNSET,
                () -> Texts.arguments().updateDueDate()))),

    /** Deletes a task in draft outright, under its conflict token (DEC-0015). */
    DELETE("delete", DispatchPermission.TASK_COMMISSION, EffectClass.ITEM_DELETE,
        AnswerShape.ADDRESS, () -> Texts.tools().delete(), onADraft()),

    /** Sends a task in draft: its draft becomes its commission, by the act send. */
    SEND("send", DispatchPermission.TASK_COMMISSION, EffectClass.ITEM_TRANSITION,
        AnswerShape.TASK, () -> Texts.tools().send(), onADraft()),

    /**
     * Takes an open task up and makes the caller its holder, with a receipt
     * and a lease; no conflict token (DEC-0041 C1), and an idempotency key may
     * come with it (C10.4).
     */
    CLAIM("claim", DispatchPermission.TASK_EXECUTE, EffectClass.ITEM_TRANSITION,
        AnswerShape.CLAIMED, () -> Texts.tools().claim(),
        List.of(
            Argument.top(Name.ADDRESS, Argument.STRING, () -> Texts.arguments().address()),
            Argument.top(Name.DURATION, Argument.STRING, Name.DEFAULT_DURATION,
                () -> Texts.arguments().duration()),
            Argument.top(Name.IDEMPOTENCY_KEY, Argument.STRING, Argument.UNSET,
                () -> Texts.arguments().claimIdempotencyKey()))),

    /** Extends the holder's lease, under its receipt and the conflict token. */
    RENEW("renew", DispatchPermission.TASK_EXECUTE, EffectClass.ITEM_TRANSITION,
        AnswerShape.TASK, () -> Texts.tools().renew(),
        List.of(
            Argument.top(Name.ADDRESS, Argument.STRING, () -> Texts.arguments().address()),
            Argument.top(Name.RECEIPT, Argument.STRING, () -> Texts.arguments().receipt()),
            Argument.top(Name.CONFLICT_TOKEN, Argument.STRING, Argument.UNSET,
                () -> Texts.arguments().draftConflictToken()),
            Argument.top(Name.DURATION, Argument.STRING, Name.DEFAULT_DURATION,
                () -> Texts.arguments().duration()))),

    /** Gives the task back, under the holder's receipt and without a conflict token (DEC-0041 C1). */
    RELEASE("release", DispatchPermission.TASK_EXECUTE, EffectClass.ITEM_TRANSITION,
        AnswerShape.TASK, () -> Texts.tools().release(),
        List.of(
            Argument.top(Name.ADDRESS, Argument.STRING, () -> Texts.arguments().address()),
            Argument.top(Name.RECEIPT, Argument.STRING, () -> Texts.arguments().receipt()),
            Argument.field(Name.REMARK, Argument.STRING, Argument.UNSET,
                () -> Texts.arguments().remarkOptional()))),

    /** Gives the task back until an instant, under the holder's receipt and the conflict token. */
    DEFER("defer", DispatchPermission.TASK_EXECUTE, EffectClass.ITEM_TRANSITION,
        AnswerShape.TASK, () -> Texts.tools().defer(),
        List.of(
            Argument.top(Name.ADDRESS, Argument.STRING, () -> Texts.arguments().address()),
            Argument.top(Name.RECEIPT, Argument.STRING, () -> Texts.arguments().receipt()),
            Argument.top(Name.CONFLICT_TOKEN, Argument.STRING, Argument.UNSET,
                () -> Texts.arguments().draftConflictToken()),
            Argument.field("not_before", Argument.STRING,
                () -> Texts.arguments().deferNotBefore()),
            Argument.field(Name.REMARK, Argument.STRING, Argument.UNSET,
                () -> Texts.arguments().remarkOptional()))),

    /**
     * Puts the holder's active task on hold while it waits on a dependency or
     * on something external, under its receipt and the conflict token.
     */
    HOLD("hold", DispatchPermission.TASK_EXECUTE, EffectClass.ITEM_TRANSITION,
        AnswerShape.TASK, () -> Texts.tools().hold(),
        asHolder(
            Argument.oneOf("reason", Argument.Placement.FIELDS, null, List.of(
                    Argument.value("dependency", () -> Texts.values().holdReasonDependency()),
                    Argument.value("external", () -> Texts.values().holdReasonExternal())),
                () -> Texts.arguments().holdReason()),
            remark(false))),

    /** Continues the holder's task on hold with a fresh lease, under its receipt and the token. */
    RESUME("resume", DispatchPermission.TASK_EXECUTE, EffectClass.ITEM_TRANSITION,
        AnswerShape.TASK, () -> Texts.tools().resume(),
        asHolder(Argument.top(Name.DURATION, Argument.STRING, Name.DEFAULT_DURATION,
            () -> Texts.arguments().duration()))),

    /** Closes the holder's task as failed, with a remark, under its receipt and the token. */
    FAIL("fail", DispatchPermission.TASK_EXECUTE, EffectClass.ITEM_TRANSITION,
        AnswerShape.TASK, () -> Texts.tools().fail(), asHolder(remark(true))),

    /** Declines an open task, with a remark, under the conflict token and without a hold. */
    REJECT("reject", DispatchPermission.TASK_EXECUTE, EffectClass.ITEM_TRANSITION,
        AnswerShape.TASK, () -> Texts.tools().reject(), onASentTask(remark(true))),

    /**
     * Withdraws a task and closes it as withdrawn, under the conflict token;
     * the call of the catalogue on a task, apart from {@code instance_withdraw}
     * on an instance (D32).
     */
    WITHDRAW("withdraw", DispatchPermission.TASK_WITHDRAW, EffectClass.ITEM_TRANSITION,
        AnswerShape.TASK, () -> Texts.tools().withdraw(), onASentTask(remark(false))),

    /**
     * Puts the holder's active task on hold for a bundle of one to eight
     * questions, under its receipt and the conflict token (D25, D26, D34).
     * The members of a question and of an option are declared as the
     * elements of {@code questions} (D35).
     */
    ASK("ask", DispatchPermission.TASK_EXECUTE, EffectClass.ITEM_TRANSITION,
        AnswerShape.TASK, () -> Texts.tools().ask(),
        asHolder(
            Argument.fieldObjects("questions", List.of(
                    Argument.member("id", Argument.STRING, true,
                        () -> Texts.arguments().askIdentifier(Bound.IDENTIFIER_MAX)),
                    Argument.member(Name.TEXT, Argument.STRING, true,
                        () -> Texts.arguments().askText(Bound.QUESTION_TEXT_MAX)),
                    Argument.memberOneOf("selection", true, List.of(
                            Argument.value(Name.NONE, () -> Texts.values().selectionNone()),
                            Argument.value("one", () -> Texts.values().selectionOne()),
                            Argument.value("many", () -> Texts.values().selectionMany())),
                        () -> Texts.arguments().askSelection()),
                    Argument.member("required", Argument.BOOLEAN, true,
                        () -> Texts.arguments().askRequired()),
                    Argument.memberObjects("options", Question.MIN_OPTIONS, List.of(
                            Argument.member("id", Argument.STRING, true,
                                () -> Texts.arguments().askIdentifier(Bound.IDENTIFIER_MAX)),
                            Argument.member("label", Argument.STRING, true,
                                () -> Texts.arguments().askLabel(Bound.OPTION_LABEL_MAX))),
                        () -> Texts.arguments().askOptions(Bound.OPTIONS_MIN, Bound.OPTIONS_MAX)),
                    Argument.memberOneOf("free_text", false, List.of(
                            Argument.value("allowed", () -> Texts.values().freeTextAllowed()),
                            Argument.value("not_allowed",
                                () -> Texts.values().freeTextNotAllowed())),
                        () -> Texts.arguments().askFreeText())),
                () -> Texts.arguments().askQuestions(Bound.QUESTIONS_MIN, Bound.QUESTIONS_MAX)),
            Argument.field("human_required", Argument.BOOLEAN, "false",
                () -> Texts.arguments().askHumanRequired()))),

    /**
     * Answers the youngest bundle of a task on hold for a question, or
     * declines it, under the conflict token; the task goes back to its holder
     * with a fresh lease (D25, D36). Not a holder's call. The members of an
     * entry of the answer are declared as the elements of {@code answers}
     * (D35).
     */
    ANSWER("answer", DispatchPermission.TASK_DECIDE, EffectClass.ITEM_TRANSITION,
        AnswerShape.TASK, () -> Texts.tools().answer(),
        onASentTask(
            Argument.oneOf(Name.OUTCOME, Argument.Placement.FIELDS, null, List.of(
                    Argument.value("answered", () -> Texts.values().answerOutcomeAnswered()),
                    Argument.value("declined", () -> Texts.values().answerOutcomeDeclined())),
                () -> Texts.arguments().answerOutcome()),
            Argument.optionalFieldObjects("answers", List.of(
                    Argument.member(Name.QUESTION, Argument.STRING, true,
                        () -> Texts.arguments().answerQuestion()),
                    Argument.member("options", Argument.ARRAY, false,
                        () -> Texts.arguments().answerOptions()),
                    Argument.member(Name.TEXT, Argument.STRING, false,
                        () -> Texts.arguments().answerText())),
                () -> Texts.arguments().answerAnswers(Bound.ANSWERS_MAX)))),

    /**
     * Delivers the holder's active task with its return, under its receipt and
     * the conflict token: the text, the verdict, the outcome label with its
     * translation basis, the status of each criterion of the commission, the
     * values of control fields and free fields, checked against the result
     * contract of the task's activity (REA-0010 D38). The members of a report
     * on a criterion are declared as the elements of {@code criteria} (D35).
     */
    DELIVER("deliver", DispatchPermission.TASK_EXECUTE, EffectClass.ITEM_TRANSITION,
        AnswerShape.TASK, () -> Texts.tools().deliver(),
        asHolder(
            Argument.field(Name.TEXT, Argument.STRING, () -> Texts.arguments().deliverText()),
            verdict(() -> Texts.arguments().deliverVerdict()),
            Argument.field(Name.OUTCOME, Argument.STRING, Argument.UNSET,
                () -> Texts.arguments().deliverOutcome()),
            Argument.field(Name.TRANSLATION_BASIS, Argument.STRING, Argument.UNSET,
                () -> Texts.arguments().deliverTranslationBasis()),
            Argument.optionalFieldObjects(Name.CRITERIA, List.of(
                    Argument.member("criterion", Argument.STRING, true,
                        () -> Texts.arguments().deliverCriterion()),
                    Argument.memberOneOf("status", true, List.of(
                            Argument.value("met", () -> Texts.values().criterionMet()),
                            Argument.value("not_met", () -> Texts.values().criterionNotMet()),
                            Argument.value("not_applicable",
                                () -> Texts.values().criterionNotApplicable())),
                        () -> Texts.arguments().deliverStatus()),
                    Argument.member("evidence", Argument.STRING, false,
                        () -> Texts.arguments().deliverEvidence())),
                () -> Texts.arguments().deliverCriteria()),
            Argument.field(Name.VALUES, Argument.OBJECT, Argument.UNSET,
                () -> Texts.arguments().deliverValues()),
            Argument.field(Name.FREE_FIELDS, Argument.OBJECT, Argument.UNSET,
                () -> Texts.arguments().deliverFreeFields()))),

    /**
     * Sends the delivered answer back to its holder with a remark, under the
     * conflict token and without a receipt; the holder continues with a fresh
     * lease of thirty minutes (REA-0010 D38).
     */
    REWORK("rework", DispatchPermission.TASK_CONFIRM, EffectClass.ITEM_TRANSITION,
        AnswerShape.TASK, () -> Texts.tools().rework(), onASentTask(remark(true))),

    /**
     * Accepts the delivered answer and closes the task as accepted, under the
     * conflict token; the values of the delivery come into force for the
     * instance (REA-0010 D18, D38).
     */
    ACCEPT("accept", DispatchPermission.TASK_CONFIRM, EffectClass.ITEM_TRANSITION,
        AnswerShape.TASK, () -> Texts.tools().accept(), onASentTask()),

    /**
     * Reads the control of a task or of an instance, without its texts and
     * its free fields: its state and attributes, its holder as the caller
     * stands to it, the texts it has by type, and the calls open (D39).
     */
    READ("read", DispatchPermission.INSTANCE_READ, EffectClass.ITEM_READ, AnswerShape.HEAD,
        () -> Texts.tools().read(),
        List.of(Argument.top(Name.ADDRESS, Argument.STRING,
            () -> Texts.arguments().readAddress()))),

    /** Reads one named part of the texts of a task or of an instance (D19, D39). */
    READ_TEXT("read_text", DispatchPermission.INSTANCE_READ_TEXT, EffectClass.ITEM_READ_CALL,
        AnswerShape.TEXT, () -> Texts.tools().readText(),
        List.of(Argument.top(Name.ADDRESS, Argument.STRING,
            () -> Texts.arguments().readAddress()), part())),

    /**
     * Reads one named part of the texts of a task its caller holds or
     * commissioned, the holder or the commissioner decided after the
     * permission (ADR-0053/C5, D39).
     */
    READ_OWN_TEXT("read_own_text", DispatchPermission.INSTANCE_READ_TEXT_OWN,
        EffectClass.ITEM_READ_CALL, AnswerShape.TEXT, () -> Texts.tools().readOwnText(),
        List.of(taskAddress(), part())),

    /** Reads the documents of free fields of one task or one instance (D15, D39). */
    READ_FREE_FIELDS("read_free_fields", DispatchPermission.INSTANCE_READ_FREE_FIELDS,
        EffectClass.ITEM_READ_CALL, AnswerShape.FREE_FIELDS,
        () -> Texts.tools().readFreeFields(),
        List.of(Argument.top(Name.ADDRESS, Argument.STRING,
            () -> Texts.arguments().readAddress()))),

    /** Reads the acts of an instance a page at a time, by ADR-0049 (D13, D17, D39). */
    READ_TRACE("read_trace", DispatchPermission.INSTANCE_READ, EffectClass.ITEM_READ_CALL,
        AnswerShape.TRACE, () -> Texts.tools().readTrace(),
        List.of(
            Argument.top(Name.ADDRESS, Argument.STRING, () -> Texts.arguments().instanceAddress()),
            Argument.top(Name.PAGE_SIZE, Argument.INTEGER, Name.DEFAULT_PAGE_SIZE,
                () -> Texts.arguments().tracePageSize()),
            Argument.top(Name.AFTER, Argument.STRING, Argument.UNSET,
                () -> Texts.arguments().traceAfter()),
            Argument.oneOf("sort", Argument.Placement.TOP, "id", List.of(
                    Argument.value("id", () -> Texts.values().traceSortId()),
                    Argument.value("created_at", () -> Texts.values().traceSortCreatedAt())),
                () -> Texts.arguments().traceSort()),
            Argument.oneOf("direction", Argument.Placement.TOP, "asc", List.of(
                    Argument.value("asc", () -> Texts.values().directionAsc()),
                    Argument.value("desc", () -> Texts.values().directionDesc())),
                () -> Texts.arguments().traceDirection()))),

    /**
     * Lists the tasks or the instances of a selector a page at a time, by
     * ADR-0049, narrowed by the declared filters of the object listed, and of
     * instances sorted besides by a control field (D40, D41, D42). Each entry
     * is the object as a call on it answers it; the rest is the read's.
     */
    QUERY("query", DispatchPermission.INSTANCE_READ, EffectClass.COLLECTION_READ,
        AnswerShape.LISTING, () -> Texts.tools().query(),
        List.of(
            Argument.top(Name.SCOPE, Argument.STRING, () -> Texts.arguments().scope()),
            Argument.top(Name.SELECTOR, Argument.STRING, () -> Texts.arguments().selector()),
            Argument.oneOf("object", Argument.Placement.TOP, "task", List.of(
                    Argument.value("task", () -> Texts.values().objectTask()),
                    Argument.value("instance", () -> Texts.values().objectInstance())),
                () -> Texts.arguments().queryObject()),
            Argument.top(Name.STATE, Argument.STRING, Argument.UNSET,
                () -> Texts.arguments().queryState()),
            Argument.top(Name.APPARATUS, Argument.STRING, Argument.UNSET,
                () -> Texts.arguments().queryApparatus()),
            Argument.top("bracket", Argument.STRING, Argument.UNSET,
                () -> Texts.arguments().queryBracket()),
            Argument.top(Name.ADDRESS, Argument.STRING, Argument.UNSET,
                () -> Texts.arguments().queryAddress()),
            Argument.top(Name.TAG, Argument.STRING, Argument.UNSET,
                () -> Texts.arguments().queryTag()),
            Argument.top(Name.ACTIVITY, Argument.STRING, Argument.UNSET,
                () -> Texts.arguments().queryActivity()),
            verdict(Argument.Placement.TOP, () -> Texts.arguments().queryVerdict()),
            Argument.top(Name.OUTCOME, Argument.STRING, Argument.UNSET,
                () -> Texts.arguments().queryOutcome()),
            Argument.top("due_until", Argument.STRING, Argument.UNSET,
                () -> Texts.arguments().queryDueUntil()),
            Argument.oneOf("overdue", Argument.Placement.TOP, Argument.UNSET, List.of(
                    Argument.value("true", () -> Texts.values().overdueTrue())),
                () -> Texts.arguments().queryOverdue()),
            Argument.top("reference", Argument.STRING, Argument.UNSET,
                () -> Texts.arguments().queryReference()),
            Argument.oneOf("reference_kind", Argument.Placement.TOP, Argument.UNSET,
                referenceKinds(), () -> Texts.arguments().queryReferenceKind()),
            Argument.top(Argument.FIELDS, Argument.OBJECT, Argument.UNSET,
                () -> Texts.arguments().queryFields()),
            Argument.top(Name.PAGE_SIZE, Argument.INTEGER, Name.DEFAULT_PAGE_SIZE,
                () -> Texts.arguments().queryPageSize()),
            Argument.top(Name.AFTER, Argument.STRING, Argument.UNSET,
                () -> Texts.arguments().queryAfter()),
            Argument.openOneOf("sort", "id", List.of(
                    Argument.value("id", () -> Texts.values().sortId()),
                    Argument.value("created_at", () -> Texts.values().sortCreatedAt()),
                    Argument.value("fields.<name>", () -> Texts.values().sortField())),
                Argument.SORT_PATTERN, () -> Texts.arguments().querySort()),
            Argument.oneOf("direction", Argument.Placement.TOP, "asc", List.of(
                    Argument.value("asc", () -> Texts.values().directionAsc()),
                    Argument.value("desc", () -> Texts.values().directionDesc())),
                () -> Texts.arguments().queryDirection()))),

    /**
     * Adds an addendum to the commission in force, one of its criteria, or
     * an answer the commissioner gave, on a task whose work runs (D37, D40).
     */
    ANNOTATE("annotate", DispatchPermission.TASK_COMMISSION, EffectClass.ITEM_TRANSITION,
        AnswerShape.TASK, () -> Texts.tools().annotate(),
        List.of(taskAddress(), taskToken(),
            Argument.top(Name.IDEMPOTENCY_KEY, Argument.STRING, Argument.UNSET,
                () -> Texts.arguments().annotateIdempotencyKey()),
            Argument.oneOf("part", Argument.Placement.FIELDS, null, List.of(
                    Argument.value("dispatch", () -> Texts.values().annotatePartDispatch()),
                    Argument.value("answer", () -> Texts.values().annotatePartAnswer())),
                () -> Texts.arguments().annotatePart()),
            Argument.field("criterion", Argument.STRING, Argument.UNSET,
                () -> Texts.arguments().annotateCriterion()),
            Argument.field(Name.QUESTION, Argument.STRING, Argument.UNSET,
                () -> Texts.arguments().annotateQuestion()),
            Argument.field(Name.TEXT, Argument.STRING, () -> Texts.arguments().annotateText()))),

    /** Records the task a closed task was curated into, as a reference with its act. */
    RELATE("relate", DispatchPermission.TASK_COMMISSION, EffectClass.ITEM_TRANSITION,
        AnswerShape.TASK, () -> Texts.tools().relate(),
        List.of(taskAddress(), taskToken(),
            Argument.field("curated_in", Argument.STRING,
                () -> Texts.arguments().relateCuratedIn()))),

    /** Ends the curation of a closed task. */
    UNRELATE("unrelate", DispatchPermission.TASK_COMMISSION, EffectClass.ITEM_TRANSITION,
        AnswerShape.TASK, () -> Texts.tools().unrelate(), onASentTask()),

    /** Attaches a tag of the scope to a task from its first send on, by an act tag (D5). */
    TAG_ATTACH("tag_attach", DispatchPermission.TASK_TAG, EffectClass.ITEM_TRANSITION,
        AnswerShape.TASK, () -> Texts.tools().tagAttach(),
        List.of(taskAddress(), Argument.field(Name.TAG, Argument.STRING,
            () -> Texts.arguments().tagAttachTag()))),

    /** Detaches a tag from a task, by an act untag that ends it (D5, D22). */
    TAG_DETACH("tag_detach", DispatchPermission.TASK_TAG, EffectClass.ITEM_TRANSITION,
        AnswerShape.TASK, () -> Texts.tools().tagDetach(),
        List.of(taskAddress(), Argument.field(Name.TAG, Argument.STRING,
            () -> Texts.arguments().tagDetachTag()))),

    /**
     * Appends an appendix to a task from open to delivered, for the
     * commissioner of its commission in force and for its holder, by an act
     * appendix_attach that leaves its state and its conflict token; no
     * conflict token, an idempotency key may come with it (D30, D46).
     */
    APPENDIX_ATTACH("appendix_attach", DispatchPermission.TASK_APPENDIX_ATTACH,
        EffectClass.ITEM_TRANSITION, AnswerShape.APPENDED, () -> Texts.tools().appendixAttach(),
        List.of(taskAddress(),
            Argument.top(Name.IDEMPOTENCY_KEY, Argument.STRING, Argument.UNSET,
                () -> Texts.arguments().appendixAttachIdempotencyKey()),
            Argument.field(Name.TITLE, Argument.STRING,
                () -> Texts.arguments().appendixAttachTitle(Bound.APPENDIX_TITLE_MAX)),
            Argument.field("body", Argument.STRING,
                () -> Texts.arguments().appendixAttachBody()))),

    /**
     * Reads the appendices of a task a page at a time, by ADR-0049, in the
     * order of their ordinal, from its first send on (D46).
     */
    READ_APPENDICES("read_appendices", DispatchPermission.INSTANCE_READ_TEXT,
        EffectClass.ITEM_READ_CALL, AnswerShape.APPENDICES, () -> Texts.tools().readAppendices(),
        List.of(taskAddress(),
            Argument.top(Name.PAGE_SIZE, Argument.INTEGER, Name.DEFAULT_PAGE_SIZE,
                () -> Texts.arguments().appendicesPageSize()),
            Argument.top(Name.AFTER, Argument.STRING, Argument.UNSET,
                () -> Texts.arguments().appendicesAfter()))),

    /**
     * Writes a complete version of the type of a declared selector as a
     * draft, at the next number of the selector: its control fields with
     * their types, the mark many, their enumerations and the parent of a
     * member, its enumerations,
     * its activities with their result contracts and outcome labels, its
     * start contract and its outcome labels -- the members the read of a
     * definition answers under fields, without the number, the state and the
     * system enumerations the service assigns. It carries no rule, no order of
     * activities and no condition (REA-0026 D6, D28; DEC-0055). A build adds
     * members to an entry of its schema and of its activities by {@link
     * DefinitionMembers}; {@link #arguments(DefinitionMembers)} declares them
     * (REA-0027 D22).
     */
    DEFINE("define", DispatchPermission.SCHEMA_MANAGE, EffectClass.COLLECTION_COMPOUND,
        AnswerShape.DEFINITION, () -> Texts.tools().define(),
        List.of(
            Argument.top(Name.SCOPE, Argument.STRING, () -> Texts.arguments().scope()),
            Argument.top(Name.SELECTOR, Argument.STRING, () -> Texts.arguments().selector()),
            Argument.field(Name.VERDICT_REQUIRED, Argument.BOOLEAN,
                () -> Texts.arguments().defineVerdictRequired()),
            Argument.field(Name.OUTCOME_REQUIRED, Argument.BOOLEAN,
                () -> Texts.arguments().defineOutcomeRequired()),
            Argument.fieldStrings(Name.OUTCOME_LABELS,
                () -> Texts.arguments().defineOutcomeLabels()),
            Argument.optionalFieldObjects(Name.SCHEMA, List.of(
                    Argument.member(Name.MEMBER_NAME, Argument.STRING, true,
                        () -> Texts.arguments().defineFieldName()),
                    Argument.member("type", Argument.STRING, true,
                        () -> Texts.arguments().defineFieldType()),
                    Argument.member("enumeration", Argument.STRING, false,
                        () -> Texts.arguments().defineFieldEnumeration()),
                    Argument.member("many", Argument.BOOLEAN, "false",
                        () -> Texts.arguments().defineFieldMany()),
                    Argument.member("parent", Argument.INTEGER, Argument.UNSET,
                        () -> Texts.arguments().defineFieldParent())),
                () -> Texts.arguments().defineSchema()),
            Argument.optionalFieldObjects("enumerations", List.of(
                    Argument.member(Name.MEMBER_NAME, Argument.STRING, true,
                        () -> Texts.arguments().defineEnumerationName()),
                    Argument.member(Name.VALUES, Argument.ARRAY, true,
                        () -> Texts.arguments().defineEnumerationValues())),
                () -> Texts.arguments().defineEnumerations()),
            Argument.optionalFieldObjects(Name.ACTIVITIES, List.of(
                    Argument.member(Name.MEMBER_NAME, Argument.STRING, true,
                        () -> Texts.arguments().defineActivityName()),
                    Argument.member(Name.VERDICT_REQUIRED, Argument.BOOLEAN, true,
                        () -> Texts.arguments().defineActivityVerdictRequired()),
                    Argument.member(Name.OUTCOME_REQUIRED, Argument.BOOLEAN, true,
                        () -> Texts.arguments().defineActivityOutcomeRequired()),
                    Argument.member("criteria_required", Argument.BOOLEAN, true,
                        () -> Texts.arguments().defineActivityCriteriaRequired()),
                    Argument.member(Name.OUTCOME_LABELS, Argument.ARRAY, false,
                        () -> Texts.arguments().defineActivityOutcomeLabels()),
                    Argument.memberObjects("result_contract", contractEntry(),
                        () -> Texts.arguments().defineActivityResultContract()),
                    Argument.memberOneOf("input_kind", true, List.of(
                            Argument.value(Name.TEXT, () -> Texts.values().inputKindText()),
                            Argument.value("parameters",
                                () -> Texts.values().inputKindParameters()),
                            Argument.value(Name.NONE, () -> Texts.values().inputKindNone())),
                        () -> Texts.arguments().defineActivityInputKind()),
                    Argument.member("may_ask", Argument.BOOLEAN, true,
                        () -> Texts.arguments().defineActivityMayAsk())),
                () -> Texts.arguments().defineActivities()),
            Argument.optionalFieldObjects("start_contract", contractEntry(),
                () -> Texts.arguments().defineStartContract()))),

    /**
     * Puts a draft of a selector in force and takes the version in force
     * before it out of force; a version that is or was in force enters force
     * no second time. Reserved for a person: an identity whose token names it
     * technical or internal is refused (REA-0026 D6, D7, D28, D29).
     */
    ACTIVATE("activate", DispatchPermission.SCHEMA_MANAGE, EffectClass.COLLECTION_COMPOUND,
        AnswerShape.DEFINITION, () -> Texts.tools().activate(),
        List.of(
            Argument.top(Name.SCOPE, Argument.STRING, () -> Texts.arguments().scope()),
            Argument.top(Name.SELECTOR, Argument.STRING, () -> Texts.arguments().selector()),
            Argument.top(Name.VERSION, Argument.INTEGER,
                () -> Texts.arguments().activateVersion())));

    /** The prefix every call carries on the assistant surface. */
    public static final String PREFIX = "dispatch_";

    /** The names of the arguments several calls take, each written once. */
    private static final class Name {
        static final String SCHEMA = "schema";
        static final String ACTIVITIES = "activities";

        static final String SCOPE = "scope";
        static final String SELECTOR = "selector";
        static final String ADDRESS = "address";
        static final String CONFLICT_TOKEN = "conflict_token";
        static final String TITLE = "title";
        static final String TEXT = "text";
        static final String RECEIPT = "receipt";
        static final String DURATION = "duration";
        static final String REMARK = "remark";
        static final String OUTCOME = "outcome";
        static final String TRANSLATION_BASIS = "translation_basis";
        static final String CRITERIA = "criteria";
        static final String FREE_FIELDS = "free_fields";
        static final String STATE = "state";
        static final String TAG = "tag";
        static final String IDEMPOTENCY_KEY = "idempotency_key";
        static final String APPARATUS = "apparatus";
        static final String ACTIVITY = "activity";
        static final String QUESTION = "question";
        static final String PAGE_SIZE = "page_size";
        static final String MEMBER_NAME = "name";
        static final String VERDICT_REQUIRED = "verdict_required";
        static final String OUTCOME_REQUIRED = "outcome_required";
        static final String OUTCOME_LABELS = "outcome_labels";
        static final String VALUES = "values";
        static final String VERSION = "version";
        static final String NONE = "none";
        static final String AFTER = "after";
        static final String DUE_DATE = "due_date";

        /** The duration of a hold where a call names none (REA-0010, parameters of the wave). */
        static final String DEFAULT_DURATION = "PT30M";

        /** The page size of a trace or a listing that names none (ADR-0049). */
        static final String DEFAULT_PAGE_SIZE = "50";

        private Name() {
        }
    }

    private final String verb;
    private final DispatchPermission permission;
    private final EffectClass effectClass;
    private final AnswerShape answerShape;
    private final Supplier<String> description;
    private final List<Argument> arguments;

    ProcessVerb(String verb, DispatchPermission permission, EffectClass effectClass,
                AnswerShape answerShape, Supplier<String> description, List<Argument> arguments) {
        this.verb = verb;
        this.permission = permission;
        this.effectClass = effectClass;
        this.answerShape = answerShape;
        this.description = description;
        this.arguments = List.copyOf(arguments);
    }

    /** The members of an entry of a contract: the field it names, and whether it is required. */
    private static List<Argument> contractEntry() {
        return List.of(
            Argument.member("field", Argument.STRING, true,
                () -> Texts.arguments().defineContractField()),
            Argument.member("required", Argument.BOOLEAN, true,
                () -> Texts.arguments().defineContractRequired()));
    }

    /** The arguments of the two closings: the address, the fences, and the return. */
    private static List<Argument> closing() {
        return List.of(
            Argument.top(Name.ADDRESS, Argument.STRING, () -> Texts.arguments().instanceAddress()),
            Argument.top(Name.CONFLICT_TOKEN, Argument.STRING, Argument.UNSET,
                () -> Texts.arguments().instanceConflictToken()),
            Argument.top("confirmation", Argument.STRING, Argument.UNSET,
                () -> Texts.arguments().instanceConfirmation()),
            Argument.field(Name.TEXT, Argument.STRING, () -> Texts.arguments().returnText()),
            verdict(() -> Texts.arguments().returnVerdict()),
            Argument.field(Name.OUTCOME, Argument.STRING, Argument.UNSET,
                () -> Texts.arguments().returnOutcome()),
            Argument.field(Name.TRANSLATION_BASIS, Argument.STRING, Argument.UNSET,
                () -> Texts.arguments().returnTranslationBasis()));
    }

    /** The verdict of a return, of a closing or of a delivery: optional, one of three values. */
    private static Argument verdict(Supplier<String> description) {
        return verdict(Argument.Placement.FIELDS, description);
    }

    /** A verdict at a place: optional, one of three values; a filter's at the top level. */
    private static Argument verdict(Argument.Placement placement, Supplier<String> description) {
        return Argument.oneOf("verdict", placement, Argument.UNSET, List.of(
                Argument.value("green", () -> Texts.values().verdictGreen()),
                Argument.value("red", () -> Texts.values().verdictRed()),
                Argument.value(Name.QUESTION, () -> Texts.values().verdictQuestion())),
            description);
    }

    /** The two kinds of reference an instance carries beside its trigger (D12). */
    private static List<Argument.Value> referenceKinds() {
        return List.of(
            Argument.value("item", () -> Texts.values().referenceKindItem()),
            Argument.value("reference", () -> Texts.values().referenceKindReference()));
    }

    /** The arguments of {@code delete} and {@code send}: the task's address and its token. */
    private static List<Argument> onADraft() {
        return List.of(
            Argument.top(Name.ADDRESS, Argument.STRING, () -> Texts.arguments().address()),
            Argument.top(Name.CONFLICT_TOKEN, Argument.STRING, Argument.UNSET,
                () -> Texts.arguments().draftConflictToken()));
    }

    /**
     * The arguments of a holder's call that carries the conflict token: the
     * task's address, the receipt, the token, and the call's own.
     */
    private static List<Argument> asHolder(Argument... own) {
        List<Argument> arguments = new ArrayList<>(List.of(taskAddress(),
            Argument.top(Name.RECEIPT, Argument.STRING, () -> Texts.arguments().receipt()),
            taskToken()));
        arguments.addAll(List.of(own));
        return arguments;
    }

    /** The arguments of a call on a sent task without a hold: the address, the token, its own. */
    private static List<Argument> onASentTask(Argument... own) {
        List<Argument> arguments = new ArrayList<>(List.of(taskAddress(), taskToken()));
        arguments.addAll(List.of(own));
        return arguments;
    }

    /** The complete address of the task a call is on. */
    private static Argument taskAddress() {
        return Argument.top(Name.ADDRESS, Argument.STRING, () -> Texts.arguments().address());
    }

    /** The conflict token a call on a task is fenced by. */
    private static Argument taskToken() {
        return Argument.top(Name.CONFLICT_TOKEN, Argument.STRING, Argument.UNSET,
            () -> Texts.arguments().draftConflictToken());
    }

    /** The remark a call keeps as content of its act, required or optional. */
    private static Argument remark(boolean required) {
        return required
            ? Argument.field(Name.REMARK, Argument.STRING, () -> Texts.arguments().remarkRequired())
            : Argument.field(Name.REMARK, Argument.STRING, Argument.UNSET,
                () -> Texts.arguments().remarkOptional());
    }

    /**
     * The part of the texts a read names: one of the five a task carries, of
     * which an instance carries {@code input} and {@code return} (D19, D39).
     */
    private static Argument part() {
        return Argument.oneOf("part", Argument.Placement.TOP, null, List.of(
                Argument.value("dispatch", () -> Texts.values().readTextPartDispatch()),
                Argument.value("return", () -> Texts.values().readTextPartReturn()),
                Argument.value("thread", () -> Texts.values().readTextPartThread()),
                Argument.value("addenda", () -> Texts.values().readTextPartAddenda()),
                Argument.value("input", () -> Texts.values().readTextPartInput())),
            () -> Texts.arguments().readTextPart());
    }

    /** The arguments of the two calls on a reference: the address, its kind and its value. */
    private static List<Argument> reference(Supplier<String> value) {
        return List.of(
            Argument.top(Name.ADDRESS, Argument.STRING, () -> Texts.arguments().instanceAddress()),
            Argument.oneOf("kind", Argument.Placement.FIELDS, null, referenceKinds(),
                () -> Texts.arguments().referenceKind()),
            Argument.field("value", Argument.STRING, value));
    }

    /** The verb without a prefix: the name on REST. */
    public String verb() {
        return verb;
    }

    /** The name on the assistant surface: the verb, prefixed {@code dispatch_}. */
    public String call() {
        return PREFIX + verb;
    }

    /** The name this call goes by on one surface. */
    public String on(Surface surface) {
        return surface == Surface.MCP ? call() : verb;
    }

    /**
     * The call as {@code surface} names it, as a text addressed to a caller or
     * a log line may carry it (C12.3, C13.2): with {@link
     * AddedCall#verbName(String, Surface)} for a call a part added, the way
     * from a declared verb to a {@link VerbName}, so that a name no call
     * declares has no way into a message, a refusal or a step of {@code next}.
     */
    public VerbName verbName(Surface surface) {
        return VerbName.of(on(surface));
    }

    /**
     * The permission this call checks about its caller, and nothing else
     * about the caller: exactly one (ADR-0053/C10).
     */
    public List<DispatchPermission> permissions() {
        return List.of(permission);
    }

    /**
     * The effect class of this call, by the router's name for it (ADR-0039):
     * the form its HTTP request takes. {@code RestRouteFormTest} holds the
     * REST routes of this service to it.
     */
    public EffectClass effectClass() {
        return effectClass;
    }

    /** The shape of this call's answer. */
    public AnswerShape answerShape() {
        return answerShape;
    }

    /** What the call does, from its bundle (concept section 3.5, DEC-0043 R3 and R21). */
    public String description() {
        return description.get();
    }

    /** The arguments the call takes, in their declared order. */
    public List<Argument> arguments() {
        return arguments;
    }

    /**
     * The arguments the call takes in a build, in their declared order: those
     * of {@link #arguments()}, and for {@code define} the entries of {@code
     * schema} and {@code activities} with the members the build adds after
     * the ones declared here (REA-0027 D22), the type of an entry of {@code
     * schema} described with the types the build carries beyond the community
     * catalogue (D28 (3)); for {@code create} the members
     * the build adds to the creation of a task and then those it adds to the
     * start of an instance, and for {@code start} the latter, each under
     * {@code fields} after the arguments declared here (REA-0029 D10). The
     * members a build adds to the answer of the read of a task alone ({@link
     * DefinitionMembers#taskAnswer()}) no call takes (REA-0029 D18).
     *
     * @param added the members the build adds to the declaration of {@code define}
     */
    public List<Argument> arguments(DefinitionMembers added) {
        return switch (this) {
            case DEFINE -> arguments.stream()
                .map(argument -> switch (argument.name()) {
                    case Name.SCHEMA -> typed(argument.adding(added.field()), added.types());
                    case Name.ACTIVITIES -> argument.adding(added.activity());
                    default -> argument;
                })
                .toList();
            case CREATE -> adding(arguments, added.task(), added.instance());
            case START -> adding(arguments, added.instance());
            default -> arguments;
        };
    }

    /**
     * The entries of {@code fields.schema} with the description of their type
     * naming the community catalogue and then the types the build's type
     * check carries beyond it (REA-0027 D28 (3)); as declared where the build
     * names none.
     */
    private static Argument typed(Argument schema, List<String> types) {
        if (types.isEmpty()) {
            return schema;
        }
        String beyond = String.join(", ", types);
        return schema.describingMember("type", () -> Texts.arguments().defineFieldType() + ", "
            + Texts.arguments().defineFieldTypesBeyond() + " " + beyond);
    }

    /**
     * The arguments of {@code create} or {@code start} with the members a
     * build adds after them, each under {@code fields} (REA-0029 D10).
     *
     * @throws IllegalStateException where an added member is placed elsewhere
     *                               than under {@code fields}, or repeats the
     *                               name of an argument the call declares or
     *                               of another added member
     */
    @SafeVarargs
    private static List<Argument> adding(List<Argument> declared, List<Argument>... added) {
        List<Argument> arguments = new ArrayList<>(declared);
        for (List<Argument> members : added) {
            for (Argument member : members) {
                if (!member.isField()) {
                    throw new IllegalStateException("a member a build adds to create or start "
                        + "is placed under fields: " + member.name());
                }
                if (arguments.stream().anyMatch(argument -> argument.isField()
                        && argument.name().equals(member.name()))) {
                    throw new IllegalStateException("fields declares a member twice: "
                        + member.name());
                }
                arguments.add(member);
            }
        }
        return List.copyOf(arguments);
    }

    /**
     * The members the answer of this call carries under {@code fields} in a
     * build: those of {@link AnswerShape#fields()}, and for {@code read} the
     * members a build adds to the creation of a task and to the start of an
     * instance after them, each name once, as the read answers what the
     * reader of the added members returns (REA-0029 D10), and after those the
     * members a build adds to the answer of the read of a task alone, which
     * no call takes (REA-0029 D18).
     *
     * @param added the members the build adds
     * @throws IllegalStateException where an added member repeats a name the
     *                               answer of {@code read} carries itself, or
     *                               a member of the answer of the read of a
     *                               task is placed elsewhere than under
     *                               {@code fields} or repeats a name the
     *                               answer names before it
     */
    public List<String> answerFields(DefinitionMembers added) {
        List<String> fields = new ArrayList<>(answerShape.fields());
        if (this != READ) {
            return fields;
        }
        List<String> own = List.copyOf(fields);
        for (List<Argument> members : List.of(added.task(), added.instance())) {
            for (Argument member : members) {
                if (own.contains(member.name())) {
                    throw new IllegalStateException("the answer of read carries a member "
                        + "twice: " + member.name());
                }
                if (!fields.contains(member.name())) {
                    fields.add(member.name());
                }
            }
        }
        for (Argument member : added.taskAnswer()) {
            if (!member.isField()) {
                throw new IllegalStateException("a member a build adds to the answer of read "
                    + "is placed under fields: " + member.name());
            }
            if (fields.contains(member.name())) {
                throw new IllegalStateException("the answer of read carries a member "
                    + "twice: " + member.name());
            }
            fields.add(member.name());
        }
        return List.copyOf(fields);
    }

    /** The arguments that travel at the top level. */
    public List<Argument> topArguments() {
        return arguments.stream().filter(a -> !a.isField()).toList();
    }

    /** The arguments that travel under {@code fields}. */
    public List<Argument> fieldArguments() {
        return arguments.stream().filter(Argument::isField).toList();
    }

    /** Whether this call carries a {@code fields} object at all. */
    public boolean hasFields() {
        return !fieldArguments().isEmpty();
    }

    /** The declared top-level argument of this name; empty where there is none. */
    public Optional<Argument> argument(String name) {
        return topArguments().stream().filter(a -> a.name().equals(name)).findFirst();
    }

    /** The declared argument of this name under {@code fields}; empty where there is none. */
    public Optional<Argument> field(String name) {
        return fieldArguments().stream().filter(a -> a.name().equals(name)).findFirst();
    }

    /** The declared top-level argument of this name; a defect where there is none. */
    public Argument declared(String name) {
        return argument(name).orElseThrow(() ->
            new IllegalStateException(call() + " declares no " + name));
    }

    /** The declared argument of this name under {@code fields}; a defect where there is none. */
    public Argument declaredField(String name) {
        return field(name).orElseThrow(() ->
            new IllegalStateException(call() + " declares no fields." + name));
    }

    /**
     * The declared argument of this name under {@code fields} in a build, with
     * the members the build adds ({@link #arguments(DefinitionMembers)}); a
     * defect where there is none.
     */
    public Argument declaredField(String name, DefinitionMembers added) {
        return arguments(added).stream()
            .filter(argument -> argument.isField() && argument.name().equals(name))
            .findFirst()
            .orElseThrow(() -> new IllegalStateException(call() + " declares no fields." + name));
    }

    /**
     * The reasons a refusal of this call may name, in the order of the codes.
     *
     * <p>Read off what the call is. Every call is refused for its form and its
     * arguments, for the header that names the surface, for a scope or an
     * object the caller cannot see, for a scope of a kind this service does
     * not serve, for a caller without the call's permission, at an address
     * that carries another verb, and for a fault of ours. A call that writes
     * is refused besides in a locked scope, in one the caller may only read,
     * and at the address of a collection where it writes to an object. A call on an instance is refused for an instance that is closed;
     * a closing besides without a conflict token, with a stale one, and for
     * unfinished tasks until it carries their confirmation. A claim is refused
     * for a task another holds, a deferral that runs, a key spent otherwise,
     * and a repeat whose hold ended; a holder's call where another holds the
     * task, where the caller holds it no longer, and for a receipt that is not
     * the youngest one, and every holder's call but {@code release} besides
     * without a conflict token or with a stale one, as {@code reject} and
     * {@code withdraw} are. An answer is refused as those two are, and
     * besides for an option or a text its question does not offer; a {@code
     * deliver} as a holder's call, and a {@code rework} and an {@code accept}
     * as {@code withdraw} is. A read writes nothing and carries no body, so it
     * is refused neither for a locked scope, nor for one the caller may only
     * read, nor for a body; {@code read_own_text} is refused besides where
     * another holds the task, and where the caller neither holds it nor
     * commissioned it; {@code read_trace} and {@code query} besides for a page
     * size, a cursor and a sort they do not take. {@code annotate} is refused
     * as a closing of an instance is for its token, and besides for a key
     * spent otherwise; {@code relate} and {@code unrelate} for their token;
     * {@code tag_attach} and {@code tag_detach} for nothing beyond their kind;
     * {@code appendix_attach} besides for a key spent otherwise; and {@code
     * read_appendices} besides for a draft, which has no appendix yet, and for
     * a page size and a cursor it does not take.
     */
    public Set<RefusalCode> refusals() {
        Set<RefusalCode> refusals = shared(effectClass);
        refusals.addAll(own());
        return Collections.unmodifiableSet(refusals);
    }

    /**
     * The reasons every call of an effect class may be refused for, as
     * {@link #refusals()} reads them off what the call is, for a call of the
     * core and for one a part added alike.
     */
    static Set<RefusalCode> shared(EffectClass effectClass) {
        Set<RefusalCode> refusals = EnumSet.of(
            RefusalCode.ADDRESS_MALFORMED, RefusalCode.ARGUMENT_UNKNOWN,
            RefusalCode.ARGUMENT_MISSING, RefusalCode.ARGUMENT_INVALID,
            RefusalCode.HEADER_INVALID, RefusalCode.ROLE_INSUFFICIENT, RefusalCode.NOT_FOUND,
            RefusalCode.VERB_NOT_CARRIED, RefusalCode.SCOPE_KIND_UNSUPPORTED,
            RefusalCode.UNEXPECTED_FAILURE);
        if (!reads(effectClass)) {
            refusals.addAll(EnumSet.of(RefusalCode.PAYLOAD_MALFORMED, RefusalCode.SCOPE_LOCKED,
                RefusalCode.SCOPE_READ_ONLY, RefusalCode.ADDRESS_TRUNCATED));
        }
        if (effectClass == EffectClass.ITEM_TRANSITION) {
            refusals.add(RefusalCode.TRANSITION_REFUSED);
        }
        return refusals;
    }

    /** The reasons a refusal of this call may name beyond those every call of its kind shares. */
    private Set<RefusalCode> own() {
        return switch (this) {
            case READ_DEFINITION, START, REFERENCE_ATTACH, REFERENCE_DETACH, READ, READ_TEXT,
                 READ_FREE_FIELDS, TAG_ATTACH, TAG_DETACH, DEFINE ->
                EnumSet.noneOf(RefusalCode.class);
            case ACTIVATE -> EnumSet.of(RefusalCode.TRANSITION_REFUSED);
            case READ_OWN_TEXT -> EnumSet.of(RefusalCode.CLAIM_HELD, RefusalCode.CLAIM_ABSENT);
            case READ_TRACE, QUERY -> EnumSet.of(RefusalCode.PAGE_SIZE_REJECTED,
                RefusalCode.CURSOR_MALFORMED, RefusalCode.CURSOR_FOREIGN,
                RefusalCode.SORT_UNDECLARED);
            case ANNOTATE -> EnumSet.of(RefusalCode.CONFLICT_TOKEN_MISSING,
                RefusalCode.CONFLICT_TOKEN_STALE, RefusalCode.IDEMPOTENCY_KEY_REUSED);
            case APPENDIX_ATTACH -> EnumSet.of(RefusalCode.IDEMPOTENCY_KEY_REUSED);
            case READ_APPENDICES -> EnumSet.of(RefusalCode.TRANSITION_REFUSED,
                RefusalCode.PAGE_SIZE_REJECTED, RefusalCode.CURSOR_MALFORMED,
                RefusalCode.CURSOR_FOREIGN);
            case RELATE, UNRELATE -> EnumSet.of(RefusalCode.CONFLICT_TOKEN_MISSING,
                RefusalCode.CONFLICT_TOKEN_STALE);
            case CONCLUDE, INSTANCE_WITHDRAW -> EnumSet.of(RefusalCode.CONFLICT_TOKEN_MISSING,
                RefusalCode.CONFLICT_TOKEN_STALE, RefusalCode.CHILDREN_UNFINISHED);
            case CREATE -> EnumSet.of(RefusalCode.TRANSITION_REFUSED,
                RefusalCode.IDEMPOTENCY_KEY_REUSED);
            case UPDATE, DELETE, SEND, REJECT, WITHDRAW, REWORK, ACCEPT -> EnumSet.of(
                RefusalCode.TRANSITION_REFUSED, RefusalCode.CONFLICT_TOKEN_MISSING,
                RefusalCode.CONFLICT_TOKEN_STALE);
            case ANSWER -> EnumSet.of(RefusalCode.CONFLICT_TOKEN_MISSING,
                RefusalCode.CONFLICT_TOKEN_STALE, RefusalCode.OPTION_UNOFFERED);
            case CLAIM -> EnumSet.of(RefusalCode.CLAIM_HELD, RefusalCode.CLAIM_ABSENT,
                RefusalCode.DEFERRAL_PENDING, RefusalCode.IDEMPOTENCY_KEY_REUSED);
            case RELEASE -> EnumSet.of(RefusalCode.CLAIM_HELD, RefusalCode.CLAIM_ABSENT,
                RefusalCode.RECEIPT_WRONG);
            case RENEW, DEFER, HOLD, RESUME, FAIL, ASK, DELIVER -> EnumSet.of(
                RefusalCode.CLAIM_HELD, RefusalCode.CLAIM_ABSENT, RefusalCode.RECEIPT_WRONG,
                RefusalCode.CONFLICT_TOKEN_MISSING, RefusalCode.CONFLICT_TOKEN_STALE);
        };
    }

    /** Whether this call reads and writes nothing: a GET on the REST surface. */
    public boolean reads() {
        return reads(effectClass);
    }

    /** Whether a call of this effect class reads and writes nothing: a GET on the REST surface. */
    private static boolean reads(EffectClass effectClass) {
        return effectClass == EffectClass.ITEM_READ || effectClass == EffectClass.ITEM_READ_CALL
            || effectClass == EffectClass.COLLECTION_READ
            || effectClass == EffectClass.COLLECTION_READ_CALL;
    }

    @Override
    public boolean readPermission() {
        return permission.reads();
    }

    /** The call of this name on one surface; empty when no call goes by it. */
    public static Optional<ProcessVerb> byName(Surface surface, String name) {
        return Arrays.stream(values()).filter(call -> call.on(surface).equals(name)).findFirst();
    }

    /** Every call name on one surface, in declaration order. */
    public static List<String> names(Surface surface) {
        return Arrays.stream(values()).map(v -> v.on(surface)).toList();
    }
}
