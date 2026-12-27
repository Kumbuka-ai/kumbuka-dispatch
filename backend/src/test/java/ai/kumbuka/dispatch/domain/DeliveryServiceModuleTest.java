/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.repository.ActRepository;
import ai.kumbuka.dispatch.repository.DefinitionRepository;
import ai.kumbuka.dispatch.repository.HoldingRepository;
import ai.kumbuka.dispatch.repository.InstanceRepository;
import ai.kumbuka.dispatch.repository.TaskRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import java.lang.reflect.Field;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The decisions of a delivery and its judgement, against mocked repositories
 * and a clock that stands still: what {@code deliver}, {@code rework} and
 * {@code accept} write, from which states as a reader is told them, which hold
 * the acceptance ends, and why each is refused before it writes. The
 * integration tests hold the same against the store.
 *
 * <p>Every expectation is written here from the order (REA-0010 D18, D27,
 * D38): {@code deliver} from active, by the holder, writing no lease and
 * ending no hold; {@code rework} from delivered, with a lease of thirty
 * minutes from its act and a reference to the delivery that waits; {@code
 * accept} from delivered, closing the task as accepted, ending the hold and
 * putting each value of that delivery in force; the return checked only once
 * the state, the holder and the token let the call through.
 */
class DeliveryServiceModuleTest {

    private static final UUID SCOPE = UUID.fromString("00000000-0000-0000-0000-0000000000d9");
    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00.000001Z");
    private static final Instant ACT_AT = Instant.parse("2026-12-01T10:00:00.000002Z");
    private static final Instant TOKEN = Instant.parse("2026-12-01T09:00:00Z");
    private static final TaskAddress ADDRESS =
        new TaskAddress(new InstanceAddress("probe", "sprint", 4), 1);
    private static final Actor ADA = new Actor("ada", DispatchPermission.TASK_EXECUTE);
    private static final Actor CORA = new Actor("cora", DispatchPermission.TASK_CONFIRM);
    private static final Provenance EXECUTING = new Provenance("ada", null,
        DispatchPermission.TASK_EXECUTE, Provenance.Path.INTERFACE, null);
    private static final Provenance CONFIRMING = new Provenance("cora", null,
        DispatchPermission.TASK_CONFIRM, Provenance.Path.INTERFACE, null);
    private static final String RECEIPT = "the-receipt-of-ada";

    private TaskRepository tasks;
    private HoldingRepository holdings;
    private ActRepository actRows;
    private ActService acts;
    private InstanceService instances;
    private DeliveryService service;
    private Task task;
    private Instance instance;
    private final List<Holding> held = new ArrayList<>();

    @BeforeEach
    void wire() {
        tasks = Mockito.mock(TaskRepository.class);
        InstanceRepository instanceRows = Mockito.mock(InstanceRepository.class);
        holdings = Mockito.mock(HoldingRepository.class);
        actRows = Mockito.mock(ActRepository.class);
        acts = Mockito.mock(ActService.class);
        instances = Mockito.mock(InstanceService.class);
        service = new DeliveryService(tasks, instanceRows, holdings, actRows, acts, instances,
            Clock.fixed(NOW, ZoneOffset.UTC), new CommunityControlFieldTypeCheck(),
            new CommunityControlFieldAdditionalStorage(), new CommunityValuesInForceOnAccept());
        instance = Instance.started(SCOPE, 1L, 4L, 21L, "a title");
        instance.id = 77L;
        when(instanceRows.lockInstance(SCOPE, "sprint", 4L)).thenReturn(Optional.of(instance));
        task = withId(Task.drafted(SCOPE, 77L, 1), 300L);
        setField(task, "activityId", 9L);
        task.release();
        when(tasks.lockTask(SCOPE, 77L, 1)).thenReturn(Optional.of(task));
        when(actRows.lastTaskAt(SCOPE, 300L)).thenReturn(Optional.of(TOKEN));
        when(holdings.holdings(SCOPE, 300L)).thenReturn(held);
        when(tasks.insert(any())).thenAnswer(call -> withId(call.getArgument(0), 600L));
    }

    // -----------------------------------------------------------------------
    // deliver
    // -----------------------------------------------------------------------

    @Test
    void deliver_writes_its_act_its_rows_and_the_task_delivered_and_keeps_the_hold() {
        Holding holding = holdBy("ada");
        task.claim();
        declares();
        CommissionCriterion criterion = Mockito.mock(CommissionCriterion.class);
        when(criterion.id()).thenReturn(501L);
        when(criterion.identifier()).thenReturn("c1");
        when(criterion.ordinal()).thenReturn(1);
        when(tasks.commissionCriteria(SCOPE, 300L)).thenReturn(List.of(criterion));
        Act deliver = act(30L);
        when(acts.write(SCOPE, 77L, Act.Kind.DELIVER, Act.State.DELIVERED, 300L, EXECUTING))
            .thenReturn(deliver);
        List<Boolean> requiredSeen = new ArrayList<>();

        TaskView answered = service.deliver(ADA, ADDRESS, SCOPE, new DeliveryCall.Deliver(
            RECEIPT, TOKEN.toString(), new DeliveryCall.Returned("the return", "green", null,
                null, (commission, required) -> {
                    requiredSeen.add(required);
                    return List.of(new DeliveryCall.Reported(commission.get(0), "met",
                        "shown"));
                }, Map.of("amount", 3), Map.of("k", "v"))), EXECUTING);

        ArgumentCaptor<Object> written = ArgumentCaptor.forClass(Object.class);
        verify(tasks, Mockito.atLeastOnce()).insert(written.capture());
        assertThat(written.getAllValues()).extracting(row -> row.getClass().getSimpleName())
            .as("the delivery, the return, the report with its evidence, the value and the free "
                + "fields, and no lease")
            .containsExactly("Delivery", "Content", "DeliveryCriterion", "Content", "FieldValue",
                "FreeFields");
        assertThat(requiredSeen).as("the activity requires no report on its criteria")
            .containsExactly(false);
        assertThat(task.state()).isEqualTo("delivered");
        assertThat(holding.open()).as("the holding stays open").isTrue();
        assertThat(answered.state()).isEqualTo("delivered");
        assertThat(answered.standing().leaseExpiresAt()).as("no lease runs").isNull();
    }

    @Test
    void deliver_is_refused_by_the_state_the_holder_and_the_token_before_its_return_is_checked() {
        DeliveryCall.Returned unchecked = new DeliveryCall.Returned("t", null, null, null,
            (commission, required) -> {
                throw new AssertionError("the reports were checked first");
            }, Map.of(), null);

        assertRefused(() -> deliver(ADA, TOKEN.toString(), unchecked),
            DispatchException.Reason.TRANSITION_NOT_PERMITTED);
        holdBy("bob");
        task.claim();
        assertRefused(() -> deliver(ADA, TOKEN.toString(), unchecked),
            DispatchException.Reason.CLAIM_HELD);
        held.clear();
        holdBy("ada");
        assertRefused(() -> deliver(ADA, null, unchecked),
            DispatchException.Reason.CONFLICT_TOKEN_MISSING);
        assertRefused(() -> deliver(ADA, "2001-01-01T00:00:00Z", unchecked),
            DispatchException.Reason.CONFLICT_TOKEN_STALE);
        task.deliver();
        assertRefused(() -> deliver(ADA, TOKEN.toString(), unchecked),
            DispatchException.Reason.TRANSITION_NOT_PERMITTED);

        verify(acts, never()).write(any(), anyLong(), any(), any(), any(), any());
        verify(tasks, never()).insert(any());
    }

    // -----------------------------------------------------------------------
    // rework, accept
    // -----------------------------------------------------------------------

    @Test
    void rework_refers_to_the_delivery_and_starts_thirty_minutes_on_the_hold_that_stands() {
        Holding holding = holdBy("ada");
        task.claim();
        task.deliver();
        Act pending = act(40L);
        when(tasks.pendingDelivery(SCOPE, 300L)).thenReturn(Optional.of(pending));
        Act rework = act(31L);
        when(acts.write(SCOPE, 77L, Act.Kind.REWORK, Act.State.ACTIVE, 300L, CONFIRMING, 40L))
            .thenReturn(rework);

        TaskView answered = service.rework(CORA, ADDRESS, SCOPE,
            new DeliveryCall.Rework(TOKEN.toString(), "change it"), CONFIRMING);

        ArgumentCaptor<Object> written = ArgumentCaptor.forClass(Object.class);
        verify(tasks, Mockito.times(2)).insert(written.capture());
        assertThat(written.getAllValues().get(0)).isInstanceOfSatisfying(Lease.class, lease -> {
            assertThat(lease.holdingId()).as("on the holding that stands").isEqualTo(holding.id());
            assertThat(lease.expiresAt()).isEqualTo(ACT_AT.plus(Duration.ofMinutes(30)));
        });
        assertThat(written.getAllValues().get(1)).isInstanceOf(Content.class);
        assertThat(task.state()).isEqualTo("active");
        assertThat(holding.open()).isTrue();
        assertThat(answered.standing().receipt()).as("no receipt is handed out").isNull();
    }

    @Test
    void accept_closes_the_task_ends_its_hold_and_puts_the_values_of_the_delivery_in_force() {
        Holding holding = holdBy("ada");
        task.claim();
        task.deliver();
        Act pending = act(40L);
        when(tasks.pendingDelivery(SCOPE, 300L)).thenReturn(Optional.of(pending));
        FieldValue value = Mockito.mock(FieldValue.class);
        when(tasks.writtenBy(SCOPE, 40L)).thenReturn(List.of(value));
        Act accept = act(32L);
        when(acts.writeAccept(SCOPE, 77L, 300L, 40L, true, CONFIRMING)).thenReturn(accept);

        TaskView answered = service.accept(CORA, ADDRESS, SCOPE,
            new DeliveryCall.Accept(TOKEN.toString()), CONFIRMING);

        verify(instances).project(SCOPE, 77L, value, accept);
        assertThat(holding.open()).as("the acceptance ends the hold").isFalse();
        assertThat(List.of(task.state(), task.resolution().orElseThrow()))
            .containsExactly("closed", "accepted");
        assertThat(answered.open()).isEmpty();
    }

    @Test
    void accept_asks_the_part_and_puts_nothing_in_force_where_it_answers_no() {
        List<AcceptedDelivery> asked = new ArrayList<>();
        List<String> writtenWhenAsked = new ArrayList<>();
        InstanceRepository instanceRows = Mockito.mock(InstanceRepository.class);
        when(instanceRows.lockInstance(SCOPE, "sprint", 4L)).thenReturn(Optional.of(instance));
        service = new DeliveryService(tasks, instanceRows, holdings, actRows, acts, instances,
            Clock.fixed(NOW, ZoneOffset.UTC), new CommunityControlFieldTypeCheck(),
            new CommunityControlFieldAdditionalStorage(), accepted -> {
                asked.add(accepted);
                writtenWhenAsked.addAll(Mockito.mockingDetails(acts).getInvocations().stream()
                    .map(invocation -> invocation.getMethod().getName()).toList());
                return false;
            });
        Holding holding = holdBy("ada");
        task.claim();
        task.deliver();
        Act pending = act(40L);
        when(tasks.pendingDelivery(SCOPE, 300L)).thenReturn(Optional.of(pending));
        FieldValue value = Mockito.mock(FieldValue.class);
        when(tasks.writtenBy(SCOPE, 40L)).thenReturn(List.of(value));
        Act accept = act(32L);
        when(acts.writeAccept(SCOPE, 77L, 300L, 40L, false, CONFIRMING)).thenReturn(accept);

        service.accept(CORA, ADDRESS, SCOPE, new DeliveryCall.Accept(TOKEN.toString()),
            CONFIRMING);

        assertThat(asked).as("asked once, with the scope, the task and its activity")
            .containsExactly(new AcceptedDelivery(SCOPE, ADDRESS, 9L));
        assertThat(writtenWhenAsked).as("asked before any act is written")
            .doesNotContain("write", "writeAccept");
        verify(acts).writeAccept(SCOPE, 77L, 300L, 40L, false, CONFIRMING);
        verify(instances, never()).project(any(), anyLong(), any(), any());
        verify(instances, never()).projectLists(any(), anyLong(), any());
        assertThat(holding.open()).as("the acceptance ends the hold all the same").isFalse();
        assertThat(List.of(task.state(), task.resolution().orElseThrow()))
            .containsExactly("closed", "accepted");
    }

    @Test
    void rework_and_accept_are_refused_on_a_task_that_is_not_delivered_and_without_a_token() {
        holdBy("ada");
        task.claim();
        assertRefused(() -> service.rework(CORA, ADDRESS, SCOPE,
                new DeliveryCall.Rework(TOKEN.toString(), "r"), CONFIRMING),
            DispatchException.Reason.TRANSITION_NOT_PERMITTED);
        assertRefused(() -> service.accept(CORA, ADDRESS, SCOPE,
                new DeliveryCall.Accept(TOKEN.toString()), CONFIRMING),
            DispatchException.Reason.TRANSITION_NOT_PERMITTED);
        task.deliver();
        assertRefused(() -> service.accept(CORA, ADDRESS, SCOPE,
                new DeliveryCall.Accept(null), CONFIRMING),
            DispatchException.Reason.CONFLICT_TOKEN_MISSING);

        verify(tasks, never()).pendingDelivery(any(), anyLong());
        verify(instances, never()).project(any(), anyLong(), any(), any());
    }

    // -----------------------------------------------------------------------

    private TaskView deliver(Actor actor, String token, DeliveryCall.Returned returned) {
        return service.deliver(actor, ADDRESS, SCOPE,
            new DeliveryCall.Deliver(RECEIPT, token, returned), EXECUTING);
    }

    /** The version of the instance: the activity 9 and a result contract of one number. */
    private void declares() {
        Activity activity = Mockito.mock(Activity.class);
        when(activity.id()).thenReturn(9L);
        ControlField amount = Mockito.mock(ControlField.class);
        when(amount.id()).thenReturn(1L);
        when(amount.name()).thenReturn("amount");
        when(amount.type()).thenReturn("number");
        when(amount.enumerationId()).thenReturn(Optional.empty());
        ContractField row = Mockito.mock(ContractField.class);
        when(row.activityId()).thenReturn(Optional.of(9L));
        when(row.controlFieldId()).thenReturn(1L);
        when(instances.declared(SCOPE, instance)).thenReturn(new DefinitionRepository.Declared(
            Mockito.mock(DefinitionVersion.class), List.of(activity), List.of(), List.of(),
            List.of(), List.of(amount), List.of(row)));
    }

    private Holding holdBy(String claimant) {
        long id = 5L + held.size();
        long claimAct = 9L + held.size();
        Holding holding = withId(new Holding(SCOPE, 300L, claimAct), id);
        held.add(holding);
        when(holdings.youngestLease(SCOPE, id))
            .thenReturn(Optional.of(new Lease(SCOPE, id, claimAct, NOW.plusSeconds(60))));
        when(holdings.youngestReceipt(SCOPE, id))
            .thenReturn(Optional.of(new IssuedReceipt(SCOPE, id, RECEIPT, NOW)));
        Act claim = Mockito.mock(Act.class);
        when(claim.actorSubject()).thenReturn(claimant);
        when(actRows.find(SCOPE, claimAct)).thenReturn(Optional.of(claim));
        return holding;
    }

    private static Act act(long id) {
        Act act = Mockito.mock(Act.class);
        when(act.id()).thenReturn(id);
        when(act.at()).thenReturn(ACT_AT);
        return act;
    }

    private static void assertRefused(Runnable call, DispatchException.Reason reason) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(DispatchException.class,
            refused -> assertThat(refused.reason()).isEqualTo(reason));
    }

    private static void setField(Object row, String name, Object value) {
        try {
            Field field = row.getClass().getDeclaredField(name);
            field.setAccessible(true);
            field.set(row, value);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** A row with the surrogate the store would have drawn for it. */
    private static <T> T withId(T row, long id) {
        try {
            Field field = RuntimeRow.class.getDeclaredField("id");
            field.setAccessible(true);
            field.set(row, id);
            return row;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
