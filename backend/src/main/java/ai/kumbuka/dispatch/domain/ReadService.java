/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.repository.ActRepository;
import ai.kumbuka.dispatch.repository.AppendixRepository;
import ai.kumbuka.dispatch.repository.DefinitionRepository;
import ai.kumbuka.dispatch.repository.ElicitationRepository;
import ai.kumbuka.dispatch.repository.HoldingRepository;
import ai.kumbuka.dispatch.repository.InstanceRepository;
import ai.kumbuka.dispatch.repository.ScopeAccessRepository;
import ai.kumbuka.dispatch.repository.TagRepository;
import ai.kumbuka.dispatch.repository.TaskRepository;
import ai.kumbuka.dispatch.tenancy.TenantBound;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import org.jspecify.annotations.Nullable;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The reads of a task and of an instance (REA-0010, catalogue "Calls that are
 * not transitions"; D13, D15, D17, D18, D19, D39; TAR-0004 2.9): {@code read}
 * answers the control of an object without its texts and its free fields,
 * {@code read_text} and {@code read_own_text} one named part of its texts,
 * {@code read_free_fields} the documents of free fields of one object, and
 * {@code read_trace} the acts of an instance a page at a time.
 *
 * <p><strong>No read writes.</strong> Each runs in a transaction of its own,
 * takes no lock, writes no act and no row, and leaves every token as it was.
 * Where a task stands, who holds it and what lapsed are derived as every call
 * on a task derives them, by {@link TaskStanding} over {@link
 * EffectiveState}, at the instant the read began; the token is the one every
 * answer carries (D29), the time of the last act, and of a draft the time of
 * its last change; an instance is answered as an act on it answers it.
 *
 * <p><strong>Who reads what is decided before the call is made</strong>, by
 * the one permission each read checks, with one exception: {@code
 * read_own_text} admits, after its permission, the caller who holds the task
 * while its hold stands, and the identity that sent its commission (D17), and
 * refuses every other one for the reason a holder's call is refused, by the
 * derivation that refuses it. A draft has no commissioner in this sense.
 *
 * <p>Nothing here names an actor, a uuid or a text of a task or of a caller
 * outside the part read; the trace names the subjects of the acts, as D13 and
 * D17 ask, and the one text in it is the {@code detail} of a source the part
 * of the edition forms (1 to 200 characters without a control character,
 * {@link ValueSource}), only where the part names sources (REA-0029 D19 (3)).
 * Logs nothing (DEC-0051, C4).
 */
@ApplicationScoped
@TenantBound
public class ReadService {

    /** The kinds of the acts that close an instance, as the store writes them. */
    private static final List<String> CLOSINGS = List.of(Act.Kind.CONCLUDE.wireName(),
        Act.Kind.WITHDRAW.wireName());

    /** The kind of the act that starts an instance, as the store writes it. */
    private static final List<String> STARTS = List.of(Act.Kind.START.wireName());

    private static final String DISPATCH = "dispatch";
    private static final String CRITERION = "criterion";
    private static final String RETURN = "return";
    private static final String TRANSLATION_BASIS = "translation_basis";
    private static final String CRITERION_EVIDENCE = "criterion_evidence";
    private static final String QUESTION = "question";
    private static final String ANSWER = "answer";
    private static final String REMARK = "remark";
    private static final String INPUT = "input";
    private static final String ADDENDUM = "addendum";

    private final TaskRepository tasks;
    private final InstanceRepository instances;
    private final HoldingRepository holdings;
    private final ActRepository acts;
    private final ElicitationRepository elicitations;
    private final InstanceService instanceService;
    private final Clock clock;
    private final TaskStanding standing;

    /**
     * The platform's vocabulary and the tags a task carries, which the head
     * of a task names; injected beside the constructor's seven.
     */
    @Inject TagRepository tags;

    /**
     * The platform's directory as the bound subject sees it, which decides
     * whether the head names the task a task was curated into (C6.5).
     */
    @Inject ScopeAccessRepository directory;

    /** The appendices of a task, whose number the head of a task names (D46). */
    @Inject AppendixRepository appendices;

    /**
     * The read filter the build carries, asked for every control field value
     * a head answers (DEC-0060/C11; REA-0026 D26).
     */
    @Inject ControlFieldReadFilter readFilter;

    /**
     * The source of the facts of a call the read filter is told in place of
     * the caller, asked at most once by a read, and only where the read asks
     * the filter (REA-0027 D26); the community default where the service is
     * built by hand.
     */
    @Inject CallerFactsSource factsSource = new CommunityCallerFactsSource();

    /**
     * The reader of the members the build adds to {@code create} and {@code
     * start}, asked once by the head of a task and of an instance; the
     * community default where the service is built by hand (REA-0029 D10).
     */
    @Inject AddedMembersReader addedReader = new CommunityAddedMembersReader();

    /**
     * The part that decides whether a caller sees a task, asked by every read
     * of a task before any other check, once for each block of acts {@code
     * read_trace} reads and once for the tasks the sources of a page name
     * (D19 (3)), and for the task the head names as the one a task was
     * curated into (REA-0029 D12 (1)); the community default where the service
     * is built by hand.
     */
    @Inject TaskVisibility visibility = new CommunityTaskVisibility();

    /**
     * The calls the build adds to an instance, asked once for every page of
     * {@code read_trace} that shows an act {@code added_call} which sources it
     * names for those acts (REA-0029 D19 (3)); none where the service is built
     * by hand.
     */
    @Inject AddedInstanceCalls addedCalls = List::of;

    @Inject
    ReadService(TaskRepository tasks, InstanceRepository instances, HoldingRepository holdings,
                ActRepository acts, ElicitationRepository elicitations,
                InstanceService instanceService, Clock clock) {
        this.tasks = tasks;
        this.instances = instances;
        this.holdings = holdings;
        this.acts = acts;
        this.elicitations = elicitations;
        this.instanceService = instanceService;
        this.clock = clock;
        this.standing = new TaskStanding(tasks, instances, holdings, acts,
            new TaskSight(() -> visibility));
    }

    // ======================================================================
    // read
    // ======================================================================

    /**
     * The head of a task: as a transition answers it, and its control.
     *
     * <p>The tokens of the tags it carries, read as a page of {@code query}
     * reads them, the task it was curated into and the number of its
     * appendices close the head (D39, D40, D46), and after them the members
     * the reader of the added members returns for it (REA-0029 D10). The
     * reader is offered beside the task its deliveries and the activity of
     * its commission in force, read only if it asks them; the facts of the
     * call are shared between that offer and the delivery in force, so their
     * source is asked at most once by the read (REA-0029 D16 (5)).
     *
     * @throws DispatchException {@code NOT_FOUND} where the scope holds no such task
     */
    @Transactional
    public TaskHeadView task(Actor actor, TaskAddress address, UUID scopeId) {
        Read read = read(actor, address, scopeId);
        Task task = read.task();
        Draft draft = read.draft();
        DefinitionRepository.Declared declared = instanceService.declared(scopeId,
            read.instance());
        EffectiveState state = read.at().state();
        TaskHeadView.Holder holder = holderOf(actor, read.at());
        CallerFactsOnce facts = facts(actor, scopeId, address.instance());
        @Nullable Long activityId = (draft != null ? draft.activityId() : task.activityId())
            .orElse(null);
        TaskDeliveries offered = new TaskDeliveries(
            () -> deliveries(facts, scopeId, task, declared),
            () -> commissioned(declared, activityId));
        Map<String, Object> added = addedReader.task(new PlacedTask(InstanceService.placed(
            scopeId, address.instance(), read.instance()).tenant(), scopeId, address, task.id()),
            offered);
        if (draft != null) {
            return new TaskHeadView(read.view(), draft.title(),
                draft.addressedRole().orElse(null),
                activityName(declared, draft.activityId().orElse(null)),
                task.dueDate().orElse(null), holder, state.lapses(), state.parked(),
                tasks.criteria(scopeId, draft.id()).stream()
                    .map(DraftCriterion::identifier).toList(),
                null, null, draftTexts(scopeId, draft).stream()
                    .map(entry -> new TaskHeadView.TextHead(entry.type(), null)).toList(),
                TaskHeadView.References.NONE, added);
        }
        Written written = written(scopeId, task);
        return new TaskHeadView(read.view(), task.title().orElse(null),
            task.addressedRole().orElse(null),
            activityName(declared, task.activityId().orElse(null)),
            task.dueDate().orElse(null), holder, state.lapses(),
            state.parked(), tasks.commissionCriteria(scopeId, task.id()).stream()
                .map(CommissionCriterion::identifier).toList(),
            bundle(scopeId, task, state),
            deliveryInForce(scopeId, task, state.state())
                .map(act -> deliveryHead(facts, scopeId, act, declared))
                .orElse(null),
            written.heads(), new TaskHeadView.References(
                tags.tokens(scopeId, List.of(task.id())).getOrDefault(task.id(), List.of()),
                curatedIn(actor, scopeId, task), appendices.count(scopeId, task.id())), added);
    }

    /**
     * The complete address of the task a task was curated into, where the
     * caller sees its scope and the task; absent where the task carries no
     * curation, where the caller may not see the scope the address names,
     * whose name the address would tell (C6.5), and where the address names
     * no task the scope holds or one the caller does not see, which answer
     * alike (REA-0029 D12 (1)).
     */
    private @Nullable String curatedIn(Actor actor, UUID scopeId, Task task) {
        return tasks.currentReferences(scopeId, task.id(), ExternalReference.Kind.CURATION)
            .stream()
            .map(ExternalReference::value)
            .filter(address -> directory.findBySlug(scopeOf(address))
                .filter(scope -> seesTarget(actor, scope.scopeId(), address))
                .isPresent())
            .findFirst()
            .orElse(null);
    }

    /**
     * Whether the task a complete address names in the scope given, as a
     * curation recorded it ({@code dispatch://<scope>/<selector>/
     * <number>.<sub>}), is one the scope holds and the caller sees. An
     * address that names no task the scope holds is answered as one the
     * caller does not see, so the head tells neither from the other.
     */
    private boolean seesTarget(Actor actor, UUID scopeId, String address) {
        String path = address.substring(address.indexOf("://") + "://".length());
        String[] parts = path.split("/");
        int dot = parts[2].indexOf('.');
        TaskAddress target = new TaskAddress(new InstanceAddress(parts[0], parts[1],
            Long.parseLong(parts[2].substring(0, dot))),
            Integer.parseInt(parts[2].substring(dot + 1)));
        return tasks.instance(scopeId, target.instance().selector(), target.instance().number())
            .flatMap(instance -> tasks.task(scopeId, instance.id, target.sub()))
            .map(found -> sight().sees(actor, scopeId, target, found.id()))
            .orElse(false);
    }

    /** The scope a complete address names: its part between the scheme and the selector. */
    private static String scopeOf(String address) {
        String path = address.substring(address.indexOf("://") + "://".length());
        int slash = path.indexOf('/');
        return slash < 0 ? path : path.substring(0, slash);
    }

    /**
     * The head of an instance: as an act on it answers it, and its control,
     * and after it the members the reader of the added members returns for it
     * (REA-0029 D10).
     *
     * @throws DispatchException {@code NOT_FOUND} where the scope holds no such instance
     */
    @Transactional
    public InstanceHeadView instance(Actor actor, InstanceAddress address, UUID scopeId) {
        Instance instance = located(scopeId, address);
        InstanceView view = instanceService.standing(actor, address, instance);
        DefinitionRepository.Declared declared = instanceService.declared(scopeId, instance);
        List<InstanceRepository.ReferenceRow> references = instances.currentReferences(scopeId,
            instance.id);
        String trigger = references.stream()
            .filter(row -> ExternalReference.Kind.TRIGGER.wireName().equals(row.kind()))
            .map(InstanceRepository.ReferenceRow::value)
            .findFirst()
            .orElse(null);
        Optional<Act> closing = acts.youngestOnInstance(scopeId, instance.id, CLOSINGS);
        String outcome = closing.flatMap(act -> instances.returnOf(scopeId, act.id()))
            .map(InstanceRepository.ReturnRow::outcomeLabelId)
            .map(label -> labelName(declared, label))
            .orElse(null);
        List<TaskHeadView.TextHead> texts = new ArrayList<>();
        instanceTexts(scopeId, instance, TextPart.INPUT).forEach(entry ->
            texts.add(new TaskHeadView.TextHead(entry.type(), null)));
        instanceTexts(scopeId, instance, TextPart.RETURN).stream()
            .filter(entry -> RETURN.equals(entry.type()))
            .forEach(entry -> texts.add(new TaskHeadView.TextHead(entry.type(), null)));
        return new InstanceHeadView(view, trigger, references.stream()
                .filter(row -> !ExternalReference.Kind.TRIGGER.wireName().equals(row.kind()))
                .map(row -> new InstanceHeadView.Reference(row.kind(), row.value()))
                .toList(),
            valuesInForce(facts(actor, scopeId, address), scopeId, instance, declared), outcome,
            texts,
            addedReader.instance(InstanceService.placed(scopeId, address, instance)));
    }

    /**
     * The values in force of an instance: the single values in the order the
     * projection took their fields up, then the list in force of each field
     * marked many or with members, as a JSON array in the order of its places,
     * an empty list as an empty one, and a record as a JSON object of its
     * members sent by their names (REA-0027 D5, D22). A field never written
     * has none (DEC-0060/C4). Each value, and each list or record as a whole,
     * is answered as the read filter answers it for the facts of the call.
     */
    private List<InstanceHeadView.Value> valuesInForce(CallerFactsOnce facts, UUID scopeId,
                                                       Instance instance,
                                                       DefinitionRepository.Declared declared) {
        List<InstanceHeadView.Value> values = new ArrayList<>();
        instances.valuesInForce(scopeId, instance.id).forEach(row -> {
            ControlField field = field(declared, row.written().controlFieldId());
            values.add(new InstanceHeadView.Value(field.name(), answered(facts, field,
                rendered(row.written().value(), declared)), row.writtenAt(), row.acceptedAt()));
        });
        List<InstanceRepository.ListRow> lists = instances.listsInForce(scopeId, instance.id);
        Map<Long, Object> trees = trees(scopeId,
            lists.stream().map(InstanceRepository.ListRow::list).toList(), declared);
        lists.forEach(row -> {
            ControlField field = field(declared, row.list().controlFieldId());
            values.add(new InstanceHeadView.Value(field.name(), answered(facts, field,
                Objects.requireNonNull(trees.get(row.list().id()),
                    "a list is read back")), row.writtenAt(), row.acceptedAt()));
        });
        return List.copyOf(values);
    }

    /**
     * A control field value, or the whole list of a field marked many, as the
     * read filter answers it for the facts of the call, which are asked of
     * their source here, by the first value a read answers.
     */
    private Object answered(CallerFactsOnce facts, ControlField field, Object value) {
        return Objects.requireNonNull(readFilter.answered(field, facts.get(), value),
            "the read filter answers a value");
    }

    /**
     * The facts of a read, asked of their source when the read first asks
     * the filter, in the scope its address names (REA-0027 D26).
     */
    private CallerFactsOnce facts(Actor actor, UUID scopeId, InstanceAddress address) {
        return new CallerFactsOnce(factsSource, actor, scopeId, address.scope());
    }

    /**
     * The value of each list given, by list, read back as the tree of its
     * field (REA-0027 D7, D22): the elements of every list in one query,
     * each list assembled from its own.
     */
    private Map<Long, Object> trees(UUID scopeId, List<FieldList> lists,
                                    DefinitionRepository.Declared declared) {
        Map<Long, List<FieldListElement>> elements = new LinkedHashMap<>();
        lists.forEach(list -> elements.put(list.id(), new ArrayList<>()));
        instances.elementsOf(scopeId, elements.keySet()).forEach(element -> elements
            .computeIfAbsent(element.fieldListId(), list -> new ArrayList<>()).add(element));
        FieldTree tree = new FieldTree(declared);
        Map<Long, Object> trees = new LinkedHashMap<>();
        for (FieldList list : lists) {
            trees.put(list.id(), tree.read(field(declared, list.controlFieldId()),
                elements.getOrDefault(list.id(), List.of()), value -> rendered(value, declared)));
        }
        return trees;
    }

    // ======================================================================
    // read_text, read_own_text
    // ======================================================================

    /**
     * One part of the texts of a task, for a caller who may read every text.
     *
     * @throws DispatchException {@code NOT_FOUND} where the scope holds no such task
     */
    @Transactional
    public TextView taskText(Actor actor, TaskAddress address, UUID scopeId, TextPart part) {
        Located at = locate(actor, scopeId, address);
        return text(scopeId, address, at, part);
    }

    /**
     * One part of the texts of a task, for its holder while its hold stands,
     * or for the identity that sent its commission (D17, D39).
     *
     * @throws DispatchException {@code NOT_FOUND}; for every other caller
     *         {@code CLAIM_HELD} where another holds the task, {@code
     *         LEASE_LAPSED} where the caller's own lease lapsed, and {@code
     *         CLAIM_REQUIRED} where none holds it, a draft among them
     */
    @Transactional
    public TextView ownTaskText(Actor actor, TaskAddress address, UUID scopeId, TextPart part) {
        Located at = locate(actor, scopeId, address);
        Instant now = clock.instant();
        TaskStanding.Situation situation = standing.situation(scopeId, at.task(), now);
        boolean commissioner = at.draft() == null && tasks.youngestOfKind(scopeId,
                at.task().id(), Act.Kind.SEND.wireName())
            .map(Act::actorSubject)
            .filter(actor.subject()::equals)
            .isPresent();
        if (!commissioner && !situation.heldBy(actor)) {
            throw standing.unheld(actor, scopeId, address, at.task(), situation, now);
        }
        return text(scopeId, address, at, part);
    }

    /**
     * One part of the texts of an instance: its input or its return.
     *
     * @throws DispatchException {@code NOT_FOUND} where the scope holds no such instance
     */
    @Transactional
    public TextView instanceText(InstanceAddress address, UUID scopeId, TextPart part) {
        if (!part.ofAnInstance()) {
            throw new IllegalArgumentException("an instance carries no part " + part.wireName());
        }
        Instance instance = located(scopeId, address);
        return new TextView(address.complete(), part, instanceTexts(scopeId, instance, part), 0);
    }

    // ======================================================================
    // read_free_fields
    // ======================================================================

    /**
     * The documents of free fields of a task: of its commission or its draft,
     * and of the return in force.
     *
     * @throws DispatchException {@code NOT_FOUND} where the scope holds no such task
     */
    @Transactional
    public FreeFieldsView<TaskView> taskFreeFields(Actor actor, TaskAddress address,
                                                   UUID scopeId) {
        Read read = read(actor, address, scopeId);
        Map<String, Map<String, Object>> documents = new LinkedHashMap<>();
        Draft draft = read.draft();
        Optional<Map<String, Object>> commission = draft != null
            ? tasks.freeFields(scopeId, draft.id()).map(DraftFreeFields::document)
            : tasks.youngestOfKind(scopeId, read.task().id(), Act.Kind.SEND.wireName())
                .flatMap(send -> tasks.freeFieldsOf(scopeId, send.id()));
        commission.ifPresent(document -> documents.put("commission", document));
        deliveryInForce(scopeId, read.task(), read.at().state().state())
            .flatMap(delivered -> tasks.freeFieldsOf(scopeId, delivered.id()))
            .ifPresent(document -> documents.put(RETURN, document));
        return new FreeFieldsView<>(read.view(), documents);
    }

    /**
     * The documents of free fields of an instance: of its start, and of the
     * return of its closing.
     *
     * @throws DispatchException {@code NOT_FOUND} where the scope holds no such instance
     */
    @Transactional
    public FreeFieldsView<InstanceView> instanceFreeFields(Actor actor, InstanceAddress address,
                                                           UUID scopeId) {
        Instance instance = located(scopeId, address);
        Map<String, Map<String, Object>> documents = new LinkedHashMap<>();
        acts.youngestOnInstance(scopeId, instance.id, STARTS)
            .flatMap(start -> tasks.freeFieldsOf(scopeId, start.id()))
            .ifPresent(document -> documents.put("start", document));
        acts.youngestOnInstance(scopeId, instance.id, CLOSINGS)
            .flatMap(closing -> tasks.freeFieldsOf(scopeId, closing.id()))
            .ifPresent(document -> documents.put(RETURN, document));
        return new FreeFieldsView<>(instanceService.standing(actor, address, instance),
            documents);
    }

    // ======================================================================
    // read_trace
    // ======================================================================

    /**
     * One page of the acts of an instance (ADR-0049): keyset on the sequence
     * of its acts, with a cursor bound to the scope, the selector, the
     * instance, the sort and the direction.
     *
     * @throws DispatchException {@code NOT_FOUND}, {@code CURSOR_MALFORMED}
     *         or {@code CURSOR_FOREIGN}, naming {@code address} where the
     *         cursor continues another instance
     */
    @Transactional
    public Page<TraceEntryView> trace(Actor actor, InstanceAddress address, UUID scopeId,
                                      PageRequest page) {
        Instance instance = located(scopeId, address);
        PageCursor.Binding binding = PageCursor.Binding.of(scopeId, address.selector(),
            "instance " + address.number(), page);
        PageCursor.Position after = page.after()
            .map(raw -> PageCursor.decode(raw).continuing(binding, List.of("address")))
            .orElse(null);
        if (after != null && after.number() > Integer.MAX_VALUE) {
            // The sequence of an act is a whole number of four bytes: no cursor
            // this listing handed out carries a larger one.
            throw PageCursor.malformed();
        }
        List<Act> shown = new ArrayList<>();
        PageCursor.Position checked = after;
        boolean more = false;
        boolean exhausted = false;
        while (!more && !exhausted) {
            List<Act> read = acts.trace(scopeId, instance.id, page, checked);
            Set<Long> seen = seenTasks(actor, scopeId, address, read);
            for (Act act : read) {
                boolean hidden = act.taskId().filter(task -> !seen.contains(task)).isPresent();
                if (!hidden && shown.size() == page.pageSize()) {
                    more = true;
                    break;
                }
                if (!hidden) {
                    shown.add(act);
                }
                checked = positionOf(act);
            }
            exhausted = read.size() < page.pageSize() + 1;
        }
        List<TraceEntryView> entries = new Trace(actor, scopeId, address, instance, shown)
            .entries();
        Optional<String> next = Optional.empty();
        if (more) {
            // After the last act the page shows, not the last one it checked:
            // a cursor names no act of a task the caller does not see, and the
            // acts left out after the one shown are checked again by the next
            // page (REA-0029 D12 (1)).
            next = Optional.of(new PageCursor(binding, positionOf(shown.get(shown.size() - 1)))
                .encode());
        }
        return new Page<>(entries, next);
    }

    /** The keyset of an act: its sequence and its time. */
    private static PageCursor.Position positionOf(Act act) {
        return new PageCursor.Position(act.sequence(), 0, act.at());
    }

    /**
     * The tasks the caller sees among those the acts of one block of the
     * trace are about, by their surrogates: the part asked once for the block,
     * with each task once in the order its first act was read, and not at all
     * for a block of acts about the instance alone (REA-0029 D12 (1)).
     */
    private Set<Long> seenTasks(Actor actor, UUID scopeId, InstanceAddress address,
                                List<Act> block) {
        Map<Long, TaskAsked> asked = new LinkedHashMap<>();
        for (Act act : block) {
            act.taskId().ifPresent(id -> asked.computeIfAbsent(id, task -> new TaskAsked(
                new TaskAddress(address, tasks.task(scopeId, task).orElseThrow(() ->
                    new IllegalStateException("an act names a task of its instance")).sub()),
                task)));
        }
        return sight().seen(actor, scopeId, List.copyOf(asked.values()));
    }

    /** Whether a caller sees a task, over the part this service carries. */
    private TaskSight sight() {
        return new TaskSight(() -> visibility);
    }

    // ======================================================================
    // Where a task stands
    // ======================================================================

    /**
     * The rows of a task an address names, unlocked, with its draft while it
     * is one.
     *
     * @param draft the task's draft; absent on a task that is no draft
     */
    private record Located(Instance instance, Task task, @Nullable Draft draft) {
    }

    /** A task located, where it stands now, and as a transition answers it to the caller. */
    private record Read(Located located, TaskStanding.Situation at, TaskView view) {

        Instance instance() {
            return located.instance();
        }

        Task task() {
            return located.task();
        }

        @Nullable Draft draft() {
            return located.draft();
        }
    }

    /**
     * The task of an address, unlocked; refused where the scope holds none,
     * and as such where the caller does not see it (REA-0029 D12 (1)).
     */
    private Located locate(Actor actor, UUID scopeId, TaskAddress address) {
        Instance instance = located(scopeId, address.instance());
        Task task = tasks.task(scopeId, instance.id, address.sub()).orElseThrow(ReadService::absent);
        sight().require(actor, scopeId, address, task.id());
        Draft draft = task.draft() ? tasks.draft(scopeId, task.id()).orElse(null) : null;
        return new Located(instance, task, draft);
    }

    /** The instance of an address, unlocked; refused where the scope holds none. */
    private Instance located(UUID scopeId, InstanceAddress address) {
        return tasks.instance(scopeId, address.selector(), address.number())
            .orElseThrow(ReadService::absent);
    }

    /**
     * A task as it stands now, as a transition answers it to the caller (the
     * derivation every call on a task makes), with the token of its draft's
     * last change while it is a draft (D29).
     */
    private Read read(Actor actor, TaskAddress address, UUID scopeId) {
        Located at = locate(actor, scopeId, address);
        Instant now = clock.instant();
        TaskStanding.Situation situation = standing.situation(scopeId, at.task(), now);
        return new Read(at, situation,
            viewed(actor, scopeId, address, at.task(), at.draft(), situation, now));
    }

    /**
     * A task as a call on it answers it, at the instant given: for {@code
     * query}, which lists the tasks it read by its own statement, with the
     * derivation every call on a task makes and the token of a draft's last
     * change while it is one (D29, D40).
     */
    TaskView entry(Actor actor, UUID scopeId, TaskAddress address, Task task, Instant now) {
        Draft draft = task.draft() ? tasks.draft(scopeId, task.id()).orElse(null) : null;
        return viewed(actor, scopeId, address, task, draft,
            standing.situation(scopeId, task, now), now);
    }

    private TaskView viewed(Actor actor, UUID scopeId, TaskAddress address, Task task,
                            @Nullable Draft draft, TaskStanding.Situation situation,
                            Instant now) {
        TaskView view = standing.view(actor, scopeId, address, task, situation, now, null);
        if (draft != null) {
            view = new TaskView(view.id(), view.address(), view.state(), view.resolution(),
                draft.changedAt().toString(), view.open(), view.standing());
        }
        return view;
    }

    /** How the caller stands to the holder: it holds the task, another does, or none does. */
    private static TaskHeadView.Holder holderOf(Actor actor, TaskStanding.Situation at) {
        if (at.heldBy(actor)) {
            return TaskHeadView.Holder.SELF;
        }
        return at.holdStands() ? TaskHeadView.Holder.OTHER : TaskHeadView.Holder.NOBODY;
    }

    /**
     * The control of the bundle a task waits on while it is on hold for a
     * question: the youngest act {@code ask} of the task and its questions.
     */
    private TaskHeadView.@Nullable Bundle bundle(UUID scopeId, Task task, EffectiveState state) {
        if (!Task.ON_HOLD.equals(state.state()) || !TaskCall.QUESTION.equals(state.holdReason())) {
            return null;
        }
        return elicitations.youngestAsk(scopeId, task.id()).map(ask -> {
            List<ElicitationQuestion> questions = elicitations.questions(scopeId, ask.id());
            Map<Long, List<TaskHeadView.Option>> options = elicitations.optionsOf(scopeId,
                    questions.stream().map(ElicitationQuestion::id).toList()).stream()
                .collect(Collectors.groupingBy(ElicitationRepository.OptionRow::questionId,
                    LinkedHashMap::new, Collectors.mapping(
                        row -> new TaskHeadView.Option(row.identifier(), row.label()),
                        Collectors.toList())));
            return new TaskHeadView.Bundle(ask.humanRequired().orElse(false), questions.stream()
                .map(question -> new TaskHeadView.BundleQuestion(question.identifier(),
                    question.selection().wireName(),
                    question.freeTextAdmitted() ? "allowed" : "not_allowed",
                    question.required(), options.getOrDefault(question.id(), List.of())))
                .toList());
        }).orElse(null);
    }

    /**
     * The delivery of a task in force: the one that waits for its judgement
     * on a delivered task, the one its acceptance refers to on a task closed
     * as accepted (data model "Delivery and return"); empty on every other.
     * Read as well by {@code query}, which narrows by its verdict and its label.
     *
     * @param state the task's state as a reader is told it
     */
    Optional<Act> deliveryInForce(UUID scopeId, Task task, String state) {
        if (Task.DELIVERED.equals(state)) {
            return tasks.pendingDelivery(scopeId, task.id());
        }
        if (task.resolution().filter(Task.ACCEPTED::equals).isPresent()) {
            return tasks.youngestOfKind(scopeId, task.id(), Act.Kind.ACCEPT.wireName())
                .flatMap(Act::refersToActId)
                .flatMap(delivered -> acts.find(scopeId, delivered));
        }
        return Optional.empty();
    }

    /**
     * Every delivery of a task, in the order of its acts, as the reader of
     * the added members is offered them: each with whether an act {@code
     * accept} of the task refers to it, and its verdict, its label and its
     * values as {@link #deliveryHead} builds them for the delivery in force,
     * so the read filter answers them alike (REA-0029 D16 (5)).
     */
    private List<TaskDeliveries.Delivery> deliveries(CallerFactsOnce facts, UUID scopeId,
                                                     Task task,
                                                     DefinitionRepository.Declared declared) {
        List<Act> onTask = acts.ofTask(scopeId, task.id());
        Set<Long> accepted = onTask.stream()
            .filter(act -> Act.Kind.ACCEPT.wireName().equals(act.kind()))
            .map(Act::refersToActId)
            .flatMap(Optional::stream)
            .collect(Collectors.toSet());
        return onTask.stream()
            .filter(act -> Act.Kind.DELIVER.wireName().equals(act.kind()))
            .map(act -> {
                TaskHeadView.DeliveryHead head = deliveryHead(facts, scopeId, act, declared);
                return new TaskDeliveries.Delivery(act.id(), accepted.contains(act.id()),
                    head.verdict(), head.outcome(), head.values());
            })
            .toList();
    }

    /**
     * A delivery by its control: its verdict, its label, its reports and its
     * values, each value and each list or record as a whole as the read
     * filter answers it for the facts of the call. Builds the delivery in
     * force the head answers and every delivery the reader of the added
     * members is offered.
     */
    private TaskHeadView.DeliveryHead deliveryHead(CallerFactsOnce facts, UUID scopeId,
                                                   Act delivered,
                                                   DefinitionRepository.Declared declared) {
        Optional<TaskRepository.DeliveryRow> row = tasks.deliveriesOf(scopeId,
            List.of(delivered.id())).stream().findFirst();
        Map<String, Object> values = new LinkedHashMap<>();
        for (FieldValue value : tasks.writtenBy(scopeId, delivered.id())) {
            ControlField field = field(declared, value.controlFieldId());
            values.put(field.name(), answered(facts, field, rendered(value.value(), declared)));
        }
        List<FieldList> lists = instances.listsWrittenBy(scopeId, delivered.id());
        Map<Long, Object> trees = trees(scopeId, lists, declared);
        lists.forEach(list -> {
            ControlField field = field(declared, list.controlFieldId());
            values.put(field.name(), answered(facts, field, Objects.requireNonNull(trees.get(list.id()),
                "a list is read back")));
        });
        return new TaskHeadView.DeliveryHead(
            row.map(TaskRepository.DeliveryRow::verdict).orElse(null),
            row.map(TaskRepository.DeliveryRow::outcomeLabelId)
                .map(label -> labelName(declared, label)).orElse(null),
            tasks.reported(scopeId, delivered.id()).stream()
                .map(report -> new TaskHeadView.Report(report.criterion(), report.status()))
                .toList(),
            values);
    }

    // ======================================================================
    // The texts
    // ======================================================================

    /** One part of the texts of a task, as {@code read_text} answers it. */
    private TextView text(UUID scopeId, TaskAddress address, Located at, TextPart part) {
        Draft draft = at.draft();
        if (part == TextPart.INPUT) {
            return new TextView(address.complete(), part,
                instanceTexts(scopeId, at.instance(), TextPart.INPUT), 0);
        }
        if (draft != null) {
            List<TextView.Entry> entries = part == TextPart.DISPATCH
                ? draftTexts(scopeId, draft) : List.of();
            return new TextView(address.complete(), part, entries, 0);
        }
        Written written = written(scopeId, at.task());
        List<Text> read = switch (part) {
            case DISPATCH -> written.commission(tasks.youngestOfKind(scopeId, at.task().id(),
                Act.Kind.SEND.wireName()).orElse(null));
            case RETURN -> written.returned(deliveryInForce(scopeId, at.task(),
                standing.situation(scopeId, at.task(), clock.instant()).state().state())
                .orElse(null));
            case THREAD -> written.thread();
            case ADDENDA -> written.addenda();
            case INPUT -> throw new IllegalStateException("the input is read above");
        };
        return new TextView(address.complete(), part,
            read.stream().map(text -> text.entry(part == TextPart.THREAD)).toList(),
            written.addendaTo(read));
    }

    /** The texts of a draft: of its commission, then of each criterion in its order. */
    private List<TextView.Entry> draftTexts(UUID scopeId, Draft draft) {
        List<DraftText> texts = tasks.texts(scopeId, draft.id());
        Instant changed = draft.changedAt();
        List<TextView.Entry> entries = new ArrayList<>();
        texts.stream().filter(DraftText::ofTheCommission).findFirst().ifPresent(text ->
            entries.add(new TextView.Entry(DISPATCH, null, text.body(), changed, null, null,
                null)));
        for (DraftCriterion criterion : tasks.criteria(scopeId, draft.id())) {
            texts.stream()
                .filter(text -> text.draftCriterionId().filter(criterion.id()::equals).isPresent())
                .findFirst()
                .ifPresent(text -> entries.add(new TextView.Entry(CRITERION, null, text.body(),
                    changed, criterion.identifier(), null, null)));
        }
        return entries;
    }

    /**
     * The texts of an instance of one part: its input, written by its start,
     * or the return of its closing with its translation basis.
     */
    private List<TextView.Entry> instanceTexts(UUID scopeId, Instance instance, TextPart part) {
        Optional<Act> act = acts.youngestOnInstance(scopeId, instance.id,
            part == TextPart.INPUT ? STARTS : CLOSINGS);
        if (act.isEmpty()) {
            return List.of();
        }
        Act written = act.get();
        List<TextView.Entry> entries = new ArrayList<>();
        for (TaskRepository.ContentRow row : tasks.contentOf(scopeId, List.of(written.id()))) {
            String type = typeOf(row.kind());
            if (type != null) {
                entries.add(new TextView.Entry(type, null, row.body(), written.at(), null, null,
                    null));
            }
        }
        entries.sort(Comparator.comparing(entry -> TRANSLATION_BASIS.equals(entry.type())));
        return entries;
    }

    /** The texts the acts on a task wrote, in content and in the elicitation complex. */
    private Written written(UUID scopeId, Task task) {
        List<Act> onTheTask = acts.ofTask(scopeId, task.id());
        List<Long> ids = onTheTask.stream().map(Act::id).toList();
        return new Written(onTheTask, tasks.contentOf(scopeId, ids),
            elicitations.textsOf(scopeId, ids));
    }

    /**
     * The type of a text of {@code content} as a read names it; absent for a
     * kind the reads name none of.
     */
    private static @Nullable String typeOf(String kind) {
        return switch (kind) {
            case "commission" -> DISPATCH;
            case CRITERION, RETURN, TRANSLATION_BASIS, CRITERION_EVIDENCE, REMARK -> kind;
            case "instance_input" -> INPUT;
            case "instance_return" -> RETURN;
            case "instance_translation_basis" -> TRANSLATION_BASIS;
            default -> null;
        };
    }

    /**
     * One text of a task, as the reads assemble it from its row: where it
     * comes from, the act that wrote it, its type, and what an addendum
     * supplements, with its suffix once that is resolved.
     *
     * @param key         the text's key: its table and its surrogate
     * @param act         the act that wrote it
     * @param type        its type, or for an addendum the type of what it supplements
     * @param body        the text
     * @param criterion   the identifier of its criterion; absent but on a criterion's text
     * @param question    the identifier of its question; absent but on a question's or
     *                    an answer's text
     * @param supplements the key of what an addendum supplements; absent but on one
     * @param suffix      the letter of an addendum; absent but on one
     */
    private record Text(String key, Act act, String type, String body,
                        @Nullable String criterion, @Nullable String question,
                        @Nullable String supplements, @Nullable String suffix) {

        boolean addendum() {
            return supplements != null;
        }

        TextView.Entry entry(boolean inTheThread) {
            return new TextView.Entry(type, suffix, body, act.at(), criterion, question,
                inTheThread ? act.kind() : null);
        }
    }

    /**
     * The texts of a task, in the order of the acts that wrote them, every
     * addendum resolved to the type of what it supplements and to its suffix:
     * a, b and so on per supplemented text, in the order of the acts.
     */
    private static final class Written {

        private final List<Act> onTheTask;
        private final List<Text> texts = new ArrayList<>();

        Written(List<Act> onTheTask, List<TaskRepository.ContentRow> content,
                List<ElicitationRepository.TextRow> elicited) {
            this.onTheTask = onTheTask;
            Map<Long, Act> byId = onTheTask.stream()
                .collect(Collectors.toMap(Act::id, Function.identity()));
            List<Text> raw = new ArrayList<>();
            for (TaskRepository.ContentRow row : content) {
                Text text = fromContent(row, actOf(byId, row.actId()));
                if (text != null) {
                    raw.add(text);
                }
            }
            for (ElicitationRepository.TextRow row : elicited) {
                raw.add(fromElicitation(row, actOf(byId, row.actId())));
            }
            raw.sort(Comparator.comparingInt((Text text) -> text.act().sequence())
                .thenComparing(text -> !DISPATCH.equals(text.type())));
            resolve(raw);
        }

        /** The act a text was read for: one of the task's, by the read that named it. */
        private static Act actOf(Map<Long, Act> byId, long actId) {
            return Objects.requireNonNull(byId.get(actId), "a text is read for an act of its task");
        }

        private static @Nullable Text fromContent(TaskRepository.ContentRow row, Act act) {
            String key = "c" + row.id();
            if (ADDENDUM.equals(row.kind())) {
                String supplements = row.supplementsContent() != null
                    ? "c" + row.supplementsContent() : "a" + row.supplementsAct();
                return new Text(key, act, ANSWER, row.body(), null, null, supplements, null);
            }
            String type = typeOf(row.kind());
            return type == null ? null
                : new Text(key, act, type, row.body(), row.criterion(), null, null, null);
        }

        private static Text fromElicitation(ElicitationRepository.TextRow row, Act act) {
            String key = "e" + row.id();
            if (ADDENDUM.equals(row.kind())) {
                return new Text(key, act, ANSWER, row.body(), null, null,
                    "e" + row.supplements(), null);
            }
            return new Text(key, act, row.kind(), row.body(), null, row.question(), null, null);
        }

        /**
         * Gives every addendum the type, the criterion and the question of
         * what it supplements, and its suffix; an addendum to an act without
         * a text of its own supplements an answer.
         */
        private void resolve(List<Text> raw) {
            Map<String, Text> byKey = new HashMap<>();
            Map<String, Integer> counted = new HashMap<>();
            for (Text text : raw) {
                Text resolved = text;
                String supplements = text.supplements();
                if (supplements != null) {
                    int n = counted.merge(supplements, 1, Integer::sum) - 1;
                    String suffix = String.valueOf((char) ('a' + n));
                    Text target = byKey.get(supplements);
                    resolved = target == null
                        ? new Text(text.key(), text.act(), ANSWER, text.body(), null, null,
                            supplements, suffix)
                        : new Text(text.key(), text.act(), target.type(), text.body(),
                            target.criterion(), target.question(), supplements, suffix);
                }
                byKey.put(resolved.key(), resolved);
                texts.add(resolved);
            }
        }

        /** Every text by its type and suffix, in the order of the acts that wrote them. */
        List<TaskHeadView.TextHead> heads() {
            return texts.stream().map(text -> new TaskHeadView.TextHead(text.type(),
                text.suffix())).toList();
        }

        /** The commission a send wrote: its text, then the text of each criterion. */
        List<Text> commission(@Nullable Act send) {
            if (send == null) {
                return List.of();
            }
            List<Text> written = new ArrayList<>();
            ofTheAct(send, DISPATCH).forEach(written::add);
            ofTheAct(send, CRITERION).forEach(written::add);
            return written;
        }

        /** The return a delivery wrote: its text, its basis, and each evidence. */
        List<Text> returned(@Nullable Act delivered) {
            if (delivered == null) {
                return List.of();
            }
            List<Text> written = new ArrayList<>();
            for (String type : List.of(RETURN, TRANSLATION_BASIS, CRITERION_EVIDENCE)) {
                ofTheAct(delivered, type).forEach(written::add);
            }
            return written;
        }

        /**
         * The thread, in the order of the acts: the question texts of every
         * ask, the answer texts of every answer, the remarks, and the return
         * of every delivery a rework sent back.
         */
        List<Text> thread() {
            Set<Long> reworked = onTheTask.stream()
                .filter(act -> Act.Kind.REWORK.wireName().equals(act.kind()))
                .map(Act::refersToActId)
                .flatMap(Optional::stream)
                .collect(Collectors.toSet());
            return texts.stream()
                .filter(text -> !text.addendum())
                .filter(text -> QUESTION.equals(text.type()) || ANSWER.equals(text.type())
                    || REMARK.equals(text.type())
                    || RETURN.equals(text.type()) && reworked.contains(text.act().id()))
                .toList();
        }

        /** Every addendum, in the order of the acts. */
        List<Text> addenda() {
            return texts.stream().filter(Text::addendum).toList();
        }

        /** How many addenda supplement the texts given. */
        int addendaTo(List<Text> read) {
            Set<String> keys = read.stream().map(Text::key).collect(Collectors.toSet());
            return (int) texts.stream()
                .filter(text -> text.supplements() != null && keys.contains(text.supplements()))
                .count();
        }

        private Stream<Text> ofTheAct(Act act, String type) {
            return texts.stream()
                .filter(text -> !text.addendum() && text.act().id().equals(act.id())
                    && type.equals(text.type()));
        }
    }

    // ======================================================================
    // The trace
    // ======================================================================

    /**
     * The entries of one page of the acts of an instance: each act in the
     * platform's vocabulary, with the control of its kind, read for the page
     * at once, and of an act {@code added_call} the sources the build names
     * for it, asked once for the page (REA-0029 D19 (3)).
     */
    private final class Trace {

        private final Actor actor;
        private final UUID scopeId;
        private final InstanceAddress address;
        private final Instance instance;
        private final List<Act> shown;

        Trace(Actor actor, UUID scopeId, InstanceAddress address, Instance instance,
              List<Act> shown) {
            this.actor = actor;
            this.scopeId = scopeId;
            this.address = address;
            this.instance = instance;
            this.shown = shown;
        }

        List<TraceEntryView> entries() {
            List<Long> ids = shown.stream().map(Act::id).toList();
            Map<Long, Instant> leases = acts.leasesStartedBy(scopeId, ids).stream()
                .collect(Collectors.toMap(ActRepository.LeaseEnd::actId,
                    ActRepository.LeaseEnd::expiresAt, (one, other) -> one));
            Map<Long, TaskRepository.DeliveryRow> delivered = tasks.deliveriesOf(scopeId, ids)
                .stream().collect(Collectors.toMap(TaskRepository.DeliveryRow::actId,
                    Function.identity()));
            List<InstanceRepository.ReferenceAct> references = instances.referencesOf(scopeId,
                instance.id, ids);
            Map<Long, Integer> sequences = acts.byIds(scopeId, shown.stream()
                    .map(Act::refersToActId).flatMap(Optional::stream).distinct().toList())
                .stream().collect(Collectors.toMap(Act::id, Act::sequence));
            Map<Long, String> addresses = new HashMap<>();
            Map<Long, Instant> lapses = lapses();
            DefinitionRepository.Declared declared = delivered.isEmpty() ? null
                : instanceService.declared(scopeId, instance);
            Map<Long, List<TraceEntryView.Source>> sources = sources();
            List<TraceEntryView> entries = new ArrayList<>();
            for (Act act : shown) {
                TaskRepository.DeliveryRow delivery = delivered.get(act.id());
                String outcome = delivery == null ? act.answerOutcome().orElse(null)
                    : Optional.ofNullable(delivery.outcomeLabelId())
                        .map(label -> labelName(Objects.requireNonNull(declared), label))
                        .orElse(null);
                TraceEntryView.Control control = new TraceEntryView.Control(
                    act.holdReason().orElse(null), act.notBefore().orElse(null), outcome,
                    delivery == null ? null : delivery.verdict(), leases.get(act.id()),
                    referenceKind(act, references), lapses.get(act.id()),
                    act.callName().orElse(null), sources.get(act.id()));
                entries.add(new TraceEntryView(act.sequence(), act.kind(),
                    act.taskId().map(task -> addresses.computeIfAbsent(task, this::taskAddress))
                        .orElse(null),
                    act.at(), act.toState(), act.refersToActId().map(sequences::get).orElse(null),
                    act.actorSubject(), act.actorOwnerSubject().orElse(act.actorSubject()),
                    act.permission().orElse(null), act.path().orElse(null), control));
            }
            return entries;
        }

        /**
         * The sources the build names for the acts {@code added_call} of the
         * page, by the act: the build asked once for the page, and not at all
         * for a page without such an act; the tasks the sources name put to
         * the part that decides whether the reader sees a task, once for the
         * page, each task once in the order it is first named, and not at all
         * where no source names one (D12 (1)). A task the reader does not see
         * is left out of its source, whose field and detail stay. An act named
         * with no source carries none.
         *
         * @throws IllegalStateException where a source names a sub-number the
         *                               instance has no task of: a defect of the build
         */
        private Map<Long, List<TraceEntryView.Source>> sources() {
            // An act names a call if and only if it is an added_call
            // (ck_act_call_name_kind of the store).
            List<Act> added = shown.stream().filter(act -> act.callName().isPresent()).toList();
            if (added.isEmpty()) {
                return Map.of();
            }
            Map<Long, List<ValueSource>> named = Objects.requireNonNull(
                addedCalls.sources(scopeId, address, added), "the build answers its sources");
            Map<Integer, TaskAsked> asked = new LinkedHashMap<>();
            added.stream().flatMap(act -> named.getOrDefault(act.id(), List.of()).stream())
                .map(ValueSource::task).filter(Objects::nonNull)
                .forEach(sub -> asked.computeIfAbsent(sub, this::askedOf));
            Set<Long> seen = sight().seen(actor, scopeId, List.copyOf(asked.values()));
            Map<Long, List<TraceEntryView.Source>> sources = new HashMap<>();
            for (Act act : added) {
                List<TraceEntryView.Source> of = named.getOrDefault(act.id(), List.of()).stream()
                    .map(source -> answered(source, asked, seen))
                    .toList();
                if (!of.isEmpty()) {
                    sources.put(act.id(), of);
                }
            }
            return sources;
        }

        /** A source as the entry answers it: its task's address where the reader sees it. */
        private static TraceEntryView.Source answered(ValueSource source,
                                                      Map<Integer, TaskAsked> asked,
                                                      Set<Long> seen) {
            Integer sub = source.task();
            TaskAsked task = sub == null ? null : asked.get(sub);
            String address = task != null && seen.contains(task.id())
                ? task.address().complete() : null;
            return new TraceEntryView.Source(source.field(), address, source.detail());
        }

        /** A task of the instance a source names, by its sub-number, as the visibility is asked it. */
        private TaskAsked askedOf(int sub) {
            Task task = tasks.task(scopeId, instance.id, sub).orElseThrow(() ->
                new IllegalStateException("a source names a task of its instance"));
            return new TaskAsked(new TaskAddress(address, sub), task.id());
        }

        /** The complete address of a task of the instance, by its surrogate. */
        private String taskAddress(long taskId) {
            return tasks.task(scopeId, taskId)
                .map(task -> new TaskAddress(address, task.sub()).complete())
                .orElseThrow(() -> new IllegalStateException("an act names a task of its instance"));
        }

        /** The kind of the reference a {@code refer} set or an {@code unrefer} ended. */
        private static @Nullable String referenceKind(Act act,
                                                      List<InstanceRepository.ReferenceAct> rows) {
            boolean refer = Act.Kind.REFER.wireName().equals(act.kind());
            boolean unrefer = Act.Kind.UNREFER.wireName().equals(act.kind());
            if (!refer && !unrefer) {
                return null;
            }
            return rows.stream()
                .filter(row -> refer ? row.setBy() == act.id()
                    : Objects.equals(row.endedBy(), act.id()))
                .map(InstanceRepository.ReferenceAct::kind)
                .findFirst()
                .orElse(null);
        }

        /**
         * The end of the lease at which the hold each {@code claim} of the
         * page opened lapsed, by the act: derived as every call derives a
         * lapse, from the task's holdings at the instant of the read. A hold
         * an act ended, and one that holds, lapsed at no instant.
         */
        private Map<Long, Instant> lapses() {
            Map<Long, Instant> lapsed = new HashMap<>();
            Instant now = clock.instant();
            Map<Long, TaskStanding.Situation> situations = new HashMap<>();
            for (Act act : shown) {
                if (!Act.Kind.CLAIM.wireName().equals(act.kind()) || act.taskId().isEmpty()) {
                    continue;
                }
                long taskId = act.taskId().get();
                TaskStanding.Situation at = situations.computeIfAbsent(taskId, id ->
                    standing.situation(scopeId, tasks.task(scopeId, id).orElseThrow(), now));
                holdings.openedBy(scopeId, act.id())
                    .filter(holding -> lapsedHolding(holding, at))
                    .flatMap(holding -> holdings.youngestLease(scopeId, holding.id()))
                    .ifPresent(lease -> lapsed.put(act.id(), lease.expiresAt()));
            }
            return lapsed;
        }

        /**
         * Whether a holding lapsed: no act ended it, and it is either older
         * than the youngest open one, which a later claim presupposes, or the
         * youngest and lapsed itself (EffectiveState).
         */
        private static boolean lapsedHolding(Holding holding, TaskStanding.Situation at) {
            if (!holding.open()) {
                return false;
            }
            Holding youngest = at.youngest();
            if (youngest == null || !youngest.id().equals(holding.id())) {
                return true;
            }
            return at.state().youngest() == EffectiveState.Youngest.LAPSED;
        }
    }

    // ======================================================================
    // Names from the version
    // ======================================================================

    /** The name of an activity of the version; absent where the task names none. */
    private static @Nullable String activityName(DefinitionRepository.Declared declared,
                                                 @Nullable Long activityId) {
        if (activityId == null) {
            return null;
        }
        return declared.activities().stream().filter(activity -> activity.id().equals(activityId))
            .map(Activity::name).findFirst().orElse(null);
    }

    /**
     * The activity a commission names, by its name and the version that
     * declares it, as the reader of the added members is offered it; absent
     * where the commission names none.
     */
    private static Optional<TaskDeliveries.Activity> commissioned(
            DefinitionRepository.Declared declared, @Nullable Long activityId) {
        if (activityId == null) {
            return Optional.empty();
        }
        return declared.activities().stream().filter(activity -> activity.id().equals(activityId))
            .findFirst()
            .map(activity -> new TaskDeliveries.Activity(activity.name(),
                declared.version().id()));
    }

    static String labelName(DefinitionRepository.Declared declared, long labelId) {
        return declared.labels().stream().filter(label -> label.id() == labelId)
            .map(OutcomeLabel::label).findFirst()
            .orElseThrow(() -> new IllegalStateException("a label belongs to its version"));
    }

    private static ControlField field(DefinitionRepository.Declared declared, long fieldId) {
        return declared.fields().stream().filter(field -> field.id() == fieldId)
            .findFirst()
            .orElseThrow(() -> new IllegalStateException("a value belongs to a field of its version"));
    }

    /** A datetime as the wire answers it: in UTC, four digits of the year, three of the fraction. */
    private static final DateTimeFormatter DATETIME_FORM =
        DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC);

    /** A time as the wire answers it: three digits of the fraction. */
    private static final DateTimeFormatter TIME_FORM = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");

    /**
     * A value in its field's type, as the wire carries it: true or false, a
     * number as the decimal the store holds, a date as YYYY-MM-DD, a text, a
     * ref or a secret_ref as it was given, the value of the enumeration a
     * choice names, a datetime, a time or a duration in the form of
     * DEC-0060/C13 ({@link #datetimeForm}, {@link #timeForm}, {@link
     * #durationForm}). The one writer of every value the service answers,
     * through REST and MCP, single or in a list, and of {@code added_call}.
     */
    static Object rendered(TypedValue value, DefinitionRepository.Declared declared) {
        if (value.booleanValue() != null) {
            return value.booleanValue();
        }
        if (value.numberValue() != null) {
            return value.numberValue();
        }
        if (value.dateValue() != null) {
            return value.dateValue().toString();
        }
        if (value.textValue() != null) {
            return value.textValue();
        }
        if (value.datetimeValue() != null) {
            return datetimeForm(value.datetimeValue());
        }
        if (value.timeValue() != null) {
            return timeForm(value.timeValue());
        }
        if (value.durationValue() != null) {
            return durationForm(value.durationValue());
        }
        Long choice = Objects.requireNonNull(value.choiceId(), "a value has one typed column");
        return declared.values().stream().filter(entry -> entry.id().equals(choice))
            .map(EnumerationValue::value).findFirst()
            .orElseThrow(() -> new IllegalStateException("a choice names a value of its field"));
    }

    /**
     * A datetime as the wire answers it, {@code YYYY-MM-DDTHH:MM:SS.sssZ}: the
     * instant in UTC, with exactly three digits of the fraction, zeros
     * included (DEC-0060/C6, C13; REA-0026 D29). Whatever offset it was sent
     * with is not kept.
     */
    static String datetimeForm(Instant instant) {
        return DATETIME_FORM.format(instant);
    }

    /** A time as the wire answers it, {@code HH:MM:SS.sss} (DEC-0060/C6, C13; REA-0026 D29). */
    static String timeForm(LocalTime time) {
        return TIME_FORM.format(time);
    }

    /**
     * A duration as the wire answers it, in the normal form of DEC-0060/C13,
     * from its whole milliseconds: the days, then hours below 24, minutes
     * below 60 and seconds below 60, each component that is zero left out, a
     * fraction of the second only where it is not zero and without trailing
     * zeros; {@code PT0S} for zero (REA-0026 D29).
     */
    static String durationForm(long milliseconds) {
        if (milliseconds == 0) {
            return "PT0S";
        }
        long days = milliseconds / 86_400_000L;
        long rest = milliseconds % 86_400_000L;
        long hours = rest / 3_600_000L;
        long minutes = rest % 3_600_000L / 60_000L;
        long seconds = rest % 60_000L / 1_000L;
        long fraction = rest % 1_000L;
        StringBuilder form = new StringBuilder("P");
        if (days > 0) {
            form.append(days).append('D');
        }
        if (rest > 0) {
            form.append('T');
            if (hours > 0) {
                form.append(hours).append('H');
            }
            if (minutes > 0) {
                form.append(minutes).append('M');
            }
            if (seconds > 0 || fraction > 0) {
                form.append(seconds);
                if (fraction > 0) {
                    form.append('.').append(fractionDigits(fraction));
                }
                form.append('S');
            }
        }
        return form.toString();
    }

    /** The digits of a fraction of a second of 1 to 999 milliseconds, without trailing zeros. */
    private static String fractionDigits(long milliseconds) {
        String digits = Long.toString(milliseconds + 1_000L).substring(1);
        int end = digits.length();
        while (digits.charAt(end - 1) == '0') {
            end--;
        }
        return digits.substring(0, end);
    }

    private static DispatchException absent() {
        return new DispatchException(DispatchException.Reason.NOT_FOUND);
    }
}
