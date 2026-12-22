/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.repository.ActRepository;
import ai.kumbuka.dispatch.repository.HoldingRepository;
import ai.kumbuka.dispatch.repository.InstanceRepository;
import ai.kumbuka.dispatch.repository.TaskRepository;
import ai.kumbuka.dispatch.tenancy.TenantBound;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import org.jspecify.annotations.Nullable;

import java.time.Clock;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The holding of a task (REA-0010, catalogue "Transitions of a task"; TAR-0004
 * 2.5 and 2.8; data model A.5): {@code claim} takes an open task up and makes
 * the caller its holder, with a receipt and a lease; {@code renew} extends the
 * lease; {@code release} gives the task back; {@code defer} gives it back until
 * an instant.
 *
 * <p><strong>Every call decides under the lock of the task's row</strong>,
 * taken after the lock of its instance's row, the order every call on a task
 * takes, and refreshed under it (C11.1), in one transaction. A refusal writes
 * nothing. What every call on a sent task decides on -- the lock, where the
 * task stands, its holder, the receipt and the token -- is {@link
 * TaskStanding}'s, written once for this class and {@link TransitionService}.
 *
 * <p><strong>A lapse is derived, never written</strong> ({@link EffectiveState},
 * ADR-0002, C11.2). Every check here reads the task's stored projection, its
 * holdings and the youngest lease of the youngest open one, at the instant the
 * call began. A lapsed holding keeps its empty {@code ended_by_act_id} and the
 * task stays stored {@code active}; a {@code claim} on a task its lapse opened
 * writes its act and a holding beside the lapsed one.
 *
 * <p><strong>The holder is the identity that wrote the act {@code
 * claim}</strong> of the holding that runs (D17). A holder's call by another
 * identity is refused with {@code CLAIM_HELD}, by the former holder of a
 * lapsed holding with {@code LEASE_LAPSED}, and where nobody holds the task
 * with {@code CLAIM_REQUIRED}; the holder's own call on a task that is not
 * active, as one it put on hold, is refused as a transition. The holder
 * presents the youngest receipt of its holding; the store holds receipts as
 * their SHA-256 alone (C10.5), and the receipt is in no row and no log. {@code
 * renew} and {@code defer} carry the conflict token, the time of the task's
 * last act (D29); {@code claim} and {@code release} carry none (DEC-0041 C1).
 *
 * <p>An idempotency key of {@code claim} belongs to its caller, holds for
 * twenty-four hours from its first use, and hangs on the act {@code claim}
 * (C10.4, D30). A repeat with the same arguments, while the caller holds the
 * task by the holding that claim opened, answers the
 * task with a new receipt: one more row {@code receipt} on that holding, no
 * act, no lease, no change of state, and the earlier receipt no longer
 * matches; so it does while the caller keeps the task on hold. Where the
 * caller holds it no longer, the repeat takes nothing and
 * is refused with the reason the situation gives; with other arguments, or on
 * another call, it is refused with {@code IDEMPOTENCY_KEY_REUSED}.
 *
 * <p>Nothing here checks the caller's permission: the call checked it before
 * it was made. Logs nothing (DEC-0051, C4).
 */
@ApplicationScoped
@TenantBound
public class HoldingService {

    /** How long a hold lasts where the call names no duration (REA-0010, parameters of the wave). */
    static final Duration DEFAULT_LEASE = Duration.ofMinutes(30);

    /**
     * How long the fresh lease lasts that an act handing a task back to its
     * holder starts, whatever the claim named: {@code answer} and {@code
     * rework} (REA-0010, parameters of the wave).
     */
    static final Duration HANDBACK_LEASE = Duration.ofMinutes(30);

    /** The first instant a lease may not reach: the store keeps none from the year 294276 on. */
    static final Instant LEASE_BOUND = Instant.parse("+294276-01-01T00:00:00Z");

    /** The one state the holder's calls of this class take. */
    private static final Set<String> ACTIVE = Set.of(Task.ACTIVE);

    private final TaskRepository tasks;
    private final HoldingRepository holdings;
    private final ActService acts;
    private final Clock clock;
    private final TaskStanding standing;

    /**
     * The part that decides whether a caller sees a task, asked by every call
     * of this class before any other check (REA-0029 D12 (1)); the community
     * default where the service is built by hand.
     */
    @Inject TaskVisibility visibility = new CommunityTaskVisibility();

    /**
     * The part that decides whether a caller may take a task up, asked by
     * {@code claim} (REA-0029 D12 (2)); the community default where the
     * service is built by hand.
     */
    @Inject TakeUpAdmission admission = new CommunityTakeUpAdmission();

    @Inject
    HoldingService(TaskRepository tasks, InstanceRepository instances, HoldingRepository holdings,
                   ActRepository actRows, ActService acts, Clock clock) {
        this.tasks = tasks;
        this.holdings = holdings;
        this.acts = acts;
        this.clock = clock;
        this.standing = new TaskStanding(tasks, instances, holdings, actRows,
            new TaskSight(() -> visibility));
    }

    /**
     * What a claim hands in.
     *
     * @param duration how long the hold lasts; absent for {@link #DEFAULT_LEASE}
     * @param key      the caller's idempotency key, or none
     */
    public record Claim(@Nullable Duration duration, IdempotencyKey key) {
    }

    /**
     * What a renew hands in.
     *
     * @param receipt       the receipt the holder presents
     * @param conflictToken the token of the caller's last answer; absent where
     *                      none arrived, which is refused
     * @param duration      how long the hold lasts from the act on; absent for
     *                      {@link #DEFAULT_LEASE}
     */
    public record Renew(String receipt, @Nullable String conflictToken,
                        @Nullable Duration duration) {
    }

    /**
     * What a release hands in.
     *
     * @param receipt the receipt the holder presents
     * @param remark  a remark kept as content of the act; absent where none arrived
     */
    public record Release(String receipt, @Nullable String remark) {
    }

    /**
     * What a defer hands in.
     *
     * @param receipt       the receipt the holder presents
     * @param conflictToken the token of the caller's last answer; absent where
     *                      none arrived, which is refused
     * @param notBefore     the instant before which the task is not taken up
     * @param remark        a remark kept as content of the act; absent where none arrived
     */
    public record Defer(String receipt, @Nullable String conflictToken, Instant notBefore,
                        @Nullable String remark) {
    }

    // ======================================================================
    // claim
    // ======================================================================

    /**
     * What the transaction of a claim decided: the task taken up, or a
     * take-up the part that admits it did not admit, which is recorded after
     * that transaction has ended, by {@link #recordRefusal}.
     *
     * @param taken   the task as the claim answers it; absent where the take-up
     *                was not admitted
     * @param refused the take-up the part hid or refused; absent where it was taken
     */
    public record Claimed(@Nullable TaskView taken, @Nullable TakeUpRefusal refused) {
    }

    /**
     * A take-up the part that admits it hid or refused (REA-0029 D12 (2)):
     * where, which task, what it decided and why, and where the claim came
     * from, for the act {@code take_up_refused} that records it.
     */
    public record TakeUpRefusal(UUID scopeId, TaskAddress address, TakeUpDecision decision,
                                Provenance provenance) {
    }

    /**
     * Takes an open task up: the act {@code claim}, a holding with its first
     * receipt and its first lease, and the task active, its deferral spent.
     * Answers the task with the receipt and the end of the lease.
     *
     * <p>The transaction of a claim, for a caller that holds its own: a
     * take-up the part that admits it does not admit is a defect of such a
     * caller and fails, unrecorded, as one. A claim made over a surface goes
     * through {@link TakeUpService}, which records it.
     *
     * @throws DispatchException {@code NOT_FOUND}, {@code DEFERRAL_PENDING},
     *         {@code CLAIM_HELD}, {@code TRANSITION_NOT_PERMITTED}, {@code
     *         LEASE_END_INVALID}, {@code IDEMPOTENCY_KEY_REUSED}, or for a
     *         repeat the caller no longer holds {@code LEASE_LAPSED} or {@code
     *         CLAIM_REQUIRED}
     * @throws IllegalStateException where the part did not admit the take-up
     */
    @Transactional
    public TaskView claim(Actor actor, TaskAddress address, UUID scopeId, Claim claim,
                          Provenance provenance) {
        Claimed claimed = take(actor, address, scopeId, claim, provenance);
        if (claimed.taken() == null) {
            throw new IllegalStateException("a take-up the part did not admit is recorded "
                + "after the transaction of its claim, which TakeUpService makes");
        }
        return claimed.taken();
    }

    /**
     * The transaction of a claim (REA-0029 D12): under the locks of the
     * task's instance and of the task, the caller is found to see the task,
     * a repeat under a key the caller spent is answered as one, the state and
     * the holder of the task admit the claim, and then the part that admits a
     * take-up is asked, before anything is written. Where it admits it, the
     * claim is written and answered as {@link #claim} answers it; where it
     * hides or refuses it, nothing is written and the take-up is answered for
     * {@link #recordRefusal} to record once this transaction has ended.
     *
     * @throws DispatchException as {@link #claim}
     */
    @Transactional
    public Claimed take(Actor actor, TaskAddress address, UUID scopeId, Claim claim,
                        Provenance provenance) {
        String digest = digest(address, claim);
        TaskStanding.Locked locked = standing.lock(actor, scopeId, address);
        Task task = locked.task();
        Instant now = clock.instant();
        Optional<TaskView> repeat = repeat(actor, address, scopeId, task, claim.key(), digest, now);
        if (repeat.isPresent()) {
            return new Claimed(repeat.get(), null);
        }
        TaskStanding.Situation at = standing.situation(scopeId, task, now);
        admit(actor, scopeId, address, task, at, now);
        TakeUpDecision decided = Objects.requireNonNull(admission.decide(new TakeUp(
                TaskCaller.of(actor), scopeId, new TaskAsked(address, task.id()))),
            "the part answers a decision");
        if (!decided.admits()) {
            return new Claimed(null, new TakeUpRefusal(scopeId, address, decided, provenance));
        }

        Act act = acts.write(scopeId, locked.instance().id, Act.Kind.CLAIM, Act.State.ACTIVE,
            task.id(), provenance);
        Instant leaseEnd = leaseEnd(act.at(), claim.duration());
        Holding holding = tasks.insert(new Holding(scopeId, task.id(), act.id()));
        String receipt = Receipt.mint();
        tasks.insert(new IssuedReceipt(scopeId, holding.id(), receipt, act.at()));
        tasks.insert(new Lease(scopeId, holding.id(), act.id(), leaseEnd));
        task.claim();
        if (claim.key() instanceof IdempotencyKey.Given given) {
            tasks.deleteExpiredKeys(scopeId, actor.subject(), now.minus(TaskService.KEY_LIFE));
            if (!tasks.spendKey(IdempotencyRecord.ofClaim(scopeId, actor.subject(), given.value(),
                    act.id(), digest, now))) {
                throw reused();
            }
        }
        tasks.flush();
        return new Claimed(standing.view(actor, scopeId, address, task,
            standing.situation(scopeId, task, now), now, receipt), null);
    }

    /**
     * Records a take-up the part that admits it hid or refused, in a
     * transaction of its own after the one of the claim has ended: the act
     * {@code take_up_refused} on the task, under the lock of its instance and
     * then of the task, with the caller, the subject it acts for and the
     * reason, leading the task to the state it stands in. Neither its state
     * nor its holder nor its conflict token change (REA-0029 D12 (2)).
     * Answers nothing: the refusal the claim is answered with comes from the
     * decision, by {@link TakeUpService}, once this has been written.
     *
     * <p>Raises no refusal: a task no longer found, like every other failure
     * of the write, fails the claim as an unexpected failure, which names
     * neither the task nor the reason, and is never answered as a refusal
     * without its act.
     *
     * @throws IllegalStateException where the scope no longer holds the task
     */
    @Transactional
    public void recordRefusal(TakeUpRefusal refused) {
        UUID scopeId = refused.scopeId();
        TaskStanding.Locked locked = standing.locked(scopeId, refused.address())
            .orElseThrow(() -> new IllegalStateException("the task of a take-up not admitted "
                + "is no longer found to record it"));
        Task task = locked.task();
        acts.writeTakeUpRefusal(scopeId, locked.instance(), task.id(),
            Act.State.valueOf(task.state().toUpperCase(Locale.ROOT)),
            Objects.requireNonNull(refused.decision().reason(), "a refusal carries its reason"),
            refused.provenance());
        tasks.flush();
    }

    /**
     * The answer of a repeat under a key the caller spent in the last
     * twenty-four hours: a new receipt on the holding the first claim opened,
     * while the caller holds the task by it. Empty where no such key stands.
     *
     * @throws DispatchException {@code IDEMPOTENCY_KEY_REUSED} where the key
     *         came with other arguments or on another call, and the refusal of
     *         a holder's call without a hold where the caller holds the task
     *         by that holding no longer
     */
    private Optional<TaskView> repeat(Actor actor, TaskAddress address, UUID scopeId, Task task,
                                      IdempotencyKey key, String digest, Instant now) {
        if (!(key instanceof IdempotencyKey.Given given)) {
            return Optional.empty();
        }
        Optional<IdempotencyRecord> spent = tasks.spentKey(scopeId, actor.subject(),
            given.value(), now.minus(TaskService.KEY_LIFE));
        if (spent.isEmpty()) {
            return Optional.empty();
        }
        Holding claimed = spent.filter(held -> held.sameArguments(digest))
            .flatMap(IdempotencyRecord::actId)
            .flatMap(act -> holdings.openedBy(scopeId, act))
            .orElseThrow(HoldingService::reused);
        TaskStanding.Situation at = standing.situation(scopeId, task, now);
        Holding youngest = at.youngest();
        if (!at.heldBy(actor) || youngest == null || !youngest.id().equals(claimed.id())) {
            throw standing.unheld(actor, scopeId, address, task, at, now);
        }
        String receipt = Receipt.mint();
        tasks.insert(new IssuedReceipt(scopeId, claimed.id(), receipt,
            now.truncatedTo(ChronoUnit.MICROS)));
        return Optional.of(standing.view(actor, scopeId, address, task, at, now, receipt));
    }

    /**
     * Admits a claim on a task as it stands: open, and past the instant of a
     * deferral it carries.
     */
    private void admit(Actor actor, UUID scopeId, TaskAddress address, Task task,
                       TaskStanding.Situation at, Instant now) {
        String state = at.state().state();
        if (Task.OPEN.equals(state)) {
            if (task.notBefore().filter(now::isBefore).isPresent()) {
                throw new DispatchException(DispatchException.Reason.DEFERRAL_PENDING,
                    standing.view(actor, scopeId, address, task, at, now, null));
            }
            return;
        }
        if (at.holdStands() && !at.heldBy(actor)) {
            throw new DispatchException(DispatchException.Reason.CLAIM_HELD,
                standing.view(actor, scopeId, address, task, at, now, null));
        }
        throw new DispatchException(DispatchException.Reason.TRANSITION_NOT_PERMITTED,
            standing.view(actor, scopeId, address, task, at, now, null));
    }

    // ======================================================================
    // renew, release, defer
    // ======================================================================

    /**
     * Extends the holder's lease: the act {@code renew} and a lease from its
     * time on. The task stays active.
     *
     * @throws DispatchException {@code NOT_FOUND}, the refusals of a holder's
     *         call, {@code CONFLICT_TOKEN_MISSING}, {@code CONFLICT_TOKEN_STALE}
     *         or {@code LEASE_END_INVALID}
     */
    @Transactional
    public TaskView renew(Actor actor, TaskAddress address, UUID scopeId, Renew renew,
                          Provenance provenance) {
        TaskStanding.Locked locked = standing.lock(actor, scopeId, address);
        Task task = locked.task();
        Instant now = clock.instant();
        TaskStanding.Situation at = standing.situation(scopeId, task, now);
        Holding holding = standing.holderOf(actor, scopeId, address, task, at, renew.receipt(),
            ACTIVE);
        standing.requireToken(actor, scopeId, address, task, at, now, renew.conflictToken());

        Act act = acts.write(scopeId, locked.instance().id, Act.Kind.RENEW, Act.State.ACTIVE,
            task.id(), provenance);
        tasks.insert(new Lease(scopeId, holding.id(), act.id(),
            leaseEnd(act.at(), renew.duration())));
        tasks.flush();
        return standing.view(actor, scopeId, address, task,
            standing.situation(scopeId, task, now), now, null);
    }

    /**
     * Gives the task back: the act {@code release}, which ends the holding,
     * with the remark as its content; the task is open.
     *
     * @throws DispatchException {@code NOT_FOUND} or the refusals of a holder's call
     */
    @Transactional
    public TaskView release(Actor actor, TaskAddress address, UUID scopeId, Release release,
                            Provenance provenance) {
        TaskStanding.Locked locked = standing.lock(actor, scopeId, address);
        Task task = locked.task();
        Instant now = clock.instant();
        TaskStanding.Situation at = standing.situation(scopeId, task, now);
        Holding holding = standing.holderOf(actor, scopeId, address, task, at,
            release.receipt(), ACTIVE);

        Act act = acts.write(scopeId, locked.instance().id, Act.Kind.RELEASE, Act.State.OPEN,
            task.id(), provenance);
        holding.end(act.id());
        task.release();
        standing.remark(scopeId, act, release.remark());
        tasks.flush();
        return standing.view(actor, scopeId, address, task,
            standing.situation(scopeId, task, now), now, null);
    }

    /**
     * Gives the task back until an instant: the act {@code defer} with that
     * instant, which ends the holding, with the remark as its content; the
     * task is open and not taken up before the instant. An instant not after
     * the act leaves the task to be taken up at once.
     *
     * @throws DispatchException {@code NOT_FOUND}, the refusals of a holder's
     *         call, {@code CONFLICT_TOKEN_MISSING} or {@code CONFLICT_TOKEN_STALE}
     */
    @Transactional
    public TaskView defer(Actor actor, TaskAddress address, UUID scopeId, Defer defer,
                          Provenance provenance) {
        TaskStanding.Locked locked = standing.lock(actor, scopeId, address);
        Task task = locked.task();
        Instant now = clock.instant();
        TaskStanding.Situation at = standing.situation(scopeId, task, now);
        Holding holding = standing.holderOf(actor, scopeId, address, task, at, defer.receipt(),
            ACTIVE);
        standing.requireToken(actor, scopeId, address, task, at, now, defer.conflictToken());

        Act act = acts.writeDeferral(scopeId, locked.instance().id, task.id(), defer.notBefore(),
            provenance);
        holding.end(act.id());
        task.defer(defer.notBefore());
        standing.remark(scopeId, act, defer.remark());
        tasks.flush();
        return standing.view(actor, scopeId, address, task,
            standing.situation(scopeId, task, now), now, null);
    }

    // ======================================================================
    // Where the task stands
    // ======================================================================

    /**
     * A task as a reader is told it now, without a lock: for a refusal or a
     * read that names its state. Empty where the scope holds no such task, and
     * where the caller does not see it (REA-0029 D12 (1)).
     */
    @Transactional
    public Optional<TaskView> standing(Actor actor, TaskAddress address, UUID scopeId) {
        InstanceAddress at = address.instance();
        Instant now = clock.instant();
        TaskSight sight = new TaskSight(() -> visibility);
        return tasks.instance(scopeId, at.selector(), at.number())
            .flatMap(instance -> tasks.task(scopeId, instance.id, address.sub()))
            .filter(task -> sight.sees(actor, scopeId, address, task.id()))
            .map(task -> standing.view(actor, scopeId, address, task,
                standing.situation(scopeId, task, now), now, null));
    }

    /**
     * The end of a lease an act grants: the time of the act plus the duration,
     * thirty minutes where none was named.
     *
     * @throws DispatchException {@code LEASE_END_INVALID} where it would reach
     *         the year 294276
     */
    static Instant leaseEnd(Instant at, @Nullable Duration duration) {
        Duration lasting = duration == null ? DEFAULT_LEASE : duration;
        Instant end;
        try {
            end = at.plus(lasting);
        } catch (DateTimeException | ArithmeticException beyond) {
            throw leaseEndInvalid();
        }
        if (!end.isBefore(LEASE_BOUND)) {
            throw leaseEndInvalid();
        }
        return end;
    }

    /**
     * The digest of a claim's arguments that an idempotency key is held
     * against: the call, the task's address and the duration as named, an
     * absent one as absent.
     */
    static String digest(TaskAddress address, Claim claim) {
        List<String> values = new ArrayList<>();
        values.add("claim");
        values.add(address.complete());
        values.add(claim.duration() == null ? null : String.valueOf(claim.duration()));
        return IdempotencyService.digestOf(values);
    }

    private static DispatchException leaseEndInvalid() {
        return new DispatchException(DispatchException.Reason.LEASE_END_INVALID,
            List.of("duration"));
    }

    private static DispatchException reused() {
        return new DispatchException(DispatchException.Reason.IDEMPOTENCY_KEY_REUSED);
    }
}
