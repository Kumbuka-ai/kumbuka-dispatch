/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.repository.ActRepository;
import ai.kumbuka.dispatch.repository.HoldingRepository;
import ai.kumbuka.dispatch.repository.InstanceRepository;
import ai.kumbuka.dispatch.repository.TaskRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mockito;

import java.lang.reflect.Field;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * The record of a take-up the part that admits it did not admit, as {@link
 * TakeUpService} makes it (REA-0029 D12 (2)), over a mocked {@link
 * HoldingService} or over the holding service and the writer of acts as they
 * are, against mocked repositories.
 *
 * <ul>
 *   <li><b>P4</b> The refusal a claim is answered with comes from the
 *       decision alone, and only once the act is written; where the record
 *       looks the task up again and does not find it, the claim fails as an
 *       unexpected failure, never as a typed refusal, and nothing it raises
 *       carries the reason or the address. The write of the act raises no
 *       refusal of its own.</li>
 *   <li><b>P6</b> {@link TakeUpDecision} and the records that hold one name
 *       the outcome and whether a reason is there, never the reason.</li>
 * </ul>
 */
class TakeUpRecordModuleTest {

    private static final String REASON = "zz-module-reason-7731: not for this caller";
    private static final UUID SCOPE = UUID.fromString("00000000-0000-0000-0000-0000000000ef");
    private static final TaskAddress ADDRESS =
        new TaskAddress(new InstanceAddress("probe", "sprint", 4), 1);
    private static final Actor ADA = new Actor("ada", DispatchPermission.TASK_EXECUTE);
    private static final Provenance PROVENANCE = new Provenance("ada", null,
        DispatchPermission.TASK_EXECUTE, Provenance.Path.INTERFACE, null);
    private static final HoldingService.Claim CLAIM =
        new HoldingService.Claim(null, IdempotencyKey.NONE);

    // -----------------------------------------------------------------------
    // P4
    // -----------------------------------------------------------------------

    /**
     * The record looks the task up again under its locks and finds no
     * instance, or the instance and no task: the claim fails as an unexpected
     * failure, never as a typed refusal, and nothing it raises carries the
     * reason or the address.
     */
    @Test
    void a_record_that_finds_no_task_fails_the_claim_as_an_unexpected_failure() {
        for (boolean instanceFound : List.of(false, true)) {
            for (TakeUpDecision decision : List.of(TakeUpDecision.hidden(REASON),
                    TakeUpDecision.refused(REASON))) {
                Wired wired = new Wired(decision);
                if (instanceFound) {
                    when(wired.tasks.lockTask(SCOPE, 77L, 1)).thenReturn(Optional.empty());
                } else {
                    when(wired.instances.lockInstance(SCOPE, "sprint", 4L))
                        .thenReturn(Optional.empty());
                }

                Throwable raised = catchThrowable(wired::claim);

                assertThat(raised).as("RED STATE, expected before the fix: the lookup of the "
                        + "record answers NOT_FOUND, a typed refusal without an act. %s, %s "
                        + "found again: a failure that is no refusal", decision.outcome(),
                        instanceFound ? "its instance and no task" : "no instance")
                    .isNotNull().isNotInstanceOf(DispatchException.class);
                assertClean(raised);
                Mockito.verify(wired.actRows, Mockito.never()).append(any());
            }
        }
    }

    /**
     * The write of the act numbers it on the instance the record holds
     * locked and does not look the instance up again, so a lookup that would
     * answer nothing raises no refusal: the act is written and the claim is
     * answered with the refusal of the decision.
     */
    @Test
    void the_act_is_written_on_the_instance_the_record_holds_and_raises_no_refusal() {
        Wired wired = new Wired(TakeUpDecision.refused(REASON));
        when(wired.actRows.lockInstance(SCOPE, 77L)).thenReturn(Optional.empty());

        Throwable raised = catchThrowable(wired::claim);

        assertThat(raised).as("RED STATE, expected before the fix: the write looks the "
                + "instance up again and answers NOT_FOUND. The refusal of the decision")
            .isInstanceOfSatisfying(DispatchException.class, refusal ->
                assertThat(refusal.reason()).isEqualTo(DispatchException.Reason.TAKE_UP_REFUSED));
        ArgumentCaptor<Act> written = ArgumentCaptor.forClass(Act.class);
        Mockito.verify(wired.actRows).append(written.capture());
        assertThat(written.getValue().kind()).as("the act take_up_refused")
            .isEqualTo("take_up_refused");
    }

    @Test
    void the_refusal_comes_from_the_decision_once_the_act_is_written() {
        for (TakeUpDecision decision : List.of(TakeUpDecision.hidden(REASON),
                TakeUpDecision.refused(REASON))) {
            HoldingService holdings = refusing(decision);

            Throwable raised = catchThrowable(() -> new TakeUpService(holdings).claim(ADA,
                ADDRESS, SCOPE, CLAIM, PROVENANCE));

            assertThat(raised).as("RED STATE, expected before the fix: the refusal is the one "
                    + "the record answers, and a record that answers none throws nothing. "
                    + "%s: the refusal of the decision", decision.outcome())
                .isInstanceOfSatisfying(DispatchException.class, refusal ->
                    assertThat(refusal.reason()).isEqualTo(
                        decision.outcome() == TakeUpDecision.Outcome.HIDDEN
                            ? DispatchException.Reason.NOT_FOUND
                            : DispatchException.Reason.TAKE_UP_REFUSED));
            assertThat(String.valueOf(raised.getMessage())).doesNotContain("zz-module");
            InOrder order = Mockito.inOrder(holdings);
            order.verify(holdings).take(ADA, ADDRESS, SCOPE, CLAIM, PROVENANCE);
            order.verify(holdings).recordRefusal(any());
        }
    }

    // -----------------------------------------------------------------------
    // P6
    // -----------------------------------------------------------------------

    @Test
    void a_decision_and_the_records_that_hold_it_never_name_the_reason() {
        TakeUpDecision refused = TakeUpDecision.refused(REASON);
        HoldingService.TakeUpRefusal refusal = new HoldingService.TakeUpRefusal(SCOPE, ADDRESS,
            refused, PROVENANCE);
        HoldingService.Claimed claimed = new HoldingService.Claimed(null, refusal);

        assertThat(List.of(refused.toString(), TakeUpDecision.hidden(REASON).toString(),
                refusal.toString(), claimed.toString()))
            .as("RED STATE, expected before the fix: the record's own toString names the "
                + "reason. No line names it")
            .noneMatch(line -> line.contains("zz-module"));
        assertThat(refused.toString()).as("the outcome and that a reason is there")
            .contains("REFUSED").contains("reason");
        assertThat(TakeUpDecision.admitted().toString()).contains("ADMITTED");
        assertThat(refused).as("equality still holds by the reason")
            .isEqualTo(TakeUpDecision.refused(REASON))
            .isNotEqualTo(TakeUpDecision.refused("another reason"));
    }

    // -----------------------------------------------------------------------

    /** Nothing in the chain of a failure is a refusal or carries the reason or the address. */
    private static void assertClean(Throwable raised) {
        for (Throwable link : chain(raised)) {
            assertThat(link).as("no failure of the chain is a refusal")
                .isNotInstanceOf(DispatchException.class);
            assertThat(String.valueOf(link.getMessage()) + link)
                .as("nothing in the chain carries the reason or the address")
                .doesNotContain("zz-module").doesNotContain(ADDRESS.complete());
        }
    }

    /**
     * The claim as a surface makes it, over the holding service and the
     * writer of acts as they are, against mocked repositories: the claim's
     * transaction stubbed to answer the decision given, so the record runs
     * as it is and finds what the repositories answer.
     */
    private static final class Wired {

        final TaskRepository tasks = Mockito.mock(TaskRepository.class);
        final InstanceRepository instances = Mockito.mock(InstanceRepository.class);
        final ActRepository actRows = Mockito.mock(ActRepository.class);
        private final TakeUpService service;

        Wired(TakeUpDecision decision) {
            HoldingRepository holdingRows = Mockito.mock(HoldingRepository.class);
            Clock clock = Clock.fixed(Instant.parse("2026-12-22T10:00:00.000001Z"),
                ZoneOffset.UTC);
            HoldingService holdings = Mockito.spy(new HoldingService(tasks, instances,
                holdingRows, actRows, new ActService(actRows, clock), clock));
            Mockito.doReturn(new HoldingService.Claimed(null, new HoldingService.TakeUpRefusal(
                    SCOPE, ADDRESS, decision, PROVENANCE)))
                .when(holdings).take(ADA, ADDRESS, SCOPE, CLAIM, PROVENANCE);
            Instance instance = Instance.started(SCOPE, 1L, 4L, 21L, "a title");
            instance.id = 77L;
            when(instances.lockInstance(SCOPE, "sprint", 4L)).thenReturn(Optional.of(instance));
            when(actRows.lockInstance(SCOPE, 77L)).thenReturn(Optional.of(instance));
            Task task = Task.drafted(SCOPE, 77L, 1);
            setId(task, 300L);
            task.release();
            when(tasks.lockTask(SCOPE, 77L, 1)).thenReturn(Optional.of(task));
            service = new TakeUpService(holdings);
        }

        void claim() {
            service.claim(ADA, ADDRESS, SCOPE, CLAIM, PROVENANCE);
        }
    }

    private static void setId(Object row, long id) {
        try {
            Field field = RuntimeRow.class.getDeclaredField("id");
            field.setAccessible(true);
            field.set(row, id);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** A holding service whose claim's transaction did not admit the take-up. */
    private static HoldingService refusing(TakeUpDecision decision) {
        HoldingService holdings = Mockito.mock(HoldingService.class);
        when(holdings.take(ADA, ADDRESS, SCOPE, CLAIM, PROVENANCE)).thenReturn(
            new HoldingService.Claimed(null, new HoldingService.TakeUpRefusal(SCOPE, ADDRESS,
                decision, PROVENANCE)));
        return holdings;
    }

    private static List<Throwable> chain(Throwable raised) {
        List<Throwable> links = new ArrayList<>();
        for (Throwable at = raised; at != null && links.size() < 8; at = at.getCause()) {
            links.add(at);
        }
        return links;
    }
}
