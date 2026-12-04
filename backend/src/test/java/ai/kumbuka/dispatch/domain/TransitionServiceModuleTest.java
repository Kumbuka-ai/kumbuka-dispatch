/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.repository.ActRepository;
import ai.kumbuka.dispatch.repository.ElicitationRepository;
import ai.kumbuka.dispatch.repository.HoldingRepository;
import ai.kumbuka.dispatch.repository.InstanceRepository;
import ai.kumbuka.dispatch.repository.TaskRepository;
import org.jspecify.annotations.Nullable;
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
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The decisions of interrupting and closing a task, against mocked
 * repositories and a clock that stands still: what {@code hold}, {@code
 * resume}, {@code fail}, {@code reject} and {@code withdraw} write, from which
 * states as a reader is told them, which hold a closing ends, and why each is
 * refused before it writes. The integration tests hold the same against the
 * store.
 *
 * <p>Every expectation is written here from the order and the catalogue
 * "Transitions of a task": {@code hold} from active, for {@code dependency} or
 * {@code external}, with no lease; {@code resume} from on hold for those two
 * reasons, not parked, with a lease of thirty minutes or the duration named
 * and a reference to the youngest {@code hold}; {@code fail} from active or on
 * hold, by the holder; {@code reject} from open; {@code withdraw} from open,
 * active, on hold or delivered; a closing ends the hold that stands, and a
 * lapsed holding keeps its empty ending act (D27, data model "Lapses").
 */
class TransitionServiceModuleTest {

    private static final UUID SCOPE = UUID.fromString("00000000-0000-0000-0000-0000000000ef");
    private static final Instant NOW = Instant.parse("2026-11-29T10:00:00.000001Z");
    private static final Instant ACT_AT = Instant.parse("2026-11-29T10:00:00.000002Z");
    private static final Instant TOKEN = Instant.parse("2026-11-29T09:00:00Z");
    private static final String STALE = "2001-01-01T00:00:00Z";
    private static final TaskAddress ADDRESS =
        new TaskAddress(new InstanceAddress("probe", "sprint", 4), 1);
    private static final Actor ADA = new Actor("ada", DispatchPermission.TASK_EXECUTE);
    private static final Actor BOB = new Actor("bob", DispatchPermission.TASK_EXECUTE);
    private static final Actor CONSOLE = new Actor("cora", DispatchPermission.TASK_WITHDRAW);
    private static final Provenance PROVENANCE = new Provenance("ada", null,
        DispatchPermission.TASK_EXECUTE, Provenance.Path.INTERFACE, null);
    private static final Actor CORA = new Actor("cora", DispatchPermission.TASK_DECIDE);
    private static final Provenance DECIDING = new Provenance("cora", null,
        DispatchPermission.TASK_DECIDE, Provenance.Path.INTERFACE, null);
    private static final String RECEIPT = "the-receipt-of-ada";
    private static final String REMARK = "a remark";

    private TaskRepository tasks;
    private HoldingRepository holdings;
    private ActRepository actRows;
    private ActService acts;
    private ElicitationRepository elicitations;
    private TransitionService service;
    private Task task;
    private final List<Holding> held = new ArrayList<>();

    @BeforeEach
    void wire() {
        tasks = Mockito.mock(TaskRepository.class);
        InstanceRepository instances = Mockito.mock(InstanceRepository.class);
        holdings = Mockito.mock(HoldingRepository.class);
        actRows = Mockito.mock(ActRepository.class);
        acts = Mockito.mock(ActService.class);
        elicitations = Mockito.mock(ElicitationRepository.class);
        service = new TransitionService(tasks, instances, holdings, actRows, elicitations, acts,
            Clock.fixed(NOW, ZoneOffset.UTC));
        Instance instance = Instance.started(SCOPE, 1L, 4L, 21L, "a title");
        instance.id = 77L;
        when(instances.lockInstance(SCOPE, "sprint", 4L)).thenReturn(Optional.of(instance));
        task = withId(Task.drafted(SCOPE, 77L, 1), 300L);
        task.release();
        when(tasks.lockTask(SCOPE, 77L, 1)).thenReturn(Optional.of(task));
        when(actRows.lastTaskAt(SCOPE, 300L)).thenReturn(Optional.of(TOKEN));
        when(holdings.holdings(SCOPE, 300L)).thenReturn(held);
        Act written = act(30L);
        when(acts.write(any(), anyLong(), any(), any(), any(), any())).thenReturn(written);
    }

    // -----------------------------------------------------------------------
    // hold
    // -----------------------------------------------------------------------

    @Test
    void hold_writes_its_act_with_the_reason_puts_the_task_on_hold_and_writes_no_lease() {
        Holding holding = holdBy("ada", NOW.plusSeconds(60));
        task.claim();
        Act hold = act(20L);
        when(acts.writeHold(SCOPE, 77L, 300L, "dependency", PROVENANCE)).thenReturn(hold);
        ArgumentCaptor<Object> written = ArgumentCaptor.forClass(Object.class);

        TaskView answered = service.hold(ADA, ADDRESS, SCOPE,
            new TransitionService.Hold(RECEIPT, TOKEN.toString(), "dependency", REMARK),
            PROVENANCE);

        assertThat(List.of(task.state(), task.holdReason().orElseThrow()))
            .containsExactly("on_hold", "dependency");
        assertThat(holding.open()).as("the holding stays open").isTrue();
        verify(tasks).insert(written.capture());
        assertThat(written.getAllValues()).as("the remark, and no lease")
            .hasSize(1).first().isInstanceOf(Content.class);
        assertThat(answered.standing().holdReason()).isEqualTo("dependency");
        assertThat(answered.standing().leaseExpiresAt()).as("no lease runs on hold").isNull();
        assertThat(answered.open()).as("its holder may resume or fail it")
            .containsExactly(TaskCall.RESUME, TaskCall.FAIL);
    }

    @Test
    void a_task_on_hold_keeps_its_holder_after_its_last_lease_ended() {
        holdBy("ada", NOW.minusSeconds(60));
        task.claim();
        task.hold("external");

        assertRefused(() -> service.fail(BOB, ADDRESS, SCOPE,
                new TransitionService.Fail(RECEIPT, TOKEN.toString(), REMARK), PROVENANCE),
            DispatchException.Reason.CLAIM_HELD);
        assertThat(EffectiveState.of("active", null, false,
                List.of(new EffectiveState.Line(false, NOW.minusSeconds(60))), NOW).state())
            .as("RED STATE, observed: a derivation that ignores the stored state lapses the "
                + "same holding and opens the task")
            .isEqualTo("open");
        verify(acts, never()).write(any(), anyLong(), any(), any(), any(), any());
    }

    @Test
    void hold_is_refused_off_active_without_its_receipt_by_another_and_under_a_stale_token() {
        holdBy("ada", NOW.plusSeconds(60));
        task.claim();
        assertRefused(() -> hold(ADA, "another-receipt", TOKEN.toString()),
            DispatchException.Reason.RECEIPT_MISMATCH);
        assertRefused(() -> hold(BOB, RECEIPT, TOKEN.toString()),
            DispatchException.Reason.CLAIM_HELD);
        assertRefused(() -> hold(ADA, RECEIPT, STALE), DispatchException.Reason.CONFLICT_TOKEN_STALE);
        assertRefused(() -> hold(ADA, RECEIPT, null),
            DispatchException.Reason.CONFLICT_TOKEN_MISSING);
        task.hold("dependency");
        assertRefused(() -> hold(ADA, RECEIPT, TOKEN.toString()),
            DispatchException.Reason.TRANSITION_NOT_PERMITTED);
        verify(acts, never()).writeHold(any(), anyLong(), anyLong(), anyString(), any());
        verify(tasks, never()).insert(any());
    }

    // -----------------------------------------------------------------------
    // resume
    // -----------------------------------------------------------------------

    @Test
    void resume_refers_to_the_youngest_hold_and_writes_a_lease_of_thirty_minutes_or_as_named() {
        holdBy("ada", NOW.minusSeconds(60));
        task.claim();
        task.hold("dependency");
        Act hold = act(15L);
        when(holdings.youngestHold(SCOPE, 300L)).thenReturn(Optional.of(hold));
        Act resume = act(21L, ACT_AT);
        when(acts.write(SCOPE, 77L, Act.Kind.RESUME, Act.State.ACTIVE, 300L, PROVENANCE, 15L))
            .thenReturn(resume);
        ArgumentCaptor<Object> written = ArgumentCaptor.forClass(Object.class);

        service.resume(ADA, ADDRESS, SCOPE,
            new TransitionService.Resume(RECEIPT, TOKEN.toString(), null), PROVENANCE);
        assertThat(List.of(task.state(), String.valueOf(task.holdReason().orElse(null))))
            .as("active, its hold reason emptied").containsExactly("active", "null");

        task.hold("external");
        service.resume(ADA, ADDRESS, SCOPE,
            new TransitionService.Resume(RECEIPT, TOKEN.toString(), Duration.ofHours(2)),
            PROVENANCE);
        verify(tasks, Mockito.times(2)).insert(written.capture());
        assertThat(written.getAllValues()).extracting(row -> ((Lease) row).expiresAt())
            .as("thirty minutes after the act, then two hours as named")
            .containsExactly(Instant.parse("2026-11-29T10:30:00.000002Z"),
                Instant.parse("2026-11-29T12:00:00.000002Z"));
    }

    @Test
    void resume_is_refused_on_a_question_a_parked_task_and_an_active_one() {
        holdBy("ada", NOW.plusSeconds(60));
        task.claim();
        assertRefused(() -> resume(ADA), DispatchException.Reason.TRANSITION_NOT_PERMITTED);

        task.hold("question");
        assertRefused(() -> resume(ADA), DispatchException.Reason.TRANSITION_NOT_PERMITTED);

        task.claim();
        lapsedHoldings("ada");
        assertRefused(() -> resume(ADA), DispatchException.Reason.TRANSITION_NOT_PERMITTED);
        verify(acts, never()).write(any(), anyLong(), any(), any(), any(), any(), any());
        verify(tasks, never()).insert(any());
    }

    // -----------------------------------------------------------------------
    // ask
    // -----------------------------------------------------------------------

    @Test
    @SuppressWarnings("unchecked")
    void ask_writes_its_act_and_the_bundle_under_it_and_puts_the_task_on_hold_without_a_lease() {
        Holding holding = holdBy("ada", NOW.plusSeconds(60));
        task.claim();
        Act asked = act(25L);
        when(acts.writeAsk(SCOPE, 77L, 300L, true, PROVENANCE)).thenReturn(asked);
        long[] drawn = {40L};
        when(elicitations.insert(any(ElicitationQuestion.class)))
            .thenAnswer(call -> withId(call.getArgument(0), drawn[0]++));
        ArgumentCaptor<ElicitationQuestion> questions =
            ArgumentCaptor.forClass(ElicitationQuestion.class);
        ArgumentCaptor<List<ElicitationOption>> options = ArgumentCaptor.forClass(List.class);

        TaskView answered = service.ask(ADA, ADDRESS, SCOPE, ask(RECEIPT, TOKEN.toString(),
            List.of(freeText("q1"), choice("q2", Question.Selection.ONE, false))), PROVENANCE);

        assertThat(List.of(task.state(), task.holdReason().orElseThrow()))
            .as("on hold for a question").containsExactly("on_hold", "question");
        assertThat(holding.open()).as("the holding stays open").isTrue();
        verify(elicitations, Mockito.times(2)).insert(questions.capture());
        assertThat(questions.getAllValues()).extracting(ElicitationQuestion::ordinal)
            .as("each question at its place from 1").containsExactly(1, 2);
        assertThat(questions.getAllValues()).extracting(ElicitationQuestion::askActId)
            .as("under the act ask").containsOnly(25L);
        verify(elicitations, Mockito.times(2)).insert(options.capture(),
            any(ElicitationContent.class));
        assertThat(options.getAllValues().get(0)).as("a question answered in free text alone "
            + "offers no option").isEmpty();
        assertThat(options.getAllValues().get(1))
            .extracting(ElicitationOption::ordinal, ElicitationOption::questionId)
            .as("the options of the second, at their places, on their question")
            .containsExactly(org.assertj.core.groups.Tuple.tuple(1, 41L),
                org.assertj.core.groups.Tuple.tuple(2, 41L));
        verify(tasks, never()).insert(any());
        assertThat(answered.standing().leaseExpiresAt()).as("no lease runs on hold").isNull();
        assertThat(answered.open()).as("its holder may fail it; answer comes with T8")
            .containsExactly(TaskCall.FAIL);
    }

    @Test
    void ask_is_refused_as_a_transition_where_the_task_is_not_active() {
        assertRefused(() -> ask(ADA, RECEIPT, TOKEN.toString()),
            DispatchException.Reason.TRANSITION_NOT_PERMITTED);

        holdBy("ada", NOW.plusSeconds(60));
        task.claim();
        task.hold("dependency");
        assertRefused(() -> ask(ADA, RECEIPT, TOKEN.toString()),
            DispatchException.Reason.TRANSITION_NOT_PERMITTED);
        task.hold("question");
        assertRefused(() -> ask(ADA, RECEIPT, TOKEN.toString()),
            DispatchException.Reason.TRANSITION_NOT_PERMITTED);
        assertRefused(() -> ask(BOB, RECEIPT, TOKEN.toString()),
            DispatchException.Reason.TRANSITION_NOT_PERMITTED);

        task.claim();
        lapsedHoldings("ada");
        assertRefused(() -> ask(ADA, RECEIPT, TOKEN.toString()),
            DispatchException.Reason.TRANSITION_NOT_PERMITTED);

        open();
        stored("delivered");
        assertRefused(() -> ask(ADA, RECEIPT, TOKEN.toString()),
            DispatchException.Reason.TRANSITION_NOT_PERMITTED);
        task.close("withdrawn");
        assertRefused(() -> ask(ADA, RECEIPT, TOKEN.toString()),
            DispatchException.Reason.TRANSITION_NOT_PERMITTED);
        task = withId(Task.drafted(SCOPE, 77L, 1), 300L);
        when(tasks.lockTask(SCOPE, 77L, 1)).thenReturn(Optional.of(task));
        assertRefused(() -> ask(ADA, RECEIPT, TOKEN.toString()),
            DispatchException.Reason.TRANSITION_NOT_PERMITTED);
        verify(acts, never()).writeAsk(any(), anyLong(), anyLong(), Mockito.anyBoolean(), any());
        verify(elicitations, never()).insert(any(ElicitationQuestion.class));
    }

    @Test
    void ask_on_an_active_or_lapsed_task_answers_as_a_holders_call_does() {
        holdBy("ada", NOW.minusSeconds(1));
        task.claim();
        assertRefused(() -> ask(ADA, RECEIPT, TOKEN.toString()),
            DispatchException.Reason.LEASE_LAPSED);
        assertRefused(() -> ask(BOB, RECEIPT, TOKEN.toString()),
            DispatchException.Reason.CLAIM_REQUIRED);

        held.clear();
        holdBy("ada", NOW.plusSeconds(60));
        assertRefused(() -> ask(BOB, RECEIPT, TOKEN.toString()),
            DispatchException.Reason.CLAIM_HELD);
        assertRefused(() -> ask(ADA, "another-receipt", TOKEN.toString()),
            DispatchException.Reason.RECEIPT_MISMATCH);
        assertRefused(() -> ask(ADA, RECEIPT, STALE),
            DispatchException.Reason.CONFLICT_TOKEN_STALE);
        assertRefused(() -> ask(ADA, RECEIPT, null),
            DispatchException.Reason.CONFLICT_TOKEN_MISSING);
        verify(acts, never()).writeAsk(any(), anyLong(), anyLong(), Mockito.anyBoolean(), any());
        assertThat(task.state()).as("the task stays active").isEqualTo("active");
    }

    // -----------------------------------------------------------------------
    // answer
    // -----------------------------------------------------------------------

    @Test
    @SuppressWarnings("unchecked")
    void answer_writes_its_act_its_rows_and_thirty_minutes_on_the_hold_that_stands() {
        Holding holding = holdBy("ada", NOW.minusSeconds(3600));
        task.claim();
        task.hold("question");
        asked();
        Act answer = act(26L, ACT_AT);
        when(acts.writeAnswer(SCOPE, 77L, 300L, Reply.Outcome.ANSWERED, DECIDING))
            .thenReturn(answer);
        long[] drawn = {60L};
        when(elicitations.insertAnswer(any(ElicitationAnswer.class)))
            .thenAnswer(call -> withId(call.getArgument(0), drawn[0]++));
        ArgumentCaptor<Object> lease = ArgumentCaptor.forClass(Object.class);
        ArgumentCaptor<List<ElicitationAnswerOption>> choices = ArgumentCaptor.forClass(List.class);
        List<List<String>> bundles = new ArrayList<>();

        TaskView answered = service.answer(CORA, ADDRESS, SCOPE,
            new TransitionService.Answer(TOKEN.toString(), bundle -> {
                bundles.add(bundle.stream().map(Reply.Asked::identifier).toList());
                return new Reply(Reply.Outcome.ANSWERED, List.of(
                    new Reply.Entry(bundle.get(0), List.of(), REMARK),
                    new Reply.Entry(bundle.get(1), List.of(bundle.get(1).options().get(1)),
                        null)));
            }), DECIDING);

        assertThat(bundles).as("the check gets the youngest bundle, in its order")
            .containsExactly(List.of("q1", "q2"));
        assertThat(List.of(task.state(), String.valueOf(task.holdReason().orElse(null))))
            .as("active, its hold reason emptied").containsExactly("active", "null");
        assertThat(holding.open()).as("the holding stays open").isTrue();
        verify(tasks).insert(lease.capture());
        assertThat(((Lease) lease.getValue()).expiresAt())
            .as("thirty minutes after the act, on the hold that stands, whatever the claim said")
            .isEqualTo(Instant.parse("2026-11-29T10:30:00.000002Z"));
        verify(elicitations, Mockito.times(2)).insertAnswer(any(ElicitationAnswer.class));
        verify(elicitations).insertChoices(choices.capture());
        assertThat(choices.getValue()).extracting(ElicitationAnswerOption::answerId,
                ElicitationAnswerOption::optionId)
            .as("the option chosen, on the answer to its question")
            .containsExactly(org.assertj.core.groups.Tuple.tuple(61L, 52L));
        verify(elicitations).insertText(any(ElicitationContent.class));
        assertThat(answered.standing().receipt()).as("no receipt is handed out").isNull();
    }

    @Test
    void a_declined_answer_writes_its_act_and_the_lease_and_no_row_under_it() {
        holdBy("ada", NOW.minusSeconds(3600));
        task.claim();
        task.hold("question");
        asked();
        Act declined = act(26L, ACT_AT);
        when(acts.writeAnswer(SCOPE, 77L, 300L, Reply.Outcome.DECLINED, DECIDING))
            .thenReturn(declined);

        service.answer(CORA, ADDRESS, SCOPE, new TransitionService.Answer(TOKEN.toString(),
            bundle -> new Reply(Reply.Outcome.DECLINED, List.of())), DECIDING);

        assertThat(task.state()).isEqualTo("active");
        verify(tasks).insert(any(Lease.class));
        verify(elicitations, never()).insertAnswer(any());
        verify(elicitations, never()).insertText(any());
    }

    @Test
    void answer_is_refused_off_a_question_and_by_its_token_before_its_check_runs() {
        assertRefused(() -> answer(TOKEN.toString()),
            DispatchException.Reason.TRANSITION_NOT_PERMITTED);
        holdBy("ada", NOW.plusSeconds(60));
        task.claim();
        assertRefused(() -> answer(TOKEN.toString()),
            DispatchException.Reason.TRANSITION_NOT_PERMITTED);
        task.hold("dependency");
        assertRefused(() -> answer(TOKEN.toString()),
            DispatchException.Reason.TRANSITION_NOT_PERMITTED);
        task.hold("question");
        assertRefused(() -> answer(STALE), DispatchException.Reason.CONFLICT_TOKEN_STALE);
        assertRefused(() -> answer(null), DispatchException.Reason.CONFLICT_TOKEN_MISSING);
        task.claim();
        lapsedHoldings("ada");
        assertRefused(() -> answer(TOKEN.toString()),
            DispatchException.Reason.TRANSITION_NOT_PERMITTED);

        verify(elicitations, never()).youngestAsk(any(), anyLong());
        verify(acts, never()).writeAnswer(any(), anyLong(), anyLong(), any(), any());
        verify(tasks, never()).insert(any());
    }

    @Test
    void a_reply_beyond_its_bundle_is_a_defect_and_writes_nothing() {
        holdBy("ada", NOW.minusSeconds(3600));
        task.claim();
        task.hold("question");
        asked();
        Reply.Asked foreign = new Reply.Asked(99L, "q9", 1, Question.Selection.NONE, false,
            true, List.of());

        assertThatThrownBy(() -> service.answer(CORA, ADDRESS, SCOPE,
                new TransitionService.Answer(TOKEN.toString(), bundle -> new Reply(
                    Reply.Outcome.ANSWERED, List.of(new Reply.Entry(foreign, List.of(), "t")))),
                DECIDING))
            .isInstanceOf(IllegalStateException.class);
        verify(acts, never()).writeAnswer(any(), anyLong(), anyLong(), any(), any());
        assertThat(task.state()).isEqualTo("on_hold");
    }

    // -----------------------------------------------------------------------
    // fail
    // -----------------------------------------------------------------------

    @Test
    void fail_closes_an_active_and_a_held_task_as_failed_ends_the_holding_and_keeps_the_remark() {
        Holding active = holdBy("ada", NOW.plusSeconds(60));
        task.claim();
        Act fail = act(22L);
        when(acts.write(SCOPE, 77L, Act.Kind.FAIL, Act.State.CLOSED, 300L, PROVENANCE))
            .thenReturn(fail);
        ArgumentCaptor<Object> written = ArgumentCaptor.forClass(Object.class);

        service.fail(ADA, ADDRESS, SCOPE,
            new TransitionService.Fail(RECEIPT, TOKEN.toString(), REMARK), PROVENANCE);
        assertThat(List.of(task.state(), task.resolution().orElseThrow()))
            .containsExactly("closed", "failed");
        assertThat(active.open()).as("the act fail ended the holding").isFalse();
        verify(tasks).insert(written.capture());
        assertThat(written.getValue()).isInstanceOf(Content.class);

        task = withId(Task.drafted(SCOPE, 77L, 1), 300L);
        when(tasks.lockTask(SCOPE, 77L, 1)).thenReturn(Optional.of(task));
        Holding onHold = holdBy("ada", NOW.minusSeconds(60));
        task.claim();
        task.hold("external");
        service.fail(ADA, ADDRESS, SCOPE,
            new TransitionService.Fail(RECEIPT, TOKEN.toString(), REMARK), PROVENANCE);
        assertThat(List.of(task.state(), String.valueOf(task.holdReason().orElse(null))))
            .as("closed from on hold, its hold reason emptied").containsExactly("closed", "null");
        assertThat(onHold.open()).isFalse();
    }

    @Test
    void fail_on_a_parked_task_is_refused_as_without_a_hold_and_under_a_stale_token_as_stale() {
        task.claim();
        lapsedHoldings("ada");
        assertRefused(() -> fail(ADA, TOKEN.toString()), DispatchException.Reason.LEASE_LAPSED);
        assertRefused(() -> fail(BOB, TOKEN.toString()), DispatchException.Reason.CLAIM_REQUIRED);

        held.clear();
        holdBy("ada", NOW.plusSeconds(60));
        assertRefused(() -> fail(ADA, STALE), DispatchException.Reason.CONFLICT_TOKEN_STALE);
        assertRefused(() -> fail(ADA, null), DispatchException.Reason.CONFLICT_TOKEN_MISSING);
        verify(acts, never()).write(any(), anyLong(), any(), any(), any(), any());
        verify(tasks, never()).insert(any());
    }

    // -----------------------------------------------------------------------
    // reject
    // -----------------------------------------------------------------------

    @Test
    void reject_closes_an_open_a_deferred_and_a_lapsed_task_and_keeps_the_lapsed_holding_open() {
        Act reject = act(23L);
        when(acts.write(SCOPE, 77L, Act.Kind.REJECT, Act.State.CLOSED, 300L, PROVENANCE))
            .thenReturn(reject);
        reject(ADA, TOKEN.toString());
        assertThat(List.of(task.state(), task.resolution().orElseThrow()))
            .containsExactly("closed", "rejected");

        open();
        task.defer(NOW.plusSeconds(3600));
        reject(ADA, TOKEN.toString());
        assertThat(task.notBefore()).as("a deferred task is rejected, its instant emptied")
            .isEmpty();

        open();
        Holding lapsed = holdBy("bob", NOW.minusSeconds(1));
        task.claim();
        reject(ADA, TOKEN.toString());
        assertThat(task.resolution()).contains("rejected");
        assertThat(lapsed.open()).as("a lapsed holding keeps its empty ending act").isTrue();
        verify(tasks, Mockito.times(3)).insert(any(Content.class));
    }

    @Test
    void reject_is_refused_on_an_active_a_draft_and_a_closed_task_and_without_a_token() {
        holdBy("bob", NOW.plusSeconds(60));
        task.claim();
        assertRefused(() -> reject(BOB, TOKEN.toString()),
            DispatchException.Reason.TRANSITION_NOT_PERMITTED);
        assertRefused(() -> reject(ADA, TOKEN.toString()),
            DispatchException.Reason.TRANSITION_NOT_PERMITTED);
        held.clear();
        task.release();
        assertRefused(() -> reject(ADA, null), DispatchException.Reason.CONFLICT_TOKEN_MISSING);
        assertRefused(() -> reject(ADA, STALE), DispatchException.Reason.CONFLICT_TOKEN_STALE);
        task.close("accepted");
        assertRefused(() -> reject(ADA, TOKEN.toString()),
            DispatchException.Reason.TRANSITION_NOT_PERMITTED);
        task = withId(Task.drafted(SCOPE, 77L, 1), 300L);
        when(tasks.lockTask(SCOPE, 77L, 1)).thenReturn(Optional.of(task));
        assertRefused(() -> reject(ADA, TOKEN.toString()),
            DispatchException.Reason.TRANSITION_NOT_PERMITTED);
        verify(acts, never()).write(any(), anyLong(), any(), any(), any(), any());
    }

    // -----------------------------------------------------------------------
    // withdraw, and the cascade
    // -----------------------------------------------------------------------

    @Test
    void withdraw_closes_a_task_from_each_state_it_takes_and_ends_the_hold_that_stands() {
        Act withdraw = act(24L);
        when(acts.write(SCOPE, 77L, Act.Kind.WITHDRAW, Act.State.CLOSED, 300L, PROVENANCE))
            .thenReturn(withdraw);
        withdraw(TOKEN.toString());
        assertThat(task.resolution()).as("from open").contains("withdrawn");

        open();
        Holding active = holdBy("ada", NOW.plusSeconds(60));
        task.claim();
        withdraw(TOKEN.toString());
        assertThat(active.open()).as("from active, the holding ended").isFalse();

        open();
        Holding onHold = holdBy("ada", NOW.minusSeconds(60));
        task.claim();
        task.hold("dependency");
        withdraw(TOKEN.toString());
        assertThat(onHold.open()).as("from on hold, the holding ended").isFalse();

        open();
        Holding delivered = holdBy("ada", NOW.minusSeconds(60));
        stored("delivered");
        withdraw(TOKEN.toString());
        assertThat(delivered.open()).as("from delivered, the holding ended").isFalse();

        open();
        task.claim();
        lapsedHoldings("ada");
        withdraw(TOKEN.toString());
        assertThat(held).as("from parked, every lapsed holding keeps its empty ending act")
            .allMatch(Holding::open);
        assertThat(List.of(task.state(), String.valueOf(task.parked())))
            .containsExactly("closed", "false");
    }

    @Test
    void a_stored_park_is_closed_and_withdraw_is_refused_on_a_draft_and_a_closed_task() {
        Act withdraw = act(24L);
        when(acts.write(SCOPE, 77L, Act.Kind.WITHDRAW, Act.State.CLOSED, 300L, PROVENANCE))
            .thenReturn(withdraw);
        task.hold("external");
        setField(task, "parked", true);
        withdraw(TOKEN.toString());
        assertThat(List.of(task.state(), String.valueOf(task.parked()),
                String.valueOf(task.holdReason().orElse(null))))
            .as("the park the copy stored is closed").containsExactly("closed", "false", "null");

        assertRefused(() -> withdraw(TOKEN.toString()),
            DispatchException.Reason.TRANSITION_NOT_PERMITTED);
        task = withId(Task.drafted(SCOPE, 77L, 1), 300L);
        when(tasks.lockTask(SCOPE, 77L, 1)).thenReturn(Optional.of(task));
        assertRefused(() -> withdraw(TOKEN.toString()),
            DispatchException.Reason.TRANSITION_NOT_PERMITTED);
        open();
        assertRefused(() -> withdraw(STALE), DispatchException.Reason.CONFLICT_TOKEN_STALE);
        assertRefused(() -> withdraw(null), DispatchException.Reason.CONFLICT_TOKEN_MISSING);
    }

    @Test
    void the_cascade_of_a_closing_ends_the_hold_that_stands_and_leaves_a_lapsed_one() {
        Holding running = holdBy("ada", NOW.plusSeconds(60));
        task.claim();
        service.endHold(SCOPE, task, 99L);
        assertThat(running.open()).as("the cascaded withdraw ends the running hold").isFalse();

        held.clear();
        Holding lapsed = holdBy("ada", NOW.minusSeconds(1));
        service.endHold(SCOPE, task, 99L);
        assertThat(lapsed.open()).as("and a lapsed one keeps its empty ending act").isTrue();
    }

    // -----------------------------------------------------------------------

    /** The task opened afresh, with no holding. */
    private void open() {
        task = withId(Task.drafted(SCOPE, 77L, 1), 300L);
        task.release();
        when(tasks.lockTask(SCOPE, 77L, 1)).thenReturn(Optional.of(task));
        held.clear();
    }

    /** One more open holding of the task by a claimant, its lease ending then, and the receipt. */
    private Holding holdBy(String claimant, Instant leaseEnd) {
        long id = 5L + held.size();
        long claimAct = 9L + held.size();
        Holding holding = withId(new Holding(SCOPE, 300L, claimAct), id);
        held.add(holding);
        when(holdings.youngestLease(SCOPE, id))
            .thenReturn(Optional.of(new Lease(SCOPE, id, claimAct, leaseEnd)));
        when(holdings.youngestReceipt(SCOPE, id))
            .thenReturn(Optional.of(new IssuedReceipt(SCOPE, id, RECEIPT, NOW)));
        Act claim = Mockito.mock(Act.class);
        when(claim.actorSubject()).thenReturn(claimant);
        when(actRows.find(SCOPE, claimAct)).thenReturn(Optional.of(claim));
        return holding;
    }

    /** Three lapsed holdings, the youngest by the claimant: the task is parked. */
    private void lapsedHoldings(String lastClaimant) {
        held.clear();
        holdBy("bob", NOW.minusSeconds(3));
        holdBy("bob", NOW.minusSeconds(2));
        holdBy(lastClaimant, NOW.minusSeconds(1));
    }

    private TaskView hold(Actor actor, String receipt, @Nullable String token) {
        return service.hold(actor, ADDRESS, SCOPE,
            new TransitionService.Hold(receipt, token, "external", null), PROVENANCE);
    }

    private TaskView ask(Actor actor, String receipt, @Nullable String token) {
        return service.ask(actor, ADDRESS, SCOPE, ask(receipt, token, List.of(freeText("q1"))),
            PROVENANCE);
    }

    private static TransitionService.Ask ask(String receipt, @Nullable String token,
                                             List<Question> questions) {
        return new TransitionService.Ask(receipt, token, true, questions);
    }

    private static Question freeText(String id) {
        return new Question(id, "what do you need?", Question.Selection.NONE, true, false,
            List.of());
    }

    private static Question choice(String id, Question.Selection selection, boolean freeText) {
        return new Question(id, "which one?", selection, false, freeText, List.of(
            new Question.Option("a", "the first"), new Question.Option("b", "the second")));
    }

    /**
     * The youngest act ask of the task, 25, with its bundle: q1 answered in
     * free text alone, and q2 of the options 51 and 52.
     */
    private void asked() {
        Act ask = act(25L);
        when(elicitations.youngestAsk(SCOPE, 300L)).thenReturn(Optional.of(ask));
        ElicitationQuestion first = withId(new ElicitationQuestion(SCOPE, 25L, 1,
            freeText("q1")), 40L);
        ElicitationQuestion second = withId(new ElicitationQuestion(SCOPE, 25L, 2,
            choice("q2", Question.Selection.ONE, false)), 41L);
        when(elicitations.questions(SCOPE, 25L)).thenReturn(List.of(first, second));
        when(elicitations.options(SCOPE, List.of(40L, 41L))).thenReturn(List.of(
            withId(new ElicitationOption(SCOPE, 41L, 1, new Question.Option("a", "the first")),
                51L),
            withId(new ElicitationOption(SCOPE, 41L, 2, new Question.Option("b", "the second")),
                52L)));
    }

    private TaskView answer(@Nullable String token) {
        return service.answer(CORA, ADDRESS, SCOPE,
            new TransitionService.Answer(token, bundle -> {
                throw new AssertionError("the answer was checked before the state and the token");
            }), DECIDING);
    }

    private TaskView resume(Actor actor) {
        return service.resume(actor, ADDRESS, SCOPE,
            new TransitionService.Resume(RECEIPT, TOKEN.toString(), null), PROVENANCE);
    }

    private TaskView fail(Actor actor, @Nullable String token) {
        return service.fail(actor, ADDRESS, SCOPE,
            new TransitionService.Fail(RECEIPT, token, REMARK), PROVENANCE);
    }

    private TaskView reject(Actor actor, @Nullable String token) {
        return service.reject(actor, ADDRESS, SCOPE, new TransitionService.Reject(token, REMARK),
            PROVENANCE);
    }

    private TaskView withdraw(@Nullable String token) {
        return service.withdraw(CONSOLE, ADDRESS, SCOPE,
            new TransitionService.Withdraw(token, null), PROVENANCE);
    }

    /** The task in a state no call of this service writes yet, as the store would hold it. */
    private void stored(String state) {
        setField(task, "state", state);
    }

    private static Act act(long id) {
        return act(id, ACT_AT);
    }

    private static Act act(long id, Instant at) {
        Act act = Mockito.mock(Act.class);
        when(act.id()).thenReturn(id);
        when(act.at()).thenReturn(at);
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
