/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.surface.InstanceWire;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import ai.kumbuka.dispatch.tenancy.TenantContext;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.assertj.core.api.ThrowableAssert;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

/**
 * Under the service role and a bound tenant, the task kernel neither sees nor
 * writes a task of another tenant at the same address.
 *
 * <p>Runs on the store line (the tables of {@code db/store}) against the
 * substrate database, whose runtime connection is the service role with its
 * enumerated grants and no BYPASSRLS. As the tenancy tests of the store line
 * stage them ({@code tenancy/*TenancyIT}), the two tenants are fresh, share
 * the scope id and the selector name, and each plants its version of the
 * selector by SQL; every row this test then judges is written through the
 * kernel under the tenant it binds. So every address of one tenant also
 * exists, or comes to exist, in the other: nothing but the tenant keeps them
 * apart.
 *
 * <p>Tenant A creates and sends a task, the first of the first instance of
 * the selector. Bound to tenant B, every call of the kernel on that address
 * -- the standing of the task, its head and its text, the holding, the
 * transitions, the update and the send of a draft -- answers {@code
 * NOT_FOUND}, and a listing of the selector lists nothing; B's own first task
 * then takes the very same address, and is B's to hold. A's task stands as A
 * wrote it, one act and its commission, read under A and by SQL. Whether the
 * isolation is the discriminator's or the row-level security's, each with its
 * red state, is the tenancy tests' of each table ({@code DraftTenancyIT},
 * {@code HoldingTenancyIT}, {@code TransitionTenancyIT}, {@code ReadTenancyIT}).
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class TaskTenancyIT {

    private static final String SCOPE = "probe";
    private static final String SELECTOR = "sprint";
    private static final String A_TITLE = "zz-tenant-a-title";
    private static final String A_TEXT = "zz-tenant-a-text";

    private static final Actor COMMISSIONER = new Actor("tenancy-commissioner",
        DispatchPermission.TASK_COMMISSION, DispatchPermission.INSTANCE_START,
        DispatchPermission.INSTANCE_READ, DispatchPermission.TASK_WITHDRAW);
    private static final Actor EXECUTOR = new Actor("tenancy-executor",
        DispatchPermission.TASK_EXECUTE, DispatchPermission.INSTANCE_READ);

    @Inject TaskService tasks;
    @Inject HoldingService holdings;
    @Inject TransitionService transitions;
    @Inject ReadService reads;
    @Inject QueryService listings;
    @Inject TenantContext tenantContext;

    private final UUID scope = UUID.randomUUID();

    @Test
    void a_bound_tenant_neither_sees_nor_writes_another_tenants_task() throws Exception {
        UUID tenantA = UUID.randomUUID();
        UUID tenantB = UUID.randomUUID();
        plant(tenantA);
        plant(tenantB);

        TaskView ofA;
        try (AutoCloseable ignored = tenantContext.bind(tenantA)) {
            ofA = sent(A_TITLE, A_TEXT);
        }
        TaskAddress sameAddress = ofA.address();
        String token = ofA.conflictToken();
        Map<String, Long> rowsOfA = rowsOf(tenantA);

        try (AutoCloseable ignored = tenantContext.bind(tenantB)) {
            assertThat(holdings.standing(EXECUTOR, sameAddress, scope))
                .as("B is told no task stands at A's address").isEmpty();
            assertAbsent(() -> reads.task(COMMISSIONER, sameAddress, scope));
            assertAbsent(() -> reads.taskText(COMMISSIONER, sameAddress, scope, TextPart.DISPATCH));
            assertAbsent(() -> holdings.claim(EXECUTOR, sameAddress, scope,
                new HoldingService.Claim(null, IdempotencyKey.NONE), executing()));
            assertAbsent(() -> transitions.reject(EXECUTOR, sameAddress, scope,
                new TransitionService.Reject(token, "not ours"), executing()));
            assertAbsent(() -> transitions.withdraw(COMMISSIONER, sameAddress, scope,
                new TransitionService.Withdraw(token, null),
                provenance(COMMISSIONER, DispatchPermission.TASK_WITHDRAW)));
            assertAbsent(() -> tasks.update(COMMISSIONER, sameAddress, scope,
                new TaskService.Update(token, "zz-tenant-b-title", null, null, null, null, null,
                    null, null, Set.of())));
            assertAbsent(() -> tasks.send(COMMISSIONER, sameAddress, scope, token,
                commissioning()));
            assertThat(listings.query(COMMISSIONER, SCOPE, scope, SELECTOR, new Listing.Query(
                    Listing.Listed.TASK, Listing.TaskFilter.none(), Listing.InstanceFilter.none(),
                    PageRequest.first(), null)).objects())
                .as("a listing of B's selector lists nothing of A's").isEmpty();
            assertThat(rowsOf(tenantB)).as("and nothing of B's was written by the refusals")
                .containsEntry("task", 0L).containsEntry("act", 0L);

            TaskView own = sent("zz-tenant-b-title", "zz-tenant-b-text");
            assertThat(own.address())
                .as("B numbers in its own selector: the very same address as A's task")
                .isEqualTo(sameAddress);
            TaskView held = holdings.claim(EXECUTOR, own.address(), scope,
                new HoldingService.Claim(Duration.ofMinutes(5), IdempotencyKey.NONE),
                executing());
            assertThat(held.state()).as("and B's task is B's to hold").isEqualTo("active");
        }

        assertThat(rowsOf(tenantA))
            .as("A's rows stand as A wrote them: no call under B wrote one of them")
            .isEqualTo(rowsOfA);
        assertThat(InstanceWire.rows("SELECT t.state FROM dispatch.task t JOIN "
                + "dispatch.instance i ON i.id = t.instance_id WHERE t.tenant_id = ? "
                + "AND t.scope_id = ?", tenantA, scope))
            .as("A's task is open, as A sent it").containsExactly(Map.of("state", "open"));
        try (AutoCloseable ignored = tenantContext.bind(tenantA)) {
            assertThat(reads.task(COMMISSIONER, sameAddress, scope).title())
                .as("and under A, A's task reads as A's").isEqualTo(A_TITLE);
            assertThat(reads.taskText(COMMISSIONER, sameAddress, scope, TextPart.DISPATCH).entries())
                .extracting(TextView.Entry::text).as("with A's commission").contains(A_TEXT);
        }
    }

    // -----------------------------------------------------------------------

    /** A selector of the name both tenants share, with one activity, planted under a tenant. */
    private void plant(UUID tenant) {
        DefinitionFixture plant = new DefinitionFixture(tenant, scope);
        long version = plant.version(plant.selector(SELECTOR), 1, "active", true, false, false);
        plant.activity(version, "review", false, false, false, "text", false);
    }

    /** The first task of a new instance, created in the short form and sent, under the bound tenant. */
    private TaskView sent(String title, String text) {
        TaskView draft = tasks.create(COMMISSIONER, SCOPE, scope, SELECTOR,
            new TaskService.Create(null, new TaskService.Drafting(title, null, null, null,
                List.of(), null, text), null, List.of(), IdempotencyKey.NONE), commissioning());
        return tasks.send(COMMISSIONER, draft.address(), scope, draft.conflictToken(),
            commissioning());
    }

    /** How many rows of the task, its acts, its commission and its instance a tenant holds here. */
    private Map<String, Long> rowsOf(UUID tenant) {
        return Map.of(
            "task", count("task", tenant),
            "act", count("act", tenant),
            "commission", count("commission", tenant),
            "content", count("content", tenant),
            "instance", count("instance", tenant),
            "holding", count("holding", tenant));
    }

    private long count(String table, UUID tenant) {
        return InstanceWire.single("SELECT count(*) FROM dispatch." + table
            + " WHERE tenant_id = ? AND scope_id = ?", tenant, scope);
    }

    private static Provenance commissioning() {
        return provenance(COMMISSIONER, DispatchPermission.TASK_COMMISSION);
    }

    private static Provenance executing() {
        return provenance(EXECUTOR, DispatchPermission.TASK_EXECUTE);
    }

    private static Provenance provenance(Actor actor, DispatchPermission permission) {
        return new Provenance(actor.subject(), null, permission, Provenance.Path.INTERFACE, null);
    }

    private static void assertAbsent(ThrowableAssert.ThrowingCallable call) {
        DispatchException refused = catchThrowableOfType(DispatchException.class, call);
        assertThat(refused).as("the call under B is refused").isNotNull();
        assertThat(refused.reason()).as("as nothing at that address")
            .isEqualTo(DispatchException.Reason.NOT_FOUND);
    }
}
