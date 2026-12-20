/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

/**
 * Whether the values of an accepted delivery go in force for its instance,
 * the part of the acceptance a build replaces (REA-0029 D11; REA-0026 D26).
 *
 * <p>The community build carries {@link CommunityValuesInForceOnAccept},
 * which answers yes for every activity. An enterprise build replaces it by a
 * CDI alternative with a priority (ADR-0018/C5).
 *
 * <p>The service asks it once for every {@code accept}, in the transaction
 * and under the locks of {@code accept}, after it has written the act {@code
 * accept} and closed the task as accepted. Where it answers yes, the values of
 * the delivery are put in force for the instance by that act; where it
 * answers no, nothing is put in force, and the act, the closing and the rows
 * of the delivery stand as they do either way, its values readable as the
 * values of that delivery. The answer refuses nothing: the task closes as
 * accepted whatever it is. A failure it raises rolls {@code accept} back.
 */
public interface ValuesInForceOnAccept {

    /**
     * Whether the values of the accepted delivery go in force for its instance.
     *
     * @param accepted the acceptance, with where it is made, its task and the
     *                 activity of the commission in force on the task
     */
    boolean putsInForce(AcceptedDelivery accepted);
}
