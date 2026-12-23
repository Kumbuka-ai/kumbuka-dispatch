/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.repository.DefinitionRepository;

import java.util.List;

/**
 * The additional store of control field values and of what a version keeps
 * beyond the rows of the service, one of the parts a build replaces
 * (DEC-0060/C11; REA-0026 D5, D26; REA-0027 D7).
 *
 * <p>The community build carries {@link CommunityControlFieldAdditionalStorage},
 * which writes nothing. An enterprise build replaces it by a CDI alternative
 * with a priority (ADR-0018/C5).
 *
 * <p>The service calls it once for every act that writes field values, a
 * start, a delivery and an {@code added_call} (REA-0029 D12 (3)), in the
 * transaction of that act and after the service has written the rows of the
 * act. A failure it raises rolls the act back.
 *
 * <p>It calls it once for every {@code define}, in the transaction of {@code
 * define} and after the service has written the version, its rows and its
 * act. A failure it raises rolls {@code define} back.
 */
public interface ControlFieldAdditionalStorage {

    /**
     * Stores what this part keeps of the values of an act.
     *
     * @param act    the act, written
     * @param values its checked values, in the order of its contract; empty where it
     *               carries none
     */
    void store(Act act, List<CheckedField> values);

    /**
     * Stores what this part keeps of a version {@code define} wrote.
     *
     * @param version the version, written, with everything the service wrote of it
     * @param sent    the version as the type check admitted it, with the members the
     *                build adds to its entries, by entry
     */
    void storeDefinition(DefinitionRepository.Declared version, DefinitionService.Define sent);
}
