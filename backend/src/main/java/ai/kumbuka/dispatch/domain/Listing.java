/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import org.jspecify.annotations.Nullable;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * What {@code query} asks for and answers (D40, D41, D42; ADR-0049): the
 * object it lists, the declared filters of that object, the page, and one
 * entry per object listed.
 *
 * <p>The filters arrive in their form, checked by the surface: the values of
 * a closed set are among their values, a number is a number and an address is
 * an address of the selector listed. What depends on the scope -- a tag, an
 * activity, a control field and its values -- the kernel decides.
 */
public final class Listing {

    private Listing() {
    }

    /** What a listing lists. */
    public enum Listed {
        /** The tasks of a selector, each with its tags. */
        TASK,
        /** The instances of a selector, each with its title. */
        INSTANCE
    }

    /**
     * The filters of a listing of tasks. An empty list and an absent value
     * narrow nothing.
     *
     * @param states     the states, as a reader is told them, any one of which matches
     * @param apparatus  patterns of the role a task is addressed to, {@code *}
     *                   standing for any run of characters, any one of which matches
     * @param brackets   the numbers of the instances, any one of which matches
     * @param addresses  the tasks, any one of which matches
     * @param tag        the token of a tag the task carries
     * @param activity   the name of the task's activity
     * @param verdict    the verdict of the delivery in force
     * @param outcome    the outcome label of the delivery in force
     * @param dueUntil   the last day a listed task is due on, the day included (D47)
     * @param overdue    whether a listed task is not closed and due before the
     *                   current day in UTC (D47)
     */
    public record TaskFilter(List<String> states, List<String> apparatus, List<Long> brackets,
                             List<TaskAddress> addresses, @Nullable String tag,
                             @Nullable String activity, @Nullable String verdict,
                             @Nullable String outcome, @Nullable LocalDate dueUntil,
                             boolean overdue) {

        public TaskFilter {
            states = List.copyOf(states);
            apparatus = List.copyOf(apparatus);
            brackets = List.copyOf(brackets);
            addresses = List.copyOf(addresses);
        }

        /** No filter at all. */
        public static TaskFilter none() {
            return new TaskFilter(List.of(), List.of(), List.of(), List.of(), null, null, null,
                null, null, false);
        }

        /** The canonical text of the filter, whose fingerprint a cursor carries. */
        String canonical() {
            List<String> parts = new ArrayList<>();
            parts.add("task");
            parts.add("state=" + String.join(",", states));
            parts.add("apparatus=" + String.join(",", apparatus));
            parts.add("bracket=" + brackets);
            parts.add("address=" + addresses.stream().map(TaskAddress::complete).toList());
            parts.add("tag=" + tag);
            parts.add("activity=" + activity);
            parts.add("verdict=" + verdict);
            parts.add("outcome=" + outcome);
            parts.add("due_until=" + dueUntil);
            parts.add("overdue=" + overdue);
            return String.join("\u001F", parts);
        }
    }

    /**
     * The filters of a listing of instances. An absent value and an empty
     * map narrow nothing.
     *
     * @param state         {@code running} or {@code closed}
     * @param reference     the value of a reference the instance carries,
     *                      with its kind
     * @param referenceKind the kind of that reference: {@code item} or {@code reference}
     * @param fields        the values in force of control fields, by name, each
     *                      as the caller sent it: a string, a number or a flag
     * @param composite     the names of control fields sent with a list or an
     *                      object, which no filter takes (REA-0026 D31)
     * @param unset         the names of control fields sent with a null: a
     *                      value not sent for a field of one value (C7.4),
     *                      and refused for one a version marks many (REA-0026 D31)
     */
    public record InstanceFilter(@Nullable String state, @Nullable String reference,
                                 @Nullable String referenceKind,
                                 Map<String, Object> fields, List<String> composite,
                                 List<String> unset) {

        public InstanceFilter {
            fields = Collections.unmodifiableMap(new LinkedHashMap<>(fields));
            composite = List.copyOf(composite);
            unset = List.copyOf(unset);
        }

        /** The filters of scalar values alone. */
        public InstanceFilter(@Nullable String state, @Nullable String reference,
                              @Nullable String referenceKind, Map<String, Object> fields) {
            this(state, reference, referenceKind, fields, List.of(), List.of());
        }

        /** No filter at all. */
        public static InstanceFilter none() {
            return new InstanceFilter(null, null, null, Map.of());
        }

        /**
         * The canonical text of the filter, whose fingerprint a cursor
         * carries. The names sent with a null or a composite value are not in
         * it: the one narrows nothing where it is taken, the other is refused.
         */
        String canonical() {
            return String.join("\u001F", "instance", "state=" + state,
                "reference=" + reference, "reference_kind=" + referenceKind,
                "fields=" + new TreeMap<>(fields));
        }
    }

    /**
     * A listing as a call asks for it.
     *
     * @param object    what it lists
     * @param tasks     the filters of a listing of tasks; none on a listing of instances
     * @param instances the filters of a listing of instances; none on a listing of tasks
     * @param page      the page, its sort and its direction
     * @param sortField the control field a listing of instances is sorted by,
     *                  where its page names the sort by a field; absent on every other
     */
    public record Query(Listed object, TaskFilter tasks, InstanceFilter instances,
                        PageRequest page, @Nullable String sortField) {

        /** The canonical text of the filter of the object listed. */
        String filter() {
            return object == Listed.TASK ? tasks.canonical() : instances.canonical();
        }
    }

    /**
     * One object of a page, as a call on it answers it (C6.1): a task with the
     * tokens of the tags it carries and the day it is due, or an instance.
     *
     * @param task     the task; absent on an entry of an instance
     * @param tags     the tokens of the task's tags, in the order of their
     *                 characters; empty on an instance and on a task without one
     * @param dueDate  the day the task is due; absent on an instance and on a
     *                 task without one (D47)
     * @param instance the instance; absent on an entry of a task
     */
    public record Entry(@Nullable TaskView task, List<String> tags, @Nullable LocalDate dueDate,
                        @Nullable InstanceView instance) {

        public Entry {
            tags = List.copyOf(tags);
        }

        /**
         * The fields of the entry: those a call on the object answers, and of
         * a task the tokens of its tags and its due date besides, each left out
         * where it carries none.
         */
        public Map<String, Object> fields() {
            if (task == null) {
                return Objects.requireNonNull(instance, "an entry lists an object").fields();
            }
            Map<String, Object> fields = new LinkedHashMap<>(task.fields());
            if (!tags.isEmpty()) {
                fields.put("tags", tags);
            }
            if (dueDate != null) {
                fields.put("due_date", dueDate.toString());
            }
            return Collections.unmodifiableMap(fields);
        }
    }
}
