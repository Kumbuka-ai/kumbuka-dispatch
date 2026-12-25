/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One definition version as its read answers it: the head of the
 * version, its schema with its enumerations, its activities with their result
 * contracts, its start contract, and the enumerations of the platform's system
 * fields (DEC-0056/C5, C6).
 *
 * <p>A value with no entity in it: it is built inside the transaction of the
 * read and leaves it. Every list keeps the order the store declares: fields,
 * enumerations, activities and contract rows in the order they were declared,
 * labels and values in the order of their ordinal.
 *
 * @param id                 the version's surrogate, for the log line of a write
 *                           alone (C13.3); no answer carries it
 * @param selector           the selector the version belongs to
 * @param version            the number of the version, from 1
 * @param state              the state of the version, as the store names it
 * @param verdictRequired    whether a return of an instance needs a verdict
 * @param outcomeRequired    whether a return of an instance needs an outcome label
 * @param outcomeLabels      the labels an outcome of an instance may carry
 * @param schema             the control fields the version declares
 * @param enumerations       the enumerations the version declares
 * @param activities         the activities the version declares
 * @param startContract      the fields a start may or must carry
 * @param systemEnumerations the enumerations of the platform's system fields
 * @param added              the members a build added to the entries of the schema,
 *                           as its additional store answered them (REA-0027 D28 (2)):
 *                           one map per entry, in the order of the schema, or none at
 *                           all where no entry carries one
 * @param addedActivities    the members a build added to the activities, as its
 *                           additional store answered them (REA-0027 D30 (1)): one
 *                           map per activity, in their order, or none at all where no
 *                           activity carries one
 */
public record DefinitionView(long id, String selector, int version, String state,
                             boolean verdictRequired, boolean outcomeRequired,
                             List<String> outcomeLabels, List<SchemaField> schema,
                             List<NamedValues> enumerations, List<ActivityEntry> activities,
                             List<ContractEntry> startContract,
                             List<NamedValues> systemEnumerations,
                             List<Map<String, Object>> added,
                             List<Map<String, Object>> addedActivities) {

    public DefinitionView {
        outcomeLabels = List.copyOf(outcomeLabels);
        schema = List.copyOf(schema);
        enumerations = List.copyOf(enumerations);
        activities = List.copyOf(activities);
        startContract = List.copyOf(startContract);
        systemEnumerations = List.copyOf(systemEnumerations);
        if (!added.isEmpty() && added.size() != schema.size()) {
            throw new IllegalStateException("the added members stand by entry of the schema, "
                + "one map for each entry or none at all");
        }
        if (!addedActivities.isEmpty() && addedActivities.size() != activities.size()) {
            throw new IllegalStateException("the added members stand by activity, one map for "
                + "each activity or none at all");
        }
        added = frozen(added);
        addedActivities = frozen(addedActivities);
    }

    /**
     * The view with the members a build added to the entries of its schema
     * and to its activities.
     */
    public DefinitionView withAdded(List<Map<String, Object>> fields,
                                    List<Map<String, Object>> activities) {
        return new DefinitionView(id, selector, version, state, verdictRequired,
            outcomeRequired, outcomeLabels, schema, enumerations, this.activities,
            startContract, systemEnumerations, fields, activities);
    }

    /** The members a build added to the entry of the schema at a position; none where none. */
    public Map<String, Object> addedAt(int entry) {
        return added.isEmpty() ? Map.of() : added.get(entry);
    }

    /** The members a build added to the activity at a position; none where none. */
    public Map<String, Object> addedAtActivity(int activity) {
        return addedActivities.isEmpty() ? Map.of() : addedActivities.get(activity);
    }

    private static List<Map<String, Object>> frozen(List<Map<String, Object>> members) {
        return members.stream().<Map<String, Object>>map(entry ->
            Collections.unmodifiableMap(new LinkedHashMap<>(entry))).toList();
    }

    /**
     * A control field of the schema.
     *
     * @param enumeration the enumeration a choice field takes its values from;
     *                    absent for every other type
     * @param many        whether the field holds an ordered list of values of
     *                    its type rather than one value (REA-0026 D1, D28)
     * @param parent      for a member of another field, the position of that field
     *                    in the schema, lower than the member's own; absent for a
     *                    field without a parent (REA-0027 D22)
     */
    public record SchemaField(String name, String type, @Nullable String enumeration,
                              boolean many, @Nullable Integer parent) {
    }

    /** An enumeration by its name, with its values in their order. */
    public record NamedValues(String name, List<String> values) {

        public NamedValues {
            values = List.copyOf(values);
        }
    }

    /** An activity, with what a delivery of its tasks needs and the contract it answers to. */
    public record ActivityEntry(String name, boolean verdictRequired, boolean outcomeRequired,
                                boolean criteriaRequired, List<String> outcomeLabels,
                                List<ContractEntry> resultContract, String inputKind,
                                boolean mayAsk) {

        public ActivityEntry {
            outcomeLabels = List.copyOf(outcomeLabels);
            resultContract = List.copyOf(resultContract);
        }
    }

    /** A field a contract names, by the name of its control field, and whether it is required. */
    public record ContractEntry(String field, boolean required) {
    }
}
