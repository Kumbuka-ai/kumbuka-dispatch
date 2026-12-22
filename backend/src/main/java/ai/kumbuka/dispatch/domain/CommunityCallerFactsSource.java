/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import jakarta.enterprise.context.ApplicationScoped;

import java.util.UUID;
import java.util.stream.Collectors;

/**
 * The facts of a call in the community build: the subject of the caller and
 * the names of the permissions it holds, alike in every scope, since the
 * roles of the realm hold per tenant (REA-0027 D26).
 */
@ApplicationScoped
public class CommunityCallerFactsSource implements CallerFactsSource {

    @Override
    public CallerFacts facts(Actor caller, UUID scopeId, String scope) {
        return new CallerFacts(caller.subject(), caller.permissions().stream()
            .map(DispatchPermission::wireName)
            .collect(Collectors.toUnmodifiableSet()));
    }
}
