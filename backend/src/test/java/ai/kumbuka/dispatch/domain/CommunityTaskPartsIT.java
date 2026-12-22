/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.platform.PlatformFixture;
import ai.kumbuka.dispatch.surface.InstanceWire;
import ai.kumbuka.dispatch.surface.Mcp;
import ai.kumbuka.dispatch.surface.ReadWire;
import ai.kumbuka.dispatch.surface.SurfaceFixture;
import ai.kumbuka.dispatch.surface.TaskWire;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.arc.ClientProxy;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestIdentityAssociation;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * R6 of the two parts a build replaces at a task, in the community build
 * (REA-0029 D12): where no profile enables an alternative, the parts injected
 * are {@link CommunityTaskVisibility} and {@link CommunityTakeUpAdmission},
 * every task is listed, read and taken up as before, and no act {@code
 * take_up_refused} is written. That both defaults are asked is held by {@code
 * CommunityTaskPartsModuleTest}, which counts their calls; the answers of the
 * community build are held unchanged by the tests of each call, which this
 * change leaves as they were.
 *
 * <p>Green from the first commit of the change, and so by its reason: the two
 * defaults exist before they are asked, and before they are asked every task
 * is seen and every take-up admitted, as after. Its red state is the profile
 * that enables the doubles, which {@code TaskVisibilitySeamIT} finds.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class CommunityTaskPartsIT {

    @Inject TestIdentityAssociation identity;
    @Inject TaskVisibility visibility;
    @Inject TakeUpAdmission admission;

    @BeforeEach
    void stage() {
        PlatformFixture.grantDirectoryAccess();
        ReadWire.stage();
    }

    @Test
    void the_parts_injected_are_the_two_community_defaults() {
        assertThat(List.of(ClientProxy.unwrap(visibility).getClass(),
                ClientProxy.unwrap(admission).getClass()))
            .as("the ordinary build carries the community defaults, and no double")
            .containsExactly(CommunityTaskVisibility.class, CommunityTakeUpAdmission.class);
    }

    @Test
    void every_task_is_listed_read_and_taken_up_and_no_take_up_is_refused() {
        SurfaceFixture.asConsole(identity);
        String selector = TaskWire.plant("community-parts", "review").selector();
        String instance = TaskWire.started(selector);
        String task = String.valueOf(ReadWire.sent(selector, instance, Map.of("title", "a task"))
            .get(InstanceWire.ADDRESS));

        SurfaceFixture.asExecutor(identity);
        Map<String, Object> claimed = InstanceWire.answer(Mcp.call("dispatch_claim",
            Map.of(InstanceWire.ADDRESS, task)));
        assertThat(claimed.get("receipt")).as("the claim is taken").isNotNull();

        SurfaceFixture.asConsole(identity);
        assertThat(ReadWire.fields(ReadWire.head(task))).containsEntry(InstanceWire.STATE,
            "active");
        Map<String, Object> page = InstanceWire.answer(Mcp.call("dispatch_query",
            Map.of("scope", InstanceWire.SLUG, "selector", selector, "object", "task")));
        assertThat(page.get("objects")).asList().hasSize(1);
        assertThat(InstanceWire.single("SELECT count(*) FROM dispatch.act WHERE instance_id = ? "
                + "AND kind = 'take_up_refused'", InstanceWire.instanceId(instance)))
            .as("the community build never writes the act").isZero();
    }
}
