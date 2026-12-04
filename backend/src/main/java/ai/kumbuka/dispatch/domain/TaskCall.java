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
import java.util.stream.Stream;

/**
 * The calls on a task this service carries so far, each with the one
 * permission it needs (REA-0010, catalogues "Calls that are not transitions"
 * and "Transitions of a task").
 *
 * <p>Which of them are open to a caller is decided here, from the task's
 * state as a reader is told it, its hold reason, whether the caller holds it,
 * and the caller's permissions, and nothing else: {@code update}, {@code
 * delete} and {@code send} apply to a draft alone; {@code claim} to an open
 * task whose deferral, if it carries one, has come, and {@code reject} to an
 * open task, deferred or not; {@code renew}, {@code release}, {@code defer},
 * {@code hold}, {@code ask}, {@code deliver} and {@code fail} to an active
 * task, for its holder; {@code resume} to a task on hold for a dependency or
 * something external and {@code fail} to any task on hold, for its holder;
 * {@code answer} to a task on hold for a question, and {@code rework} and
 * {@code accept} to a delivered task, for whoever holds their permission;
 * and {@code withdraw} to every task that is sent and not closed. After the
 * transitions stand the calls that are none (REA-0010, catalogue "Calls that
 * are not transitions"): {@code annotate} on an active task and a task on
 * hold, for the identity that sent its commission alone; {@code
 * appendix_attach} on an open, active, on-hold or delivered task, for the
 * identity that sent its commission in force and for its holder (D46); {@code
 * relate} and {@code unrelate} on a closed task; and {@code tag_attach} on
 * every task from its first send on, a closed one included. The surface names
 * them in its own vocabulary.
 *
 * <p>Two reads stand among them, each as the step it is offered as (D39):
 * the read of the commission stands first in the answer of a {@code claim},
 * for its holder, and the read of the delivered answer stands before {@code
 * rework} and {@code accept}, for whoever may confirm the task. Each is the
 * read the caller's permission admits: {@code read_text} for a caller holding
 * {@code instance.read-text}, else {@code read_own_text}.
 */
public enum TaskCall {

    UPDATE(DispatchPermission.TASK_COMMISSION),
    DELETE(DispatchPermission.TASK_COMMISSION),
    SEND(DispatchPermission.TASK_COMMISSION),
    CLAIM(DispatchPermission.TASK_EXECUTE),
    RENEW(DispatchPermission.TASK_EXECUTE),
    RELEASE(DispatchPermission.TASK_EXECUTE),
    DEFER(DispatchPermission.TASK_EXECUTE),
    HOLD(DispatchPermission.TASK_EXECUTE),
    ASK(DispatchPermission.TASK_EXECUTE),
    ANSWER(DispatchPermission.TASK_DECIDE),
    RESUME(DispatchPermission.TASK_EXECUTE),
    DELIVER(DispatchPermission.TASK_EXECUTE),
    REWORK(DispatchPermission.TASK_CONFIRM),
    ACCEPT(DispatchPermission.TASK_CONFIRM),
    FAIL(DispatchPermission.TASK_EXECUTE),
    REJECT(DispatchPermission.TASK_EXECUTE),
    WITHDRAW(DispatchPermission.TASK_WITHDRAW),

    /** An addendum to the commission or to an answer, for the commissioner of a running task. */
    ANNOTATE(DispatchPermission.TASK_COMMISSION),

    /**
     * An appendix to a task from open to delivered, for the commissioner of
     * its commission in force and for its holder (D46).
     */
    APPENDIX_ATTACH(DispatchPermission.TASK_APPENDIX_ATTACH),

    /** The curation of a closed task. */
    RELATE(DispatchPermission.TASK_COMMISSION),

    /** The end of the curation of a closed task. */
    UNRELATE(DispatchPermission.TASK_COMMISSION),

    /** A tag of the scope, on a task from its first send on. */
    TAG_ATTACH(DispatchPermission.TASK_TAG),

    /** {@code read_text} of the part {@code dispatch}, the step after a claim. */
    READ_COMMISSION(DispatchPermission.INSTANCE_READ_TEXT),

    /** {@code read_own_text} of the part {@code dispatch}, the step after a claim. */
    READ_OWN_COMMISSION(DispatchPermission.INSTANCE_READ_TEXT_OWN),

    /** {@code read_text} of the part {@code return}, the step before a judgement. */
    READ_RETURN(DispatchPermission.INSTANCE_READ_TEXT),

    /** {@code read_own_text} of the part {@code return}, the step before a judgement. */
    READ_OWN_RETURN(DispatchPermission.INSTANCE_READ_TEXT_OWN);

    /** The hold reason that {@code ask} sets and {@code answer} ends (T7, T8). */
    static final String QUESTION = "question";

    private final DispatchPermission permission;

    TaskCall(DispatchPermission permission) {
        this.permission = permission;
    }

    /**
     * Whether the call stands beside the work rather than moving it on: an
     * addendum, an appendix, a curation or a tag. A task on which only such
     * calls are open to a caller still waits for what moves it on (C6.1).
     */
    public boolean besideTheWork() {
        return this == ANNOTATE || this == APPENDIX_ATTACH || this == RELATE
            || this == UNRELATE || this == TAG_ATTACH;
    }

    /**
     * The calls open to an actor on a task that is not on hold: a draft, or a
     * task just sent.
     *
     * @param state           the task's state as a reader is told it
     * @param holder          whether the actor holds the task
     * @param deferralPending whether the task is deferred until an instant that has not come
     */
    static List<TaskCall> openTo(Actor actor, String state, boolean holder,
                                 boolean deferralPending) {
        return openTo(actor, state, null, holder, deferralPending);
    }

    /**
     * The calls open to an actor on a task that is not the commissioner's.
     *
     * @param state           the task's state as a reader is told it
     * @param holdReason      why the task is on hold; absent where it is not
     * @param holder          whether the actor holds the task
     * @param deferralPending whether the task is deferred until an instant that has not come
     */
    static List<TaskCall> openTo(Actor actor, String state, @Nullable String holdReason,
                                 boolean holder, boolean deferralPending) {
        return openTo(actor, state, holdReason, new Part(holder, false), deferralPending);
    }

    /**
     * The part an actor takes in a task, beside its permissions.
     *
     * @param holder       whether the actor holds the task
     * @param commissioner whether the actor sent the commission in force (D17)
     *                     of a task whose work runs
     * @param appender     whether the actor sent the commission in force or
     *                     holds the task, while the task takes an appendix (D46)
     */
    record Part(boolean holder, boolean commissioner, boolean appender) {

        /** The part of an actor who appends nothing to the task. */
        Part(boolean holder, boolean commissioner) {
            this(holder, commissioner, false);
        }
    }

    /**
     * The calls open to an actor on a task: those of its state, then the
     * calls on a task that are no transition -- the addendum for the
     * commissioner while the work runs, the appendix for the commissioner and
     * the holder from open to delivered, the curation of a closed task, and a
     * tag on every task that was sent.
     *
     * @param state           the task's state as a reader is told it
     * @param holdReason      why the task is on hold; absent where it is not
     * @param part            the part the actor takes in the task
     * @param deferralPending whether the task is deferred until an instant that has not come
     */
    static List<TaskCall> openTo(Actor actor, String state, @Nullable String holdReason,
                                 Part part, boolean deferralPending) {
        return Stream.concat(transitions(actor, state, holdReason, part.holder(),
                deferralPending), notTransitions(state, part))
            .filter(call -> actor.holds(call.permission))
            .toList();
    }

    /** The calls on a task that are no transition, open in its state. */
    private static Stream<TaskCall> notTransitions(String state, Part part) {
        Stream<TaskCall> appendix = part.appender() ? Stream.of(APPENDIX_ATTACH)
            : Stream.empty();
        return switch (state) {
            case Task.DRAFT -> Stream.empty();
            case Task.ACTIVE, Task.ON_HOLD -> Stream.concat(Stream.concat(
                part.commissioner() ? Stream.of(ANNOTATE) : Stream.empty(), appendix),
                Stream.of(TAG_ATTACH));
            case Task.CLOSED -> Stream.of(RELATE, UNRELATE, TAG_ATTACH);
            default -> Stream.concat(appendix, Stream.of(TAG_ATTACH));
        };
    }

    /** The transitions open to an actor on a task, and the reads that stand among them. */
    private static Stream<TaskCall> transitions(Actor actor, String state,
                                                @Nullable String holdReason, boolean holder,
                                                boolean deferralPending) {
        return switch (state) {
            case Task.DRAFT -> Stream.of(UPDATE, DELETE, SEND);
            case Task.OPEN -> deferralPending ? Stream.of(REJECT, WITHDRAW)
                : Stream.of(CLAIM, REJECT, WITHDRAW);
            case Task.ACTIVE -> holder
                ? Stream.of(RENEW, RELEASE, DEFER, HOLD, ASK, DELIVER, FAIL, WITHDRAW)
                : Stream.of(WITHDRAW);
            case Task.ON_HOLD -> onHold(holdReason, holder);
            case Task.DELIVERED -> Stream.concat(
                actor.holds(DispatchPermission.TASK_CONFIRM)
                    ? readOf(actor, READ_RETURN, READ_OWN_RETURN) : Stream.empty(),
                Stream.of(REWORK, ACCEPT, WITHDRAW));
            default -> Stream.empty();
        };
    }

    /**
     * The calls open to the holder in the answer of its claim: the read of the
     * commission its permission admits first, then the calls open on the task.
     *
     * @param open the calls open to the holder on the task it claimed
     */
    static List<TaskCall> afterClaim(Actor actor, List<TaskCall> open) {
        return Stream.concat(readOf(actor, READ_COMMISSION, READ_OWN_COMMISSION), open.stream())
            .filter(call -> actor.holds(call.permission))
            .toList();
    }

    /** The read the actor's permission admits: of every text, else of its own; none else. */
    private static Stream<TaskCall> readOf(Actor actor, TaskCall every, TaskCall own) {
        if (actor.holds(every.permission)) {
            return Stream.of(every);
        }
        return actor.holds(own.permission) ? Stream.of(own) : Stream.empty();
    }

    /**
     * The calls on a task on hold: the answer to its question, its holder's,
     * and the withdraw.
     */
    private static Stream<TaskCall> onHold(@Nullable String holdReason, boolean holder) {
        boolean question = QUESTION.equals(holdReason);
        if (!holder) {
            return question ? Stream.of(ANSWER, WITHDRAW) : Stream.of(WITHDRAW);
        }
        return Stream.of(question ? ANSWER : RESUME, FAIL, WITHDRAW);
    }
}
