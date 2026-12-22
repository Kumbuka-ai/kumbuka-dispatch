/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import io.quarkus.test.junit.QuarkusTestProfile;

import java.util.Set;

/**
 * The profile that enables the doubles of the read filter and of the source
 * of the facts of a call, {@link ReplacedReadFilter} and {@link
 * ReplacedCallerFactsSource}, in place of the community defaults (REA-0027
 * D26; REA-0026 D26).
 */
public class ReadFilterSeamProfile implements QuarkusTestProfile {

    @Override
    public Set<Class<?>> getEnabledAlternatives() {
        return Set.of(ReplacedReadFilter.class, ReplacedCallerFactsSource.class);
    }
}
