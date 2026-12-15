/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Which permissions are read permissions, and when a caller holds read
 * permissions only (C8.7, the row {@code SCOPE_READ_ONLY}).
 *
 * <p>The expectation is the catalogue's reads by name, {@code
 * dispatch.instance.read} and the three reads beside it, written here and not
 * read from the enumeration.
 */
class ActorTest {

    private static final List<String> READS = List.of("dispatch.instance.read",
        "dispatch.instance.read-free-fields", "dispatch.instance.read-text",
        "dispatch.instance.read-text-own");

    @Test
    void the_read_permissions_are_the_four_reads_of_the_catalogue() {
        assertThat(Arrays.stream(DispatchPermission.values())
                .filter(DispatchPermission::reads).map(DispatchPermission::wireName))
            .containsExactlyInAnyOrderElementsOf(READS);
    }

    @Test
    void a_caller_holding_reads_alone_reads_only_and_one_more_permission_ends_it() {
        assertThat(new Actor("a-reader", DispatchPermission.INSTANCE_READ,
            DispatchPermission.INSTANCE_READ_FREE_FIELDS).readsOnly()).isTrue();
        assertThat(new Actor("an-executor", DispatchPermission.INSTANCE_READ,
            DispatchPermission.TASK_EXECUTE).readsOnly())
            .as("a caller holding any permission beside the reads holds no read permissions "
                + "only, and is refused ROLE_INSUFFICIENT where it lacks one")
            .isFalse();
    }
}
