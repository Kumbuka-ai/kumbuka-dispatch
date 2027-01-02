/*
 * Copyright (c) 2026-2027 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.repository.DefinitionRepository;
import ai.kumbuka.dispatch.repository.InstanceRepository;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

/**
 * The rows of the control field values of an instance: the values of a
 * start checked by the type check the build carries and written under the
 * start act, handed with that act to the additional store the build carries
 * (REA-0026 D26), the values of an {@code added_call} written and handed on
 * in the same way (REA-0029 D12 (3)), and the values and lists of an act put
 * in force for the instance (D18; REA-0026 D3, D4, D22).
 *
 * <p>A plain object of the domain, made by {@link InstanceService} and by
 * {@link AddedCallValues} from what each holds, so that it runs in that
 * bean's transaction and under its tenant binding. It decides nothing about the state of the instance, and
 * logs nothing (DEC-0051, C4).
 */
final class InstanceValueRows {

    private final InstanceRepository instances;
    private final ControlFieldTypeCheck typeCheck;
    private final ControlFieldAdditionalStorage storage;

    InstanceValueRows(InstanceRepository instances, ControlFieldTypeCheck typeCheck,
                      ControlFieldAdditionalStorage storage) {
        this.instances = instances;
        this.typeCheck = typeCheck;
        this.storage = storage;
    }

    /**
     * The field values of a start, checked against the start contract of the
     * version, as {@link ContractCheck#startValues} checks them.
     *
     * @throws DispatchException a refusal of the start contract
     */
    List<CheckedField> checked(DefinitionRepository.Declared declared, Map<String, Object> given) {
        return ContractCheck.startValues(typeCheck, declared, given);
    }

    /**
     * Writes the checked values of a start under its act and puts each in
     * force for the instance: a single value with its row of the projection,
     * a list -- of a field marked many or with members -- with the members of
     * its field where it is projected; then hands the act with its values to
     * the additional store, in the same transaction.
     *
     * @param declared the version of the instance, with everything it declares
     */
    void write(UUID scopeId, Instance instance, Act act, DefinitionRepository.Declared declared,
               List<CheckedField> values) {
        FieldTree tree = new FieldTree(declared);
        for (CheckedField checked : values) {
            if (tree.heldAsList(checked.field())) {
                FieldList list = writeList(scopeId, act, tree, checked);
                putListInForce(scopeId, instance, checked.field(), list);
            } else {
                FieldValue written = instances.insert(new FieldValue(scopeId, act.id(),
                    checked.field(), checked.value()));
                inForce(scopeId, instance, written, null);
            }
        }
        storage.store(act, values);
    }

    /**
     * Writes the checked values of an {@code added_call} under its act and
     * puts each in force for the instance as {@link #write} does for a start,
     * and hands the act with its values to the additional store, in the same
     * transaction (REA-0029 D12 (3), D15 (4)). A single value of a field that
     * already has one in force has the row of the projection carried forward
     * to it, without an accepting act; a list replaces the members of its
     * field as a set, as the start's does.
     *
     * @param declared the version of the instance, with everything it declares
     * @param values   the values of the act, each a whole value; for a list the
     *                 whole new list
     */
    void writeAddedCall(UUID scopeId, Instance instance, Act act,
                        DefinitionRepository.Declared declared, List<CheckedField> values) {
        FieldTree tree = new FieldTree(declared);
        for (CheckedField checked : values) {
            if (tree.heldAsList(checked.field())) {
                FieldList list = writeList(scopeId, act, tree, checked);
                putListInForce(scopeId, instance, checked.field(), list);
            } else {
                FieldValue written = instances.insert(new FieldValue(scopeId, act.id(),
                    checked.field(), checked.value()));
                Optional<InstanceFieldValue> inForce = instances.fieldInForce(scopeId,
                    instance.id, written.controlFieldId());
                if (inForce.isPresent()) {
                    inForce.get().writtenFrom(written, ordinalOf(scopeId, written));
                } else {
                    inForce(scopeId, instance, written, null);
                }
            }
        }
        instances.flush();
        storage.store(act, values);
    }

    /**
     * The list in force of a field held as a list, read back as the tree of
     * its field in the form the wire carries it (REA-0027 D22), for a call
     * that hands it to the type check again; an empty list where the field
     * has none in force. Read under the lock of the instance, which the
     * caller holds.
     *
     * @param rendered a value as the wire carries it
     */
    Object listInForce(UUID scopeId, Instance instance, ControlField field,
                       DefinitionRepository.Declared declared,
                       Function<TypedValue, Object> rendered) {
        Optional<FieldList> list = instances.listsInForce(scopeId, instance.id).stream()
            .map(InstanceRepository.ListRow::list)
            .filter(candidate -> candidate.controlFieldId().equals(field.id()))
            .findFirst();
        if (list.isEmpty()) {
            return List.of();
        }
        return new FieldTree(declared).read(field,
            instances.elementsOf(scopeId, List.of(list.get().id())), rendered);
    }

    /**
     * Puts a value written for a field of an instance in force, in the
     * transaction of the act that does so (D18): the value a {@code start}
     * wrote, and every value of a delivery an {@code accept} accepts. A field
     * without a value in force takes a row of the projection; a field with
     * one, which only an acceptance meets, has the row carried forward to the
     * value written, the accepting act and the copy of its typed value, so the
     * value accepted last is the one in force. No row is deleted. The row
     * carries in the same transaction what the listing walks (V7, D18): the
     * selector and the number of its instance, the name of its field, and the
     * place in its enumeration of the value a choice names.
     *
     * @param accepting the act that accepted the delivery that wrote the
     *                  value; absent for a value the start wrote
     */
    void project(UUID scopeId, long instanceId, FieldValue written, @Nullable Act accepting) {
        Integer ordinal = ordinalOf(scopeId, written);
        if (accepting != null) {
            Optional<InstanceFieldValue> inForce = instances.fieldInForce(scopeId, instanceId,
                written.controlFieldId());
            if (inForce.isPresent()) {
                inForce.get().acceptedFrom(written, accepting.id(), ordinal);
                return;
            }
        }
        inForce(scopeId, instances.instance(scopeId, instanceId)
                .orElseThrow(() -> new IllegalStateException("a value is put in force for its "
                    + "instance")),
            written, accepting);
    }

    /**
     * Writes the list of a field marked many or with members under the act
     * that writes it: one row for the list, also when it is empty, and the
     * elements of its tree, as {@link FieldTree#write} places them against
     * the declaration (REA-0026 D3, D22; REA-0027 D2, D24, D25). The
     * elements are written without a flush each and flushed once after the
     * last, so the list costs time linear in its length.
     *
     * @throws IllegalStateException where the tree does not fit the declaration
     */
    FieldList writeList(UUID scopeId, Act act, FieldTree tree, CheckedField checked) {
        FieldList list = instances.insert(new FieldList(scopeId, act.id(), checked.field()));
        tree.write(scopeId, list, checked.field(), checked.tree(), instances::insertListRow);
        instances.flush();
        return list;
    }

    /**
     * Puts every list an accepted delivery wrote in force for its instance,
     * in the transaction of the accepting act, as {@link #project} puts its
     * single values in force (REA-0026 D4, D22).
     *
     * @param declaredOf the version an instance is bound to, with everything it declares
     */
    void projectLists(UUID scopeId, long instanceId, Act accepted,
                      Function<Instance, DefinitionRepository.Declared> declaredOf) {
        List<FieldList> lists = instances.listsWrittenBy(scopeId, accepted.id());
        if (lists.isEmpty()) {
            return;
        }
        Instance instance = instances.instance(scopeId, instanceId)
            .orElseThrow(() -> new IllegalStateException("a list is put in force for its "
                + "instance"));
        DefinitionRepository.Declared declared = declaredOf.apply(instance);
        FieldTree tree = new FieldTree(declared);
        for (FieldList list : lists) {
            ControlField field = declared.fields().stream()
                .filter(candidate -> candidate.id().equals(list.controlFieldId()))
                .findFirst()
                .filter(tree::heldAsList)
                .orElseThrow(() -> new IllegalStateException("a list belongs to a field marked "
                    + "many or with members of the version of its instance"));
            putListInForce(scopeId, instance, field, list);
        }
    }

    /**
     * Replaces the members of a field of an instance by the elements of the
     * list put in force, as a set, for a start, an acceptance and an {@code
     * added_call} alike: the old members are removed and one is
     * written per element, with the copies of its instance and field. An
     * empty list leaves no member (REA-0026 D4). Only an element without a
     * parent of a field of a projected type becomes a member (REA-0027 D5,
     * D25): a field outside {@link ControlField#PROJECTED_TYPES} keeps none,
     * and no element of a record is read for it. The members are written
     * without a flush each and flushed once after the last.
     */
    private void putListInForce(UUID scopeId, Instance instance, ControlField field,
                                FieldList list) {
        instances.removeMembers(scopeId, instance.id, field.id());
        if (!ControlField.PROJECTED_TYPES.contains(field.type())) {
            return;
        }
        for (FieldListElement element : instances.elementsOf(scopeId, List.of(list.id()))) {
            if (element.parentElementId().isEmpty()) {
                instances.insertListRow(new InstanceFieldMember(scopeId, instance, field,
                    element));
            }
        }
        instances.flush();
    }

    /** A row of the projection for a field without one, with its copies (V7). */
    private void inForce(UUID scopeId, Instance instance, FieldValue written,
                         @Nullable Act accepting) {
        instances.insert(new InstanceFieldValue(scopeId, instance, written,
            new InstanceFieldValue.Copy(instances.fieldName(scopeId, written.controlFieldId()),
                ordinalOf(scopeId, written)),
            accepting == null ? null : accepting.id()));
    }

    /** The place in its enumeration of the value a choice names; absent for every other type. */
    private @Nullable Integer ordinalOf(UUID scopeId, FieldValue written) {
        Long choice = written.value().choiceId();
        return choice == null ? null : instances.choiceOrdinal(scopeId, choice);
    }
}
