/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The start-up check of a permission a build checks without a call of its own
 * (REA-0027 D29 (2)), observed refusing: such a permission is held as the
 * permission of a call a build adds is (REA-0029 D15 (2)), not blank and not a
 * member of the core's catalogue, which the core's own source would grant.
 *
 * <p>The check takes the names, as {@code requireServable} hands them over
 * from the bean of D23 before its other checks; the names are this test's
 * own, and the colliding one is written out as the wire name of a member of
 * the core's catalogue. That the declaration carries such a permission is
 * {@code CoreStepSeamIT}'s.
 */
class DeclaredPermissionsGuardTest {

    @Test
    void a_permission_of_the_core_catalogue_refuses_the_start() {
        assertThatThrownBy(() -> SurfaceDeclaration.requireOwnPermissions(
                List.of("example.field.read", "dispatch.instance.read")))
            .as("RED STATE, observed: a permission the core's own source would grant refuses "
                + "the start, and is named")
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("'dispatch.instance.read'");
    }

    @Test
    void a_blank_permission_refuses_the_start() {
        for (String blank : List.of("", "  ")) {
            assertThatThrownBy(() -> SurfaceDeclaration.requireOwnPermissions(List.of(blank)))
                .as("a permission without a name: '%s'", blank)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("'" + blank + "'");
        }
    }

    @Test
    void a_permission_of_its_own_starts() {
        assertThatCode(() -> SurfaceDeclaration.requireOwnPermissions(
                List.of("example.field.read")))
            .as("only the name differs from the two refusals above")
            .doesNotThrowAnyException();
        assertThatCode(() -> SurfaceDeclaration.requireOwnPermissions(List.of()))
            .as("and the community build names none")
            .doesNotThrowAnyException();
    }
}
