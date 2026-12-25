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
import java.util.Map;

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
 *
 * <p>It calls it twice for every read of a definition, in the transaction of
 * the read: once for the members a build added to the entries of {@code
 * fields.schema} of the version read ({@link #definitionMembers}; REA-0027
 * D28 (2)) and once for those it added to the entries of {@code
 * fields.activities} ({@link #activityMembers}; D30 (1)). It places what
 * each answers on those entries without reading or checking a member. An
 * answer that is neither empty nor one map per entry of its kind is a defect
 * of this part and fails the read as an unexpected failure.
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

    /**
     * The members this part added to the entries of {@code fields.schema} of
     * a stored version, as it stored them (REA-0027 D28 (2)): one map per
     * entry, in the order of the schema, of the members by their declared
     * names, empty for an entry that carries none; or no map at all where no
     * entry carries one.
     *
     * <p>By default none, as the community build stores none.
     *
     * @param version the version, stored, with everything the service declares of it
     */
    default List<Map<String, Object>> definitionMembers(DefinitionRepository.Declared version) {
        return List.of();
    }

    /**
     * The members this part added to the entries of {@code fields.activities}
     * of a stored version, as it stored them (REA-0027 D30 (1)): one map per
     * activity, in the order of the version, of the members by their declared
     * names, empty for an activity that carries none; or no map at all where
     * no activity carries one.
     *
     * <p>By default none, as the community build stores none; a part that
     * overrides {@link #definitionMembers} alone answers none here.
     *
     * @param version the version, stored, with everything the service declares of it
     */
    default List<Map<String, Object>> activityMembers(DefinitionRepository.Declared version) {
        return List.of();
    }
}
