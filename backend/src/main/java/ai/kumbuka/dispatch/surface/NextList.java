/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import ai.kumbuka.dispatch.domain.AddedInstanceCall;
import ai.kumbuka.dispatch.domain.InstanceCall;
import ai.kumbuka.dispatch.domain.InstanceView;
import ai.kumbuka.dispatch.domain.TaskCall;
import ai.kumbuka.dispatch.domain.TaskView;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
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

    /**
     * The calls the kernel names as open to the caller on an instance, as one
     * surface names them: the core's, and after them those a replaceable part
     * added, each by its declared name and with the sentence the part gave it
     * (REA-0029 D12 (3)).
     */
    public static List<Step> of(InstanceView instance, Surface surface) {
        List<Step> steps = new ArrayList<>(of(instance.open(), surface));
        for (AddedInstanceCall added : instance.added()) {
            steps.add(new Step(AddedCall.verbName(added.name(), surface), added.does().get()));
        }
        return List.copyOf(steps);
    }

    /** The calls of the core the kernel names as open on an instance, as one surface names them. */
    public static List<Step> of(List<InstanceCall> open, Surface surface) {
        NextStepTexts texts = Texts.next();
        return open.stream().map(call -> switch (call) {
            case CONCLUDE -> new Step(ProcessVerb.CONCLUDE.verbName(surface),
                texts.conclude());
            case INSTANCE_WITHDRAW -> new Step(ProcessVerb.INSTANCE_WITHDRAW.verbName(surface),
                texts.instanceWithdraw());
            case REFERENCE_ATTACH -> new Step(ProcessVerb.REFERENCE_ATTACH.verbName(surface),
                texts.referenceAttach());
            case REFERENCE_DETACH -> new Step(ProcessVerb.REFERENCE_DETACH.verbName(surface),
                texts.referenceDetach());
        }).toList();
    }

    /** The calls the kernel names as open on a task, as one surface names them. */
    public static List<Step> ofTask(List<TaskCall> open, Surface surface) {
        NextStepTexts texts = Texts.next();
        return open.stream().map(call -> switch (call) {
            case UPDATE -> new Step(ProcessVerb.UPDATE.verbName(surface), texts.update());
            case DELETE -> new Step(ProcessVerb.DELETE.verbName(surface), texts.delete());
            case SEND -> new Step(ProcessVerb.SEND.verbName(surface), texts.send());
            case CLAIM -> new Step(ProcessVerb.CLAIM.verbName(surface), texts.claim());
            case RENEW -> new Step(ProcessVerb.RENEW.verbName(surface), texts.renew());
            case RELEASE -> new Step(ProcessVerb.RELEASE.verbName(surface), texts.release());
            case DEFER -> new Step(ProcessVerb.DEFER.verbName(surface), texts.defer());
            case HOLD -> new Step(ProcessVerb.HOLD.verbName(surface), texts.hold());
            case ASK -> new Step(ProcessVerb.ASK.verbName(surface), texts.ask());
            case ANSWER -> new Step(ProcessVerb.ANSWER.verbName(surface), texts.answer());
            case RESUME -> new Step(ProcessVerb.RESUME.verbName(surface), texts.resume());
            case DELIVER -> new Step(ProcessVerb.DELIVER.verbName(surface), texts.deliver());
            case REWORK -> new Step(ProcessVerb.REWORK.verbName(surface), texts.rework());
            case ACCEPT -> new Step(ProcessVerb.ACCEPT.verbName(surface), texts.accept());
            case FAIL -> new Step(ProcessVerb.FAIL.verbName(surface), texts.fail());
            case REJECT -> new Step(ProcessVerb.REJECT.verbName(surface), texts.reject());
            case WITHDRAW -> new Step(ProcessVerb.WITHDRAW.verbName(surface),
                texts.withdraw());
            case ANNOTATE -> new Step(ProcessVerb.ANNOTATE.verbName(surface),
                texts.annotate());
            case RELATE -> new Step(ProcessVerb.RELATE.verbName(surface), texts.relate());
            case UNRELATE -> new Step(ProcessVerb.UNRELATE.verbName(surface),
                texts.unrelate());
            case TAG_ATTACH -> new Step(ProcessVerb.TAG_ATTACH.verbName(surface),
                texts.tagAttach());
            case APPENDIX_ATTACH -> new Step(ProcessVerb.APPENDIX_ATTACH.verbName(surface),
                texts.appendixAttach());
            case READ_COMMISSION -> new Step(ProcessVerb.READ_TEXT.verbName(surface),
                texts.readTheCommission());
            case READ_OWN_COMMISSION -> new Step(ProcessVerb.READ_OWN_TEXT.verbName(surface),
                texts.readTheCommission());
            case READ_RETURN -> new Step(ProcessVerb.READ_TEXT.verbName(surface),
                texts.readTheAnswer());
            case READ_OWN_RETURN -> new Step(ProcessVerb.READ_OWN_TEXT.verbName(surface),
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
