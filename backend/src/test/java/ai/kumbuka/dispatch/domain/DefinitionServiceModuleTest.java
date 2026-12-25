/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.adapter.payload.Payloads;
import ai.kumbuka.dispatch.adapter.payload.SerialisationCustomizer;
import ai.kumbuka.dispatch.repository.DefinitionRepository;
import ai.kumbuka.dispatch.repository.InstanceRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.mockito.Mockito;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * The definitions against mocked repositories: how the read assembles the
 * rows a version declares into the answer, that it fills the marks of the
 * tenant before it reads the version in force and not before a read by
 * number, and that it answers {@code NOT_FOUND} where the repository finds no
 * version (REA-0026 D27); and the refusals and the order of {@code activate}
 * (D29): a caller the token does not name human is refused before anything
 * is read or written, a version that is or was in force is refused with its
 * state, and the version leaving force is retired before the draft is put in
 * force.
 *
 * <p>The rows are handed in the order the repository reads them; what the
 * store holds and how the read is bounded is observed in {@code
 * ReadDefinitionIT}, {@code DefinitionTenancyIT} and {@code
 * SchemaVersionIT}.
 */
class DefinitionServiceModuleTest {

    private static final UUID SCOPE = UUID.fromString("00000000-0000-0000-0000-0000000000bb");
    private static final String SELECTOR = "sprint";
    private static final String SCOPE_NAME = "probe";
    private static final DefinedSelector AT = new DefinedSelector(SCOPE, SCOPE_NAME, SELECTOR);
    private static final String CHOICE = "choice";
    private static final String LEVEL = "level";

    private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");

    private DefinitionRepository repository;
    private InstanceRepository instances;
    private ControlFieldTypeCheck typeCheck;
    private ControlFieldAdditionalStorage storage;
    private DefinitionService reader;

    @BeforeEach
    void wire() {
        repository = Mockito.mock(DefinitionRepository.class);
        instances = Mockito.mock(InstanceRepository.class);
        typeCheck = Mockito.mock(ControlFieldTypeCheck.class);
        storage = Mockito.mock(ControlFieldAdditionalStorage.class);
        reader = new DefinitionService(repository, instances, typeCheck, storage,
            Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void the_rows_of_a_version_are_assembled_into_its_answer() {
        DefinitionVersion version = version();
        Enumeration level = enumeration(31L, LEVEL);
        Enumeration empty = enumeration(32L, "empty");
        ControlField choice = field(41L, LEVEL, CHOICE, 31L);
        ControlField note = field(42L, "note", "text", null);
        when(note.many()).thenReturn(true);
        Activity review = activity(51L, "review", true);
        Activity file = activity(52L, "file", false);
        DefinitionRepository.Declared declared = new DefinitionRepository.Declared(version,
            List.of(review, file),
            List.of(label(null, "approved"), label(51L, "accepted"), label(51L, "rejected")),
            List.of(level, empty),
            List.of(value(31L, "low"), value(31L, "high")),
            List.of(choice, note),
            List.of(contract(51L, 41L, true), contract(null, 42L, false)));
        when(repository.selected(SCOPE, SELECTOR, 2)).thenReturn(Optional.of(declared));

        DefinitionView view = reader.read(SCOPE, SELECTOR, 2);

        assertThat(List.of(view.selector(), view.version(), view.state(),
                view.verdictRequired(), view.outcomeRequired()))
            .as("the head of the version")
            .containsExactly(SELECTOR, 2, "active", true, false);
        assertThat(view.outcomeLabels()).as("the version's own labels")
            .containsExactly("approved");
        assertThat(view.schema()).as("each field, a choice field with the name of its "
                + "enumeration and every other without one, each with its mark many")
            .containsExactly(new DefinitionView.SchemaField(LEVEL, CHOICE, LEVEL, false, null),
                new DefinitionView.SchemaField("note", "text", null, true, null));
        assertThat(view.enumerations()).as("each enumeration with its values, an empty one "
                + "with none")
            .containsExactly(new DefinitionView.NamedValues(LEVEL, List.of("low", "high")),
                new DefinitionView.NamedValues("empty", List.of()));
        assertThat(view.activities()).as("each activity with its own labels and contract")
            .containsExactly(
                new DefinitionView.ActivityEntry("review", true, true, true,
                    List.of("accepted", "rejected"),
                    List.of(new DefinitionView.ContractEntry(LEVEL, true)), "text", true),
                new DefinitionView.ActivityEntry("file", false, false, false, List.of(),
                    List.of(), "none", false));
        assertThat(view.startContract()).as("the fields of no activity: the start contract")
            .containsExactly(new DefinitionView.ContractEntry("note", false));
        assertThat(view.systemEnumerations()).as("every system enumeration, by its name")
            .extracting(DefinitionView.NamedValues::name)
            .containsExactly("task_state", "instance_state", "act_kind", "verdict",
                "task_resolution", "hold_reason", "criterion_status", "path");
    }

    @Test
    void a_read_by_number_reads_the_version_whether_or_not_it_is_seeded_and_fills_nothing() {
        when(repository.selected(SCOPE, SELECTOR, 2)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> reader.read(SCOPE, SELECTOR, 2))
            .isInstanceOfSatisfying(DispatchException.class, refused ->
                assertThat(refused.reason()).isEqualTo(DispatchException.Reason.NOT_FOUND));
        verify(repository).selected(SCOPE, SELECTOR, 2);
        verify(repository, never()).fillMarks();
    }

    @Test
    void no_version_in_force_is_refused_as_not_found_after_the_fill() {
        when(repository.selected(SCOPE, SELECTOR, null)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> reader.read(SCOPE, SELECTOR, null))
            .isInstanceOfSatisfying(DispatchException.class, refused ->
                assertThat(refused.reason()).isEqualTo(DispatchException.Reason.NOT_FOUND));
        InOrder order = inOrder(repository);
        order.verify(repository).fillMarks();
        order.verify(repository).selected(SCOPE, SELECTOR, null);
    }

    @Test
    void an_activation_by_a_caller_the_token_does_not_name_human_is_refused_before_any_read() {
        for (Actor actor : List.of(actor(IdentityKind.TECHNICAL), actor(IdentityKind.INTERNAL),
                actor(null))) {
            assertThatThrownBy(() -> reader.activate(actor, SCOPE, SELECTOR, 2, PROVENANCE))
                .as("a version is put in force by a person: %s", actor.kind())
                .isInstanceOfSatisfying(DispatchException.class, refused ->
                    assertThat(refused.reason())
                        .isEqualTo(DispatchException.Reason.IDENTITY_KIND_REFUSED));
        }
        verifyNoInteractions(repository, instances);
    }

    @Test
    void an_activation_of_a_version_that_is_or_was_in_force_is_refused_with_its_state() {
        lockedSelector();
        DefinitionVersion retired = stored(1, false, false, "retired");
        DefinitionVersion active = stored(2, true, false, "active");
        when(repository.versionsOf(SCOPE, 7L)).thenReturn(List.of(retired, active));

        for (int number : List.of(1, 2)) {
            assertThatThrownBy(() -> reader.activate(actor(IdentityKind.HUMAN), SCOPE,
                    SELECTOR, number, PROVENANCE))
                .isInstanceOfSatisfying(DispatchException.class, refused -> {
                    assertThat(refused.reason())
                        .isEqualTo(DispatchException.Reason.VERSION_ACTIVATED);
                    assertThat(refused.versionState()).as("the version's state travels")
                        .contains(number == 1 ? "retired" : "active");
                });
        }
        assertThatThrownBy(() -> reader.activate(actor(IdentityKind.HUMAN), SCOPE, SELECTOR,
                9, PROVENANCE))
            .as("a number the selector does not hold")
            .isInstanceOfSatisfying(DispatchException.class, refused ->
                assertThat(refused.reason()).isEqualTo(DispatchException.Reason.NOT_FOUND));
        verify(retired, never()).activate(any());
        verify(active, never()).leaveForce(any());
        verify(repository, never()).insert(any());
    }

    @Test
    void an_activation_retires_the_version_in_force_before_it_puts_the_draft_in_force() {
        lockedSelector();
        DefinitionVersion stale = stored(1, false, true, "active");
        DefinitionVersion current = stored(2, true, false, "retired");
        DefinitionVersion draft = stored(3, false, true, "draft");
        when(repository.versionsOf(SCOPE, 7L)).thenReturn(List.of(stale, current, draft));
        when(repository.nextActSequence(SCOPE, 23L)).thenReturn(2);
        when(repository.bound(SCOPE, 23L)).thenReturn(Optional.of(
            new DefinitionRepository.Declared(draft, List.of(), List.of(), List.of(), List.of(),
                List.of(), List.of())));

        DefinitionView view = reader.activate(actor(IdentityKind.HUMAN), SCOPE, SELECTOR, 3,
            PROVENANCE);

        assertThat(view.version()).isEqualTo(3);
        InOrder order = inOrder(instances, repository, stale, current, draft);
        order.verify(instances).lockSelector(SCOPE, SELECTOR);
        order.verify(repository).fillMarks();
        order.verify(current).leaveForce(NOW);
        order.verify(repository).flush();
        order.verify(draft).activate(NOW);
        order.verify(repository).flush();
        order.verify(repository).insert(any(DefinitionAct.class));
        verify(stale).retire();
        verify(stale, never()).leaveForce(any());
    }

    // -----------------------------------------------------------------------
    // define and the seam at the definition (REA-0027 D7, D22; REA-0026 D26)
    // -----------------------------------------------------------------------

    /**
     * The check is asked under the lock of the selector, so the lock is taken
     * first; nothing is read or written past it before the check answers. The
     * selector here is one the scope does not declare, so a refusal of the
     * check comes before {@code NOT_FOUND}, the order {@code define} answered
     * in before the check moved under the lock (REA-0027 D29 (2)).
     */
    @Test
    void define_raises_the_first_refusal_of_the_type_check_before_writing() {
        DefinitionService.Define content = twoFields();
        when(typeCheck.definitionRefusals(AT, content)).thenReturn(List.of(
            new DefinitionRefusal(FieldRefusal.Code.CONTRACT_FIELD_MISTYPED,
                DefinitionRefusal.Part.SCHEMA, 1),
            new DefinitionRefusal(FieldRefusal.Code.CONTRACT_FIELD_UNDECLARED,
                DefinitionRefusal.Part.ACTIVITIES, 0)));

        assertThatThrownBy(() -> reader.define(SCOPE, SCOPE_NAME, SELECTOR, content, PROVENANCE))
            .as("the first refusal, by its code and the path of its entry alone")
            .isInstanceOfSatisfying(DispatchException.class, refused -> {
                assertThat(refused.reason())
                    .isEqualTo(DispatchException.Reason.CONTRACT_FIELD_MISTYPED);
                assertThat(refused.offenders()).containsExactly("fields.schema[1]");
                assertThat(refused.getMessage()).doesNotContain(MARKED);
            });
        InOrder lockedFirst = inOrder(instances, typeCheck);
        lockedFirst.verify(instances).lockSelector(SCOPE, SELECTOR);
        lockedFirst.verify(typeCheck).definitionRefusals(AT, content);
        verifyNoMoreInteractions(instances);
        verifyNoInteractions(repository, storage);

        when(typeCheck.definitionRefusals(AT, content)).thenReturn(List.of(
            new DefinitionRefusal(FieldRefusal.Code.CONTRACT_FIELD_UNDECLARED,
                DefinitionRefusal.Part.ACTIVITIES, 0)));
        assertThatThrownBy(() -> reader.define(SCOPE, SCOPE_NAME, SELECTOR, content, PROVENANCE))
            .isInstanceOfSatisfying(DispatchException.class, refused -> {
                assertThat(refused.reason())
                    .isEqualTo(DispatchException.Reason.CONTRACT_FIELD_UNDECLARED);
                assertThat(refused.offenders()).containsExactly("fields.activities[0]");
            });
        verify(instances, times(2)).lockSelector(SCOPE, SELECTOR);
        verifyNoMoreInteractions(instances);
        verifyNoInteractions(repository, storage);

        when(typeCheck.definitionRefusals(AT, content)).thenReturn(List.of());
        assertThatThrownBy(() -> reader.define(SCOPE, SCOPE_NAME, SELECTOR, content, PROVENANCE))
            .as("RED STATE, observed: the same version, admitted by the check, goes on to the "
                + "selector, which this scope does not declare")
            .isInstanceOfSatisfying(DispatchException.class, refused ->
                assertThat(refused.reason()).isEqualTo(DispatchException.Reason.NOT_FOUND));
        verify(instances, times(3)).lockSelector(SCOPE, SELECTOR);
        verifyNoInteractions(repository, storage);
    }

    @Test
    void a_refusal_of_the_type_check_naming_an_entry_the_version_does_not_have_is_a_defect() {
        DefinitionService.Define content = twoFields();
        when(typeCheck.definitionRefusals(AT, content)).thenReturn(List.of(
            new DefinitionRefusal(FieldRefusal.Code.CONTRACT_FIELD_MISTYPED,
                DefinitionRefusal.Part.SCHEMA, 2)));

        assertThatThrownBy(() -> reader.define(SCOPE, SCOPE_NAME, SELECTOR, content, PROVENANCE))
            .as("a position past the schema is no answer to the caller")
            .isInstanceOf(IllegalStateException.class);
        verify(instances).lockSelector(SCOPE, SELECTOR);
        verifyNoMoreInteractions(instances);
        verifyNoInteractions(repository, storage);
    }

    @Test
    void define_calls_the_additional_store_once_after_the_version_its_rows_and_its_act() {
        DefinitionService.Define content = empty();
        when(typeCheck.definitionRefusals(AT, content)).thenReturn(List.of());
        lockedSelector();
        DefinitionVersion written = stored(1, false, true, "draft");
        when(repository.insert(any())).thenAnswer(call -> call.getArgument(0)
            instanceof DefinitionVersion ? written : call.getArgument(0));
        DefinitionRepository.Declared declared = new DefinitionRepository.Declared(written,
            List.of(), List.of(), List.of(), List.of(), List.of(), List.of());
        when(repository.bound(SCOPE, 21L)).thenReturn(Optional.of(declared));

        reader.define(SCOPE, SCOPE_NAME, SELECTOR, content, PROVENANCE);

        InOrder order = inOrder(typeCheck, instances, repository, storage);
        order.verify(instances).lockSelector(SCOPE, SELECTOR);
        order.verify(typeCheck).definitionRefusals(AT, content);
        order.verify(repository).versionsOf(SCOPE, 7L);
        order.verify(repository).insert(any(DefinitionVersion.class));
        order.verify(repository).insert(any(DefinitionAct.class));
        order.verify(repository).bound(SCOPE, 21L);
        order.verify(storage).storeDefinition(declared, content);
        verify(storage).storeDefinition(any(), any());
        verify(typeCheck).definitionRefusals(any(), any());
    }

    @Test
    void a_failure_of_the_additional_store_fails_define() {
        DefinitionService.Define content = empty();
        when(typeCheck.definitionRefusals(AT, content)).thenReturn(List.of());
        lockedSelector();
        DefinitionVersion written = stored(1, false, true, "draft");
        when(repository.insert(any())).thenAnswer(call -> call.getArgument(0)
            instanceof DefinitionVersion ? written : call.getArgument(0));
        when(repository.bound(SCOPE, 21L)).thenReturn(Optional.of(
            new DefinitionRepository.Declared(written, List.of(), List.of(), List.of(),
                List.of(), List.of(), List.of())));
        Mockito.doThrow(new IllegalStateException("the store refuses")).when(storage)
            .storeDefinition(any(), any());

        assertThatThrownBy(() -> reader.define(SCOPE, SCOPE_NAME, SELECTOR, content, PROVENANCE))
            .as("the failure leaves define, whose transaction it rolls back (DefinitionSeamIT)")
            .hasMessage("the store refuses");
    }

    @Test
    void the_read_places_the_members_the_store_answers_on_their_entries_unread() {
        DefinitionVersion version = version();
        ControlField note = field(41L, "note", "text", null);
        ControlField level = field(42L, LEVEL, "text", null);
        DefinitionRepository.Declared declared = new DefinitionRepository.Declared(version,
            List.of(), List.of(), List.of(), List.of(), List.of(note, level), List.of());
        when(repository.selected(SCOPE, SELECTOR, 2)).thenReturn(Optional.of(declared));
        Object stored = new Object();
        when(storage.definitionMembers(declared)).thenReturn(List.of(Map.of(),
            Map.of("origin", stored)));

        DefinitionView view = reader.read(SCOPE, SELECTOR, 2);

        assertThat(view.addedAt(0)).as("the first entry carries none").isEmpty();
        assertThat(view.addedAt(1).get("origin")).as("the second the very value answered")
            .isSameAs(stored);
        verify(storage).definitionMembers(declared);
        verify(storage).activityMembers(declared);
        verifyNoMoreInteractions(storage);
    }

    @Test
    void the_read_places_the_members_the_store_answers_on_their_activities_unread() {
        Activity review = activity(51L, "review", true);
        Activity file = activity(52L, "file", false);
        DefinitionRepository.Declared declared = new DefinitionRepository.Declared(version(),
            List.of(review, file), List.of(), List.of(), List.of(),
            List.of(field(41L, "note", "text", null)), List.of());
        when(repository.selected(SCOPE, SELECTOR, 2)).thenReturn(Optional.of(declared));
        Object stored = new Object();
        when(storage.activityMembers(declared)).thenReturn(List.of(Map.of(),
            Map.of("mode", stored)));

        DefinitionView view = reader.read(SCOPE, SELECTOR, 2);

        assertThat(view.addedAtActivity(0)).as("the first activity carries none").isEmpty();
        assertThat(view.addedAtActivity(1).get("mode")).as("the second the very value answered")
            .isSameAs(stored);
        assertThat(view.addedAt(0)).as("and the entry of the schema none").isEmpty();
    }

    @Test
    void a_store_that_answers_maps_not_one_per_activity_fails_the_read() {
        DefinitionRepository.Declared declared = new DefinitionRepository.Declared(version(),
            List.of(activity(51L, "review", true), activity(52L, "file", false)), List.of(),
            List.of(), List.of(), List.of(), List.of());
        when(repository.selected(SCOPE, SELECTOR, 2)).thenReturn(Optional.of(declared));
        when(storage.activityMembers(declared)).thenReturn(List.of(Map.of()));

        assertThatThrownBy(() -> reader.read(SCOPE, SELECTOR, 2))
            .as("one map for two activities: a defect of the part, no answer")
            .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void the_read_of_a_store_that_answers_none_carries_none() {
        DefinitionVersion version = version();
        ControlField note = field(41L, "note", "text", null);
        DefinitionRepository.Declared declared = new DefinitionRepository.Declared(version,
            List.of(), List.of(), List.of(), List.of(), List.of(note), List.of());
        when(repository.selected(SCOPE, SELECTOR, 2)).thenReturn(Optional.of(declared));
        when(storage.definitionMembers(declared)).thenReturn(List.of());

        DefinitionView view = reader.read(SCOPE, SELECTOR, 2);

        assertThat(view.added()).as("no map at all").isEmpty();
        assertThat(view.addedAt(0)).isEmpty();
    }

    @Test
    void a_store_that_answers_maps_not_one_per_entry_fails_the_read() {
        DefinitionVersion version = version();
        ControlField note = field(41L, "note", "text", null);
        DefinitionRepository.Declared declared = new DefinitionRepository.Declared(version,
            List.of(), List.of(), List.of(), List.of(), List.of(note), List.of());
        when(repository.selected(SCOPE, SELECTOR, 2)).thenReturn(Optional.of(declared));
        when(storage.definitionMembers(declared)).thenReturn(List.of(Map.of(), Map.of()));

        assertThatThrownBy(() -> reader.read(SCOPE, SELECTOR, 2))
            .as("two maps for a schema of one entry: a defect of the part, no answer")
            .isInstanceOf(IllegalStateException.class);
    }

    /**
     * R4 of REA-0027 D30 (1): a build's store written before the read of
     * the members added to the activities, overriding the read of those added
     * to the schema alone, still compiles, and the read answers the schema as
     * before and no member at an activity. The expectations are literals.
     */
    @Test
    void a_store_that_answers_the_members_of_the_schema_alone_reads_as_before()
        throws Exception {
        ControlFieldAdditionalStorage schemaAlone = new ControlFieldAdditionalStorage() {
            @Override
            public void store(Act act, List<CheckedField> values) {
                // Keeps nothing of an act.
            }

            @Override
            public void storeDefinition(DefinitionRepository.Declared version,
                                        DefinitionService.Define sent) {
                // Keeps nothing of a version.
            }

            @Override
            public List<Map<String, Object>> definitionMembers(
                DefinitionRepository.Declared version) {
                return List.of(Map.of(), Map.of("origin", "register/7"));
            }
        };
        DefinitionService schemaReader = new DefinitionService(repository, instances, typeCheck,
            schemaAlone, Clock.fixed(NOW, ZoneOffset.UTC));
        DefinitionRepository.Declared declared = new DefinitionRepository.Declared(version(),
            List.of(activity(51L, "review", true), activity(52L, "file", false)), List.of(),
            List.of(), List.of(),
            List.of(field(41L, "note", "text", null), field(42L, "summary", "text", null)),
            List.of());
        when(repository.selected(SCOPE, SELECTOR, 2)).thenReturn(Optional.of(declared));

        ObjectMapper wire = new ObjectMapper();
        new SerialisationCustomizer().customize(wire);
        JsonNode fields = wire.readTree(wire.writeValueAsString(
            Payloads.definition(schemaReader.read(SCOPE, SELECTOR, 2)))).get("fields");

        assertThat(fields.get("schema").toString())
            .as("the member at the second entry of the schema, as before")
            .isEqualTo("[{\"name\":\"note\",\"type\":\"text\",\"many\":false},"
                + "{\"name\":\"summary\",\"type\":\"text\",\"many\":false,"
                + "\"origin\":\"register/7\"}]");
        assertThat(fields.get("activities").toString())
            .as("no member at an activity")
            .isEqualTo("[{\"name\":\"review\",\"verdict_required\":true,"
                + "\"outcome_required\":true,\"criteria_required\":true,\"outcome_labels\":[],"
                + "\"result_contract\":[],\"input_kind\":\"text\",\"may_ask\":true},"
                + "{\"name\":\"file\",\"verdict_required\":false,\"outcome_required\":false,"
                + "\"criteria_required\":false,\"outcome_labels\":[],\"result_contract\":[],"
                + "\"input_kind\":\"none\",\"may_ask\":false}]");
    }

    @Test
    void the_read_of_a_definition_answers_the_parent_of_a_member_by_its_position() {
        DefinitionVersion version = version();
        ControlField structure = field(41L, "address", "structure", null);
        ControlField member = field(42L, "street", "text", null);
        when(member.parentFieldId()).thenReturn(Optional.of(41L));
        when(repository.selected(SCOPE, SELECTOR, 2)).thenReturn(Optional.of(
            new DefinitionRepository.Declared(version, List.of(), List.of(), List.of(),
                List.of(), List.of(structure, member), List.of())));

        assertThat(reader.read(SCOPE, SELECTOR, 2).schema())
            .as("the member names its parent by the parent's position, the field without one "
                + "names none")
            .containsExactly(new DefinitionView.SchemaField("address", "structure", null, false,
                    null),
                new DefinitionView.SchemaField("street", "text", null, false, 0));
    }

    /** A version that declares nothing beyond its two flags: the rows written are its own and its act. */
    private static DefinitionService.Define empty() {
        return new DefinitionService.Define(false, false, List.of(), List.of(), List.of(),
            List.of(), List.of());
    }

    /**
     * A version of two fields, a field and its member under the name a caller
     * chose, and one activity, with nothing added.
     */
    private static DefinitionService.Define twoFields() {
        return new DefinitionService.Define(false, false, List.of(),
            List.of(new DefinitionView.SchemaField("parent_field", "text", null, false, null),
                new DefinitionView.SchemaField(MARKED, "text", null, false, 0)),
            List.of(), List.of(new DefinitionView.ActivityEntry(MARKED, false, false, false,
                List.of(), List.of(), "text", false)), List.of());
    }

    // -----------------------------------------------------------------------

    private static final String MARKED = "zz_marked_5521";

    private static final Provenance PROVENANCE = new Provenance("a-subject", null,
        DispatchPermission.SCHEMA_MANAGE, Provenance.Path.INTERFACE, null);

    private static Actor actor(@Nullable IdentityKind kind) {
        return new Actor("a-subject", java.util.Set.of(DispatchPermission.SCHEMA_MANAGE), kind);
    }

    private void lockedSelector() {
        Selector selector = Mockito.mock(Selector.class);
        when(selector.id()).thenReturn(7L);
        when(instances.lockSelector(SCOPE, SELECTOR)).thenReturn(Optional.of(selector));
    }

    /** A stored version of the selector, as the marks and the state stand. */
    private static DefinitionVersion stored(int number, boolean inForce, boolean activatable,
                                            String state) {
        DefinitionVersion version = Mockito.mock(DefinitionVersion.class);
        when(version.id()).thenReturn(20L + number);
        when(version.version()).thenReturn(number);
        when(version.inForce()).thenReturn(inForce);
        when(version.activatable()).thenReturn(activatable);
        when(version.active()).thenReturn("active".equals(state));
        when(version.state()).thenReturn(state);
        return version;
    }

    // -----------------------------------------------------------------------

    private static DefinitionVersion version() {
        DefinitionVersion version = Mockito.mock(DefinitionVersion.class);
        when(version.id()).thenReturn(21L);
        when(version.version()).thenReturn(2);
        when(version.state()).thenReturn("active");
        when(version.verdictRequired()).thenReturn(true);
        when(version.outcomeRequired()).thenReturn(false);
        return version;
    }

    private static Enumeration enumeration(long id, String name) {
        Enumeration enumeration = Mockito.mock(Enumeration.class);
        when(enumeration.id()).thenReturn(id);
        when(enumeration.name()).thenReturn(name);
        return enumeration;
    }

    private static EnumerationValue value(long enumeration, String text) {
        EnumerationValue value = Mockito.mock(EnumerationValue.class);
        when(value.enumerationId()).thenReturn(enumeration);
        when(value.value()).thenReturn(text);
        return value;
    }

    private static ControlField field(long id, String name, String type,
                                      @Nullable Long enumeration) {
        ControlField field = Mockito.mock(ControlField.class);
        when(field.id()).thenReturn(id);
        when(field.name()).thenReturn(name);
        when(field.type()).thenReturn(type);
        when(field.enumerationId()).thenReturn(Optional.ofNullable(enumeration));
        return field;
    }

    /** An activity whose requirements and may_ask are all the flag given. */
    private static Activity activity(long id, String name, boolean needs) {
        Activity activity = Mockito.mock(Activity.class);
        when(activity.id()).thenReturn(id);
        when(activity.name()).thenReturn(name);
        when(activity.verdictRequired()).thenReturn(needs);
        when(activity.outcomeRequired()).thenReturn(needs);
        when(activity.criteriaRequired()).thenReturn(needs);
        when(activity.inputKind()).thenReturn(needs ? "text" : "none");
        when(activity.mayAsk()).thenReturn(needs);
        return activity;
    }

    private static OutcomeLabel label(@Nullable Long activity, String text) {
        OutcomeLabel label = Mockito.mock(OutcomeLabel.class);
        when(label.activityId()).thenReturn(Optional.ofNullable(activity));
        when(label.label()).thenReturn(text);
        return label;
    }

    private static ContractField contract(@Nullable Long activity, long field, boolean required) {
        ContractField contract = Mockito.mock(ContractField.class);
        when(contract.activityId()).thenReturn(Optional.ofNullable(activity));
        when(contract.controlFieldId()).thenReturn(field);
        when(contract.required()).thenReturn(required);
        return contract;
    }
}
