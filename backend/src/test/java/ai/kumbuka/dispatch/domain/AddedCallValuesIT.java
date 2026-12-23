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
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static ai.kumbuka.dispatch.domain.AddedCallFixture.AMOUNT;
import static ai.kumbuka.dispatch.domain.AddedCallFixture.NOTE;
import static ai.kumbuka.dispatch.domain.AddedCallFixture.TAGS;
import static ai.kumbuka.dispatch.domain.AddedCallFixture.append;
import static ai.kumbuka.dispatch.domain.AddedCallFixture.whole;
import static ai.kumbuka.dispatch.domain.DeliveryFixture.values;
import static ai.kumbuka.dispatch.domain.HoldingFixture.COMMISSIONER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The port through which a call a part added writes values of an instance
 * (REA-0029 D12 (3), D15), with the community defaults of every replaceable
 * part: the act {@code added_call} on the instance alone, the values in force
 * after it, a list appended to under the lock of the instance, and a closed
 * instance refused.
 *
 * <p>The port is injected and called directly, as the call that uses it will
 * call it; no call of the community build reaches it. Runs against a real
 * PostgreSQL under the service's runtime role and its forced row level
 * security. Each probe plants a selector of its own, and every expectation is
 * a literal written here.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class AddedCallValuesIT {

    @Inject AddedCallValues port;
    @Inject InstanceService instances;
    @Inject ReadService reads;
    @Inject TenantContext tenantContext;
    @Inject EntityManager em;

    // =======================================================================
    // R2: a single value written whole
    // =======================================================================

    /**
     * A single value written whole stands in force in the read of the
     * instance, over the one the start wrote and where none stood, and the
     * trace shows one act {@code added_call} with the declared name of the
     * call and the permission name as text, on no task.
     */
    @Test
    void a_single_value_written_whole_is_in_force_and_the_trace_shows_the_act_added_call() {
        String selector = AddedCallFixture.plant("added-single");
        InstanceAddress instance = AddedCallFixture.started(instances, selector,
            values(AMOUNT, 3)).address();

        AddedCallValues.Written written = AddedCallFixture.write(port, instance,
            whole(NOTE, "zz-a-note"), whole(AMOUNT, 7));

        assertThat(AddedCallFixture.inForce(reads, instance))
            .as("the value written replaces the start's, and a field without one takes it")
            .containsExactly(Map.entry(AMOUNT, "7"), Map.entry(NOTE, "zz-a-note"));
        assertThat(written.act().kind()).isEqualTo("added_call");
        assertThat(written.act().taskId()).as("the act names no task").isEmpty();
        assertThat(written.values()).extracting(value -> value.field().name())
            .as("the values in force of the fields written, in the order of the declaration, "
                + "not of the entries").containsExactly(AMOUNT, NOTE);

        List<TraceEntryView> trace = reads.trace(COMMISSIONER, instance, InstanceWire.SCOPE,
            PageRequest.first()).objects();
        assertThat(trace).extracting(TraceEntryView::kind)
            .as("the start, then the act of the call").containsExactly("start", "added_call");
        TraceEntryView act = trace.get(1);
        assertThat(act.task()).as("on the instance alone").isNull();
        assertThat(act.permission()).as("the permission the part declared, as text")
            .isEqualTo("example.figures.record");
        assertThat(act.control().callName()).as("the declared name of the call")
            .isEqualTo("record_figures");
        assertThat(act.toState()).as("the instance runs on").isEqualTo("running");
        assertThat(trace.get(0).control().callName()).as("no other act names a call").isNull();
    }

    // =======================================================================
    // R3: a list appended to
    // =======================================================================

    /**
     * With [a, b] in force, an append of [c] puts [a, b, c] in force, in the
     * read and as the members of the field, and the act writes the whole new
     * list under itself.
     */
    @Test
    void an_append_puts_the_list_in_force_followed_by_the_values_given() {
        String selector = AddedCallFixture.plant("added-append");
        InstanceAddress instance = AddedCallFixture.started(instances, selector,
            values(TAGS, List.of("a", "b"))).address();

        AddedCallValues.Written written = AddedCallFixture.write(port, instance,
            append(TAGS, List.of("c")));

        assertThat(AddedCallFixture.inForce(reads, instance))
            .as("the list in force, the elements in force first and the one given after them")
            .containsExactly(Map.entry(TAGS, "[a, b, c]"));
        assertThat(AddedCallFixture.members(instance, TAGS)).as("and as the members of the field")
            .containsExactly("a", "b", "c");
        assertThat(AddedCallFixture.listUnder(written.act().id(), TAGS))
            .as("under the act stands the whole new list").containsExactly("a", "b", "c");
        assertThat(written.values()).singleElement()
            .extracting(value -> value.values().stream().map(TypedValue::textValue).toList())
            .as("and the port answers the whole new list in force")
            .isEqualTo(List.of("a", "b", "c"));
    }

    /** An append to a list field without a list in force takes the values given as its list. */
    @Test
    void an_append_without_a_list_in_force_puts_the_values_given_in_force() {
        String selector = AddedCallFixture.plant("added-append-first");
        InstanceAddress instance = AddedCallFixture.started(instances, selector, Map.of())
            .address();

        AddedCallFixture.write(port, instance, append(TAGS, List.of("c")));

        assertThat(AddedCallFixture.inForce(reads, instance)).containsExactly(
            Map.entry(TAGS, "[c]"));
        assertThat(AddedCallFixture.members(instance, TAGS)).containsExactly("c");
    }

    // =======================================================================
    // R4: a list written whole
    // =======================================================================

    /** A list written whole replaces the list in force, in the read and as members. */
    @Test
    void a_list_written_whole_replaces_the_list_in_force() {
        String selector = AddedCallFixture.plant("added-list-whole");
        InstanceAddress instance = AddedCallFixture.started(instances, selector,
            values(TAGS, List.of("a", "b"))).address();

        AddedCallValues.Written written = AddedCallFixture.write(port, instance,
            whole(TAGS, List.of("x")));

        assertThat(AddedCallFixture.inForce(reads, instance)).containsExactly(
            Map.entry(TAGS, "[x]"));
        assertThat(AddedCallFixture.members(instance, TAGS)).containsExactly("x");
        assertThat(AddedCallFixture.listUnder(written.act().id(), TAGS)).containsExactly("x");
    }

    // =======================================================================
    // R6: two appends at once
    // =======================================================================

    /**
     * Two appends to one list at once, each in a transaction of its own: the
     * second waits on the lock of the instance the first holds, reads the
     * list the first put in force once the first committed, and appends to
     * it. Both elements stand in force at the end.
     */
    @Test
    void two_appends_at_once_leave_both_elements_in_force() throws Exception {
        String selector = AddedCallFixture.plant("added-append-race");
        InstanceAddress instance = AddedCallFixture.started(instances, selector,
            values(TAGS, List.of("a", "b"))).address();

        Overlap overlap = new Overlap.Stage(em, tenantContext, InstanceWire.TENANT).run(
            () -> AddedCallFixture.write(port, instance, append(TAGS, List.of("c"))),
            () -> AddedCallFixture.write(port, instance, append(TAGS, List.of("d"))));

        assertThat(overlap.waited()).as("the second append waited on the first's lock").isTrue();
        assertThat(overlap.second()).as("and was written, not refused")
            .isInstanceOf(AddedCallValues.Written.class);
        assertThat(AddedCallFixture.inForce(reads, instance))
            .as("both elements in force, in the order the appends were written")
            .containsExactly(Map.entry(TAGS, "[a, b, c, d]"));
        assertThat(AddedCallFixture.members(instance, TAGS)).containsExactly("a", "b", "c", "d");
    }

    // =======================================================================
    // R7: a closed instance
    // =======================================================================

    /** A write to an instance the scope does not hold is refused as absent. */
    @Test
    void a_write_to_an_absent_instance_is_refused_as_absent() {
        String selector = AddedCallFixture.plant("added-absent");
        AddedCallFixture.started(instances, selector, Map.of());
        InstanceAddress absent = new InstanceAddress(InstanceWire.SLUG, selector, 999);

        assertThatThrownBy(() -> AddedCallFixture.write(port, absent, whole(AMOUNT, 7)))
            .isInstanceOfSatisfying(DispatchException.class, refused ->
                assertThat(refused.reason()).isEqualTo(DispatchException.Reason.NOT_FOUND));
    }

    /** A write to a closed instance is refused as every act on one is, and writes nothing. */
    @Test
    void a_write_to_a_closed_instance_is_refused_and_writes_nothing() {
        String selector = AddedCallFixture.plant("added-closed");
        InstanceView started = AddedCallFixture.started(instances, selector, values(AMOUNT, 3));
        InstanceAddress instance = started.address();
        instances.close(COMMISSIONER, instance, InstanceWire.SCOPE, Instance.Resolution.CONCLUDED,
            new InstanceService.Closing(started.conflictToken(), null, "zz-done", null, null,
                null),
            HoldingFixture.provenance(COMMISSIONER, DispatchPermission.INSTANCE_CONCLUDE));
        Map<String, Long> before = DefinitionFixture.rowCounts();

        assertThatThrownBy(() -> AddedCallFixture.write(port, instance, whole(AMOUNT, 7)))
            .isInstanceOfSatisfying(DispatchException.class, refused -> {
                assertThat(refused.reason()).isEqualTo(DispatchException.Reason.INSTANCE_CLOSED);
                assertThat(refused.standing()).as("naming the instance as it stands")
                    .hasValueSatisfying(view -> assertThat(view.address()).isEqualTo(instance));
            });
        assertThat(DefinitionFixture.rowCounts()).as("nothing written").isEqualTo(before);
        assertThat(AddedCallFixture.inForce(reads, instance)).containsExactly(
            Map.entry(AMOUNT, "3"));
    }
}
