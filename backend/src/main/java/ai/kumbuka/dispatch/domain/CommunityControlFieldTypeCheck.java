/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.repository.DefinitionRepository;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The type check of the community build: the check of the community part of
 * the catalogue (DEC-0060/C1, C5, C11; REA-0026 D26).
 *
 * <p>Each field of the contract is checked in the order of the contract: a
 * required field without a value is missing; a value is checked against the
 * type of its field as {@link ContractCheck} types it, a choice against the
 * enumeration of its field. A field marked many takes a JSON array of values
 * of its type, in the order given, and refuses a single value, as a field not
 * marked many refuses an array (DEC-0060/C2, C4; REA-0026 D21). A list holds
 * at most {@link #LIST_BOUND} elements: a longer one is refused as one not of
 * its field's type before any of its elements is typed, at a start and at a
 * delivery alike (REA-0026 D34); a build that replaces this check replaces
 * the bound with it. A required field marked many takes at least one
 * element; a list of the type choice or ref takes no value twice. A value of a type the community build does not
 * carry is refused as one not of its field's type. Each field answers at
 * most one refusal, the first its value meets. The tree of an admitted value
 * is a value, or a list of values for a field marked many: this check admits
 * no field with members.
 *
 * <p>At {@code define} it admits the community part of the catalogue and
 * nothing beyond it (REA-0027 D7, D22): in the order of the entries, a field
 * of a type outside {@link ControlField#COMMUNITY_TYPES} and a field with a
 * parent -- a member exists only in a type this build does not carry -- are
 * refused as not of a type it carries, and an entry of the schema or of the
 * activities that carries a member a build adds to the declaration of {@code
 * define} as one carrying a member it does not take. Each entry answers at
 * most one refusal, the first it meets; the fields come before the
 * activities.
 */
@ApplicationScoped
public class CommunityControlFieldTypeCheck implements ControlFieldTypeCheck {

    /**
     * The most elements the list of a field marked many holds in the
     * community build (REA-0026 D34): a list of this many is admitted, a
     * longer one refused before any of its elements is typed.
     */
    static final int LIST_BOUND = 1_000;

    @Override
    public List<FieldRefusal> refusals(DefinitionRepository.Declared version,
                                       List<ContractField> contract, Map<String, Object> values) {
        Map<Long, ControlField> fields = ContractCheck.fieldsOf(version);
        List<FieldRefusal> refusals = new ArrayList<>();
        for (ContractField row : contract) {
            ControlField field = ContractCheck.fieldOf(fields, row);
            Object value = values.get(field.name());
            Optional<FieldRefusal.Code> refused;
            if (value == null) {
                refused = row.required() ? Optional.of(FieldRefusal.Code.CONTRACT_FIELD_MISSING)
                    : Optional.empty();
            } else if (field.many()) {
                refused = list(version, field, value, row.required());
            } else {
                refused = single(version, field, value);
            }
            refused.ifPresent(code -> refusals.add(new FieldRefusal(code, field.name())));
        }
        return List.copyOf(refusals);
    }

    /**
     * The value admitted for a field, typed: a value for a field not marked
     * many, a list of values in the order given for one marked many. A value
     * this check did not admit is a defect of its caller.
     */
    @Override
    public CheckedNode checked(DefinitionRepository.Declared version, ControlField field,
                               Object value) {
        if (!field.many()) {
            return new CheckedNode.Value(typedOne(version, field, value));
        }
        if (!(value instanceof List<?> elements)) {
            throw new IllegalStateException("a value admitted for a field marked many is a list");
        }
        return new CheckedNode.Items(elements.stream()
            .<CheckedNode>map(element -> new CheckedNode.Value(typedOne(version, field, element)))
            .toList());
    }

    @Override
    public List<DefinitionRefusal> definitionRefusals(DefinitionService.Define version) {
        List<DefinitionRefusal> refusals = new ArrayList<>();
        for (int i = 0; i < version.schema().size(); i++) {
            DefinitionView.SchemaField field = version.schema().get(i);
            if (!ControlField.COMMUNITY_TYPES.contains(field.type()) || field.parent() != null) {
                refusals.add(new DefinitionRefusal(FieldRefusal.Code.CONTRACT_FIELD_MISTYPED,
                    DefinitionRefusal.Part.SCHEMA, i));
            } else if (!version.added().fields().get(i).isEmpty()) {
                refusals.add(new DefinitionRefusal(FieldRefusal.Code.CONTRACT_FIELD_UNDECLARED,
                    DefinitionRefusal.Part.SCHEMA, i));
            }
        }
        for (int i = 0; i < version.activities().size(); i++) {
            if (!version.added().activities().get(i).isEmpty()) {
                refusals.add(new DefinitionRefusal(FieldRefusal.Code.CONTRACT_FIELD_UNDECLARED,
                    DefinitionRefusal.Part.ACTIVITIES, i));
            }
        }
        return List.copyOf(refusals);
    }

    /**
     * The refusal of the list of a field marked many, if any: not a JSON
     * array, longer than {@link #LIST_BOUND}, empty where the field is
     * required, an element that is no value of the field's type, or a choice
     * or ref given twice. The length is checked before any element is read.
     */
    private static Optional<FieldRefusal.Code> list(DefinitionRepository.Declared version,
                                                    ControlField field, Object value,
                                                    boolean required) {
        if (!(value instanceof List<?> given)) {
            return Optional.of(FieldRefusal.Code.CONTRACT_FIELD_MISTYPED);
        }
        if (given.size() > LIST_BOUND) {
            return Optional.of(FieldRefusal.Code.CONTRACT_FIELD_MISTYPED);
        }
        if (given.isEmpty() && required) {
            return Optional.of(FieldRefusal.Code.CONTRACT_FIELD_MISSING);
        }
        List<TypedValue> elements = new ArrayList<>();
        for (Object element : given) {
            if (element == null) {
                return Optional.of(FieldRefusal.Code.CONTRACT_FIELD_MISTYPED);
            }
            Optional<TypedValue> typed = ContractCheck.typed(version, field, element);
            if (typed.isEmpty()) {
                return Optional.of(untyped(field, element));
            }
            elements.add(typed.get());
        }
        if (("choice".equals(field.type()) || "ref".equals(field.type()))
                && new HashSet<>(elements).size() != elements.size()) {
            return Optional.of(FieldRefusal.Code.CONTRACT_FIELD_MISTYPED);
        }
        return Optional.empty();
    }

    /** A value this check admitted, in the type of its field as the store holds it. */
    private static TypedValue typedOne(DefinitionRepository.Declared version, ControlField field,
                                       Object value) {
        return ContractCheck.typed(version, field, value).orElseThrow(() ->
            new IllegalStateException("a value the type check admits is one the store holds in "
                + "its field's type"));
    }

    /** The refusal of the one value of a field not marked many, if any. */
    private static Optional<FieldRefusal.Code> single(DefinitionRepository.Declared version,
                                                      ControlField field, Object value) {
        return ContractCheck.typed(version, field, value).isPresent() ? Optional.empty()
            : Optional.of(untyped(field, value));
    }

    /**
     * Why a value could not be typed: a text given for a choice is outside
     * its enumeration, every other value is not of its field's type.
     */
    private static FieldRefusal.Code untyped(ControlField field, Object value) {
        return "choice".equals(field.type()) && value instanceof String
            ? FieldRefusal.Code.CONTRACT_VALUE_UNENUMERATED
            : FieldRefusal.Code.CONTRACT_FIELD_MISTYPED;
    }
}
