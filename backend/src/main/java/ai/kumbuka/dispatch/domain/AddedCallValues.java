/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.repository.DefinitionRepository;
import ai.kumbuka.dispatch.repository.InstanceRepository;
import ai.kumbuka.dispatch.tenancy.TenantBound;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * The port through which a call a replaceable part added to an instance
 * writes values of that instance (REA-0029 D12 (3), D15): a bean of the core,
 * not replaceable.
 *
 * <p>One write is one act {@code added_call} on the instance, about no task,
 * with the declared name of the call and the name of the permission the part
 * declared for it, or no act at all. Under the lock of the instance, which
 * every act on the instance or its tasks takes first, the port refuses a
 * closed instance, checks every entry against every field without a parent
 * of the version the instance is bound to, none of them required, with the
 * type check the build carries (DEC-0056/C8), and only then writes the act,
 * the values under it, puts them in force as the start does, and hands the
 * act with its checked values to the additional store the build carries, in
 * the same transaction. A refusal of one entry refuses the write before
 * anything is written.
 *
 * <p>An entry writes its field {@link Mode#WHOLE whole}, as a start writes
 * it, or {@link Mode#APPEND appends} to the list in force of a field marked
 * many: under the act stands the whole new list, the elements in force first
 * in their order and the ones given after them, read under the lock of the
 * instance and checked as one list (D15 (4)).
 *
 * <p>Nothing here checks the caller's permission or the form of the call: the
 * call that uses the port does both before it: the adapters check them
 * before they make a call a part added ({@code adapter.payload.AddedCallForm},
 * {@code adapter.payload.AddedCallGate}), and the part writes through the
 * handover the core gives it ({@code surface.AddedCalls.Made}); the community
 * build adds no call. Which files of the main tree name the port is held by
 * {@code AddedCallPortReachTest}. Refusals carry the codes of the
 * start and name the path of a field, never a value (DEC-0056/C21). Logs
 * nothing (DEC-0051, C4).
 */
@ApplicationScoped
@TenantBound
public class AddedCallValues {

    /** How an entry writes its field. */
    public enum Mode {

        /**
         * The value replaces what is in force, as a start writes it: a
         * single value, a record or a whole list.
         */
        WHOLE,

        /**
         * The values given, a list, are appended to the list in force of a
         * field marked many; one without a list in force takes them as its
         * list.
         */
        APPEND
    }

    /**
     * One field a call writes.
     *
     * @param field the name of a field without a parent of the instance's version
     * @param value the value as the wire carries it, as a start hands it in: for
     *              {@link Mode#APPEND} the list of the values to append
     * @param mode  how the value is written
     */
    public record Entry(String field, Object value, Mode mode) {

        public Entry {
            Objects.requireNonNull(field, "field");
            Objects.requireNonNull(value, "value");
            Objects.requireNonNull(mode, "mode");
        }
    }

    /**
     * What a write answers: its act, and the values it put in force, each a
     * whole value in the order of the declaration; of an appended list the
     * whole new list.
     */
    public record Written(Act act, List<CheckedField> values) {

        public Written {
            values = List.copyOf(values);
        }
    }

    private final InstanceRepository instances;
    private final InstanceService instanceService;
    private final ActService acts;
    private final ControlFieldTypeCheck typeCheck;
    private final InstanceValueRows rows;

    @Inject
    AddedCallValues(InstanceRepository instances, InstanceService instanceService,
                    ActService acts, ControlFieldTypeCheck typeCheck,
                    ControlFieldAdditionalStorage storage) {
        this.instances = instances;
        this.instanceService = instanceService;
        this.acts = acts;
        this.typeCheck = typeCheck;
        this.rows = new InstanceValueRows(instances, typeCheck, storage);
    }

    /**
     * Writes the values of a call a part added to an instance in one act
     * {@code added_call}, and answers the act and the values it put in force.
     *
     * @param actor      the caller, for the instance a refusal names
     * @param address    the instance, by its selector and number
     * @param scopeId    the scope as the directory resolved it
     * @param callName   the declared name of the call, not {@linkplain
     *                   String#isBlank() blank}; the store demands of it a
     *                   character outside its class {@code [:space:]} as well
     * @param entries    the fields the call writes, each named by one entry at most
     * @param provenance who made the call, how, and the name of the permission the
     *                   part declared for it
     * @throws DispatchException {@code NOT_FOUND} where the scope holds no such
     *         instance; {@code INSTANCE_CLOSED} naming it where it is closed;
     *         {@code CONTRACT_FIELD_UNDECLARED} at the path of the first entry
     *         whose field the version does not declare without a parent; {@code
     *         CONTRACT_FIELD_MISTYPED} at the path of an entry that appends to a
     *         field not marked many or appends no list; and the first refusal of
     *         the type check, at the path of its field
     * @throws NullPointerException where the call name is missing, a defect of the
     *         call that uses the port, naming the parameter and never a value
     * @throws IllegalArgumentException where the call name is {@linkplain
     *         String#isBlank() blank}, refused before the instance is locked, or where
     *         two entries name one field; each a defect of the call that uses the
     *         port, naming no value
     */
    @Transactional
    public Written write(Actor actor, InstanceAddress address, UUID scopeId, String callName,
                         List<Entry> entries, Provenance.Named provenance) {
        Objects.requireNonNull(callName, "callName");
        if (callName.isBlank()) {
            throw new IllegalArgumentException("callName");
        }
        Instance instance = instances.lockInstance(scopeId, address.selector(), address.number())
            .orElseThrow(() -> new DispatchException(DispatchException.Reason.NOT_FOUND));
        if (!instance.running()) {
            throw new DispatchException(DispatchException.Reason.INSTANCE_CLOSED,
                instanceService.standing(actor, address, instance));
        }
        DefinitionRepository.Declared declared = instanceService.declared(scopeId, instance);

        Map<String, Entry> byField = new LinkedHashMap<>();
        for (Entry entry : entries) {
            if (byField.put(entry.field(), entry) != null) {
                throw new IllegalArgumentException("a field is named by one entry at most");
            }
        }
        ContractCheck.refuseUndeclared(declared, byField.keySet());
        Map<String, ControlField> fields = ContractCheck.topFields(declared);
        Map<String, Object> given = new LinkedHashMap<>();
        for (Entry entry : byField.values()) {
            given.put(entry.field(), entry.mode() == Mode.WHOLE ? entry.value()
                : appended(scopeId, instance, declared, Objects.requireNonNull(
                    fields.get(entry.field()), "an entry names a declared field"), entry));
        }
        List<CheckedField> checked = ContractCheck.instanceValues(typeCheck, scopeId, declared,
            given);

        Act act = acts.writeAddedCall(scopeId, instance, callName, provenance);
        rows.writeAddedCall(scopeId, instance, act, declared, checked);
        return new Written(act, checked);
    }

    /**
     * The whole new list of an entry that appends: the list in force of its
     * field, read under the lock of the instance, in its order, and the
     * values given after it.
     *
     * @throws DispatchException {@code CONTRACT_FIELD_MISTYPED} at the path of
     *         the entry where its field is not marked many or the value is no list
     */
    private List<Object> appended(UUID scopeId, Instance instance,
                                  DefinitionRepository.Declared declared, ControlField field,
                                  Entry entry) {
        if (!field.many() || !(entry.value() instanceof List<?> added)) {
            throw new DispatchException(DispatchException.Reason.CONTRACT_FIELD_MISTYPED,
                List.of(ContractCheck.VALUES + field.name()));
        }
        Object inForce = rows.listInForce(scopeId, instance, field, declared,
            value -> ReadService.rendered(value, declared));
        List<Object> whole = new ArrayList<>((List<?>) inForce);
        whole.addAll(added);
        return whole;
    }
}
