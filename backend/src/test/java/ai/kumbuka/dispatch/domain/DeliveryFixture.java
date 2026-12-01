/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.surface.InstanceWire;
import org.jspecify.annotations.Nullable;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static ai.kumbuka.dispatch.domain.HoldingFixture.COMMISSIONER;
import static ai.kumbuka.dispatch.domain.HoldingFixture.EXECUTOR;
import static ai.kumbuka.dispatch.domain.HoldingFixture.executing;
import static ai.kumbuka.dispatch.domain.HoldingFixture.provenance;

/**
 * What the integration tests of a delivery and its judgement share, beside
 * {@link HoldingFixture}: a version planted with a result contract, a task of
 * its activity created with criteria, sent and claimed through the kernel, the
 * caller who judges a delivery, and the return as the kernel takes it.
 *
 * <p>Every expectation stays with the test that uses this. The version is
 * planted row by row ({@link DefinitionFixture}): a start contract of the
 * optional number {@code amount}; the activity {@code review}, with the labels
 * {@code approved} and {@code declined} and a result contract of the required
 * number {@code amount} and the optional choice {@code priority} of {@code
 * low} and {@code high}; the label {@code version-label} of the version; and
 * the activity {@code other} with the label {@code foreign}. The control field
 * {@code internal} stands in no contract.
 */
final class DeliveryFixture {

    /** A caller who judges deliveries, and holds no other permission of a task. */
    static final Actor CONFIRMER = new Actor("confirmer-one", DispatchPermission.TASK_CONFIRM);

    static final String REVIEW = "review";
    static final String AMOUNT = "amount";
    static final String PRIORITY = "priority";

    private DeliveryFixture() {
    }

    /** The planted version: its selector, its version and its activity {@code review}. */
    record Planted(String selector, long version, long review) {
    }

    /** A task its holder holds: its address, the receipt and the token of the claim. */
    record Held(TaskAddress task, String receipt, String token) {
    }

    /**
     * A selector with an active seeded version as the class names it; what
     * the activity {@code review} requires of a delivery as given.
     */
    static Planted plant(String prefix, boolean verdictRequired, boolean outcomeRequired,
                         boolean criteriaRequired) {
        DefinitionFixture plant = new DefinitionFixture(InstanceWire.TENANT, InstanceWire.SCOPE);
        String name = prefix + "-" + InstanceWire.suffix();
        long version = plant.version(plant.selector(name), 1, "active", true, false, false);
        long levels = plant.enumeration(version, "level", List.of("low", "high"));
        long amount = plant.field(version, AMOUNT, "number", null);
        long priority = plant.field(version, PRIORITY, "choice", levels);
        plant.field(version, "internal", "text", null);
        plant.startField(version, amount, false);
        long review = plant.activity(version, REVIEW, verdictRequired, outcomeRequired,
            criteriaRequired, "text", false);
        long other = plant.activity(version, "other", false, false, false, "text", false);
        plant.activityLabel(review, "approved", 1);
        plant.activityLabel(review, "declined", 2);
        plant.activityLabel(other, "foreign", 1);
        plant.versionLabel(version, "version-label", 1);
        plant.resultField(version, review, amount, true);
        plant.resultField(version, review, priority, false);
        return new Planted(name, version, review);
    }

    /** A plain version whose activity requires nothing beyond its result contract. */
    static Planted plant(String prefix) {
        return plant(prefix, false, false, false);
    }

    /** A started instance of the planted selector, with the start values given. */
    static InstanceAddress started(InstanceService instances, Planted planted,
                                   Map<String, Object> values) {
        return instances.start(COMMISSIONER, InstanceWire.SLUG, InstanceWire.SCOPE,
            planted.selector(), new InstanceService.Start("an instance", null, null, List.of(),
                List.of(), values),
            provenance(COMMISSIONER, DispatchPermission.INSTANCE_START)).address();
    }

    /**
     * A task of the activity {@code review} with the criteria given, in the
     * instance named, sent; answers its address.
     */
    static TaskAddress sent(TaskService tasks, Planted planted, InstanceAddress instance,
                            List<String> criteria) {
        TaskView draft = tasks.create(COMMISSIONER, InstanceWire.SLUG, InstanceWire.SCOPE,
            planted.selector(), new TaskService.Create(instance, new TaskService.Drafting(
                "a title", null, REVIEW, null, criteria, null, null), null, List.of(),
                IdempotencyKey.NONE), provenance(COMMISSIONER, DispatchPermission.TASK_COMMISSION));
        return tasks.send(COMMISSIONER, draft.address(), InstanceWire.SCOPE, draft.conflictToken(),
            provenance(COMMISSIONER, DispatchPermission.TASK_COMMISSION)).address();
    }

    /** A task as {@link #sent}, claimed by the executor for the duration given. */
    static Held held(HoldingService holdings, TaskService tasks, Planted planted,
                     InstanceAddress instance, List<String> criteria,
                     @Nullable Duration duration) {
        TaskAddress task = sent(tasks, planted, instance, criteria);
        TaskView claimed = holdings.claim(EXECUTOR, task, InstanceWire.SCOPE,
            new HoldingService.Claim(duration, IdempotencyKey.NONE), executing(EXECUTOR));
        return new Held(task, claimed.standing().receipt(), claimed.conflictToken());
    }

    /** Where the acts of the confirmer come from. */
    static Provenance confirming() {
        return provenance(CONFIRMER, DispatchPermission.TASK_CONFIRM);
    }

    /** A return of its text alone. */
    static DeliveryService.Returned textOnly(String text) {
        return new DeliveryService.Returned(text, null, null, null, none(), Map.of(), null);
    }

    /** A return of its text and the one value the result contract of review requires. */
    static DeliveryService.Returned minimal(String text) {
        return new DeliveryService.Returned(text, null, null, null, none(), values(AMOUNT, 1),
            null);
    }

    /**
     * A return with every part: the verdict, the label with its basis, a
     * report of the status given on every criterion of the commission with its
     * evidence, the values given and the free fields given.
     */
    static DeliveryService.Returned full(String verdict, String outcome, String basis,
                                         String status, Map<String, Object> values,
                                         Map<String, Object> freeFields) {
        return new DeliveryService.Returned("zz-the-return", verdict, outcome, basis,
            every(status, "zz-evidence"), values, freeFields);
    }

    /** No report on any criterion. */
    static DeliveryService.Criteria none() {
        return (commission, required) -> List.of();
    }

    /**
     * A report of the status given on every criterion of the commission, each
     * with the evidence given and its place appended. The rules of the
     * reports are the surface's, so this takes them as they are.
     */
    static DeliveryService.Criteria every(String status, @Nullable String evidence) {
        return (commission, required) -> {
            List<DeliveryService.Reported> reports = new ArrayList<>();
            for (DeliveryService.Commissioned criterion : commission) {
                reports.add(new DeliveryService.Reported(criterion, status,
                    evidence == null ? null : evidence + "-" + criterion.place()));
            }
            return reports;
        };
    }

    /** Values by field name, in the order given. */
    static Map<String, Object> values(Object... namesAndValues) {
        Map<String, Object> values = new LinkedHashMap<>();
        for (int i = 0; i < namesAndValues.length; i += 2) {
            values.put(String.valueOf(namesAndValues[i]), namesAndValues[i + 1]);
        }
        return values;
    }

    /** The holder's delivery of a held task. */
    static TaskView deliver(DeliveryService deliveries, Held held, String token,
                            DeliveryService.Returned returned) {
        return deliveries.deliver(EXECUTOR, held.task(), InstanceWire.SCOPE,
            new DeliveryService.Deliver(held.receipt(), token, returned), executing(EXECUTOR));
    }

    /** The confirmer's rework of a delivered task. */
    static TaskView rework(DeliveryService deliveries, TaskAddress task, String token) {
        return deliveries.rework(CONFIRMER, task, InstanceWire.SCOPE,
            new DeliveryService.Rework(token, "zz-change-this"), confirming());
    }

    /** The confirmer's acceptance of a delivered task. */
    static TaskView accept(DeliveryService deliveries, TaskAddress task, String token) {
        return deliveries.accept(CONFIRMER, task, InstanceWire.SCOPE,
            new DeliveryService.Accept(token), confirming());
    }
}
