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
import java.util.Locale;
import java.util.Optional;

/**
 * The kind of the identity that makes a call: human, technical or internal,
 * fixed when the identity is created and named by the access token in its
 * claim {@code identity_kind} (DEC-0058/C1, DEC-0059/C17).
 *
 * <p>Read from the verified token alone, never from a request. The service
 * reads it where a call is reserved for a person: {@code activate} admits a
 * human identity only (REA-0026 D7, D29).
 */
public enum IdentityKind {

    HUMAN, TECHNICAL, INTERNAL;

    /** The claim of the access token that names the kind (DEC-0058/C1). */
    public static final String CLAIM = "identity_kind";

    /** The kind as the token names it. */
    public String wireName() {
        return name().toLowerCase(Locale.ROOT);
    }

    /**
     * The kind a value of the claim names; empty where the token carries no
     * claim, or a value that names none of the three.
     */
    public static Optional<IdentityKind> of(@Nullable Object claim) {
        if (claim == null) {
            return Optional.empty();
        }
        String named = String.valueOf(claim);
        return Arrays.stream(values()).filter(kind -> kind.wireName().equals(named)).findFirst();
    }
}
