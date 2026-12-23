/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.adapter.payload;

import ai.kumbuka.dispatch.domain.AddedMembers;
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
import ai.kumbuka.dispatch.surface.DeclaredCall;
import ai.kumbuka.dispatch.surface.DefinitionMembers;
import ai.kumbuka.dispatch.surface.Form;
import ai.kumbuka.dispatch.surface.ProcessVerb;
import ai.kumbuka.dispatch.surface.Refusal;
import ai.kumbuka.dispatch.surface.Surface;
import ai.kumbuka.dispatch.surface.SurfaceException;
import ai.kumbuka.dispatch.surface.VerbName;
import org.jspecify.annotations.Nullable;

import java.time.Duration;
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
    private static final String DUE_DATE = "due_date";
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
    private static final String TAG = "tag";
    private static final String PART = "part";
    private static final String CRITERION = "criterion";
    private static final String QUESTION = "question";
    private static final String CURATED_IN = "curated_in";

    /** An idempotency key: 1 to 255 printable ASCII characters, from the space to the tilde. */
    private static final Pattern KEY_FORM = Pattern.compile("[\\x20-\\x7E]{1,255}");

    private CallForm() {
    }

    /**
     * The arguments of a declared call, read: each names the scope the call
     * addresses, which the call's permission is checked over ({@link
     * DeclaredCalls}).
     */
    public interface InScope {

        /** The scope the call addresses, by its name. */
        String scope();
    }

    /**
     * The arguments of {@code read_definition}, read.
     *
     * @param version the number of the version; absent for the active one
     */
    public record ReadDefinition(String scope, String selector, @Nullable Integer version)
            implements InScope {
    }

    /** The arguments of {@code start}, read: where, and what the start hands in. */
    public record Start(String scope, String selector, InstanceService.Start start)
            implements InScope {
    }

    /** The arguments of {@code conclude} or {@code instance_withdraw}, read. */
    public record Close(InstanceAddress address, InstanceService.Closing closing)
            implements InScope {
        @Override
        public String scope() {
            return address.scope();
        }
    }

    /** The arguments of {@code reference_attach} or {@code reference_detach}, read. */
    public record Refer(InstanceAddress address, ExternalReference.Kind kind, String value)
            implements InScope {
        @Override
        public String scope() {
            return address.scope();
        }
    }

    /** The arguments of {@code create}, read: where, and what the create hands in. */
    public record Create(String scope, String selector, TaskService.Create create)
            implements InScope {
    }

    /** The arguments of {@code update}, read. */
    public record Update(TaskAddress address, TaskService.Update update) implements InScope {
        @Override
        public String scope() {
            return address.instance().scope();
        }
    }

    /**
     * The arguments of a call that takes a task's address and its conflict
     * token and nothing else -- {@code delete}, {@code send} and {@code
     * unrelate} -- read.
     *
     * @param conflictToken the token of the caller's last answer; absent where
     *                      none arrived, which the kernel refuses
     */
    public record OnADraft(TaskAddress address, @Nullable String conflictToken) implements InScope {
        @Override
        public String scope() {
            return address.instance().scope();
        }
    }

    /** The arguments of {@code claim}, read. */
    public record Claim(TaskAddress address, HoldingService.Claim claim) implements InScope {
        @Override
        public String scope() {
            return address.instance().scope();
        }
    }

    /** The arguments of {@code renew}, read. */
    public record Renew(TaskAddress address, HoldingService.Renew renew) implements InScope {
        @Override
        public String scope() {
            return address.instance().scope();
        }
    }

    /** The arguments of {@code release}, read. */
    public record Release(TaskAddress address, HoldingService.Release release) implements InScope {
        @Override
        public String scope() {
            return address.instance().scope();
        }
    }

    /** The arguments of {@code defer}, read. */
    public record Defer(TaskAddress address, HoldingService.Defer defer) implements InScope {
        @Override
        public String scope() {
            return address.instance().scope();
        }
    }

    /** The arguments of {@code hold}, read. */
    public record Hold(TaskAddress address, TransitionService.Hold hold) implements InScope {
        @Override
        public String scope() {
            return address.instance().scope();
        }
    }

    /** The arguments of {@code resume}, read. */
    public record Resume(TaskAddress address, TransitionService.Resume resume) implements InScope {
        @Override
        public String scope() {
            return address.instance().scope();
        }
    }

    /** The arguments of {@code fail}, read. */
    public record Fail(TaskAddress address, TransitionService.Fail fail) implements InScope {
        @Override
        public String scope() {
            return address.instance().scope();
        }
    }

    /** The arguments of {@code reject}, read. */
    public record Reject(TaskAddress address, TransitionService.Reject reject) implements InScope {
        @Override
        public String scope() {
            return address.instance().scope();
        }
    }

    /** The arguments of {@code withdraw} of a task, read. */
    public record Withdraw(TaskAddress address, TransitionService.Withdraw withdraw)
            implements InScope {
        @Override
        public String scope() {
            return address.instance().scope();
        }
    }

    /** The arguments of {@code ask}, read. */
    public record Ask(TaskAddress address, TransitionService.Ask ask) implements InScope {
        @Override
        public String scope() {
            return address.instance().scope();
        }
    }

    /**
     * Reads the arguments of {@code ask}, or refuses their form: a mark that
     * is no flag, and every departure of the bundle from D25 and D34, which
     * {@link BundleForm} decides.
     */
    public static Ask ask(Surface surface, Map<String, Object> given) {
        ProcessVerb verb = ProcessVerb.ASK;
        VerbName call = verb.verbName(surface);
        Map<String, Object> present = closed(verb, call, given);
        TaskAddress address = task(verb, call, present);
        String receipt = receipt(verb, call, present);
        String conflictToken = optionalTop(verb, call, present, CONFLICT_TOKEN);
        FieldsForm fields = FieldsForm.read(verb, call, present);
        boolean humanRequired = fields.flag(HUMAN_REQUIRED);
        return new Ask(address, new TransitionService.Ask(receipt, conflictToken, humanRequired,
            BundleForm.questions(call, verb.declaredField(QUESTIONS),
                fields.members().get(QUESTIONS))));
    }

    /** The arguments of {@code answer}, read. */
    public record Answer(TaskAddress address, TransitionService.Answer answer) implements InScope {
        @Override
        public String scope() {
            return address.instance().scope();
        }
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
        VerbName call = verb.verbName(surface);
        Map<String, Object> present = closed(verb, call, given);
        TaskAddress address = task(verb, call, present);
        String conflictToken = optionalTop(verb, call, present, CONFLICT_TOKEN);
        FieldsForm fields = FieldsForm.read(verb, call, present);
        Reply.Outcome outcome = Reply.Outcome.valueOf(
            fields.oneOf(OUTCOME).toUpperCase(Locale.ROOT));
        return new Answer(address, new TransitionService.Answer(conflictToken,
            AnswerForm.read(call, verb.declaredField(ANSWERS),
                ProcessVerb.ASK.declaredField(QUESTIONS), outcome,
                fields.members().get(ANSWERS))));
    }

    /** Reads the arguments of {@code hold}, or refuses their form: a reason outside its set. */
    public static Hold hold(Surface surface, Map<String, Object> given) {
        ProcessVerb verb = ProcessVerb.HOLD;
        VerbName call = verb.verbName(surface);
        Map<String, Object> present = closed(verb, call, given);
        TaskAddress address = task(verb, call, present);
        String receipt = receipt(verb, call, present);
        String conflictToken = optionalTop(verb, call, present, CONFLICT_TOKEN);
        FieldsForm fields = FieldsForm.read(verb, call, present);
        return new Hold(address, new TransitionService.Hold(receipt, conflictToken,
            fields.oneOf("reason"), fields.optionalText(REMARK)));
    }

    /**
     * Reads the arguments of {@code resume}, or refuses their form: a duration
     * that is no positive ISO-8601 duration.
     */
    public static Resume resume(Surface surface, Map<String, Object> given) {
        ProcessVerb verb = ProcessVerb.RESUME;
        VerbName call = verb.verbName(surface);
        Map<String, Object> present = closed(verb, call, given);
        TaskAddress address = task(verb, call, present);
        String receipt = receipt(verb, call, present);
        return new Resume(address, new TransitionService.Resume(receipt,
            optionalTop(verb, call, present, CONFLICT_TOKEN), duration(verb, call, present)));
    }

    /** Reads the arguments of {@code fail}, or refuses their form: its remark is required. */
    public static Fail fail(Surface surface, Map<String, Object> given) {
        ProcessVerb verb = ProcessVerb.FAIL;
        VerbName call = verb.verbName(surface);
        Map<String, Object> present = closed(verb, call, given);
        TaskAddress address = task(verb, call, present);
        String receipt = receipt(verb, call, present);
        String conflictToken = optionalTop(verb, call, present, CONFLICT_TOKEN);
        return new Fail(address, new TransitionService.Fail(receipt, conflictToken,
            FieldsForm.read(verb, call, present).text(REMARK)));
    }

    /** Reads the arguments of {@code reject}, or refuses their form: its remark is required. */
    public static Reject reject(Surface surface, Map<String, Object> given) {
        ProcessVerb verb = ProcessVerb.REJECT;
        VerbName call = verb.verbName(surface);
        Map<String, Object> present = closed(verb, call, given);
        TaskAddress address = task(verb, call, present);
        String conflictToken = optionalTop(verb, call, present, CONFLICT_TOKEN);
        return new Reject(address, new TransitionService.Reject(conflictToken,
            FieldsForm.read(verb, call, present).text(REMARK)));
    }

    /** Reads the arguments of {@code withdraw} of a task, or refuses their form. */
    public static Withdraw withdraw(Surface surface, Map<String, Object> given) {
        ProcessVerb verb = ProcessVerb.WITHDRAW;
        VerbName call = verb.verbName(surface);
        Map<String, Object> present = closed(verb, call, given);
        TaskAddress address = task(verb, call, present);
        String conflictToken = optionalTop(verb, call, present, CONFLICT_TOKEN);
        return new Withdraw(address, new TransitionService.Withdraw(conflictToken,
            FieldsForm.read(verb, call, present).optionalText(REMARK)));
    }

    /**
     * Reads the arguments of {@code claim}, or refuses their form: a duration
     * that is no positive ISO-8601 duration, and the form of the idempotency key.
     */
    public static Claim claim(Surface surface, Map<String, Object> given) {
        ProcessVerb verb = ProcessVerb.CLAIM;
        VerbName call = verb.verbName(surface);
        Map<String, Object> present = closed(verb, call, given);
        TaskAddress address = task(verb, call, present);
        Duration duration = duration(verb, call, present);
        return new Claim(address, new HoldingService.Claim(duration,
            IdempotencyKey.of(idempotencyKey(verb, call, present))));
    }

    /** Reads the arguments of {@code renew}, or refuses their form. */
    public static Renew renew(Surface surface, Map<String, Object> given) {
        ProcessVerb verb = ProcessVerb.RENEW;
        VerbName call = verb.verbName(surface);
        Map<String, Object> present = closed(verb, call, given);
        TaskAddress address = task(verb, call, present);
        String receipt = receipt(verb, call, present);
        return new Renew(address, new HoldingService.Renew(receipt,
            optionalTop(verb, call, present, CONFLICT_TOKEN), duration(verb, call, present)));
    }

    /** Reads the arguments of {@code release}, or refuses their form. */
    public static Release release(Surface surface, Map<String, Object> given) {
        ProcessVerb verb = ProcessVerb.RELEASE;
        VerbName call = verb.verbName(surface);
        Map<String, Object> present = closed(verb, call, given);
        TaskAddress address = task(verb, call, present);
        String receipt = receipt(verb, call, present);
        FieldsForm fields = FieldsForm.read(verb, call, present);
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
        VerbName call = verb.verbName(surface);
        Map<String, Object> present = closed(verb, call, given);
        TaskAddress address = task(verb, call, present);
        String receipt = receipt(verb, call, present);
        String conflictToken = optionalTop(verb, call, present, CONFLICT_TOKEN);
        FieldsForm fields = FieldsForm.read(verb, call, present);
        return new Defer(address, new HoldingService.Defer(receipt, conflictToken,
            fields.instant(NOT_BEFORE), fields.optionalText(REMARK)));
    }

    /** Reads the arguments of {@code read_definition}, or refuses their form. */
    public static ReadDefinition readDefinition(Surface surface, Map<String, Object> given) {
        ProcessVerb verb = ProcessVerb.READ_DEFINITION;
        VerbName call = verb.verbName(surface);
        Map<String, Object> present = closed(verb, call, given);
        String scope = name(verb, call, present, SCOPE, Form.SCOPE, AddressParser::scopeOf);
        String selector = name(verb, call, present, SELECTOR, Form.SELECTOR,
            AddressParser::selectorOf);
        return new ReadDefinition(scope, selector,
            ordinal(verb, call, present.get(VERSION)).orElse(null));
    }

    /** Reads the arguments of {@code start} in a build that adds no member, or refuses their form. */
    public static Start start(Surface surface, Map<String, Object> given) {
        return start(surface, given, List.of());
    }

    /**
     * Reads the arguments of {@code start}, or refuses their form; each
     * member the build adds to the start of an instance that arrived is
     * handed on unread, by its declared name (REA-0029 D10).
     *
     * @param added the members the build adds to {@code create} and {@code start}
     */
    public static Start start(Surface surface, Map<String, Object> given,
                              DefinitionMembers added) {
        return start(surface, given, added.instance());
    }

    private static Start start(Surface surface, Map<String, Object> given,
                               List<Argument> instanceMembers) {
        ProcessVerb verb = ProcessVerb.START;
        VerbName call = verb.verbName(surface);
        Map<String, Object> present = closed(verb, call, given);
        String scope = name(verb, call, present, SCOPE, Form.SCOPE, AddressParser::scopeOf);
        String selector = name(verb, call, present, SELECTOR, Form.SELECTOR,
            AddressParser::selectorOf);
        FieldsForm fields = FieldsForm.read(verb, call, present, instanceMembers);
        return new Start(scope, selector, new InstanceService.Start(
            fields.text(TITLE), fields.optionalText("input"), fields.optionalText(TRIGGER),
            fields.list("items"), fields.list(REFERENCES), fields.object("values"),
            new AddedMembers(Map.of(), fields.added(instanceMembers))));
    }

    /** Reads the arguments of {@code conclude} or {@code instance_withdraw}, or refuses their form. */
    public static Close close(ProcessVerb verb, Surface surface, Map<String, Object> given) {
        VerbName call = verb.verbName(surface);
        Map<String, Object> present = closed(verb, call, given);
        InstanceAddress address = address(verb, call, present);
        FieldsForm fields = FieldsForm.read(verb, call, present);
        return new Close(address, new InstanceService.Closing(
            optionalTop(verb, call, present, CONFLICT_TOKEN),
            optionalTop(verb, call, present, "confirmation"),
            fields.text(TEXT), fields.optionalOneOf("verdict"),
            fields.optionalText(OUTCOME), fields.optionalText("translation_basis")));
    }

    /** Reads the arguments of {@code reference_attach} or {@code reference_detach}. */
    public static Refer refer(ProcessVerb verb, Surface surface, Map<String, Object> given) {
        VerbName call = verb.verbName(surface);
        Map<String, Object> present = closed(verb, call, given);
        InstanceAddress address = address(verb, call, present);
        FieldsForm fields = FieldsForm.read(verb, call, present);
        String kind = fields.oneOf("kind");
        return new Refer(address, ExternalReference.Kind.valueOf(kind.toUpperCase(Locale.ROOT)),
            fields.text("value"));
    }

    /** Reads the arguments of {@code create} in a build that adds no member, or refuses their form. */
    public static Create create(Surface surface, Map<String, Object> given) {
        return create(surface, given, List.of(), List.of());
    }

    /**
     * Reads the arguments of {@code create}, or refuses their form: a parent
     * outside the grammar of an instance's address, or of another scope or
     * selector than the call names; a trigger, references or a member the
     * build adds to the start of an instance beside a parent; and the form of
     * every field and of the idempotency key. Each member the build adds that
     * arrived is handed on unread, by its declared name (REA-0029 D10).
     *
     * @param added the members the build adds to {@code create} and {@code start}
     */
    public static Create create(Surface surface, Map<String, Object> given,
                                DefinitionMembers added) {
        return create(surface, given, added.task(), added.instance());
    }

    private static Create create(Surface surface, Map<String, Object> given,
                                 List<Argument> taskMembers, List<Argument> instanceMembers) {
        ProcessVerb verb = ProcessVerb.CREATE;
        VerbName call = verb.verbName(surface);
        Map<String, Object> present = closed(verb, call, given);
        String scope = name(verb, call, present, SCOPE, Form.SCOPE, AddressParser::scopeOf);
        String selector = name(verb, call, present, SELECTOR, Form.SELECTOR,
            AddressParser::selectorOf);
        InstanceAddress parent = parent(verb, call, present, scope, selector);
        IdempotencyKey key = IdempotencyKey.of(idempotencyKey(verb, call, present));
        List<Argument> addedMembers = new ArrayList<>(taskMembers);
        addedMembers.addAll(instanceMembers);
        FieldsForm fields = FieldsForm.read(verb, call, present, addedMembers);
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
            for (Argument instanceOnly : instanceMembers) {
                if (fields.has(instanceOnly.name())) {
                    throw new SurfaceException(Refusal.argumentInvalid(call,
                        ArgumentPath.of(instanceOnly), Form.ONLY_WITHOUT_PARENT));
                }
            }
        }
        return new Create(scope, selector, new TaskService.Create(parent, drafting,
            fields.optionalText(TRIGGER), fields.list(REFERENCES), key,
            fields.optionalDate(DUE_DATE), new AddedMembers(fields.added(taskMembers),
                fields.added(instanceMembers))));
    }

    /**
     * Reads the arguments of {@code update}, or refuses their form: a path in
     * {@code clear} that is none of the fields a draft may empty, or that
     * stands twice, and a field both cleared and given (C7.7).
     */
    public static Update update(Surface surface, Map<String, Object> given) {
        ProcessVerb verb = ProcessVerb.UPDATE;
        VerbName call = verb.verbName(surface);
        Map<String, Object> present = closed(verb, call, given);
        TaskAddress address = task(verb, call, present);
        Set<TaskService.Clearable> clear = clear(verb, call, present);
        FieldsForm fields = FieldsForm.read(verb, call, present);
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
            fields.optionalText(TEXT), fields.optionalDate(DUE_DATE), clear));
    }

    /** Reads the arguments of {@code delete}, {@code send} or {@code unrelate}, or refuses them. */
    public static OnADraft onADraft(ProcessVerb verb, Surface surface, Map<String, Object> given) {
        VerbName call = verb.verbName(surface);
        Map<String, Object> present = closed(verb, call, given);
        return new OnADraft(task(verb, call, present),
            optionalTop(verb, call, present, CONFLICT_TOKEN));
    }

    /** The arguments of {@code tag_attach} or {@code tag_detach}, read: the task and the token. */
    public record Tag(TaskAddress address, String token) implements InScope {
        @Override
        public String scope() {
            return address.instance().scope();
        }
    }

    /** Reads the arguments of {@code tag_attach} or {@code tag_detach}, or refuses their form. */
    public static Tag tag(ProcessVerb verb, Surface surface, Map<String, Object> given) {
        VerbName call = verb.verbName(surface);
        Map<String, Object> present = closed(verb, call, given);
        TaskAddress address = task(verb, call, present);
        return new Tag(address, FieldsForm.read(verb, call, present).text(TAG));
    }

    /** The arguments of {@code annotate}, read. */
    public record Annotate(TaskAddress address, TaskService.Annotate annotate) implements InScope {
        @Override
        public String scope() {
            return address.instance().scope();
        }
    }

    /**
     * Reads the arguments of {@code annotate}, or refuses their form: a part
     * outside its values, a text without a character, a criterion beside the
     * part answer and a question beside the part dispatch, a part answer
     * without its question, and the form of the idempotency key.
     */
    public static Annotate annotate(Surface surface, Map<String, Object> given) {
        ProcessVerb verb = ProcessVerb.ANNOTATE;
        VerbName call = verb.verbName(surface);
        Map<String, Object> present = closed(verb, call, given);
        TaskAddress address = task(verb, call, present);
        String conflictToken = optionalTop(verb, call, present, CONFLICT_TOKEN);
        IdempotencyKey key = IdempotencyKey.of(idempotencyKey(verb, call, present));
        FieldsForm fields = FieldsForm.read(verb, call, present);
        TaskService.Part part = TaskService.Part.valueOf(fields.oneOf(PART)
            .toUpperCase(Locale.ROOT));
        String criterion = fields.optionalText(CRITERION);
        String question = fields.optionalText(QUESTION);
        String stray = part == TaskService.Part.DISPATCH ? QUESTION : CRITERION;
        if (fields.has(stray)) {
            throw new SurfaceException(Refusal.argumentInvalid(call,
                ArgumentPath.of(verb.declaredField(stray)), Form.PART_MEMBER));
        }
        if (part == TaskService.Part.ANSWER && question == null) {
            throw new SurfaceException(Refusal.argumentMissing(call,
                ArgumentPath.of(verb.declaredField(QUESTION))));
        }
        return new Annotate(address, new TaskService.Annotate(conflictToken, key,
            new TaskService.Addendum(part, criterion, question, fields.filled(TEXT))));
    }

    /** The arguments of {@code relate}, read: the task, its token and the target. */
    public record Relate(TaskAddress address, @Nullable String conflictToken,
                         TaskAddress curatedIn) implements InScope {
        @Override
        public String scope() {
            return address.instance().scope();
        }
    }

    /**
     * Reads the arguments of {@code relate}, or refuses their form: a target
     * outside the grammar of a task's address.
     */
    public static Relate relate(Surface surface, Map<String, Object> given) {
        ProcessVerb verb = ProcessVerb.RELATE;
        VerbName call = verb.verbName(surface);
        Map<String, Object> present = closed(verb, call, given);
        TaskAddress address = task(verb, call, present);
        String conflictToken = optionalTop(verb, call, present, CONFLICT_TOKEN);
        TaskAddress target = FieldsForm.read(verb, call, present).task(CURATED_IN);
        if (target == null) {
            throw new SurfaceException(Refusal.argumentMissing(call,
                ArgumentPath.of(verb.declaredField(CURATED_IN))));
        }
        return new Relate(address, conflictToken, target);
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
    static Map<String, Object> closed(DeclaredCall verb, VerbName call,
                                      Map<String, Object> given) {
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
    static String name(ProcessVerb verb, VerbName call, Map<String, Object> present,
                       String name, Form grammar, Function<String, Optional<String>> parse) {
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
    static InstanceAddress address(DeclaredCall verb, VerbName call,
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
    static TaskAddress task(ProcessVerb verb, VerbName call, Map<String, Object> present) {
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
    static @Nullable String idempotencyKey(DeclaredCall verb, VerbName call,
                                           Map<String, Object> present) {
        String key = optionalTop(verb, call, present, IDEMPOTENCY_KEY);
        if (key != null && !KEY_FORM.matcher(key).matches()) {
            throw new SurfaceException(Refusal.argumentInvalid(call,
                ArgumentPath.of(verb.declared(IDEMPOTENCY_KEY)), Form.IDEMPOTENCY_KEY));
        }
        return key;
    }

    /** The receipt a holder's call presents: required, and a string. */
    static String receipt(ProcessVerb verb, VerbName call, Map<String, Object> present) {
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
    static @Nullable String optionalTop(DeclaredCall verb, VerbName call,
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

}
