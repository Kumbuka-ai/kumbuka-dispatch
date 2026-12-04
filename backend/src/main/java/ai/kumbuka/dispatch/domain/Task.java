/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import org.hibernate.annotations.DynamicUpdate;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

/**
 * A task of an instance: a row of {@code dispatch.task} of the store line.
 *
 * <p>Written by {@code create} in the state {@code draft}, with its place in
 * the instance and nothing of its projection: what a draft will carry stands
 * in the draft workspace until it is sent (data model A.7). {@code send} sets
 * the projection -- its title, its activity, the task it concerns and the role
 * it is addressed to (D16) -- from the commission it writes, and moves the
 * task to {@code open}. A draft is deleted outright (DEC-0015). Its due date
 * is no part of the draft workspace: it stands on the row from the create
 * on, and an update changes it while the task is a draft (V9).
 *
 * <p>Read besides to tell the unfinished tasks of an instance -- every task
 * whose state is not {@code closed} -- and changed by the {@code withdraw} that
 * closing an instance with unfinished tasks writes for each of them (TAR-0004
 * 2.3). The projection columns that withdrawing empties go with it, so that
 * the closed task meets the checks of its table: a closed task has no hold
 * reason, no deferral and is not parked. The update names the changed columns
 * alone, since the runtime role holds {@code UPDATE} on the projection only.
 *
 * <p>{@code claim} makes it {@code active} and spends a deferral; {@code
 * release} makes it {@code open}, and {@code defer} {@code open} with the
 * instant before which it is not taken up. {@code hold} puts it {@code
 * on_hold} with its reason and {@code resume} makes it {@code active} again;
 * {@code deliver} makes it {@code delivered} and {@code rework} {@code active}
 * again; {@code accept}, {@code fail}, {@code reject} and {@code withdraw}
 * close it with their resolution, emptying what withdrawing empties. A lapse
 * is never written here: a
 * task whose lease lapsed stays stored {@code active} until an act writes
 * another state ({@link EffectiveState}).
 */
@Entity
@DynamicUpdate
@Table(name = "task", schema = "dispatch")
public class Task extends RuntimeRow {

    /** The state of a finished task, as the store writes it. */
    static final String CLOSED = "closed";

    /** The state of a task before it is sent, as the store writes it. */
    static final String DRAFT = "draft";

    /** The state of a task sent and not yet taken up, as the store writes it. */
    static final String OPEN = "open";

    /** The state of a task a holder took up, as the store writes it. */
    static final String ACTIVE = "active";

    /** The state of a task that waits, as the store writes it. */
    static final String ON_HOLD = "on_hold";

    /** The state of a task whose holder delivered, as the store writes it. */
    static final String DELIVERED = "delivered";

    /** The resolution of a task its holder failed, as the store writes it. */
    static final String FAILED = "failed";

    /** The resolution of a task an executor declined, as the store writes it. */
    static final String REJECTED = "rejected";

    /** The resolution of a task withdrawn, as the store writes it. */
    static final String WITHDRAWN = "withdrawn";

    /** The resolution of a task whose delivery was accepted, as the store writes it. */
    static final String ACCEPTED = "accepted";

    @Column(name = "instance_id", nullable = false, updatable = false)
    private Long instanceId;

    @Column(name = "sub", nullable = false, updatable = false)
    private int sub;

    /**
     * The time of the call that created the task (V7). Absent on a row the
     * service did not write, until the fill of V7 runs over it.
     */
    @Column(name = "created_at", updatable = false)
    private @Nullable Instant createdAt;

    /** The selector of the task's instance, copied for the listing (V7); absent as above. */
    @Column(name = "selector_id", updatable = false)
    private @Nullable Long selectorId;

    /** The number of the task's instance, copied for the listing (V7); absent as above. */
    @Column(name = "instance_number", updatable = false)
    private @Nullable Long instanceNumber;

    /** Absent until the task is sent. */
    @Column(name = "title")
    private @Nullable String title;

    /** Absent until the task is sent. */
    @Column(name = "activity_id")
    private @Nullable Long activityId;

    /** Absent where the task concerns no other task. */
    @Column(name = "concerns_task_id")
    private @Nullable Long concernsTaskId;

    /** Absent where the task is addressed to no role (D16). */
    @Column(name = "addressed_role")
    private @Nullable String addressedRole;

    @Column(name = "state", nullable = false)
    private String state;

    /** Absent but on a task on hold. */
    @Column(name = "hold_reason")
    private @Nullable String holdReason;

    /** Absent but on a closed task. */
    @Column(name = "resolution")
    private @Nullable String resolution;

    /** Absent but on an open task that was deferred. */
    @Column(name = "not_before")
    private @Nullable Instant notBefore;

    @Column(name = "parked", nullable = false)
    private boolean parked;

    /**
     * The calendar day the task is due (V9, REA-0010 D47): written with its
     * create and changed by an update of its draft; absent where none was
     * named. The service never derives one.
     */
    @Column(name = "due_date")
    private @Nullable LocalDate dueDate;

    /** For the persistence provider only. */
    protected Task() {
        // The provider fills every column from the row it reads.
    }

    private Task(UUID scopeId, long instanceId, int sub) {
        super(scopeId);
        this.instanceId = instanceId;
        this.sub = sub;
        this.state = DRAFT;
    }

    private Task(UUID scopeId, Instance instance, int sub, Instant createdAt) {
        this(scopeId, instance.id, sub);
        this.createdAt = createdAt;
        this.selectorId = instance.selectorId();
        this.instanceNumber = instance.number();
    }

    /**
     * A task in draft of an instance known by its surrogate alone, without
     * the time of its creation and the copies of V7: the row an image before
     * V7 writes, which the fill of V7 completes.
     */
    static Task drafted(UUID scopeId, long instanceId, int sub) {
        return new Task(scopeId, instanceId, sub);
    }

    /**
     * A task in draft, at the place its instance's counter handed out, with
     * the time of the call that creates it and the copies of its instance's
     * selector and number the listing walks (V7).
     */
    static Task drafted(UUID scopeId, Instance instance, int sub, Instant createdAt) {
        return new Task(scopeId, instance, sub, createdAt);
    }

    /** The instance the task belongs to, by its surrogate. */
    public long instanceId() {
        return instanceId;
    }

    /** The place of the task in its instance: the number after the instance's. */
    public int sub() {
        return sub;
    }

    /** The state as the store wrote it. */
    public String state() {
        return state;
    }

    /**
     * The time of the call that created the task; empty on a row the service
     * did not write, until the fill of V7 runs over it.
     */
    public Optional<Instant> createdAt() {
        return Optional.ofNullable(createdAt);
    }

    /**
     * The number of the task's instance, as the listing walks it; empty on a
     * row the service did not write, until the fill of V7 runs over it.
     */
    public Optional<Long> instanceNumber() {
        return Optional.ofNullable(instanceNumber);
    }

    /** Whether the task is a draft, the one state its draft workspace is changed in. */
    public boolean draft() {
        return DRAFT.equals(state);
    }

    /** Whether the task is unfinished: in any state but closed. */
    public boolean unfinished() {
        return !CLOSED.equals(state);
    }

    /** How a closed task was closed, as the store wrote it; empty while it is not closed. */
    public Optional<String> resolution() {
        return Optional.ofNullable(resolution);
    }

    /** The title its commission gave it; empty until it is sent. */
    public Optional<String> title() {
        return Optional.ofNullable(title);
    }

    /**
     * The activity its commission names; empty until it is sent, and on a
     * task the copy of the stock placed without one.
     */
    public Optional<Long> activityId() {
        return Optional.ofNullable(activityId);
    }

    /** The role its commission addresses; empty until it is sent, or where it names none. */
    public Optional<String> addressedRole() {
        return Optional.ofNullable(addressedRole);
    }

    /** Why the task waits, as the store wrote it; empty while it is not on hold. */
    public Optional<String> holdReason() {
        return Optional.ofNullable(holdReason);
    }

    /** The instant a deferral named; empty where the task is not deferred. */
    public Optional<Instant> notBefore() {
        return Optional.ofNullable(notBefore);
    }

    /** Whether the store holds the task parked. */
    public boolean parked() {
        return parked;
    }

    /** The calendar day the task is due; empty where none was named. */
    public Optional<LocalDate> dueDate() {
        return Optional.ofNullable(dueDate);
    }

    /** Sets the day the task is due, or empties it: a create, or an update of its draft. */
    void due(@Nullable LocalDate day) {
        this.dueDate = day;
    }

    /**
     * Takes the task up: it becomes active, and a deferral it carried is
     * spent. A hold it was parked in by lapses is no stored state, so there is
     * none to empty.
     */
    void claim() {
        this.state = ACTIVE;
        this.notBefore = null;
    }

    /** Gives the task back: it is open again. */
    void release() {
        this.state = OPEN;
    }

    /** Gives the task back until an instant: it is open, and not drawn before it. */
    void defer(Instant until) {
        this.state = OPEN;
        this.notBefore = until;
    }

    /** Puts the task on hold for a reason: its holder keeps it, and no lease runs. */
    void hold(String reason) {
        this.state = ON_HOLD;
        this.holdReason = reason;
    }

    /** Continues the task its holder put on hold: it is active again, with no hold reason. */
    void resume() {
        this.state = ACTIVE;
        this.holdReason = null;
    }

    /** Delivers the task: its holder keeps it, and no lease runs while it is delivered. */
    void deliver() {
        this.state = DELIVERED;
    }

    /** Sends the delivered task back to its holder: it is active again. */
    void rework() {
        this.state = ACTIVE;
    }

    /**
     * Sends the task: its projection takes what the commission froze, and it
     * opens for an executor to take it up.
     */
    void send(Commission commission) {
        this.title = commission.title();
        this.activityId = commission.activityId();
        this.concernsTaskId = commission.concernsTaskId().orElse(null);
        this.addressedRole = commission.addressedRole().orElse(null);
        this.state = OPEN;
    }

    /** Closes the task as withdrawn, as the act that withdraws it records. */
    void withdraw() {
        close(WITHDRAWN);
    }

    /**
     * Closes the task with a resolution, as the act that closes it records:
     * the hold reason, the deferral and a stored park go with it, so that the
     * closed task meets the checks of its table.
     */
    void close(String how) {
        this.state = CLOSED;
        this.resolution = how;
        this.holdReason = null;
        this.notBefore = null;
        this.parked = false;
    }
}
