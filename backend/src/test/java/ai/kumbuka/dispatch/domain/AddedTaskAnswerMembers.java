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
 * A test double of the members a build adds to the answer of the read of a
 * task alone, which no call takes: one string {@link #ANSWER_MEMBER} with a
 * description, named for the test alone (REA-0029 D18). It adds nothing to
 * {@code define}, {@code create} or {@code start}.
 *
 * <p>An alternative without a priority, enabled only by the profile of
 * {@link TaskAnswerSeamIT}, as a build enables its own by an alternative with
 * a priority (REA-0026 D26).
 */
@Alternative
@ApplicationScoped
public class AddedTaskAnswerMembers implements DefinitionMembers {

    /** The member added to the answer of the read of a task. */
    public static final String ANSWER_MEMBER = "probe_answer";

    @Override
    public List<Argument> field() {
        return List.of();
    }

    @Override
    public List<Argument> activity() {
        return List.of();
    }

    @Override
    public List<Argument> taskAnswer() {
        return List.of(Argument.field(ANSWER_MEMBER, Argument.STRING, Argument.UNSET,
            () -> "a member a build adds to the answer of the read of a task, for the test"));
    }
}
