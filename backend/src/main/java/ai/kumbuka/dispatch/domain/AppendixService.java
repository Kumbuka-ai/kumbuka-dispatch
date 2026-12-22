/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.repository.ActRepository;
import ai.kumbuka.dispatch.repository.AppendixRepository;
import ai.kumbuka.dispatch.repository.HoldingRepository;
import ai.kumbuka.dispatch.repository.InstanceRepository;
import ai.kumbuka.dispatch.repository.TaskRepository;
import ai.kumbuka.dispatch.tenancy.TenantBound;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The appendices of a task (REA-0010 D46): {@code appendix_attach} appends
 * one, {@code read_appendices} reads them a page at a time.
 *
 * <p><strong>Only appended.</strong> An appendix is a titled text the
 * commissioner or the holder of a task appends while the work runs, in any
 * state from {@code open} to {@code delivered}; it is never changed and never
 * deleted, and a correction is a new appendix. A draft takes none, and a
 * closed task takes no further one, so the appendices of a task are frozen
 * with its closing and accepted with it.
 *
 * <p>{@code appendix_attach} writes, in one transaction and under the lock of
 * the task's row, taken after its instance's and refreshed under it before
 * anything is decided (C11.1), exactly one act {@code appendix_attach} on the
 * task and exactly one row of {@code appendix} anchored to it, at the next
 * ordinal of the task. The ordinal is read under that lock, never outside it,
 * so two calls on one task take n and n + 1. The act leaves the task's state
 * and its conflict token where they were, as a tag does (D40): it takes no
 * token, since it overwrites nothing. A repeat under a key the caller spent in
 * the last twenty-four hours on the same arguments answers the appendix the
 * first call appended and writes nothing (D30, I17).
 *
 * <p>After its permission, which the call checked before it was made, the
 * call is admitted for the identity that sent the commission in force and for
 * the task's holder, each by the subject compared (D17), the holder as the
 * derivation of where the task stands names it; every other caller is refused
 * as the call of another identity.
 *
 * <p>No read here writes, and none takes a lock. Logs nothing, and no title
 * and no body leaves this class but in the answer of the read (DEC-0051, C4).
 */
@ApplicationScoped
@TenantBound
public class AppendixService {

    /** The argument the paging of a read of appendices is bound to, by its declared name. */
    private static final String ADDRESS = "address";

    private final TaskRepository tasks;
    private final InstanceRepository instances;
    private final HoldingRepository holdings;
    private final ActRepository actRows;
    private final ActService acts;
    private final AppendixRepository appendices;
    private final Clock clock;

    /**
     * The part that decides whether a caller sees a task, asked by both calls
     * of this class before any other check (REA-0029 D12 (1)); the community
     * default where the service is built by hand.
     */
    @Inject TaskVisibility visibility = new CommunityTaskVisibility();

    @Inject
    AppendixService(TaskRepository tasks, InstanceRepository instances, HoldingRepository holdings,
                    ActRepository actRows, ActService acts, AppendixRepository appendices,
                    Clock clock) {
        this.tasks = tasks;
        this.instances = instances;
        this.holdings = holdings;
        this.actRows = actRows;
        this.acts = acts;
        this.appendices = appendices;
        this.clock = clock;
    }

    /**
     * What an {@code appendix_attach} hands in.
     *
     * @param key   the caller's idempotency key, or none
     * @param title the title, 1 to 200 characters
     * @param body  the text in Markdown, at least one character
     */
    public record Attach(IdempotencyKey key, String title, String body) {
    }

    /**
     * Appends an appendix to a task: the act {@code appendix_attach} and the
     * row of {@code appendix} at the task's next ordinal.
     *
     * @throws DispatchException {@code NOT_FOUND}, {@code IDEMPOTENCY_KEY_REUSED},
     *         {@code TRANSITION_NOT_PERMITTED} in {@code draft} and {@code
     *         closed}, or {@code RATIFICATION_NOT_PERMITTED} for a caller that
     *         neither sent the commission in force nor holds the task
     */
    @Transactional
    public Appended attach(Actor actor, TaskAddress address, UUID scopeId, Attach attach,
                           Provenance provenance) {
        TaskStanding standing = standing();
        TaskStanding.Locked locked = standing.lock(actor, scopeId, address);
        Task task = locked.task();
        Instant now = clock.instant();
        TaskStanding.Situation at = standing.situation(scopeId, task, now);
        String digest = digest(address, attach);
        Optional<Long> repeated = repeated(actor, scopeId, task, attach.key(), digest, now);
        if (repeated.isPresent()) {
            return new Appended(standing.view(actor, scopeId, address, task, at, now, null),
                repeated.get());
        }
        if (task.draft() || !TaskStanding.takesAnAppendix(at.state().state())) {
            throw standing.refused(actor, scopeId, address, task, at, now);
        }
        if (!standing.commissionerOrHolder(actor, scopeId, task, at)) {
            throw new DispatchException(DispatchException.Reason.RATIFICATION_NOT_PERMITTED,
                standing.view(actor, scopeId, address, task, at, now, null));
        }
        long ordinal = appendices.nextOrdinal(scopeId, task.id());
        Act act = acts.write(scopeId, locked.instance().id, Act.Kind.APPENDIX_ATTACH,
            Act.State.valueOf(task.state().toUpperCase(Locale.ROOT)), task.id(), provenance);
        appendices.insert(new Appendix(scopeId, task.id(), act.id(), ordinal, attach.title(),
            attach.body()));
        spend(actor, scopeId, attach.key(), act, digest);
        return new Appended(standing.view(actor, scopeId, address, task,
            standing.situation(scopeId, task, now), now, null), ordinal);
    }

    /**
     * The ordinal of the appendix a repeat under a key the caller spent in
     * the last twenty-four hours on the same arguments appended first, whose
     * act stands on this task; empty where the call carries no key or the key
     * is unspent.
     *
     * @throws DispatchException {@code IDEMPOTENCY_KEY_REUSED} where the key
     *         came with another call or other arguments
     */
    private Optional<Long> repeated(Actor actor, UUID scopeId, Task task, IdempotencyKey key,
                                    String digest, Instant now) {
        if (!(key instanceof IdempotencyKey.Given given)) {
            return Optional.empty();
        }
        Optional<IdempotencyRecord> spent = tasks.spentKey(scopeId, actor.subject(),
            given.value(), now.minus(TaskService.KEY_LIFE));
        if (spent.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(spent.filter(held -> held.sameArguments(digest))
            .flatMap(IdempotencyRecord::actId)
            .flatMap(act -> actRows.find(scopeId, act))
            .filter(act -> act.taskId().filter(task.id()::equals).isPresent())
            .flatMap(act -> appendices.ofAct(scopeId, act.id()))
            .map(Appendix::ordinal)
            .orElseThrow(AppendixService::reused));
    }

    /** Writes the key an appendix spends, hung on its act; nothing where the call carries none. */
    private void spend(Actor actor, UUID scopeId, IdempotencyKey key, Act act, String digest) {
        if (key instanceof IdempotencyKey.Given given) {
            Instant now = clock.instant();
            tasks.deleteExpiredKeys(scopeId, actor.subject(), now.minus(TaskService.KEY_LIFE));
            if (!tasks.spendKey(IdempotencyRecord.ofAppendix(scopeId, actor.subject(),
                    given.value(), act.id(), digest, now))) {
                throw reused();
            }
        }
        tasks.flush();
    }

    private static DispatchException reused() {
        return new DispatchException(DispatchException.Reason.IDEMPOTENCY_KEY_REUSED);
    }

    /** The digest of an appendix's arguments that an idempotency key is held against. */
    static String digest(TaskAddress address, Attach attach) {
        List<String> values = new ArrayList<>();
        values.add("appendix_attach");
        values.add(address.complete());
        values.add(attach.title());
        values.add(attach.body());
        return IdempotencyService.digestOf(values);
    }

    // ======================================================================
    // read_appendices
    // ======================================================================

    /**
     * One page of the appendices of a task, in the order of their ordinal,
     * with the time and the author of each one's act (ADR-0049): keyset on
     * the ordinal, with a cursor bound to the scope, the selector and the
     * task. Taken in every state from the first send on.
     *
     * @throws DispatchException {@code NOT_FOUND}, {@code
     *         TRANSITION_NOT_PERMITTED} on a draft, {@code CURSOR_MALFORMED} or
     *         {@code CURSOR_FOREIGN}, naming {@code address} where the cursor
     *         continues another task
     */
    @Transactional
    public Page<AppendixView> read(Actor actor, TaskAddress address, UUID scopeId,
                                   PageRequest page) {
        InstanceAddress of = address.instance();
        Task task = tasks.instance(scopeId, of.selector(), of.number())
            .flatMap(instance -> tasks.task(scopeId, instance.id, address.sub()))
            .orElseThrow(AppendixService::absent);
        new TaskSight(() -> visibility).require(actor, scopeId, address, task.id());
        if (task.draft()) {
            TaskStanding standing = standing();
            Instant now = clock.instant();
            throw standing.refused(actor, scopeId, address, task,
                standing.situation(scopeId, task, now), now);
        }
        PageCursor.Binding binding = PageCursor.Binding.of(scopeId, of.selector(),
            "appendices " + of.number() + "." + address.sub(), page);
        Long after = page.after()
            .map(raw -> PageCursor.decode(raw).continuing(binding, List.of(ADDRESS)).number())
            .orElse(null);
        List<Appendix> read = appendices.page(scopeId, task.id(), after, page.pageSize() + 1);
        boolean more = read.size() > page.pageSize();
        List<Appendix> shown = more ? read.subList(0, page.pageSize()) : read;
        Map<Long, Act> anchors = actRows.byIds(scopeId, shown.stream().map(Appendix::actId)
                .toList())
            .stream().collect(Collectors.toMap(Act::id, Function.identity()));
        List<AppendixView> entries = new ArrayList<>();
        for (Appendix appendix : shown) {
            Act act = Objects.requireNonNull(anchors.get(appendix.actId()),
                "an appendix is anchored to an act of its scope");
            entries.add(new AppendixView(appendix.ordinal(), appendix.title(), appendix.body(),
                appendix.mediaType(), act.at(), act.actorSubject()));
        }
        Optional<String> next = Optional.empty();
        if (more) {
            AppendixView last = entries.get(entries.size() - 1);
            next = Optional.of(new PageCursor(binding,
                new PageCursor.Position(last.ordinal(), 0, last.at())).encode());
        }
        return new Page<>(entries, next);
    }

    /** The derivation of where a task stands, over this service's repositories. */
    private TaskStanding standing() {
        return new TaskStanding(tasks, instances, holdings, actRows,
            new TaskSight(() -> visibility));
    }

    private static DispatchException absent() {
        return new DispatchException(DispatchException.Reason.NOT_FOUND);
    }
}
