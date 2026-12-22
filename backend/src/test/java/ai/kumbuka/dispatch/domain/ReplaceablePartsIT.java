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
import io.quarkus.arc.ClientProxy;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static ai.kumbuka.dispatch.domain.DeliveryFixture.AMOUNT;
import static ai.kumbuka.dispatch.domain.DeliveryFixture.values;
import static ai.kumbuka.dispatch.domain.HoldingFixture.COMMISSIONER;
import static ai.kumbuka.dispatch.domain.HoldingFixture.EXECUTOR;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

/**
 * The build test of three of the replaceable parts of the control field values
 * (DEC-0060/C11; REA-0026 D5, D26): the type check, the read filter and the
 * additional store, each replaced by a test double, and each observed called
 * where the service has to call it.
 *
 * <p>The doubles are alternatives without a priority, enabled by the profile
 * of this class alone, as an enterprise build enables its own parts by an
 * alternative with a priority; every other test of the suite meets the
 * community defaults, which {@code CommunityDefaultsIT} holds.
 *
 * <p>Runs against a real PostgreSQL under the service role, through the
 * domain services as the surface calls them. A start and a delivery are the
 * two acts that write control field values (DEC-0056/C8); every expectation
 * is written here, and a refused or failed act is held to write nothing by
 * the rows of every table counted before and after it.
 */
@QuarkusTest
@TestProfile(ReplaceablePartsIT.ReplacedParts.class)
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class ReplaceablePartsIT {

    private static final String TAGS = "tags";
    private static final String AMOUNT_PATH = "fields.values.amount";

    /** The profile that enables the three doubles in place of the community defaults. */
    public static class ReplacedParts implements QuarkusTestProfile {

        @Override
        public Set<Class<?>> getEnabledAlternatives() {
            return Set.of(ReplacedTypeCheck.class, ReplacedReadFilter.class,
                ReplacedAdditionalStorage.class);
        }
    }

    @Inject InstanceService instances;
    @Inject TaskService tasks;
    @Inject HoldingService holdings;
    @Inject DeliveryService deliveries;
    @Inject ReadService reads;

    @Inject ReplacedTypeCheck typeCheck;
    @Inject ReplacedReadFilter readFilter;
    @Inject ReplacedAdditionalStorage storage;

    @Inject ControlFieldTypeCheck injectedTypeCheck;
    @Inject ControlFieldReadFilter injectedReadFilter;
    @Inject ControlFieldAdditionalStorage injectedStorage;

    @BeforeEach
    void reset() {
        typeCheck.reset();
        readFilter.reset();
        storage.reset();
    }

    @Test
    void under_the_profile_each_part_injected_is_its_double() {
        assertThat(List.of(ClientProxy.unwrap(injectedTypeCheck).getClass(),
                ClientProxy.unwrap(injectedReadFilter).getClass(),
                ClientProxy.unwrap(injectedStorage).getClass()))
            .as("RED STATE, observed: the check CommunityDefaultsIT makes of the injected "
                + "parts finds the three doubles here, where the profile enables them, and not "
                + "the community defaults")
            .containsExactly(ReplacedTypeCheck.class, ReplacedReadFilter.class,
                ReplacedAdditionalStorage.class);
    }

    // -----------------------------------------------------------------------
    // The type check
    // -----------------------------------------------------------------------

    @Test
    void the_type_check_is_asked_once_by_a_start_and_once_by_a_delivery_with_the_values_of_the_act() {
        DeliveryFixture.Planted planted = plant("replaced-asked");

        InstanceAddress instance = DeliveryFixture.started(instances, planted,
            values(AMOUNT, 3, TAGS, List.of("a", "b")));
        assertThat(typeCheck.calls()).as("the start asked once, with its values")
            .containsExactly(values(AMOUNT, 3, TAGS, List.of("a", "b")));

        DeliveryFixture.Held held = DeliveryFixture.held(holdings, tasks, planted, instance,
            List.of(), null);
        typeCheck.reset();
        DeliveryFixture.deliver(deliveries, held, held.token(),
            returned(values(AMOUNT, 5, TAGS, List.of("c"))));
        assertThat(typeCheck.calls()).as("the delivery asked once, with its values")
            .containsExactly(values(AMOUNT, 5, TAGS, List.of("c")));
    }

    @Test
    void a_refusal_the_type_check_answers_refuses_the_act_by_its_code_and_path_and_writes_nothing() {
        DeliveryFixture.Planted planted = plant("replaced-refused");
        InstanceAddress instance = DeliveryFixture.started(instances, planted, Map.of());
        DeliveryFixture.Held held = DeliveryFixture.held(holdings, tasks, planted, instance,
            List.of(), null);
        storage.reset();
        Map<String, Long> before = DefinitionFixture.rowCounts();

        typeCheck.arm(new FieldRefusal(FieldRefusal.Code.CONTRACT_FIELD_MISTYPED, AMOUNT));
        assertRefused(() -> DeliveryFixture.started(instances, planted, values(AMOUNT, 3)));
        assertRefused(() -> DeliveryFixture.deliver(deliveries, held, held.token(),
            returned(values(AMOUNT, 5))));
        assertThat(DefinitionFixture.rowCounts()).as("neither refused act wrote anything")
            .isEqualTo(before);
        assertThat(storage.calls()).as("and the additional store was not called").isEmpty();

        typeCheck.arm(null);
        DeliveryFixture.started(instances, planted, values(AMOUNT, 3));
        DeliveryFixture.deliver(deliveries, held, held.token(), returned(values(AMOUNT, 5)));
        assertThat(storage.calls()).extracting(ReplacedAdditionalStorage.Call::kind)
            .as("RED STATE, observed: the same values are admitted by the community default, "
                + "so it was the double alone that refused them")
            .containsExactly("start", "deliver");
    }

    /**
     * The bound of a list is the community default's and no other part's
     * (REA-0026 D26, D34): under a replaced check that admits every value the
     * service writes a list of 1,001 elements at a start and at a delivery,
     * and the store takes it; the community default refuses the same list.
     */
    @Test
    void a_replaced_type_check_without_the_bound_has_a_list_of_1001_elements_written() {
        DeliveryFixture.Planted planted = plant("replaced-unbounded");
        List<String> above = new ArrayList<>();
        for (int i = 0; i < 1_001; i++) {
            above.add("element-" + i);
        }

        typeCheck.admit(true);
        InstanceAddress instance = DeliveryFixture.started(instances, planted,
            values(TAGS, above));
        DeliveryFixture.Held held = DeliveryFixture.held(holdings, tasks, planted, instance,
            List.of(), null);
        DeliveryFixture.deliver(deliveries, held, held.token(),
            returned(values(AMOUNT, 5, TAGS, above)));
        assertThat(storage.calls())
            .as("the start and the delivery were taken, each writing its value and its list "
                + "under its act")
            .extracting(call -> List.of(call.kind(), call.fields()))
            .containsExactly(List.of("start", List.of(TAGS)),
                List.of("deliver", List.of(AMOUNT, TAGS)));
        assertThat(reads.instance(COMMISSIONER, instance, InstanceWire.SCOPE).values())
            .as("and the list of the start is read back whole, 1,001 elements")
            .singleElement().extracting(InstanceHeadView.Value::value)
            .isEqualTo(above);

        typeCheck.admit(false);
        Map<String, Long> before = DefinitionFixture.rowCounts();
        assertThatThrownBy(() -> DeliveryFixture.started(instances, planted, values(TAGS, above)))
            .as("RED STATE, observed: the community default refuses the same start, so it was "
                + "the replaced check alone that admitted the list")
            .isInstanceOfSatisfying(DispatchException.class, refused -> {
                assertThat(refused.reason())
                    .isEqualTo(DispatchException.Reason.CONTRACT_FIELD_MISTYPED);
                assertThat(refused.offenders()).containsExactly("fields.values." + TAGS);
            });
        assertThat(DefinitionFixture.rowCounts()).as("and wrote nothing").isEqualTo(before);
    }

    // -----------------------------------------------------------------------
    // The read filter
    // -----------------------------------------------------------------------

    @Test
    void the_read_filter_is_asked_for_every_value_an_instance_answers_and_its_answer_is_answered() {
        DeliveryFixture.Planted planted = plant("replaced-read-instance");
        InstanceAddress instance = DeliveryFixture.started(instances, planted,
            values(AMOUNT, 3, TAGS, List.of("a", "b")));

        InstanceHeadView head = reads.instance(COMMISSIONER, instance, InstanceWire.SCOPE);

        assertThat(readFilter.calls())
            .as("one call per value answered: the single value, then the whole list, each with "
                + "its field and the caller")
            .extracting(call -> List.of(call.field(), call.type(), call.many(), call.caller()))
            .containsExactly(List.of(AMOUNT, "number", false, InstanceWire.SUBJECT),
                List.of(TAGS, "text", true, InstanceWire.SUBJECT));
        assertThat(readFilter.calls().get(0).value()).as("the value as it would be answered")
            .isEqualTo(new BigDecimal("3"));
        assertThat(readFilter.calls().get(1).value()).isEqualTo(List.of("a", "b"));
        assertThat(head.values()).extracting(InstanceHeadView.Value::field,
                InstanceHeadView.Value::value)
            .as("RED STATE, observed: the value the double replaced stands replaced in the "
                + "answer, the one it passed stands as stored")
            .containsExactly(tuple(AMOUNT, ReplacedReadFilter.REPLACED),
                tuple(TAGS, List.of("a", "b")));
    }

    @Test
    void the_read_filter_is_asked_for_every_value_a_delivery_answers_and_its_answer_is_answered() {
        DeliveryFixture.Planted planted = plant("replaced-read-delivery");
        InstanceAddress instance = DeliveryFixture.started(instances, planted, Map.of());
        DeliveryFixture.Held held = DeliveryFixture.held(holdings, tasks, planted, instance,
            List.of(), null);
        DeliveryFixture.deliver(deliveries, held, held.token(),
            returned(values(AMOUNT, 5, TAGS, List.of("c"))));
        readFilter.reset();

        TaskHeadView head = reads.task(EXECUTOR, held.task(), InstanceWire.SCOPE);

        assertThat(readFilter.calls())
            .extracting(call -> List.of(call.field(), call.type(), call.many(), call.caller()))
            .as("one call per value of the delivery answered, with its field and the caller")
            .containsExactly(List.of(AMOUNT, "number", false, EXECUTOR.subject()),
                List.of(TAGS, "text", true, EXECUTOR.subject()));
        assertThat(head.delivery()).isNotNull();
        assertThat(head.delivery().values())
            .as("the value the double replaced stands replaced in the answer")
            .containsExactly(Map.entry(AMOUNT, ReplacedReadFilter.REPLACED),
                Map.entry(TAGS, List.of("c")));
    }

    // -----------------------------------------------------------------------
    // The additional store
    // -----------------------------------------------------------------------

    @Test
    void the_additional_store_is_called_once_per_act_in_its_transaction_after_the_core_rows() {
        DeliveryFixture.Planted planted = plant("replaced-stored");
        InstanceAddress instance = DeliveryFixture.started(instances, planted,
            values(AMOUNT, 3, TAGS, List.of("a", "b")));
        DeliveryFixture.Held held = DeliveryFixture.held(holdings, tasks, planted, instance,
            List.of(), null);
        DeliveryFixture.deliver(deliveries, held, held.token(),
            returned(values(AMOUNT, 5, TAGS, List.of("c"))));

        assertThat(storage.calls())
            .as("one call for the start and one for the delivery, each with the act's checked "
                + "values and after the core wrote its value and its list under the act")
            .extracting(call -> List.of(call.kind(), call.fields(), call.coreRows()))
            .containsExactly(List.of("start", List.of(AMOUNT, TAGS), 2),
                List.of("deliver", List.of(AMOUNT, TAGS), 2));
        assertThat(storage.calls()).extracting(ReplacedAdditionalStorage.Call::transaction)
            .as("each within a transaction").doesNotContain("none");
    }

    @Test
    void a_failure_of_the_additional_store_rolls_the_act_back() {
        DeliveryFixture.Planted planted = plant("replaced-failed");
        InstanceAddress instance = DeliveryFixture.started(instances, planted, Map.of());
        DeliveryFixture.Held held = DeliveryFixture.held(holdings, tasks, planted, instance,
            List.of(), null);
        Map<String, Long> before = DefinitionFixture.rowCounts();

        storage.arm(true);
        assertThatThrownBy(() -> DeliveryFixture.started(instances, planted, values(AMOUNT, 3)))
            .as("the start fails with the store").hasMessage(ReplacedAdditionalStorage.FAILURE);
        assertThatThrownBy(() -> DeliveryFixture.deliver(deliveries, held, held.token(),
                returned(values(AMOUNT, 5))))
            .as("the delivery fails with the store").hasMessage(ReplacedAdditionalStorage.FAILURE);
        assertThat(DefinitionFixture.rowCounts())
            .as("no act and no value of either stays written").isEqualTo(before);

        storage.arm(false);
        DeliveryFixture.started(instances, planted, values(AMOUNT, 3));
        assertThat(DefinitionFixture.rowCounts())
            .as("RED STATE, observed: the same start writes its rows where the store takes it")
            .isNotEqualTo(before);
    }

    // -----------------------------------------------------------------------

    /**
     * A selector whose version declares the number {@code amount} and the
     * list of texts {@code tags}, both optional in the start contract, and
     * the activity {@code review}, whose result contract requires {@code
     * amount} and takes {@code tags}.
     */
    private static DeliveryFixture.Planted plant(String prefix) {
        DefinitionFixture plant = new DefinitionFixture(InstanceWire.TENANT, InstanceWire.SCOPE);
        String name = prefix + "-" + InstanceWire.suffix();
        long version = plant.version(plant.selector(name), 1, "active", true, false, false);
        long amount = plant.field(version, AMOUNT, "number", null);
        long tags = plant.field(version, TAGS, "text", null, true);
        plant.startField(version, amount, false);
        plant.startField(version, tags, false);
        long review = plant.activity(version, DeliveryFixture.REVIEW, false, false, false, "text",
            false);
        plant.resultField(version, review, amount, true);
        plant.resultField(version, review, tags, false);
        return new DeliveryFixture.Planted(name, version, review);
    }

    private static DeliveryCall.Returned returned(Map<String, Object> values) {
        return new DeliveryCall.Returned("zz-the-return", null, null, null,
            DeliveryFixture.none(), values, null);
    }

    private static void assertRefused(Runnable call) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(DispatchException.class,
            refused -> {
                assertThat(refused.reason())
                    .isEqualTo(DispatchException.Reason.CONTRACT_FIELD_MISTYPED);
                assertThat(refused.offenders()).as("the path of the field the double named")
                    .containsExactly(AMOUNT_PATH);
            });
    }
}
