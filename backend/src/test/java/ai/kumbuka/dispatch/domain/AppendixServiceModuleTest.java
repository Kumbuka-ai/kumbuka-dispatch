/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.repository.ActRepository;
import ai.kumbuka.dispatch.repository.AppendixRepository;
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
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The appendices of a task against mocked repositories and a mocked writer of
 * acts (REA-0010 D46): what {@code appendix_attach} writes in each state that
 * takes it, for whom, and what it refuses before it writes anything; what a
 * repeat under a key answers; and how {@code read_appendices} pages. That the
 * rows stand in the store as written, under the service role and the real
 * lock, is {@code AppendixCallsIT}'s and {@code AppendixConcurrencyIT}'s.
 *
 * <p>Every expectation is written here from the order: the states, the
 * ordinal the store hands out under the lock, the token left as it was, and
 * the reasons of the refusals.
 */
class AppendixServiceModuleTest {

    private static final UUID SCOPE = UUID.fromString("00000000-0000-0000-0000-0000000000ee");
    private static final String SELECTOR = "sprint";
    private static final long INSTANCE = 77L;
    private static final long TASK = 501L;
    private static final long SEND = 700L;
    private static final long CLAIM = 710L;
    private static final long HOLDING = 720L;
    private static final Instant NOW = Instant.parse("2026-12-03T08:00:00.000001Z");
    private static final Instant TOKEN = Instant.parse("2026-12-03T07:00:00.000001Z");
    private static final String MEASUREMENT = "a measurement";
    private static final String ACTIVE = "active";
    private static final String THE_BODY = "the body";
    private static final String MARKDOWN = "text/markdown";
    private static final InstanceAddress AT = new InstanceAddress("probe", SELECTOR, 4);
    private static final TaskAddress FIRST = new TaskAddress(AT, 1);
    private static final Actor ADA = new Actor("ada", DispatchPermission.TASK_APPENDIX_ATTACH);
    private static final Actor HAL = new Actor("hal", DispatchPermission.TASK_APPENDIX_ATTACH);
    private static final Actor EVE = new Actor("eve", DispatchPermission.TASK_APPENDIX_ATTACH);
    private static final Provenance PROVENANCE = new Provenance("ada", null,
        DispatchPermission.TASK_APPENDIX_ATTACH, Provenance.Path.INTERFACE, null);
    private static final AppendixService.Attach ATTACH = new AppendixService.Attach(
        IdempotencyKey.NONE, MEASUREMENT, THE_BODY);

    private TaskRepository tasks;
    private InstanceRepository instances;
    private HoldingRepository holdings;
    private ActRepository actRows;
    private ActService acts;
    private AppendixRepository appendices;
    private AppendixService service;
    private Instance instance;
    private final List<Appendix> inserted = new ArrayList<>();

    @BeforeEach
    void wire() {
        tasks = Mockito.mock(TaskRepository.class);
        instances = Mockito.mock(InstanceRepository.class);
        holdings = Mockito.mock(HoldingRepository.class);
        actRows = Mockito.mock(ActRepository.class);
        acts = Mockito.mock(ActService.class);
        appendices = Mockito.mock(AppendixRepository.class);
        service = new AppendixService(tasks, instances, holdings, actRows, acts, appendices,
            Clock.fixed(NOW, ZoneOffset.UTC));
        instance = Instance.started(SCOPE, 1L, 4L, 21L, "a title");
        instance.id = INSTANCE;
        when(instances.lockInstance(SCOPE, SELECTOR, 4L)).thenReturn(Optional.of(instance));
        when(tasks.instance(SCOPE, SELECTOR, 4L)).thenReturn(Optional.of(instance));
        when(tasks.spentKey(any(), any(), any(), any())).thenReturn(Optional.empty());
        when(tasks.spendKey(any())).thenReturn(true);
        when(actRows.lastTaskAt(SCOPE, TASK)).thenReturn(Optional.of(TOKEN));
        when(appendices.insert(any())).thenAnswer(call -> {
            Appendix row = call.getArgument(0);
            inserted.add(row);
            return row;
        });
        Act send = Mockito.mock(Act.class);
        when(send.id()).thenReturn(SEND);
        when(send.actorSubject()).thenReturn("ada");
        when(tasks.youngestOfKind(SCOPE, TASK, "send")).thenReturn(Optional.of(send));
    }

    // -----------------------------------------------------------------------
    // appendix_attach
    // -----------------------------------------------------------------------

    @Test
    void the_commissioner_appends_in_open_with_the_next_ordinal_and_the_token_stays() {
        Task task = sent("open");
        when(appendices.nextOrdinal(SCOPE, TASK)).thenReturn(3L);
        writes(Act.State.OPEN);

        Appended appended = service.attach(ADA, FIRST, SCOPE, ATTACH, PROVENANCE);

        assertThat(appended.ordinal()).as("the ordinal the store handed out under the lock")
            .isEqualTo(3L);
        assertThat(appended.task().state()).as("the task keeps its state").isEqualTo("open");
        assertThat(appended.task().conflictToken())
            .as("and its token: the time of its last act but an appendix")
            .isEqualTo(TOKEN.toString());
        assertThat(appended.task().open()).as("the commissioner may append again")
            .contains(TaskCall.APPENDIX_ATTACH);
        assertThat(inserted).singleElement().satisfies(row -> {
            assertThat(List.of(row.taskId(), row.actId(), row.ordinal()))
                .containsExactly(TASK, 800L, 3L);
            assertThat(List.of(row.title(), row.body(), row.mediaType()))
                .containsExactly(MEASUREMENT, THE_BODY, MARKDOWN);
        });
        verify(acts).write(SCOPE, INSTANCE, Act.Kind.APPENDIX_ATTACH, Act.State.OPEN, TASK,
            PROVENANCE);
        assertThat(task.state()).as("the stored projection is untouched").isEqualTo("open");
    }

    @Test
    void every_state_from_open_to_delivered_takes_an_appendix() {
        for (String state : List.of("open", ACTIVE, "on_hold", "delivered")) {
            Mockito.clearInvocations(acts);
            sent(state);
            when(appendices.nextOrdinal(SCOPE, TASK)).thenReturn(1L);
            Act.State stored = Act.State.valueOf(state.toUpperCase(java.util.Locale.ROOT));
            writes(stored);

            Appended appended = service.attach(ADA, FIRST, SCOPE, ATTACH, PROVENANCE);

            assertThat(appended.task().state()).as(state).isEqualTo(state);
            verify(acts).write(SCOPE, INSTANCE, Act.Kind.APPENDIX_ATTACH, stored, TASK,
                PROVENANCE);
        }
        assertThat(inserted).hasSize(4);
    }

    @Test
    void the_holder_appends_and_a_third_identity_is_refused_as_another() {
        sent(ACTIVE);
        holdingOf("hal");
        when(appendices.nextOrdinal(SCOPE, TASK)).thenReturn(1L);
        writes(Act.State.ACTIVE);

        assertThat(service.attach(HAL, FIRST, SCOPE, ATTACH, PROVENANCE).ordinal())
            .as("the holder, who sent nothing, appends").isEqualTo(1L);
        int written = inserted.size();

        assertRefusedWithTask(() -> service.attach(EVE, FIRST, SCOPE, ATTACH, PROVENANCE),
            DispatchException.Reason.RATIFICATION_NOT_PERMITTED);
        assertThat(inserted).as("the third wrote nothing").hasSize(written);
    }

    @Test
    void a_lapsed_holder_holds_nothing_and_is_refused() {
        sent(ACTIVE);
        holdingOf("hal");
        when(holdings.youngestLease(SCOPE, HOLDING)).thenReturn(Optional.of(
            new Lease(SCOPE, HOLDING, CLAIM, NOW.minus(Duration.ofMinutes(1)))));

        assertRefusedWithTask(() -> service.attach(HAL, FIRST, SCOPE, ATTACH, PROVENANCE),
            DispatchException.Reason.RATIFICATION_NOT_PERMITTED);
        verify(acts, never()).write(any(), anyLong(), any(), any(), any(), any());
    }

    @Test
    void a_draft_and_a_closed_task_take_no_appendix_and_nothing_is_written() {
        draft();
        assertRefusedWithTask(() -> service.attach(ADA, FIRST, SCOPE, ATTACH, PROVENANCE),
            DispatchException.Reason.TRANSITION_NOT_PERMITTED);
        sent("closed");
        assertRefusedWithTask(() -> service.attach(ADA, FIRST, SCOPE, ATTACH, PROVENANCE),
            DispatchException.Reason.TRANSITION_NOT_PERMITTED);

        verify(acts, never()).write(any(), anyLong(), any(), any(), any(), any());
        verify(appendices, never()).nextOrdinal(any(), anyLong());
        assertThat(inserted).isEmpty();
    }

    @Test
    void an_absent_task_is_not_found() {
        when(tasks.lockTask(SCOPE, INSTANCE, 1)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.attach(ADA, FIRST, SCOPE, ATTACH, PROVENANCE))
            .isInstanceOfSatisfying(DispatchException.class, refused ->
                assertThat(refused.reason()).isEqualTo(DispatchException.Reason.NOT_FOUND));
    }

    // -----------------------------------------------------------------------
    // The key
    // -----------------------------------------------------------------------

    @Test
    void a_key_is_spent_on_the_act_of_the_appendix() {
        sent(ACTIVE);
        when(appendices.nextOrdinal(SCOPE, TASK)).thenReturn(2L);
        writes(Act.State.ACTIVE);

        service.attach(ADA, FIRST, SCOPE, keyed("k-1", MEASUREMENT), PROVENANCE);

        ArgumentCaptor<IdempotencyRecord> spent = ArgumentCaptor.forClass(IdempotencyRecord.class);
        verify(tasks).spendKey(spent.capture());
        assertThat(spent.getValue().actId()).as("hung on the act").contains(800L);
        assertThat(spent.getValue().sameArguments(AppendixService.digest(FIRST,
            keyed("k-1", MEASUREMENT)))).isTrue();
        verify(tasks).deleteExpiredKeys(eq(SCOPE), eq("ada"), any());
    }

    @Test
    void a_repeat_under_a_spent_key_answers_the_first_ordinal_and_writes_nothing() {
        sent(ACTIVE);
        AppendixService.Attach first = keyed("k-2", MEASUREMENT);
        spent("k-2", AppendixService.digest(FIRST, first), TASK);
        Appendix earlier = new Appendix(SCOPE, TASK, 811L, 5L, MEASUREMENT, THE_BODY);
        when(appendices.ofAct(SCOPE, 811L)).thenReturn(Optional.of(earlier));

        Appended again = service.attach(ADA, FIRST, SCOPE, first, PROVENANCE);

        assertThat(again.ordinal()).as("the ordinal of the first appendix").isEqualTo(5L);
        assertThat(again.task().conflictToken()).isEqualTo(TOKEN.toString());
        verify(acts, never()).write(any(), anyLong(), any(), any(), any(), any());
        assertThat(inserted).isEmpty();
    }

    @Test
    void a_key_spent_on_other_arguments_or_another_task_is_refused_as_reused() {
        sent(ACTIVE);
        spent("k-3", AppendixService.digest(FIRST, keyed("k-3", "another title")), TASK);

        assertRefused(() -> service.attach(ADA, FIRST, SCOPE, keyed("k-3", MEASUREMENT),
            PROVENANCE), DispatchException.Reason.IDEMPOTENCY_KEY_REUSED);

        spent("k-4", AppendixService.digest(FIRST, keyed("k-4", MEASUREMENT)), 999L);
        assertRefused(() -> service.attach(ADA, FIRST, SCOPE, keyed("k-4", MEASUREMENT),
            PROVENANCE), DispatchException.Reason.IDEMPOTENCY_KEY_REUSED);
        verify(acts, never()).write(any(), anyLong(), any(), any(), any(), any());
    }

    @Test
    void a_key_the_store_finds_spent_meanwhile_is_refused_as_reused() {
        sent(ACTIVE);
        when(appendices.nextOrdinal(SCOPE, TASK)).thenReturn(1L);
        writes(Act.State.ACTIVE);
        when(tasks.spendKey(any())).thenReturn(false);

        assertRefused(() -> service.attach(ADA, FIRST, SCOPE, keyed("k-5", MEASUREMENT),
            PROVENANCE), DispatchException.Reason.IDEMPOTENCY_KEY_REUSED);
    }

    @Test
    void the_digest_tells_the_title_and_the_body_apart() {
        assertThat(AppendixService.digest(FIRST, new AppendixService.Attach(IdempotencyKey.NONE,
                "ab", "c")))
            .as("RED STATE, observed: a title and a body that shift into each other differ")
            .isNotEqualTo(AppendixService.digest(FIRST, new AppendixService.Attach(
                IdempotencyKey.NONE, "a", "bc")));
        assertThat(AppendixService.digest(FIRST, ATTACH))
            .isEqualTo(AppendixService.digest(FIRST, new AppendixService.Attach(
                IdempotencyKey.of("any"), MEASUREMENT, THE_BODY)));
    }

    // -----------------------------------------------------------------------
    // read_appendices
    // -----------------------------------------------------------------------

    @Test
    void a_read_pages_by_the_ordinal_with_the_time_and_the_author_of_each_act() {
        unlocked(ACTIVE);
        Appendix one = new Appendix(SCOPE, TASK, 801L, 1L, "one", "the first");
        Appendix two = new Appendix(SCOPE, TASK, 802L, 2L, "two", "the second");
        Appendix three = new Appendix(SCOPE, TASK, 803L, 3L, "three", "the third");
        when(appendices.page(SCOPE, TASK, null, 3)).thenReturn(List.of(one, two, three));
        List<Act> anchors = List.of(act(801L, "ada", NOW.minusSeconds(2)),
            act(802L, "hal", NOW.minusSeconds(1)));
        when(actRows.byIds(SCOPE, List.of(801L, 802L))).thenReturn(anchors);

        Page<AppendixView> first = service.read(ADA, FIRST, SCOPE,
            PageRequest.of(2L, null, null, null));

        assertThat(first.objects()).containsExactly(
            new AppendixView(1L, "one", "the first", MARKDOWN, NOW.minusSeconds(2), "ada"),
            new AppendixView(2L, "two", "the second", MARKDOWN, NOW.minusSeconds(1),
                "hal"));
        String cursor = first.nextCursor().orElseThrow();

        when(appendices.page(SCOPE, TASK, 2L, 3)).thenReturn(List.of(three));
        List<Act> lastAnchor = List.of(act(803L, "ada", NOW));
        when(actRows.byIds(SCOPE, List.of(803L))).thenReturn(lastAnchor);
        Page<AppendixView> last = service.read(ADA, FIRST, SCOPE,
            PageRequest.of(2L, null, null, cursor));
        assertThat(last.objects()).extracting(AppendixView::ordinal).containsExactly(3L);
        assertThat(last.nextCursor()).as("the last page carries no cursor").isEmpty();

        TaskAddress other = new TaskAddress(AT, 2);
        Task second = withId(Task.drafted(SCOPE, INSTANCE, 2), 502L);
        second.send(new Commission(SCOPE, 1L, INSTANCE, draftOf(502L), 31L));
        when(tasks.task(SCOPE, INSTANCE, 2)).thenReturn(Optional.of(second));
        assertRefused(() -> service.read(ADA, other, SCOPE, PageRequest.of(2L, null, null,
            cursor)), DispatchException.Reason.CURSOR_FOREIGN);
    }

    @Test
    void a_read_of_a_draft_is_refused_by_its_state_and_of_an_absent_task_as_not_found() {
        Task draft = withId(Task.drafted(SCOPE, INSTANCE, 1), TASK);
        when(tasks.task(SCOPE, INSTANCE, 1)).thenReturn(Optional.of(draft));
        assertRefusedWithTask(() -> service.read(ADA, FIRST, SCOPE, PageRequest.first()),
            DispatchException.Reason.TRANSITION_NOT_PERMITTED);
        verify(appendices, never()).page(any(), anyLong(), any(), anyInt());

        when(tasks.task(SCOPE, INSTANCE, 1)).thenReturn(Optional.empty());
        assertRefused(() -> service.read(ADA, FIRST, SCOPE, PageRequest.first()),
            DispatchException.Reason.NOT_FOUND);
    }

    // -----------------------------------------------------------------------

    /** The task sent by ada, locked as the store would answer it, in the state given. */
    private Task sent(String state) {
        Task task = withId(Task.drafted(SCOPE, INSTANCE, 1), TASK);
        task.send(new Commission(SCOPE, 1L, INSTANCE, draftOf(TASK), 31L));
        switch (state) {
            case ACTIVE -> task.claim();
            case "on_hold" -> {
                task.claim();
                task.hold("dependency");
            }
            case "delivered" -> {
                task.claim();
                task.deliver();
            }
            case "closed" -> task.close("accepted");
            default -> {
                // "open": a task is open once sent.
            }
        }
        when(tasks.lockTask(SCOPE, INSTANCE, 1)).thenReturn(Optional.of(task));
        return task;
    }

    /** The task sent by ada in the state given, as an unlocked read finds it. */
    private void unlocked(String state) {
        Task task = sent(state);
        when(tasks.task(SCOPE, INSTANCE, 1)).thenReturn(Optional.of(task));
    }

    /** The task in draft, locked as the store would answer it. */
    private void draft() {
        Task task = withId(Task.drafted(SCOPE, INSTANCE, 1), TASK);
        when(tasks.lockTask(SCOPE, INSTANCE, 1)).thenReturn(Optional.of(task));
    }

    /** An open holding of the task claimed by the subject given, under a lease that runs. */
    private void holdingOf(String subject) {
        Holding holding = withId(new Holding(SCOPE, TASK, CLAIM), HOLDING);
        when(holdings.holdings(SCOPE, TASK)).thenReturn(List.of(holding));
        when(holdings.youngestLease(SCOPE, HOLDING)).thenReturn(Optional.of(
            new Lease(SCOPE, HOLDING, CLAIM, NOW.plus(Duration.ofMinutes(30)))));
        Act claim = act(CLAIM, subject, NOW.minusSeconds(60));
        when(actRows.find(SCOPE, CLAIM)).thenReturn(Optional.of(claim));
    }

    /** The act a call writes on the task, leaving the state given. */
    private void writes(Act.State state) {
        Act act = Mockito.mock(Act.class);
        when(act.id()).thenReturn(800L);
        when(acts.write(SCOPE, INSTANCE, Act.Kind.APPENDIX_ATTACH, state, TASK, PROVENANCE))
            .thenReturn(act);
    }

    /** A key ada spent on the digest given, on an act of the task given. */
    private void spent(String key, String digest, long onTask) {
        IdempotencyRecord record = IdempotencyRecord.ofAppendix(SCOPE, "ada", key, 811L, digest,
            NOW.minusSeconds(5));
        when(tasks.spentKey(eq(SCOPE), eq("ada"), eq(key), any())).thenReturn(Optional.of(record));
        Act act = Mockito.mock(Act.class);
        when(act.id()).thenReturn(811L);
        when(act.taskId()).thenReturn(Optional.of(onTask));
        when(actRows.find(SCOPE, 811L)).thenReturn(Optional.of(act));
    }

    private static AppendixService.Attach keyed(String key, String title) {
        return new AppendixService.Attach(IdempotencyKey.of(key), title, THE_BODY);
    }

    private static Act act(long id, String subject, Instant at) {
        Act act = Mockito.mock(Act.class);
        when(act.id()).thenReturn(id);
        when(act.actorSubject()).thenReturn(subject);
        when(act.at()).thenReturn(at);
        return act;
    }

    private static Draft draftOf(long taskId) {
        return withId(new Draft(SCOPE, taskId, new Draft.Control("a title", 31L, null, null),
            NOW), 600L);
    }

    private static void assertRefusedWithTask(Runnable call, DispatchException.Reason reason) {
        assertThatThrownBy(call::run)
            .isInstanceOfSatisfying(DispatchException.class, refused -> {
                assertThat(refused.reason()).isEqualTo(reason);
                assertThat(refused.task()).as("with the task as it stands").isPresent();
            });
    }

    private static void assertRefused(Runnable call, DispatchException.Reason reason) {
        assertThatThrownBy(call::run)
            .isInstanceOfSatisfying(DispatchException.class, refused ->
                assertThat(refused.reason()).isEqualTo(reason));
    }

    /** The surrogate the store would draw at the insert. */
    private static <T> T withId(T row, @Nullable Long id) {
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
