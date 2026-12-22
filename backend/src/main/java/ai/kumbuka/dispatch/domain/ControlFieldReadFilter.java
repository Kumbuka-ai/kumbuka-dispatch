/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import java.util.List;

/**
 * The read filter of control field values, one of the three parts a build
 * replaces (DEC-0060/C11; REA-0026 D5, D26).
 *
 * <p>The community build carries {@link CommunityControlFieldReadFilter},
 * which answers every value unchanged and lets every field be listed by. An
 * enterprise build replaces it by a CDI alternative with a priority
 * (ADR-0018/C5).
 *
 * <p>It answers two questions (REA-0027 D26), each told the facts of the
 * call ({@link CallerFacts}) in place of the caller: which value to answer,
 * and whether the caller may list by a field. The service asks the first for
 * every control field value it answers, of an instance and of a delivery:
 * once for a single value, and once for the whole list of a field marked
 * many. It asks the second in {@code query} of instances, once for every
 * field the call names under {@code fields} or in {@code sort}, before it
 * checks the value or the type, reads the cursor or reads a row (D14), so
 * belonging to the answer tells no value the caller may not list by.
 */
public interface ControlFieldReadFilter {

    /**
     * The value to answer in place of the value given.
     *
     * @param field  the control field of the value: its name, its type, and whether it is
     *               marked many
     * @param caller the facts of the call: its subject and the names of the rights it
     *               holds in the scope addressed
     * @param value  the value as it would be answered: of a field marked many the whole
     *               list, in the order of its places
     * @return the value to answer; never {@code null}
     */
    Object answered(ControlField field, CallerFacts caller, Object value);

    /**
     * Whether the caller may list by a control field: filter by its value or
     * sort by it. A field refused is answered {@code ROLE_INSUFFICIENT} with
     * the service's own message, which names the field by its path and nothing
     * of the reason.
     *
     * @param declarations every declaration of the field's name, one per version of the
     *                     selector that declares it as a field without a parent, in the
     *                     order of the versions
     * @param caller       the facts of the call: its subject and the names of the rights
     *                     it holds in the scope addressed
     * @return whether the listing goes ahead
     */
    boolean listable(List<ControlField> declarations, CallerFacts caller);
}
