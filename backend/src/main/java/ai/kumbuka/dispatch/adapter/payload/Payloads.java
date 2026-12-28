/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.adapter.payload;

import ai.kumbuka.dispatch.domain.Appended;
import ai.kumbuka.dispatch.domain.AppendixView;
import ai.kumbuka.dispatch.domain.DefinitionView;
import ai.kumbuka.dispatch.domain.FreeFieldsView;
import ai.kumbuka.dispatch.domain.InstanceHeadView;
import ai.kumbuka.dispatch.domain.InstanceView;
import ai.kumbuka.dispatch.domain.Listing;
import ai.kumbuka.dispatch.domain.Page;
import ai.kumbuka.dispatch.domain.TaskHeadView;
import ai.kumbuka.dispatch.domain.TaskView;
import ai.kumbuka.dispatch.domain.TextView;
import ai.kumbuka.dispatch.domain.TraceEntryView;
import ai.kumbuka.dispatch.surface.NextList;
import ai.kumbuka.dispatch.surface.Refusal;
import ai.kumbuka.dispatch.surface.Surface;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.IntStream;

/**
 * Every answer and every refusal of the verb surface, as the record both
 * surfaces put on the wire (C7.1).
 *
 * <p>The answers of the calls are built here as each call is bound to the
 * kernel of the store line: {@code read_definition} answers a version, every
 * act on an instance answers the instance, a call on a task answers the task,
 * and {@code delete} the address the draft had. {@code read} answers the head
 * of a task or an instance, {@code read_free_fields} its documents in the same
 * form, {@code read_text} and {@code read_own_text} one part of its texts, and
 * {@code read_trace} one page of the acts of an instance, which carries no
 * text of a task or of a caller: the one text in it is the {@code detail} of
 * a source under {@code value_sources}, formed by the part of the edition (1
 * to 200 characters without a control character), and only where the part
 * names sources (REA-0029 D19 (3)); {@code appendix_attach} answers the task
 * with the ordinal of its appendix, and {@code read_appendices} one page of
 * the appendices of a task, each with its title and body. No answer but the trace's and the
 * appendices' names the identity of an actor, and those name the subjects of
 * the acts (D13, D17, D46).
 */
public final class Payloads {

    private Payloads() {
    }

    /**
     * A refusal, in the envelope both surfaces answer it with (C8.4). A stale
     * conflict token carries the object's fields as the caller's read would
     * answer them (DEC-0041).
     */
    public static RefusalPayload refusal(Refusal refusal) {
        Refusal.Data data = refusal.data();
        if (data == null) {
            return new RefusalPayload(refusal.code().name(), refusal.message(), null);
        }
        List<NextStepPayload> next = data.next() == null ? null : next(data.next());
        return new RefusalPayload(refusal.code().name(), refusal.message(),
            new RefusalDataPayload(data.attempted(), data.address(), data.state(), data.current(), next,
                data.waitingFor(), data.offenders(), data.accepts(), data.children(),
                data.confirmation(), data.conflictToken(), data.service(), data.reference()));
    }

    /** The calls open to a caller, each with the sentence that says what it does. */
    public static List<NextStepPayload> next(List<NextList.Step> steps) {
        return steps.stream().map(step -> new NextStepPayload(step.call(), step.does())).toList();
    }

    /**
     * A definition version, as {@code read_definition} answers it and {@code
     * define} and {@code activate} answer the version they wrote.
     */
    public static DefinitionPayload definition(DefinitionView view) {
        return new DefinitionPayload(new DefinitionFieldsPayload(view.selector(), view.version(),
            view.state(), view.verdictRequired(), view.outcomeRequired(), view.outcomeLabels(),
            IntStream.range(0, view.schema().size())
                .mapToObj(entry -> {
                    DefinitionView.SchemaField field = view.schema().get(entry);
                    return new SchemaFieldPayload(field.name(), field.type(),
                        field.enumeration(), field.many(), field.parent(),
                        view.addedAt(entry));
                })
                .toList(),
            enumerations(view.enumerations()),
            IntStream.range(0, view.activities().size())
                .mapToObj(entry -> {
                    DefinitionView.ActivityEntry activity = view.activities().get(entry);
                    return new ActivityPayload(activity.name(), activity.verdictRequired(),
                        activity.outcomeRequired(), activity.criteriaRequired(),
                        activity.outcomeLabels(), contract(activity.resultContract()),
                        activity.inputKind(), activity.mayAsk(), view.addedAtActivity(entry));
                })
                .toList(),
            contract(view.startContract()),
            enumerations(view.systemEnumerations())));
    }

    /**
     * An instance, as every act on it answers it, with the calls open to the
     * caller named on the surface the caller came through (C6.2).
     */
    public static InstancePayload instance(InstanceView view, Surface surface) {
        return new InstancePayload(view.address().complete(), view.fields(),
            view.conflictToken(), next(NextList.of(view, surface)));
    }

    /**
     * A task, as {@code create}, {@code update}, {@code send} and the calls
     * that hold it answer it, with the calls open to the caller named on the
     * surface the caller came through (C6.2), what it waits for where none is
     * open, and the receipt a claim handed out (C6.3).
     */
    public static TaskPayload task(TaskView view, Surface surface) {
        return new TaskPayload(view.address().complete(), view.fields(), view.conflictToken(),
            next(NextList.ofTask(view.open(), surface)), NextList.waitingFor(view),
            view.standing().receipt());
    }

    /**
     * A task as {@code appendix_attach} answers it: as every call on a task
     * answers it, and the ordinal of the appendix appended (D46).
     */
    public static TaskPayload appended(Appended appended, Surface surface) {
        TaskView view = appended.task();
        return new TaskPayload(view.address().complete(), view.fields(), view.conflictToken(),
            next(NextList.ofTask(view.open(), surface)), NextList.waitingFor(view),
            view.standing().receipt(), appended.ordinal());
    }

    /** The address a deleted draft had, as {@code delete} answers it. */
    public static AddressPayload deleted(TaskView view) {
        return new AddressPayload(view.address().complete());
    }

    /** The head of a task, as {@code read} answers it (D39). */
    public static HeadPayload head(TaskHeadView head, Surface surface) {
        return task(head.view(), head.fields(), surface);
    }

    /** The head of an instance, as {@code read} answers it (D39). */
    public static HeadPayload head(InstanceHeadView head, Surface surface) {
        return instance(head.view(), head.fields(), surface);
    }

    /** The documents of free fields of a task, as {@code read_free_fields} answers them. */
    public static HeadPayload taskFreeFields(FreeFieldsView<TaskView> read, Surface surface) {
        return task(read.object(), read.fields(), surface);
    }

    /** The documents of free fields of an instance, as {@code read_free_fields} answers them. */
    public static HeadPayload instanceFreeFields(FreeFieldsView<InstanceView> read,
                                                 Surface surface) {
        return instance(read.object(), read.fields(), surface);
    }

    /** One part of the texts of an object, as {@code read_text} and {@code read_own_text} answer it. */
    public static TextPayload text(TextView read) {
        return new TextPayload(read.address(), read.part().wireName(), read.entries().stream()
            .map(entry -> new TextEntryPayload(entry.type(), entry.suffix(), entry.text(),
                entry.createdAt(), entry.criterion(), entry.question(), entry.act()))
            .toList(), read.addenda());
    }

    /** One page of the acts of an instance, as {@code read_trace} answers it (C9.2). */
    public static TracePayload trace(Page<TraceEntryView> page) {
        return new TracePayload(page.objects().stream().map(Payloads::traceEntry).toList(),
            page.nextCursor().orElse(null));
    }

    /** One page of the appendices of a task, as {@code read_appendices} answers it (C9.2). */
    public static AppendicesPayload appendices(Page<AppendixView> page) {
        return new AppendicesPayload(page.objects().stream()
            .map(entry -> new AppendixPayload(entry.ordinal(), entry.title(), entry.body(),
                entry.mediaType(), entry.at(), entry.actor()))
            .toList(), page.nextCursor().orElse(null));
    }

    /**
     * One page of {@code query} (C9.2): each object as a call on it answers
     * it, with the calls open to the caller named on its surface (C6.1, C6.2).
     */
    public static ListingPayload listing(Page<Listing.Entry> page, Surface surface) {
        return new ListingPayload(page.objects().stream()
            .map(entry -> entry(entry, surface))
            .toList(), page.nextCursor().orElse(null));
    }

    private static HeadPayload entry(Listing.Entry entry, Surface surface) {
        TaskView task = entry.task();
        return task != null ? task(task, entry.fields(), surface)
            : instance(Objects.requireNonNull(entry.instance()), entry.fields(), surface);
    }

    private static TraceEntryPayload traceEntry(TraceEntryView entry) {
        TraceEntryView.Control control = entry.control();
        return new TraceEntryPayload(entry.sequence(), entry.kind(), entry.task(), entry.at(),
            entry.toState(), entry.refersTo(), entry.actor(), entry.owner(), entry.permission(),
            entry.path(), control.holdReason(), control.notBefore(), control.outcome(),
            control.verdict(), control.leaseExpiresAt(), control.referenceKind(),
            control.lapsedAt(), control.callName(), sources(control.valueSources()));
    }

    /** The sources of an {@code added_call}; absent where the build names none. */
    private static @Nullable List<TraceEntryPayload.Source> sources(
            @Nullable List<TraceEntryView.Source> sources) {
        return sources == null ? null : sources.stream()
            .map(source -> new TraceEntryPayload.Source(source.field(), source.task(),
                source.detail()))
            .toList();
    }

    /**
     * A task under the fields a read answers, with the calls open to the
     * caller named on its surface and what the task waits for where none is.
     */
    private static HeadPayload task(TaskView view, Map<String, Object> fields, Surface surface) {
        return new HeadPayload(view.address().complete(), fields, view.conflictToken(),
            next(NextList.ofTask(view.open(), surface)), NextList.waitingFor(view));
    }

    /**
     * An instance under the fields a read answers, with the calls open to the
     * caller named on its surface and what it waits for where none is.
     */
    private static HeadPayload instance(InstanceView view, Map<String, Object> fields,
                                        Surface surface) {
        List<NextList.Step> next = NextList.of(view, surface);
        return new HeadPayload(view.address().complete(), fields, view.conflictToken(),
            next(next), NextList.waitingFor(view, next));
    }

    private static List<EnumerationPayload> enumerations(List<DefinitionView.NamedValues> named) {
        return named.stream().map(e -> new EnumerationPayload(e.name(), e.values())).toList();
    }

    private static List<ContractFieldPayload> contract(List<DefinitionView.ContractEntry> rows) {
        return rows.stream().map(row -> new ContractFieldPayload(row.field(), row.required()))
            .toList();
    }
}
