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
 * The type check of the field values of an act and of the version {@code
 * define} would write, one of the parts a build replaces (DEC-0060/C11;
 * REA-0026 D5, D26; REA-0027 D7, D22).
 *
 * <p>The community build carries {@link CommunityControlFieldTypeCheck}, the
 * check of the community part of the catalogue. An enterprise build replaces
 * it by a CDI alternative with a priority (ADR-0018/C5).
 *
 * <p>The service asks the check once for every act that writes field values,
 * a start, a delivery and an {@code added_call}, after it has refused a field
 * the contract does not name and before anything is written; it raises the first refusal answered
 * as the refusal of the act and admits the act when the list is empty. For
 * an admitted act it then asks the check for the tree of each value sent
 * ({@link #checked}); turning that tree into stored rows stays with the
 * service, which places it against the declaration of the version and stops
 * the act where it does not fit (REA-0027 D7, D24).
 *
 * <p>It asks the check once for every {@code define}, with the version as the
 * caller sent it and the form check read it and the selector with its scope
 * ({@link #definitionRefusals(DefinedSelector, DefinitionService.Define)}),
 * under the lock of the selector and before anything is written, so that the
 * check sees every version written before and two {@code define} of one
 * selector cannot pass each other (REA-0027 D29 (2)); it raises the first
 * refusal answered as the refusal of {@code define} and writes the version
 * when the list is empty. Writing the version stays with the service. A check
 * that overrides only {@link #definitionRefusals(DefinitionService.Define)}
 * is asked that form, through the default of the other.
 */
public interface ControlFieldTypeCheck {

    /**
     * The refusals of the values of an act, in the order the act is refused
     * by them; empty where the act is admitted.
     *
     * @param version  the version of the act's object, with everything it declares
     * @param contract the rows of the contract the act is checked against, in their order;
     *                 for an {@code added_call} one row per field without a parent of the
     *                 version, none required, made by the service and never stored
     *                 (REA-0029 D15 (3))
     * @param values   the values of the act by field name, as the service read them from
     *                 the wire: JSON objects as maps, arrays as lists, strings, booleans, and
     *                 every number as an exact decimal; a value not sent is absent, never
     *                 {@code null}, and every name is one the contract names
     */
    List<FieldRefusal> refusals(DefinitionRepository.Declared version,
                                List<ContractField> contract, Map<String, Object> values);

    /**
     * The value of a field of an admitted act, as the tree the service
     * writes (REA-0027 D7, D25): a value for a field not marked many, the
     * list of its values or records for a field marked many, and the members
     * by their declared names for a field or member that has members
     * declared under it. Asked once per field the act sends a value for,
     * after {@link #refusals} answered none for the act.
     *
     * @param version the version of the act's object, with everything it declares
     * @param field   the field of the contract the value is sent for
     * @param value   the value as {@link #refusals} received it
     */
    CheckedNode checked(DefinitionRepository.Declared version, ControlField field, Object value);

    /**
     * The refusals of a version {@code define} would write, in the order
     * {@code define} is refused by them; empty where the version is admitted.
     *
     * <p>Each refusal carries one of the four contract refusal codes and the
     * position of the entry it concerns in {@code fields.schema} or {@code
     * fields.activities}, never a name and never a value the caller sent
     * (DEC-0043 R18, R19): the path {@code define} is refused at is built from
     * that position alone.
     *
     * @param version the version as the caller sent it and the form check read it:
     *                its fields in their order, each with its name, its type, its
     *                enumeration, the mark many and the position of its parent; its
     *                enumerations; its activities in their order; its contracts; and,
     *                for each entry of the fields and of the activities, the members
     *                the build adds to the declaration of {@code define} that
     *                arrived, unread, by their declared names
     */
    List<DefinitionRefusal> definitionRefusals(DefinitionService.Define version);

    /**
     * The refusals of a version {@code define} would write, as {@link
     * #definitionRefusals(DefinitionService.Define)} answers them, told the
     * selector and its scope beside the version (REA-0027 D29 (2)).
     *
     * <p>By default the answer of {@link
     * #definitionRefusals(DefinitionService.Define)}, so that a check that
     * overrides only that form keeps its answer.
     *
     * @param selector the selector the version is for, with its scope
     * @param version  the version, as {@link #definitionRefusals(DefinitionService.Define)}
     *                 receives it
     */
    default List<DefinitionRefusal> definitionRefusals(DefinedSelector selector,
                                                       DefinitionService.Define version) {
        return definitionRefusals(version);
    }
}
