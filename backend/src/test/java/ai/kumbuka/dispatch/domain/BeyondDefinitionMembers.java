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
import ai.kumbuka.dispatch.surface.ValueForm;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;

import java.util.List;
import java.util.Map;

/**
 * A test double of the bean a build adds to the declaration with (REA-0027
 * D23, D28 (3), D29 (2)): no member of an entry, the type {@link #TYPE} its
 * type check would carry beyond the community catalogue, the permission
 * {@link #PERMISSION} it would check without a call of its own, and one form
 * it would answer in place of a value, {@link #FORM}; every name is the
 * test's own.
 *
 * <p>An alternative without a priority, enabled only by the profile of
 * {@link CoreStepSeamIT}, as a build enables its own by an alternative with a
 * priority (REA-0026 D26).
 */
@Alternative
@ApplicationScoped
public class BeyondDefinitionMembers implements DefinitionMembers {

    /** The type beyond the community catalogue. */
    public static final String TYPE = "example_type";

    /** The permission checked without a call of its own. */
    public static final String PERMISSION = "example.field.read";

    /** The member and the value of the form answered in place of a value. */
    public static final Map<String, Object> FORM = Map.of("example", "hidden");

    /** What the form says. */
    public static final String FORM_TEXT = "a value the test does not answer";

    @Override
    public List<Argument> field() {
        return List.of();
    }

    @Override
    public List<Argument> activity() {
        return List.of();
    }

    @Override
    public List<String> types() {
        return List.of(TYPE);
    }

    @Override
    public List<String> permissions() {
        return List.of(PERMISSION);
    }

    @Override
    public List<ValueForm> forms() {
        return List.of(new ValueForm(FORM, () -> FORM_TEXT));
    }
}
