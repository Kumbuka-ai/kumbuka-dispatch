/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.arc.ClientProxy;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The community build answers with its defaults (DEC-0060/C11; REA-0026 D26):
 * where no profile enables an alternative, the type check, the read filter
 * and the additional store the service is handed are the three community
 * defaults, and no double of the test tree.
 *
 * <p>The same check under the profile that enables the doubles finds the
 * doubles; that is its red state, observed on every build by {@code
 * ReplaceablePartsIT}.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class CommunityDefaultsIT {

    @Inject ControlFieldTypeCheck typeCheck;
    @Inject ControlFieldReadFilter readFilter;
    @Inject ControlFieldAdditionalStorage storage;

    @Test
    void the_parts_injected_are_the_three_community_defaults() {
        assertThat(List.of(ClientProxy.unwrap(typeCheck).getClass(),
                ClientProxy.unwrap(readFilter).getClass(),
                ClientProxy.unwrap(storage).getClass()))
            .as("the ordinary build carries the community defaults, and no double")
            .containsExactly(CommunityControlFieldTypeCheck.class,
                CommunityControlFieldReadFilter.class,
                CommunityControlFieldAdditionalStorage.class);
    }
}
