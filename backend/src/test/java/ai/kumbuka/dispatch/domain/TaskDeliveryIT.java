/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.platform.PlatformFixture;
import ai.kumbuka.dispatch.repository.TaskRepository;
import ai.kumbuka.dispatch.surface.InstanceWire;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.util.List;
import java.util.Map;

import static ai.kumbuka.dispatch.domain.DeliveryFixture.AMOUNT;
import static ai.kumbuka.dispatch.domain.DeliveryFixture.PRIORITY;
import static ai.kumbuka.dispatch.domain.DeliveryFixture.values;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@code deliver} against a running database under the service role
 * (REA-0010 D9, D27, D38; data model A.5 "Delivery and return" and A.11; DEC-0056
 * C7, C21; TAR-0004 2.4): what it writes, each rule of the result contract of
 * the activity refused and admitted, a task whose commission names no
 * activity, and the translation basis without an outcome label, refused by
 * {@code deliver}, {@code conclude} and {@code instance_withdraw} alike.
 *
 * <p>Every expectation is written here from the order: the rows are read by
 * SQL as the store holds them, never through the mapping under test, and a
 * refusal is held to write nothing by the rows of every table counted before
 * and after it. The reports on criteria are handed in as the kernel takes
 * them, a check against the commission; its typed refusals are the surface's
 * and are held by {@code DeliverCallsIT}. The key of the store the check keeps
 * a repeated criterion away from is seen failing here, past the check, as the
 * red state of that refusal.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class TaskDeliveryIT {

    private static final String STATE = "state";
    private static final String VERDICT = "fields.verdict";
    private static final String OUTCOME = "fields.outcome";
    private static final String BASIS = "fields.translation_basis";

    @Inject HoldingService holdings;
    @Inject TaskService tasks;
    @Inject InstanceService instances;
    @Inject DeliveryService deliveries;
    @Inject TaskRepository taskRows;

    // -----------------------------------------------------------------------
    // What a delivery writes
    // -----------------------------------------------------------------------

    @Test
    void a_delivery_with_every_part_writes_its_act_and_its_rows_and_keeps_the_hold() {
        DeliveryFixture.Planted planted = DeliveryFixture.plant("deliver-all", true, true, true);
        InstanceAddress instance = DeliveryFixture.started(instances, planted, Map.of());
        DeliveryFixture.Held held = DeliveryFixture.held(holdings, tasks, planted, instance,
            List.of("first criterion", "second criterion"), null);
        long instanceId = InstanceWire.instanceId(instance.complete());
        long inForce = projected(instanceId);

        TaskView delivered = DeliveryFixture.deliver(deliveries, held, held.token(),
            DeliveryFixture.full("green", "approved", "zz-the-basis", "met",
                values(AMOUNT, 5, PRIORITY, "high"), Map.of("zz-key", "zz-value")));

        long act = HoldingFixture.actOf(held.task(), "deliver");
        assertThat(InstanceWire.rows("SELECT to_state, refers_to_act_id, permission, "
                + "actor_subject FROM dispatch.act WHERE id = ?", act).get(0))
            .as("one act deliver, referring to no act, by the holder under execute")
            .containsEntry("to_state", "delivered").containsEntry("refers_to_act_id", null)
            .containsEntry("permission", "dispatch.task.execute")
            .containsEntry("actor_subject", "executor-one");
        assertThat(InstanceWire.rows("SELECT d.verdict, l.label FROM dispatch.delivery d "
                + "JOIN dispatch.outcome_label l ON l.id = d.outcome_label_id "
                + "WHERE d.act_id = ?", act))
            .as("one delivery with its verdict and the label of the activity")
            .containsExactly(Map.of("verdict", "green", "label", "approved"));
        assertThat(InstanceWire.rows("SELECT cc.identifier, dc.status, c.body "
                + "FROM dispatch.delivery_criterion dc "
                + "JOIN dispatch.delivery d ON d.id = dc.delivery_id "
                + "JOIN dispatch.commission_criterion cc ON cc.id = dc.commission_criterion_id "
                + "JOIN dispatch.content c ON c.delivery_criterion_id = dc.id "
                + "WHERE d.act_id = ? AND c.kind = 'criterion_evidence' AND c.act_id = ? "
                + "ORDER BY cc.ordinal", act, act))
            .as("a report per criterion of the commission, each with its evidence as content")
            .containsExactly(
                Map.of("identifier", "c1", "status", "met", "body", "zz-evidence-1"),
                Map.of("identifier", "c2", "status", "met", "body", "zz-evidence-2"));
        assertThat(InstanceWire.rows("SELECT kind, body FROM dispatch.content WHERE act_id = ? "
                + "AND kind IN ('return', 'translation_basis') ORDER BY kind", act))
            .as("the return and the basis as content of their kinds")
            .containsExactly(Map.of("kind", "return", "body", "zz-the-return"),
                Map.of("kind", "translation_basis", "body", "zz-the-basis"));
        assertThat(InstanceWire.rows("SELECT f.name, v.number_value, e.value AS choice "
                + "FROM dispatch.field_value v JOIN dispatch.control_field f "
                + "ON f.id = v.control_field_id LEFT JOIN dispatch.enumeration_value e "
                + "ON e.id = v.choice_value_id WHERE v.act_id = ? ORDER BY f.name", act))
            .as("a field value per value on the act")
            .hasSize(2)
            .satisfiesExactly(
                row -> assertThat(((BigDecimal) row.get("number_value")).intValue())
                    .isEqualTo(5),
                row -> assertThat(row.get("choice")).isEqualTo("high"));
        assertThat(projected(instanceId)).as("and nothing in force until an acceptance")
            .isEqualTo(inForce);
        assertThat(InstanceWire.rows("SELECT document::text AS document FROM "
                + "dispatch.free_fields WHERE act_id = ?", act))
            .as("the free fields on the act")
            .containsExactly(Map.of("document", "{\"zz-key\": \"zz-value\"}"));
        assertThat(HoldingFixture.taskRow(held.task()).get(STATE)).isEqualTo("delivered");
        assertThat(HoldingFixture.holdingRows(held.task()))
            .as("the one holding stays open with its holder").hasSize(1)
            .extracting(row -> row.get("ended_by_act_id")).containsOnlyNulls();
        assertThat(HoldingFixture.rows("lease", held.task())).as("and no lease is written")
            .isEqualTo(1);
        assertThat(delivered.state()).isEqualTo("delivered");
        assertThat(delivered.standing().leaseExpiresAt()).as("no lease runs on it").isNull();
    }

    // -----------------------------------------------------------------------
    // The rules of the result contract
    // -----------------------------------------------------------------------

    @Test
    void every_part_the_activity_requires_is_refused_missing_and_the_label_and_basis_held() {
        DeliveryFixture.Planted planted = DeliveryFixture.plant("deliver-parts", true, true,
            false);
        DeliveryFixture.Held held = held(planted);
        Map<String, Object> amount = values(AMOUNT, 1);
        Map<String, Long> before = DefinitionFixture.rowCounts();

        refused(held, returned(null, "approved", "b", amount),
            DispatchException.Reason.RETURN_PART_MISSING, VERDICT);
        refused(held, returned("red", null, null, amount),
            DispatchException.Reason.RETURN_PART_MISSING, OUTCOME);
        for (String foreign : List.of("foreign", "version-label", "zz-never-declared")) {
            refused(held, returned("red", foreign, "b", amount),
                DispatchException.Reason.RETURN_OUTCOME_UNDECLARED, OUTCOME);
        }
        refused(held, returned("red", "approved", null, amount),
            DispatchException.Reason.RETURN_PART_MISSING, BASIS);
        assertThat(DefinitionFixture.rowCounts()).as("no refusal wrote anything")
            .isEqualTo(before);

        assertThat(DeliveryFixture.deliver(deliveries, held, held.token(),
                returned("red", "declined", "b", amount)).state())
            .as("RED STATE, observed: the same task takes a return with every part it requires")
            .isEqualTo("delivered");
    }

    @Test
    void what_the_activity_leaves_open_is_admitted_and_a_basis_without_a_label_refused() {
        DeliveryFixture.Planted planted = DeliveryFixture.plant("deliver-open");
        DeliveryFixture.Held held = DeliveryFixture.held(holdings, tasks, planted,
            DeliveryFixture.started(instances, planted, Map.of()), List.of("a criterion"), null);
        Map<String, Long> before = DefinitionFixture.rowCounts();

        refused(held, returned(null, null, "zz-a-basis", values(AMOUNT, 1)),
            DispatchException.Reason.RETURN_BASIS_UNLABELLED, BASIS);
        assertThat(DefinitionFixture.rowCounts()).isEqualTo(before);

        TaskView delivered = DeliveryFixture.deliver(deliveries, held, held.token(),
            new DeliveryService.Returned("t", null, null, null, DeliveryFixture.every("met", null),
                values(AMOUNT, 1), null));
        assertThat(delivered.state())
            .as("no verdict, no label and reports on criteria the activity does not require "
                + "are admitted")
            .isEqualTo("delivered");
        long act = HoldingFixture.actOf(held.task(), "deliver");
        assertThat(InstanceWire.rows("SELECT verdict, outcome_label_id FROM dispatch.delivery "
                + "WHERE act_id = ?", act))
            .as("one delivery, without a verdict and a label").singleElement()
            .satisfies(row -> assertThat(row).containsEntry("verdict", null)
                .containsEntry("outcome_label_id", null));
        assertThat(InstanceWire.single("SELECT count(*) FROM dispatch.delivery_criterion dc "
                + "JOIN dispatch.delivery d ON d.id = dc.delivery_id WHERE d.act_id = ?", act))
            .as("a report the activity does not require is written as given").isEqualTo(1);
        assertThat(InstanceWire.single("SELECT count(*) FROM dispatch.content WHERE act_id = ? "
                + "AND kind = 'translation_basis'", act)).isZero();
    }

    @Test
    void the_values_are_held_to_the_result_contract_of_the_activity() {
        DeliveryFixture.Planted planted = DeliveryFixture.plant("deliver-values");
        DeliveryFixture.Held held = held(planted);
        Map<String, Long> before = DefinitionFixture.rowCounts();

        assertRefused(() -> DeliveryFixture.deliver(deliveries, held, held.token(),
                returned(null, null, null, values(AMOUNT, 1, "internal", "zz-secret"))),
            DispatchException.Reason.CONTRACT_FIELD_UNDECLARED,
            List.of("fields.values.amount", "fields.values.priority"));
        refused(held, returned(null, null, null, values(PRIORITY, "low")),
            DispatchException.Reason.CONTRACT_FIELD_MISSING, "fields.values.amount");
        refused(held, returned(null, null, null, values(AMOUNT, "zz-no-number")),
            DispatchException.Reason.CONTRACT_FIELD_MISTYPED, "fields.values.amount");
        refused(held, returned(null, null, null, values(AMOUNT, 1, PRIORITY, "zz-medium")),
            DispatchException.Reason.CONTRACT_VALUE_UNENUMERATED, "fields.values.priority");
        assertThat(DefinitionFixture.rowCounts()).as("no refusal wrote anything")
            .isEqualTo(before);

        DeliveryFixture.deliver(deliveries, held, held.token(),
            returned(null, null, null, values(AMOUNT, 7)));
        assertThat(InstanceWire.single("SELECT count(*) FROM dispatch.field_value WHERE act_id = ?",
                HoldingFixture.actOf(held.task(), "deliver")))
            .as("RED STATE, observed: the required field alone, typed, is taken")
            .isEqualTo(1);
    }

    @Test
    void a_task_whose_commission_names_no_activity_is_held_to_an_empty_contract() {
        DeliveryFixture.Planted planted = DeliveryFixture.plant("deliver-copied");
        InstanceAddress instance = DeliveryFixture.started(instances, planted, Map.of());
        TaskAddress copied = DeliveryFixture.sent(tasks, planted, instance, List.of());
        PlatformFixture.run("UPDATE dispatch.task SET activity_id = NULL WHERE id = "
            + HoldingFixture.taskId(copied));
        TaskView claimed = HoldingFixture.claim(holdings, HoldingFixture.EXECUTOR, copied);
        DeliveryFixture.Held held = new DeliveryFixture.Held(copied,
            claimed.standing().receipt(), claimed.conflictToken());
        Map<String, Long> before = DefinitionFixture.rowCounts();

        assertRefused(() -> DeliveryFixture.deliver(deliveries, held, held.token(),
                returned(null, null, null, values(AMOUNT, 1))),
            DispatchException.Reason.CONTRACT_FIELD_UNDECLARED, List.of());
        refused(held, returned(null, "approved", "b", Map.of()),
            DispatchException.Reason.RETURN_OUTCOME_UNDECLARED, OUTCOME);
        assertThat(DefinitionFixture.rowCounts()).isEqualTo(before);

        assertThat(DeliveryFixture.deliver(deliveries, held, held.token(),
                DeliveryFixture.textOnly("zz-text-alone")).state())
            .as("its text alone is taken").isEqualTo("delivered");
    }

    // -----------------------------------------------------------------------
    // The key of the store, past the check
    // -----------------------------------------------------------------------

    @Test
    void past_the_check_a_criterion_reported_twice_fails_unexpectedly() {
        DeliveryFixture.Planted planted = DeliveryFixture.plant("deliver-twice", false, false,
            true);
        InstanceAddress instance = DeliveryFixture.started(instances, planted, Map.of());
        DeliveryFixture.Held held = DeliveryFixture.held(holdings, tasks, planted, instance,
            List.of("the one criterion"), null);
        DeliveryFixture.deliver(deliveries, held, held.token(),
            new DeliveryService.Returned("t", null, null, null,
                DeliveryFixture.every("met", null), values(AMOUNT, 1), null));
        Map<String, Object> reported = InstanceWire.rows("SELECT dc.delivery_id, "
            + "dc.commission_criterion_id FROM dispatch.delivery_criterion dc "
            + "JOIN dispatch.delivery d ON d.id = dc.delivery_id WHERE d.act_id = ?",
            HoldingFixture.actOf(held.task(), "deliver")).get(0);
        Map<String, Long> before = DefinitionFixture.rowCounts();

        assertThatThrownBy(() -> taskRows.insert(new DeliveryCriterion(InstanceWire.SCOPE,
                ((Number) reported.get("delivery_id")).longValue(),
                ((Number) reported.get("commission_criterion_id")).longValue(), "not_met")))
            .as("RED STATE, observed: without the check of the service a criterion reported "
                + "twice fails unexpectedly")
            .isNotInstanceOf(DispatchException.class)
            .satisfies(failure -> assertThat(TaskAskIT.causes(failure))
                .anyMatch(text -> text.contains("uq_delivery_criterion_criterion")));
        assertThat(DefinitionFixture.rowCounts()).isEqualTo(before);
    }

    // -----------------------------------------------------------------------
    // The basis without a label on the closings of an instance
    // -----------------------------------------------------------------------

    @Test
    void conclude_and_instance_withdraw_refuse_a_basis_without_a_label_and_write_nothing() {
        DeliveryFixture.Planted planted = DeliveryFixture.plant("close-basis");
        for (Instance.Resolution how : List.of(Instance.Resolution.CONCLUDED,
                Instance.Resolution.WITHDRAWN)) {
            InstanceAddress instance = DeliveryFixture.started(instances, planted, Map.of());
            String token = instanceToken(instance);
            DispatchPermission permission = how == Instance.Resolution.CONCLUDED
                ? DispatchPermission.INSTANCE_CONCLUDE : DispatchPermission.INSTANCE_WITHDRAW;
            Actor closer = new Actor(InstanceWire.SUBJECT, permission);
            Provenance closing = HoldingFixture.provenance(closer, permission);
            Map<String, Long> before = DefinitionFixture.rowCounts();

            assertRefused(() -> instances.close(closer, instance, InstanceWire.SCOPE, how,
                    new InstanceService.Closing(token, null, "the return", null, null,
                        "zz-basis-alone"), closing),
                DispatchException.Reason.RETURN_BASIS_UNLABELLED, List.of(BASIS));
            assertThat(DefinitionFixture.rowCounts()).as("%s wrote nothing", how)
                .isEqualTo(before);

            InstanceView closed = instances.close(closer, instance, InstanceWire.SCOPE, how,
                new InstanceService.Closing(token, null, "the return", null, null, null),
                closing);
            assertThat(closed.state()).isEqualTo("closed");
            long act = InstanceWire.single("SELECT max(id) FROM dispatch.act WHERE instance_id = ?",
                InstanceWire.instanceId(instance.complete()));
            assertThat(InstanceWire.single("SELECT count(*) FROM dispatch.content WHERE "
                    + "kind = 'instance_translation_basis' AND act_id = ?", act))
                .as("no basis stands without its label").isZero();
            PlatformFixture.run("INSERT INTO dispatch.content (tenant_id, scope_id, act_id, kind, "
                + "media_type, body) SELECT tenant_id, scope_id, id, "
                + "'instance_translation_basis', 'text/plain', 'zz-planted' FROM dispatch.act "
                + "WHERE id = " + act);
            assertThat(InstanceWire.single("SELECT count(*) FROM dispatch.content WHERE "
                    + "kind = 'instance_translation_basis' AND act_id = ?", act))
                .as("RED STATE, observed: the store takes a basis beside a return without a "
                    + "label, so only the check of the service refuses it")
                .isEqualTo(1);
        }
    }

    // -----------------------------------------------------------------------

    /** A task of the activity review, without criteria, sent and claimed in a fresh instance. */
    private DeliveryFixture.Held held(DeliveryFixture.Planted planted) {
        InstanceAddress instance = DeliveryFixture.started(instances, planted, Map.of());
        return DeliveryFixture.held(holdings, tasks, planted, instance, List.of(), null);
    }

    private static DeliveryService.Returned returned(String verdict, String outcome,
                                                     String basis, Map<String, Object> values) {
        return new DeliveryService.Returned("zz-the-return", verdict, outcome, basis,
            DeliveryFixture.none(), values, null);
    }

    private void refused(DeliveryFixture.Held held, DeliveryService.Returned returned,
                         DispatchException.Reason reason, String offender) {
        assertRefused(() -> DeliveryFixture.deliver(deliveries, held, held.token(), returned),
            reason, List.of(offender));
    }

    private static void assertRefused(Runnable call, DispatchException.Reason reason,
                                      List<String> offenders) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(DispatchException.class,
            refused -> {
                assertThat(refused.reason()).isEqualTo(reason);
                assertThat(refused.offenders()).as("the paths of the parts concerned")
                    .isEqualTo(offenders);
                assertThat(String.join(" ", refused.offenders()))
                    .as("and no value the call sent")
                    .doesNotContain("zz-");
            });
    }

    /** How many values are in force for the instance. */
    private static long projected(long instanceId) {
        return InstanceWire.single("SELECT count(*) FROM dispatch.instance_field_value "
            + "WHERE instance_id = ?", instanceId);
    }

    /** The conflict token of an instance: the time of its last act about no task. */
    private static String instanceToken(InstanceAddress instance) {
        return ((Timestamp) InstanceWire.rows("SELECT max(at) AS at FROM dispatch.act "
            + "WHERE instance_id = ? AND task_id IS NULL",
            InstanceWire.instanceId(instance.complete())).get(0).get("at")).toInstant()
            .toString();
    }
}
