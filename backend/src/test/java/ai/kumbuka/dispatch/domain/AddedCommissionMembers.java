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
 * A test double of the members a build adds to the declaration of the
 * creation of a task and of the start of an instance: one optional string
 * {@link #TASK_MEMBER} added to {@code create}, and one optional string
 * {@link #INSTANCE_MEMBER} added to {@code start} and to {@code create}
 * without a parent, named for the test alone (REA-0029 D10). It adds nothing
 * to {@code define}.
 *
 * <p>An alternative without a priority, enabled only by the profile of
 * {@link CommissionSeamIT}, as a build enables its own by an alternative with
 * a priority (REA-0026 D26).
 */
@Alternative
@ApplicationScoped
public class AddedCommissionMembers implements DefinitionMembers {

    /** The member added to the creation of a task. */
    public static final String TASK_MEMBER = "probe_fact";

    /** The member added to the start of an instance. */
    public static final String INSTANCE_MEMBER = "probe_run";

    @Override
    public List<Argument> field() {
        return List.of();
    }

    @Override
    public List<Argument> activity() {
        return List.of();
    }

    @Override
    public List<Argument> task() {
        return List.of(Argument.field(TASK_MEMBER, Argument.STRING, Argument.UNSET,
            () -> "a member a build adds to the creation of a task, for the test"));
    }

    @Override
    public List<Argument> instance() {
        return List.of(Argument.field(INSTANCE_MEMBER, Argument.STRING, Argument.UNSET,
            () -> "a member a build adds to the start of an instance, for the test"));
    }
}
