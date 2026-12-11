/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import org.eclipse.microprofile.jwt.JsonWebToken;
import org.jspecify.annotations.Nullable;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * The principal of a test identity as quarkus-oidc hands the verified access
 * token to the service: a {@link JsonWebToken}, here with the subject and,
 * where given, the claim {@code identity_kind} (DEC-0058/C1). The tests that
 * set an identity directly take this path, so that the service reads the kind
 * of the caller as it reads it from a real token.
 *
 * @param name         the subject of the token
 * @param identityKind the value of the claim {@code identity_kind}; absent
 *                     for a token that carries no such claim
 */
public record TokenPrincipal(String name, @Nullable String identityKind) implements JsonWebToken {

    /** The claim that names the kind of the identity. */
    public static final String IDENTITY_KIND = "identity_kind";

    /** The kind of a person (DEC-0058/C1). */
    public static final String HUMAN = "human";

    /** The kind of a connected system (DEC-0058/C1). */
    public static final String TECHNICAL = "technical";

    /** The kind of a platform component (DEC-0058/C1). */
    public static final String INTERNAL = "internal";

    @Override
    public String getName() {
        return name;
    }

    @Override
    public Set<String> getClaimNames() {
        Set<String> names = new LinkedHashSet<>(Set.of("sub"));
        if (identityKind != null) {
            names.add(IDENTITY_KIND);
        }
        return names;
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> T getClaim(String claimName) {
        Object claim = switch (claimName) {
            case "sub" -> name;
            case IDENTITY_KIND -> identityKind;
            default -> null;
        };
        return (T) claim;
    }
}
