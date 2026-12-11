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
 * The type check of the field values of an act, one of the three parts a
 * build replaces (DEC-0060/C11; REA-0026 D5, D26).
 *
 * <p>The community build carries {@link CommunityControlFieldTypeCheck}, the
 * check of the community part of the catalogue. An enterprise build replaces
 * it by a CDI alternative with a priority (ADR-0018/C5).
 *
 * <p>The service asks the check once for every act that writes field values,
 * a start and a delivery, after it has refused a field the contract does not
 * name and before anything is written; it raises the first refusal answered
 * as the refusal of the act and admits the act when the list is empty.
 * Turning an admitted value into stored rows stays with the service.
 */
public interface ControlFieldTypeCheck {

    /**
     * The refusals of the values of an act, in the order the act is refused
     * by them; empty where the act is admitted.
     *
     * @param version  the version of the act's object, with everything it declares
     * @param contract the rows of the contract the act is checked against, in their order
     * @param values   the values of the act by field name, as the service read them from
     *                 the wire: JSON objects as maps, arrays as lists, strings, booleans, and
     *                 every number as an exact decimal; a value not sent is absent, never
     *                 {@code null}, and every name is one the contract names
     */
    List<FieldRefusal> refusals(DefinitionRepository.Declared version,
                                List<ContractField> contract, Map<String, Object> values);
}
