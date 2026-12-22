/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import org.jspecify.annotations.Nullable;

import java.util.Objects;

/**
 * The caller as the two parts a build replaces at a task are told it
 * (REA-0029 D12): who calls, the kind of its identity, and the subject it
 * acts for.
 *
 * <p>Derived from the {@link Actor} the surface derived from the verified
 * token, and from nothing else. The service reads no claim that names a
 * subject a call is made for: {@link Provenance#actorOwnerSubject()} is
 * absent on every act the surface writes, so {@link #onBehalfOf} is absent
 * on every caller until the platform hands the service such a claim.
 *
 * @param subject    the token's stable subject
 * @param kind       the kind of the identity as the token names it; absent where
 *                   it names none
 * @param onBehalfOf the subject of the person the calling identity acts for;
 *                   absent where the token names none
 */
public record TaskCaller(String subject, @Nullable IdentityKind kind,
                         @Nullable String onBehalfOf) {

    public TaskCaller {
        Objects.requireNonNull(subject, "subject");
    }

    /** The caller an actor is: its subject and its kind, acting for nobody else. */
    public static TaskCaller of(Actor actor) {
        return new TaskCaller(actor.subject(), actor.kind(), null);
    }
}
