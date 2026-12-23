/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.adapter.payload;

import ai.kumbuka.dispatch.domain.IdempotencyKey;
import ai.kumbuka.dispatch.domain.Instance;
import ai.kumbuka.dispatch.domain.InstanceAddress;
import ai.kumbuka.dispatch.surface.AddedCall;
import ai.kumbuka.dispatch.surface.Argument;
import ai.kumbuka.dispatch.surface.EffectClass;
import ai.kumbuka.dispatch.surface.Surface;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The form of a call a part added to an instance where it is taken (REA-0029
 * D12 (3)): the address of the instance, the idempotency key, and each
 * argument under {@code fields} in the form its declaration names -- a text,
 * a text of a closed set, a flag, an object of the caller's own keys, a list
 * of texts in a pattern -- handed on by its declared name; an optional one
 * not sent, or sent as JSON {@code null}, is not handed on (C7.4). The call
 * and its arguments are the test's, written here.
 *
 * <p>The refusals of this form speak through the message bundles of the
 * running service and are held by {@code AddedCallSurfaceIT}.
 */
class AddedCallFormTest {

    private static final String ADDRESS = "dispatch://probe/sprint/7";
    private static final String FIELDS = "fields";

    private static final AddedCall CALL = new AddedCall("probe_set", "example.probe.set",
        EffectClass.ITEM_TRANSITION, () -> "Sets values.", List.of(
            Argument.field("note", Argument.STRING, () -> "a text"),
            Argument.oneOf("kind", Argument.Placement.FIELDS, Argument.UNSET,
                List.of(Argument.value("a", () -> "the first"),
                    Argument.value("b", () -> "the second")), () -> "a kind"),
            Argument.field("flag", Argument.BOOLEAN, "false", () -> "a flag"),
            Argument.field("map", Argument.OBJECT, Argument.UNSET, () -> "a map"),
            Argument.fieldList("refs", Argument.REFERENCE_PATTERN, () -> "references")),
        () -> "set them", Set.of(Instance.State.RUNNING), Set.of());

    @Test
    void every_form_is_taken_and_handed_on_by_its_declared_name() {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("note", "a note");
        fields.put("kind", "b");
        fields.put("flag", true);
        fields.put("map", Map.of("k", 1));
        fields.put("refs", List.of("ref-1", "ref-2"));

        AddedCallForm.Checked checked = AddedCallForm.check(CALL, Surface.MCP, Map.of(
            "address", ADDRESS, "idempotency_key", "key-1", FIELDS, fields));

        assertThat(checked.address()).isEqualTo(new InstanceAddress("probe", "sprint", 7));
        assertThat(checked.scope()).isEqualTo("probe");
        assertThat(checked.key()).isEqualTo(new IdempotencyKey.Given("key-1"));
        assertThat(checked.call()).isSameAs(CALL);
        assertThat(checked.arguments()).containsExactly(Map.entry("note", "a note"),
            Map.entry("kind", "b"), Map.entry("flag", true), Map.entry("map", Map.of("k", 1)),
            Map.entry("refs", List.of("ref-1", "ref-2")));
    }

    @Test
    void an_optional_argument_not_sent_or_sent_as_null_is_not_handed_on() {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("note", "a note");
        fields.put("kind", null);
        Map<String, Object> given = new LinkedHashMap<>();
        given.put("address", ADDRESS);
        given.put("idempotency_key", null);
        given.put(FIELDS, fields);

        AddedCallForm.Checked checked = AddedCallForm.check(CALL, Surface.REST, given);

        assertThat(checked.arguments()).containsExactly(Map.entry("note", "a note"));
        assertThat(checked.key()).isEqualTo(IdempotencyKey.NONE);
    }
}
