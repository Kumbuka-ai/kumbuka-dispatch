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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import java.lang.reflect.Field;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * R6 of the two parts a build replaces at a task, on the community defaults
 * (REA-0029 D12): a claim asks both, the visibility once with its task and
 * the admission once after the checks of the task's state, each with the
 * caller as its token names it, and the claim is answered as it always was --
 * the act {@code claim}, a holding, its receipt and its lease, the task
 * active -- and never writes an act {@code take_up_refused}.
 *
 * <p>The community defaults are spied on, not replaced: each answers what it
 * answers, and the spy only counts the calls. Against mocked repositories, as
 * {@code HoldingServiceModuleTest} holds the claim itself.
 */
class CommunityTaskPartsModuleTest {

    private static final UUID SCOPE = UUID.fromString("00000000-0000-0000-0000-0000000000ee");
    private static final Instant NOW = Instant.parse("2026-12-22T10:00:00.000001Z");
    private static final Instant ACT_AT = Instant.parse("2026-12-22T10:00:00.000002Z");
    private static final TaskAddress ADDRESS =
        new TaskAddress(new InstanceAddress("probe", "sprint", 4), 1);
    private static final Actor ADA = new Actor("ada", Set.of(DispatchPermission.TASK_EXECUTE),
        IdentityKind.TECHNICAL);
    private static final Provenance PROVENANCE = new Provenance("ada", null,
        DispatchPermission.TASK_EXECUTE, Provenance.Path.INTERFACE, null);

    private TaskRepository tasks;
    private ActService acts;
    private HoldingService service;
    private Task task;
    private TaskVisibility visibility;
    private TakeUpAdmission admission;

    @BeforeEach
    void wire() {
        tasks = Mockito.mock(TaskRepository.class);
        InstanceRepository instances = Mockito.mock(InstanceRepository.class);
        HoldingRepository holdings = Mockito.mock(HoldingRepository.class);
        ActRepository actRows = Mockito.mock(ActRepository.class);
        acts = Mockito.mock(ActService.class);
        service = new HoldingService(tasks, instances, holdings, actRows, acts,
            Clock.fixed(NOW, ZoneOffset.UTC));
        visibility = spy(new CommunityTaskVisibility());
        admission = spy(new CommunityTakeUpAdmission());
        set(service, "visibility", visibility);
        set(service, "admission", admission);
        Instance instance = Instance.started(SCOPE, 1L, 4L, 21L, "a title");
        instance.id = 77L;
        when(instances.lockInstance(SCOPE, "sprint", 4L)).thenReturn(Optional.of(instance));
        task = withId(Task.drafted(SCOPE, 77L, 1), 300L);
        task.release();
        when(tasks.lockTask(SCOPE, 77L, 1)).thenReturn(Optional.of(task));
        when(actRows.lastTaskAt(SCOPE, 300L)).thenReturn(Optional.of(NOW.minusSeconds(60)));
        when(holdings.holdings(SCOPE, 300L)).thenReturn(List.of());
    }

    @Test
    void a_claim_asks_both_community_defaults_once_and_is_answered_as_before() {
        Act claim = Mockito.mock(Act.class);
        when(claim.id()).thenReturn(9L);
        when(claim.at()).thenReturn(ACT_AT);
        when(acts.write(SCOPE, 77L, Act.Kind.CLAIM, Act.State.ACTIVE, 300L, PROVENANCE))
            .thenReturn(claim);
        when(tasks.insert(any(Holding.class))).thenReturn(withId(new Holding(SCOPE, 300L, 9L),
            5L));

        TaskView answered = service.claim(ADA, ADDRESS, SCOPE,
            new HoldingService.Claim(null, IdempotencyKey.NONE), PROVENANCE);

        TaskCaller caller = new TaskCaller("ada", IdentityKind.TECHNICAL, null);
        verify(visibility, times(1)).visible(caller, SCOPE,
            List.of(new TaskAsked(ADDRESS, 300L)));
        ArgumentCaptor<TakeUp> asked = ArgumentCaptor.forClass(TakeUp.class);
        verify(admission, times(1)).decide(asked.capture());
        assertThat(asked.getValue()).as("the admission is asked with the caller, the scope "
                + "and the task")
            .isEqualTo(new TakeUp(caller, SCOPE, new TaskAsked(ADDRESS, 300L)));
        assertThat(List.of(answered.state(), task.state())).containsExactly("active", "active");
        assertThat(answered.standing().receipt()).as("the claim hands out its receipt")
            .isNotNull();
        verify(acts, times(1)).write(SCOPE, 77L, Act.Kind.CLAIM, Act.State.ACTIVE, 300L,
            PROVENANCE);
        Mockito.verifyNoMoreInteractions(acts);
    }

    // -----------------------------------------------------------------------

    private static void set(Object target, String name, Object value) {
        try {
            Field field = target.getClass().getDeclaredField(name);
            field.setAccessible(true);
            field.set(target, value);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("RED STATE, expected before the seam: the service "
                + "carries no part " + name, e);
        }
    }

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
