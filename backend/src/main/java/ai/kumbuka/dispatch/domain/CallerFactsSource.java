/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import java.util.UUID;

/**
 * Where the facts of a call come from, the part a build replaces beside the
 * read filter (REA-0027 D26; REA-0026 D26).
 *
 * <p>The community build carries {@link CommunityCallerFactsSource}, which
 * answers the subject of the caller and the names of the permissions it
 * holds. An enterprise build replaces it by a CDI alternative with a priority
 * (ADR-0018/C5), so the filter reads no identity of its own and no second
 * mapping of roles to rights comes about.
 *
 * <p>A call asks it at most once, and only where the call asks the read
 * filter: for the first value a read answers, or for the first field a
 * listing names. An answer that is absent or names another subject than the
 * caller's is a defect of the build, and the call fails as an unexpected
 * failure that carries none of the answer.
 */
public interface CallerFactsSource {

    /**
     * The facts of a call.
     *
     * @param caller  the caller, as the service resolved it from the verified token
     * @param scopeId the scope the call addresses, as the directory resolved it
     * @param scope   the name of that scope, as the address of the call names it
     * @return the facts of the call, with the subject of {@code caller}; never {@code null}
     */
    CallerFacts facts(Actor caller, UUID scopeId, String scope);
}
