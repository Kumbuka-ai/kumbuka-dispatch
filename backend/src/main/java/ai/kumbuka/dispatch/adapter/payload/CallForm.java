/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.adapter.payload;

import ai.kumbuka.dispatch.domain.DeliveryService;
import ai.kumbuka.dispatch.domain.ExternalReference;
import ai.kumbuka.dispatch.domain.HoldingService;
import ai.kumbuka.dispatch.domain.IdempotencyKey;
import ai.kumbuka.dispatch.domain.InstanceAddress;
import ai.kumbuka.dispatch.domain.InstanceService;
import ai.kumbuka.dispatch.domain.Reply;
import ai.kumbuka.dispatch.domain.TaskAddress;
import ai.kumbuka.dispatch.domain.TaskService;
import ai.kumbuka.dispatch.domain.TransitionService;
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

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * The form check of a call: its arguments closed against the declaration and
 * read into what the verb surface takes (C1.2).
 *
 * <p>Once for both adapters, which hand over the call's arguments as one map:
 * the assistant surface its tool arguments, the REST surface the path, the
 * query, the body and the {@code If-Match} header of the request. Every
 * refusal here is decided without knowing a scope and answers 400 before
 * anything else is read (C1.3): an argument the call does not declare, at the
 * top or under {@code fields}, a required one missing, a value outside its
 * form, and a scope, a selector or an address outside the address grammar. A
 * refusal names declared arguments only, never a value or a name the caller
 * sent (DEC-0043 R18, R19). What the version of an instance declares -- its
 * start contract, its outcome labels -- is checked by the kernel, once the
 * scope is resolved.
 *
 * <p>JSON {@code null} is an argument not sent, at every name and every depth
 * (DEC-0043 R17, C7.4).
 */
public final class CallForm {

    private static final String SCOPE = "scope";
    private static final String SELECTOR = "selector";
    private static final String VERSION = "version";
    private static final String ADDRESS = "address";
    private static final String PARENT = "parent";
    private static final String CLEAR = "clear";
    private static final String CONFLICT_TOKEN = "conflict_token";
    private static final String IDEMPOTENCY_KEY = "idempotency_key";
    private static final String TITLE = "title";
    private static final String ACTIVITY = "activity";
    private static final String CONCERNS = "concerns";
    private static final String CRITERIA = "criteria";
    private static final String FREE_FIELDS = "free_fields";
    private static final String TEXT = "text";
    private static final String TRIGGER = "trigger";
    private static final String REFERENCES = "references";
    private static final String RECEIPT = "receipt";
    private static final String DURATION = "duration";
    private static final String REMARK = "remark";
    private static final String NOT_BEFORE = "not_before";
    private static final String QUESTIONS = "questions";
    private static final String HUMAN_REQUIRED = "human_required";
    private static final String OUTCOME = "outcome";
    private static final String ANSWERS = "answers";
    private static final String VERDICT = "verdict";
    private static final String TRANSLATION_BASIS = "translation_basis";
    private static final String VALUES = "values";

    /** The first instant the store keeps, as an instant a call names is bounded. */
    private static final Instant FIRST_INSTANT = Instant.parse("0001-01-01T00:00:00Z");

    /** The first instant past what the store keeps. */
    private static final Instant BOUND_INSTANT = Instant.parse("+294276-01-01T00:00:00Z");

    /** An idempotency key: 1 to 255 printable ASCII characters, from the space to the tilde. */
    private static final Pattern KEY_FORM = Pattern.compile("[\\x20-\\x7E]{1,255}");

    /** A role a task is addressed to, as the store's check holds it (D16, V4). */
    private static final Pattern ROLE = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._-]{0,127}");

    private CallForm() {
    }

    /**
     * The arguments of {@code read_definition}, read.
     *
     * @param version the number of the version; absent for the active one
     */
    public record ReadDefinition(String scope, String selector, @Nullable Integer version) {
    }

    /** The arguments of {@code start}, read: where, and what the start hands in. */
    public record Start(String scope, String selector, InstanceService.Start start) {
    }

    /** The arguments of {@code conclude} or {@code instance_withdraw}, read. */
    public record Close(ProcessVerb verb, InstanceAddress address,
                        InstanceService.Closing closing) {
    }

    /** The arguments of {@code reference_attach} or {@code reference_detach}, read. */
    public record Refer(InstanceAddress address, ExternalReference.Kind kind, String value) {
    }

    /** The arguments of {@code create}, read: where, and what the create hands in. */
    public record Create(String scope, String selector, TaskService.Create create) {
    }

    /** The arguments of {@code update}, read. */
    public record Update(TaskAddress address, TaskService.Update update) {
    }

    /**
     * The arguments of {@code delete} or {@code send}, read.
     *
     * @param conflictToken the token of the caller's last answer; absent where
     *                      none arrived, which the kernel refuses
     */
    public record OnADraft(TaskAddress address, @Nullable String conflictToken) {
    }

    /** The arguments of {@code claim}, read. */
    public record Claim(TaskAddress address, HoldingService.Claim claim) {
    }

    /** The arguments of {@code renew}, read. */
    public record Renew(TaskAddress address, HoldingService.Renew renew) {
    }

    /** The arguments of {@code release}, read. */
    public record Release(TaskAddress address, HoldingService.Release release) {
    }

    /** The arguments of {@code defer}, read. */
    public record Defer(TaskAddress address, HoldingService.Defer defer) {
    }

    /** The arguments of {@code hold}, read. */
    public record Hold(TaskAddress address, TransitionService.Hold hold) {
    }

    /** The arguments of {@code resume}, read. */
    public record Resume(TaskAddress address, TransitionService.Resume resume) {
    }

    /** The arguments of {@code fail}, read. */
    public record Fail(TaskAddress address, TransitionService.Fail fail) {
    }

    /** The arguments of {@code reject}, read. */
    public record Reject(TaskAddress address, TransitionService.Reject reject) {
    }

    /** The arguments of {@code withdraw} of a task, read. */
    public record Withdraw(TaskAddress address, TransitionService.Withdraw withdraw) {
    }

    /** The arguments of {@code ask}, read. */
    public record Ask(TaskAddress address, TransitionService.Ask ask) {
    }

    /**
     * Reads the arguments of {@code ask}, or refuses their form: a mark that
     * is no flag, and every departure of the bundle from D25 and D34, which
     * {@link BundleForm} decides.
     */
    public static Ask ask(Surface surface, Map<String, Object> given) {
        ProcessVerb verb = ProcessVerb.ASK;
        VerbName call = VerbName.of(verb, surface);
        Map<String, Object> present = closed(verb, call, given);
        TaskAddress address = task(verb, call, present);
        String receipt = receipt(verb, call, present);
        String conflictToken = optionalTop(verb, call, present, CONFLICT_TOKEN);
        Fields fields = fields(verb, call, present);
        boolean humanRequired = fields.flag(HUMAN_REQUIRED);
        return new Ask(address, new TransitionService.Ask(receipt, conflictToken, humanRequired,
            BundleForm.questions(call, verb.declaredField(QUESTIONS),
                fields.members().get(QUESTIONS))));
    }

    /** The arguments of {@code answer}, read. */
    public record Answer(TaskAddress address, TransitionService.Answer answer) {
    }

    /**
     * Reads the arguments of {@code answer}, or refuses their form: an outcome
     * missing or outside its set, and every departure of the answer from the
     * form of D36, which {@link AnswerForm} decides; its rules against the
     * bundle are decided by the kernel under the task's lock, once the state
     * and the token let the call through.
     */
    public static Answer answer(Surface surface, Map<String, Object> given) {
        ProcessVerb verb = ProcessVerb.ANSWER;
        VerbName call = VerbName.of(verb, surface);
        Map<String, Object> present = closed(verb, call, given);
        TaskAddress address = task(verb, call, present);
        String conflictToken = optionalTop(verb, call, present, CONFLICT_TOKEN);
        Fields fields = fields(verb, call, present);
        Reply.Outcome outcome = Reply.Outcome.valueOf(
            fields.oneOf(OUTCOME).toUpperCase(Locale.ROOT));
        return new Answer(address, new TransitionService.Answer(conflictToken,
            AnswerForm.read(call, verb.declaredField(ANSWERS),
                ProcessVerb.ASK.declaredField(QUESTIONS), outcome,
                fields.members().get(ANSWERS))));
    }

    /** The arguments of {@code deliver}, read. */
    public record Deliver(TaskAddress address, DeliveryService.Deliver deliver) {
    }

    /**
     * Reads the arguments of {@code deliver}, or refuses their form: a text or
     * a translation basis without a character, a verdict outside its set, a
     * value or free fields that are no object, and every departure of the
     * reports on criteria from their form, which {@link DeliveryForm} decides;
     * the rules of the return against the result contract and of the reports
     * against the commission are decided by the kernel under the task's lock,
     * once the state, the holder and the token let the call through.
     */
    public static Deliver deliver(Surface surface, Map<String, Object> given) {
        ProcessVerb verb = ProcessVerb.DELIVER;
        VerbName call = VerbName.of(verb, surface);
        Map<String, Object> present = closed(verb, call, given);
        TaskAddress address = task(verb, call, present);
        String receipt = receipt(verb, call, present);
        String conflictToken = optionalTop(verb, call, present, CONFLICT_TOKEN);
        Fields fields = fields(verb, call, present);
        String text = fields.filled(TEXT);
        String verdict = fields.optionalOneOf(VERDICT);
        String outcome = fields.optionalText(OUTCOME);
        String translationBasis = fields.optionalFilled(TRANSLATION_BASIS);
        DeliveryForm criteria = DeliveryForm.read(call, verb.declaredField(CRITERIA),
            ProcessVerb.CREATE.declaredField(CRITERIA), fields.members().get(CRITERIA));
        return new Deliver(address, new DeliveryService.Deliver(receipt, conflictToken,
            new DeliveryService.Returned(text, verdict, outcome, translationBasis, criteria,
                fields.object(VALUES), fields.optionalObject(FREE_FIELDS))));
    }

    /** The arguments of {@code rework}, read. */
    public record Rework(TaskAddress address, DeliveryService.Rework rework) {
    }

    /** Reads the arguments of {@code rework}, or refuses their form: its remark is required. */
    public static Rework rework(Surface surface, Map<String, Object> given) {
        ProcessVerb verb = ProcessVerb.REWORK;
        VerbName call = VerbName.of(verb, surface);
        Map<String, Object> present = closed(verb, call, given);
        TaskAddress address = task(verb, call, present);
        String conflictToken = optionalTop(verb, call, present, CONFLICT_TOKEN);
        return new Rework(address, new DeliveryService.Rework(conflictToken,
            fields(verb, call, present).text(REMARK)));
    }

    /** The arguments of {@code accept}, read. */
    public record Accept(TaskAddress address, DeliveryService.Accept accept) {
    }

    /** Reads the arguments of {@code accept}, or refuses their form: its address and its token. */
    public static Accept accept(Surface surface, Map<String, Object> given) {
        ProcessVerb verb = ProcessVerb.ACCEPT;
        VerbName call = VerbName.of(verb, surface);
        Map<String, Object> present = closed(verb, call, given);
        TaskAddress address = task(verb, call, present);
        return new Accept(address, new DeliveryService.Accept(
            optionalTop(verb, call, present, CONFLICT_TOKEN)));
    }

    /** Reads the arguments of {@code hold}, or refuses their form: a reason outside its set. */
    public static Hold hold(Surface surface, Map<String, Object> given) {
        ProcessVerb verb = ProcessVerb.HOLD;
        VerbName call = VerbName.of(verb, surface);
        Map<String, Object> present = closed(verb, call, given);
        TaskAddress address = task(verb, call, present);
        String receipt = receipt(verb, call, present);
        String conflictToken = optionalTop(verb, call, present, CONFLICT_TOKEN);
        Fields fields = fields(verb, call, present);
        return new Hold(address, new TransitionService.Hold(receipt, conflictToken,
            fields.oneOf("reason"), fields.optionalText(REMARK)));
    }

    /**
     * Reads the arguments of {@code resume}, or refuses their form: a duration
     * that is no positive ISO-8601 duration.
     */
    public static Resume resume(Surface surface, Map<String, Object> given) {
        ProcessVerb verb = ProcessVerb.RESUME;
        VerbName call = VerbName.of(verb, surface);
        Map<String, Object> present = closed(verb, call, given);
        TaskAddress address = task(verb, call, present);
        String receipt = receipt(verb, call, present);
        return new Resume(address, new TransitionService.Resume(receipt,
            optionalTop(verb, call, present, CONFLICT_TOKEN), duration(verb, call, present)));
    }

    /** Reads the arguments of {@code fail}, or refuses their form: its remark is required. */
    public static Fail fail(Surface surface, Map<String, Object> given) {
        ProcessVerb verb = ProcessVerb.FAIL;
        VerbName call = VerbName.of(verb, surface);
        Map<String, Object> present = closed(verb, call, given);
        TaskAddress address = task(verb, call, present);
        String receipt = receipt(verb, call, present);
        String conflictToken = optionalTop(verb, call, present, CONFLICT_TOKEN);
        return new Fail(address, new TransitionService.Fail(receipt, conflictToken,
            fields(verb, call, present).text(REMARK)));
    }

    /** Reads the arguments of {@code reject}, or refuses their form: its remark is required. */
    public static Reject reject(Surface surface, Map<String, Object> given) {
        ProcessVerb verb = ProcessVerb.REJECT;
        VerbName call = VerbName.of(verb, surface);
        Map<String, Object> present = closed(verb, call, given);
        TaskAddress address = task(verb, call, present);
        String conflictToken = optionalTop(verb, call, present, CONFLICT_TOKEN);
        return new Reject(address, new TransitionService.Reject(conflictToken,
            fields(verb, call, present).text(REMARK)));
    }

    /** Reads the arguments of {@code withdraw} of a task, or refuses their form. */
    public static Withdraw withdraw(Surface surface, Map<String, Object> given) {
        ProcessVerb verb = ProcessVerb.WITHDRAW;
        VerbName call = VerbName.of(verb, surface);
        Map<String, Object> present = closed(verb, call, given);
        TaskAddress address = task(verb, call, present);
        String conflictToken = optionalTop(verb, call, present, CONFLICT_TOKEN);
        return new Withdraw(address, new TransitionService.Withdraw(conflictToken,
            fields(verb, call, present).optionalText(REMARK)));
    }

    /**
     * Reads the arguments of {@code claim}, or refuses their form: a duration
     * that is no positive ISO-8601 duration, and the form of the idempotency key.
     */
    public static Claim claim(Surface surface, Map<String, Object> given) {
        ProcessVerb verb = ProcessVerb.CLAIM;
        VerbName call = VerbName.of(verb, surface);
        Map<String, Object> present = closed(verb, call, given);
        TaskAddress address = task(verb, call, present);
        Duration duration = duration(verb, call, present);
        return new Claim(address, new HoldingService.Claim(duration,
            IdempotencyKey.of(idempotencyKey(verb, call, present))));
    }

    /** Reads the arguments of {@code renew}, or refuses their form. */
    public static Renew renew(Surface surface, Map<String, Object> given) {
        ProcessVerb verb = ProcessVerb.RENEW;
        VerbName call = VerbName.of(verb, surface);
        Map<String, Object> present = closed(verb, call, given);
        TaskAddress address = task(verb, call, present);
        String receipt = receipt(verb, call, present);
        return new Renew(address, new HoldingService.Renew(receipt,
            optionalTop(verb, call, present, CONFLICT_TOKEN), duration(verb, call, present)));
    }

    /** Reads the arguments of {@code release}, or refuses their form. */
    public static Release release(Surface surface, Map<String, Object> given) {
        ProcessVerb verb = ProcessVerb.RELEASE;
        VerbName call = VerbName.of(verb, surface);
        Map<String, Object> present = closed(verb, call, given);
        TaskAddress address = task(verb, call, present);
        String receipt = receipt(verb, call, present);
        Fields fields = fields(verb, call, present);
        return new Release(address, new HoldingService.Release(receipt,
            fields.optionalText(REMARK)));
    }

    /**
     * Reads the arguments of {@code defer}, or refuses their form: an instant
     * that is no ISO-8601 instant with its offset, or one outside what the
     * store keeps.
     */
    public static Defer defer(Surface surface, Map<String, Object> given) {
        ProcessVerb verb = ProcessVerb.DEFER;
        VerbName call = VerbName.of(verb, surface);
        Map<String, Object> present = closed(verb, call, given);
        TaskAddress address = task(verb, call, present);
        String receipt = receipt(verb, call, present);
        String conflictToken = optionalTop(verb, call, present, CONFLICT_TOKEN);
        Fields fields = fields(verb, call, present);
        return new Defer(address, new HoldingService.Defer(receipt, conflictToken,
            fields.instant(NOT_BEFORE), fields.optionalText(REMARK)));
    }

    /** Reads the arguments of {@code read_definition}, or refuses their form. */
    public static ReadDefinition readDefinition(Surface surface, Map<String, Object> given) {
        ProcessVerb verb = ProcessVerb.READ_DEFINITION;
        VerbName call = VerbName.of(verb, surface);
        Map<String, Object> present = closed(verb, call, given);
        String scope = name(verb, call, present, SCOPE, Form.SCOPE, AddressParser::scopeOf);
        String selector = name(verb, call, present, SELECTOR, Form.SELECTOR,
            AddressParser::selectorOf);
        return new ReadDefinition(scope, selector,
            ordinal(verb, call, present.get(VERSION)).orElse(null));
    }

    /** Reads the arguments of {@code start}, or refuses their form. */
    public static Start start(Surface surface, Map<String, Object> given) {
        ProcessVerb verb = ProcessVerb.START;
        VerbName call = VerbName.of(verb, surface);
        Map<String, Object> present = closed(verb, call, given);
        String scope = name(verb, call, present, SCOPE, Form.SCOPE, AddressParser::scopeOf);
        String selector = name(verb, call, present, SELECTOR, Form.SELECTOR,
            AddressParser::selectorOf);
        Fields fields = fields(verb, call, present);
        return new Start(scope, selector, new InstanceService.Start(
            fields.text(TITLE), fields.optionalText("input"), fields.optionalText(TRIGGER),
            fields.list("items"), fields.list(REFERENCES), fields.object("values")));
    }

    /** Reads the arguments of {@code conclude} or {@code instance_withdraw}, or refuses their form. */
    public static Close close(ProcessVerb verb, Surface surface, Map<String, Object> given) {
        VerbName call = VerbName.of(verb, surface);
        Map<String, Object> present = closed(verb, call, given);
        InstanceAddress address = address(verb, call, present);
        Fields fields = fields(verb, call, present);
        return new Close(verb, address, new InstanceService.Closing(
            optionalTop(verb, call, present, CONFLICT_TOKEN),
            optionalTop(verb, call, present, "confirmation"),
            fields.text(TEXT), fields.optionalOneOf("verdict"),
            fields.optionalText("outcome"), fields.optionalText("translation_basis")));
    }

    /** Reads the arguments of {@code reference_attach} or {@code reference_detach}. */
    public static Refer refer(ProcessVerb verb, Surface surface, Map<String, Object> given) {
        VerbName call = VerbName.of(verb, surface);
        Map<String, Object> present = closed(verb, call, given);
        InstanceAddress address = address(verb, call, present);
        Fields fields = fields(verb, call, present);
        String kind = fields.oneOf("kind");
        return new Refer(address, ExternalReference.Kind.valueOf(kind.toUpperCase(Locale.ROOT)),
            fields.text("value"));
    }

    /**
     * Reads the arguments of {@code create}, or refuses their form: a parent
     * outside the grammar of an instance's address, or of another scope or
     * selector than the call names; a trigger or references beside a parent;
     * and the form of every field and of the idempotency key.
     */
    public static Create create(Surface surface, Map<String, Object> given) {
        ProcessVerb verb = ProcessVerb.CREATE;
        VerbName call = VerbName.of(verb, surface);
        Map<String, Object> present = closed(verb, call, given);
        String scope = name(verb, call, present, SCOPE, Form.SCOPE, AddressParser::scopeOf);
        String selector = name(verb, call, present, SELECTOR, Form.SELECTOR,
            AddressParser::selectorOf);
        InstanceAddress parent = parent(verb, call, present, scope, selector);
        IdempotencyKey key = IdempotencyKey.of(idempotencyKey(verb, call, present));
        Fields fields = fields(verb, call, present);
        TaskService.Drafting drafting = new TaskService.Drafting(fields.text(TITLE),
            fields.apparatus(), fields.optionalText(ACTIVITY), fields.task(CONCERNS),
            fields.list(CRITERIA), fields.optionalObject(FREE_FIELDS), fields.optionalText(TEXT));
        if (parent != null) {
            for (String instanceOnly : List.of(TRIGGER, REFERENCES)) {
                if (fields.has(instanceOnly)) {
                    throw new SurfaceException(Refusal.argumentInvalid(call,
                        ArgumentPath.of(verb.declaredField(instanceOnly)),
                        Form.ONLY_WITHOUT_PARENT));
                }
            }
        }
        return new Create(scope, selector, new TaskService.Create(parent, drafting,
            fields.optionalText(TRIGGER), fields.list(REFERENCES), key));
    }

    /**
     * Reads the arguments of {@code update}, or refuses their form: a path in
     * {@code clear} that is none of the fields a draft may empty, or that
     * stands twice, and a field both cleared and given (C7.7).
     */
    public static Update update(Surface surface, Map<String, Object> given) {
        ProcessVerb verb = ProcessVerb.UPDATE;
        VerbName call = VerbName.of(verb, surface);
        Map<String, Object> present = closed(verb, call, given);
        TaskAddress address = task(verb, call, present);
        Set<TaskService.Clearable> clear = clear(verb, call, present);
        Fields fields = fields(verb, call, present);
        for (TaskService.Clearable cleared : clear) {
            String name = cleared.name().toLowerCase(Locale.ROOT);
            if (fields.has(name)) {
                throw new SurfaceException(Refusal.argumentInvalid(call,
                    ArgumentPath.of(verb.declaredField(name)), Form.CLEAR_AND_VALUE));
            }
        }
        return new Update(address, new TaskService.Update(
            optionalTop(verb, call, present, CONFLICT_TOKEN), fields.optionalText(TITLE),
            fields.apparatus(), fields.optionalText(ACTIVITY), fields.task(CONCERNS),
            fields.optionalList(CRITERIA), fields.optionalObject(FREE_FIELDS),
            fields.optionalText(TEXT), clear));
    }

    /** Reads the arguments of {@code delete} or {@code send}, or refuses their form. */
    public static OnADraft onADraft(ProcessVerb verb, Surface surface, Map<String, Object> given) {
        VerbName call = VerbName.of(verb, surface);
        Map<String, Object> present = closed(verb, call, given);
        return new OnADraft(task(verb, call, present),
            optionalTop(verb, call, present, CONFLICT_TOKEN));
    }

    // ======================================================================
    // The top level
    // ======================================================================

    /**
     * The arguments that arrived with a value, after refusing a name the call
     * does not declare. The refusal lists what the call accepts and carries
     * none of the names that arrived. {@code fields} is a name of every call
     * that writes.
     */
    static Map<String, Object> closed(ProcessVerb verb, VerbName call, Map<String, Object> given) {
        Map<String, Object> present = new LinkedHashMap<>();
        for (Map.Entry<String, Object> argument : given.entrySet()) {
            if (argument.getValue() == null) {
                continue;
            }
            boolean declared = verb.argument(argument.getKey()).isPresent()
                || verb.hasFields() && Argument.FIELDS.equals(argument.getKey());
            if (!declared) {
                List<ArgumentPath> accepts = new ArrayList<>(ArgumentPath.of(verb.topArguments()));
                if (verb.hasFields()) {
                    accepts.add(ArgumentPath.FIELDS);
                }
                throw new SurfaceException(Refusal.argumentUnknown(call, false, accepts));
            }
            present.put(argument.getKey(), argument.getValue());
        }
        return present;
    }

    /**
     * A required name in the address grammar: missing, it is refused as
     * missing; not a string, as not a string; outside the grammar, as outside
     * the address (C8.7, {@code ADDRESS_MALFORMED} naming the argument).
     */
    private static String name(ProcessVerb verb, VerbName call, Map<String, Object> present,
                               String name, Form grammar,
                               Function<String, Optional<String>> parse) {
        Argument argument = verb.declared(name);
        ArgumentPath path = ArgumentPath.of(argument);
        Object value = present.get(name);
        if (value == null) {
            throw new SurfaceException(Refusal.argumentMissing(call, path));
        }
        if (!(value instanceof String text)) {
            throw new SurfaceException(Refusal.argumentInvalid(call, path, Form.STRING));
        }
        return parse.apply(text).orElseThrow(() ->
            new SurfaceException(Refusal.argumentInvalid(call, path, grammar)));
    }

    /** The complete address of an instance, in the grammar of its address. */
    private static InstanceAddress address(ProcessVerb verb, VerbName call,
                                           Map<String, Object> present) {
        Argument argument = verb.declared(ADDRESS);
        ArgumentPath path = ArgumentPath.of(argument);
        Object value = present.get(ADDRESS);
        if (value == null) {
            throw new SurfaceException(Refusal.argumentMissing(call, path));
        }
        if (!(value instanceof String text)) {
            throw new SurfaceException(Refusal.argumentInvalid(call, path, Form.STRING));
        }
        return AddressParser.instanceOf(text).orElseThrow(() ->
            new SurfaceException(Refusal.argumentInvalid(call, path, Form.INSTANCE_ADDRESS)));
    }

    /** The complete address of a task, in the grammar of its address. */
    private static TaskAddress task(ProcessVerb verb, VerbName call, Map<String, Object> present) {
        Argument argument = verb.declared(ADDRESS);
        ArgumentPath path = ArgumentPath.of(argument);
        Object value = present.get(ADDRESS);
        if (value == null) {
            throw new SurfaceException(Refusal.argumentMissing(call, path));
        }
        if (!(value instanceof String text)) {
            throw new SurfaceException(Refusal.argumentInvalid(call, path, Form.STRING));
        }
        return AddressParser.taskOf(text).orElseThrow(() ->
            new SurfaceException(Refusal.argumentInvalid(call, path, Form.ADDRESS)));
    }

    /**
     * The parent of a create: absent where none arrived, otherwise the address
     * of an instance of the scope and the selector the call names.
     */
    private static @Nullable InstanceAddress parent(ProcessVerb verb, VerbName call,
                                                    Map<String, Object> present, String scope,
                                                    String selector) {
        String text = optionalTop(verb, call, present, PARENT);
        if (text == null) {
            return null;
        }
        ArgumentPath path = ArgumentPath.of(verb.declared(PARENT));
        InstanceAddress parent = AddressParser.instanceOf(text).orElseThrow(() ->
            new SurfaceException(Refusal.argumentInvalid(call, path, Form.INSTANCE_ADDRESS)));
        if (!parent.scope().equals(scope) || !parent.selector().equals(selector)) {
            throw new SurfaceException(Refusal.argumentInvalid(call, path,
                Form.PARENT_ELSEWHERE));
        }
        return parent;
    }

    /**
     * An idempotency key: absent where none arrived, otherwise 1 to 255
     * printable ASCII characters, the space among them (C10.4). An empty key is
     * a key outside its form, never no key.
     */
    private static @Nullable String idempotencyKey(ProcessVerb verb, VerbName call,
                                                   Map<String, Object> present) {
        String key = optionalTop(verb, call, present, IDEMPOTENCY_KEY);
        if (key != null && !KEY_FORM.matcher(key).matches()) {
            throw new SurfaceException(Refusal.argumentInvalid(call,
                ArgumentPath.of(verb.declared(IDEMPOTENCY_KEY)), Form.IDEMPOTENCY_KEY));
        }
        return key;
    }

    /** The receipt a holder's call presents: required, and a string. */
    private static String receipt(ProcessVerb verb, VerbName call, Map<String, Object> present) {
        String receipt = optionalTop(verb, call, present, RECEIPT);
        if (receipt == null) {
            throw new SurfaceException(Refusal.argumentMissing(call,
                ArgumentPath.of(verb.declared(RECEIPT))));
        }
        return receipt;
    }

    /**
     * The duration of a hold: absent where none arrived, for the default the
     * kernel takes, otherwise a positive ISO-8601 duration. Whether the lease
     * it gives ends within what the store keeps depends on the time of the
     * act, so the kernel decides that.
     */
    private static @Nullable Duration duration(ProcessVerb verb, VerbName call,
                                               Map<String, Object> present) {
        String text = optionalTop(verb, call, present, DURATION);
        if (text == null) {
            return null;
        }
        ArgumentPath path = ArgumentPath.of(verb.declared(DURATION));
        Duration duration;
        try {
            duration = Duration.parse(text);
        } catch (DateTimeParseException | ArithmeticException unreadable) {
            throw new SurfaceException(Refusal.claimDurationInvalid(call, path));
        }
        if (duration.isNegative() || duration.isZero()) {
            throw new SurfaceException(Refusal.claimDurationInvalid(call, path));
        }
        return duration;
    }

    /**
     * The fields an update clears: each path once, and each one of the fields
     * a draft may empty (C7.7); empty where none arrived.
     */
    private static Set<TaskService.Clearable> clear(ProcessVerb verb, VerbName call,
                                                    Map<String, Object> present) {
        Argument argument = verb.declared(CLEAR);
        Object value = present.get(CLEAR);
        if (value == null) {
            return Set.of();
        }
        if (!(value instanceof List<?> list)) {
            throw new SurfaceException(Refusal.argumentInvalid(call, ArgumentPath.of(argument),
                Form.LIST_OF_STRINGS));
        }
        Pattern form = Pattern.compile(String.valueOf(argument.itemPattern()));
        Set<TaskService.Clearable> clear = EnumSet.noneOf(TaskService.Clearable.class);
        for (int i = 0; i < list.size(); i++) {
            if (!(list.get(i) instanceof String path) || !form.matcher(path).matches()
                    || !clear.add(TaskService.Clearable.valueOf(path
                        .substring(Argument.FIELDS.length() + 1).toUpperCase(Locale.ROOT)))) {
                throw new SurfaceException(Refusal.argumentInvalid(call,
                    ArgumentPath.of(argument, i), Form.CLEAR));
            }
        }
        return clear;
    }

    /** An optional string at the top level; absent where none arrived. */
    private static @Nullable String optionalTop(ProcessVerb verb, VerbName call,
                                                Map<String, Object> present, String name) {
        Object value = present.get(name);
        if (value == null) {
            return null;
        }
        if (!(value instanceof String text)) {
            throw new SurfaceException(Refusal.argumentInvalid(call,
                ArgumentPath.of(verb.declared(name)), Form.STRING));
        }
        return text;
    }

    /**
     * The number of a version: absent where none was sent, otherwise a whole
     * number from 1 to the largest the store holds, and refused as one where
     * it is anything else.
     */
    private static Optional<Integer> ordinal(ProcessVerb verb, VerbName call,
                                             @Nullable Object value) {
        if (value == null) {
            return Optional.empty();
        }
        if ((value instanceof Integer || value instanceof Long)
                && value instanceof Number number
                && number.longValue() >= 1 && number.longValue() <= Integer.MAX_VALUE) {
            return Optional.of(number.intValue());
        }
        throw new SurfaceException(Refusal.argumentInvalid(call,
            ArgumentPath.of(verb.declared(VERSION)), Form.WHOLE_NUMBER_FROM_ONE));
    }

    // ======================================================================
    // Under fields
    // ======================================================================

    /**
     * The members of {@code fields} that arrived with a value, after refusing
     * a {@code fields} that is no object and a member the call does not
     * declare there. An absent {@code fields} is an empty one, so that a
     * required member of it is refused as missing.
     */
    private static Fields fields(ProcessVerb verb, VerbName call, Map<String, Object> present) {
        Object raw = present.get(Argument.FIELDS);
        Map<String, Object> members = new LinkedHashMap<>();
        if (raw != null) {
            if (!(raw instanceof Map<?, ?> map)) {
                throw new SurfaceException(Refusal.argumentInvalid(call, ArgumentPath.FIELDS,
                    Form.FIELDS_OBJECT));
            }
            for (Map.Entry<?, ?> member : map.entrySet()) {
                if (member.getValue() == null) {
                    continue;
                }
                String name = String.valueOf(member.getKey());
                if (verb.field(name).isEmpty()) {
                    throw new SurfaceException(Refusal.argumentUnknown(call, true,
                        ArgumentPath.of(verb.fieldArguments())));
                }
                members.put(name, member.getValue());
            }
        }
        return new Fields(verb, call, members);
    }

    /** The members of {@code fields} of one call, read one by one in their forms. */
    private record Fields(ProcessVerb verb, VerbName call, Map<String, Object> members) {

        /** A required string. */
        String text(String name) {
            ArgumentPath path = ArgumentPath.of(verb.declaredField(name));
            String text = optionalText(name);
            if (text == null) {
                throw new SurfaceException(Refusal.argumentMissing(call, path));
            }
            return text;
        }

        /** A required string of at least one character. */
        String filled(String name) {
            String text = text(name);
            requireCharacter(name, text);
            return text;
        }

        /** An optional string of at least one character; absent where none arrived. */
        @Nullable String optionalFilled(String name) {
            String text = optionalText(name);
            if (text != null) {
                requireCharacter(name, text);
            }
            return text;
        }

        private void requireCharacter(String name, String text) {
            if (text.isEmpty()) {
                throw new SurfaceException(Refusal.argumentInvalid(call,
                    ArgumentPath.of(verb.declaredField(name)), Form.TEXT_EMPTY));
            }
        }

        /** An optional string; absent where none arrived. */
        @Nullable String optionalText(String name) {
            Object value = members.get(name);
            if (value == null) {
                return null;
            }
            if (!(value instanceof String text)) {
                throw new SurfaceException(Refusal.argumentInvalid(call,
                    ArgumentPath.of(verb.declaredField(name)), Form.STRING));
            }
            return text;
        }

        /** A required value of a closed set. */
        String oneOf(String name) {
            String value = optionalOneOf(name);
            if (value == null) {
                throw new SurfaceException(Refusal.argumentMissing(call,
                    ArgumentPath.of(verb.declaredField(name))));
            }
            return value;
        }

        /** An optional value of a closed set; absent where none arrived. */
        @Nullable String optionalOneOf(String name) {
            Argument argument = verb.declaredField(name);
            String value = optionalText(name);
            if (value != null && !argument.valueNames().contains(value)) {
                throw new SurfaceException(Refusal.argumentInvalid(call,
                    ArgumentPath.of(argument), Form.ONE_OF));
            }
            return value;
        }

        /** A list of strings, each obeying the argument's pattern; empty where none arrived. */
        List<String> list(String name) {
            Argument argument = verb.declaredField(name);
            Object value = members.get(name);
            if (value == null) {
                return List.of();
            }
            if (!(value instanceof List<?> list)) {
                throw new SurfaceException(Refusal.argumentInvalid(call,
                    ArgumentPath.of(argument), Form.LIST_OF_STRINGS));
            }
            Pattern element = Pattern.compile(String.valueOf(argument.itemPattern()));
            List<String> read = new ArrayList<>();
            for (int i = 0; i < list.size(); i++) {
                if (!(list.get(i) instanceof String text) || !element.matcher(text).find()) {
                    throw new SurfaceException(Refusal.argumentInvalid(call,
                        ArgumentPath.of(argument, i), Form.LIST_OF_STRINGS));
                }
                read.add(text);
            }
            return List.copyOf(read);
        }

        /** An object of the caller's own keys; empty where none arrived. */
        Map<String, Object> object(String name) {
            Map<String, Object> read = optionalObject(name);
            return read == null ? Map.of() : read;
        }

        /** An object of the caller's own keys; absent where none arrived. */
        @Nullable Map<String, Object> optionalObject(String name) {
            Object value = members.get(name);
            if (value == null) {
                return null;
            }
            if (!(value instanceof Map<?, ?> map)) {
                throw new SurfaceException(Refusal.argumentInvalid(call,
                    ArgumentPath.of(verb.declaredField(name)), Form.OBJECT));
            }
            Map<String, Object> read = new LinkedHashMap<>();
            map.forEach((key, member) -> read.put(String.valueOf(key), member));
            return read;
        }

        /** An optional flag; false where none arrived. */
        boolean flag(String name) {
            Object value = members.get(name);
            if (value == null) {
                return false;
            }
            if (!(value instanceof Boolean flag)) {
                throw new SurfaceException(Refusal.argumentInvalid(call,
                    ArgumentPath.of(verb.declaredField(name)), Form.BOOLEAN));
            }
            return flag;
        }

        /** A list of strings in the argument's pattern; absent where none arrived. */
        @Nullable List<String> optionalList(String name) {
            return has(name) ? list(name) : null;
        }

        /** Whether the member arrived with a value. */
        boolean has(String name) {
            return members.get(name) != null;
        }

        /** The role a task is addressed to, in the form the store holds; absent where none arrived. */
        @Nullable String apparatus() {
            String role = optionalText("apparatus");
            if (role != null && !ROLE.matcher(role).matches()) {
                throw new SurfaceException(Refusal.argumentInvalid(call,
                    ArgumentPath.of(verb.declaredField("apparatus")), Form.APPARATUS));
            }
            return role;
        }

        /**
         * A required instant: ISO-8601 with its offset, from the year 1 up to
         * the year 294276, the range the store keeps.
         */
        Instant instant(String name) {
            ArgumentPath path = ArgumentPath.of(verb.declaredField(name));
            String text = text(name);
            Instant instant;
            try {
                instant = OffsetDateTime.parse(text).toInstant();
            } catch (DateTimeParseException unreadable) {
                throw new SurfaceException(Refusal.argumentInvalid(call, path, Form.INSTANT));
            }
            if (instant.isBefore(FIRST_INSTANT) || !instant.isBefore(BOUND_INSTANT)) {
                throw new SurfaceException(Refusal.argumentInvalid(call, path,
                    Form.INSTANT_RANGE));
            }
            return instant;
        }

        /** The complete address of a task; absent where none arrived. */
        @Nullable TaskAddress task(String name) {
            String text = optionalText(name);
            if (text == null) {
                return null;
            }
            return AddressParser.taskOf(text).orElseThrow(() ->
                new SurfaceException(Refusal.argumentInvalid(call,
                    ArgumentPath.of(verb.declaredField(name)), Form.ADDRESS)));
        }
    }
}
