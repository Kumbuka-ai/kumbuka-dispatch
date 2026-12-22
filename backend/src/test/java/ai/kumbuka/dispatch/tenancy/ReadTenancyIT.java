/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.tenancy;

import ai.kumbuka.dispatch.domain.Actor;
import ai.kumbuka.dispatch.domain.DefinitionFixture;
import ai.kumbuka.dispatch.domain.DeliveryCall;
import ai.kumbuka.dispatch.domain.DeliveryService;
import ai.kumbuka.dispatch.domain.DispatchException;
import ai.kumbuka.dispatch.domain.DispatchPermission;
import ai.kumbuka.dispatch.domain.HoldingService;
import ai.kumbuka.dispatch.domain.IdempotencyKey;
import ai.kumbuka.dispatch.domain.InstanceAddress;
import ai.kumbuka.dispatch.domain.InstanceHeadView;
import ai.kumbuka.dispatch.domain.InstanceService;
import ai.kumbuka.dispatch.domain.InstanceView;
import ai.kumbuka.dispatch.domain.PageRequest;
import ai.kumbuka.dispatch.domain.Provenance;
import ai.kumbuka.dispatch.domain.ReadService;
import ai.kumbuka.dispatch.domain.TaskAddress;
import ai.kumbuka.dispatch.domain.TaskHeadView;
import ai.kumbuka.dispatch.domain.TaskService;
import ai.kumbuka.dispatch.domain.TaskView;
import ai.kumbuka.dispatch.domain.TextPart;
import ai.kumbuka.dispatch.domain.TextView;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.assertj.core.api.AbstractLongAssert;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The five reads, {@code read}, {@code read_text}, {@code read_own_text},
 * {@code read_free_fields} and {@code read_trace}, answer an object of the
 * caller's tenant and never one of another tenant at the same address: it is
 * neither read nor counted, by each of the two layers on its own, each with
 * the red state observed on every build (the form of {@code
 * DeliveryTenancyIT}).
 *
 * <p>Both tenants start instance 1 under the same scope id and the same
 * selector name, through the kernel, with a title, an input text and a
 * trigger, and create in it task 1.1 with a title, a criterion, a text and
 * free fields; an executor claims it and delivers it with a return, an
 * evidence and free fields, a confirmer sends it back, the executor delivers
 * again, and the confirmer accepts. Every text, title and document carries
 * the marker of its tenant, so an answer names whose rows it was made of.
 * Tenant B alone starts instance 2 besides, with task 2.1. Nothing but the
 * tenant keeps the two apart.
 *
 * <ul>
 *   <li><b>The discriminator.</b> With the row-level security of every table
 *       the reads read taken out of force, the reads bound to tenant A answer
 *       A's task and A's instance, with A's texts, A's documents and A's acts
 *       counted, and nothing of B's; the address only B holds is not found.
 *       The red state: in the same state, a statement past the discriminator,
 *       under the service role bound to A, reads B's rows in every one of
 *       those tables.</li>
 *   <li><b>The row-level security, with the discriminator bypassed.</b> Raw
 *       JDBC under the service role bound to A reads A's rows of those tables
 *       and none of B's. The red state: with their security taken out of
 *       force, the same statements read B's rows.</li>
 * </ul>
 *
 * <p>Every removal is made by the tables' owner and put back in a {@code
 * finally}, and the green state after it shows the removal was the cause.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class ReadTenancyIT {

    /** Every table the reads read rows of a task or an instance from. */
    private static final List<String> READ = List.of("instance", "task", "act", "content",
        "free_fields", "holding", "lease", "delivery", "external_reference",
        "instance_field_value", "field_value", "commission", "commission_criterion");

    private static final String MARK_A = "zz-tenant-a";
    private static final String MARK_B = "zz-tenant-b";

    /** The scope's name the addresses carry. */
    private static final String SCOPE_NAME = "probe";

    /** The key of every document of free fields planted. */
    private static final String KEY = "k";

    /** Instance 1 and task 1.1, which both tenants hold. */
    private static final InstanceAddress INSTANCE = new InstanceAddress(SCOPE_NAME,
        TenantTasks.SELECTOR, 1);
    private static final TaskAddress TASK = new TaskAddress(INSTANCE, 1);

    /** Instance 2 and task 2.1, which only tenant B holds. */
    private static final InstanceAddress ONLY_B = new InstanceAddress(SCOPE_NAME,
        TenantTasks.SELECTOR, 2);
    private static final TaskAddress ONLY_B_TASK = new TaskAddress(ONLY_B, 1);

    private static final String HOLDER = "tenancy-holder";
    private static final Actor EXECUTOR = new Actor(HOLDER, DispatchPermission.TASK_EXECUTE);
    private static final Provenance EXECUTING = new Provenance(HOLDER, null,
        DispatchPermission.TASK_EXECUTE, Provenance.Path.INTERFACE, null);
    private static final String CONFIRMER_SUBJECT = "tenancy-confirmer";
    private static final Actor CONFIRMER = new Actor(CONFIRMER_SUBJECT,
        DispatchPermission.TASK_CONFIRM);
    private static final Provenance CONFIRMING = new Provenance(CONFIRMER_SUBJECT, null,
        DispatchPermission.TASK_CONFIRM, Provenance.Path.INTERFACE, null);

    /** A caller of the reads that may read every text and every document. */
    private static final Actor READER = new Actor("tenancy-reader",
        DispatchPermission.INSTANCE_READ, DispatchPermission.INSTANCE_READ_TEXT,
        DispatchPermission.INSTANCE_READ_FREE_FIELDS);

    /** The identity that sent the commission, reading its own texts. */
    private static final Actor COMMISSIONER = new Actor(TenantTasks.ACTOR.subject(),
        DispatchPermission.INSTANCE_READ_TEXT_OWN);

    @Inject InstanceService instances;
    @Inject TaskService tasks;
    @Inject HoldingService holdings;
    @Inject DeliveryService deliveries;
    @Inject ReadService reads;
    @Inject TenantContext tenantContext;

    private final UUID scope = UUID.randomUUID();
    private UUID tenantA;
    private UUID tenantB;

    /** Fresh tenants, so no count depends on another test. */
    @BeforeEach
    void plant() throws Exception {
        tenantA = UUID.randomUUID();
        tenantB = UUID.randomUUID();
        accepted(tenantA, MARK_A);
        accepted(tenantB, MARK_B);
        onlyOfB();
    }

    @Test
    void the_discriminator_alone_answers_every_read_with_the_tenants_own_object()
            throws Exception {
        try (Connection c = Db.asService()) {
            try {
                security(c, false);
                answersA();
                notFoundForA();

                Db.bindTenant(c, tenantA);
                eachTable(c, tenantB, true, "RED STATE, observed: in the same state, a statement "
                    + "past the discriminator under the service role bound to A reads B's rows "
                    + "of %s, so the answers above were the discriminator's");
                c.rollback();
            } finally {
                security(c, true);
            }
            Db.bindTenant(c, tenantA);
            eachTable(c, tenantB, false,
                "and restored: past the discriminator, the security of %s holds again");
            c.rollback();
        }
        answersA();
    }

    @Test
    void the_row_level_security_alone_keeps_another_tenants_rows_of_a_read_unread()
            throws SQLException {
        try (Connection c = Db.asService()) {
            Db.bindTenant(c, tenantA);
            eachTable(c, tenantA, true, "A reads its own rows of %s past the discriminator");
            eachTable(c, tenantB, false, "and none of B's rows of %s");
            c.rollback();

            try {
                security(c, false);
                Db.bindTenant(c, tenantA);
                eachTable(c, tenantB, true, "RED STATE, observed: with the security of %s out "
                    + "of force, the service role bound to A reads B's rows");
                c.rollback();
            } finally {
                security(c, true);
            }
            Db.bindTenant(c, tenantA);
            eachTable(c, tenantB, false, "and restored: the isolation of %s is back");
            c.rollback();
        }
    }

    @Test
    void an_address_only_another_tenant_holds_is_not_found_by_any_read() {
        notFoundForA();
    }

    // -----------------------------------------------------------------------

    /**
     * Every read bound to tenant A answers A's object at the address both
     * tenants hold, and no text, title or document of B's.
     */
    private void answersA() throws Exception {
        TaskHeadView task = asA(() -> reads.task(READER, TASK, scope));
        assertThat(task.title()).as("read of the task answers A's title").isEqualTo(MARK_A);
        assertThat(task.toString()).as("and nothing of B's").doesNotContain(MARK_B);

        InstanceHeadView instance = asA(() -> reads.instance(READER, INSTANCE, scope));
        assertThat(instance.view().title()).as("read of the instance answers A's title")
            .isEqualTo(MARK_A);
        assertThat(instance.trigger()).as("and A's trigger").startsWith(MARK_A);
        assertThat(instance.toString()).as("and nothing of B's").doesNotContain(MARK_B);

        for (TextPart part : List.of(TextPart.DISPATCH, TextPart.RETURN, TextPart.INPUT)) {
            textOfA("read_text of the task, " + part,
                asA(() -> reads.taskText(READER, TASK, scope, part)));
        }
        textOfA("read_own_text of the task by its commissioner",
            asA(() -> reads.ownTaskText(COMMISSIONER, TASK, scope, TextPart.RETURN)));
        textOfA("read_text of the instance",
            asA(() -> reads.instanceText(INSTANCE, scope, TextPart.INPUT)));

        Map<String, Map<String, Object>> taskFields = asA(() -> reads.taskFreeFields(READER,
            TASK, scope)).documents();
        assertThat(taskFields).as("read_free_fields of the task answers A's documents")
            .containsOnlyKeys("commission", "return")
            .allSatisfy((name, document) -> assertThat(document).containsEntry(KEY, MARK_A));
        InstanceView instanceFields = asA(() -> reads.instanceFreeFields(READER, INSTANCE,
            scope)).object();
        assertThat(instanceFields.title()).as("read_free_fields of the instance answers A's")
            .isEqualTo(MARK_A);

        long own = actsOfInstanceOne(tenantA);
        assertThat(actsOfInstanceOne(tenantB)).as("B's instance 1 has acts that could be counted")
            .isPositive();
        assertThat((long) asA(() -> reads.trace(READER, INSTANCE, scope, PageRequest.first()))
                .objects().size())
            .as("read_trace counts A's acts of the instance and none of B's")
            .isEqualTo(own)
            .isPositive();
    }

    /** Every read bound to tenant A of the address only B holds is not found. */
    private void notFoundForA() {
        Map<String, Callable<?>> calls = new LinkedHashMap<>();
        calls.put("read of the task", () -> reads.task(READER, ONLY_B_TASK, scope));
        calls.put("read of the instance", () -> reads.instance(READER, ONLY_B, scope));
        calls.put("read_text of the task", () -> reads.taskText(READER, ONLY_B_TASK, scope,
            TextPart.DISPATCH));
        calls.put("read_own_text of the task", () -> reads.ownTaskText(COMMISSIONER, ONLY_B_TASK,
            scope, TextPart.DISPATCH));
        calls.put("read_text of the instance", () -> reads.instanceText(ONLY_B, scope,
            TextPart.INPUT));
        calls.put("read_free_fields of the task", () -> reads.taskFreeFields(READER, ONLY_B_TASK,
            scope));
        calls.put("read_free_fields of the instance", () -> reads.instanceFreeFields(READER,
            ONLY_B, scope));
        calls.put("read_trace", () -> reads.trace(READER, ONLY_B, scope, PageRequest.first()));
        calls.forEach((read, call) -> assertThatThrownBy(() -> asA(call))
            .as("%s of an address only B holds, bound to A", read)
            .satisfies(thrown -> assertThat(refusal(thrown).reason())
                .isEqualTo(DispatchException.Reason.NOT_FOUND)));
    }

    /** A part of the texts read: present, and every text of it A's. */
    private static void textOfA(String read, TextView text) {
        assertThat(text.entries()).as("%s answers A's texts", read)
            .isNotEmpty()
            .allSatisfy(entry -> assertThat(entry.text()).startsWith(MARK_A));
    }

    /** A call of the reads bound to tenant A, in a transaction of its own. */
    private <T> T asA(Callable<T> call) throws Exception {
        try (AutoCloseable ignored = tenantContext.bind(tenantA)) {
            return QuarkusTransaction.requiringNew().call(call);
        }
    }

    /** The refusal of the domain a call threw, however the transaction carried it. */
    private static DispatchException refusal(Throwable thrown) {
        Throwable cause = thrown;
        while (cause != null && !(cause instanceof DispatchException)) {
            cause = cause.getCause();
        }
        assertThat(cause).as("a refusal of the domain").isInstanceOf(DispatchException.class);
        return (DispatchException) cause;
    }

    /**
     * Under the tenant: a version whose activity names a result contract of
     * one number; instance 1 started with a title, an input and a trigger;
     * and task 1.1 of it created, sent, claimed, delivered, sent back,
     * delivered again and accepted, every text marked with the tenant.
     */
    private void accepted(UUID tenant, String mark) throws Exception {
        DefinitionFixture plant = new DefinitionFixture(tenant, scope);
        long version = plant.version(plant.selector(TenantTasks.SELECTOR), 1, "active", true,
            false, false);
        long amount = plant.field(version, "amount", "number", null);
        long review = plant.activity(version, "review", false, false, false, "text", false);
        plant.resultField(version, review, amount, false);
        try (AutoCloseable ignored = tenantContext.bind(tenant)) {
            assertThat(started(mark)).as("both tenants hold instance 1").isEqualTo(INSTANCE);
            TaskView draft = tasks.create(TenantTasks.ACTOR, SCOPE_NAME, scope,
                TenantTasks.SELECTOR, new TaskService.Create(INSTANCE, new TaskService.Drafting(
                    mark, "code", null, null, List.of(mark + " criterion"), Map.of(KEY, mark),
                    mark + " commission"), null, List.of(), IdempotencyKey.NONE),
                TenantTasks.PROVENANCE);
            assertThat(draft.address()).as("both tenants hold task 1.1").isEqualTo(TASK);
            TaskView sent = tasks.send(TenantTasks.ACTOR, draft.address(), scope,
                draft.conflictToken(), TenantTasks.PROVENANCE);
            TaskView claimed = holdings.claim(EXECUTOR, sent.address(), scope,
                new HoldingService.Claim(null, IdempotencyKey.NONE), EXECUTING);
            String receipt = claimed.standing().receipt();
            TaskView delivered = deliver(claimed, receipt, claimed.conflictToken(), mark);
            TaskView reworked = deliveries.rework(CONFIRMER, claimed.address(), scope,
                new DeliveryCall.Rework(delivered.conflictToken(), mark + " again"), CONFIRMING);
            TaskView again = deliver(claimed, receipt, reworked.conflictToken(), mark);
            deliveries.accept(CONFIRMER, claimed.address(), scope,
                new DeliveryCall.Accept(again.conflictToken()), CONFIRMING);
        }
    }

    /** Under tenant B alone: instance 2 and its task 2.1, a draft. */
    private void onlyOfB() throws Exception {
        try (AutoCloseable ignored = tenantContext.bind(tenantB)) {
            assertThat(started(MARK_B)).as("only B holds instance 2").isEqualTo(ONLY_B);
            TaskView draft = tasks.create(TenantTasks.ACTOR, SCOPE_NAME, scope,
                TenantTasks.SELECTOR, new TaskService.Create(ONLY_B, new TaskService.Drafting(
                    MARK_B, "code", null, null, List.of(), Map.of(KEY, MARK_B), MARK_B), null,
                    List.of(), IdempotencyKey.NONE), TenantTasks.PROVENANCE);
            assertThat(draft.address()).as("only B holds task 2.1").isEqualTo(ONLY_B_TASK);
        }
    }

    /** An instance started under the bound tenant, its texts marked; answers its address. */
    private InstanceAddress started(String mark) {
        return instances.start(TenantTasks.ACTOR, SCOPE_NAME, scope, TenantTasks.SELECTOR,
            new InstanceService.Start(mark, mark + " input", mark + " trigger", List.of(),
                List.of(), Map.of()), TenantTasks.PROVENANCE).address();
    }

    /** A delivery with a report and its evidence on every criterion, a value and free fields. */
    private TaskView deliver(TaskView task, String receipt, String token, String mark) {
        return deliveries.deliver(EXECUTOR, task.address(), scope, new DeliveryCall.Deliver(
            receipt, token, new DeliveryCall.Returned(mark + " return", null, null, null,
                (commission, required) -> commission.stream()
                    .map(criterion -> new DeliveryCall.Reported(criterion, "met",
                        mark + " evidence"))
                    .toList(),
                Map.of("amount", 3), Map.of(KEY, mark))), EXECUTING);
    }

    /** Puts the row-level security of every table read in force, or takes it out. */
    private static void security(Connection measuring, boolean inForce) throws SQLException {
        String how = inForce ? "ENABLE" : "DISABLE";
        for (String table : READ) {
            Db.switchPolicyAsOwner(measuring,
                "ALTER TABLE dispatch." + table + " " + how + " ROW LEVEL SECURITY");
        }
    }

    /** For every table read: the session sees rows of the tenant, or sees none. */
    private void eachTable(Connection c, UUID tenant, boolean seen, String why)
            throws SQLException {
        for (String table : READ) {
            AbstractLongAssert<?> rows = assertThat(count(c, table, tenant)).as(why, table);
            if (seen) {
                rows.isPositive();
            } else {
                rows.isZero();
            }
        }
    }

    /** The acts of a tenant's instance 1 in this test's scope, as the store holds them. */
    private long actsOfInstanceOne(UUID tenant) throws SQLException {
        try (Connection c = Db.asAdmin();
             PreparedStatement st = c.prepareStatement("SELECT count(*) FROM dispatch.act a "
                 + "JOIN dispatch.instance i ON i.id = a.instance_id "
                 + "WHERE a.tenant_id = ? AND a.scope_id = ? AND i.number = 1")) {
            return counted(st, tenant);
        }
    }

    /** The rows of one tenant in a table of this test's scope that the session sees. */
    private long count(Connection c, String table, UUID tenant) throws SQLException {
        try (PreparedStatement st = c.prepareStatement("SELECT count(*) FROM dispatch." + table
                + " WHERE tenant_id = ? AND scope_id = ?")) {
            return counted(st, tenant);
        }
    }

    private long counted(PreparedStatement st, UUID tenant) throws SQLException {
        st.setObject(1, tenant);
        st.setObject(2, scope);
        try (ResultSet rs = st.executeQuery()) {
            rs.next();
            return rs.getLong(1);
        }
    }
}
