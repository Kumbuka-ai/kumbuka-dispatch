/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

/**
 * Whether a caller may take a task up, the second of the two parts a build
 * replaces at a task (REA-0029 D12 (2); REA-0026 D26).
 *
 * <p>The community build carries {@link CommunityTakeUpAdmission}, which
 * admits every take-up, so no answer of the community build changes and the
 * act {@code take_up_refused} is never written there. An enterprise build
 * replaces it by a CDI alternative with a priority (ADR-0018/C5).
 *
 * <p>{@code claim} asks it once, in its transaction and under the locks of
 * the task's instance and of the task, after the task was found visible
 * ({@link TaskVisibility}) and after the checks of its state and its holder
 * admitted the claim, and before anything is written. A take-up it hides is
 * answered {@code NOT_FOUND} as a task the scope does not hold; one it
 * refuses {@code ROLE_INSUFFICIENT} with the service's own message, which
 * names no rule. Either way the transaction of the claim ends without a
 * write, and the act {@code take_up_refused} is written after it, in a
 * transaction of its own, with the caller and the reason; it changes neither
 * the state nor the holder nor the conflict token of the task. A repeat of a
 * claim under the idempotency key of one that succeeded is a repeat and does
 * not ask it again.
 */
public interface TakeUpAdmission {

    /**
     * Whether the take-up goes ahead, is hidden, or is refused.
     *
     * @param takeUp who claims which task, and where
     */
    TakeUpDecision decide(TakeUp takeUp);
}
