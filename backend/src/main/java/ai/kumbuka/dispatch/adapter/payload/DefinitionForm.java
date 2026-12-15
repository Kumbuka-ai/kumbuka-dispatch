/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.adapter.payload;

import ai.kumbuka.dispatch.domain.ControlField;
import ai.kumbuka.dispatch.domain.DefinitionService;
import ai.kumbuka.dispatch.domain.DefinitionView;
import ai.kumbuka.dispatch.domain.EnumerationValue;
import ai.kumbuka.dispatch.surface.AddressParser;
import ai.kumbuka.dispatch.surface.Argument;
import ai.kumbuka.dispatch.surface.ArgumentPath;
import ai.kumbuka.dispatch.surface.DefinitionMembers;
import ai.kumbuka.dispatch.surface.Form;
import ai.kumbuka.dispatch.surface.ProcessVerb;
import ai.kumbuka.dispatch.surface.Refusal;
import ai.kumbuka.dispatch.surface.Surface;
import ai.kumbuka.dispatch.surface.SurfaceException;
import ai.kumbuka.dispatch.surface.VerbName;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The form check of {@code define} and {@code activate}: their arguments
 * closed against the declaration and read into what the verb surface takes
 * (C1.2), and the content of a version held to its form (REA-0026 D29;
 * REA-0027 D22).
 *
 * <p>A version is written in the form its read answers (D28), so every member
 * is read as {@code read_definition} answers it, and everything of its form
 * is decidable from the call alone: it is refused here, before the scope is
 * resolved and before the store could refuse it (C1.3). A member the
 * declaration of {@code define} in this build does not declare -- a rule, an
 * order of activities, a condition, a member another build adds -- is refused
 * as unknown, at any depth (DEC-0055, C7.8); a required member that is
 * missing as missing; and every other departure as {@code ARGUMENT_INVALID}:
 * a parent that is no earlier position of the schema; a choice without an
 * enumeration, an enumeration on another type, and one the version does not
 * declare; a contract that names a field the version does not declare without
 * a parent; a name given twice among the fields of one parent, and a name, a
 * label or a value given twice in every other list; a name of a field or an
 * enumeration outside the grammar of the store; a value of an enumeration of
 * a length the store refuses. Each refusal names the element by its path,
 * such as {@code fields.schema[2].parent}, and never a value or a name the
 * caller sent (DEC-0043 R18, R19; DEC-0056/C21). JSON {@code null} is a
 * member not sent (C7.4).
 *
 * <p>The type of a field is read as a string and left to the type check of
 * the definition, which carries the catalogue of the build (REA-0027 D7,
 * D22; DEC-0060/C11), as are the members the build adds to an entry ({@link
 * DefinitionMembers}): each that arrived is handed on unread, by its declared
 * name, and this class names none of them.
 */
public final class DefinitionForm {

    private static final String SCOPE = "scope";
    private static final String SELECTOR = "selector";
    private static final String VERSION = "version";
    private static final String VERDICT_REQUIRED = "verdict_required";
    private static final String OUTCOME_REQUIRED = "outcome_required";
    private static final String OUTCOME_LABELS = "outcome_labels";
    private static final String SCHEMA = "schema";
    private static final String ENUMERATIONS = "enumerations";
    private static final String ACTIVITIES = "activities";
    private static final String START_CONTRACT = "start_contract";
    private static final String NAME = "name";
    private static final String TYPE = "type";
    private static final String ENUMERATION = "enumeration";
    private static final String MANY = "many";
    private static final String VALUES = "values";
    private static final String CRITERIA_REQUIRED = "criteria_required";
    private static final String RESULT_CONTRACT = "result_contract";
    private static final String INPUT_KIND = "input_kind";
    private static final String MAY_ASK = "may_ask";
    private static final String FIELD = "field";
    private static final String REQUIRED = "required";
    private static final String PARENT = "parent";

    /** The arguments of {@code define}, read: where, and the version it writes. */
    public record Define(String scope, String selector, DefinitionService.Define content)
            implements CallForm.InScope {
    }

    /** The arguments of {@code activate}, read: where, and the number of the draft. */
    public record Activate(String scope, String selector, int version) implements CallForm.InScope {
    }

    private final ProcessVerb verb;
    private final VerbName call;
    private final DefinitionMembers added;

    private DefinitionForm(ProcessVerb verb, VerbName call, DefinitionMembers added) {
        this.verb = verb;
        this.call = call;
        this.added = added;
    }

    /**
     * Reads the arguments of {@code define}, or refuses their form.
     *
     * @param added the members the build adds to the declaration of {@code define}
     */
    public static Define define(Surface surface, Map<String, Object> given,
                                DefinitionMembers added) {
        ProcessVerb verb = ProcessVerb.DEFINE;
        VerbName call = verb.verbName(surface);
        Map<String, Object> present = CallForm.closed(verb, call, given);
        String scope = CallForm.name(verb, call, present, SCOPE, Form.SCOPE,
            AddressParser::scopeOf);
        String selector = CallForm.name(verb, call, present, SELECTOR, Form.SELECTOR,
            AddressParser::selectorOf);
        FieldsForm fields = FieldsForm.read(verb, call, present);
        return new Define(scope, selector, new DefinitionForm(verb, call, added).content(fields));
    }

    /** Reads the arguments of {@code activate}, or refuses their form. */
    public static Activate activate(Surface surface, Map<String, Object> given) {
        ProcessVerb verb = ProcessVerb.ACTIVATE;
        VerbName call = verb.verbName(surface);
        Map<String, Object> present = CallForm.closed(verb, call, given);
        String scope = CallForm.name(verb, call, present, SCOPE, Form.SCOPE,
            AddressParser::scopeOf);
        String selector = CallForm.name(verb, call, present, SELECTOR, Form.SELECTOR,
            AddressParser::selectorOf);
        ArgumentPath path = ArgumentPath.of(verb.declared(VERSION));
        Object value = present.get(VERSION);
        if (value == null) {
            throw new SurfaceException(Refusal.argumentMissing(call, path));
        }
        if ((value instanceof Integer || value instanceof Long)
                && value instanceof Number number
                && number.longValue() >= 1 && number.longValue() <= Integer.MAX_VALUE) {
            return new Activate(scope, selector, number.intValue());
        }
        throw new SurfaceException(Refusal.argumentInvalid(call, path,
            Form.WHOLE_NUMBER_FROM_ONE));
    }

    // ======================================================================
    // The version
    // ======================================================================

    /**
     * The content of a version: each member read in its form, then every name
     * the version uses held against the names it declares.
     */
    private DefinitionService.Define content(FieldsForm fields) {
        boolean verdictRequired = requiredFlag(fields, VERDICT_REQUIRED);
        boolean outcomeRequired = requiredFlag(fields, OUTCOME_REQUIRED);
        Argument labels = verb.declaredField(OUTCOME_LABELS);
        List<String> outcomeLabels = strings(ArgumentPath.of(labels),
            fields.members().get(OUTCOME_LABELS));

        Argument schemaArgument = verb.declaredField(SCHEMA, added);
        List<Map<String, Object>> schemaEntries = objects(ArgumentPath.of(schemaArgument),
            schemaArgument, fields.members().get(SCHEMA));
        Argument enumerationsArgument = verb.declaredField(ENUMERATIONS);
        List<DefinitionView.NamedValues> enumerations = enumerations(enumerationsArgument,
            objects(ArgumentPath.of(enumerationsArgument), enumerationsArgument,
                fields.members().get(ENUMERATIONS)));
        Set<String> declaredEnumerations = new HashSet<>();
        enumerations.forEach(named -> declaredEnumerations.add(named.name()));
        List<DefinitionView.SchemaField> schema = schema(schemaArgument, schemaEntries,
            declaredEnumerations);
        Set<String> declaredFields = new HashSet<>();
        schema.stream().filter(field -> field.parent() == null)
            .forEach(field -> declaredFields.add(field.name()));

        Argument activitiesArgument = verb.declaredField(ACTIVITIES, added);
        List<Map<String, Object>> activityEntries = objects(ArgumentPath.of(activitiesArgument),
            activitiesArgument, fields.members().get(ACTIVITIES));
        List<DefinitionView.ActivityEntry> activities = activities(activitiesArgument,
            activityEntries, declaredFields);
        Argument startArgument = verb.declaredField(START_CONTRACT);
        List<DefinitionView.ContractEntry> startContract = contract(
            ArgumentPath.of(startArgument), startArgument,
            fields.members().get(START_CONTRACT), declaredFields);

        return new DefinitionService.Define(verdictRequired, outcomeRequired, outcomeLabels,
            schema, enumerations, activities, startContract, new DefinitionService.Added(
                addedOf(schemaEntries, added.field()),
                addedOf(activityEntries, added.activity())));
    }

    /**
     * The members the build adds that arrived at each entry, by their declared
     * names and unread; an empty map for an entry that carries none.
     */
    private static List<Map<String, Object>> addedOf(List<Map<String, Object>> entries,
                                                     List<Argument> members) {
        List<Map<String, Object>> read = new ArrayList<>();
        for (Map<String, Object> entry : entries) {
            Map<String, Object> arrived = new LinkedHashMap<>();
            for (Argument member : members) {
                Object value = entry.get(member.name());
                if (value != null) {
                    arrived.put(member.name(), value);
                }
            }
            read.add(arrived);
        }
        return List.copyOf(read);
    }

    /**
     * The control fields: each in the grammar of the store, each name once
     * among the fields of its parent, a parent at an earlier position, and an
     * enumeration at a choice and only there, one the version declares. The
     * type is read as a string; which types the build carries is the type
     * check's (REA-0027 D22).
     */
    private List<DefinitionView.SchemaField> schema(Argument schema,
                                                    List<Map<String, Object>> entries,
                                                    Set<String> enumerations) {
        Argument.Elements elements = BundleForm.elementsOf(schema);
        Map<Integer, Set<String>> names = new HashMap<>();
        List<DefinitionView.SchemaField> read = new ArrayList<>();
        for (int i = 0; i < entries.size(); i++) {
            ArgumentPath at = ArgumentPath.of(schema, i);
            Map<String, Object> entry = entries.get(i);
            Integer parent = parent(at.member(elements.member(PARENT)), entry.get(PARENT), i);
            String name = name(at.member(elements.member(NAME)), entry.get(NAME),
                names.computeIfAbsent(parent == null ? -1 : parent, none -> new HashSet<>()));
            String type = string(at.member(elements.member(TYPE)), entry.get(TYPE));
            ArgumentPath enumerationAt = at.member(elements.member(ENUMERATION));
            String enumeration = optionalString(enumerationAt, entry.get(ENUMERATION));
            if (ControlField.CHOICE.equals(type) && enumeration == null) {
                throw invalid(enumerationAt, Form.ENUMERATION_MISSING);
            }
            if (!ControlField.CHOICE.equals(type) && enumeration != null) {
                throw invalid(enumerationAt, Form.ENUMERATION_ON_TYPE);
            }
            if (enumeration != null && !enumerations.contains(enumeration)) {
                throw invalid(enumerationAt, Form.ENUMERATION_UNDECLARED);
            }
            boolean many = optionalFlag(at.member(elements.member(MANY)), entry.get(MANY));
            read.add(new DefinitionView.SchemaField(name, type, enumeration, many, parent));
        }
        return List.copyOf(read);
    }

    /**
     * The parent of the field at a position: absent where none arrived, and
     * otherwise a whole number from 0 lower than that position (REA-0027 D3,
     * D22).
     */
    private @Nullable Integer parent(ArgumentPath at, @Nullable Object value, int position) {
        if (value == null) {
            return null;
        }
        if ((value instanceof Integer || value instanceof Long)
                && value instanceof Number number
                && number.longValue() >= 0 && number.longValue() < position) {
            return number.intValue();
        }
        throw invalid(at, Form.PARENT_POSITION);
    }

    /**
     * The enumerations: each name once and in the grammar of the store, each
     * with its values, each value once and of a length the store holds.
     */
    private List<DefinitionView.NamedValues> enumerations(Argument enumerations,
                                                          List<Map<String, Object>> entries) {
        Argument.Elements elements = BundleForm.elementsOf(enumerations);
        Set<String> names = new HashSet<>();
        List<DefinitionView.NamedValues> read = new ArrayList<>();
        for (int i = 0; i < entries.size(); i++) {
            ArgumentPath at = ArgumentPath.of(enumerations, i);
            Map<String, Object> entry = entries.get(i);
            String name = name(at.member(elements.member(NAME)), entry.get(NAME), names);
            ArgumentPath valuesAt = at.member(elements.member(VALUES));
            Object given = entry.get(VALUES);
            if (given == null) {
                throw new SurfaceException(Refusal.argumentMissing(call, valuesAt));
            }
            List<String> values = strings(valuesAt, given);
            for (int v = 0; v < values.size(); v++) {
                int length = values.get(v).codePointCount(0, values.get(v).length());
                if (length < 1 || length > EnumerationValue.MAX_VALUE) {
                    throw invalid(valuesAt.at(v), Form.ENUMERATION_VALUE);
                }
            }
            read.add(new DefinitionView.NamedValues(name, values));
        }
        return List.copyOf(read);
    }

    /**
     * The activities: each name once, what a delivery of each needs, its
     * labels, its result contract over the fields the version declares, the
     * input its tasks take and whether their holder may ask.
     */
    private List<DefinitionView.ActivityEntry> activities(Argument activities,
                                                          List<Map<String, Object>> entries,
                                                          Set<String> fields) {
        Argument.Elements elements = BundleForm.elementsOf(activities);
        Set<String> names = new HashSet<>();
        List<DefinitionView.ActivityEntry> read = new ArrayList<>();
        for (int i = 0; i < entries.size(); i++) {
            ArgumentPath at = ArgumentPath.of(activities, i);
            Map<String, Object> entry = entries.get(i);
            ArgumentPath nameAt = at.member(elements.member(NAME));
            String name = string(nameAt, entry.get(NAME));
            if (!names.add(name)) {
                throw invalid(nameAt, Form.NAME_REPEATED);
            }
            boolean verdictRequired = flag(at.member(elements.member(VERDICT_REQUIRED)),
                entry.get(VERDICT_REQUIRED));
            boolean outcomeRequired = flag(at.member(elements.member(OUTCOME_REQUIRED)),
                entry.get(OUTCOME_REQUIRED));
            boolean criteriaRequired = flag(at.member(elements.member(CRITERIA_REQUIRED)),
                entry.get(CRITERIA_REQUIRED));
            List<String> labels = strings(at.member(elements.member(OUTCOME_LABELS)),
                entry.get(OUTCOME_LABELS));
            Argument resultContract = elements.member(RESULT_CONTRACT);
            List<DefinitionView.ContractEntry> contract = contract(at.member(resultContract),
                resultContract, entry.get(RESULT_CONTRACT), fields);
            Argument inputKind = elements.member(INPUT_KIND);
            ArgumentPath inputKindAt = at.member(inputKind);
            String kind = string(inputKindAt, entry.get(INPUT_KIND));
            if (!inputKind.valueNames().contains(kind)) {
                throw invalid(inputKindAt, Form.ONE_OF);
            }
            boolean mayAsk = flag(at.member(elements.member(MAY_ASK)), entry.get(MAY_ASK));
            read.add(new DefinitionView.ActivityEntry(name, verdictRequired, outcomeRequired,
                criteriaRequired, labels, contract, kind, mayAsk));
        }
        return List.copyOf(read);
    }

    /** A contract: each entry a field the version declares without a parent, each field once. */
    private List<DefinitionView.ContractEntry> contract(ArgumentPath path, Argument contract,
                                                        @Nullable Object value,
                                                        Set<String> fields) {
        Argument.Elements elements = BundleForm.elementsOf(contract);
        List<Map<String, Object>> entries = objects(path, contract, value);
        Set<String> named = new HashSet<>();
        List<DefinitionView.ContractEntry> read = new ArrayList<>();
        for (int i = 0; i < entries.size(); i++) {
            ArgumentPath at = path.at(i);
            Map<String, Object> entry = entries.get(i);
            ArgumentPath fieldAt = at.member(elements.member(FIELD));
            String field = string(fieldAt, entry.get(FIELD));
            if (!fields.contains(field)) {
                throw invalid(fieldAt, Form.FIELD_UNDECLARED);
            }
            if (!named.add(field)) {
                throw invalid(fieldAt, Form.NAME_REPEATED);
            }
            boolean required = flag(at.member(elements.member(REQUIRED)), entry.get(REQUIRED));
            read.add(new DefinitionView.ContractEntry(field, required));
        }
        return List.copyOf(read);
    }

    // ======================================================================
    // The parts
    // ======================================================================

    /** A required flag under {@code fields}, without a default. */
    private boolean requiredFlag(FieldsForm fields, String name) {
        return flag(ArgumentPath.of(verb.declaredField(name)), fields.members().get(name));
    }

    /**
     * A list of objects, each with the members its declaration names and
     * none beyond them; empty where none arrived.
     */
    private List<Map<String, Object>> objects(ArgumentPath path, Argument list,
                                              @Nullable Object value) {
        if (value == null) {
            return List.of();
        }
        if (!(value instanceof List<?> given)) {
            throw invalid(path, Form.OBJECT);
        }
        Argument.Elements elements = BundleForm.elementsOf(list);
        List<Map<String, Object>> read = new ArrayList<>();
        for (int i = 0; i < given.size(); i++) {
            read.add(BundleForm.object(call, path.at(i), elements, given.get(i)));
        }
        return List.copyOf(read);
    }

    /** A list of strings, each once; empty where none arrived. */
    private List<String> strings(ArgumentPath path, @Nullable Object value) {
        if (value == null) {
            return List.of();
        }
        if (!(value instanceof List<?> given)) {
            throw invalid(path, Form.LIST_OF_STRINGS);
        }
        Set<String> seen = new HashSet<>();
        List<String> read = new ArrayList<>();
        for (int i = 0; i < given.size(); i++) {
            if (!(given.get(i) instanceof String text)) {
                throw invalid(path.at(i), Form.LIST_OF_STRINGS);
            }
            if (!seen.add(text)) {
                throw invalid(path.at(i), Form.NAME_REPEATED);
            }
            read.add(text);
        }
        return List.copyOf(read);
    }

    /** A required name of a field or an enumeration: in the grammar of the store, and once. */
    private String name(ArgumentPath at, @Nullable Object value, Set<String> names) {
        String name = string(at, value);
        if (!ControlField.NAME_FORM.matcher(name).matches()) {
            throw invalid(at, Form.NAME_FORM);
        }
        if (!names.add(name)) {
            throw invalid(at, Form.NAME_REPEATED);
        }
        return name;
    }

    /** A required string. */
    private String string(ArgumentPath at, @Nullable Object value) {
        String text = optionalString(at, value);
        if (text == null) {
            throw new SurfaceException(Refusal.argumentMissing(call, at));
        }
        return text;
    }

    /** An optional string; absent where none arrived. */
    private @Nullable String optionalString(ArgumentPath at, @Nullable Object value) {
        if (value == null) {
            return null;
        }
        if (!(value instanceof String text)) {
            throw invalid(at, Form.STRING);
        }
        return text;
    }

    /** A required flag. */
    private boolean flag(ArgumentPath at, @Nullable Object value) {
        if (value == null) {
            throw new SurfaceException(Refusal.argumentMissing(call, at));
        }
        return optionalFlag(at, value);
    }

    /** An optional flag; false where none arrived. */
    private boolean optionalFlag(ArgumentPath at, @Nullable Object value) {
        if (value == null) {
            return false;
        }
        if (!(value instanceof Boolean flag)) {
            throw invalid(at, Form.BOOLEAN);
        }
        return flag;
    }

    private SurfaceException invalid(ArgumentPath at, Form form) {
        return new SurfaceException(Refusal.argumentInvalid(call, at, form));
    }
}
