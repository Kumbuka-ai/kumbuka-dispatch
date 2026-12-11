/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

/**
 * A refusal the type check answers for a field value of an act: one of the
 * four contract refusal codes and the field it concerns, never the value
 * (DEC-0056/C21; REA-0026 D26).
 *
 * <p>The service raises the first refusal of a check as the refusal of the
 * act, with the path {@code fields.values.<field>}; a refusal that names a
 * field the contract of the act does not name is a defect of the check, not
 * an answer to the caller.
 *
 * @param code  the contract refusal code
 * @param field the name of the field, as the contract names it
 */
public record FieldRefusal(Code code, String field) {

    /** The four contract refusal codes a type check answers with (REA-0026 D21). */
    public enum Code {
        /** The act carries a field its contract does not name. */
        CONTRACT_FIELD_UNDECLARED,
        /** The contract requires the field, and the act carries no value of it. */
        CONTRACT_FIELD_MISSING,
        /** The value is not of its field's type. */
        CONTRACT_FIELD_MISTYPED,
        /** The value is no value of its field's enumeration. */
        CONTRACT_VALUE_UNENUMERATED
    }

    /** Where the value of the field travels, as the declaration names it. */
    public String path() {
        return ContractCheck.VALUES + field;
    }
}
