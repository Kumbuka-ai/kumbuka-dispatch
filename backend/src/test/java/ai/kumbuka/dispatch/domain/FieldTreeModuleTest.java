/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.repository.DefinitionRepository;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

/**
 * The core places a checked tree against the structure of the declaration
 * and reads it back (REA-0027 D2, D3, D22, D24, D25), without a store: the
 * elements are kept in the order written, each given the next surrogate as
 * the store would draw it. What the store makes of them under its keys and
 * checks is held against the real database by {@code RecordTreeIT}.
 *
 * <p>RED STATE, observed 2026-12-14, one change at a time: with the kind
 * taken from the shape of the tree instead of the declaration, and with the
 * check of an undeclared member taken out, the test of a tree that does not
 * fit failed, the tree being written.
 */
class FieldTreeModuleTest {

    private static final UUID SCOPE = UUID.fromString("00000000-0000-0000-0000-00000000f1e1");
    private static final String UNFIT = "zz-unfit-4417";

    /** A type outside the community part, for a field with members; named here only. */
    private static final String GROUP = "zz_group";

    private final ControlField summary = field(1, "summary", "text", null, false);
    private final ControlField site = field(2, "site", GROUP, null, false);
    private final ControlField label = field(3, "label", "text", 2L, false);
    private final ControlField location = field(4, "location", GROUP, 2L, false);
    private final ControlField lat = field(5, "lat", "number", 4L, false);
    private final ControlField visits = field(6, "visits", GROUP, 2L, true);
    private final ControlField day = field(7, "day", "text", 6L, false);
    private final ControlField tags = field(8, "tags", "text", 2L, true);
    private final ControlField contacts = field(9, "contacts", GROUP, null, true);
    private final ControlField name = field(10, "name", "text", 9L, false);
    private final ControlField many = field(11, "many", "text", null, true);

    private final FieldTree tree = new FieldTree(new DefinitionRepository.Declared(null,
        List.of(), List.of(), List.of(), List.of(), List.of(contacts, name, summary, site, label,
            location, lat, visits, day, tags, many), List.of()));

    @Test
    void the_structure_of_the_declaration_decides_what_is_held_as_a_list() {
        assertThat(tree.heldAsList(site)).as("a field with members, not marked many").isTrue();
        assertThat(tree.heldAsList(contacts)).isTrue();
        assertThat(tree.heldAsList(many)).as("a field marked many").isTrue();
        assertThat(tree.heldAsList(summary)).as("a field of one value").isFalse();
        assertThat(tree.hasMembers(location)).isTrue();
        assertThat(tree.hasMembers(lat)).isFalse();
    }

    @Test
    void a_tree_is_written_in_the_order_of_the_declaration_and_read_back_as_sent() {
        Map<String, CheckedNode> sent = new LinkedHashMap<>();
        sent.put(tags.name(), items(text("b"), text("a")));
        sent.put(visits.name(), items(members(day, text("monday"))));
        sent.put(location.name(), members(lat, new CheckedNode.Value(
            TypedValue.ofNumber(new BigDecimal("52")))));
        sent.put(label.name(), text("HQ"));
        Written written = write(site, new CheckedNode.Members(sent));

        assertThat(written.lines()).as("kind, member, parent's position, ordinal, value type")
            .containsExactly(
                "RECORD - - 0 " + GROUP,
                "VALUE label 0 0 text",
                "RECORD location 0 1 " + GROUP,
                "VALUE lat 2 0 number",
                "LIST visits 0 2 " + GROUP,
                "RECORD visits 4 0 " + GROUP,
                "VALUE day 5 0 text",
                "LIST tags 0 3 text",
                "VALUE tags 7 0 text",
                "VALUE tags 7 1 text");

        Object read = tree.read(site, reversed(written.elements()), FieldTreeModuleTest::rendered);
        assertThat(read).as("the members by name, a member marked many as an array")
            .isEqualTo(Map.of("label", "HQ", "location", Map.of("lat", "52"),
                "visits", List.of(Map.of("day", "monday")), "tags", List.of("b", "a")));
    }

    @Test
    void a_field_with_members_marked_many_is_an_array_of_records_and_a_member_not_sent_is_absent() {
        Written written = write(contacts, items(members(name, text("Ada")),
            new CheckedNode.Members(Map.of())));
        assertThat(written.lines()).containsExactly("RECORD - - 0 " + GROUP,
            "VALUE name 0 0 text", "RECORD - - 1 " + GROUP);
        assertThat(tree.read(contacts, written.elements(), FieldTreeModuleTest::rendered))
            .isEqualTo(List.of(Map.of("name", "Ada"), Map.of()));
        assertThat(tree.read(contacts, List.of(), FieldTreeModuleTest::rendered))
            .as("an empty list").isEqualTo(List.of());
    }

    @Test
    void a_field_marked_many_without_members_keeps_its_flat_elements() {
        Written written = write(many, items(text("x"), text("y")));
        assertThat(written.lines()).containsExactly("VALUE - - 0 text", "VALUE - - 1 text");
        assertThat(tree.read(many, written.elements(), FieldTreeModuleTest::rendered))
            .isEqualTo(List.of("x", "y"));
    }

    @Test
    void a_tree_that_does_not_fit_its_declaration_is_an_internal_error_without_a_value() {
        Map<String, CheckedNode> undeclared = new LinkedHashMap<>();
        undeclared.put(label.name(), text(UNFIT));
        undeclared.put("zz_undeclared", text(UNFIT));
        List<Runnable> unfit = List.of(
            () -> write(site, new CheckedNode.Members(undeclared)),
            () -> write(site, text(UNFIT)),
            () -> write(site, items(members(label, text(UNFIT)))),
            () -> write(site, members(label, members(day, text(UNFIT)))),
            () -> write(site, members(tags, text(UNFIT))),
            () -> write(site, members(location, text(UNFIT))),
            () -> write(contacts, members(name, text(UNFIT))),
            () -> write(many, text(UNFIT)),
            () -> write(many, items(members(name, text(UNFIT)))));
        for (Runnable call : unfit) {
            assertThatThrownBy(call::run).isInstanceOf(IllegalStateException.class)
                .message().contains("does not fit").doesNotContain(UNFIT)
                .doesNotContain("zz_undeclared");
        }
    }

    // -----------------------------------------------------------------------

    /** The elements written, in the order written, and one line of each. */
    private record Written(List<FieldListElement> elements, List<String> lines) {
    }

    private Written write(ControlField field, CheckedNode node) {
        Long fieldId = field.id();
        FieldList list = Mockito.mock(FieldList.class);
        when(list.id()).thenReturn(100L);
        when(list.controlFieldId()).thenReturn(fieldId);
        List<FieldListElement> written = new ArrayList<>();
        tree.write(SCOPE, list, field, node, element -> {
            drawn(element, 1000L + written.size());
            written.add(element);
            return element;
        });
        List<String> lines = new ArrayList<>();
        for (FieldListElement element : written) {
            lines.add(String.join(" ", element.kind().name(),
                element.memberFieldId().map(this::nameOf).orElse("-"),
                element.parentElementId().map(parent -> String.valueOf(parent - 1000L))
                    .orElse("-"),
                String.valueOf(element.ordinal()), valueType(element)));
            element.parentElementId().ifPresent(parent ->
                assertThat(parent).as("a parent precedes its child").isLessThan(element.id()));
        }
        return new Written(written, lines);
    }

    private String nameOf(long id) {
        return List.of(summary, site, label, location, lat, visits, day, tags, contacts, name,
                many).stream()
            .filter(field -> field.id() == id).findFirst().orElseThrow().name();
    }

    private static List<FieldListElement> reversed(List<FieldListElement> elements) {
        List<FieldListElement> reversed = new ArrayList<>(elements);
        java.util.Collections.reverse(reversed);
        return reversed;
    }

    private static Object rendered(TypedValue value) {
        return value.textValue() != null ? value.textValue()
            : String.valueOf(value.numberValue());
    }

    private static CheckedNode text(String text) {
        return new CheckedNode.Value(TypedValue.ofText(text));
    }

    private static CheckedNode items(CheckedNode... items) {
        return new CheckedNode.Items(List.of(items));
    }

    private static CheckedNode members(ControlField member, CheckedNode node) {
        return new CheckedNode.Members(Map.of(member.name(), node));
    }

    private static ControlField field(long id, String name, String type, Long parent,
                                      boolean many) {
        ControlField field = Mockito.mock(ControlField.class);
        when(field.id()).thenReturn(id);
        when(field.name()).thenReturn(name);
        when(field.type()).thenReturn(type);
        when(field.many()).thenReturn(many);
        when(field.parentFieldId()).thenReturn(Optional.ofNullable(parent));
        when(field.enumerationId()).thenReturn(Optional.empty());
        return field;
    }

    /** Gives a row the surrogate the store would draw at its insert. */
    private static void drawn(FieldListElement element, long id) {
        try {
            Field surrogate = RuntimeRow.class.getDeclaredField("id");
            surrogate.setAccessible(true);
            surrogate.set(element, id);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static String valueType(FieldListElement element) {
        try {
            Field type = FieldListElement.class.getDeclaredField("valueType");
            type.setAccessible(true);
            return String.valueOf(type.get(element));
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }
}
