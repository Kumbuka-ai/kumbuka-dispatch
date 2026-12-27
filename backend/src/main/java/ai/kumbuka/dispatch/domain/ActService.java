/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.repository.ActRepository;
import ai.kumbuka.dispatch.tenancy.TenantBound;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import org.jspecify.annotations.Nullable;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

/**
 * The writer of acts: appends one act to an instance of the store line.
 *
 * <p>Every change of the control of an instance is an act, and every act is
 * written here. The act takes the next number of its instance's sequence,
 * handed out under a lock on the instance's row, so two writers on one
 * instance never take the same number and never leave a gap: the second waits
 * for the first and continues after it. The instance carries no counter; the
 * sequence is read off its acts under the lock.
 *
 * <p><strong>The time of an act rises strictly within its instance.</strong>
 * It is the service's clock's (C20.1), at microsecond precision, the precision
 * the store keeps; where that is not later than the time of the instance's
 * last act, it is that time and one microsecond. It is decided under the same
 * lock as the number. The time of an object's last act is its conflict token,
 * so a token never returns to an earlier value and two acts within one
 * microsecond still leave two tokens (C10.1, in the form the operator decided
 * on 2026-11-24: the time of the last act takes the place of an {@code
 * updated_at} the store does not hold).
 *
 * <p>Nothing here decides whether the act is admissible. The writer records
 * the kind, the state the act leads to and the provenance it is handed, the
 * permission among them, as it is handed; which acts a call may write, and who
 * may make the call, are the calls' to decide.
 *
 * <p>Logs nothing (DEC-0051, C4).
 */
@ApplicationScoped
@TenantBound
public class ActService {

    private final ActRepository acts;
    private final Clock clock;

    @Inject
    ActService(ActRepository acts, Clock clock) {
        this.acts = acts;
        this.clock = clock;
    }

    /**
     * Appends an act to an instance and answers it as written.
     *
     * @param scopeId    the scope the instance belongs to, as the directory
     *                   resolved it
     * @param instanceId the instance, by its surrogate
     * @param kind       what the act is
     * @param toState    the state the act leads the instance or its task to
     * @param taskId     the task of the instance the act is about; absent on an
     *                   act about the instance alone
     * @param provenance who made the call, how and by which permission
     * @throws DispatchException {@code NOT_FOUND} where the scope holds no such
     *                           instance for the bound tenant
     */
    @Transactional
    public Act write(UUID scopeId, long instanceId, Act.Kind kind, Act.State toState,
                     @Nullable Long taskId, Provenance provenance) {
        return write(scopeId, instanceId, kind, toState, taskId, provenance, null);
    }

    /**
     * Appends an act another act caused, and answers it as written: as {@link
     * #write(UUID, long, Act.Kind, Act.State, Long, Provenance)}, with the act
     * that caused it in its column.
     *
     * @param refersToActId the act of the same instance that caused this one;
     *                      absent on an act a call writes on its own account
     */
    @Transactional
    public Act write(UUID scopeId, long instanceId, Act.Kind kind, Act.State toState,
                     @Nullable Long taskId, Provenance provenance,
                     @Nullable Long refersToActId) {
        return acts.append(Act.of(place(scopeId, instanceId), kind, toState, taskId, provenance,
            refersToActId));
    }

    /**
     * Appends the act {@code accept} of a task, which closes it as accepted,
     * and answers it as written: as {@link #write(UUID, long, Act.Kind,
     * Act.State, Long, Provenance, Long)}, referring to the delivery it
     * accepts, with the answer of the part {@link ValuesInForceOnAccept} in
     * its column {@code values_in_force} (REA-0029 D17 (2)).
     *
     * @param deliveryActId the act {@code deliver} of the delivery accepted
     * @param putsInForce   whether the part answered that the values of the
     *                      delivery go in force
     */
    @Transactional
    public Act writeAccept(UUID scopeId, long instanceId, long taskId, long deliveryActId,
                           boolean putsInForce, Provenance provenance) {
        return acts.append(Act.of(place(scopeId, instanceId), Act.Kind.ACCEPT, Act.State.CLOSED,
            taskId, provenance, deliveryActId).puttingInForce(putsInForce));
    }

    /**
     * Appends the act {@code defer} of a task, which gives it back open until
     * an instant, and answers it as written: as {@link #write(UUID, long,
     * Act.Kind, Act.State, Long, Provenance)}, with that instant in its column.
     *
     * @param until the instant before which the task is not taken up
     */
    @Transactional
    public Act writeDeferral(UUID scopeId, long instanceId, long taskId, Instant until,
                             Provenance provenance) {
        return acts.append(next(scopeId, instanceId, Act.Kind.DEFER, Act.State.OPEN, taskId,
            provenance).until(until));
    }

    /**
     * Appends the act {@code hold} of a task, which puts it on hold for a
     * reason, and answers it as written: as {@link #write(UUID, long,
     * Act.Kind, Act.State, Long, Provenance)}, with that reason in its column.
     *
     * @param reason why the task waits: {@code dependency} or {@code external}
     */
    @Transactional
    public Act writeHold(UUID scopeId, long instanceId, long taskId, String reason,
                         Provenance provenance) {
        return acts.append(next(scopeId, instanceId, Act.Kind.HOLD, Act.State.ON_HOLD, taskId,
            provenance).because(reason));
    }

    /**
     * Appends the act {@code ask} of a task, which puts it on hold for a
     * question, and answers it as written: as {@link #write(UUID, long,
     * Act.Kind, Act.State, Long, Provenance)}, with the mark of its bundle in
     * its column and no hold reason, which the store binds to {@code hold}.
     *
     * @param humanRequired whether the bundle needs a person's answer (D26)
     */
    @Transactional
    public Act writeAsk(UUID scopeId, long instanceId, long taskId, boolean humanRequired,
                        Provenance provenance) {
        return acts.append(next(scopeId, instanceId, Act.Kind.ASK, Act.State.ON_HOLD, taskId,
            provenance).asking(humanRequired));
    }

    /**
     * Appends the act {@code answer} of a task, which gives its bundle back to
     * its holder, and answers it as written: as {@link #write(UUID, long,
     * Act.Kind, Act.State, Long, Provenance)}, with the outcome in its column
     * and no act it refers to: the rows of the answer carry the relation to
     * the bundle (data model M8).
     *
     * @param outcome how the bundle was answered
     */
    @Transactional
    public Act writeAnswer(UUID scopeId, long instanceId, long taskId, Reply.Outcome outcome,
                           Provenance provenance) {
        return acts.append(next(scopeId, instanceId, Act.Kind.ANSWER, Act.State.ACTIVE, taskId,
            provenance).answering(outcome));
    }

    /**
     * Appends the act {@code take_up_refused} of a task, which records a
     * claim the part that admits a take-up hid or refused, and answers it as
     * written: as {@link #write(UUID, long, Act.Kind, Act.State, Long,
     * Provenance)}, with the reason in its column (REA-0029 D12 (2)), but on
     * the instance the caller already holds locked, which it does not look up
     * again: the write raises no refusal, so a record that fails is never
     * answered as one.
     *
     * @param instance the task's instance, locked by the caller's transaction
     * @param standing the state the task stands in, which the act leaves it in
     * @param reason   why the part hid or refused it, 1 to 500 characters
     */
    @Transactional
    public Act writeTakeUpRefusal(UUID scopeId, Instance instance, long taskId,
                                  Act.State standing, String reason, Provenance provenance) {
        return acts.append(Act.of(placeOn(scopeId, instance), Act.Kind.TAKE_UP_REFUSED,
            standing, taskId, provenance, null).refusing(reason));
    }

    /**
     * Appends the act {@code added_call} of an instance, which records the
     * write of its values by a call a replaceable part added, and answers it
     * as written: about the instance alone, leading it to {@code running},
     * the state of the running instance the caller writes it on, with the
     * declared name of the call in its column and the permission
     * as the name the part declared (REA-0029 D12 (3), D15 (1), (2)); on the
     * instance the caller already holds locked, which it does not look up
     * again.
     *
     * @param instance   the instance, locked by the caller's transaction
     * @param callName   the declared name of the call
     * @param provenance who made the call, how, and the name of the permission
     *                   it was checked by
     */
    @Transactional
    public Act writeAddedCall(UUID scopeId, Instance instance, String callName,
                              Provenance.Named provenance) {
        return acts.append(Act.addedCall(placeOn(scopeId, instance), Act.State.RUNNING,
            callName, provenance));
    }

    /** The next act of a task, numbered and timed under its instance's lock, not yet written. */
    private Act next(UUID scopeId, long instanceId, Act.Kind kind, Act.State toState, long taskId,
                     Provenance provenance) {
        return Act.of(place(scopeId, instanceId), kind, toState, taskId, provenance, null);
    }

    /** The place of the next act of an instance: locked, numbered and timed under its lock. */
    private Act.Place place(UUID scopeId, long instanceId) {
        return placeOn(scopeId, locked(scopeId, instanceId));
    }

    /** The place of the next act of an instance the caller holds locked, numbered and timed. */
    private Act.Place placeOn(UUID scopeId, Instance instance) {
        return new Act.Place(instance, acts.lastSequence(scopeId, instance.id) + 1,
            nextTime(scopeId, instance.id));
    }

    private Instance locked(UUID scopeId, long instanceId) {
        return acts.lockInstance(scopeId, instanceId)
            .orElseThrow(() -> new DispatchException(DispatchException.Reason.NOT_FOUND));
    }

    /** The time of the next act of an instance, read under the instance's lock. */
    private Instant nextTime(UUID scopeId, long instanceId) {
        return timeAfter(clock.instant(), acts.lastAt(scopeId, instanceId).orElse(null));
    }

    /**
     * The time of the next act of an instance: the clock's, at the precision
     * the store keeps, and one microsecond after the last act where the clock
     * has not moved past it.
     *
     * @param last the time of the instance's last act; absent where it has none
     */
    static Instant timeAfter(Instant now, @Nullable Instant last) {
        Instant stored = now.truncatedTo(ChronoUnit.MICROS);
        if (last == null) {
            return stored;
        }
        Instant earliest = last.plus(1, ChronoUnit.MICROS);
        return earliest.isAfter(stored) ? earliest : stored;
    }
}
