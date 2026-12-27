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
 * and under the locks of {@code accept}, before it writes the act {@code
 * accept} and closes the task as accepted. The act records the answer in its
 * column {@code values_in_force}, which is on no wire and in no answer
 * (REA-0029 D17 (2)). Where it answers yes, the values of the delivery are put
 * in force for the instance by that act; where it answers no, nothing is put
 * in force: no single value, and no list or record either, since the read of
 * the lists in force counts a delivery only where its act {@code accept}
 * carries true (D17 (3)). The act, the closing and the rows of the delivery
 * stand as they do either way, its values readable as the values of that
 * delivery. The answer refuses nothing: the task closes as accepted whatever
 * it is.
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
