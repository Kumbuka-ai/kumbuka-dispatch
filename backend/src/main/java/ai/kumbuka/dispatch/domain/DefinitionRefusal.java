/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

/**
 * A refusal the type check answers for an entry of a version {@code define}
 * would write: one of the four contract refusal codes and the position of the
 * entry, never a name and never a value the caller sent (REA-0027 D7, D22;
 * DEC-0043 R18, R19; DEC-0056/C21).
 *
 * <p>The service raises the first refusal of a check as the refusal of
 * {@code define}, with the path {@code fields.schema[<i>]} or {@code
 * fields.activities[<i>]}; a refusal that names a position the version does
 * not have is a defect of the check, not an answer to the caller.
 *
 * @param code  the contract refusal code
 * @param part  the list the entry stands in
 * @param entry the position of the entry in its list, from 0
 */
public record DefinitionRefusal(FieldRefusal.Code code, Part part, int entry) {

    /** The two lists of a version whose entries the type check answers for. */
    public enum Part {
        /** The control fields, {@code fields.schema}. */
        SCHEMA("fields.schema"),
        /** The activities, {@code fields.activities}. */
        ACTIVITIES("fields.activities");

        private final String path;

        Part(String path) {
            this.path = path;
        }
    }

    /** Where the entry travels, as the form check names it: {@code fields.schema[2]}. */
    public String path() {
        return part.path + "[" + entry + "]";
    }
}
