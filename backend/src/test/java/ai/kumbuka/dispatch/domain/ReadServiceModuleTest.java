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
import ai.kumbuka.dispatch.repository.ElicitationRepository;
import ai.kumbuka.dispatch.repository.HoldingRepository;
import ai.kumbuka.dispatch.repository.InstanceRepository;
import ai.kumbuka.dispatch.repository.TaskRepository;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.lang.reflect.Field;
import java.math.BigDecimal;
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
import static org.assertj.core.groups.Tuple.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The reads of a task and an instance, against mocked repositories (D13, D17,
 * D18, D19, D39): what each text is called and where it stands, how an
 * addendum takes the type and the suffix of what it supplements, who is
 * admitted to read his own text and why another is refused, what an entry of
 * the trace names and where its next page starts, and what the head of an
 * instance carries. The integration tests hold the same against the store;
 * this one holds the decisions on their own, with a clock that stands still.
 *
 * <p>Every expectation is written here from the order: the types {@code
 * dispatch}, {@code criterion}, {@code return}, {@code question}, {@code
 * answer} and {@code remark}; the suffixes a, b per supplemented text in the
 * order of the acts; the thread with the question and answer texts and the
 * earlier return a rework sent back; the holder as {@code self}, {@code other}
 * or {@code nobody}; the refusals of {@code read_own_text} by the reasons of a
 * holder's call.
 */
class ReadServiceModuleTest {

    private static final UUID SCOPE = UUID.fromString("00000000-0000-0000-0000-0000000000ef");
    /** The tenant the store sets on every row it writes; here by hand (REA-0029 D10). */
    private static final String TENANT = "00000000-0000-0000-0000-0000000000a1";
    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
    private static final InstanceAddress INSTANCE = new InstanceAddress("probe", "sprint", 4);
    private static final TaskAddress ADDRESS = new TaskAddress(INSTANCE, 1);
    private static final Actor ADA = new Actor("ada", DispatchPermission.TASK_EXECUTE,
        DispatchPermission.INSTANCE_READ_TEXT_OWN);
    private static final Actor BOB = new Actor("bob", DispatchPermission.TASK_EXECUTE,
        DispatchPermission.INSTANCE_READ_TEXT_OWN);
    private static final Actor CAROL = new Actor("carol", DispatchPermission.TASK_COMMISSION,
        DispatchPermission.INSTANCE_READ_TEXT_OWN);

    private TaskRepository tasks;
    private InstanceRepository instanceRows;
    private HoldingRepository holdings;
    private ActRepository acts;
    private ElicitationRepository elicitations;
    private InstanceService instances;
    private ReadService service;
    private Instance instance;
    private Task task;
    private final List<Act> onTheTask = new ArrayList<>();

    @BeforeEach
    void wire() {
        tasks = Mockito.mock(TaskRepository.class);
        instanceRows = Mockito.mock(InstanceRepository.class);
        holdings = Mockito.mock(HoldingRepository.class);
        acts = Mockito.mock(ActRepository.class);
        elicitations = Mockito.mock(ElicitationRepository.class);
        instances = Mockito.mock(InstanceService.class);
        service = new ReadService(tasks, instanceRows, holdings, acts, elicitations, instances,
            Clock.fixed(NOW, ZoneOffset.UTC));
        service.tags = Mockito.mock(ai.kumbuka.dispatch.repository.TagRepository.class);
        service.readFilter = new CommunityControlFieldReadFilter();
        service.directory = Mockito.mock(
            ai.kumbuka.dispatch.repository.ScopeAccessRepository.class);
        service.appendices = Mockito.mock(
            ai.kumbuka.dispatch.repository.AppendixRepository.class);
        instance = Instance.started(SCOPE, 1L, 4L, 21L, "a title");
        instance.id = 77L;
        instance.tenantId = TENANT;
        when(tasks.instance(SCOPE, "sprint", 4L)).thenReturn(Optional.of(instance));
        task = withId(Task.drafted(SCOPE, 77L, 1), 300L);
        task.release();
        task.claim();
        when(tasks.task(SCOPE, 77L, 1)).thenReturn(Optional.of(task));
        when(tasks.task(SCOPE, 300L)).thenReturn(Optional.of(task));
        when(holdings.holdings(SCOPE, 300L)).thenReturn(List.of());
        when(acts.lastTaskAt(SCOPE, 300L)).thenReturn(Optional.of(NOW.minusSeconds(60)));
        when(acts.ofTask(SCOPE, 300L)).thenReturn(onTheTask);
        DefinitionRepository.Declared declared = declared();
        when(instances.declared(SCOPE, instance)).thenReturn(declared);
    }

    // -----------------------------------------------------------------------
    // The texts
    // -----------------------------------------------------------------------

    @Test
    void the_texts_of_a_task_are_typed_in_the_order_of_their_acts_and_addenda_suffixed() {
        writtenCourse();

        TaskHeadView head = service.task(ADA, ADDRESS, SCOPE);

        assertThat(head.texts()).extracting(TaskHeadView.TextHead::type,
                TaskHeadView.TextHead::suffix)
            .containsExactly(tuple("dispatch", null), tuple("criterion", null),
                tuple("question", null), tuple("question", null), tuple("answer", null),
                tuple("question", null), tuple("return", null), tuple("remark", null),
                tuple("dispatch", "a"), tuple("question", "a"), tuple("dispatch", "b"),
                tuple("return", null));
    }

    @Test
    void the_thread_holds_the_questions_the_answers_the_remark_and_the_return_sent_back() {
        writtenCourse();

        TextView thread = service.taskText(CAROL, ADDRESS, SCOPE, TextPart.THREAD);

        assertThat(thread.entries()).extracting(TextView.Entry::type, TextView.Entry::text,
                TextView.Entry::question, TextView.Entry::act)
            .containsExactly(tuple("question", "first?", "q1", "ask"),
                tuple("question", "second?", "q2", "ask"),
                tuple("answer", "the first answer", "q1", "answer"),
                tuple("question", "third?", "q3", "ask"),
                tuple("return", "the first return", null, "deliver"),
                tuple("remark", "change it", null, "rework"));
        assertThat(thread.addenda()).as("an addendum supplements one question of the thread")
            .isEqualTo(1);
    }

    @Test
    void the_commission_counts_its_addenda_and_the_addenda_part_names_what_each_supplements() {
        writtenCourse();
        when(tasks.youngestOfKind(SCOPE, 300L, "send"))
            .thenReturn(Optional.of(onTheTask.get(0)));

        TextView dispatch = service.taskText(CAROL, ADDRESS, SCOPE, TextPart.DISPATCH);
        assertThat(dispatch.entries()).extracting(TextView.Entry::type, TextView.Entry::text,
                TextView.Entry::criterion, TextView.Entry::createdAt)
            .as("the commission first, then each criterion, at the time of the send")
            .containsExactly(tuple("dispatch", "the commission", null, at(2)),
                tuple("criterion", "the first criterion", "c1", at(2)));
        assertThat(dispatch.addenda()).as("two addenda supplement the commission").isEqualTo(2);

        TextView addenda = service.taskText(CAROL, ADDRESS, SCOPE, TextPart.ADDENDA);
        assertThat(addenda.entries()).extracting(TextView.Entry::type, TextView.Entry::suffix,
                TextView.Entry::text, TextView.Entry::question)
            .containsExactly(tuple("dispatch", "a", "more to it", null),
                tuple("question", "a", "on the first question", "q1"),
                tuple("dispatch", "b", "still more", null));
    }

    @Test
    void the_return_of_a_task_that_is_neither_delivered_nor_accepted_is_empty() {
        writtenCourse();

        TextView returned = service.taskText(CAROL, ADDRESS, SCOPE, TextPart.RETURN);

        assertThat(returned.entries()).as("an active task has no return in force").isEmpty();
        assertThat(returned.addenda()).isZero();
    }

    // -----------------------------------------------------------------------
    // The head and the holder
    // -----------------------------------------------------------------------

    @Test
    void the_head_names_how_the_caller_stands_to_the_holder_and_never_who_it_is() {
        heldBy("ada", NOW.plus(Duration.ofMinutes(10)));

        assertThat(service.task(ADA, ADDRESS, SCOPE).fields())
            .containsEntry("holder", "self").containsEntry("lapse_count", 0)
            .containsEntry("parked", false).containsEntry("state", "active")
            .containsKey("lease_expires_at").doesNotContainValue("ada");
        assertThat(service.task(BOB, ADDRESS, SCOPE).fields())
            .containsEntry("holder", "other").doesNotContainKey("lease_expires_at")
            .doesNotContainValue("ada");
    }

    @Test
    void a_lapsed_hold_leaves_the_task_open_with_nobody_holding_it_and_counts_the_lapse() {
        heldBy("ada", NOW.minus(Duration.ofMinutes(1)));

        Map<String, Object> fields = service.task(ADA, ADDRESS, SCOPE).fields();

        assertThat(fields).containsEntry("holder", "nobody").containsEntry("lapse_count", 1)
            .containsEntry("state", "open").doesNotContainKey("lease_expires_at");
    }

    // -----------------------------------------------------------------------
    // read_own_text
    // -----------------------------------------------------------------------

    @Test
    void the_holder_and_the_commissioner_read_their_own_text_and_another_is_refused() {
        writtenCourse();
        heldBy("ada", NOW.plus(Duration.ofMinutes(10)));
        Act send = onTheTask.get(0);
        when(send.actorSubject()).thenReturn("carol");
        when(tasks.youngestOfKind(SCOPE, 300L, "send")).thenReturn(Optional.of(send));

        assertThat(service.ownTaskText(ADA, ADDRESS, SCOPE, TextPart.DISPATCH).entries())
            .as("the holder while its hold stands").isNotEmpty();
        assertThat(service.ownTaskText(CAROL, ADDRESS, SCOPE, TextPart.DISPATCH).entries())
            .as("the identity that sent the commission").isNotEmpty();
        assertRefused(() -> service.ownTaskText(BOB, ADDRESS, SCOPE, TextPart.DISPATCH),
            DispatchException.Reason.CLAIM_HELD);
    }

    @Test
    void read_own_text_refuses_where_none_holds_and_where_the_callers_lease_lapsed() {
        when(tasks.youngestOfKind(SCOPE, 300L, "send")).thenReturn(Optional.empty());
        assertRefused(() -> service.ownTaskText(BOB, ADDRESS, SCOPE, TextPart.DISPATCH),
            DispatchException.Reason.CLAIM_REQUIRED);

        heldBy("ada", NOW.minus(Duration.ofMinutes(1)));
        assertRefused(() -> service.ownTaskText(ADA, ADDRESS, SCOPE, TextPart.DISPATCH),
            DispatchException.Reason.LEASE_LAPSED);
    }

    @Test
    void an_address_the_scope_holds_no_object_at_is_not_found_and_reads_nothing_further() {
        when(tasks.task(SCOPE, 77L, 9)).thenReturn(Optional.empty());
        assertRefused(() -> service.task(ADA, new TaskAddress(INSTANCE, 9), SCOPE),
            DispatchException.Reason.NOT_FOUND);
        when(tasks.instance(SCOPE, "sprint", 5L)).thenReturn(Optional.empty());
        assertRefused(() -> service.trace(CAROL, new InstanceAddress("probe", "sprint", 5), SCOPE,
            PageRequest.first()), DispatchException.Reason.NOT_FOUND);
        verifyNoInteractions(elicitations);
    }

    // -----------------------------------------------------------------------
    // The trace
    // -----------------------------------------------------------------------

    @Test
    void a_trace_entry_names_its_act_in_the_platforms_vocabulary_and_a_page_its_continuation() {
        Act claim = act(31L, 1, "claim", at(1));
        when(claim.taskId()).thenReturn(Optional.of(300L));
        when(claim.toState()).thenReturn("active");
        Act hold = act(32L, 2, "hold", at(2));
        when(hold.taskId()).thenReturn(Optional.of(300L));
        when(hold.toState()).thenReturn("on_hold");
        when(hold.holdReason()).thenReturn(Optional.of("dependency"));
        when(hold.actorOwnerSubject()).thenReturn(Optional.of("dora"));
        Act third = act(33L, 3, "refer", at(3));
        PageRequest page = new PageRequest(2, SortKey.ID, SortKey.Direction.ASC,
            Optional.empty());
        when(acts.trace(SCOPE, 77L, page, null)).thenReturn(List.of(claim, hold, third));
        when(acts.leasesStartedBy(eq(SCOPE), any()))
            .thenReturn(List.of(new ActRepository.LeaseEnd(31L, at(9))));
        Holding lapsed = withId(new Holding(SCOPE, 300L, 31L), 5L);
        when(holdings.holdings(SCOPE, 300L)).thenReturn(List.of(lapsed));
        when(holdings.openedBy(SCOPE, 31L)).thenReturn(Optional.of(lapsed));
        when(holdings.youngestLease(SCOPE, 5L))
            .thenReturn(Optional.of(new Lease(SCOPE, 5L, 31L, at(9))));
        when(acts.find(SCOPE, 31L)).thenReturn(Optional.of(claim));

        Page<TraceEntryView> read = service.trace(CAROL, INSTANCE, SCOPE, page);

        assertThat(read.objects()).extracting(TraceEntryView::sequence, TraceEntryView::kind,
                TraceEntryView::task, TraceEntryView::actor, TraceEntryView::owner)
            .as("the page holds two acts; the owner is the actor's own where the act names "
                + "no other (D17)")
            .containsExactly(tuple(1, "claim", "dispatch://probe/sprint/4.1", "subject-31",
                    "subject-31"),
                tuple(2, "hold", "dispatch://probe/sprint/4.1", "subject-32", "dora"));
        TraceEntryView.Control claimed = read.objects().get(0).control();
        assertThat(claimed.leaseExpiresAt()).isEqualTo(at(9));
        assertThat(claimed.lapsedAt()).as("its hold lapsed at the end of its lease")
            .isEqualTo(at(9));
        assertThat(read.objects().get(1).control().holdReason()).isEqualTo("dependency");
        assertThat(read.nextCursor()).as("a third act exists, so a next page follows")
            .isPresent();
        PageCursor next = PageCursor.decode(read.nextCursor().orElseThrow());
        assertThat(next.position().number()).as("after the sequence of the last act shown")
            .isEqualTo(2);
    }

    /**
     * The sequence of an act is a whole number of four bytes: a cursor of the
     * trace that carries a larger one was not handed out by it, and is refused
     * as malformed before any act is read, as before the number of a position
     * grew to the store's BIGINT.
     */
    @Test
    void a_trace_cursor_with_a_sequence_beyond_four_bytes_is_malformed_and_reads_no_act() {
        PageRequest first = new PageRequest(2, SortKey.ID, SortKey.Direction.ASC,
            Optional.empty());
        PageCursor.Binding listing = PageCursor.Binding.of(SCOPE, "sprint", "instance 4", first);
        String beyond = new PageCursor(listing,
            new PageCursor.Position(Integer.MAX_VALUE + 1L, 0, at(1))).encode();
        String within = new PageCursor(listing, new PageCursor.Position(2, 0, at(1))).encode();

        assertRefused(() -> service.trace(CAROL, INSTANCE, SCOPE, new PageRequest(2, SortKey.ID,
            SortKey.Direction.ASC, Optional.of(beyond))), DispatchException.Reason.CURSOR_MALFORMED);
        Mockito.verify(acts, Mockito.never()).trace(any(), Mockito.anyLong(), any(), any());

        assertThat(service.trace(CAROL, INSTANCE, SCOPE, new PageRequest(2, SortKey.ID,
                SortKey.Direction.ASC, Optional.of(within))).objects())
            .as("RED STATE, observed: the same cursor with a sequence of four bytes is read")
            .isEmpty();
        Mockito.verify(acts).trace(eq(SCOPE), eq(77L), any(), any());
    }

    // -----------------------------------------------------------------------
    // The head of an instance
    // -----------------------------------------------------------------------

    @Test
    void the_head_of_an_instance_names_its_trigger_apart_its_references_and_its_values() {
        when(instances.standing(ADA, INSTANCE, instance)).thenReturn(new InstanceView(77L,
            INSTANCE, 1, "a title", "running", null, "token", List.of()));
        when(instanceRows.currentReferences(SCOPE, 77L)).thenReturn(List.of(
            new InstanceRepository.ReferenceRow("trigger", "the trigger"),
            new InstanceRepository.ReferenceRow("item", "an item"),
            new InstanceRepository.ReferenceRow("reference", "a reference")));
        FieldValue started = Mockito.mock(FieldValue.class);
        when(started.controlFieldId()).thenReturn(61L);
        when(started.value()).thenReturn(TypedValue.ofNumber(new BigDecimal("3")));
        FieldValue accepted = Mockito.mock(FieldValue.class);
        when(accepted.controlFieldId()).thenReturn(62L);
        when(accepted.value()).thenReturn(TypedValue.ofChoice(81L));
        when(instanceRows.valuesInForce(SCOPE, 77L)).thenReturn(List.of(
            new InstanceRepository.ValueRow(started, at(1), null),
            new InstanceRepository.ValueRow(accepted, at(2), at(3))));
        when(acts.youngestOnInstance(eq(SCOPE), eq(77L), any())).thenReturn(Optional.empty());

        Map<String, Object> fields = service.instance(ADA, INSTANCE, SCOPE).fields();

        assertThat(fields).containsEntry("trigger", "the trigger")
            .containsEntry("references", List.of(Map.of("kind", "item", "value", "an item"),
                Map.of("kind", "reference", "value", "a reference")))
            .doesNotContainKey("outcome").containsEntry("texts", List.of());
        assertThat(fields.get("values")).isEqualTo(List.of(
            Map.of("field", "amount", "value", new BigDecimal("3"), "written_at", at(1)),
            Map.of("field", "priority", "value", "high", "written_at", at(2),
                "accepted_at", at(3))));
    }

    /**
     * The read filter is told the facts of the call the source answers, not
     * the caller: the subject and every name of a right the source answers,
     * one outside the catalogue among them; the source is asked once per read,
     * with the scope the address names, and not by a read that answers no
     * value (REA-0027 D26).
     */
    @Test
    void the_head_of_an_instance_tells_the_filter_the_facts_the_source_answers_once() {
        String outside = "zz-right-outside-the-catalogue";
        List<String> asked = new ArrayList<>();
        List<CallerFacts> told = new ArrayList<>();
        service.factsSource = (caller, scopeId, scope) -> {
            asked.add(caller.subject() + " " + scopeId + " " + scope);
            return new CallerFacts(caller.subject(), java.util.Set.of(outside));
        };
        service.readFilter = new ControlFieldReadFilter() {
            @Override
            public Object answered(ControlField field, CallerFacts caller, Object value) {
                told.add(caller);
                return value;
            }

            @Override
            public boolean listable(List<ControlField> declarations, CallerFacts caller) {
                return true;
            }
        };
        when(instances.standing(ADA, INSTANCE, instance)).thenReturn(new InstanceView(77L,
            INSTANCE, 1, "a title", "running", null, "token", List.of()));
        when(instanceRows.currentReferences(SCOPE, 77L)).thenReturn(List.of());
        FieldValue started = Mockito.mock(FieldValue.class);
        when(started.controlFieldId()).thenReturn(61L);
        when(started.value()).thenReturn(TypedValue.ofNumber(new BigDecimal("3")));
        FieldValue accepted = Mockito.mock(FieldValue.class);
        when(accepted.controlFieldId()).thenReturn(62L);
        when(accepted.value()).thenReturn(TypedValue.ofChoice(81L));
        when(instanceRows.valuesInForce(SCOPE, 77L)).thenReturn(List.of(
            new InstanceRepository.ValueRow(started, at(1), null),
            new InstanceRepository.ValueRow(accepted, at(2), at(3))));
        when(acts.youngestOnInstance(eq(SCOPE), eq(77L), any())).thenReturn(Optional.empty());

        service.instance(ADA, INSTANCE, SCOPE);

        assertThat(asked).as("RED STATE, expected before the source: never asked. Asked once, "
            + "with the caller and the scope the address names")
            .containsExactly("ada " + SCOPE + " probe");
        assertThat(told).as("the filter told the facts the source answered, for each value")
            .containsExactly(new CallerFacts("ada", java.util.Set.of(outside)),
                new CallerFacts("ada", java.util.Set.of(outside)));

        asked.clear();
        when(instanceRows.valuesInForce(SCOPE, 77L)).thenReturn(List.of());
        service.instance(ADA, INSTANCE, SCOPE);
        assertThat(asked).as("a read that answers no value asks no source").isEmpty();
    }

    // -----------------------------------------------------------------------

    /**
     * The acts of a task that was sent, claimed, asked twice and answered,
     * delivered, sent back with a remark, supplemented and delivered again,
     * with the texts each wrote: the commission with one criterion, two
     * questions and an answer, a third question and an answer without text,
     * a return, a remark, an addendum to the commission and one to the first
     * question, a second addendum to the commission, and a second return.
     */
    private void writtenCourse() {
        Act send = act(10L, 2, "send", at(2));
        Act ask = act(12L, 4, "ask", at(4));
        Act answer = act(13L, 5, "answer", at(5));
        Act askAgain = act(14L, 6, "ask", at(6));
        Act answerAgain = act(15L, 7, "answer", at(7));
        Act deliver = act(16L, 8, "deliver", at(8));
        Act rework = act(17L, 9, "rework", at(9));
        when(rework.refersToActId()).thenReturn(Optional.of(16L));
        Act annotate = act(18L, 10, "annotate", at(10));
        Act annotateQuestion = act(19L, 11, "annotate", at(11));
        Act annotateAgain = act(21L, 12, "annotate", at(12));
        Act deliverAgain = act(20L, 13, "deliver", at(13));
        onTheTask.addAll(List.of(send, act(11L, 3, "claim", at(3)), ask, answer, askAgain,
            answerAgain, deliver, rework, annotate, annotateQuestion, annotateAgain,
            deliverAgain));
        when(tasks.contentOf(eq(SCOPE), any())).thenReturn(List.of(
            content(100L, 10L, "commission", "the commission", null, null),
            content(101L, 10L, "criterion", "the first criterion", null, "c1"),
            content(102L, 16L, "return", "the first return", null, null),
            content(103L, 17L, "remark", "change it", null, null),
            content(104L, 18L, "addendum", "more to it", 100L, null),
            content(106L, 21L, "addendum", "still more", 100L, null),
            content(105L, 20L, "return", "the second return", null, null)));
        when(elicitations.textsOf(eq(SCOPE), any())).thenReturn(List.of(
            new ElicitationRepository.TextRow(200L, 12L, "question", "first?", null, "q1"),
            new ElicitationRepository.TextRow(201L, 12L, "question", "second?", null, "q2"),
            new ElicitationRepository.TextRow(202L, 13L, "answer", "the first answer", null,
                "q1"),
            new ElicitationRepository.TextRow(203L, 14L, "question", "third?", null, "q3"),
            new ElicitationRepository.TextRow(205L, 19L, "addendum", "on the first question",
                200L, null)));
    }

    /** The task held by the subject named, under a lease that ends at the instant given. */
    private void heldBy(String subject, Instant leaseEnd) {
        Holding holding = withId(new Holding(SCOPE, 300L, 11L), 5L);
        Act claim = act(11L, 3, "claim", at(3));
        when(claim.actorSubject()).thenReturn(subject);
        when(holdings.holdings(SCOPE, 300L)).thenReturn(List.of(holding));
        when(holdings.youngestLease(SCOPE, 5L))
            .thenReturn(Optional.of(new Lease(SCOPE, 5L, 11L, leaseEnd)));
        when(acts.find(SCOPE, 11L)).thenReturn(Optional.of(claim));
        when(tasks.commissionCriteria(SCOPE, 300L)).thenReturn(List.of());
    }

    private static TaskRepository.ContentRow content(long id, long act, String kind, String body,
                                                     @Nullable Long supplements,
                                                     @Nullable String criterion) {
        return new TaskRepository.ContentRow(id, act, kind, body, supplements, null, criterion);
    }

    /** An act of the sequence given, written at the instant given, by a subject of its own. */
    private static Act act(long id, int sequence, String kind, Instant at) {
        Act act = Mockito.mock(Act.class);
        when(act.id()).thenReturn(id);
        when(act.sequence()).thenReturn(sequence);
        when(act.kind()).thenReturn(kind);
        when(act.at()).thenReturn(at);
        when(act.actorSubject()).thenReturn("subject-" + id);
        when(act.refersToActId()).thenReturn(Optional.empty());
        when(act.taskId()).thenReturn(Optional.empty());
        when(act.holdReason()).thenReturn(Optional.empty());
        when(act.notBefore()).thenReturn(Optional.empty());
        when(act.answerOutcome()).thenReturn(Optional.empty());
        when(act.actorOwnerSubject()).thenReturn(Optional.empty());
        when(act.permission()).thenReturn(Optional.empty());
        when(act.path()).thenReturn(Optional.empty());
        when(act.toState()).thenReturn("running");
        return act;
    }

    /** The instant of the n-th minute of the test's hour. */
    private static Instant at(int minute) {
        return NOW.minus(Duration.ofHours(1)).plus(Duration.ofMinutes(minute));
    }

    /** A version that declares the fields amount and priority and the value high. */
    private static DefinitionRepository.Declared declared() {
        ControlField amount = Mockito.mock(ControlField.class);
        when(amount.id()).thenReturn(61L);
        when(amount.name()).thenReturn("amount");
        ControlField priority = Mockito.mock(ControlField.class);
        when(priority.id()).thenReturn(62L);
        when(priority.name()).thenReturn("priority");
        EnumerationValue high = Mockito.mock(EnumerationValue.class);
        when(high.id()).thenReturn(81L);
        when(high.value()).thenReturn("high");
        return new DefinitionRepository.Declared(Mockito.mock(DefinitionVersion.class),
            List.of(), List.of(), List.of(), List.of(high), List.of(amount, priority),
            List.of());
    }

    private static void assertRefused(Runnable call, DispatchException.Reason reason) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(DispatchException.class,
            refused -> assertThat(refused.reason()).isEqualTo(reason));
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
