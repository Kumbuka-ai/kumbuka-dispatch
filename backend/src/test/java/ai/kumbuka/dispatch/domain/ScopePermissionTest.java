/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import io.quarkus.security.StringPermission;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A permission over a scope is its name and its scope: it admits the same
 * permission over the same scope and nothing else, so that a source of
 * permissions answers it by both.
 */
class ScopePermissionTest {

    private static final String COMMISSION = DispatchPermission.Name.TASK_COMMISSION;

    @Test
    void it_admits_its_own_name_over_its_own_scope_only() {
        ScopePermission granted = new ScopePermission(COMMISSION, "a-scope");

        assertThat(granted.implies(new ScopePermission(COMMISSION, "a-scope"))).isTrue();
        assertThat(granted.implies(new ScopePermission(COMMISSION, "another-scope")))
            .as("another scope").isFalse();
        assertThat(granted.implies(new ScopePermission(DispatchPermission.Name.TASK_EXECUTE,
            "a-scope"))).as("another permission").isFalse();
        assertThat(granted.implies(new StringPermission(COMMISSION)))
            .as("the permission without a scope").isFalse();
    }

    @Test
    void it_is_its_name_and_its_scope() {
        ScopePermission granted = new ScopePermission(COMMISSION, "a-scope");

        assertThat(granted.getName()).isEqualTo(COMMISSION);
        assertThat(granted.scope()).isEqualTo("a-scope");
        assertThat(granted.getActions()).isEmpty();
        assertThat(granted).isEqualTo(new ScopePermission(COMMISSION, "a-scope"))
            .hasSameHashCodeAs(new ScopePermission(COMMISSION, "a-scope"))
            .isNotEqualTo(new ScopePermission(COMMISSION, "another-scope"));
    }
}
