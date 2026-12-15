/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.adapter.payload;

import ai.kumbuka.dispatch.domain.Listing;
import ai.kumbuka.dispatch.domain.PageCursor;
import ai.kumbuka.dispatch.domain.PageRequest;
import ai.kumbuka.dispatch.domain.SortKey;
import ai.kumbuka.dispatch.domain.TaskAddress;
import ai.kumbuka.dispatch.surface.AddressParser;
import ai.kumbuka.dispatch.surface.Argument;
import ai.kumbuka.dispatch.surface.ArgumentPath;
import ai.kumbuka.dispatch.surface.Form;
import ai.kumbuka.dispatch.surface.ProcessVerb;
import ai.kumbuka.dispatch.surface.Refusal;
import ai.kumbuka.dispatch.surface.Surface;
import ai.kumbuka.dispatch.surface.SurfaceException;
import ai.kumbuka.dispatch.surface.VerbName;
import org.jspecify.annotations.Nullable;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The form check of {@code query}: its arguments closed against the
 * declaration and read into what the verb surface takes, as {@link CallForm}
 * reads every other call (C1.2, D40, D41, D42).
 *
 * <p>Every refusal here is decided without knowing a scope and answers 400
 * before anything else is read (C1.3), and names declared arguments only,
 * never a value the caller sent (DEC-0042, DEC-0043 R18, R19): a value outside
 * the form of its filter, by its position where it is one of several; a filter
 * of the other object; a reference without its kind or a kind without its
 * reference; a day of {@code due_until} that is no calendar day {@code
 * YYYY-MM-DD}, and a value of {@code overdue} other than {@code true}; and
 * the paging arguments (ADR-0049). Which control fields the selector
 * declares and what their values are -- a list, an object and a null among
 * them -- is the kernel's to decide, once the scope is resolved.
 */
public final class QueryCallForm {

    private static final String OBJECT = "object";
    private static final String STATE = "state";
    private static final String APPARATUS = "apparatus";
    private static final String BRACKET = "bracket";
    private static final String ADDRESS = "address";
    private static final String TAG = "tag";
    private static final String ACTIVITY = "activity";
    private static final String VERDICT = "verdict";
    private static final String OUTCOME = "outcome";
    private static final String DUE_UNTIL = "due_until";
    private static final String OVERDUE = "overdue";
    private static final String REFERENCE = "reference";
    private static final String REFERENCE_KIND = "reference_kind";
    private static final String PAGE_SIZE = "page_size";
    private static final String AFTER = "after";
    private static final String SORT = "sort";
    private static final String DIRECTION = "direction";

    /** The filters of a listing of tasks alone. */
    private static final List<String> OF_TASKS = List.of(APPARATUS, BRACKET, ADDRESS, TAG,
        ACTIVITY, VERDICT, OUTCOME, DUE_UNTIL, OVERDUE);

    /** The filters of a listing of instances alone. */
    private static final List<String> OF_INSTANCES = List.of(REFERENCE, REFERENCE_KIND,
        Argument.FIELDS);

    /** The states a reader is told a task is in. */
    private static final List<String> TASK_STATES = List.of("draft", "open", "active",
        "on_hold", "delivered", "closed");

    /** The states of an instance. */
    private static final List<String> INSTANCE_STATES = List.of("running", "closed");

    /** A pattern of a role: the characters of a role, and '*' for any run of them. */
    private static final Pattern ROLE_PATTERN = Pattern.compile("[A-Za-z0-9._*-]{1,128}");

    /** The number of an instance. */
    private static final Pattern NUMBER = Pattern.compile("[1-9]\\d{0,17}");

    /** A token of a tag, as the platform's check holds it (ADR-0054). */
    private static final Pattern TOKEN = Pattern.compile("[a-z0-9][a-z0-9:-]{0,62}");

    /** A sort by a control field, by its name as the store's check holds it. */
    private static final Pattern FIELD_SORT = Pattern.compile(
        Pattern.quote(SortKey.FIELD_PREFIX) + "([a-z][a-z0-9_]{0,62})");

    private QueryCallForm() {
    }

    /** The arguments of {@code query}, read: where it lists, and what. */
    public record Query(String scope, String selector, Listing.Query query)
            implements CallForm.InScope {
    }

    /**
     * Reads the arguments of {@code query}, or refuses their form.
     */
    public static Query query(Surface surface, Map<String, Object> given) {
        ProcessVerb verb = ProcessVerb.QUERY;
        VerbName call = verb.verbName(surface);
        Map<String, Object> present = CallForm.closed(verb, call, given);
        String scope = CallForm.name(verb, call, present, "scope", Form.SCOPE,
            AddressParser::scopeOf);
        String selector = CallForm.name(verb, call, present, "selector", Form.SELECTOR,
            AddressParser::selectorOf);
        Read read = new Read(verb, call, present);
        Listing.Listed object = Listing.Listed.valueOf(Optional.ofNullable(read.oneOf(OBJECT))
            .orElse("task").toUpperCase(Locale.ROOT));
        read.ofTheOther(object == Listing.Listed.TASK ? OF_INSTANCES : OF_TASKS);
        Listing.TaskFilter tasks = object == Listing.Listed.TASK
            ? read.tasks(scope, selector) : Listing.TaskFilter.none();
        Listing.InstanceFilter instances = object == Listing.Listed.INSTANCE
            ? read.instances() : Listing.InstanceFilter.none();
        Long pageSize = ReadCallForm.pageSize(verb, call, present.get(PAGE_SIZE));
        String after = CallForm.optionalTop(verb, call, present, AFTER);
        if (after != null) {
            PageCursor.decode(after);
        }
        String field = read.sortField(object);
        SortKey key = field != null ? SortKey.FIELD : SortKey.of(read.text(SORT));
        String direction = read.oneOf(DIRECTION);
        PageRequest page = new PageRequest(pageSize == null ? PageRequest.DEFAULT_PAGE_SIZE
            : pageSize.intValue(), key, SortKey.Direction.of(direction),
            Optional.ofNullable(after));
        return new Query(scope, selector, new Listing.Query(object, tasks, instances, page,
            field));
    }

    /**
     * The top-level arguments of one call of {@code query}, read one by one
     * in their forms.
     */
    private record Read(ProcessVerb verb, VerbName call, Map<String, Object> present) {

        /** An optional string. */
        @Nullable String text(String name) {
            return CallForm.optionalTop(verb, call, present, name);
        }

        /** An optional value of a closed set. */
        @Nullable String oneOf(String name) {
            String value = text(name);
            Argument argument = verb.declared(name);
            if (value != null && !argument.valueNames().contains(value)) {
                throw invalid(name, Form.ONE_OF);
            }
            return value;
        }

        /** Refuses a filter of the other object than the one listed. */
        void ofTheOther(List<String> filters) {
            for (String filter : filters) {
                if (present.get(filter) != null) {
                    throw invalid(filter, Form.OBJECT_FILTER);
                }
            }
        }

        Listing.TaskFilter tasks(String scope, String selector) {
            List<String> states = list(STATE, Form.STATE_FILTER, TASK_STATES::contains);
            List<String> apparatus = list(APPARATUS, Form.APPARATUS_PATTERN,
                value -> ROLE_PATTERN.matcher(value).matches());
            List<Long> brackets = list(BRACKET, Form.BRACKET_FILTER,
                value -> NUMBER.matcher(value).matches()).stream().map(Long::valueOf).toList();
            List<TaskAddress> addresses = addresses(scope, selector);
            String tag = text(TAG);
            if (tag != null && !TOKEN.matcher(tag).matches()) {
                throw invalid(TAG, Form.TAG_FILTER);
            }
            return new Listing.TaskFilter(states, apparatus, brackets, addresses, tag,
                text(ACTIVITY), oneOf(VERDICT), text(OUTCOME), day(DUE_UNTIL),
                oneOf(OVERDUE) != null);
        }

        /** An optional calendar day, {@code YYYY-MM-DD}; absent where none arrived. */
        private @Nullable LocalDate day(String name) {
            String value = text(name);
            if (value == null) {
                return null;
            }
            return FieldsForm.day(value).orElseThrow(() -> invalid(name, Form.DATE));
        }

        /** The addresses of tasks of the scope and the selector listed, by their positions. */
        private List<TaskAddress> addresses(String scope, String selector) {
            List<TaskAddress> addresses = new ArrayList<>();
            List<String> values = list(ADDRESS, Form.ADDRESS_FILTER,
                value -> AddressParser.taskOf(value).isPresent());
            Argument argument = verb.declared(ADDRESS);
            for (int i = 0; i < values.size(); i++) {
                TaskAddress address = AddressParser.taskOf(values.get(i)).orElseThrow();
                if (!address.instance().scope().equals(scope)
                        || !address.instance().selector().equals(selector)) {
                    throw new SurfaceException(Refusal.argumentInvalid(call, values.size() == 1
                        ? ArgumentPath.of(argument) : ArgumentPath.of(argument, i),
                        Form.ADDRESS_FILTER_ELSEWHERE));
                }
                addresses.add(address);
            }
            return addresses;
        }

        Listing.InstanceFilter instances() {
            String state = text(STATE);
            if (state != null && !INSTANCE_STATES.contains(state)) {
                throw invalid(STATE, Form.ONE_OF);
            }
            String reference = text(REFERENCE);
            String kind = oneOf(REFERENCE_KIND);
            if (reference == null && kind != null) {
                throw invalid(REFERENCE_KIND, Form.REFERENCE_PAIR);
            }
            if (reference != null && kind == null) {
                throw invalid(REFERENCE, Form.REFERENCE_PAIR);
            }
            Map<String, Object> fields = new LinkedHashMap<>();
            List<String> composite = new ArrayList<>();
            List<String> unset = new ArrayList<>();
            fields(fields, composite, unset);
            return new Listing.InstanceFilter(state, reference, kind, fields, composite, unset);
        }

        /**
         * The values of control fields, by name: each a string, a number or
         * a flag. The name of one sent with a {@code null} or with a list or an
         * object is handed on apart from the values: whether it names a
         * declared field, and whether that field is marked many, is the
         * kernel's to decide, which names a declared field by its path and an
         * undeclared one nowhere (C7.4, C7.8, REA-0026 D31).
         */
        private void fields(Map<String, Object> fields, List<String> composite,
                            List<String> unset) {
            Object raw = present.get(Argument.FIELDS);
            if (raw == null) {
                return;
            }
            if (!(raw instanceof Map<?, ?> map)) {
                throw invalid(Argument.FIELDS, Form.OBJECT);
            }
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                String name = String.valueOf(entry.getKey());
                Object value = entry.getValue();
                if (value == null) {
                    unset.add(name);
                } else if (value instanceof String || value instanceof Number
                        || value instanceof Boolean) {
                    fields.put(name, value);
                } else {
                    composite.add(name);
                }
            }
        }

        /**
         * The control field a sort names; absent for a sort by the address or
         * by creation. A sort by a field of a listing of tasks is a sort the
         * listing does not take.
         */
        @Nullable String sortField(Listing.Listed object) {
            String sort = text(SORT);
            if (sort == null || SortKey.wireNames().contains(sort)) {
                return null;
            }
            Matcher field = FIELD_SORT.matcher(sort);
            if (object == Listing.Listed.INSTANCE && field.matches()) {
                return field.group(1);
            }
            throw new SurfaceException(Refusal.sortUndeclaredOfAListing(call,
                List.of(ArgumentPath.of(verb.declared(SORT)))));
        }

        /**
         * A list of comma-separated values, each in the form the test given
         * admits, refused at the position of the first that is not, or by the
         * filter's name where it carries one value; empty where none arrived.
         * A whole number a query carries arrives as a number.
         */
        private List<String> list(String name, Form form, Predicate<String> admitted) {
            Object value = present.get(name);
            if (value == null) {
                return List.of();
            }
            if (!(value instanceof String) && !(value instanceof Long)
                    && !(value instanceof Integer)) {
                throw invalid(name, Form.STRING);
            }
            String[] values = String.valueOf(value).split(",", -1);
            Argument argument = verb.declared(name);
            List<String> read = new ArrayList<>();
            for (int i = 0; i < values.length; i++) {
                String one = values[i].strip();
                if (!admitted.test(one)) {
                    throw new SurfaceException(Refusal.argumentInvalid(call, values.length == 1
                        ? ArgumentPath.of(argument) : ArgumentPath.of(argument, i), form));
                }
                read.add(one);
            }
            return read;
        }

        private SurfaceException invalid(String name, Form form) {
            return new SurfaceException(Refusal.argumentInvalid(call,
                ArgumentPath.of(verb.declared(name)), form));
        }
    }
}
