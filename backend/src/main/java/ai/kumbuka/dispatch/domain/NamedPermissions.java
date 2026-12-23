/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

/**
 * Whether a caller holds a permission given by its name over a scope: the
 * permission of a call a replaceable part added, which the part declares as a
 * name and which no member of {@link DispatchPermission} names (REA-0029 D15
 * (2)). It is answered by the same check the core's own calls make, a {@link
 * ScopePermission} over the scope the call addresses, put to the verified
 * identity.
 */
@FunctionalInterface
public interface NamedPermissions {

    /** The answer for a caller no identity stands behind: it holds no permission by name. */
    NamedPermissions NONE = (permission, scope) -> false;

    /**
     * Whether the caller holds the permission of this name over the scope.
     *
     * @param permission the name of the permission
     * @param scope      the scope the call addresses, by its name
     */
    boolean holds(String permission, String scope);
}
