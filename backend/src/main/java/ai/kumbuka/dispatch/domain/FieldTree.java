/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.repository.DefinitionRepository;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.UnaryOperator;

/**
 * The structure of the fields of one version, and the trees of their values
 * written as elements and read back (REA-0027 D2, D5, D22, D24, D25).
 *
 * <p>The structure is read from the declaration alone, never from the name
 * of a type: a field or member is one with members where another field of the
 * version names it as its parent. Such a field takes one element of the kind
 * record per record, under the list of its act and field, also where it is not
 * marked many; a member marked many takes one element of the kind list with
 * its values or records as children; every other member, and every value of a
 * list, takes one element of the kind value. The members of a record are
 * written in the order of their declaration, a member not sent has no element,
 * and every element is written after its parent, so a parent's surrogate is
 * lower than its child's.
 *
 * <p>A tree that does not fit the declaration -- a member name not declared
 * under its record, a value where members or a list are declared, or the
 * reverse -- stops the act with an {@link IllegalStateException} that names
 * no value and no name sent: the type check that admitted it is wrong, and
 * the transaction of the act is rolled back (D24). Nothing is repaired and
 * nothing is left out.
 *
 * <p>A plain object of the domain; it writes through the inserter it is given
 * and reads nothing itself.
 */
final class FieldTree {

    /** The parent of an element at the top of its list, for grouping; no surrogate takes it. */
    private static final long TOP = 0L;

    private final Map<Long, ControlField> byId = new HashMap<>();
    private final Map<Long, List<ControlField>> membersOf = new HashMap<>();

    /** The structure of the fields the version declares. */
    FieldTree(DefinitionRepository.Declared declared) {
        List<ControlField> fields = new ArrayList<>(declared.fields());
        fields.sort(Comparator.comparing(ControlField::id));
        for (ControlField field : fields) {
            byId.put(field.id(), field);
            field.parentFieldId().ifPresent(parent ->
                membersOf.computeIfAbsent(parent, key -> new ArrayList<>()).add(field));
        }
    }

    /** Whether members are declared under the field or member. */
    boolean hasMembers(ControlField field) {
        return membersOf.containsKey(field.id());
    }

    /** Whether the value of the field is held as a list: marked many, or with members. */
    boolean heldAsList(ControlField field) {
        return field.many() || hasMembers(field);
    }

    /**
     * Writes the tree of a field under its list, each element through the
     * inserter, which answers it written.
     *
     * @throws IllegalStateException where the tree does not fit the declaration
     */
    void write(UUID scopeId, FieldList list, ControlField field, CheckedNode tree,
               UnaryOperator<FieldListElement> insert) {
        Writer writer = new Writer(scopeId, list, insert);
        if (field.many()) {
            List<CheckedNode> items = items(tree);
            for (int ordinal = 0; ordinal < items.size(); ordinal++) {
                writer.element(field, null, ordinal, items.get(ordinal));
            }
        } else {
            writer.element(field, null, 0, tree);
        }
    }

    /**
     * The value of a field read back from the elements of its list: a JSON
     * array of its top elements for a field marked many, the one record for a
     * field with members not marked many; a record as a JSON object of its
     * members sent by their names, a member marked many as a JSON array.
     *
     * @param elements the elements of the list, in any order
     * @param rendered a value as the wire carries it
     */
    Object read(ControlField field, List<FieldListElement> elements,
                Function<TypedValue, Object> rendered) {
        Map<Long, List<FieldListElement>> children = new HashMap<>();
        for (FieldListElement element : elements) {
            children.computeIfAbsent(element.parentElementId().orElse(TOP),
                key -> new ArrayList<>()).add(element);
        }
        children.values().forEach(siblings ->
            siblings.sort(Comparator.comparingInt(FieldListElement::ordinal)));
        Reader reader = new Reader(children, rendered);
        List<FieldListElement> top = children.getOrDefault(TOP, List.of());
        if (field.many()) {
            return top.stream().map(reader::node).toList();
        }
        if (top.size() != 1) {
            throw new IllegalStateException("the list of a field with members not marked many "
                + "holds one record");
        }
        return reader.node(top.get(0));
    }

    /** Writes the elements of one tree, each after its parent. */
    private final class Writer {

        private final UUID scopeId;
        private final FieldList list;
        private final UnaryOperator<FieldListElement> insert;

        Writer(UUID scopeId, FieldList list, UnaryOperator<FieldListElement> insert) {
            this.scopeId = scopeId;
            this.list = list;
            this.insert = insert;
        }

        /**
         * One element of the declaration given: a record with its members
         * where members are declared under it, a value otherwise.
         */
        void element(ControlField declaration, @Nullable FieldListElement parent, int ordinal,
                     CheckedNode node) {
            if (!hasMembers(declaration)) {
                if (!(node instanceof CheckedNode.Value value)) {
                    throw new IllegalStateException("the type check admitted a tree that does not "
                        + "fit the declaration: a value is declared where the tree holds members "
                        + "or a list");
                }
                insert.apply(new FieldListElement(scopeId, list, declaration, parent, ordinal,
                    ElementKind.VALUE, value.value()));
                return;
            }
            if (!(node instanceof CheckedNode.Members sent)) {
                throw new IllegalStateException("the type check admitted a tree that does not fit "
                    + "the declaration: members are declared where the tree holds a value or a "
                    + "list");
            }
            List<ControlField> declared = membersOf.getOrDefault(declaration.id(), List.of());
            if (!declared.stream().map(ControlField::name).toList()
                    .containsAll(sent.members().keySet())) {
                throw new IllegalStateException("the type check admitted a tree that does not fit "
                    + "the declaration: the tree holds a member its record does not declare");
            }
            FieldListElement written = insert.apply(new FieldListElement(scopeId, list,
                declaration, parent, ordinal, ElementKind.RECORD, null));
            int place = 0;
            for (ControlField member : declared) {
                CheckedNode memberSent = sent.members().get(member.name());
                if (memberSent != null) {
                    member(member, written, place++, memberSent);
                }
            }
        }

        /** One member of a record: a list of its items where it is marked many. */
        private void member(ControlField member, FieldListElement parent, int ordinal,
                            CheckedNode node) {
            if (!member.many()) {
                element(member, parent, ordinal, node);
                return;
            }
            List<CheckedNode> items = items(node);
            FieldListElement written = insert.apply(new FieldListElement(scopeId, list, member,
                parent, ordinal, ElementKind.LIST, null));
            for (int place = 0; place < items.size(); place++) {
                element(member, written, place, items.get(place));
            }
        }
    }

    /** Reads the elements of one list back as a tree, each element as its kind renders it. */
    private final class Reader {

        private final Map<Long, List<FieldListElement>> children;
        private final Function<TypedValue, Object> rendered;

        Reader(Map<Long, List<FieldListElement>> children,
               Function<TypedValue, Object> rendered) {
            this.children = children;
            this.rendered = rendered;
        }

        Object node(FieldListElement element) {
            List<FieldListElement> under = children.getOrDefault(element.id(), List.of());
            return switch (element.kind()) {
                case VALUE -> rendered.apply(element.value());
                case LIST -> under.stream().map(this::node).toList();
                case RECORD -> {
                    Map<String, Object> members = new LinkedHashMap<>();
                    for (FieldListElement child : under) {
                        ControlField member = byId.get(child.memberFieldId().orElseThrow(() ->
                            new IllegalStateException("a nested element holds a member")));
                        if (member == null) {
                            throw new IllegalStateException("a member belongs to the version "
                                + "of its list");
                        }
                        members.put(member.name(), node(child));
                    }
                    yield members;
                }
            };
        }
    }

    /** The items of a list node; any other node where a list is declared does not fit. */
    private static List<CheckedNode> items(CheckedNode node) {
        if (!(node instanceof CheckedNode.Items items)) {
            throw new IllegalStateException("the type check admitted a tree that does not fit the "
                + "declaration: a list is declared where the tree holds a value or members");
        }
        return items.items();
    }
}
