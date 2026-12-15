/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.adapter.payload;

import ai.kumbuka.dispatch.domain.InstanceAddress;
import ai.kumbuka.dispatch.domain.PageCursor;
import ai.kumbuka.dispatch.domain.PageRequest;
import ai.kumbuka.dispatch.domain.SortKey;
import ai.kumbuka.dispatch.domain.TaskAddress;
import ai.kumbuka.dispatch.domain.TextPart;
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

import java.util.List;
import java.util.Map;

/**
 * The form check of the reads, {@code read}, {@code read_text}, {@code
 * read_own_text}, {@code read_free_fields}, {@code read_trace} and {@code
 * read_appendices}: their
 * arguments closed against the declaration and read into what the verb
 * surface takes, as {@link CallForm} reads every other call (C1.2).
 *
 * <p>Every refusal here is decided without knowing a scope and answers 400
 * before anything else is read (C1.3), and names declared arguments only,
 * never a value the caller sent (DEC-0043 R18, R19): an address in neither
 * form of an object; the address of an instance where a call reads a task
 * alone, and of a task where it reads an instance alone; a part outside its
 * values, or one an instance does not carry; and the paging arguments of a
 * trace (ADR-0049). A cursor this service did not hand out is refused by the
 * kernel's reading of it, which the edge words.
 */
public final class ReadCallForm {

    private static final String ADDRESS = "address";
    private static final String PART = "part";
    private static final String PAGE_SIZE = "page_size";
    private static final String AFTER = "after";
    private static final String SORT = "sort";
    private static final String DIRECTION = "direction";

    private ReadCallForm() {
    }

    /** The object a read names: a task or an instance. */
    public sealed interface Target permits OnATask, OnAnInstance {

        /** The scope the object is in, by its name. */
        String scope();
    }

    /** A task a read names. */
    public record OnATask(TaskAddress address) implements Target {

        @Override
        public String scope() {
            return address.instance().scope();
        }
    }

    /** An instance a read names. */
    public record OnAnInstance(InstanceAddress address) implements Target {

        @Override
        public String scope() {
            return address.scope();
        }
    }

    /** The arguments of {@code read} or {@code read_free_fields}, read. */
    public record Read(Target target) implements CallForm.InScope {
        @Override
        public String scope() {
            return target.scope();
        }
    }

    /** The arguments of {@code read_text}, read. */
    public record ReadText(Target target, TextPart part) implements CallForm.InScope {
        @Override
        public String scope() {
            return target.scope();
        }
    }

    /** The arguments of {@code read_own_text}, read. */
    public record ReadOwnText(TaskAddress address, TextPart part) implements CallForm.InScope {
        @Override
        public String scope() {
            return address.instance().scope();
        }
    }

    /** The arguments of {@code read_trace}, read. */
    public record ReadTrace(InstanceAddress address, PageRequest page) implements CallForm.InScope {
        @Override
        public String scope() {
            return address.scope();
        }
    }

    /** The arguments of {@code read_appendices}, read. */
    public record ReadAppendices(TaskAddress address, PageRequest page)
            implements CallForm.InScope {
        @Override
        public String scope() {
            return address.instance().scope();
        }
    }

    /**
     * Reads the arguments of {@code read} or {@code read_free_fields}, or
     * refuses their form: an address in neither form.
     */
    public static Read read(ProcessVerb verb, Surface surface, Map<String, Object> given) {
        VerbName call = verb.verbName(surface);
        Map<String, Object> present = CallForm.closed(verb, call, given);
        return new Read(target(verb, call, present));
    }

    /**
     * Reads the arguments of {@code read_text}, or refuses their form: an
     * address in neither form, and a part outside its values or one an
     * instance does not carry.
     */
    public static ReadText readText(Surface surface, Map<String, Object> given) {
        ProcessVerb verb = ProcessVerb.READ_TEXT;
        VerbName call = verb.verbName(surface);
        Map<String, Object> present = CallForm.closed(verb, call, given);
        Target target = target(verb, call, present);
        TextPart part = part(verb, call, present);
        if (target instanceof OnAnInstance && !part.ofAnInstance()) {
            throw new SurfaceException(Refusal.argumentInvalid(call,
                ArgumentPath.of(verb.declared(PART)), Form.PART_OF_AN_INSTANCE));
        }
        return new ReadText(target, part);
    }

    /**
     * Reads the arguments of {@code read_own_text}, or refuses their form: the
     * address of an instance, and an address in neither form; a part outside
     * its values.
     */
    public static ReadOwnText readOwnText(Surface surface, Map<String, Object> given) {
        ProcessVerb verb = ProcessVerb.READ_OWN_TEXT;
        VerbName call = verb.verbName(surface);
        Map<String, Object> present = CallForm.closed(verb, call, given);
        Target target = target(verb, call, present);
        if (!(target instanceof OnATask task)) {
            throw new SurfaceException(Refusal.argumentInvalid(call,
                ArgumentPath.of(verb.declared(ADDRESS)), Form.ADDRESS_OF_AN_INSTANCE));
        }
        return new ReadOwnText(task.address(), part(verb, call, present));
    }

    /**
     * Reads the arguments of {@code read_trace}, or refuses their form: the
     * address of a task, and an address in neither form; a page size that is
     * no whole number from 1 to 200, a cursor that is no string, a sort it
     * does not declare and a direction outside its values (ADR-0049).
     */
    public static ReadTrace readTrace(Surface surface, Map<String, Object> given) {
        ProcessVerb verb = ProcessVerb.READ_TRACE;
        VerbName call = verb.verbName(surface);
        Map<String, Object> present = CallForm.closed(verb, call, given);
        Target target = target(verb, call, present);
        if (!(target instanceof OnAnInstance instance)) {
            throw new SurfaceException(Refusal.argumentInvalid(call,
                ArgumentPath.of(verb.declared(ADDRESS)), Form.ADDRESS_OF_A_TASK));
        }
        Long pageSize = pageSize(verb, call, present.get(PAGE_SIZE));
        String after = CallForm.optionalTop(verb, call, present, AFTER);
        if (after != null) {
            PageCursor.decode(after);
        }
        String sort = declared(verb, call, present, SORT);
        String direction = declared(verb, call, present, DIRECTION);
        return new ReadTrace(instance.address(), PageRequest.of(pageSize, sort,
            direction == null ? null : SortKey.Direction.of(direction), after));
    }

    /**
     * Reads the arguments of {@code read_appendices}, or refuses their form:
     * the address of an instance, and an address in neither form; a page
     * size that is no whole number from 1 to 200, and a cursor that is no
     * string (ADR-0049).
     */
    public static ReadAppendices readAppendices(Surface surface, Map<String, Object> given) {
        ProcessVerb verb = ProcessVerb.READ_APPENDICES;
        VerbName call = verb.verbName(surface);
        Map<String, Object> present = CallForm.closed(verb, call, given);
        Target target = target(verb, call, present);
        if (!(target instanceof OnATask task)) {
            throw new SurfaceException(Refusal.argumentInvalid(call,
                ArgumentPath.of(verb.declared(ADDRESS)), Form.ADDRESS_OF_AN_INSTANCE));
        }
        Long pageSize = pageSize(verb, call, present.get(PAGE_SIZE));
        String after = CallForm.optionalTop(verb, call, present, AFTER);
        if (after != null) {
            PageCursor.decode(after);
        }
        return new ReadAppendices(task.address(), PageRequest.of(pageSize, null, null, after));
    }

    /**
     * The object an address names: a task by the form of a task's address,
     * an instance by the form of an instance's; refused where it is in
     * neither, as an address out of the grammar.
     */
    private static Target target(ProcessVerb verb, VerbName call, Map<String, Object> present) {
        Argument argument = verb.declared(ADDRESS);
        ArgumentPath path = ArgumentPath.of(argument);
        Object value = present.get(ADDRESS);
        if (value == null) {
            throw new SurfaceException(Refusal.argumentMissing(call, path));
        }
        if (!(value instanceof String text)) {
            throw new SurfaceException(Refusal.argumentInvalid(call, path, Form.STRING));
        }
        return AddressParser.taskOf(text).<Target>map(OnATask::new)
            .or(() -> AddressParser.instanceOf(text).map(OnAnInstance::new))
            .orElseThrow(() -> new SurfaceException(Refusal.argumentInvalid(call, path,
                malformed(verb))));
    }

    /** The form an address out of the grammar is refused with, by what the call reads. */
    private static Form malformed(ProcessVerb verb) {
        return switch (verb) {
            case READ_OWN_TEXT, READ_APPENDICES -> Form.ADDRESS;
            case READ_TRACE -> Form.INSTANCE_ADDRESS;
            default -> Form.OBJECT_ADDRESS;
        };
    }

    /** The part a read names: required, and one of its declared values. */
    private static TextPart part(ProcessVerb verb, VerbName call, Map<String, Object> present) {
        Argument argument = verb.declared(PART);
        ArgumentPath path = ArgumentPath.of(argument);
        Object value = present.get(PART);
        if (value == null) {
            throw new SurfaceException(Refusal.argumentMissing(call, path));
        }
        if (!(value instanceof String text)) {
            throw new SurfaceException(Refusal.argumentInvalid(call, path, Form.STRING));
        }
        return TextPart.of(text).filter(part -> argument.valueNames().contains(part.wireName()))
            .orElseThrow(() -> new SurfaceException(Refusal.argumentInvalid(call, path,
                Form.ONE_OF)));
    }

    /**
     * The page size of a trace or a listing: absent where none arrived, otherwise a whole
     * number from 1 to 200; any other value, a fraction or a text among them,
     * is {@code PAGE_SIZE_REJECTED} (ADR-0049).
     */
    static @Nullable Long pageSize(ProcessVerb verb, VerbName call, @Nullable Object value) {
        if (value == null) {
            return null;
        }
        if ((value instanceof Integer || value instanceof Long) && value instanceof Number number
                && number.longValue() >= 1 && number.longValue() <= PageRequest.MAX_PAGE_SIZE) {
            return number.longValue();
        }
        throw new SurfaceException(Refusal.pageSizeRejected(call,
            List.of(ArgumentPath.of(verb.declared(PAGE_SIZE)))));
    }

    /**
     * The value of a sort or a direction: absent where none arrived, otherwise
     * one of its declared values. An undeclared sort is {@code
     * SORT_UNDECLARED}; a direction outside its two values is outside its form.
     */
    private static @Nullable String declared(ProcessVerb verb, VerbName call,
                                             Map<String, Object> present, String name) {
        String value = CallForm.optionalTop(verb, call, present, name);
        Argument argument = verb.declared(name);
        if (value == null || argument.valueNames().contains(value)) {
            return value;
        }
        ArgumentPath path = ArgumentPath.of(argument);
        throw new SurfaceException(SORT.equals(name)
            ? Refusal.sortUndeclared(call, List.of(path))
            : Refusal.argumentInvalid(call, path, Form.ONE_OF));
    }
}
