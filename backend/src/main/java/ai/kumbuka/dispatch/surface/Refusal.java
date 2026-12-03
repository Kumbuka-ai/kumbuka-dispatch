/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import ai.kumbuka.dispatch.surface.RefusalCode.Message;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Map;

/**
 * A refusal as a caller is told it: a code, a message that explains itself,
 * and the data the caller acts on — the call as it was made, the state, and
 * the way out (DEC-0042, TAR-0004 section 7).
 *
 * <p>A value and not an exception. A refusal the surface decides travels in a
 * {@link SurfaceException}; a refusal the kernel decides travels in the
 * domain's exception and is turned into one of these at the edge, where the
 * situation it names is read. The edge maps either to its envelope.
 *
 * <p>The message is one declared {@link Message} of {@link RefusalCode},
 * rendered by its method of {@link RefusalMessages}, so one refusal is worded
 * one way wherever it is raised and its text is in the bundle file alone.
 *
 * <h2>Only the platform's vocabulary (DEC-0043 R18, R19)</h2>
 *
 * No factory here takes a string from a request. A call is a {@link VerbName},
 * an argument an {@link ArgumentPath}, a form a {@link Form}; each is built
 * from the declaration and from nothing a caller sends. So no refusal can
 * carry the caller's input or the tenant's vocabulary in its message or its
 * data. A name the call does not declare is answered with the names it does
 * declare, under {@code data.accepts}; a wrong value of several is named by
 * its position, as {@code apparatus[2]}. A kernel refusal of an argument names
 * it by the path the kernel gives, and the kernel gives declared names only.
 *
 * @param code    the code a caller matches on
 * @param message the declared message, rendered
 * @param data    what the caller acts on; absent for {@link RefusalCode#NOT_FOUND},
 *                which must be byte-identical across its causes, and for the
 *                refusals decided before the route stands
 */
public record Refusal(RefusalCode code, String message, @Nullable Data data) {

    /**
     * The members a refusal may carry. Each means one thing on every service
     * (DEC-0042); a member with no value is absent on the wire, and each
     * component is absent exactly where its member is.
     *
     * @param attempted     the call as the caller's surface names it; absent where no
     *                      call is known
     * @param state         the task's state; absent on a refusal about no task
     * @param next          the calls open to the caller; absent where the refusal names none
     * @param waitingFor    what the task waits for; absent where a call is open
     * @param offenders     the declared paths the refusal concerns; absent where it
     *                      concerns no argument
     * @param accepts       what the call or the address accepts; absent elsewhere
     * @param children      the complete addresses of the tasks under a root; absent
     *                      on a refusal about no bracket
     * @param confirmation  the confirmation handed out now; absent where none is
     * @param conflictToken the task's current token, for a stale one; absent elsewhere
     * @param reference     the identifier of an unexpected failure; absent elsewhere
     * @param address       the complete address, for a stale token; absent elsewhere
     * @param current       the fields of the object as it stands, for a stale
     *                      conflict token, as the caller's own read answers them:
     *                      they travel so that the caller can merge (DEC-0041);
     *                      absent elsewhere
     * @param service       the service that holds the task, for a stale token;
     *                      absent elsewhere
     */
    public record Data(@Nullable String attempted, @Nullable String state,
                       @Nullable List<NextList.Step> next, @Nullable String waitingFor,
                       @Nullable List<String> offenders, @Nullable List<String> accepts,
                       @Nullable List<String> children, @Nullable String confirmation,
                       @Nullable String conflictToken, @Nullable String reference,
                       @Nullable String address, @Nullable Map<String, Object> current,
                       @Nullable String service) {

        static Data attempted(@Nullable VerbName call) {
            return new Data(call == null ? null : call.toString(), null, null, null, null, null,
                null, null, null, null, null, null, null);
        }

        Data offenders(List<?> paths) {
            return new Data(attempted, state, next, waitingFor, wire(paths), accepts, children,
                confirmation, conflictToken, reference, address, current, service);
        }

        Data accepts(List<?> names) {
            return new Data(attempted, state, next, waitingFor, offenders, wire(names), children,
                confirmation, conflictToken, reference, address, current, service);
        }

        /** The state and the calls open, without what the task waits for. */
        Data held(Situation at) {
            return new Data(attempted, at.state(), at.next(), null, offenders, accepts,
                children, confirmation, conflictToken, reference, address, current, service);
        }

        Data situation(Situation at) {
            return new Data(attempted, at.state(), at.next(), at.waitingFor(), offenders,
                accepts, children, confirmation, conflictToken, reference, address, current,
                service);
        }

        Data next(List<NextList.Step> steps) {
            return new Data(attempted, state, steps, waitingFor, offenders, accepts, children,
                confirmation, conflictToken, reference, address, current, service);
        }

        Data children(List<String> unfinished, @Nullable String handedOut) {
            return new Data(attempted, state, next, waitingFor, offenders, accepts,
                List.copyOf(unfinished), handedOut, conflictToken, reference, address, current,
                service);
        }

        Data current(String at, Map<String, Object> fields, String token, String serviceName) {
            return new Data(attempted, state, next, waitingFor, offenders, accepts, children,
                confirmation, token, reference, at,
                java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(fields)),
                serviceName);
        }

        Data reference(String id) {
            return new Data(attempted, state, next, waitingFor, offenders, accepts, children,
                confirmation, conflictToken, id, address, current, service);
        }

        /** Names as the wire carries them: their text, which only the declaration can make. */
        private static List<String> wire(List<?> names) {
            return names.stream().map(Object::toString).toList();
        }
    }

    /**
     * Where a refused call stood: the task's state as a caller reads it, the
     * calls open to the caller with one sentence each, and what the task waits
     * for where none is.
     *
     * @param waitingFor what the task waits for; absent where a call is open to the caller
     */
    public record Situation(String state, List<NextList.Step> next, @Nullable String waitingFor) {

        public Situation {
            next = next == null ? List.of() : List.copyOf(next);
        }
    }

    /** Whom a call belongs to, as a refusal of the caller's part names it. */
    public enum Part {
        COMMISSIONER, EXECUTOR, HOLDER, AUTHOR, COMMISSIONER_OTHER_THAN_THE_DELIVERER, CAPACITY;

        private Message message() {
            return switch (this) {
                case COMMISSIONER -> Message.ROLE_COMMISSIONER;
                case EXECUTOR -> Message.ROLE_EXECUTOR;
                case HOLDER -> Message.ROLE_HOLDER;
                case AUTHOR -> Message.ROLE_AUTHOR;
                case COMMISSIONER_OTHER_THAN_THE_DELIVERER -> Message.ROLE_OTHER_THAN_THE_DELIVERER;
                case CAPACITY -> Message.ROLE_CAPACITY;
            };
        }

        private String text(VerbName call) {
            RefusalMessages refusals = Texts.refusals();
            return switch (this) {
                case COMMISSIONER -> refusals.roleCommissioner(call);
                case EXECUTOR -> refusals.roleExecutor(call);
                case HOLDER -> refusals.roleHolder(call);
                case AUTHOR -> refusals.roleAuthor(call);
                case COMMISSIONER_OTHER_THAN_THE_DELIVERER ->
                    refusals.roleOtherThanTheDeliverer(call);
                case CAPACITY -> refusals.roleCapacity(call);
            };
        }
    }

    /**
     * Why a holder's call finds the caller without the task: another holds it
     * ({@code CLAIM_HELD}), or the caller holds no claim on it, because nobody
     * does or the caller's own lease ended ({@code CLAIM_ABSENT}). The two
     * causes of an absent claim share the code and keep their messages.
     */
    public enum Unheld {
        OTHER(Message.HOLDER_OTHER, Message.TEXT_HOLDER_OTHER),
        NOBODY(Message.HOLDER_NOBODY, Message.TEXT_HOLDER_NOBODY),
        LAPSED(Message.HOLDER_LAPSED, Message.TEXT_HOLDER_LAPSED);

        private final Message call;
        private final Message text;

        Unheld(Message call, Message text) {
            this.call = call;
            this.text = text;
        }

        private String text(VerbName refused, boolean reading) {
            RefusalMessages refusals = Texts.refusals();
            return switch (this) {
                case OTHER -> reading ? refusals.textHolderOther(refused)
                    : refusals.holderOther(refused);
                case NOBODY -> reading ? refusals.textHolderNobody(refused)
                    : refusals.holderNobody(refused);
                case LAPSED -> reading ? refusals.textHolderLapsed(refused)
                    : refusals.holderLapsed(refused);
            };
        }
    }

    /** A call that, made where it does not apply, says where it does: one per form of route. */
    public enum Route {
        CREATE, QUERY, ON_A_BRACKET_KIND, READ, READ_CALL, UPDATE, DELETE, ON_A_TASK;

        private String text(VerbName call) {
            RefusalMessages refusals = Texts.refusals();
            return switch (this) {
                case CREATE -> refusals.routeCreate(call);
                case QUERY -> refusals.routeQuery(call);
                case ON_A_BRACKET_KIND -> refusals.routeOnABracketKind(call);
                case READ -> refusals.routeRead(call);
                case READ_CALL -> refusals.routeReadCall(call);
                case UPDATE -> refusals.routeUpdate(call);
                case DELETE -> refusals.routeDelete(call);
                case ON_A_TASK -> refusals.routeOnATask(call);
            };
        }
    }

    /** The two arguments of a combination a call needs one of. */
    public enum Missing {
        OPTIONS, ANSWER, CHANGE;

        private String text(VerbName call) {
            RefusalMessages refusals = Texts.refusals();
            return switch (this) {
                case OPTIONS -> refusals.argumentMissingOptions(call);
                case ANSWER -> refusals.argumentMissingAnswer(call);
                case CHANGE -> refusals.argumentMissingChange(call);
            };
        }

        private Message message() {
            return switch (this) {
                case OPTIONS -> Message.ARGUMENT_MISSING_OPTIONS;
                case ANSWER -> Message.ARGUMENT_MISSING_ANSWER;
                case CHANGE -> Message.ARGUMENT_MISSING_CHANGE;
            };
        }
    }

    private static Refusal of(Message message, String text, @Nullable Data data) {
        return new Refusal(message.code(), text, data);
    }

    // ======================================================================
    // The one that says nothing
    // ======================================================================

    /**
     * The deliberately indistinguishable refusal: nothing there, a scope the
     * caller may not see, and an address that cannot be routed answer alike.
     * Takes no arguments, which is the enforcement.
     */
    public static Refusal notFound() {
        return of(Message.NOT_FOUND, Texts.refusals().notFound(), null);
    }

    // ======================================================================
    // The ones about a task the caller may see: they carry its situation
    // ======================================================================

    /** The state, or the condition on the hold, does not permit the call. */
    public static Refusal ofState(VerbName call, Situation at, boolean closed) {
        RefusalMessages refusals = Texts.refusals();
        Data data = Data.attempted(call).situation(at);
        if (closed) {
            return of(Message.STATE_CLOSED, refusals.stateClosed(call), data);
        }
        if (at.next().isEmpty()) {
            return of(Message.STATE_NOTHING_OPEN, refusals.stateNothingOpen(call), data);
        }
        return of(Message.STATE_DOES_NOT_ALLOW, refusals.stateDoesNotAllow(call,
            at.next().stream().map(NextList.Step::name).toList()), data);
    }

    /**
     * A recall the state admits and the task refuses: the first take-up froze
     * its content, or tasks stand under the root. Carries the situation, so
     * the state and the calls open are named beside the reason.
     */
    public static Refusal recallRefused(VerbName call, Situation at, boolean frozen,
                                        VerbName withdraw, VerbName annotate) {
        RefusalMessages refusals = Texts.refusals();
        Data data = Data.attempted(call).situation(at);
        return frozen
            ? of(Message.CONTENT_FROZEN, refusals.contentFrozen(call, withdraw, annotate), data)
            : of(Message.BRACKET_OCCUPIED, refusals.bracketOccupied(call, withdraw), data);
    }

    /**
     * An addendum to a task whose work does not run: open, it is the
     * commission's to change by recall; delivered, the answer goes back by
     * rework.
     *
     * @param way the call that changes the commission or the answer instead:
     *            recall on an open task, rework on a delivered one
     */
    public static Refusal addendumOutsideTheWork(VerbName call, Situation at, boolean open,
                                                 VerbName way, VerbName withdraw) {
        RefusalMessages refusals = Texts.refusals();
        Data data = Data.attempted(call).situation(at);
        return open
            ? of(Message.ADDENDUM_BEFORE_TAKE_UP,
                refusals.addendumBeforeTakeUp(call, way, withdraw), data)
            : of(Message.ADDENDUM_AFTER_DELIVERY, refusals.addendumAfterDelivery(call, way), data);
    }

    /**
     * The call belongs to another part. Carries the calls open to the caller
     * and no state: the refusal is about who calls, not where the task stands.
     */
    public static Refusal ofRole(VerbName call, Situation at, Part part) {
        return of(part.message(), part.text(call), Data.attempted(call).next(at.next()));
    }

    /** The call belongs to another part, and no task is there to name a state of. */
    public static Refusal ofRole(VerbName call, Part part) {
        return of(part.message(), part.text(call), Data.attempted(call));
    }

    /**
     * The caller sees the scope and does not hold the one permission the call
     * declares (ADR-0053/C10). Carries the call alone: the call names no
     * object whose calls could be listed.
     */
    public static Refusal ofPermission(VerbName call) {
        return of(Message.ROLE_PERMISSION, Texts.refusals().rolePermission(call),
            Data.attempted(call));
    }

    /**
     * The call is the holder's and the caller does not hold the task.
     *
     * @param reading whether the call reads the text, which an executor may
     *                only of a task it holds
     */
    public static Refusal notTheHolder(VerbName call, Situation at, Unheld why, boolean reading) {
        return of(reading ? why.text : why.call, why.text(call, reading),
            Data.attempted(call).held(at));
    }

    /** A receipt arrived and is not the one the task holds. */
    public static Refusal receiptWrong(VerbName call, Situation at) {
        return of(Message.RECEIPT_WRONG, Texts.refusals().receiptWrong(call),
            Data.attempted(call).situation(at));
    }

    /**
     * The call would close a bracket root with unfinished children. Carries
     * the call, the children and the confirmation, and nothing of the root's
     * situation: the children are what the caller acts on.
     *
     * @param children     the complete address of each unfinished child
     * @param confirmation the confirmation handed out now, which the call is
     *                     repeated with to close them all; never one sent
     * @param stale        whether the call carried a confirmation that no
     *                     longer holds
     */
    public static Refusal childrenUnfinished(VerbName call, List<String> children,
                                             @Nullable String confirmation, boolean stale) {
        Data data = Data.attempted(call).children(children, confirmation);
        return stale
            ? of(Message.CHILDREN_CONFIRMATION_STALE,
                Texts.refusals().childrenConfirmationStale(call), data)
            : of(Message.CHILDREN_UNFINISHED, Texts.refusals().childrenUnfinished(call), data);
    }

    /**
     * A child named a bracket root that is still a draft. Carries the call and
     * nothing of the root: the root is the caller's own draft, and sending it
     * is what opens the bracket (TAR-0004 section 2).
     */
    public static Refusal rootUnsent(VerbName call) {
        return of(Message.ROOT_UNSENT, Texts.refusals().rootUnsent(call), Data.attempted(call));
    }

    /** A child named a bracket root that is closed. Carries the call alone. */
    public static Refusal rootClosed(VerbName call) {
        return of(Message.ROOT_CLOSED, Texts.refusals().rootClosed(call), Data.attempted(call));
    }

    /**
     * A draft bracket root was to be deleted while tasks stand under it.
     *
     * @param children the complete address of each task under the root
     */
    public static Refusal childrenPresent(VerbName call, List<String> children) {
        return of(Message.CHILDREN_PRESENT, Texts.refusals().childrenPresent(call),
            Data.attempted(call).children(children, null));
    }

    /**
     * The answer names an option the question does not offer, or free text it
     * does not admit. The options are the question's text, so they are pointed
     * at by the read and not listed.
     *
     * @param field    the declared path of the field that carries the answer
     * @param freeText whether the answer came as free text
     */
    public static Refusal optionUnoffered(VerbName call, ArgumentPath field, boolean freeText) {
        Data data = Data.attempted(call).offenders(List.of(field));
        return freeText
            ? of(Message.FREE_TEXT_UNOFFERED, Texts.refusals().freeTextUnoffered(call), data)
            : of(Message.OPTION_UNOFFERED, Texts.refusals().optionUnoffered(call), data);
    }

    /**
     * A claim on a task deferred until an instant that has not come. The
     * instant stays out of the refusal; it is the task's, and a read shows it.
     */
    public static Refusal deferralPending(VerbName call, Situation at) {
        return of(Message.DEFERRAL_PENDING, Texts.refusals().deferralPending(call),
            Data.attempted(call).situation(at));
    }

    /**
     * The token presented is not the one the object holds. The object travels
     * as it stands, under its address, its fields as the caller's read answers
     * them, its current token and the service that holds it (DEC-0041), so the
     * caller can merge and repeat.
     */
    public static Refusal conflictTokenStale(VerbName call, Situation at, String address,
                                             Map<String, Object> fields, String conflictToken,
                                             String service) {
        return of(Message.CONFLICT_TOKEN_STALE, Texts.refusals().conflictTokenStale(call),
            Data.attempted(call).situation(at)
                .current(address, fields, conflictToken, service));
    }

    /** A call fenced by the conflict token arrived without one. */
    public static Refusal conflictTokenMissing(VerbName call) {
        return of(Message.CONFLICT_TOKEN_MISSING, Texts.refusals().conflictTokenMissing(call),
            Data.attempted(call));
    }

    // ======================================================================
    // The ones about an instance the caller may see
    // ======================================================================

    /**
     * An act on an instance that is closed: {@code TRANSITION_REFUSED} with
     * its state and the calls open on it, which are none, since a closed
     * instance is finished.
     */
    public static Refusal instanceClosed(VerbName call, Situation at) {
        return of(Message.INSTANCE_CLOSED, Texts.refusals().instanceClosed(call),
            Data.attempted(call).situation(at));
    }

    /**
     * A closing of an instance with unfinished tasks. Carries the call, the
     * tasks and the confirmation handed out now, which the call is repeated
     * with to withdraw them and close the instance (TAR-0004 2.3).
     *
     * @param tasks        the complete address of each unfinished task
     * @param confirmation the confirmation handed out now; never one sent
     * @param stale        whether the call carried a confirmation that does not
     *                     hold for this set of tasks and this call
     */
    public static Refusal tasksUnfinished(VerbName call, List<String> tasks, String confirmation,
                                          boolean stale) {
        Data data = Data.attempted(call).children(tasks, confirmation);
        return stale
            ? of(Message.TASKS_CONFIRMATION_STALE, Texts.refusals().tasksConfirmationStale(call),
                data)
            : of(Message.TASKS_UNFINISHED, Texts.refusals().tasksUnfinished(call), data);
    }

    /**
     * The token presented is not the one the instance holds. The instance
     * travels as it stands, under its address, with its fields, its current
     * token and the service that holds it (DEC-0041).
     */
    public static Refusal instanceTokenStale(VerbName call, Situation at, String address,
                                             Map<String, Object> fields, String conflictToken,
                                             String service) {
        return of(Message.INSTANCE_TOKEN_STALE, Texts.refusals().instanceTokenStale(call),
            Data.attempted(call).situation(at).current(address, fields, conflictToken, service));
    }

    /**
     * A refusal of the start contract or of the return of a closing, by the
     * rule it broke: the field or the part by its path in {@code
     * data.offenders}, or for a field the contract does not name the fields it
     * names in {@code data.accepts}. Never the value, and never the name of a
     * field the caller sent outside the contract (DEC-0056/C21).
     *
     * @param paths the paths the kernel gives, the declared names of the
     *              version's fields and the call's parts
     */
    public static Refusal ofContract(VerbName call, Message rule, List<String> paths) {
        RefusalMessages refusals = Texts.refusals();
        Data data = Data.attempted(call);
        return switch (rule) {
            case CONTRACT_FIELD_MISSING -> of(rule, refusals.contractFieldMissing(call),
                data.offenders(paths));
            case CONTRACT_FIELD_UNDECLARED -> of(rule, refusals.contractFieldUndeclared(call),
                data.accepts(paths));
            case CONTRACT_FIELD_MISTYPED -> of(rule, refusals.contractFieldMistyped(call),
                data.offenders(paths));
            case CONTRACT_VALUE_UNENUMERATED -> of(rule,
                refusals.contractValueUnenumerated(call), data.offenders(paths));
            case RETURN_PART_MISSING -> of(rule, refusals.returnPartMissing(call),
                data.offenders(paths));
            case RETURN_OUTCOME_UNDECLARED -> of(rule, refusals.returnOutcomeUndeclared(call),
                data.offenders(paths));
            case RETURN_BASIS_UNLABELLED -> of(rule, refusals.returnBasisUnlabelled(call),
                data.offenders(paths));
            case DELIVERY_PART_MISSING -> of(rule, refusals.deliveryPartMissing(call),
                data.offenders(paths));
            case DELIVERY_OUTCOME_UNDECLARED -> of(rule, refusals.deliveryOutcomeUndeclared(call),
                data.offenders(paths));
            case RESULT_FIELD_MISSING -> of(rule, refusals.resultFieldMissing(call),
                data.offenders(paths));
            case RESULT_FIELD_UNDECLARED -> of(rule, refusals.resultFieldUndeclared(call),
                data.accepts(paths));
            case REFERENCE_ABSENT -> of(rule, refusals.referenceAbsent(call),
                data.offenders(paths));
            default -> throw new IllegalArgumentException(rule + " is no rule of a contract");
        };
    }

    // ======================================================================
    // The ones about a draft the caller may see
    // ======================================================================

    /**
     * A draft that names no activity was to be sent: {@code
     * TRANSITION_REFUSED} with its state and the calls open on it, the way out
     * being the update that names one.
     */
    public static Refusal draftIncomplete(VerbName call, Situation at, VerbName update) {
        return of(Message.DRAFT_INCOMPLETE, Texts.refusals().draftIncomplete(call, update),
            Data.attempted(call).situation(at));
    }

    /**
     * A refusal of what a draft is to hold, decided against the version of its
     * instance or the instance's tasks, by the rule it broke: the field by its
     * path in {@code data.offenders}, never the value.
     *
     * @param paths the paths the kernel gives, the declared names of the call's fields
     */
    public static Refusal ofDraft(VerbName call, Message rule, List<String> paths) {
        RefusalMessages refusals = Texts.refusals();
        Data data = Data.attempted(call).offenders(paths);
        return switch (rule) {
            case ACTIVITY_MISSING -> of(rule, refusals.activityMissing(call), data);
            case ACTIVITY_UNDECLARED -> of(rule, refusals.activityUndeclared(call), data);
            case CONCERNS_UNRELATED -> of(rule, refusals.concernsUnrelated(call), data);
            default -> throw new IllegalArgumentException(rule + " is no rule of a draft");
        };
    }

    // ======================================================================
    // The ones decided before a task is resolved: no state travels, because
    // naming one would tell a task the caller may see from one it may not
    // ======================================================================

    /** A duration that is not a positive ISO-8601 duration. */
    public static Refusal claimDurationInvalid(VerbName call, ArgumentPath duration) {
        return of(Message.CLAIM_DURATION_INVALID, Texts.refusals().claimDurationInvalid(call),
            Data.attempted(call).offenders(List.of(duration)));
    }

    /** A page size a listing cannot take: out of its bounds, or no whole number. */
    public static Refusal pageSizeRejected(VerbName call, List<?> pageSize) {
        return of(Message.PAGE_SIZE_REJECTED,
            Texts.refusals().pageSizeRejected(call, Bound.PAGE_SIZE_MAX),
            Data.attempted(call).offenders(pageSize));
    }

    /** A cursor this service did not hand out. */
    public static Refusal cursorMalformed(VerbName call, VerbName query, List<?> after) {
        return of(Message.CURSOR_MALFORMED, Texts.refusals().cursorMalformed(query),
            Data.attempted(call).offenders(after));
    }

    /**
     * A cursor of another listing.
     *
     * @param differs the arguments whose values differ from the listing that
     *                handed the cursor out
     */
    public static Refusal cursorForeign(VerbName call, List<ArgumentName> differs,
                                        ArgumentPath after) {
        return of(Message.CURSOR_FOREIGN, Texts.refusals().cursorForeign(call, differs),
            Data.attempted(call).offenders(List.of(after)));
    }

    /** A sort a listing does not declare. */
    public static Refusal sortUndeclared(VerbName call, List<?> sort) {
        return of(Message.SORT_UNDECLARED, Texts.refusals().sortUndeclared(call),
            Data.attempted(call).offenders(sort));
    }

    /**
     * A sort {@code query} does not take: none of its keys, or a control
     * field that no version of the selector declares with one sortable type.
     */
    public static Refusal sortUndeclaredOfAListing(VerbName call, List<?> sort) {
        return of(Message.SORT_UNDECLARED_OF_A_LISTING,
            Texts.refusals().sortUndeclaredOfAListing(call), Data.attempted(call).offenders(sort));
    }

    /**
     * A name under {@code fields} of a listing that no version of the
     * selector declares as a control field. The name sent is in neither the
     * message nor {@code data}; {@code data.accepts} lists the fields the
     * versions declare, by their paths, as the kernel gives them (C7.8).
     */
    public static Refusal filterFieldUndeclared(VerbName call, List<String> accepts) {
        return of(Message.FILTER_FIELD_UNDECLARED, Texts.refusals().filterFieldUndeclared(call),
            Data.attempted(call).accepts(accepts));
    }

    /**
     * Names at one level of a call that the declaration does not have. The
     * refusal carries none of them (DEC-0043 R19): it lists what the level
     * accepts, under {@code data.accepts}.
     *
     * @param underFields whether the names arrived under {@code fields}
     * @param accepts     what the level declares, each with its path
     */
    public static Refusal argumentUnknown(VerbName call, boolean underFields,
                                          List<ArgumentPath> accepts) {
        Data data = Data.attempted(call).accepts(accepts);
        return underFields
            ? of(Message.ARGUMENT_UNKNOWN_UNDER_FIELDS,
                Texts.refusals().argumentUnknownUnderFields(call, accepts), data)
            : of(Message.ARGUMENT_UNKNOWN, Texts.refusals().argumentUnknown(call, accepts), data);
    }

    /**
     * A verb this service does not carry at this address. The name that
     * arrived is in neither the message nor {@code data}, and so there is no
     * {@code attempted}: it lists the verbs this address carries, under {@code
     * data.accepts} (C3.3).
     */
    public static Refusal callUnknown(List<VerbName> accepts) {
        return of(Message.CALL_UNKNOWN, Texts.refusals().callUnknown(accepts),
            Data.attempted(null).accepts(accepts));
    }

    /**
     * A verb this service carries, sent to an address it does not apply at.
     * The message names the route it applies at; {@code data.accepts} lists
     * the verbs this address carries (C3.3).
     */
    public static Refusal callNotAtThisAddress(VerbName call, Route route,
                                               List<VerbName> accepts) {
        return new Refusal(RefusalCode.VERB_NOT_CARRIED, route.text(call),
            Data.attempted(call).accepts(accepts));
    }

    /** A required argument did not arrive. */
    public static Refusal argumentMissing(VerbName call, ArgumentPath path) {
        return of(Message.ARGUMENT_MISSING, Texts.refusals().argumentMissing(call, path),
            Data.attempted(call).offenders(List.of(path)));
    }

    /**
     * An answer leaves a question its bundle marks required without an entry.
     * The question is named by its place in the bundle, as the path its ask
     * sent it under, counted from zero (DEC-0043 R19), never by its
     * identifier; {@code data.offenders} carries the answers alone.
     *
     * @param answers  the path of the answers
     * @param question the path of the question in the ask that asked it
     */
    public static Refusal requiredUnanswered(VerbName call, ArgumentPath answers,
                                             ArgumentPath question) {
        return of(Message.ARGUMENT_MISSING_REQUIRED,
            Texts.refusals().argumentMissingRequired(call, answers, question),
            Data.attempted(call).offenders(List.of(answers)));
    }

    /**
     * A delivery leaves a criterion of the commission without an entry where
     * the activity requires a report on every one. The criterion is named by
     * its place in the commission, as the path its draft sent it under,
     * counted from zero (DEC-0043 R19), never by its identifier; {@code
     * data.offenders} carries the criteria alone.
     *
     * @param criteria  the path of the reports on the criteria
     * @param criterion the path of the criterion in the commission
     */
    public static Refusal criterionUnreported(VerbName call, ArgumentPath criteria,
                                              ArgumentPath criterion) {
        return of(Message.CRITERION_UNREPORTED,
            Texts.refusals().criterionUnreported(call, criteria, criterion),
            Data.attempted(call).offenders(List.of(criteria)));
    }

    /** One of two arguments, or a change, did not arrive. */
    public static Refusal argumentMissing(VerbName call, Missing which,
                                          List<ArgumentPath> offenders) {
        return of(which.message(), which.text(call), Data.attempted(call).offenders(offenders));
    }

    /**
     * An argument arrived with a value it cannot take.
     *
     * @param path the argument, with its path and its position where the
     *             value is one of several; also the one entry of {@code
     *             data.offenders}
     * @param form the form the argument takes
     */
    public static Refusal argumentInvalid(VerbName call, ArgumentPath path, Form form) {
        return of(form.message(), invalid(call, path, form),
            Data.attempted(call).offenders(List.of(path)));
    }

    /**
     * A kernel refusal of a value. The message names the declared argument;
     * {@code data.offenders} carries the paths the kernel gives, as it gives
     * them, and the kernel gives declared names only (DEC-0042).
     */
    public static Refusal argumentInvalid(VerbName call, ArgumentPath path, Form form,
                                          List<String> offenders) {
        return of(form.message(), invalid(call, path, form),
            Data.attempted(call).offenders(offenders));
    }

    /** A part of a request outside any call arrived in a form it cannot take. */
    public static Refusal requestInvalid(ArgumentPath path) {
        return of(Message.INVALID_IN_REQUEST, Texts.refusals().invalidInRequest(path),
            Data.attempted(null).offenders(List.of(path)));
    }

    /**
     * An argument arrived with a value it cannot take, where the refusal can
     * name no argument: {@code offenders} is then empty rather than a guess.
     */
    public static Refusal valueInvalid(VerbName call) {
        return of(Message.VALUE_INVALID, Texts.refusals().valueInvalid(call),
            Data.attempted(call).offenders(List.of()));
    }

    /**
     * A kernel refusal of a value whose argument the kernel's path does not
     * name: {@code data.offenders} carries the paths as the kernel gives them.
     */
    public static Refusal valueInvalid(VerbName call, List<String> offenders) {
        return of(Message.VALUE_INVALID, Texts.refusals().valueInvalid(call),
            Data.attempted(call).offenders(offenders));
    }

    /**
     * A value arrived twice in one request, under a name the call does not
     * declare: {@code offenders} is empty, since the name is the caller's.
     */
    public static Refusal valueGivenTwice(VerbName call) {
        return of(Message.VALUE_GIVEN_TWICE, Texts.refusals().valueGivenTwice(call),
            Data.attempted(call).offenders(List.of()));
    }

    /** The bracket kind is not declared in this scope. */
    public static Refusal selectorUndeclared(VerbName call) {
        return of(Message.SELECTOR_UNKNOWN, Texts.refusals().selectorUnknown(),
            Data.attempted(call));
    }

    /** The bracket kind was declared in this scope and is withdrawn. */
    public static Refusal selectorWithdrawn(VerbName call) {
        return of(Message.SELECTOR_WITHDRAWN, Texts.refusals().selectorWithdrawn(),
            Data.attempted(call));
    }

    /** The scope is of a kind this service does not carry tasks in. */
    public static Refusal scopeKindUnsupported(VerbName call) {
        return of(Message.SCOPE_KIND_UNSUPPORTED, Texts.refusals().scopeKindUnsupported(),
            Data.attempted(call));
    }

    /**
     * The caller may read this scope and not write to it. Carries the call and
     * nothing beyond it (C8.7).
     */
    public static Refusal scopeReadOnly(VerbName call) {
        return of(Message.SCOPE_READ_ONLY, Texts.refusals().scopeReadOnly(call),
            Data.attempted(call));
    }

    /**
     * A body that does not parse, or is no JSON object. It has one possible
     * offender, so it names none (C8.7): the call and nothing beyond it.
     */
    public static Refusal payloadMalformed(VerbName call) {
        return of(Message.INVALID_BODY, Texts.refusals().invalidBody(call), Data.attempted(call));
    }

    /**
     * A method no route takes, answered where the framework found the route
     * and not the method (C3.3, C8.3). No call is known, so it names none; it
     * lists the calls the address carries, where the address is one, under
     * {@code data.accepts}, and the route's methods travel in {@code Allow}.
     */
    public static Refusal methodNotCarried(List<VerbName> accepts) {
        return of(Message.METHOD_NOT_CARRIED, Texts.refusals().methodNotCarried(),
            Data.attempted(null).accepts(accepts));
    }

    /**
     * {@code Kumbuka-Surface} arrived with a value it cannot take, or twice.
     * Decided before the call is known, so it names none, and carries no data.
     */
    public static Refusal headerInvalid() {
        return of(Message.HEADER_INVALID, Texts.refusals().headerInvalid(), null);
    }

    /**
     * A path names a reserved scope: one of the names of the REST surface's
     * literal paths. Decided before the route is known, so it names no call,
     * and carries no data.
     */
    public static Refusal scopeReserved() {
        return of(Message.SCOPE_RESERVED, Texts.refusals().scopeReserved(), null);
    }

    /** The scope is locked and refuses every write. */
    public static Refusal scopeLocked(VerbName call) {
        return of(Message.SCOPE_LOCKED, Texts.refusals().scopeLocked(), Data.attempted(call));
    }

    /** The same key, a different call or different arguments. */
    public static Refusal idempotencyKeyReused(VerbName call) {
        return of(Message.IDEMPOTENCY_KEY_REUSED, Texts.refusals().idempotencyKeyReused(),
            Data.attempted(call));
    }

    /**
     * Ours, not the caller's. Says that nothing was changed, and carries the
     * reference {@link UnexpectedFailures} logged it under; call that, not this.
     *
     * @param call the call, or null for a request that reached no call
     */
    public static Refusal unexpected(@Nullable VerbName call, String reference) {
        Data data = Data.attempted(call).reference(reference);
        return call == null
            ? of(Message.UNEXPECTED_FAILURE_OF_REQUEST,
                Texts.refusals().unexpectedFailureOfRequest(), data)
            : of(Message.UNEXPECTED_FAILURE, Texts.refusals().unexpectedFailure(call), data);
    }

    // ======================================================================

    /** The message that states one form, for the argument at {@code path}. */
    private static String invalid(VerbName call, ArgumentPath at, Form form) {
        RefusalMessages refusals = Texts.refusals();
        return switch (form) {
            case FIELDS_OBJECT -> refusals.invalidFieldsObject(call, at);
            case STRING -> refusals.invalidString(call, at);
            case ONE_OF -> refusals.invalidOneOf(call, at);
            case LIST_OF_STRINGS -> refusals.invalidListOfStrings(call, at);
            case OBJECT -> refusals.invalidObject(call, at);
            case BOOLEAN -> refusals.invalidBoolean(call, at);
            case WHOLE_NUMBER -> refusals.invalidWholeNumber(call, at);
            case WHOLE_NUMBER_FROM_ONE -> refusals.invalidWholeNumberFromOne(call, at);
            case PARENT_ELSEWHERE -> refusals.invalidParentElsewhere(call, at);
            case PARENT_NOT_A_ROOT -> refusals.invalidParentNotARoot(call, at);
            case APPARATUS_PATTERN -> refusals.invalidApparatusPattern(call, at);
            case STATE_FILTER -> refusals.invalidStateFilter(call, at);
            case BRACKET_FILTER -> refusals.invalidBracketFilter(call, at);
            case ADDRESS_FILTER -> refusals.invalidAddressFilter(call, at);
            case ADDRESS_FILTER_ELSEWHERE -> refusals.invalidAddressFilterElsewhere(call, at);
            case VALUE_FILTER -> refusals.invalidValueFilter(call, at);
            case LEASE_END -> refusals.invalidLeaseEnd(call, at);
            case INSTANT -> refusals.invalidInstant(call, at);
            case INSTANT_RANGE -> refusals.invalidInstantRange(call, at);
            case ANSWER_ONE_OF_TWO -> refusals.invalidAnswerOneOfTwo(call, at);
            case ADDRESS -> refusals.invalidAddress(call, at);
            case SCOPE -> refusals.invalidScope(call, at);
            case SELECTOR -> refusals.invalidSelector(call, at);
            case METADATA -> refusals.invalidMetadata(call, at);
            case CURATION_TARGET -> refusals.invalidCurationTarget(call, at);
            case ADDENDUM_TARGET -> refusals.invalidAddendumTarget(call, at);
            case ADDENDA_EXHAUSTED -> refusals.invalidAddendaExhausted(call, at);
            case ONCE -> refusals.invalidOnce(call, at);
            case IDEMPOTENCY_KEY -> refusals.invalidIdempotencyKey(call, at);
            case TAG_UNKNOWN -> refusals.invalidTagUnknown(call, at);
            case TAG_WITHDRAWN -> refusals.invalidTagWithdrawn(call, at);
            case TAG_FILTER -> refusals.invalidTagFilter(call, at);
            case INSTANCE_ADDRESS -> refusals.invalidInstanceAddress(call, at);
            case APPARATUS -> refusals.invalidApparatus(call, at);
            case CLEAR -> refusals.invalidClear(call, at);
            case CLEAR_AND_VALUE -> refusals.invalidClearAndValue(call, at);
            case ONLY_WITHOUT_PARENT -> refusals.invalidOnlyWithoutParent(call, at);
            case QUESTIONS -> refusals.invalidQuestions(call, at, Bound.QUESTIONS_MIN,
                Bound.QUESTIONS_MAX);
            case OPTIONS -> refusals.invalidOptions(call, at, Bound.OPTIONS_MIN, Bound.OPTIONS_MAX);
            case IDENTIFIER -> refusals.invalidIdentifier(call, at, Bound.IDENTIFIER_MAX);
            case QUESTION_TEXT -> refusals.invalidQuestionText(call, at, Bound.QUESTION_TEXT_MAX);
            case OPTION_LABEL -> refusals.invalidOptionLabel(call, at, Bound.OPTION_LABEL_MAX);
            case SELECTION_NONE -> refusals.invalidSelectionNone(call, at);
            case REPEATED -> refusals.invalidRepeated(call, at);
            case ANSWERS -> refusals.invalidAnswers(call, at, Bound.ANSWERS_MAX);
            case ANSWER_TEXT -> refusals.invalidAnswerText(call, at);
            case ANSWERS_DECLINED -> refusals.invalidAnswersDeclined(call, at);
            case QUESTION_UNASKED -> refusals.invalidQuestionUnasked(call, at);
            case ANSWER_REPEATED -> refusals.invalidAnswerRepeated(call, at);
            case ANSWER_OPTIONS -> refusals.invalidAnswerOptions(call, at);
            case CRITERIA -> refusals.invalidCriteria(call, at);
            case CRITERION_UNKNOWN -> refusals.invalidCriterionUnknown(call, at);
            case CRITERION_REPEATED -> refusals.invalidCriterionRepeated(call, at);
            case TEXT_EMPTY -> refusals.invalidTextEmpty(call, at);
            case OBJECT_ADDRESS -> refusals.invalidObjectAddress(call, at);
            case ADDRESS_OF_A_TASK -> refusals.invalidAddressOfATask(call, at);
            case ADDRESS_OF_AN_INSTANCE -> refusals.invalidAddressOfAnInstance(call, at);
            case PART_OF_AN_INSTANCE -> refusals.invalidPartOfAnInstance(call, at);
            case OBJECT_FILTER -> refusals.invalidObjectFilter(call, at);
            case REFERENCE_PAIR -> refusals.invalidReferencePair(call, at);
            case FIELD_VALUE -> refusals.invalidFieldValue(call, at);
            case PART_MEMBER -> refusals.invalidPartMember(call, at);
        };
    }
}
