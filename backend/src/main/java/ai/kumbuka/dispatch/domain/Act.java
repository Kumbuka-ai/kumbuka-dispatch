/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.tenancy.StringUuidConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.TenantId;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * One change of the control of an instance: a row of {@code dispatch.act} of
 * the store line, appended and never changed.
 *
 * <p>Mapped with what the writing of an act needs: the instance and, where the
 * act is about one, the task; the sequence within the instance; the kind and
 * the state it leads to; and its provenance. The payload columns of the kinds
 * that carry one are mapped by the change that writes that kind. Every column
 * is written once, at the insert: the runtime role holds no {@code UPDATE} on
 * the table, and the mapping says so.
 */
@Entity
@Table(name = "act", schema = "dispatch")
public class Act {

    /** The kinds of act, as the store names them. */
    public enum Kind {
        START, SEND, RECALL, CLAIM, RENEW, RELEASE, DEFER, ASK, ANSWER, HOLD, RESUME, DELIVER,
        REWORK, ACCEPT, REJECT, FAIL, WITHDRAW, CONCLUDE, ANNOTATE, TAG, UNTAG, REFER, UNREFER,
        RELATE, UNRELATE, IMPORT, APPENDIX_ATTACH, TAKE_UP_REFUSED,

        /**
         * The write of values of an instance by a call a replaceable part
         * added to it, through the port {@link AddedCallValues} (REA-0029
         * D12 (3), D15): about the instance alone, with the declared name of
         * the call in its column and the name of the permission the part
         * declared for it as its permission. The community build adds no call,
         * and no class of it but the port names the port.
         */
        ADDED_CALL;

        /** The kind as the store writes it. */
        public String wireName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** The states an act leads its instance or its task to, as the store names them. */
    public enum State {
        RUNNING, CLOSED, DRAFT, RECALLED, OPEN, ACTIVE, ON_HOLD, DELIVERED;

        /** The state as the store writes it. */
        public String wireName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** Absent until the act is written: the store draws it at the insert. */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false, insertable = false)
    private @Nullable Long id;

    /** Absent until the act is written: the persistence provider sets the bound tenant. */
    @TenantId
    @Convert(converter = StringUuidConverter.class)
    @Column(name = "tenant_id", nullable = false, updatable = false)
    private @Nullable String tenantId;

    @Column(name = "scope_id", nullable = false, updatable = false)
    private UUID scopeId;

    @Column(name = "instance_id", nullable = false, updatable = false)
    private Long instanceId;

    /** The place of this act among the acts of its instance, from 1. */
    @Column(name = "sequence", nullable = false, updatable = false)
    private Integer sequence;

    /** Absent on an act about the instance alone. */
    @Column(name = "task_id", updatable = false)
    private @Nullable Long taskId;

    @Column(name = "kind", nullable = false, updatable = false)
    private String kind;

    @Column(name = "actor_subject", nullable = false, updatable = false)
    private String actorSubject;

    /** Absent where the person acted directly. */
    @Column(name = "actor_owner_subject", updatable = false)
    private @Nullable String actorOwnerSubject;

    /** Absent on an act copied from a stock that recorded none. */
    @Column(name = "permission", updatable = false)
    private @Nullable String permission;

    /** Absent on an act copied from a stock that recorded none. */
    @Column(name = "path", updatable = false)
    private @Nullable String path;

    /** Absent where the call carried no authentication level. */
    @Column(name = "authentication_level", updatable = false)
    private @Nullable String authenticationLevel;

    @Column(name = "at", nullable = false, updatable = false)
    private Instant at;

    @Column(name = "to_state", nullable = false, updatable = false)
    private String toState;

    /** Absent but on an act another act caused: a withdraw a closing cascades. */
    @Column(name = "refers_to_act_id", updatable = false)
    private @Nullable Long refersToActId;

    /** Absent but on an act {@code defer}: the instant before which its task is not taken up. */
    @Column(name = "not_before", updatable = false)
    private @Nullable Instant notBefore;

    /** Absent but on an act {@code hold}: why its task waits, {@code dependency} or {@code external}. */
    @Column(name = "hold_reason", updatable = false)
    private @Nullable String holdReason;

    /**
     * Absent but on an act {@code ask}: whether its bundle needs a person's
     * answer (D26). Written once, at the insert, and so never lowered.
     */
    @Column(name = "human_required", updatable = false)
    private @Nullable Boolean humanRequired;

    /**
     * Absent but on an act {@code answer}: how its bundle was answered,
     * {@code answered} or {@code declined} (D36).
     */
    @Column(name = "answer_outcome", updatable = false)
    private @Nullable String answerOutcome;

    /**
     * Absent but on an act {@code take_up_refused}: why the part that admits
     * a take-up hid or refused it, as it said it, 1 to 500 characters
     * (REA-0029 D12 (2)). Never answered to a caller.
     */
    @Column(name = "refusal_reason", updatable = false)
    private @Nullable String refusalReason;

    /**
     * Absent but on an act {@code added_call}: the declared name of the call
     * a part added (REA-0029 D15 (1)).
     */
    @Column(name = "call_name", updatable = false)
    private @Nullable String callName;

    /**
     * Whether the act put the values it concerns in force: false on an act
     * {@code accept} whose part {@link ValuesInForceOnAccept} answered no,
     * true on every other act (REA-0029 D17 (2)). Written once, at the
     * insert; on no wire and in no answer.
     */
    @Column(name = "values_in_force", nullable = false, updatable = false)
    private boolean valuesInForce = true;

    /** For the persistence provider only. */
    protected Act() {
        // The provider fills every column from the row it reads.
    }

    private Act(Place place, Kind kind, State toState, @Nullable Long taskId,
                Provenance.Named provenance, @Nullable Long refersToActId) {
        this.scopeId = place.instance().scopeId;
        this.instanceId = place.instance().id;
        this.sequence = place.sequence();
        this.kind = kind.wireName();
        this.toState = toState.wireName();
        this.taskId = taskId;
        this.actorSubject = provenance.actorSubject();
        this.actorOwnerSubject = provenance.actorOwnerSubject();
        this.permission = provenance.permission();
        this.path = provenance.path().wireName();
        this.authenticationLevel = provenance.authenticationLevel();
        this.at = place.at();
        this.refersToActId = refersToActId;
    }

    /**
     * An act on an instance, at the place in its sequence the writer handed
     * out under the instance's lock. The tenant is the bound one, set by the
     * persistence provider from the tenant context.
     *
     * @param place         the instance, the act's number in its sequence and
     *                      its instant
     * @param taskId        the task the act is about; absent on an act about the
     *                      instance alone
     * @param refersToActId the act that caused this one; absent on an act a
     *                      call wrote on its own account
     */
    static Act of(Place place, Kind kind, State toState, @Nullable Long taskId,
                  Provenance provenance, @Nullable Long refersToActId) {
        return new Act(place, kind, toState, taskId, provenance.named(), refersToActId);
    }

    /**
     * The act {@code added_call} on an instance, about no task, which leaves
     * the instance in the state it stands in, with the declared name of the
     * call and the permission named by the part that added it, as text
     * (REA-0029 D15 (1), (2)).
     *
     * @param place    the instance, the act's number in its sequence and its instant
     * @param standing the state the instance stands in
     * @param callName the declared name of the call
     */
    static Act addedCall(Place place, State standing, String callName,
                         Provenance.Named provenance) {
        Act act = new Act(place, Kind.ADDED_CALL, standing, null, provenance, null);
        act.callName = callName;
        return act;
    }

    /**
     * Where an act stands: the instance it is written to, its number in the
     * instance's sequence and its instant, as the writer hands them out under
     * the instance's lock.
     */
    record Place(Instance instance, int sequence, Instant at) {
    }

    /**
     * The act with the instant a {@code defer} names, set before it is
     * written: every column is written once, at the insert.
     */
    Act until(Instant instant) {
        this.notBefore = instant;
        return this;
    }

    /**
     * The act with the reason a {@code hold} names, set before it is written:
     * every column is written once, at the insert.
     */
    Act because(String reason) {
        this.holdReason = reason;
        return this;
    }

    /**
     * The act with the mark an {@code ask} sets on its bundle, set before it
     * is written: every column is written once, at the insert.
     */
    Act asking(boolean humanRequired) {
        this.humanRequired = humanRequired;
        return this;
    }

    /**
     * The act with the outcome an {@code answer} gives its bundle, set before
     * it is written: every column is written once, at the insert.
     */
    Act answering(Reply.Outcome outcome) {
        this.answerOutcome = outcome.wireName();
        return this;
    }

    /**
     * The act with the reason of a refused take-up, set before it is written:
     * every column is written once, at the insert.
     */
    Act refusing(String reason) {
        this.refusalReason = reason;
        return this;
    }

    /**
     * The act with the answer of the part asked at {@code accept}, set before
     * it is written: every column is written once, at the insert.
     */
    Act puttingInForce(boolean putsInForce) {
        this.valuesInForce = putsInForce;
        return this;
    }

    /** The act's surrogate, drawn by the store at the insert. */
    public Long id() {
        return Objects.requireNonNull(id, "an act has an id once it is written");
    }

    /** The tenant the act belongs to, set at the insert. */
    public UUID tenantId() {
        return UUID.fromString(Objects.requireNonNull(tenantId,
            "an act has a tenant once it is written"));
    }

    public UUID scopeId() {
        return scopeId;
    }

    public Long instanceId() {
        return instanceId;
    }

    public int sequence() {
        return sequence;
    }

    /** The task the act is about; empty on an act about the instance alone. */
    public Optional<Long> taskId() {
        return Optional.ofNullable(taskId);
    }

    /** The kind as the store wrote it. */
    public String kind() {
        return kind;
    }

    /** The state the act leads to, as the store wrote it. */
    public String toState() {
        return toState;
    }

    public Instant at() {
        return at;
    }

    public String actorSubject() {
        return actorSubject;
    }

    /** The person the acting identity belongs to; empty where the person acted directly. */
    public Optional<String> actorOwnerSubject() {
        return Optional.ofNullable(actorOwnerSubject);
    }

    /**
     * The permission the call checked, as the store wrote it: a permission of
     * this service, or on an {@code added_call} the name the part declared;
     * empty where none was recorded.
     */
    public Optional<String> permission() {
        return Optional.ofNullable(permission);
    }

    /** The path the call arrived by, as the store wrote it; empty where none was recorded. */
    public Optional<String> path() {
        return Optional.ofNullable(path);
    }

    /** The authentication level of the session; empty where the call carried none. */
    public Optional<String> authenticationLevel() {
        return Optional.ofNullable(authenticationLevel);
    }

    /** The act that caused this one; empty on an act a call wrote on its own account. */
    public Optional<Long> refersToActId() {
        return Optional.ofNullable(refersToActId);
    }

    /** The instant a {@code defer} named; empty on every other act. */
    public Optional<Instant> notBefore() {
        return Optional.ofNullable(notBefore);
    }

    /** The reason a {@code hold} named; empty on every other act. */
    public Optional<String> holdReason() {
        return Optional.ofNullable(holdReason);
    }

    /** Whether the bundle of an {@code ask} needs a person's answer; empty on every other act. */
    public Optional<Boolean> humanRequired() {
        return Optional.ofNullable(humanRequired);
    }

    /** How the bundle an {@code answer} answers was answered; empty on every other act. */
    public Optional<String> answerOutcome() {
        return Optional.ofNullable(answerOutcome);
    }

    /** Why a take-up was hidden or refused; empty on every other act. */
    public Optional<String> refusalReason() {
        return Optional.ofNullable(refusalReason);
    }

    /** The declared name of the call an {@code added_call} records; empty on every other act. */
    public Optional<String> callName() {
        return Optional.ofNullable(callName);
    }

    /**
     * Whether the act put the values it concerns in force: false on an act
     * {@code accept} whose part answered no, true on every other act.
     */
    public boolean valuesInForce() {
        return valuesInForce;
    }
}
