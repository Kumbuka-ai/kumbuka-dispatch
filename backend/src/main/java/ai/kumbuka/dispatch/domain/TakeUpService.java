/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

import java.util.Objects;
import java.util.UUID;

/**
 * {@code claim} as both surfaces make it (REA-0010, catalogue "Transitions of
 * a task"; REA-0029 D12 (2)): the transaction of the claim, and where the part
 * that admits a take-up hid or refused it, the act {@code take_up_refused}
 * written after that transaction has ended, in a transaction of its own.
 *
 * <p><strong>Two transactions, one after the other, never one inside the
 * other.</strong> The claim holds the locks of the task's instance and of the
 * task until its transaction ends, and the act takes the lock of the instance
 * for its number; a second transaction opened inside the first would wait on
 * the first for ever. So the claim is made outside every transaction, and a
 * call inside one is refused before it begins. The transaction of the claim
 * writes nothing where the take-up is not admitted; the act is written next
 * and committed though the claim is refused. Where writing it fails, the claim
 * fails as an unexpected failure: it is never admitted, and never refused
 * without its act. The write raises no refusal of its own -- a task looked up
 * again and not found fails it as an unexpected failure too -- so the refusal
 * a claim is answered with comes from the decision alone, once the act is
 * written.
 *
 * <p>Holds no state and logs nothing (DEC-0051, C4).
 */
@ApplicationScoped
public class TakeUpService {

    private final HoldingService holdings;

    @Inject
    TakeUpService(HoldingService holdings) {
        this.holdings = holdings;
    }

    /**
     * Takes an open task up, or records the take-up the part that admits it
     * hid or refused and refuses it.
     *
     * @throws DispatchException the refusals of {@link HoldingService#claim};
     *         {@code NOT_FOUND} for a hidden take-up and {@code
     *         TAKE_UP_REFUSED} for a refused one, each once its act is written
     * @throws IllegalStateException where the task is no longer found to
     *         write the act; it names neither the task nor the reason, and is
     *         answered, as every failure of the write, as an unexpected failure
     */
    @Transactional(Transactional.TxType.NEVER)
    public TaskView claim(Actor actor, TaskAddress address, UUID scopeId,
                          HoldingService.Claim claim, Provenance provenance) {
        HoldingService.Claimed claimed = holdings.take(actor, address, scopeId, claim,
            provenance);
        HoldingService.TakeUpRefusal refused = claimed.refused();
        if (refused != null) {
            holdings.recordRefusal(refused);
            throw refusal(refused.decision());
        }
        return Objects.requireNonNull(claimed.taken(), "a claim admitted is taken");
    }

    /**
     * The refusal of a take-up the part did not admit, from its decision
     * alone: {@code NOT_FOUND} for a hidden one, as a task the scope does not
     * hold, and {@code TAKE_UP_REFUSED} for a refused one; neither carries
     * the reason.
     */
    private static DispatchException refusal(TakeUpDecision decision) {
        return new DispatchException(decision.outcome() == TakeUpDecision.Outcome.HIDDEN
            ? DispatchException.Reason.NOT_FOUND
            : DispatchException.Reason.TAKE_UP_REFUSED);
    }
}
