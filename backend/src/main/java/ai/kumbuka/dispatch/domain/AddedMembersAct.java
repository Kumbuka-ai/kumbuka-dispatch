/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import org.jspecify.annotations.Nullable;

import java.util.UUID;

/**
 * A call that carries the members a build adds, as the check of the added
 * members is asked about it before anything is written (REA-0029 D10): which
 * call it is, where it writes, who calls with the kind of the identity, and
 * the members that arrived, in the order of the declaration.
 *
 * @param verb     the call: the creation of a task or the start of an instance
 * @param scopeId  the scope as the directory resolved it
 * @param selector the selector the call names
 * @param parent   the running instance a create joins; absent for a start and for
 *                 a create without a parent, which starts an instance
 * @param subject  the stable subject of the caller's token
 * @param kind     the kind of the caller's identity as its token names it; absent
 *                 where the token names none (DEC-0059/C13)
 * @param members  the added members that arrived, by their declared names, in the
 *                 order of the declaration, unread
 */
public record AddedMembersAct(Verb verb, UUID scopeId, String selector,
                              @Nullable InstanceAddress parent, String subject,
                              @Nullable IdentityKind kind, AddedMembers members) {

    /** The two calls that carry added members. */
    public enum Verb {
        /** {@code create}: a task, with a parent or as the first of an instance it starts. */
        CREATE,
        /** {@code start}: an instance. */
        START
    }
}
