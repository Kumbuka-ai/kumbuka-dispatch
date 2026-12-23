/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import ai.kumbuka.dispatch.domain.Instance;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThatNoException;

/**
 * The start-up checks of the calls a build adds to an instance (REA-0029 D12
 * (3), D15 (2)), observed refusing: each is run against a call that breaks it,
 * beside a call that passes them all, so a check that stopped refusing turns
 * this red. The checks take the core's identities and the added calls, so
 * this runs without the service; that the declaration the service serves
 * passes them is observed in {@code AddedCallSurfaceIT} and {@code
 * CommunityAddedCallsIT}.
 *
 * <p>The names, permissions and texts are the test's, written here.
 */
class AddedCallDeclarationTest {

    /** Two identities of the core, as the declaration names them. */
    private static final List<String> CORE = List.of("dispatch_conclude", "dispatch_read");

    @Test
    void a_complete_call_and_no_call_at_all_start() {
        assertThatNoException().isThrownBy(() ->
            SurfaceDeclaration.requireServableAdded(CORE, List.of(call("probe_set"))));
        assertThatNoException().isThrownBy(() ->
            SurfaceDeclaration.requireServableAdded(CORE, List.of()));
    }

    @Test
    void a_name_that_hides_a_core_call_or_another_added_call_refuses_the_start() {
        assertRefused(List.of(call("conclude")), "dispatch_conclude");
        assertRefused(List.of(call("probe_set"), call("probe_set")), "dispatch_probe_set");
    }

    @Test
    void a_name_outside_its_form_refuses_the_start() {
        for (String name : List.of("Probe_set", "probe-set", "probe:set", "probe/set", "1probe",
                "")) {
            assertRefused(List.of(call(name)), "'" + name + "'");
        }
    }

    @Test
    void a_permission_of_the_core_or_a_blank_one_refuses_the_start() {
        assertRefused(List.of(withPermission("dispatch.instance.conclude")),
            "dispatch.instance.conclude");
        assertRefused(List.of(withPermission(" ")), "dispatch_probe_set");
    }

    @Test
    void another_effect_class_or_no_state_refuses_the_start() {
        assertRefused(List.of(new AddedCall("probe_set", "example.probe.set",
            EffectClass.ITEM_READ_CALL, () -> "Sets a value.", List.of(field()), () -> "set it",
            Set.of(Instance.State.RUNNING), Set.of())), "ITEM_READ_CALL");
        assertRefused(List.of(new AddedCall("probe_set", "example.probe.set",
            EffectClass.ITEM_TRANSITION, () -> "Sets a value.", List.of(field()),
            () -> "set it", Set.of(), Set.of())), "no state");
    }

    /**
     * On a closed instance no call is open (REA-0029 D12 (3)), so a call
     * that names the closed state among the states it is offered in, or
     * alone, refuses the start, naming the call.
     */
    @Test
    void a_call_offered_on_a_closed_instance_refuses_the_start() {
        assertRefused(List.of(inStates(Set.of(Instance.State.RUNNING, Instance.State.CLOSED))),
            "dispatch_probe_set");
        assertRefused(List.of(inStates(Set.of(Instance.State.CLOSED))), "dispatch_probe_set");
        assertThatNoException().as("RED STATE, observed: the same call offered on a running "
                + "instance alone starts, so the refusals above are the closed state's")
            .isThrownBy(() -> SurfaceDeclaration.requireServableAdded(CORE,
                List.of(inStates(Set.of(Instance.State.RUNNING)))));
    }

    @Test
    void a_missing_description_or_one_over_the_budget_refuses_the_start() {
        assertRefused(List.of(withText(" ")), "without a description");
        assertRefused(List.of(withText("x".repeat(SurfaceDeclaration.DESCRIPTION_BUDGET + 1))),
            "over the budget");
        assertThatNoException().isThrownBy(() -> SurfaceDeclaration.requireServableAdded(CORE,
            List.of(withText("x".repeat(SurfaceDeclaration.DESCRIPTION_BUDGET)))));
    }

    @Test
    void an_argument_outside_fields_twice_undescribed_or_unchecked_refuses_the_start() {
        assertRefused(List.of(withFields(Argument.top("probe_value", Argument.STRING,
            () -> "a value"))), "'probe_value'");
        assertRefused(List.of(withFields(field(), field())), "'probe_value'");
        assertRefused(List.of(withFields(Argument.field("probe_value", Argument.STRING,
            () -> " "))), "'probe_value'");
        assertRefused(List.of(withFields(Argument.field("probe_count", Argument.INTEGER,
            () -> "a count"))), "'probe_count'");
        assertRefused(List.of(withFields(Argument.fieldObjects("probe_rows",
            List.of(Argument.member("id", Argument.STRING, true, () -> "an id")),
            () -> "rows"))), "'probe_rows'");
        assertThatNoException().isThrownBy(() -> SurfaceDeclaration.requireServableAdded(CORE,
            List.of(withFields(field(),
                Argument.field("probe_flag", Argument.BOOLEAN, "false", () -> "a flag"),
                Argument.field("probe_map", Argument.OBJECT, Argument.UNSET, () -> "a map"),
                Argument.fieldList("probe_refs", Argument.REFERENCE_PATTERN, () -> "refs"),
                Argument.oneOf("probe_kind", Argument.Placement.FIELDS, Argument.UNSET,
                    List.of(Argument.value("a", () -> "the first")), () -> "a kind")))));
    }

    /**
     * The view of the declaration of an added call: the address and the key
     * before the part's own argument, its names on each surface, the answer
     * of an act on an instance, and the refusals every writing call on an
     * instance shares with the reuse of a key and the part's own.
     */
    @Test
    void an_added_call_is_declared_as_a_call_on_an_instance() {
        AddedCall call = new AddedCall("probe_set", "example.probe.set",
            EffectClass.ITEM_TRANSITION, () -> "Sets a value.", List.of(field()), () -> "set it",
            Set.of(Instance.State.RUNNING), Set.of(RefusalCode.CONFLICT_TOKEN_STALE));

        assertThat(call.arguments()).extracting(Argument::name)
            .containsExactly("address", "idempotency_key", "probe_value");
        assertThat(call.topArguments()).extracting(Argument::required)
            .containsExactly(true, false);
        assertThat(List.of(call.call(), call.verb(), call.on(Surface.MCP), call.on(Surface.REST),
                call.verbName(Surface.MCP).toString(), call.verbName(Surface.REST).toString()))
            .containsExactly("dispatch_probe_set", "probe_set", "dispatch_probe_set",
                "probe_set", "dispatch_probe_set", "probe_set");
        assertThat(call.answerShape()).isEqualTo(AnswerShape.INSTANCE);
        assertThat(call.readPermission()).isFalse();
        assertThat(call.refusals()).containsExactlyInAnyOrder(RefusalCode.ADDRESS_MALFORMED,
            RefusalCode.ARGUMENT_UNKNOWN, RefusalCode.ARGUMENT_MISSING,
            RefusalCode.ARGUMENT_INVALID, RefusalCode.HEADER_INVALID,
            RefusalCode.ROLE_INSUFFICIENT, RefusalCode.NOT_FOUND, RefusalCode.VERB_NOT_CARRIED,
            RefusalCode.SCOPE_KIND_UNSUPPORTED, RefusalCode.UNEXPECTED_FAILURE,
            RefusalCode.PAYLOAD_MALFORMED, RefusalCode.SCOPE_LOCKED,
            RefusalCode.SCOPE_READ_ONLY, RefusalCode.ADDRESS_TRUNCATED,
            RefusalCode.TRANSITION_REFUSED, RefusalCode.IDEMPOTENCY_KEY_REUSED,
            RefusalCode.CONFLICT_TOKEN_STALE);
    }

    // -----------------------------------------------------------------------

    private static void assertRefused(List<AddedCall> calls, String named) {
        assertThatThrownBy(() -> SurfaceDeclaration.requireServableAdded(CORE, calls))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining(named);
    }

    private static Argument field() {
        return Argument.field("probe_value", Argument.STRING, () -> "a value");
    }

    private static AddedCall call(String name) {
        return new AddedCall(name, "example.probe.set", EffectClass.ITEM_TRANSITION,
            () -> "Sets a value.", List.of(field()), () -> "set it",
            Set.of(Instance.State.RUNNING), Set.of());
    }

    private static AddedCall withPermission(String permission) {
        return new AddedCall("probe_set", permission, EffectClass.ITEM_TRANSITION,
            () -> "Sets a value.", List.of(field()), () -> "set it",
            Set.of(Instance.State.RUNNING), Set.of());
    }

    private static AddedCall withText(String text) {
        return new AddedCall("probe_set", "example.probe.set", EffectClass.ITEM_TRANSITION,
            () -> text, List.of(field()), () -> "set it", Set.of(Instance.State.RUNNING),
            Set.of());
    }

    private static AddedCall inStates(Set<Instance.State> states) {
        return new AddedCall("probe_set", "example.probe.set", EffectClass.ITEM_TRANSITION,
            () -> "Sets a value.", List.of(field()), () -> "set it", states, Set.of());
    }

    private static AddedCall withFields(Argument... fields) {
        return new AddedCall("probe_set", "example.probe.set", EffectClass.ITEM_TRANSITION,
            () -> "Sets a value.", List.of(fields), () -> "set it",
            Set.of(Instance.State.RUNNING), Set.of());
    }
}
