/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

/**
 * Who is calling, and which permissions of this service the caller holds.
 *
 * <p>The permissions are the caller's, granted outside the service; nothing
 * here knows a role (DEC-0052). Two of this service's guarantees hang off
 * them rather than off a convenience: an identity without the permission to
 * confirm cannot ratify, and one that may read a text only as its holder
 * cannot obtain the body of a commission it has not claimed. Both are
 * checked at the adapter and again in the core, so they hold for every caller
 * that reaches the core, including the next adapter nobody has written yet.
 *
 * <p>The permissions are granted to an identity; they are not kinds of
 * caller (TAR-0004 section 3). One identity may hold every one: the person who
 * works alone, or through assistants acting under the person's own login,
 * takes whichever part a call asks for. Four-eyes comes from what is granted,
 * never from the kind of the caller (REQ-0034). The kind of the identity, as
 * its token names it, decides one thing only: a call reserved for a person,
 * {@code activate}, admits a human identity alone (REA-0026 D7, D29).
 *
 * <p>A call a replaceable part added checks a permission the part declares by
 * its name, which no member of {@link DispatchPermission} names (REA-0029 D15
 * (2)); whether the caller holds it over a scope is asked of {@code named}.
 *
 * @param subject     the token's stable subject. Authorship is derived from it and
 *                    never accepted from a caller.
 * @param permissions the permissions of this service the caller holds; never empty
 * @param kind        the kind of the identity as the verified token names it;
 *                    absent where the token carries no claim {@code
 *                    identity_kind}, or one that names no kind
 * @param named       whether the caller holds a permission given by its name over
 *                    a scope; {@link NamedPermissions#NONE} where no identity
 *                    answers it
 */
public record Actor(String subject, Set<DispatchPermission> permissions,
                    @Nullable IdentityKind kind, NamedPermissions named) {

    public Actor {
        // Authorship is derived from the token and never accepted from a caller,
        // so a call with no subject has nobody to attribute and is not recorded;
        // and a permission is never defaulted, which would decide it by omission.
        if (subject == null || subject.isBlank()) {
            throw new DispatchException(DispatchException.Reason.ACTOR_UNKNOWN);
        }
        if (permissions == null || permissions.isEmpty()
                || permissions.stream().anyMatch(Objects::isNull)) {
            throw new DispatchException(DispatchException.Reason.ACTOR_UNKNOWN);
        }
        permissions = Set.copyOf(EnumSet.copyOf(permissions));
        Objects.requireNonNull(named, "named");
    }

    /**
     * An actor holding the permissions given, whose token names the kind of
     * identity given, and who holds no permission by its name alone.
     */
    public Actor(String subject, Set<DispatchPermission> permissions,
                 @Nullable IdentityKind kind) {
        this(subject, permissions, kind, NamedPermissions.NONE);
    }

    /** An actor holding the permissions given, whose token names no kind of identity. */
    public Actor(String subject, Set<DispatchPermission> permissions) {
        this(subject, permissions, null);
    }

    /**
     * An actor holding the permissions named.
     *
     * @throws DispatchException {@code ACTOR_UNKNOWN} when none is named
     */
    public Actor(String subject, DispatchPermission... permissions) {
        this(subject, new HashSet<>(Arrays.asList(permissions)));
    }

    /** Whether the caller holds {@code permission}. */
    public boolean holds(DispatchPermission permission) {
        return permissions.contains(permission);
    }

    /**
     * Whether the caller holds the permission of this name over the scope
     * named: the permission of a call a replaceable part added (REA-0029 D15
     * (2)).
     */
    public boolean holds(String permission, String scope) {
        return named.holds(permission, scope);
    }

    /** Whether every permission the caller holds is a read permission (C8.7). */
    public boolean readsOnly() {
        return permissions.stream().allMatch(DispatchPermission::reads);
    }

    /** Whether the token names the caller a human identity (DEC-0058/C1). */
    public boolean human() {
        return kind == IdentityKind.HUMAN;
    }
}
