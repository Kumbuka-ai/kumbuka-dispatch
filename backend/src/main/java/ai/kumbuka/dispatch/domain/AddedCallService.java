/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.repository.InstanceRepository;
import ai.kumbuka.dispatch.repository.TaskRepository;
import ai.kumbuka.dispatch.tenancy.TenantBound;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import org.jspecify.annotations.Nullable;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * What the kernel decides about a call a replaceable part added to an
 * instance before and after it hands the call to the part (REA-0029 D12 (3),
 * D15 (5)): the lock of the instance, the idempotency key, and the instance
 * the call answers. The part writes the values of the instance through the
 * port {@link AddedCallValues}; nothing here writes a value.
 *
 * <p>An idempotency key of such a call belongs to its caller, holds for
 * twenty-four hours in the scope and is held against a digest of the call's
 * name, the instance and the arguments (C10.4): the same key with the same
 * arguments answers the instance and hands nothing to the part; with other
 * arguments, or spent by another call, it is refused with {@code
 * IDEMPOTENCY_KEY_REUSED}. The key is written in the transaction of the call,
 * hung on the act {@code added_call} the call wrote, after the part returned;
 * a refused call writes none.
 */
@ApplicationScoped
@TenantBound
public class AddedCallService {

    private final InstanceRepository instances;
    private final TaskRepository tasks;
    private final InstanceService instanceService;
    private final Clock clock;

    @Inject
    AddedCallService(InstanceRepository instances, TaskRepository tasks,
                     InstanceService instanceService, Clock clock) {
        this.instances = instances;
        this.tasks = tasks;
        this.instanceService = instanceService;
        this.clock = clock;
    }

    /**
     * Locks the instance a call names, which every act on it takes first, and
     * answers it as it stands where the call repeats one the caller made with
     * the same key and the same arguments in the last twenty-four hours.
     *
     * @return the instance as it stands, for a repeat; empty where the call
     *         carries no key or one the caller has not spent
     * @throws DispatchException {@code NOT_FOUND} where the scope holds no such
     *         instance; {@code IDEMPOTENCY_KEY_REUSED} where the key came with
     *         another call or other arguments
     */
    @Transactional
    public Optional<InstanceView> repeated(Actor actor, InstanceAddress address, UUID scopeId,
                                           IdempotencyKey key, String digest) {
        Instance instance = instances.lockInstance(scopeId, address.selector(), address.number())
            .orElseThrow(() -> new DispatchException(DispatchException.Reason.NOT_FOUND));
        if (!(key instanceof IdempotencyKey.Given given)) {
            return Optional.empty();
        }
        Optional<IdempotencyRecord> spent = tasks.spentKey(scopeId, actor.subject(),
            given.value(), clock.instant().minus(TaskService.KEY_LIFE));
        if (spent.isEmpty()) {
            return Optional.empty();
        }
        if (!spent.get().sameArguments(digest)) {
            throw reused();
        }
        return Optional.of(instanceService.standing(actor, address, instance));
    }

    /**
     * Writes the key a call spent, hung on the act it wrote, and answers the
     * instance as it stands after the call; writes no key where the call
     * carries none.
     *
     * @param act the act {@code added_call} the call wrote; absent where it wrote none
     * @throws DispatchException {@code IDEMPOTENCY_KEY_REUSED} where the caller
     *         spent the key meanwhile
     */
    @Transactional
    public InstanceView made(Actor actor, InstanceAddress address, UUID scopeId,
                             IdempotencyKey key, @Nullable Act act, String digest) {
        if (key instanceof IdempotencyKey.Given given) {
            Instant now = clock.instant();
            tasks.deleteExpiredKeys(scopeId, actor.subject(), now.minus(TaskService.KEY_LIFE));
            if (!tasks.spendKey(IdempotencyRecord.ofAddedCall(scopeId, actor.subject(),
                    given.value(), act == null ? null : act.id(), digest, now))) {
                throw reused();
            }
        }
        return instanceService.standingOf(actor, address, scopeId)
            .orElseThrow(() -> new DispatchException(DispatchException.Reason.NOT_FOUND));
    }

    /**
     * The digest of a call's arguments that an idempotency key is held
     * against: the call's name, the instance, and the canonical text of its
     * arguments, the one the core's own calls are compared by ({@code
     * TaskService.canonical}): keys in order, numbers as exact decimals, so
     * that {@code 1.0} and {@code 1} are one argument and two numbers a
     * double cannot tell apart are two. An unpaired surrogate in a text, which
     * the decoders of both surfaces take from its JSON escape, is written as
     * that escape, so that the digest of its UTF-8 bytes keeps two such texts
     * apart instead of writing both as one replacement byte; a text without
     * one keeps the digest it had.
     *
     * @param arguments the arguments under {@code fields}, by their declared names
     */
    public static String digest(String call, InstanceAddress address,
                                Map<String, Object> arguments) {
        return IdempotencyService.digestOf(List.of("added_call", call, address.complete(),
            escapedSurrogates(TaskService.canonical(arguments))));
    }

    /**
     * The canonical text with every unpaired surrogate written as its JSON
     * escape, a backslash, the letter u and the four small hex digits of its
     * code unit, and everything else as it stands. The canonical text writes a backslash of a
     * text as two, so the escape is told apart from a text that spells it.
     */
    static String escapedSurrogates(String canonical) {
        StringBuilder out = null;
        for (int i = 0; i < canonical.length(); i++) {
            char c = canonical.charAt(i);
            boolean paired = Character.isHighSurrogate(c) && i + 1 < canonical.length()
                && Character.isLowSurrogate(canonical.charAt(i + 1));
            if (paired) {
                if (out != null) {
                    out.append(c).append(canonical.charAt(i + 1));
                }
                i++;
            } else if (Character.isSurrogate(c)) {
                if (out == null) {
                    out = new StringBuilder(canonical.length() + 8).append(canonical, 0, i);
                }
                out.append(String.format("\\u%04x", (int) c));
            } else if (out != null) {
                out.append(c);
            }
        }
        return out == null ? canonical : out.toString();
    }

    private static DispatchException reused() {
        return new DispatchException(DispatchException.Reason.IDEMPOTENCY_KEY_REUSED);
    }
}
