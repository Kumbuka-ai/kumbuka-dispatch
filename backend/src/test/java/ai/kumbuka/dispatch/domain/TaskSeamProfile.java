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
 * The profile that enables the two doubles of the parts a build replaces at a
 * task, {@link ReplacedTaskVisibility} and {@link ReplacedTakeUpAdmission}, in
 * place of the community defaults (REA-0029 D12; REA-0026 D26). Shared by the
 * build tests of the two parts, so the application starts once for them.
 */
public class TaskSeamProfile implements QuarkusTestProfile {

    @Override
    public Set<Class<?>> getEnabledAlternatives() {
        return Set.of(ReplacedTaskVisibility.class, ReplacedTakeUpAdmission.class);
    }
}
