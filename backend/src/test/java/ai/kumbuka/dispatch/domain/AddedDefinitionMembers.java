/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.surface.Argument;
import ai.kumbuka.dispatch.surface.DefinitionMembers;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;

import java.util.List;

/**
 * A test double of the members a build adds to the declaration of {@code
 * define}: one optional string member of an entry of the schema, {@link
 * #FIELD_MEMBER}, and one optional object member of an entry of the
 * activities, {@link #ACTIVITY_MEMBER}, named for the test alone (REA-0027
 * D22).
 *
 * <p>An alternative without a priority, enabled only by the profiles of
 * {@link DefinitionSeamIT} and {@code DefinitionCheckRefusalsIT}, as a build enables its own by an alternative with
 * a priority (REA-0026 D26).
 */
@Alternative
@ApplicationScoped
public class AddedDefinitionMembers implements DefinitionMembers {

    /** The member added to an entry of the schema. */
    public static final String FIELD_MEMBER = "test_mark";

    /** The member added to an entry of the activities. */
    public static final String ACTIVITY_MEMBER = "test_note";

    @Override
    public List<Argument> field() {
        return List.of(Argument.member(FIELD_MEMBER, Argument.STRING, Argument.UNSET,
            () -> "a member a build adds to a field, for the test"));
    }

    @Override
    public List<Argument> activity() {
        return List.of(Argument.member(ACTIVITY_MEMBER, Argument.OBJECT, Argument.UNSET,
            () -> "a member a build adds to an activity, for the test"));
    }
}
