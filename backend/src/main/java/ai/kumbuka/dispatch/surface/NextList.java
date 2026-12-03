/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import ai.kumbuka.dispatch.domain.InstanceCall;
import ai.kumbuka.dispatch.domain.InstanceView;
import ai.kumbuka.dispatch.domain.TaskCall;
import ai.kumbuka.dispatch.domain.TaskView;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * The calls open to a caller, with one sentence each (TAR-0004 section 7).
 *
 * <p>A step is what {@code next} carries in an answer and in a refusal: the
 * call by its name on the caller's surface, and what it does. Which calls are
 * open on an object is the kernel's to decide; this class names them in the
 * vocabulary of the caller's surface.
 */
public final class NextList {

    private NextList() {
    }

    /** The calls the kernel names as open on an instance, as one surface names them. */
    public static List<Step> of(List<InstanceCall> open, Surface surface) {
        NextStepTexts texts = Texts.next();
        return open.stream().map(call -> switch (call) {
            case CONCLUDE -> new Step(VerbName.of(ProcessVerb.CONCLUDE, surface),
                texts.conclude());
            case INSTANCE_WITHDRAW -> new Step(VerbName.of(ProcessVerb.INSTANCE_WITHDRAW, surface),
                texts.instanceWithdraw());
            case REFERENCE_ATTACH -> new Step(VerbName.of(ProcessVerb.REFERENCE_ATTACH, surface),
                texts.referenceAttach());
            case REFERENCE_DETACH -> new Step(VerbName.of(ProcessVerb.REFERENCE_DETACH, surface),
                texts.referenceDetach());
        }).toList();
    }

    /** The calls the kernel names as open on a task, as one surface names them. */
    public static List<Step> ofTask(List<TaskCall> open, Surface surface) {
        NextStepTexts texts = Texts.next();
        return open.stream().map(call -> switch (call) {
            case UPDATE -> new Step(VerbName.of(ProcessVerb.UPDATE, surface), texts.update());
            case DELETE -> new Step(VerbName.of(ProcessVerb.DELETE, surface), texts.delete());
            case SEND -> new Step(VerbName.of(ProcessVerb.SEND, surface), texts.send());
            case CLAIM -> new Step(VerbName.of(ProcessVerb.CLAIM, surface), texts.claim());
            case RENEW -> new Step(VerbName.of(ProcessVerb.RENEW, surface), texts.renew());
            case RELEASE -> new Step(VerbName.of(ProcessVerb.RELEASE, surface), texts.release());
            case DEFER -> new Step(VerbName.of(ProcessVerb.DEFER, surface), texts.defer());
            case HOLD -> new Step(VerbName.of(ProcessVerb.HOLD, surface), texts.hold());
            case ASK -> new Step(VerbName.of(ProcessVerb.ASK, surface), texts.ask());
            case ANSWER -> new Step(VerbName.of(ProcessVerb.ANSWER, surface), texts.answer());
            case RESUME -> new Step(VerbName.of(ProcessVerb.RESUME, surface), texts.resume());
            case DELIVER -> new Step(VerbName.of(ProcessVerb.DELIVER, surface), texts.deliver());
            case REWORK -> new Step(VerbName.of(ProcessVerb.REWORK, surface), texts.rework());
            case ACCEPT -> new Step(VerbName.of(ProcessVerb.ACCEPT, surface), texts.accept());
            case FAIL -> new Step(VerbName.of(ProcessVerb.FAIL, surface), texts.fail());
            case REJECT -> new Step(VerbName.of(ProcessVerb.REJECT, surface), texts.reject());
            case WITHDRAW -> new Step(VerbName.of(ProcessVerb.WITHDRAW, surface),
                texts.withdraw());
            case ANNOTATE -> new Step(VerbName.of(ProcessVerb.ANNOTATE, surface),
                texts.annotate());
            case RELATE -> new Step(VerbName.of(ProcessVerb.RELATE, surface), texts.relate());
            case UNRELATE -> new Step(VerbName.of(ProcessVerb.UNRELATE, surface),
                texts.unrelate());
            case TAG_ATTACH -> new Step(VerbName.of(ProcessVerb.TAG_ATTACH, surface),
                texts.tagAttach());
            case APPENDIX_ATTACH -> new Step(VerbName.of(ProcessVerb.APPENDIX_ATTACH, surface),
                texts.appendixAttach());
            case READ_COMMISSION -> new Step(VerbName.of(ProcessVerb.READ_TEXT, surface),
                texts.readTheCommission());
            case READ_OWN_COMMISSION -> new Step(VerbName.of(ProcessVerb.READ_OWN_TEXT, surface),
                texts.readTheCommission());
            case READ_RETURN -> new Step(VerbName.of(ProcessVerb.READ_TEXT, surface),
                texts.readTheAnswer());
            case READ_OWN_RETURN -> new Step(VerbName.of(ProcessVerb.READ_OWN_TEXT, surface),
                texts.readTheAnswer());
        }).toList();
    }

    /**
     * What an instance waits for where no call is open to the caller on it
     * and it runs (C6.1): the work on its tasks, then its closing; absent
     * where a call is open or the instance is closed and finished.
     */
    public static @Nullable String waitingFor(InstanceView instance, List<Step> next) {
        if (!next.isEmpty() || !instance.running()) {
            return null;
        }
        return Texts.notices().waitingRunning();
    }

    /**
     * What a task waits for where no call that moves its work on is open to
     * the caller and it is unfinished (C6.1); absent where such a call is
     * open or the task is closed. The calls beside the work -- an addendum, an
     * appendix, a curation, a tag -- move nothing on, so a task on which they alone are
     * open still waits, and says for what.
     */
    public static @Nullable String waitingFor(TaskView task) {
        if (task.open().stream().anyMatch(call -> !call.besideTheWork()) || task.closed()) {
            return null;
        }
        Notices notices = Texts.notices();
        TaskView.Standing standing = task.standing();
        return switch (task.state()) {
            case "draft" -> notices.waitingDraft();
            case "active" -> notices.waitingActive();
            case "on_hold" -> onHold(notices, standing);
            case "delivered" -> notices.waitingDelivered();
            default -> standing.deferralPending() ? notices.waitingDeferred()
                : notices.waitingOpen();
        };
    }

    /** What a task on hold waits for: a person where its lapses parked it, else by its reason. */
    private static String onHold(Notices notices, TaskView.Standing standing) {
        if (standing.parked()) {
            return notices.waitingParked();
        }
        return "question".equals(standing.holdReason()) ? notices.waitingQuestion()
            : notices.waitingResume();
    }

    /** Where a task stands, for a refusal about it: its state, the calls open, what it waits for. */
    public static Refusal.Situation situation(TaskView task, Surface surface) {
        return new Refusal.Situation(task.state(), ofTask(task.open(), surface),
            waitingFor(task));
    }

    /** One open call: its name on the caller's surface, and what it does. */
    public record Step(VerbName name, String does) {

        /** The call as the wire carries it. */
        public String call() {
            return name.toString();
        }
    }
}
