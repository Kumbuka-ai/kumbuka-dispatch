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
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static ai.kumbuka.dispatch.domain.AddedCallFixture.AMOUNT;
import static ai.kumbuka.dispatch.domain.AddedCallFixture.NOTE;
import static ai.kumbuka.dispatch.domain.AddedCallFixture.TAGS;
import static ai.kumbuka.dispatch.domain.AddedCallFixture.VALUES;
import static ai.kumbuka.dispatch.domain.AddedCallFixture.append;
import static ai.kumbuka.dispatch.domain.AddedCallFixture.whole;
import static ai.kumbuka.dispatch.domain.DeliveryFixture.values;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The port through which a call a part added writes values of an instance
 * and the additional store (REA-0029 D12 (3), D15; REA-0026 D26): every entry
 * in one act or none, and the act with its checked values handed to the
 * additional store in the transaction of the act.
 *
 * <p>The additional store is replaced by its test double, enabled by the
 * profile of this class; the type check is the community default. Runs
 * against a real PostgreSQL under the service's runtime role. A refused write
 * is held to write nothing by the rows of every table counted before and
 * after it, and by the double, which is not called.
 */
@QuarkusTest
@TestProfile(AddedCallSeamIT.ReplacedStorage.class)
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class AddedCallSeamIT {

    /** The profile that enables the double of the additional store. */
    public static class ReplacedStorage implements QuarkusTestProfile {

        @Override
        public Set<Class<?>> getEnabledAlternatives() {
            return Set.of(ReplacedAdditionalStorage.class);
        }
    }

    @Inject AddedCallValues port;
    @Inject InstanceService instances;
    @Inject ReadService reads;
    @Inject ReplacedAdditionalStorage storage;

    @BeforeEach
    void reset() {
        storage.reset();
    }

    // =======================================================================
    // R5: every entry or none
    // =======================================================================

    /**
     * R13: an entry for a field the version does not declare refuses the
     * write with the code the start refuses one with, but at the path of that
     * entry, not naming the fields the version declares (D15 (3)); the valid
     * entry beside it is not written either.
     */
    @Test
    void an_undeclared_field_refuses_the_whole_write_at_its_path() {
        InstanceAddress instance = planted("added-undeclared");
        Map<String, Long> before = DefinitionFixture.rowCounts();

        assertRefused(() -> AddedCallFixture.write(port, instance, whole(AMOUNT, 7),
                whole("zz_undeclared", 1)),
            DispatchException.Reason.CONTRACT_FIELD_UNDECLARED,
            List.of(VALUES + "zz_undeclared"));
        assertNothingWritten(instance, before);
    }

    /**
     * R12: a call name of nothing but a space is a defect of the core code
     * that calls the port, refused with {@link IllegalArgumentException}
     * before the instance is locked, naming the parameter and never its
     * value, and nothing is written.
     */
    @Test
    void a_blank_call_name_writes_nothing() {
        InstanceAddress instance = planted("added-blank-name");
        Map<String, Long> before = DefinitionFixture.rowCounts();

        assertThatThrownBy(() -> port.write(HoldingFixture.COMMISSIONER, instance,
                InstanceWire.SCOPE, " ", List.of(whole(AMOUNT, 7)),
                AddedCallFixture.provenance()))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("callName");
        assertNothingWritten(instance, before);
    }

    /**
     * A missing call name is a defect of the core code that calls the port as
     * well, refused with {@link NullPointerException} naming the parameter,
     * and nothing is written.
     */
    @Test
    void a_missing_call_name_writes_nothing() {
        InstanceAddress instance = planted("added-missing-name");
        Map<String, Long> before = DefinitionFixture.rowCounts();

        assertThatThrownBy(() -> port.write(HoldingFixture.COMMISSIONER, instance,
                InstanceWire.SCOPE, null, List.of(whole(AMOUNT, 7)),
                AddedCallFixture.provenance()))
            .isInstanceOf(NullPointerException.class)
            .hasMessage("callName");
        assertNothingWritten(instance, before);
    }

    /** An entry whose value is not of its field's type refuses the whole write at its path. */
    @Test
    void a_mistyped_value_refuses_the_whole_write_at_its_path() {
        InstanceAddress instance = planted("added-mistyped");
        Map<String, Long> before = DefinitionFixture.rowCounts();

        assertRefused(() -> AddedCallFixture.write(port, instance, whole(AMOUNT, 7),
                append(TAGS, List.of("c")), whole(NOTE, 12)),
            DispatchException.Reason.CONTRACT_FIELD_MISTYPED, List.of(VALUES + NOTE));
        assertNothingWritten(instance, before);
    }

    /** An append to a field not held as a list refuses the whole write at its path. */
    @Test
    void an_append_to_a_single_field_refuses_the_whole_write_at_its_path() {
        InstanceAddress instance = planted("added-append-single");
        Map<String, Long> before = DefinitionFixture.rowCounts();

        assertRefused(() -> AddedCallFixture.write(port, instance, append(TAGS, List.of("c")),
                append(AMOUNT, List.of(7))),
            DispatchException.Reason.CONTRACT_FIELD_MISTYPED, List.of(VALUES + AMOUNT));
        assertNothingWritten(instance, before);

        AddedCallFixture.write(port, instance, append(TAGS, List.of("c")));
        assertThat(AddedCallFixture.inForce(reads, instance))
            .as("RED STATE, observed: the append of the list alone is written, so it was the "
                + "entry beside it that refused the write")
            .containsEntry(TAGS, "[a, b, c]");
    }

    /** An append whose value is no list refuses the whole write at its path. */
    @Test
    void an_append_of_no_list_refuses_the_whole_write_at_its_path() {
        InstanceAddress instance = planted("added-append-no-list");
        Map<String, Long> before = DefinitionFixture.rowCounts();

        assertRefused(() -> AddedCallFixture.write(port, instance, whole(AMOUNT, 7),
                append(TAGS, "c")),
            DispatchException.Reason.CONTRACT_FIELD_MISTYPED, List.of(VALUES + TAGS));
        assertNothingWritten(instance, before);
    }

    /** Two entries for one field are a defect of the caller, and nothing is written. */
    @Test
    void two_entries_for_one_field_write_nothing() {
        InstanceAddress instance = planted("added-twice");
        Map<String, Long> before = DefinitionFixture.rowCounts();

        assertThatThrownBy(() -> AddedCallFixture.write(port, instance, whole(AMOUNT, 7),
                whole(AMOUNT, 8)))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("a field is named by one entry at most");
        assertNothingWritten(instance, before);
    }

    // =======================================================================
    // R8: the additional store
    // =======================================================================

    /**
     * The additional store is called once for the write, with the act {@code
     * added_call} and its checked values, after the core wrote them under the
     * act, within a transaction.
     */
    @Test
    void the_additional_store_sees_the_act_added_call_with_its_checked_values() {
        InstanceAddress instance = planted("added-stored");
        storage.reset();

        AddedCallFixture.write(port, instance, append(TAGS, List.of("c")), whole(AMOUNT, 7));

        assertThat(storage.calls())
            .as("one call, the act added_call with the fields of its checked values in the "
                + "order of the declaration, after the core wrote its value and its list")
            .extracting(call -> List.of(call.kind(), call.fields(), call.coreRows()))
            .containsExactly(List.of("added_call", List.of(AMOUNT, TAGS), 2));
        assertThat(storage.calls()).extracting(ReplacedAdditionalStorage.Call::transaction)
            .as("within a transaction").doesNotContain("none");
    }

    /** A failure of the additional store rolls the act and its values back: one transaction. */
    @Test
    void a_failure_of_the_additional_store_rolls_the_write_back() {
        InstanceAddress instance = planted("added-store-failed");
        Map<String, Long> before = DefinitionFixture.rowCounts();

        storage.arm(true);
        assertThatThrownBy(() -> AddedCallFixture.write(port, instance, whole(AMOUNT, 7)))
            .hasMessage(ReplacedAdditionalStorage.FAILURE);
        assertThat(DefinitionFixture.rowCounts()).as("no act and no value stays written")
            .isEqualTo(before);

        storage.arm(false);
        AddedCallFixture.write(port, instance, whole(AMOUNT, 7));
        assertThat(DefinitionFixture.rowCounts())
            .as("RED STATE, observed: the same write stays where the store takes it")
            .isNotEqualTo(before);
    }

    // -----------------------------------------------------------------------

    /** An instance of a selector of its own, started with 3 and [a, b]; the double reset. */
    private InstanceAddress planted(String prefix) {
        String selector = AddedCallFixture.plant(prefix);
        InstanceAddress instance = AddedCallFixture.started(instances, selector,
            values(AMOUNT, 3, TAGS, List.of("a", "b"))).address();
        storage.reset();
        return instance;
    }

    private static void assertRefused(Runnable call, DispatchException.Reason reason,
                                      List<String> offenders) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(DispatchException.class,
            refused -> {
                assertThat(refused.reason()).isEqualTo(reason);
                assertThat(refused.offenders()).as("the paths of the refusal, never a value")
                    .containsExactlyInAnyOrderElementsOf(offenders);
            });
    }

    private void assertNothingWritten(InstanceAddress instance, Map<String, Long> before) {
        assertThat(DefinitionFixture.rowCounts()).as("no act and no value written")
            .isEqualTo(before);
        assertThat(storage.calls()).as("and the additional store not called").isEmpty();
        assertThat(AddedCallFixture.inForce(reads, instance))
            .as("the values of the start stand in force")
            .containsExactly(Map.entry(AMOUNT, "3"), Map.entry(TAGS, "[a, b]"));
    }
}
