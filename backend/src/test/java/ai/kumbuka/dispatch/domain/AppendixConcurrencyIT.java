/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.surface.InstanceWire;
import ai.kumbuka.dispatch.surface.TaskWire;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import ai.kumbuka.dispatch.tenancy.TenantContext;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Two appendices to one task at once take the ordinals n and n + 1, and never
 * the same one (REA-0010 D46, C11.1).
 *
 * <p>The ordinal is read under the lock of the task's row, taken after its
 * instance's and refreshed under it, and written in the transaction that holds
 * it. The case makes the two writers overlap for real, as {@code
 * ConcurrentWriteIT} does: the first holds its locks in an open transaction
 * while the second is started, and the database is asked whether the second
 * waits on the first ({@link LockWaits}) before the first commits. The red
 * state is the count the lock replaces: while the first is open, the highest
 * ordinal read without the lock still says the task has none, so a writer
 * that counted there would take the first's ordinal as well; the store's key
 * on the ordinal per task refuses such a second row (StoreLineV8IT).
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class AppendixConcurrencyIT {

    private static final Actor CONSOLE = new Actor(InstanceWire.SUBJECT,
        DispatchPermission.TASK_COMMISSION, DispatchPermission.INSTANCE_START,
        DispatchPermission.TASK_APPENDIX_ATTACH);
    private static final Provenance COMMISSION = new Provenance(InstanceWire.SUBJECT, null,
        DispatchPermission.TASK_COMMISSION, Provenance.Path.INTERFACE, null);
    private static final Provenance APPEND = new Provenance(InstanceWire.SUBJECT, null,
        DispatchPermission.TASK_APPENDIX_ATTACH, Provenance.Path.INTERFACE, null);

    @Inject TaskService tasks;
    @Inject InstanceService instances;
    @Inject AppendixService appendices;
    @Inject TenantContext tenantContext;
    @Inject EntityManager em;

    @Test
    void two_appendices_at_once_take_n_and_n_plus_one() throws Exception {
        TaskView sent = sent("appenders");
        long task = sent.id();

        Overlap overlap = new Overlap.Stage(em, tenantContext, InstanceWire.TENANT).run(() -> {
            Appended first = append(sent, "zz-the-first");
            assertThat(InstanceWire.single("SELECT coalesce(max(ordinal), 0) + 1 "
                    + "FROM dispatch.appendix WHERE task_id = ?", task))
                .as("RED STATE, observed: while the first writer is open, a count without the "
                    + "lock still finds no appendix, so a writer counting there would take the "
                    + "first's ordinal too")
                .isEqualTo(first.ordinal());
            return first;
        }, () -> append(sent, "zz-the-second"));

        assertThat(overlap.waited()).as("the second writer waited on the first's lock").isTrue();
        assertThat(((Appended) overlap.first()).ordinal()).isEqualTo(1L);
        assertThat(overlap.second()).as("the second appended after the first, at the next")
            .isInstanceOfSatisfying(Appended.class, second ->
                assertThat(second.ordinal()).isEqualTo(2L));
        assertThat(InstanceWire.rows("SELECT ordinal, title FROM dispatch.appendix "
                + "WHERE task_id = ? ORDER BY ordinal", task))
            .as("two rows, one ordinal each, no collision")
            .containsExactly(Map.of("ordinal", 1L, "title", "zz-the-first"),
                Map.of("ordinal", 2L, "title", "zz-the-second"));
        assertThat(InstanceWire.single("SELECT count(*) FROM dispatch.act WHERE task_id = ? "
                + "AND kind = 'appendix_attach'", task))
            .as("and one act each").isEqualTo(2L);
    }

    // -----------------------------------------------------------------------

    /** A task created and sent by the console in an instance of a planted selector. */
    private TaskView sent(String prefix) {
        String selector = TaskWire.plant(prefix, "review").selector();
        InstanceAddress instance = instances.start(CONSOLE, InstanceWire.SLUG, InstanceWire.SCOPE,
            selector, new InstanceService.Start("an instance", null, null, List.of(), List.of(),
                Map.of()), new Provenance(InstanceWire.SUBJECT, null,
                DispatchPermission.INSTANCE_START, Provenance.Path.INTERFACE, null)).address();
        TaskView draft = tasks.create(CONSOLE, InstanceWire.SLUG, InstanceWire.SCOPE, selector,
            new TaskService.Create(instance, new TaskService.Drafting("a title", null, "review",
                null, List.of(), null, null), null, List.of(), IdempotencyKey.NONE), COMMISSION);
        return tasks.send(CONSOLE, draft.address(), InstanceWire.SCOPE, draft.conflictToken(),
            COMMISSION);
    }

    private Appended append(TaskView task, String title) {
        return appendices.attach(CONSOLE, task.address(), InstanceWire.SCOPE,
            new AppendixService.Attach(IdempotencyKey.NONE, title, "zz-a-body"), APPEND);
    }
}
