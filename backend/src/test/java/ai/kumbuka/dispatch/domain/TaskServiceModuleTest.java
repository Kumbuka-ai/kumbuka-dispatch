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
import ai.kumbuka.dispatch.repository.TagRepository;
import ai.kumbuka.dispatch.repository.TaskRepository;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.mockito.Mockito;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The draft and the commission of a task against mocked repositories and a
 * mocked writer of acts: what each call writes, what it refuses before it
 * writes anything, and that a draft writes no act. That the rows stand in the
 * store as written, under the service role, is {@code TaskCallsIT}'s.
 *
 * <p>Every expectation is written here from the order: the subs from 1, the
 * identifiers of the criteria as the service gives them, the token of a draft
 * as the instant of the clock, and the paths a refusal names.
 */
class TaskServiceModuleTest {

    private static final UUID SCOPE = UUID.fromString("00000000-0000-0000-0000-0000000000ee");
    /** The tenant the store sets on every row it writes; here by hand (REA-0029 D10). */
    private static final String TENANT = "00000000-0000-0000-0000-0000000000a1";
    private static final String SLUG = "probe";
    private static final String SELECTOR = "sprint";
    private static final long VERSION = 21L;
    private static final long INSTANCE = 77L;
    private static final long ONLY = 31L;
    private static final Instant NOW = Instant.parse("2026-11-24T08:00:00.000001Z");
    private static final LocalDate DAY = LocalDate.of(2031, 3, 4);
    private static final InstanceAddress PARENT = new InstanceAddress(SLUG, SELECTOR, 4);
    private static final TaskAddress FIRST = new TaskAddress(PARENT, 1);
    private static final Actor CONSOLE = new Actor("ada", DispatchPermission.TASK_COMMISSION);
    private static final Provenance PROVENANCE = new Provenance("ada", null,
        DispatchPermission.TASK_COMMISSION, Provenance.Path.INTERFACE, null);

    private TaskRepository tasks;
    private InstanceRepository instances;
    private DefinitionRepository definitions;
    private ActRepository actRows;
    private ActService acts;
    private InstanceService instanceService;
    private TaskService service;
    private Instance instance;
    private final List<Object> inserted = new ArrayList<>();
    private long nextId = 1000L;

    @BeforeEach
    void wire() {
        tasks = Mockito.mock(TaskRepository.class);
        instances = Mockito.mock(InstanceRepository.class);
        definitions = Mockito.mock(DefinitionRepository.class);
        actRows = Mockito.mock(ActRepository.class);
        acts = Mockito.mock(ActService.class);
        instanceService = Mockito.mock(InstanceService.class);
        service = new TaskService(tasks, instances, definitions, actRows, acts, instanceService,
            Clock.fixed(NOW, ZoneOffset.UTC));
        service.holdings = Mockito.mock(HoldingRepository.class);
        service.elicitations = Mockito.mock(ElicitationRepository.class);
        service.tags = Mockito.mock(TagRepository.class);
        instance = Instance.started(SCOPE, 1L, 4L, VERSION, "a title");
        instance.id = INSTANCE;
        instance.tenantId = TENANT;
        when(instances.lockInstance(SCOPE, SELECTOR, 4L)).thenReturn(Optional.of(instance));
        when(tasks.instance(SCOPE, SELECTOR, 4L)).thenReturn(Optional.of(instance));
        when(tasks.spentKey(any(), any(), any(), any())).thenReturn(Optional.empty());
        when(tasks.insert(any())).thenAnswer(call -> {
            Object row = call.getArgument(0);
            inserted.add(row);
            if (row instanceof RuntimeRow written) {
                withId(written, nextId++);
            }
            return row;
        });
        when(tasks.spendKey(any())).thenAnswer(call -> inserted.add(call.getArgument(0)));
        declare(activity(ONLY, "review"));
    }

    // -----------------------------------------------------------------------
    // create
    // -----------------------------------------------------------------------

    @Test
    void a_create_with_parent_writes_the_task_and_its_workspace_and_no_act() {
        Map<String, Object> free = new LinkedHashMap<>();
        free.put("pr", List.of("https://example.org/pr/1"));

        TaskView view = service.create(CONSOLE, SLUG, SCOPE, SELECTOR, create(new TaskService
            .Drafting("a title", "code", null, null, List.of("first", "second"), free,
                "the text"), IdempotencyKey.NONE), PROVENANCE);

        assertThat(view.address().complete()).as("the first task of the instance is its .1 (D24)")
            .isEqualTo("dispatch://probe/sprint/4.1");
        assertThat(List.of(view.state(), view.conflictToken()))
            .as("a draft, whose token is the instant of the clock it was written at")
            .containsExactly("draft", NOW.toString());
        assertThat(view.open()).as("the calls of a draft are open to the console")
            .containsExactly(TaskCall.UPDATE, TaskCall.DELETE, TaskCall.SEND);
        assertThat(inserted).extracting(row -> row.getClass().getSimpleName())
            .as("the task, its draft, two criteria each with its text, the free fields and the "
                + "text of the commission, in that order")
            .containsExactly("Task", "Draft", "DraftCriterion", "DraftText", "DraftCriterion",
                "DraftText", "DraftFreeFields", "DraftText");
        Draft draft = (Draft) inserted.get(1);
        assertThat(List.of(draft.title(), draft.addressedRole().orElseThrow(),
                draft.activityId().orElseThrow()))
            .as("with the version's only activity, taken without being named")
            .containsExactly("a title", "code", ONLY);
        assertThat(inserted).filteredOn(DraftCriterion.class::isInstance)
            .extracting(row -> ((DraftCriterion) row).identifier())
            .as("the service gives the identifiers").containsExactly("c1", "c2");
        verify(acts, never()).write(any(), anyLong(), any(), any(), any(), any());
        verify(acts, never()).write(any(), anyLong(), any(), any(), any(), any(), any());
    }

    @Test
    void two_creates_in_one_instance_take_consecutive_subs() {
        TaskService.Create create = create(drafting(), IdempotencyKey.NONE);
        TaskView first = service.create(CONSOLE, SLUG, SCOPE, SELECTOR, create, PROVENANCE);
        TaskView second = service.create(CONSOLE, SLUG, SCOPE, SELECTOR, create, PROVENANCE);
        assertThat(List.of(first.address().sub(), second.address().sub())).containsExactly(1, 2);
    }

    @Test
    void a_key_is_written_after_the_callers_expired_keys_are_deleted() {
        service.create(CONSOLE, SLUG, SCOPE, SELECTOR,
            create(drafting(), IdempotencyKey.of("once")), PROVENANCE);

        InOrder order = Mockito.inOrder(tasks);
        order.verify(tasks).spentKey(SCOPE, "ada", "once", NOW.minus(TaskService.KEY_LIFE));
        order.verify(tasks).deleteExpiredKeys(SCOPE, "ada", NOW.minus(TaskService.KEY_LIFE));
        order.verify(tasks).spendKey(any(IdempotencyRecord.class));
        assertThat(inserted).filteredOn(IdempotencyRecord.class::isInstance).singleElement()
            .satisfies(row -> assertThat(((IdempotencyRecord) row).sameArguments(
                TaskService.digest(SLUG, SELECTOR, create(drafting(), IdempotencyKey.of("once")))))
                .as("the row carries the digest of the call's arguments").isTrue());
    }

    @Test
    void a_repeat_with_the_same_arguments_answers_the_task_and_writes_nothing() {
        TaskService.Create create = create(drafting(), IdempotencyKey.of("once"));
        Task task = withId(Task.drafted(SCOPE, INSTANCE, 3), 900L);
        IdempotencyRecord spent = new IdempotencyRecord(SCOPE, "ada", "once", 900L,
            TaskService.digest(SLUG, SELECTOR, create), NOW);
        when(tasks.spentKey(eq(SCOPE), eq("ada"), eq("once"), any())).thenReturn(Optional.of(spent));
        when(tasks.task(SCOPE, 900L)).thenReturn(Optional.of(task));
        when(tasks.instance(SCOPE, INSTANCE)).thenReturn(Optional.of(instance));
        when(tasks.draft(SCOPE, 900L)).thenReturn(Optional.of(draft(900L, null)));

        TaskView view = service.create(CONSOLE, SLUG, SCOPE, SELECTOR, create, PROVENANCE);

        assertThat(view.address().complete()).isEqualTo("dispatch://probe/sprint/4.3");
        assertThat(inserted).as("the repeat wrote nothing").isEmpty();
    }

    @Test
    void a_repeat_with_other_arguments_is_refused_as_reused() {
        IdempotencyRecord spent = new IdempotencyRecord(SCOPE, "ada", "once", 900L,
            TaskService.digest(SLUG, SELECTOR, create(drafting(), IdempotencyKey.of("once"))), NOW);
        when(tasks.spentKey(eq(SCOPE), eq("ada"), eq("once"), any())).thenReturn(Optional.of(spent));

        assertThatThrownBy(() -> service.create(CONSOLE, SLUG, SCOPE, SELECTOR, create(
                new TaskService.Drafting("another title", null, null, null, List.of(), null, null),
                IdempotencyKey.of("once")), PROVENANCE))
            .isInstanceOfSatisfying(DispatchException.class, refused -> assertThat(
                refused.reason()).isEqualTo(DispatchException.Reason.IDEMPOTENCY_KEY_REUSED));
        assertThat(inserted).isEmpty();
    }

    @Test
    void a_key_another_call_spent_meanwhile_is_refused_as_reused() {
        when(tasks.spendKey(any())).thenReturn(false);

        assertThatThrownBy(() -> service.create(CONSOLE, SLUG, SCOPE, SELECTOR,
                create(drafting(), IdempotencyKey.of("once")), PROVENANCE))
            .as("the store holds the key already, written after this call read the ledger "
                + "unspent: a typed refusal, whose transaction is rolled back")
            .isInstanceOfSatisfying(DispatchException.class, refused -> assertThat(
                refused.reason()).isEqualTo(DispatchException.Reason.IDEMPOTENCY_KEY_REUSED));
    }

    @Test
    void the_activity_of_a_version_of_two_is_named_and_one_it_declares() {
        declare(activity(ONLY, "review"), activity(32L, "build"));
        assertRefused(() -> service.create(CONSOLE, SLUG, SCOPE, SELECTOR,
                create(drafting(), IdempotencyKey.NONE), PROVENANCE),
            DispatchException.Reason.ACTIVITY_MISSING, List.of("fields.activity"));
        assertRefused(() -> service.create(CONSOLE, SLUG, SCOPE, SELECTOR, create(
                new TaskService.Drafting("a title", null, "deploy", null, List.of(), null, null),
                IdempotencyKey.NONE), PROVENANCE),
            DispatchException.Reason.ACTIVITY_UNDECLARED, List.of("fields.activity"));
        assertThat(inserted).as("nothing was written for either").isEmpty();

        service.create(CONSOLE, SLUG, SCOPE, SELECTOR, create(new TaskService.Drafting("a title",
            null, "build", null, List.of(), null, null), IdempotencyKey.NONE), PROVENANCE);
        assertThat(((Draft) inserted.get(1)).activityId()).as("RED STATE, observed: named, it is "
            + "taken").contains(32L);
    }

    @Test
    void a_version_without_activities_leaves_the_draft_without_one() {
        declare();
        service.create(CONSOLE, SLUG, SCOPE, SELECTOR, create(drafting(), IdempotencyKey.NONE),
            PROVENANCE);
        assertThat(((Draft) inserted.get(1)).activityId()).isEmpty();
    }

    @Test
    void a_closed_parent_takes_no_task() {
        instance.close(Instance.Resolution.CONCLUDED);
        assertThatThrownBy(() -> service.create(CONSOLE, SLUG, SCOPE, SELECTOR,
                create(drafting(), IdempotencyKey.NONE), PROVENANCE))
            .isInstanceOfSatisfying(DispatchException.class, refused -> assertThat(
                refused.reason()).isEqualTo(DispatchException.Reason.INSTANCE_CLOSED));
        assertThat(inserted).isEmpty();
    }

    @Test
    void a_draft_concerns_a_task_of_its_own_instance_alone() {
        TaskAddress elsewhere = new TaskAddress(new InstanceAddress(SLUG, SELECTOR, 5), 1);
        assertRefused(() -> service.create(CONSOLE, SLUG, SCOPE, SELECTOR, create(
                new TaskService.Drafting("a title", null, null, elsewhere, List.of(), null, null),
                IdempotencyKey.NONE), PROVENANCE),
            DispatchException.Reason.CONCERNS_UNRELATED, List.of("fields.concerns"));
        when(tasks.task(SCOPE, INSTANCE, 1)).thenReturn(Optional.of(
            withId(Task.drafted(SCOPE, INSTANCE, 1), 500L)));
        service.create(CONSOLE, SLUG, SCOPE, SELECTOR, create(new TaskService.Drafting("a title",
            null, null, FIRST, List.of(), null, null), IdempotencyKey.NONE), PROVENANCE);
        assertThat(((Draft) inserted.get(1)).concernsTaskId())
            .as("RED STATE, observed: a task of the same instance is taken").contains(500L);
    }

    @Test
    void the_short_form_starts_an_instance_titled_as_the_task_and_adds_the_task_first() {
        Selector counter = Mockito.mock(Selector.class);
        when(instances.lockSelector(SCOPE, SELECTOR)).thenReturn(Optional.of(counter));
        when(instanceService.begin(eq(CONSOLE), eq(SLUG), eq(SCOPE), eq(SELECTOR), any(),
                eq(PROVENANCE)))
            .thenReturn(new InstanceService.Begun(new InstanceView(INSTANCE, PARENT, 1,
                "a title", "running", null, NOW.toString(), List.of()),
                InstanceService.placed(SCOPE, PARENT, instance)));

        TaskView view = service.create(CONSOLE, SLUG, SCOPE, SELECTOR, new TaskService.Create(
            null, drafting(), "trigger-1", List.of("ref-1"), IdempotencyKey.NONE), PROVENANCE);

        assertThat(view.address().complete()).isEqualTo("dispatch://probe/sprint/4.1");
        verify(instanceService).begin(CONSOLE, SLUG, SCOPE, SELECTOR, new InstanceService.Start(
            "a title", null, "trigger-1", List.of(), List.of("ref-1"), Map.of()), PROVENANCE);
    }

    // -----------------------------------------------------------------------
    // update
    // -----------------------------------------------------------------------

    @Test
    void an_update_is_fenced_by_the_token_of_the_draft() {
        Task task = draftAt(1);
        Draft draft = draft(task.id(), ONLY);
        when(tasks.lockDraft(SCOPE, task.id())).thenReturn(Optional.of(draft));

        assertRefused(() -> service.update(CONSOLE, FIRST, SCOPE, update(null, "new", Set.of())),
            DispatchException.Reason.CONFLICT_TOKEN_MISSING, List.of());
        assertThatThrownBy(() -> service.update(CONSOLE, FIRST, SCOPE,
                update("2026-01-01T00:00:00Z", "new", Set.of())))
            .isInstanceOfSatisfying(DispatchException.class, refused -> {
                assertThat(refused.reason())
                    .isEqualTo(DispatchException.Reason.CONFLICT_TOKEN_STALE);
                assertThat(refused.task()).as("with the task as it stands")
                    .hasValueSatisfying(at -> assertThat(at.conflictToken())
                        .isEqualTo(NOW.toString()));
            });
        assertThat(draft.title()).as("and nothing changed").isEqualTo("a title");

        TaskView updated = service.update(CONSOLE, FIRST, SCOPE,
            update(NOW.toString(), "new", Set.of()));
        assertThat(draft.title()).as("RED STATE, observed: under the current token it changes")
            .isEqualTo("new");
        assertThat(updated.conflictToken()).as("and its token moves on one microsecond")
            .isEqualTo(NOW.plusNanos(1000).toString());
    }

    @Test
    void an_update_that_changes_nothing_keeps_the_token() {
        Task task = draftAt(1);
        Draft draft = draft(task.id(), ONLY);
        when(tasks.lockDraft(SCOPE, task.id())).thenReturn(Optional.of(draft));

        TaskView same = service.update(CONSOLE, FIRST, SCOPE,
            update(NOW.toString(), "a title", Set.of()));

        assertThat(same.conflictToken()).isEqualTo(NOW.toString());
        verify(tasks, never()).flush();
    }

    @Test
    void clear_empties_exactly_the_fields_it_names() {
        Task task = draftAt(1);
        Draft draft = new Draft(SCOPE, task.id(), new Draft.Control("a title", ONLY, null, "code"),
            NOW);
        withId(draft, 600L);
        when(tasks.lockDraft(SCOPE, task.id())).thenReturn(Optional.of(draft));
        when(tasks.texts(SCOPE, 600L)).thenReturn(List.of(DraftText.commission(SCOPE, 600L,
            "the text")));
        when(tasks.freeFields(SCOPE, 600L)).thenReturn(Optional.of(new DraftFreeFields(SCOPE,
            600L, Map.of("k", "v"))));

        service.update(CONSOLE, FIRST, SCOPE, update(NOW.toString(), null,
            Set.of(TaskService.Clearable.APPARATUS, TaskService.Clearable.TEXT)));

        assertThat(draft.addressedRole()).as("the role is cleared").isEmpty();
        assertThat(draft.activityId()).as("the activity stays").contains(ONLY);
        verify(tasks).deleteCommissionText(SCOPE, 600L);
        verify(tasks, never()).deleteFreeFields(SCOPE, 600L);
        verify(tasks, never()).deleteCriteria(SCOPE, 600L);
    }

    @Test
    void a_create_writes_the_due_date_it_names_on_the_task_and_one_without_writes_none() {
        service.create(CONSOLE, SLUG, SCOPE, SELECTOR, new TaskService.Create(PARENT,
            drafting(), null, List.of(), IdempotencyKey.NONE, DAY), PROVENANCE);
        service.create(CONSOLE, SLUG, SCOPE, SELECTOR, create(drafting(), IdempotencyKey.NONE),
            PROVENANCE);

        List<Task> written = inserted.stream().filter(Task.class::isInstance)
            .map(Task.class::cast).toList();
        assertThat(written).extracting(Task::dueDate)
            .as("the day the create named, and none where it named none (D47)")
            .containsExactly(Optional.of(DAY), Optional.empty());
    }

    @Test
    void an_update_sets_changes_and_clears_the_due_date_and_each_change_moves_the_token() {
        Task task = draftAt(1);
        Draft draft = draft(task.id(), ONLY);
        when(tasks.lockDraft(SCOPE, task.id())).thenReturn(Optional.of(draft));

        TaskView set = service.update(CONSOLE, FIRST, SCOPE, dueOn(NOW.toString(), DAY));
        assertThat(task.dueDate()).contains(DAY);
        assertThat(set.conflictToken()).as("a due date set is a change")
            .isEqualTo(NOW.plusNanos(1000).toString());

        TaskView same = service.update(CONSOLE, FIRST, SCOPE, dueOn(set.conflictToken(), DAY));
        assertThat(same.conflictToken()).as("RED STATE, observed: the same day changes nothing, "
            + "so the token above moved by the day").isEqualTo(set.conflictToken());

        TaskView moved = service.update(CONSOLE, FIRST, SCOPE,
            dueOn(same.conflictToken(), DAY.plusDays(1)));
        assertThat(task.dueDate()).contains(DAY.plusDays(1));

        TaskView cleared = service.update(CONSOLE, FIRST, SCOPE, update(moved.conflictToken(),
            null, Set.of(TaskService.Clearable.DUE_DATE)));
        assertThat(task.dueDate()).as("cleared by the clear of C7.7").isEmpty();
        assertThat(cleared.conflictToken()).isNotEqualTo(moved.conflictToken());

        service.update(CONSOLE, FIRST, SCOPE, update(cleared.conflictToken(), "other",
            Set.of()));
        assertThat(task.dueDate()).as("an update that names no day leaves it as it is")
            .isEmpty();
    }

    @Test
    void outside_draft_update_delete_and_send_are_refused_with_the_task() {
        Task task = draftAt(1);
        task.send(new Commission(SCOPE, 1L, INSTANCE, draft(task.id(), ONLY), ONLY));
        when(actRows.lastTaskAt(SCOPE, task.id())).thenReturn(Optional.of(NOW));

        for (Runnable call : List.<Runnable>of(
                () -> service.update(CONSOLE, FIRST, SCOPE, update(NOW.toString(), "x", Set.of())),
                () -> service.delete(CONSOLE, FIRST, SCOPE, NOW.toString()),
                () -> service.send(CONSOLE, FIRST, SCOPE, NOW.toString(), PROVENANCE))) {
            assertThatThrownBy(call::run)
                .isInstanceOfSatisfying(DispatchException.class, refused -> {
                    assertThat(refused.reason())
                        .isEqualTo(DispatchException.Reason.TRANSITION_NOT_PERMITTED);
                    assertThat(refused.task()).hasValueSatisfying(at -> {
                        assertThat(at.state()).isEqualTo("open");
                        assertThat(at.open()).as("nothing of a draft is open on it").isEmpty();
                    });
                });
        }
        verify(tasks, never()).deleteTask(any(), any());
    }

    // -----------------------------------------------------------------------
    // delete and send
    // -----------------------------------------------------------------------

    @Test
    void a_delete_empties_the_workspace_then_deletes_the_task() {
        Task task = draftAt(1);
        Draft draft = draft(task.id(), ONLY);
        when(tasks.lockDraft(SCOPE, task.id())).thenReturn(Optional.of(draft));

        TaskView deleted = service.delete(CONSOLE, FIRST, SCOPE, NOW.toString());

        assertThat(deleted.address()).isEqualTo(FIRST);
        InOrder order = Mockito.inOrder(tasks);
        order.verify(tasks).deleteWorkspace(SCOPE, draft);
        order.verify(tasks).deleteTask(SCOPE, task);
    }

    @Test
    void a_send_writes_one_act_and_the_commission_from_the_draft() {
        Task task = draftAt(1);
        Draft draft = new Draft(SCOPE, task.id(), new Draft.Control("a title", ONLY, null, "code"),
            NOW);
        withId(draft, 600L);
        when(tasks.lockDraft(SCOPE, task.id())).thenReturn(Optional.of(draft));
        DraftCriterion criterion = withId(new DraftCriterion(SCOPE, 600L, 1), 610L);
        when(tasks.criteria(SCOPE, 600L)).thenReturn(List.of(criterion));
        when(tasks.texts(SCOPE, 600L)).thenReturn(List.of(
            DraftText.criterion(SCOPE, 600L, 610L, "the criterion"),
            DraftText.commission(SCOPE, 600L, "the text")));
        when(tasks.freeFields(SCOPE, 600L)).thenReturn(Optional.of(new DraftFreeFields(SCOPE,
            600L, Map.of("k", "v"))));
        Act act = Mockito.mock(Act.class);
        when(act.id()).thenReturn(800L);
        when(acts.write(SCOPE, INSTANCE, Act.Kind.SEND, Act.State.OPEN, task.id(), PROVENANCE))
            .thenReturn(act);
        when(actRows.lastTaskAt(SCOPE, task.id())).thenReturn(Optional.of(NOW.plusSeconds(1)));

        TaskView sent = service.send(CONSOLE, FIRST, SCOPE, NOW.toString(), PROVENANCE);

        assertThat(inserted).extracting(row -> row.getClass().getSimpleName())
            .containsExactly("Commission", "CommissionCriterion", "Content", "Content",
                "FreeFields");
        Commission commission = (Commission) inserted.get(0);
        assertThat(List.of(commission.title(), commission.activityId(),
                commission.addressedRole().orElseThrow()))
            .containsExactly("a title", ONLY, "code");
        assertThat(List.of(sent.state(), sent.conflictToken()))
            .as("open, under the time of its last act (D29)")
            .containsExactly("open", NOW.plusSeconds(1).toString());
        assertThat(task.title()).as("the projection takes the commission").contains("a title");
        verify(tasks).deleteWorkspace(SCOPE, draft);
    }

    @Test
    void a_draft_without_an_activity_is_not_sent() {
        Task task = draftAt(1);
        when(tasks.lockDraft(SCOPE, task.id())).thenReturn(Optional.of(draft(task.id(), null)));

        assertThatThrownBy(() -> service.send(CONSOLE, FIRST, SCOPE, NOW.toString(), PROVENANCE))
            .isInstanceOfSatisfying(DispatchException.class, refused -> {
                assertThat(refused.reason()).isEqualTo(DispatchException.Reason.DRAFT_INCOMPLETE);
                assertThat(refused.task()).isPresent();
            });
        verify(acts, never()).write(any(), anyLong(), any(), any(), any(), any());
        assertThat(inserted).isEmpty();
    }

    // -----------------------------------------------------------------------
    // tag_attach, tag_detach (D5, D22, D29)
    // -----------------------------------------------------------------------

    private static final UUID TAG = UUID.fromString("00000000-0000-0000-0000-0000000000a7");

    @Test
    void a_tag_attach_writes_the_act_tag_and_the_reference_and_keeps_state_and_token() {
        Task task = sentAt(1, "open");
        when(service.tags.find(SCOPE, "alpha"))
            .thenReturn(Optional.of(new TagRepository.Tag(TAG, false)));
        Act act = writes(Act.Kind.TAG, Act.State.OPEN, task);

        TaskView view = service.tagAttach(CONSOLE, FIRST, SCOPE, "alpha", PROVENANCE);

        assertThat(inserted).singleElement().isInstanceOfSatisfying(ExternalReference.class,
            reference -> {
                assertThat(reference.value()).as("the platform's identifier of the tag")
                    .isEqualTo(TAG.toString());
                assertThat(column(reference, "kind")).isEqualTo("tag");
                assertThat(column(reference, "taskId")).isEqualTo(task.id());
                assertThat(column(reference, "setByActId")).isEqualTo(act.id());
            });
        assertThat(List.of(view.state(), view.conflictToken())).as("state and token stay")
            .containsExactly("open", NOW.toString());
    }

    @Test
    void a_tag_the_task_carries_and_a_detach_of_one_it_lacks_write_nothing() {
        Task task = sentAt(1, "closed");
        when(service.tags.find(SCOPE, "alpha"))
            .thenReturn(Optional.of(new TagRepository.Tag(TAG, false)));
        ExternalReference carried = ExternalReference.ofTask(SCOPE, task.id(),
            ExternalReference.Kind.TAG, TAG.toString(), 700L);
        when(tasks.currentReference(SCOPE, task.id(), ExternalReference.Kind.TAG,
            TAG.toString())).thenReturn(Optional.of(carried));

        service.tagAttach(CONSOLE, FIRST, SCOPE, "alpha", PROVENANCE);
        when(tasks.currentReference(SCOPE, task.id(), ExternalReference.Kind.TAG,
            TAG.toString())).thenReturn(Optional.empty());
        service.tagDetach(CONSOLE, FIRST, SCOPE, "alpha", PROVENANCE);

        verify(acts, never()).write(any(), anyLong(), any(), any(), any(), any());
        assertThat(inserted).isEmpty();
    }

    @Test
    void a_tag_detach_ends_the_reference_by_the_act_untag_a_withdrawn_tag_included() {
        Task task = sentAt(1, "active");
        when(service.tags.find(SCOPE, "alpha"))
            .thenReturn(Optional.of(new TagRepository.Tag(TAG, true)));
        ExternalReference carried = ExternalReference.ofTask(SCOPE, task.id(),
            ExternalReference.Kind.TAG, TAG.toString(), 700L);
        when(tasks.currentReference(SCOPE, task.id(), ExternalReference.Kind.TAG,
            TAG.toString())).thenReturn(Optional.of(carried));
        Act act = writes(Act.Kind.UNTAG, Act.State.ACTIVE, task);

        service.tagDetach(CONSOLE, FIRST, SCOPE, "alpha", PROVENANCE);

        assertThat(column(carried, "endedByActId")).isEqualTo(act.id());
        assertThat(inserted).isEmpty();
    }

    @Test
    void a_tag_the_scope_lacks_or_withdrew_and_a_draft_take_no_tag() {
        Task task = sentAt(1, "open");
        when(service.tags.find(SCOPE, "unknown")).thenReturn(Optional.empty());
        when(service.tags.find(SCOPE, "gone")).thenReturn(Optional.of(
            new TagRepository.Tag(TAG, true)));

        assertRefused(() -> service.tagAttach(CONSOLE, FIRST, SCOPE, "unknown", PROVENANCE),
            DispatchException.Reason.TAG_UNKNOWN, List.of("fields.tag"));
        assertRefused(() -> service.tagDetach(CONSOLE, FIRST, SCOPE, "unknown", PROVENANCE),
            DispatchException.Reason.TAG_UNKNOWN, List.of("fields.tag"));
        assertRefused(() -> service.tagAttach(CONSOLE, FIRST, SCOPE, "gone", PROVENANCE),
            DispatchException.Reason.TAG_WITHDRAWN, List.of("fields.tag"));

        Task draft = draftAt(2);
        TaskAddress second = new TaskAddress(PARENT, 2);
        assertThatThrownBy(() -> service.tagAttach(CONSOLE, second, SCOPE, "gone", PROVENANCE))
            .isInstanceOfSatisfying(DispatchException.class, refused -> {
                assertThat(refused.reason())
                    .isEqualTo(DispatchException.Reason.TRANSITION_NOT_PERMITTED);
                assertThat(refused.task()).hasValueSatisfying(at ->
                    assertThat(at.state()).isEqualTo("draft"));
            });
        assertThat(draft.draft()).isTrue();
        assertThat(task.state()).isEqualTo("open");
        verify(acts, never()).write(any(), anyLong(), any(), any(), any(), any());
        assertThat(inserted).isEmpty();
    }

    // -----------------------------------------------------------------------
    // relate, unrelate
    // -----------------------------------------------------------------------

    private static final TaskAddress TARGET = new TaskAddress(
        new InstanceAddress("other", "satellite", 3), 1);
    private static final UUID TARGET_SCOPE =
        UUID.fromString("00000000-0000-0000-0000-0000000000b2");

    @Test
    void a_relate_ends_the_curation_before_and_sets_the_new_one_by_its_act() {
        Task task = sentAt(1, "closed");
        target();
        ExternalReference before = ExternalReference.ofTask(SCOPE, task.id(),
            ExternalReference.Kind.CURATION, "dispatch://other/satellite/2.1", 700L);
        when(tasks.currentReferences(SCOPE, task.id(), ExternalReference.Kind.CURATION))
            .thenReturn(List.of(before));
        Act act = writes(Act.Kind.RELATE, Act.State.CLOSED, task);

        TaskView view = service.relate(CONSOLE, FIRST, SCOPE,
            new TaskService.Relate(NOW.toString(), TARGET, TARGET_SCOPE), PROVENANCE);

        assertThat(column(before, "endedByActId")).isEqualTo(act.id());
        assertThat(inserted).singleElement().isInstanceOfSatisfying(ExternalReference.class,
            curation -> {
                assertThat(curation.value()).isEqualTo("dispatch://other/satellite/3.1");
                assertThat(column(curation, "kind")).isEqualTo("curation");
            });
        assertThat(view.state()).isEqualTo("closed");
    }

    @Test
    void a_relate_to_the_target_the_task_carries_writes_nothing() {
        Task task = sentAt(1, "closed");
        target();
        when(tasks.currentReferences(SCOPE, task.id(), ExternalReference.Kind.CURATION))
            .thenReturn(List.of(ExternalReference.ofTask(SCOPE, task.id(),
                ExternalReference.Kind.CURATION, "dispatch://other/satellite/3.1", 700L)));

        service.relate(CONSOLE, FIRST, SCOPE,
            new TaskService.Relate(NOW.toString(), TARGET, TARGET_SCOPE), PROVENANCE);

        verify(acts, never()).write(any(), anyLong(), any(), any(), any(), any());
        assertThat(inserted).isEmpty();
    }

    @Test
    void a_relate_is_refused_outside_closed_without_token_to_itself_and_to_an_unseen_target() {
        Task open = sentAt(1, "open");
        assertRefusedWithTask(() -> service.relate(CONSOLE, FIRST, SCOPE,
                new TaskService.Relate(NOW.toString(), TARGET, TARGET_SCOPE), PROVENANCE),
            DispatchException.Reason.TRANSITION_NOT_PERMITTED);
        open.close("accepted");
        assertRefused(() -> service.relate(CONSOLE, FIRST, SCOPE,
                new TaskService.Relate(null, TARGET, TARGET_SCOPE), PROVENANCE),
            DispatchException.Reason.CONFLICT_TOKEN_MISSING, List.of());
        assertRefusedWithTask(() -> service.relate(CONSOLE, FIRST, SCOPE,
                new TaskService.Relate("2026-01-01T00:00:00Z", TARGET, TARGET_SCOPE),
                PROVENANCE),
            DispatchException.Reason.CONFLICT_TOKEN_STALE);
        assertRefused(() -> service.relate(CONSOLE, FIRST, SCOPE,
                new TaskService.Relate(NOW.toString(), FIRST, SCOPE), PROVENANCE),
            DispatchException.Reason.CURATION_TARGET_SELF, List.of("fields.curated_in"));
        assertRefused(() -> service.relate(CONSOLE, FIRST, SCOPE,
                new TaskService.Relate(NOW.toString(), TARGET, TARGET_SCOPE), PROVENANCE),
            DispatchException.Reason.NOT_FOUND, List.of());
        verify(acts, never()).write(any(), anyLong(), any(), any(), any(), any());
        assertThat(inserted).isEmpty();
    }

    @Test
    void an_unrelate_ends_the_curation_by_its_act_and_one_without_writes_nothing() {
        Task task = sentAt(1, "closed");
        ExternalReference held = ExternalReference.ofTask(SCOPE, task.id(),
            ExternalReference.Kind.CURATION, "dispatch://other/satellite/3.1", 700L);
        when(tasks.currentReferences(SCOPE, task.id(), ExternalReference.Kind.CURATION))
            .thenReturn(List.of(held), List.of());
        Act act = writes(Act.Kind.UNRELATE, Act.State.CLOSED, task);

        service.unrelate(CONSOLE, FIRST, SCOPE, NOW.toString(), PROVENANCE);
        service.unrelate(CONSOLE, FIRST, SCOPE, NOW.toString(), PROVENANCE);

        assertThat(column(held, "endedByActId")).isEqualTo(act.id());
        verify(acts).write(SCOPE, INSTANCE, Act.Kind.UNRELATE, Act.State.CLOSED, task.id(),
            PROVENANCE);
        assertThat(inserted).isEmpty();
    }

    // -----------------------------------------------------------------------
    // annotate (D37, D40)
    // -----------------------------------------------------------------------

    @Test
    void an_addendum_to_the_commission_names_its_text_and_keeps_the_state() {
        Task task = sentAt(1, "active");
        commissionedBy("ada", task);
        when(tasks.commissionText(SCOPE, 700L)).thenReturn(Optional.of(901L));
        when(tasks.addendaTo(SCOPE, 901L)).thenReturn(1L);
        Act act = writes(Act.Kind.ANNOTATE, Act.State.ACTIVE, task);

        TaskView view = service.annotate(CONSOLE, FIRST, SCOPE, annotate(NOW.toString(),
            new TaskService.Addendum(TaskService.Part.DISPATCH, null, null, "one more thing")),
            PROVENANCE);

        assertThat(inserted).singleElement().isInstanceOfSatisfying(Content.class, text -> {
            assertThat(column(text, "kind")).isEqualTo("addendum");
            assertThat(column(text, "supplementsContentId")).isEqualTo(901L);
            assertThat(column(text, "actId")).isEqualTo(act.id());
            assertThat(column(text, "body")).isEqualTo("one more thing");
        });
        assertThat(view.state()).isEqualTo("active");
    }

    @Test
    void an_addendum_to_an_answer_without_a_text_supplements_the_question() {
        Task task = sentAt(1, "on_hold");
        commissionedBy("ada", task);
        Act answer = Mockito.mock(Act.class);
        when(answer.id()).thenReturn(710L);
        when(answer.sequence()).thenReturn(5);
        when(answer.actorSubject()).thenReturn("ada");
        when(tasks.youngestOfKind(SCOPE, task.id(), "answer")).thenReturn(Optional.of(answer));
        Act ask = Mockito.mock(Act.class);
        when(ask.id()).thenReturn(705L);
        when(service.elicitations.askBefore(SCOPE, task.id(), 5)).thenReturn(Optional.of(ask));
        ElicitationQuestion question = Mockito.mock(ElicitationQuestion.class);
        when(question.id()).thenReturn(66L);
        when(question.identifier()).thenReturn("q1");
        when(service.elicitations.questions(SCOPE, 705L)).thenReturn(List.of(question));
        when(service.elicitations.answerText(SCOPE, 710L, 66L)).thenReturn(Optional.empty());
        when(service.elicitations.questionText(SCOPE, 66L)).thenReturn(Optional.of(950L));
        writes(Act.Kind.ANNOTATE, Act.State.ON_HOLD, task);

        service.annotate(CONSOLE, FIRST, SCOPE, annotate(NOW.toString(),
            new TaskService.Addendum(TaskService.Part.ANSWER, null, "q1", "rather the other")),
            PROVENANCE);

        org.mockito.ArgumentCaptor<ElicitationContent> written =
            org.mockito.ArgumentCaptor.forClass(ElicitationContent.class);
        verify(service.elicitations).insertText(written.capture());
        assertThat(column(written.getValue(), "supplementsContentId"))
            .as("the answer gave no text, so the addendum takes the question's").isEqualTo(950L);
        assertThat(column(written.getValue(), "kind")).isEqualTo("addendum");
    }

    @Test
    void an_addendum_is_refused_outside_the_work_and_for_another_than_the_commissioner() {
        Task task = sentAt(1, "open");
        commissionedBy("ada", task);
        TaskService.Annotate addendum = annotate(NOW.toString(),
            new TaskService.Addendum(TaskService.Part.DISPATCH, null, null, "x"));

        assertRefusedWithTask(() -> service.annotate(CONSOLE, FIRST, SCOPE, addendum, PROVENANCE),
            DispatchException.Reason.TRANSITION_NOT_PERMITTED);
        task.claim();
        commissionedBy("bob", task);
        assertRefusedWithTask(() -> service.annotate(CONSOLE, FIRST, SCOPE, addendum, PROVENANCE),
            DispatchException.Reason.RATIFICATION_NOT_PERMITTED);
        commissionedBy("ada", task);
        assertRefused(() -> service.annotate(CONSOLE, FIRST, SCOPE, annotate(null,
                addendum.addendum()), PROVENANCE),
            DispatchException.Reason.CONFLICT_TOKEN_MISSING, List.of());
        verify(acts, never()).write(any(), anyLong(), any(), any(), any(), any());
        assertThat(inserted).isEmpty();
    }

    @Test
    void an_addendum_to_a_text_the_task_lacks_or_past_z_is_refused_naming_the_path() {
        Task task = sentAt(1, "active");
        commissionedBy("ada", task);
        when(tasks.commissionText(SCOPE, 700L)).thenReturn(Optional.empty());
        when(tasks.commissionCriteria(SCOPE, task.id())).thenReturn(List.of());

        assertRefused(() -> service.annotate(CONSOLE, FIRST, SCOPE, annotate(NOW.toString(),
                new TaskService.Addendum(TaskService.Part.DISPATCH, null, null, "x")),
                PROVENANCE),
            DispatchException.Reason.REFERENCE_ABSENT, List.of("fields.part"));
        assertRefused(() -> service.annotate(CONSOLE, FIRST, SCOPE, annotate(NOW.toString(),
                new TaskService.Addendum(TaskService.Part.DISPATCH, "c3", null, "x")),
                PROVENANCE),
            DispatchException.Reason.REFERENCE_ABSENT, List.of("fields.criterion"));
        assertRefused(() -> service.annotate(CONSOLE, FIRST, SCOPE, annotate(NOW.toString(),
                new TaskService.Addendum(TaskService.Part.ANSWER, null, "q1", "x")),
                PROVENANCE),
            DispatchException.Reason.REFERENCE_ABSENT, List.of("fields.part"));

        when(tasks.commissionText(SCOPE, 700L)).thenReturn(Optional.of(901L));
        when(tasks.addendaTo(SCOPE, 901L)).thenReturn(26L);
        assertRefused(() -> service.annotate(CONSOLE, FIRST, SCOPE, annotate(NOW.toString(),
                new TaskService.Addendum(TaskService.Part.DISPATCH, null, null, "x")),
                PROVENANCE),
            DispatchException.Reason.ADDENDUM_SUFFIX_EXHAUSTED, List.of("fields.part"));
        verify(acts, never()).write(any(), anyLong(), any(), any(), any(), any());
        assertThat(inserted).isEmpty();

        when(tasks.addendaTo(SCOPE, 901L)).thenReturn(25L);
        writes(Act.Kind.ANNOTATE, Act.State.ACTIVE, task);
        service.annotate(CONSOLE, FIRST, SCOPE, annotate(NOW.toString(),
            new TaskService.Addendum(TaskService.Part.DISPATCH, null, null, "x")), PROVENANCE);
        assertThat(inserted).as("RED STATE, observed: the twenty-sixth addendum, z, is taken")
            .hasSize(1);
    }

    /** A sent task at a sub, locked as the store would answer it, in the state given. */
    private Task sentAt(int sub, String state) {
        Task task = draftAt(sub);
        task.send(new Commission(SCOPE, 1L, INSTANCE, draft(task.id(), ONLY), ONLY));
        switch (state) {
            case "active" -> task.claim();
            case "on_hold" -> {
                task.claim();
                task.hold("dependency");
            }
            case "closed" -> task.close("accepted");
            default -> {
                // "open": a task is open once sent, so no further transition is due.
            }
        }
        when(instances.lockInstance(SCOPE, SELECTOR, 4L)).thenReturn(Optional.of(instance));
        when(actRows.lastTaskAt(SCOPE, task.id())).thenReturn(Optional.of(NOW));
        return task;
    }

    /** The act a call writes on the task, by its kind and the state it leaves. */
    private Act writes(Act.Kind kind, Act.State state, Task task) {
        Act act = Mockito.mock(Act.class);
        when(act.id()).thenReturn(800L);
        when(acts.write(SCOPE, INSTANCE, kind, state, task.id(), PROVENANCE)).thenReturn(act);
        return act;
    }

    /** The act send of the commission in force, by the subject given. */
    private void commissionedBy(String subject, Task task) {
        Act send = Mockito.mock(Act.class);
        when(send.id()).thenReturn(700L);
        when(send.actorSubject()).thenReturn(subject);
        when(tasks.youngestOfKind(SCOPE, task.id(), "send")).thenReturn(Optional.of(send));
    }

    /** The target of a relate, seen in its scope. */
    private void target() {
        Instance other = Instance.started(TARGET_SCOPE, 2L, 3L, VERSION, "another");
        other.id = 88L;
        when(tasks.instance(TARGET_SCOPE, "satellite", 3L)).thenReturn(Optional.of(other));
        when(tasks.task(TARGET_SCOPE, 88L, 1)).thenReturn(Optional.of(
            withId(Task.drafted(TARGET_SCOPE, 88L, 1), 990L)));
    }

    private static TaskService.Annotate annotate(@Nullable String token,
                                                 TaskService.Addendum addendum) {
        return new TaskService.Annotate(token, IdempotencyKey.NONE, addendum);
    }

    private static void assertRefusedWithTask(Runnable call, DispatchException.Reason reason) {
        assertThatThrownBy(call::run)
            .isInstanceOfSatisfying(DispatchException.class, refused -> {
                assertThat(refused.reason()).isEqualTo(reason);
                assertThat(refused.task()).as("with the task as it stands").isPresent();
            });
    }

    /** A column of a row the service wrote, as the store would take it. */
    private static Object column(Object row, String name) {
        try {
            Field field = row.getClass().getDeclaredField(name);
            field.setAccessible(true);
            return field.get(row);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    // -----------------------------------------------------------------------
    // the digest
    // -----------------------------------------------------------------------

    @Test
    void the_digest_holds_the_free_fields_in_one_form_whatever_their_order() {
        Map<String, Object> one = new LinkedHashMap<>();
        one.put("a", 1);
        one.put("b", List.of("x", 2.50));
        Map<String, Object> other = new LinkedHashMap<>();
        other.put("b", List.of("x", 2.5));
        other.put("a", 1L);
        assertThat(TaskService.canonical(one)).isEqualTo(TaskService.canonical(other));
        BigDecimal scaled = new BigDecimal("2.50");
        BigDecimal plain = new BigDecimal("2.5");
        assertThat(scaled).as("the witness: two decimals that differ in their scale alone")
            .isNotEqualTo(plain);
        assertThat(TaskService.canonical(Map.of("a", 1, "b", List.of("x", scaled))))
            .as("a decimal is held without its trailing zeros")
            .isEqualTo(TaskService.canonical(Map.of("a", 1, "b", List.of("x", plain))));
        assertThat(TaskService.same(one, Map.of("a", 2))).as("RED STATE, observed: another value "
            + "is another document").isFalse();
        assertThat(TaskService.digest(SLUG, SELECTOR, create(new TaskService.Drafting("t", null,
                null, null, List.of("ab", "c"), null, null), IdempotencyKey.NONE)))
            .as("the criteria are counted, so their texts cannot shift into each other")
            .isNotEqualTo(TaskService.digest(SLUG, SELECTOR, create(new TaskService.Drafting("t",
                null, null, null, List.of("a", "bc"), null, null), IdempotencyKey.NONE)));
    }

    @Test
    void the_digest_holds_a_due_date_and_a_create_without_one_keeps_the_digest_it_had() {
        TaskService.Create undated = create(drafting(), IdempotencyKey.NONE);
        TaskService.Create dated = new TaskService.Create(PARENT, drafting(), null, List.of(),
            IdempotencyKey.NONE, DAY);

        assertThat(TaskService.digest(SLUG, SELECTOR, undated))
            .as("the arguments before V9, and the digest they had")
            .isEqualTo(IdempotencyService.digestOf(java.util.Arrays.asList("create", SLUG,
                SELECTOR, PARENT.complete(), "a title", null, null, null, "criteria 0", null,
                null, null, "references 0")));
        assertThat(TaskService.digest(SLUG, SELECTOR, dated))
            .as("RED STATE, observed: a due date is among the arguments a key is held against")
            .isNotEqualTo(TaskService.digest(SLUG, SELECTOR, undated));
    }

    // -----------------------------------------------------------------------

    private void declare(Activity... declared) {
        DefinitionVersion version = Mockito.mock(DefinitionVersion.class);
        when(definitions.bound(SCOPE, VERSION)).thenReturn(Optional.of(
            new DefinitionRepository.Declared(version, List.of(declared), List.of(), List.of(),
                List.of(), List.of(), List.of())));
    }

    private static Activity activity(long id, String name) {
        Activity activity = Mockito.mock(Activity.class);
        when(activity.id()).thenReturn(id);
        when(activity.name()).thenReturn(name);
        return activity;
    }

    private static TaskService.Drafting drafting() {
        return new TaskService.Drafting("a title", null, null, null, List.of(), null, null);
    }

    private static TaskService.Create create(TaskService.Drafting drafting, IdempotencyKey key) {
        return new TaskService.Create(PARENT, drafting, null, List.of(), key);
    }

    private static TaskService.Update dueOn(String token, LocalDate day) {
        return new TaskService.Update(token, null, null, null, null, null, null, null, day,
            Set.of());
    }

    private static TaskService.Update update(@Nullable String token, @Nullable String title,
                                             Set<TaskService.Clearable> clear) {
        return new TaskService.Update(token, title, null, null, null, null, null, null, null,
            clear);
    }

    /** A task in draft at a sub of the instance, locked as the store would answer it. */
    private Task draftAt(int sub) {
        Task task = withId(Task.drafted(SCOPE, INSTANCE, sub), 500L + sub);
        when(tasks.lockTask(SCOPE, INSTANCE, sub)).thenReturn(Optional.of(task));
        return task;
    }

    private static Draft draft(long taskId, @Nullable Long activity) {
        return withId(new Draft(SCOPE, taskId, new Draft.Control("a title", activity, null, null),
            NOW), 600L);
    }

    private static void assertRefused(Runnable call, DispatchException.Reason reason,
                                      List<String> offenders) {
        assertThatThrownBy(call::run)
            .isInstanceOfSatisfying(DispatchException.class, refused -> {
                assertThat(refused.reason()).isEqualTo(reason);
                assertThat(refused.offenders()).isEqualTo(offenders);
            });
    }

    /** The surrogate the store would draw at the insert. */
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
