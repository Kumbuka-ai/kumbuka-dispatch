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
import ai.kumbuka.dispatch.repository.TagRepository;
import ai.kumbuka.dispatch.repository.TaskRepository;
import ai.kumbuka.dispatch.tenancy.TenantBound;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The listing of the tasks or the instances of a selector, {@code query}
 * (REA-0010, catalogue "Calls that are not transitions"; D40, D41, D42;
 * ADR-0049; TAR-0004 2.2, 2.9).
 *
 * <p><strong>A page is cut in the store.</strong> Each statement reads by
 * keyset one row more than the page holds, along the index of its order
 * (V1, V7), narrowed by every condition a column answers. Where a filter
 * needs the kernel's derivation -- where a task stands, the delivery in force
 * -- the rows read are held to it here, by the same derivation every call on a
 * task makes ({@link TaskStanding} over {@link EffectiveState}, {@link
 * ReadService#deliveryInForce}), and the store is read on after the last row
 * until the page is full or the selector has no row more; the store narrows a
 * state by the states it may hold such a task in, which the derivation admits
 * and never widens. A listing sorted by a control field reads its instances in
 * two parts: those with a value in force of the field, by the value of the
 * projection and then the number (D18), and then those without one, by their
 * number along the index of the address (D41). A filter by a field a version
 * marks many asks whether the list in force holds the value, from the
 * projection of the members and the index of its type (REA-0026 D4, D31); such
 * a field sorts nothing (D32).
 *
 * <p><strong>An entry is the object as a call on it answers it</strong>
 * (C6.1): a task with its place, its state with its attributes, its token and
 * the calls open to the caller, and the tokens of its tags, read for the page
 * at once (D40); an instance as an act on it answers it, with its title.
 * Nothing names an actor, a uuid, a text or a free field; the rest is the
 * read's. No filter names an identity (VIS-0001).
 *
 * <p><strong>A cursor continues its own listing.</strong> It is bound to the
 * scope, the selector, the object listed, every filter, the sort and the
 * direction (ADR-0049), and a cursor of another listing is refused as foreign.
 *
 * <p><strong>The read filter is asked before a row is read.</strong> A
 * listing of instances asks the read filter once for every field it names
 * whether the caller may list by it, told the facts of the call, and refuses
 * a field it does not let the caller list by before anything else is checked
 * of the field or read of the instances (REA-0027 D26, D14).
 *
 * <p>Reads only: no act, no row, no lock. Logs nothing (DEC-0051, C4).
 */
@ApplicationScoped
@TenantBound
public class QueryService {

    /** The arguments a filter of a listing of tasks travels in, for a foreign cursor. */
    static final List<String> TASK_FILTERS = List.of("object", "state", "apparatus", "bracket",
        "address", "tag", "activity", "verdict", "outcome", "due_until", "overdue");

    /** The arguments a filter of a listing of instances travels in, for a foreign cursor. */
    static final List<String> INSTANCE_FILTERS = List.of("object", "state", "reference",
        "reference_kind", "fields");

    private static final String SORT = "sort";
    private static final String FIELDS = "fields.";
    private static final String NUMBER_COLUMN = "value.numberValue";
    private static final String DATE_COLUMN = "value.dateValue";
    private static final String BOOLEAN_COLUMN = "value.booleanValue";
    private static final String DATETIME_COLUMN = "value.datetimeValue";
    private static final String TIME_COLUMN = "value.timeValue";
    private static final String DURATION_COLUMN = "value.durationValue";

    /**
     * The column of the projection each sortable type sorts by (D41, D42),
     * the time types by their value (REA-0026 D31).
     */
    private static final Map<String, String> SORTED_BY = Map.of(
        "number", NUMBER_COLUMN, "date", DATE_COLUMN,
        "choice", "choiceOrdinal", "boolean", BOOLEAN_COLUMN,
        "datetime", DATETIME_COLUMN, "time", TIME_COLUMN, "duration", DURATION_COLUMN);

    private final TaskRepository tasks;
    private final InstanceRepository instances;
    private final TagRepository tags;
    private final ReadService reads;
    private final InstanceService instanceService;
    private final Clock clock;

    /**
     * The part that decides whether a caller sees a task, asked once for
     * every block of rows a listing of tasks reads (REA-0029 D12 (1)); the
     * community default where the service is built by hand.
     */
    @Inject TaskVisibility visibility = new CommunityTaskVisibility();

    /**
     * The read filter the build carries, asked by a listing of instances once
     * for every field it names before anything else is checked of it
     * (REA-0027 D26); the community default where the service is built by hand.
     */
    @Inject ControlFieldReadFilter readFilter = new CommunityControlFieldReadFilter();

    /**
     * The source of the facts of a call the read filter is told, asked at
     * most once by a listing, and only where it asks the filter (REA-0027
     * D26); the community default where the service is built by hand.
     */
    @Inject CallerFactsSource factsSource = new CommunityCallerFactsSource();

    @Inject
    QueryService(TaskRepository tasks, InstanceRepository instances, TagRepository tags,
                 ReadService reads, InstanceService instanceService, Clock clock) {
        this.tasks = tasks;
        this.instances = instances;
        this.tags = tags;
        this.reads = reads;
        this.instanceService = instanceService;
        this.clock = clock;
    }

    /**
     * One page of the tasks or the instances of a selector.
     *
     * @param scope   the scope's name, for the addresses of the entries
     * @param scopeId the scope as the directory resolved it
     * @throws DispatchException {@code NOT_FOUND} for a selector the scope
     *         does not declare; {@code CURSOR_MALFORMED}, {@code CURSOR_FOREIGN};
     *         of instances {@code LISTING_REFUSED}, {@code FILTER_FIELD_UNKNOWN},
     *         {@code FILTER_VALUE_REFUSED} and {@code SORT_UNDECLARED}
     */
    @Transactional
    public Page<Listing.Entry> query(Actor actor, String scope, UUID scopeId, String selector,
                                     Listing.Query query) {
        Selector listed = instances.selector(scopeId, selector).orElseThrow(QueryService::absent);
        Instant now = clock.instant();
        Located at = new Located(actor, scope, scopeId, selector, listed.id(), now);
        return query.object() == Listing.Listed.TASK ? tasks(at, query)
            : instancesOf(at, query);
    }

    /**
     * Where a listing reads: the caller, the scope by its name and its
     * identity, the selector by its name and its surrogate, and the instant
     * the call began.
     */
    private record Located(Actor actor, String scope, UUID scopeId, String selector,
                           long selectorId, Instant now) {

        InstanceAddress instance(long number) {
            return new InstanceAddress(scope, selector, number);
        }
    }

    // ======================================================================
    // Tasks
    // ======================================================================

    private Page<Listing.Entry> tasks(Located at, Listing.Query query) {
        Listing.TaskFilter filter = query.tasks();
        PageRequest page = query.page();
        PageCursor.Binding binding = PageCursor.Binding.of(at.scopeId(), at.selector(),
            query.filter(), page);
        PageCursor.Position after = page.after()
            .map(raw -> PageCursor.decode(raw).continuing(binding, TASK_FILTERS))
            .orElse(null);
        Optional<TaskRepository.Narrowing> narrowing = narrowing(at, filter);
        if (narrowing.isEmpty()) {
            return new Page<>(List.of(), Optional.empty());
        }
        Scan scan = new Scan(at, filter, page);
        boolean more = false;
        boolean exhausted = false;
        while (!more && !exhausted) {
            List<Task> read = tasks.listed(at.scopeId(), narrowing.get(), page, after);
            more = scan.take(read);
            after = scan.checked();
            exhausted = read.size() < page.pageSize() + 1;
        }
        List<Shown> shown = scan.shown();
        Map<Long, List<String>> tokens = tags.tokens(at.scopeId(),
            shown.stream().map(entry -> entry.task().id()).toList());
        List<Listing.Entry> entries = shown.stream()
            .map(entry -> new Listing.Entry(entry.view(),
                tokens.getOrDefault(entry.task().id(), List.of()),
                entry.task().dueDate().orElse(null), null))
            .toList();
        Optional<String> next = Optional.empty();
        if (more) {
            next = Optional.of(new PageCursor(binding,
                positionOf(shown.get(shown.size() - 1).task())).encode());
        }
        return new Page<>(entries, next);
    }

    /** A task a page shows, as a call on it answers it. */
    private record Shown(Task task, TaskView view) {
    }

    /** The keyset of a task: the number of its instance, its sub, its time of creation. */
    private static PageCursor.Position positionOf(Task task) {
        return new PageCursor.Position(task.instanceNumber().orElseThrow(), task.sub(),
            task.createdAt().orElse(Instant.EPOCH));
    }

    /**
     * The rows a page of tasks has read, held to what only the derivation
     * answers, until the page and the one row that says another follows are
     * there.
     */
    private final class Scan {

        private final Located at;
        private final Listing.TaskFilter filter;
        private final PageRequest page;
        private final List<Shown> shown = new ArrayList<>();
        private final Map<Long, DefinitionRepository.Declared> declared = new HashMap<>();
        private PageCursor.@Nullable Position checked;

        Scan(Located at, Listing.TaskFilter filter, PageRequest page) {
            this.at = at;
            this.filter = filter;
            this.page = page;
        }

        /**
         * Takes the rows a statement read, in their order, up to the first
         * admitted one past the page. The part that decides whether the caller
         * sees a task is asked once for the block, and a row it hides is
         * checked and left out as a row the filter does not list is
         * (REA-0029 D12 (1)).
         *
         * @return whether another page follows
         */
        boolean take(List<Task> read) {
            List<TaskAsked> block = new ArrayList<>();
            for (Task task : read) {
                block.add(new TaskAsked(new TaskAddress(at.instance(task.instanceNumber()
                    .orElseThrow(() -> new IllegalStateException("a listed task has its copy"))),
                    task.sub()), task.id()));
            }
            Set<Long> seen = new TaskSight(() -> visibility).seen(at.actor(), at.scopeId(),
                block);
            for (int row = 0; row < read.size(); row++) {
                Task task = read.get(row);
                if (!seen.contains(task.id())) {
                    checked = positionOf(task);
                    continue;
                }
                TaskAddress address = block.get(row).address();
                TaskView view = reads.entry(at.actor(), at.scopeId(), address, task, at.now());
                if (admitted(task, view)) {
                    if (shown.size() == page.pageSize()) {
                        return true;
                    }
                    shown.add(new Shown(task, view));
                }
                checked = positionOf(task);
            }
            return false;
        }

        /**
         * Whether a task the store read is one the filter lists, by what only the
         * derivation answers: where it stands, and the verdict and the outcome of
         * its delivery in force.
         */
        private boolean admitted(Task task, TaskView view) {
            if (!filter.states().isEmpty() && !filter.states().contains(view.state())) {
                return false;
            }
            if (filter.verdict() == null && filter.outcome() == null) {
                return true;
            }
            Optional<TaskRepository.DeliveryRow> delivery = reads.deliveryInForce(at.scopeId(),
                    task, view.state())
                .flatMap(act -> tasks.deliveriesOf(at.scopeId(), List.of(act.id())).stream()
                    .findFirst());
            if (delivery.isEmpty()) {
                return false;
            }
            if (filter.verdict() != null && !filter.verdict().equals(delivery.get().verdict())) {
                return false;
            }
            return filter.outcome() == null || filter.outcome().equals(
                outcomeOf(task, delivery.get()));
        }

        /** The name of the outcome label of a delivery; absent where it names none. */
        private @Nullable String outcomeOf(Task task, TaskRepository.DeliveryRow delivery) {
            Long label = delivery.outcomeLabelId();
            if (label == null) {
                return null;
            }
            Instance instance = tasks.instance(at.scopeId(), task.instanceId())
                .orElseThrow(() -> new IllegalStateException("a task belongs to an instance"));
            DefinitionRepository.Declared version = declared.computeIfAbsent(
                instance.definitionVersionId(),
                id -> instanceService.declared(at.scopeId(), instance));
            return ReadService.labelName(version, label);
        }

        /**
         * The position after the last row checked, where the next statement
         * of the same call reads on. It never leaves the call: the cursor of a
         * page that is followed stands after the last task the page shows, so
         * it names no row the caller does not see (REA-0029 D12 (1)), and rows
         * left out after that task are checked again by the next page.
         */
        PageCursor.@Nullable Position checked() {
            return checked;
        }

        List<Shown> shown() {
            return shown;
        }
    }

    /**
     * What the store narrows a listing of tasks by; empty where a tag or an
     * activity the filter names is one the scope or the selector does not
     * declare, which lists no task (D40).
     */
    private Optional<TaskRepository.Narrowing> narrowing(Located at, Listing.TaskFilter filter) {
        String tag = null;
        if (filter.tag() != null) {
            Optional<TagRepository.Tag> declared = tags.find(at.scopeId(), filter.tag());
            if (declared.isEmpty()) {
                return Optional.empty();
            }
            tag = declared.get().tagId().toString();
        }
        List<Long> activities = List.of();
        if (filter.activity() != null) {
            activities = tasks.activitiesNamed(at.scopeId(), at.selectorId(), filter.activity());
            if (activities.isEmpty()) {
                return Optional.empty();
            }
        }
        return Optional.of(new TaskRepository.Narrowing(at.selectorId(),
            storedStates(filter.states()), filter.apparatus().stream().map(QueryService::like)
                .toList(), filter.brackets(),
            filter.addresses().stream().map(address -> new TaskRepository.Address(
                address.instance().number(), address.sub())).toList(),
            tag, activities, filter.verdict() != null || filter.outcome() != null,
            filter.dueUntil(), filter.overdue() ? today(at) : null));
    }

    /** The current day in UTC by the service's clock, which overdue is measured against (D47). */
    private static LocalDate today(Located at) {
        return LocalDate.ofInstant(at.now(), ZoneOffset.UTC);
    }

    /**
     * The states the store may hold a task in that a reader is told is in
     * one of the states given: the derivation lays the lapses of a holding
     * over a task stored active, which it tells open or parked on hold
     * (EffectiveState), and tells every other state as it is stored. Empty for
     * every state.
     */
    static List<String> storedStates(List<String> states) {
        Set<String> stored = new LinkedHashSet<>();
        for (String state : states) {
            stored.add(state);
            if (Task.OPEN.equals(state) || Task.ON_HOLD.equals(state)) {
                stored.add(Task.ACTIVE);
            }
        }
        return List.copyOf(stored);
    }

    /**
     * A pattern of a role as {@code LIKE} takes it: {@code *} for any run of
     * characters, and the underscore, which the role admits, as itself, by the
     * escape {@code !}.
     */
    static String like(String pattern) {
        return pattern.replace("!", "!!").replace("_", "!_").replace("%", "!%")
            .replace("*", "%");
    }

    // ======================================================================
    // Instances
    // ======================================================================

    private Page<Listing.Entry> instancesOf(Located at, Listing.Query query) {
        Listing.InstanceFilter filter = query.instances();
        Map<String, List<ControlField>> declared = declaredFields(at);
        refuseUnlistable(at, query, declared);
        InstanceRepository.Narrowing narrowing = new InstanceRepository.Narrowing(
            at.selectorId(), filter.state(), reference(filter),
            matches(at.scopeId(), filter, declared));
        String field = query.sortField();
        if (field != null) {
            String column = sortColumn(declared, field);
            return sortedByField(at, query, narrowing, new InstanceRepository.SortedBy(field,
                declarations(declared.getOrDefault(field, List.of())), column));
        }
        PageRequest page = query.page();
        PageCursor.Binding binding = PageCursor.Binding.of(at.scopeId(), at.selector(),
            query.filter(), page);
        PageCursor.Position after = page.after()
            .map(raw -> PageCursor.decode(raw).continuing(binding, INSTANCE_FILTERS))
            .orElse(null);
        List<Instance> read = instances.listed(at.scopeId(), narrowing, page, after);
        boolean more = read.size() > page.pageSize();
        List<Instance> shown = more ? read.subList(0, page.pageSize()) : read;
        Optional<String> next = Optional.empty();
        if (more) {
            Instance last = shown.get(shown.size() - 1);
            next = Optional.of(new PageCursor(binding, new PageCursor.Position(
                last.number(), 0, last.createdAt().orElse(Instant.EPOCH)))
                .encode());
        }
        return new Page<>(entries(at, shown), next);
    }

    /**
     * One page of instances sorted by a control field: the instances with a
     * value in force of it under a declaration the sort names first, by the
     * value and the number, then those without one by their number, both in
     * the direction asked for (D41).
     */
    private Page<Listing.Entry> sortedByField(Located at, Listing.Query query,
                                              InstanceRepository.Narrowing narrowing,
                                              InstanceRepository.SortedBy sorted) {
        String field = sorted.field();
        String column = sorted.column();
        PageRequest page = query.page();
        PageCursor.Binding binding = PageCursor.Binding.of(at.scopeId(), at.selector(),
            query.filter(), page, field);
        PageCursor.FieldPosition after = page.after()
            .map(raw -> PageCursor.decode(raw).continuingField(binding, INSTANCE_FILTERS))
            .orElse(null);
        int rows = page.pageSize() + 1;
        List<Positioned> read = new ArrayList<>();
        if (after == null || after.valued()) {
            InstanceRepository.ValuedAfter from = after == null ? null
                : new InstanceRepository.ValuedAfter(after.number(),
                    typed(column, Objects.requireNonNull(after.value())));
            for (InstanceRepository.Valued valued : instances.valued(at.scopeId(), narrowing,
                    page, sorted, rows, from)) {
                read.add(new Positioned(valued.instance(), text(column, valued.value())));
            }
        }
        if (read.size() < rows) {
            Long from = after == null || after.valued() ? null : after.number();
            for (Instance instance : instances.unvalued(at.scopeId(), narrowing, page, sorted,
                    rows - read.size(), from)) {
                read.add(new Positioned(instance, null));
            }
        }
        boolean more = read.size() > page.pageSize();
        List<Positioned> shown = more ? read.subList(0, page.pageSize()) : read;
        Optional<String> next = Optional.empty();
        if (more) {
            Positioned last = shown.get(shown.size() - 1);
            next = Optional.of(new PageCursor(binding, new PageCursor.FieldPosition(
                last.instance().number(), last.value())).encode());
        }
        return new Page<>(entries(at, shown.stream().map(Positioned::instance).toList()), next);
    }

    /**
     * An instance of a page sorted by a control field, with the value it was
     * listed with as text; absent among the instances without one.
     */
    private record Positioned(Instance instance, @Nullable String value) {
    }

    private List<Listing.Entry> entries(Located at, List<Instance> shown) {
        return shown.stream()
            .map(instance -> new Listing.Entry(null, List.of(), null, instanceService.standing(
                at.actor(), at.instance(instance.number()), instance)))
            .toList();
    }

    /** The reference a listing of instances narrows by; absent where it names none. */
    private static InstanceRepository.@Nullable Reference reference(
            Listing.InstanceFilter filter) {
        if (filter.reference() == null || filter.referenceKind() == null) {
            return null;
        }
        return new InstanceRepository.Reference(filter.referenceKind(), filter.reference());
    }

    /**
     * The control fields the versions of the selector declare, by name, each
     * with every declaration of the name: one per version that declares it.
     * Only the fields without a parent, as a contract names them: a member of
     * a record is no field a listing filters or sorts by (REA-0027 D22, D24).
     */
    private Map<String, List<ControlField>> declaredFields(Located at) {
        Map<String, List<ControlField>> declared = new LinkedHashMap<>();
        for (ControlField field : instances.declaredFields(at.scopeId(), at.selectorId())) {
            if (field.parentFieldId().isEmpty()) {
                declared.computeIfAbsent(field.name(), name -> new ArrayList<>()).add(field);
            }
        }
        return declared;
    }

    /**
     * Asks the read filter whether the caller may list by each field the call
     * names, once per name, and refuses the first it does not let the caller
     * list by (REA-0027 D26). The names under {@code fields} come first, in
     * the order the checks after this one take them up -- with a value, with
     * a list or an object, with a null -- and then the name of {@code sort};
     * a name in both places is asked once, as a name under {@code fields}.
     * Asked as soon as the declarations of the selector show the name a field
     * without a parent, and before the form or the type of its value is
     * checked, the cursor is read or a row of the instances is read, since
     * the membership of an instance in the answer would tell the value (D14).
     * A name no version declares is not asked: it stays the refusal it is.
     * The declarations asked about are the ones the listing then binds its
     * filter and its sort to ({@link InstanceRepository.FieldMatch}, {@link
     * InstanceRepository.SortedBy}): a declaration of the name put in force
     * after the question is not asked about and decides neither which
     * instances the listing answers, nor their order, nor its cursor.
     *
     * @throws DispatchException {@code LISTING_REFUSED} naming the field by
     *         its path, beside {@code sort} where only the sort named it, and
     *         nothing of the value or the reason
     */
    private void refuseUnlistable(Located at, Listing.Query query,
                                  Map<String, List<ControlField>> declared) {
        Listing.InstanceFilter filter = query.instances();
        Map<String, List<String>> named = new LinkedHashMap<>();
        List<String> sent = new ArrayList<>(filter.fields().keySet());
        sent.addAll(filter.composite());
        sent.addAll(filter.unset());
        sent.forEach(name -> named.putIfAbsent(name, List.of(FIELDS + name)));
        String sorted = query.sortField();
        if (sorted != null) {
            named.putIfAbsent(sorted, List.of(SORT, FIELDS + sorted));
        }
        CallerFactsOnce facts = new CallerFactsOnce(factsSource, at.actor(), at.scopeId(),
            at.scope());
        for (Map.Entry<String, List<String>> name : named.entrySet()) {
            List<ControlField> fields = declared.get(name.getKey());
            if (fields != null && !readFilter.listable(List.copyOf(fields), facts.get())) {
                throw DispatchException.listingRefused(name.getValue());
            }
        }
    }

    /**
     * The values in force and the members of lists in force a listing of
     * instances narrows by, each compared in every type a version declares its
     * field with that the value fits (D42): by equality with the value in
     * force for a declaration of one value, by membership in the list in force
     * for one marked many (REA-0026 D31).
     *
     * @throws DispatchException {@code FILTER_FIELD_UNKNOWN} for a name no
     *         version declares, naming the declared ones; {@code
     *         FILTER_VALUE_REFUSED} for any value under the name of a field
     *         every version declares with a type outside {@link
     *         ControlField#PROJECTED_TYPES}, naming the field before the form
     *         of the value is read; for a value that fits none of its types,
     *         and for a list, an object or a null under the name of a field a
     *         version marks many, each naming the field; and for a list or an
     *         object under any other name, naming {@code fields} as the form
     *         of the call always has
     */
    private List<InstanceRepository.FieldMatch> matches(UUID scopeId,
                                                       Listing.InstanceFilter filter,
                                                       Map<String, List<ControlField>> declared) {
        refuseUnprojected(filter, declared);
        refuseUnreadable(filter, declared);
        List<InstanceRepository.FieldMatch> matches = new ArrayList<>();
        for (Map.Entry<String, Object> given : filter.fields().entrySet()) {
            matches.add(match(scopeId, given.getKey(), given.getValue(),
                declaredOrUnknown(declared, given.getKey())));
        }
        return matches;
    }

    /**
     * Refuses the first name sent -- with a value, with a list or an object,
     * or with a null, in that order -- whose field every version of the
     * selector declares with a type the listing does not compare, naming the
     * field by its path (REA-0027 D24). The form of the value is not read.
     */
    private static void refuseUnprojected(Listing.InstanceFilter filter,
                                          Map<String, List<ControlField>> declared) {
        List<String> names = new ArrayList<>(filter.fields().keySet());
        names.addAll(filter.composite());
        names.addAll(filter.unset());
        for (String name : names) {
            List<ControlField> fields = declared.get(name);
            if (fields != null && fields.stream()
                    .noneMatch(field -> ControlField.PROJECTED_TYPES.contains(field.type()))) {
                throw DispatchException.unprojected(FIELDS + name);
            }
        }
    }

    /**
     * Refuses the first name sent with a list or an object -- by its path
     * where a version marks its field many, as {@code fields} otherwise --
     * and a name sent with a null where a version marks its field many.
     */
    private static void refuseUnreadable(Listing.InstanceFilter filter,
                                         Map<String, List<ControlField>> declared) {
        if (!filter.composite().isEmpty()) {
            String name = filter.composite().get(0);
            throw markedMany(declared, name) ? valueRefused(name)
                : new DispatchException(DispatchException.Reason.FILTER_VALUE_REFUSED,
                    List.of("fields"));
        }
        for (String name : filter.unset()) {
            if (markedMany(declared, name)) {
                throw valueRefused(name);
            }
        }
    }

    /**
     * The value given compared in each declaration of its name it fits: as
     * an alternative for the value in force of a declaration of one value, as
     * a member for the list in force of one marked many.
     *
     * @throws DispatchException {@code FILTER_VALUE_REFUSED} for a value that
     *         fits none of the declarations, naming the field
     */
    private InstanceRepository.FieldMatch match(UUID scopeId, String name, Object value,
                                                List<ControlField> fields) {
        List<InstanceRepository.Typed> alternatives = new ArrayList<>();
        List<InstanceRepository.Member> members = new ArrayList<>();
        for (ControlField field : fields) {
            typedFor(scopeId, field, value).ifPresent(typed -> {
                if (!field.many()) {
                    addOnce(alternatives, typed);
                } else {
                    addOnce(members, new InstanceRepository.Member(field.type(), typed.value()));
                }
            });
        }
        if (alternatives.isEmpty() && members.isEmpty()) {
            throw valueRefused(name);
        }
        return new InstanceRepository.FieldMatch(name, declarations(fields), alternatives,
            members);
    }

    /**
     * The surrogates of the declarations of a name, as the one reading of the
     * call found them and the read filter was asked about them.
     */
    private static Set<Long> declarations(List<ControlField> fields) {
        Set<Long> ids = new LinkedHashSet<>();
        for (ControlField field : fields) {
            ids.add(field.id());
        }
        return ids;
    }

    private static <T> void addOnce(List<T> list, T element) {
        if (!list.contains(element)) {
            list.add(element);
        }
    }

    /** Whether a version of the selector declares the name as a field marked many. */
    private static boolean markedMany(Map<String, List<ControlField>> declared, String name) {
        return declared.getOrDefault(name, List.of()).stream().anyMatch(ControlField::many);
    }

    /**
     * Every declaration of the name, one per version that declares it.
     *
     * @throws DispatchException {@code FILTER_FIELD_UNKNOWN} for a name no
     *         version declares, naming the declared ones and not the one sent
     */
    private static List<ControlField> declaredOrUnknown(Map<String, List<ControlField>> declared,
                                                        String name) {
        List<ControlField> fields = declared.get(name);
        if (fields == null) {
            throw new DispatchException(DispatchException.Reason.FILTER_FIELD_UNKNOWN,
                declared.keySet().stream().map(declaredName -> FIELDS + declaredName).toList());
        }
        return fields;
    }

    /** A value of a declared field the field cannot take, naming the field and no value. */
    private static DispatchException valueRefused(String name) {
        return new DispatchException(DispatchException.Reason.FILTER_VALUE_REFUSED,
            List.of(FIELDS + name));
    }

    /**
     * A value as one declaration of its field compares it: in the column of
     * the field's type, of that column's Java type; empty where it fits the
     * type of that declaration in no way. A secret reference is compared as
     * its name, like a ref (REA-0026 D31). A datetime, a time and a duration
     * are read by the check a written value passes, its own pattern before
     * any conversion and the bounds after it (D28), from a string alone,
     * whether a query or JSON carried it, and compared as the value they
     * name: the instant, the time of day, the whole milliseconds; so every
     * admitted form of one value compares alike (DEC-0060/C13; D31).
     */
    private Optional<InstanceRepository.Typed> typedFor(UUID scopeId, ControlField field,
                                                        Object value) {
        String text = value instanceof String string ? string : null;
        return switch (field.type()) {
            case "boolean" -> flag(value).map(flag ->
                new InstanceRepository.Typed(BOOLEAN_COLUMN, flag));
            case "number" -> number(value).map(number ->
                new InstanceRepository.Typed(NUMBER_COLUMN, number));
            case "date" -> date(text).map(date ->
                new InstanceRepository.Typed(DATE_COLUMN, date));
            case "text", "ref", "secret_ref" -> Optional.ofNullable(text).map(string ->
                new InstanceRepository.Typed("value.textValue", string));
            case "choice" -> choice(scopeId, field, text).map(choice ->
                new InstanceRepository.Typed("value.choiceId", choice));
            case "datetime" -> ContractCheck.datetime(value).map(instant ->
                new InstanceRepository.Typed(DATETIME_COLUMN, instant));
            case "time" -> ContractCheck.time(value).map(time ->
                new InstanceRepository.Typed(TIME_COLUMN, time));
            case "duration" -> ContractCheck.duration(value).map(milliseconds ->
                new InstanceRepository.Typed(DURATION_COLUMN, milliseconds));
            default -> Optional.empty();
        };
    }

    /** A flag: true or false, as JSON carries it or as a query carries it, as text. */
    private static Optional<Boolean> flag(Object value) {
        if (value instanceof Boolean flag) {
            return Optional.of(flag);
        }
        return "true".equals(value) || "false".equals(value)
            ? Optional.of(Boolean.parseBoolean((String) value)) : Optional.empty();
    }

    /**
     * A number, as JSON carries it -- an exact decimal or an integer, as the
     * wire's mapper reads it (REA-0026 D9) -- or as a query carries it, as text.
     */
    private static Optional<BigDecimal> number(Object value) {
        if (value instanceof BigDecimal exact) {
            return Optional.of(exact);
        }
        if (value instanceof Boolean) {
            return Optional.empty();
        }
        try {
            return Optional.of(new BigDecimal(String.valueOf(value)));
        } catch (NumberFormatException notANumber) {
            return Optional.empty();
        }
    }

    /** A date, written YYYY-MM-DD. */
    private static Optional<LocalDate> date(@Nullable String text) {
        if (text == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(LocalDate.parse(text));
        } catch (DateTimeParseException notADate) {
            return Optional.empty();
        }
    }

    /** The value of the enumeration of a choice field the text names; empty where it names none. */
    private Optional<Long> choice(UUID scopeId, ControlField field, @Nullable String text) {
        Optional<Long> enumeration = field.enumerationId();
        if (text == null || enumeration.isEmpty()) {
            return Optional.empty();
        }
        return instances.enumerationValues(scopeId, List.of(enumeration.get()))
            .stream()
            .filter(value -> value.value().equals(text))
            .map(EnumerationValue::id)
            .findFirst();
    }

    /**
     * The typed column a listing sorts by the field named, where every
     * version declares it with one sortable type (D41, D42), a time type
     * among them (REA-0026 D31), and none marks it many: a list has no value
     * to sort by (REA-0026 D32).
     *
     * @throws DispatchException {@code SORT_UNDECLARED} for a field a version
     *         marks many, naming {@code sort} and the field by its path; for a
     *         field every version declares with a type outside {@link
     *         ControlField#PROJECTED_TYPES}, naming {@code sort} and the field
     *         by its path as the sort by an unprojected field (REA-0027 D24);
     *         for a name no version declares, one declared as text, and one
     *         declared with two types, naming {@code sort}
     */
    private static String sortColumn(Map<String, List<ControlField>> declared, String field) {
        if (markedMany(declared, field)) {
            throw new DispatchException(DispatchException.Reason.SORT_UNDECLARED,
                List.of(SORT, FIELDS + field));
        }
        List<String> types = declared.getOrDefault(field, List.of()).stream()
            .map(ControlField::type).distinct().toList();
        if (!types.isEmpty() && types.stream().noneMatch(ControlField.PROJECTED_TYPES::contains)) {
            throw DispatchException.unprojectedSort(
                List.of(SORT, FIELDS + field));
        }
        if (types.size() != 1 || !SORTED_BY.containsKey(types.get(0))) {
            throw new DispatchException(DispatchException.Reason.SORT_UNDECLARED, List.of(SORT));
        }
        return SORTED_BY.get(types.get(0));
    }

    /**
     * A value of a sorted column, typed again from the text a cursor carries
     * it as; a value of a time type read by the check a written value passes
     * (D28), so the text {@link #text} wrote reads back as the same value.
     *
     * @throws DispatchException {@code CURSOR_MALFORMED} for a text that is
     *         no value of the column's type
     */
    private static Object typed(String column, String text) {
        try {
            return switch (column) {
                case NUMBER_COLUMN -> new BigDecimal(text);
                case DATE_COLUMN -> LocalDate.parse(text);
                case "choiceOrdinal" -> Integer.valueOf(text);
                case BOOLEAN_COLUMN -> typedFlag(text);
                case DATETIME_COLUMN, TIME_COLUMN, DURATION_COLUMN -> typedTime(column, text);
                default -> throw new IllegalArgumentException("no sorted column " + column);
            };
        } catch (NumberFormatException | DateTimeParseException unreadable) {
            throw new DispatchException(DispatchException.Reason.CURSOR_MALFORMED,
                List.of(PageCursor.AFTER));
        }
    }

    /** A value of the column of a time type, read from a cursor as a written value is read. */
    private static Object typedTime(String column, String text) {
        Optional<?> value = switch (column) {
            case DATETIME_COLUMN -> ContractCheck.datetime(text);
            case TIME_COLUMN -> ContractCheck.time(text);
            default -> ContractCheck.duration(text);
        };
        return value.orElseThrow(PageCursor::malformed);
    }

    private static Boolean typedFlag(String text) {
        if (!"true".equals(text) && !"false".equals(text)) {
            throw new NumberFormatException("no flag");
        }
        return Boolean.valueOf(text);
    }

    /**
     * A value of a sorted column as a cursor carries it, without loss: a
     * number in its plain digits, a datetime, a time and a duration in the
     * form the wire answers them in (REA-0026 D29), every other value as its
     * text.
     */
    private static String text(String column, Object value) {
        return switch (column) {
            case DATETIME_COLUMN -> ReadService.datetimeForm((Instant) value);
            case TIME_COLUMN -> ReadService.timeForm((LocalTime) value);
            case DURATION_COLUMN -> ReadService.durationForm((Long) value);
            default -> value instanceof BigDecimal number ? number.toPlainString()
                : value.toString();
        };
    }

    private static DispatchException absent() {
        return new DispatchException(DispatchException.Reason.NOT_FOUND);
    }
}
