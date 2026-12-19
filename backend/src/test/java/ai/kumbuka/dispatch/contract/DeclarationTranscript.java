/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.contract;

import ai.kumbuka.dispatch.CounterProbe;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * The declaration this service must publish, transcribed by hand (ADR-0039).
 *
 * <p>The counter-probe, never the source. The thirty-nine calls are those of
 * the catalogue of REA-0010, the two of the appendices (D46) among them, and
 * the two of the path for versions of REA-0026 (D28); the effect classes are the router's names as
 * contract copy section 6 lists them, with {@code COLLECTION_READ_CALL} for
 * {@code read_definition} (D33) and {@code ITEM_READ_CALL} for the reads in
 * colon notation (D39); the members of each answer are those contract copy
 * section 4 and D39 give it, and what each carries under {@code fields} those
 * and D40, D46 and D47 give it; the arguments with their placement,
 * requiredness, defaults and closed sets of values come from the realization
 * decisions that fix them (D15, D16, D25, D30, D32, D34, D36, D38, D39, D40 to
 * D42, D47), from the parameters of the wave (a hold of thirty minutes) and from
 * the pagination frame of ADR-0049; and the reasons each call may be refused
 * for are the conditions contract copy section 5 and the platform's code
 * table (service contract C8.7) name, applied to what the call is. It imports
 * nothing from the production packages, so a declaration that changes is
 * compared with what it was meant to be and not with itself.
 *
 * <p>A conflict token is declared optional wherever a call takes one: on REST
 * it travels in {@code If-Match}, and a fenced call that arrives without one
 * is the kernel's to refuse as {@code CONFLICT_TOKEN_MISSING} once the scope
 * is resolved (contract copy section 5), not the argument check's.
 *
 * <p>The name of an answer's shape is the declaration's own word for it
 * (TASK, CLAIMED, HEAD and so on); no specification text fixes those names,
 * and the router's closed set of shapes does not carry them yet, which is the
 * router's to take up when it binds this declaration. The members an answer
 * of each shape carries are fixed by the contract, and the transcript holds
 * both, so a renamed shape is noticed as well as a changed one.
 */
@CounterProbe
public final class DeclarationTranscript {

    private DeclarationTranscript() {
    }

    /**
     * The router's closed set of effect classes as this declaration publishes
     * it: the twelve of the router's catalogue at the dispatch wave's start and
     * {@code COLLECTION_READ_CALL}, which D33 adds.
     */
    public static final List<String> EFFECT_CLASSES = List.of(
        "ITEM_READ", "COLLECTION_READ", "SCHEME_READ", "SCOPE_READ", "SCOPE_COMPOUND",
        "CREATE", "FIELD_WRITE", "GRAPH_ADD_OR_REMOVE", "ITEM_TRANSITION", "ITEM_READ_CALL",
        "ITEM_DELETE", "COLLECTION_COMPOUND", "COLLECTION_READ_CALL");

    /**
     * The codes of the service's table that no call of this wave raises, each
     * with the reason; no call declares them. The codes stay in the table: a
     * code is part of the contract, and leaving it is a decision of its own.
     */
    public static final Map<String, String> RAISED_BY_NO_CALL = Map.of(
        "SELECTOR_UNDECLARED", "a selector the scope does not declare is answered as NOT_FOUND, "
            + "the same bytes as any other absence (C8.4)",
        "SELECTOR_WITHDRAWN", "the store line has no withdrawn selector",
        "ROOT_UNSENT", "the bracket rule of the old kernel: a task joins a running instance, "
            + "and an instance has no root to send",
        "ROOT_CLOSED", "the bracket rule of the old kernel: a closed instance refuses a create "
            + "as TRANSITION_REFUSED",
        "CHILDREN_PRESENT", "the bracket rule of the old kernel: a draft has no tasks under it");

    /** The members of {@code fields} of a task as a transition answers it (C6.1, D39). */
    private static final List<String> TASK_FIELDS = List.of("selector", "number", "sub",
        "state", "hold_reason", "not_before", "lease_expires_at", "resolution");

    /**
     * What the member {@code fields} of an answer carries, by the name of its
     * shape; a shape not named here carries nothing under {@code fields}.
     * {@code TASK}, {@code CLAIMED} and {@code APPENDED} carry the head a
     * transition answers: the state with its attributes, and how a closed
     * task was closed (contract copy section 4, D39). {@code INSTANCE} carries
     * the head an act on an instance answers, its title where its start gave
     * one. {@code HEAD} is the read of a task or an instance (contract copy
     * section 4, D39): beyond that a task's title, apparatus, activity, due
     * date (D47), holder, lapses, parked mark, criteria, open bundle,
     * delivery, tags (D40), curation (D40) and the number of its appendices
     * (D46), and an instance's trigger, references, values in force and the
     * outcome of its return; each object's texts by type. {@code FREE_FIELDS}
     * carries the documents of free fields (D39, D15). {@code DEFINITION}
     * carries the read of a version as contract copy section 3.3 describes
     * it: its head with the outcome labels, its schema, its enumerations, its
     * activities, its start contract and the system enumerations.
     */
    public static final Map<String, List<String>> FIELDS_OF = Map.of(
        "TASK", TASK_FIELDS,
        "CLAIMED", TASK_FIELDS,
        "APPENDED", TASK_FIELDS,
        "INSTANCE", List.of("selector", "number", "version", "title", "state", "resolution"),
        "HEAD", List.of("selector", "number", "sub", "version", "title", "state",
            "hold_reason", "not_before", "lease_expires_at", "resolution", "apparatus",
            "activity", "due_date", "holder", "lapse_count", "parked", "criteria", "bundle",
            "delivery", "tags", "curated_in", "appendices", "trigger", "references", "values",
            "outcome", "texts"),
        "FREE_FIELDS", List.of("commission", "start", "return"),
        "DEFINITION", List.of("selector", "version", "state", "verdict_required",
            "outcome_required", "outcome_labels", "schema", "enumerations", "activities",
            "start_contract", "system_enumerations"));

    /** One call as the declaration states it. */
    public record Call(String effectClass, String answerShape, List<String> answerMembers,
                       Set<String> refusals, List<String> arguments) {
    }

    private static final List<String> COMMON = List.of("NOT_FOUND", "ADDRESS_MALFORMED",
        "ARGUMENT_UNKNOWN", "ARGUMENT_MISSING", "ARGUMENT_INVALID", "HEADER_INVALID",
        "ROLE_INSUFFICIENT", "SCOPE_KIND_UNSUPPORTED", "VERB_NOT_CARRIED",
        "UNEXPECTED_FAILURE");
    private static final List<String> WRITE = List.of("PAYLOAD_MALFORMED", "SCOPE_READ_ONLY",
        "SCOPE_LOCKED", "ADDRESS_TRUNCATED");
    private static final String STATE = "TRANSITION_REFUSED";
    private static final List<String> TOKEN = List.of("CONFLICT_TOKEN_MISSING",
        "CONFLICT_TOKEN_STALE");
    private static final List<String> HOLDER = List.of("CLAIM_HELD", "CLAIM_ABSENT",
        "RECEIPT_WRONG");
    private static final List<String> PAGE = List.of("PAGE_SIZE_REJECTED", "CURSOR_MALFORMED",
        "CURSOR_FOREIGN", "SORT_UNDECLARED");
    private static final String KEY_REUSED = "IDEMPOTENCY_KEY_REUSED";

    private static final String TRANSITION = "ITEM_TRANSITION";
    private static final String READ_CALL = "ITEM_READ_CALL";

    /** The members of an answer about one task (C6.1): {@code waiting_for} where nothing is open. */
    private static final List<String> OBJECT = List.of("address", "fields", "conflict_token",
        "next", "waiting_for");
    /** The members of an answer about an instance: an act on it leaves calls open or ends it. */
    private static final List<String> INSTANCE = List.of("address", "fields", "conflict_token",
        "next");
    /** The members of a page (C9.2, ADR-0049). */
    private static final List<String> PAGED = List.of("objects", "next_cursor");
    /** The members of an answer of a read of text (D39). */
    private static final List<String> TEXTS = List.of("address", "part", "texts", "addenda");

    private static final String ADDRESS = "address:string:TOP:required";
    private static final String TOKEN_ARGUMENT = "conflict_token:string:TOP:optional";
    private static final String RECEIPT = "receipt:string:TOP:required";
    private static final String DURATION = "duration:string:TOP:optional=PT30M";
    private static final String KEY = "idempotency_key:string:TOP:optional";
    private static final String CONFIRMATION = "confirmation:string:TOP:optional";
    private static final String REMARK = "remark:string:FIELDS:optional";
    /** The due date of a task, a calendar day under fields of create and update (D47). */
    private static final String DUE_DATE = "due_date:string:FIELDS:optional";
    private static final String REMARK_REQUIRED = "remark:string:FIELDS:required";
    private static final String SCOPE = "scope:string:TOP:required";
    private static final String SELECTOR = "selector:string:TOP:required";
    private static final String VERDICT = "verdict:string:FIELDS:optional";
    private static final String OUTCOME = "outcome:string:FIELDS:optional";
    private static final String TRANSLATION_BASIS = "translation_basis:string:FIELDS:optional";
    private static final String RETURN_TEXT = "text:string:FIELDS:required";
    private static final String OPTIONAL_TEXT = "text:string:FIELDS:optional";
    private static final String FREE_FIELDS = "free_fields:object:FIELDS:optional";
    private static final String VALUES = "values:object:FIELDS:optional";
    private static final String TRIGGER = "trigger:string:FIELDS:optional";
    private static final String REFERENCES = "references:array:FIELDS:optional";
    private static final String CRITERIA_LIST = "criteria:array:FIELDS:optional";
    private static final String PART = "part:string:TOP:required";
    private static final String PAGE_SIZE = "page_size:integer:TOP:optional=50";
    private static final String AFTER = "after:string:TOP:optional";
    private static final String SORT = "sort:string:TOP:optional=id";
    private static final String DIRECTION = "direction:string:TOP:optional=asc";
    private static final String TAG = "tag:string:FIELDS:required";
    private static final String TITLE_REQUIRED = "title:string:FIELDS:required";

    /**
     * Every call by its identity, in the order of the catalogue. An argument
     * is {@code name:type:placement:required|optional[=default]}, {@code
     * optional} alone meaning its default is unset; an argument whose elements
     * are objects adds their members in braces (D35), each {@code
     * name:type:required|optional}, in the same form again where a member's
     * elements are objects.
     */
    public static final Map<String, Call> CALLS = calls();

    private static Map<String, Call> calls() {
        Map<String, Call> calls = new LinkedHashMap<>();
        transitions(calls);
        instanceActs(calls);
        others(calls);
        reads(calls);
        appendices(calls);
        versions(calls);
        return Collections.unmodifiableMap(calls);
    }

    /** REA-0010 catalogue "Transitions of a task". */
    private static void transitions(Map<String, Call> calls) {
        put(calls, "send", task(), reasons(WRITE, TOKEN, STATE), ADDRESS, TOKEN_ARGUMENT);
        put(calls, "claim", new Shape(TRANSITION, "CLAIMED", with(OBJECT, "receipt")),
            reasons(WRITE, List.of("CLAIM_HELD", "CLAIM_ABSENT", "DEFERRAL_PENDING", KEY_REUSED),
                STATE),
            ADDRESS, DURATION, KEY);
        put(calls, "release", task(), reasons(WRITE, HOLDER, STATE), ADDRESS, RECEIPT, REMARK);
        put(calls, "defer", task(), holder(), ADDRESS, RECEIPT, TOKEN_ARGUMENT,
            "not_before:string:FIELDS:required", REMARK);
        put(calls, "renew", task(), holder(), ADDRESS, RECEIPT, TOKEN_ARGUMENT, DURATION);
        // D34: the bundle, each question with its options, and the mark of D26.
        put(calls, "ask", task(), holder(), ADDRESS, RECEIPT, TOKEN_ARGUMENT,
            "questions:array:FIELDS:required{id:string:required;text:string:required;"
                + "selection:string:required;required:boolean:required;"
                + "options:array:optional{id:string:required;label:string:required};"
                + "free_text:string:optional}",
            "human_required:boolean:FIELDS:optional=false");
        // D36: the answerer is no holder, so no receipt.
        put(calls, "answer", task(), reasons(WRITE, TOKEN, STATE, "OPTION_UNOFFERED"), ADDRESS,
            TOKEN_ARGUMENT, "outcome:string:FIELDS:required",
            "answers:array:FIELDS:optional{question:string:required;options:array:optional;"
                + "text:string:optional}");
        put(calls, "hold", task(), holder(), ADDRESS, RECEIPT, TOKEN_ARGUMENT,
            "reason:string:FIELDS:required", REMARK);
        put(calls, "resume", task(), holder(), ADDRESS, RECEIPT, TOKEN_ARGUMENT, DURATION);
        // D38: the return of a delivery.
        put(calls, "deliver", task(), holder(), ADDRESS, RECEIPT, TOKEN_ARGUMENT, RETURN_TEXT,
            VERDICT, OUTCOME, TRANSLATION_BASIS,
            "criteria:array:FIELDS:optional{criterion:string:required;status:string:required;"
                + "evidence:string:optional}",
            VALUES, FREE_FIELDS);
        put(calls, "rework", task(), reasons(WRITE, TOKEN, STATE), ADDRESS, TOKEN_ARGUMENT,
            REMARK_REQUIRED);
        put(calls, "accept", task(), reasons(WRITE, TOKEN, STATE), ADDRESS, TOKEN_ARGUMENT);
        put(calls, "reject", task(), reasons(WRITE, TOKEN, STATE), ADDRESS, TOKEN_ARGUMENT,
            REMARK_REQUIRED);
        put(calls, "fail", task(), holder(), ADDRESS, RECEIPT, TOKEN_ARGUMENT, REMARK_REQUIRED);
        put(calls, "withdraw", task(), reasons(WRITE, TOKEN, STATE), ADDRESS, TOKEN_ARGUMENT,
            REMARK);
    }

    /** REA-0010 catalogue "Acts on an instance". */
    private static void instanceActs(Map<String, Call> calls) {
        Shape instance = new Shape(TRANSITION, "INSTANCE", INSTANCE);
        put(calls, "start", new Shape("COLLECTION_COMPOUND", "INSTANCE", INSTANCE),
            reasons(WRITE), SCOPE, SELECTOR, TITLE_REQUIRED,
            "input:string:FIELDS:optional", TRIGGER, "items:array:FIELDS:optional", REFERENCES,
            VALUES);
        for (String closing : List.of("conclude", "instance_withdraw")) {
            put(calls, closing, instance,
                reasons(WRITE, TOKEN, STATE, "CHILDREN_UNFINISHED"), ADDRESS, TOKEN_ARGUMENT,
                CONFIRMATION, RETURN_TEXT, VERDICT, OUTCOME, TRANSLATION_BASIS);
        }
        for (String reference : List.of("reference_attach", "reference_detach")) {
            put(calls, reference, instance, reasons(WRITE, List.of(), STATE), ADDRESS,
                "kind:string:FIELDS:required", "value:string:FIELDS:required");
        }
    }

    /** REA-0010 catalogue "Calls that are not transitions", the writes. */
    private static void others(Map<String, Call> calls) {
        String apparatus = "apparatus:string:FIELDS:optional";
        String activity = "activity:string:FIELDS:optional";
        String concerns = "concerns:string:FIELDS:optional";
        put(calls, "create", new Shape("CREATE", "TASK", OBJECT),
            reasons(WRITE, List.of(KEY_REUSED), STATE), SCOPE, SELECTOR,
            "parent:string:TOP:optional", KEY, TITLE_REQUIRED, apparatus,
            activity, concerns, CRITERIA_LIST, FREE_FIELDS, OPTIONAL_TEXT, TRIGGER, REFERENCES,
            DUE_DATE);
        put(calls, "update", new Shape("FIELD_WRITE", "TASK", OBJECT),
            reasons(WRITE, TOKEN, STATE), ADDRESS, TOKEN_ARGUMENT, "clear:array:TOP:optional",
            "title:string:FIELDS:optional", apparatus, activity, concerns, CRITERIA_LIST,
            FREE_FIELDS, OPTIONAL_TEXT, DUE_DATE);
        put(calls, "delete", new Shape("ITEM_DELETE", "ADDRESS", List.of("address")),
            reasons(WRITE, TOKEN, STATE), ADDRESS, TOKEN_ARGUMENT);
        put(calls, "annotate", task(), reasons(WRITE, TOKEN, STATE, KEY_REUSED), ADDRESS,
            TOKEN_ARGUMENT, KEY, "part:string:FIELDS:required",
            "criterion:string:FIELDS:optional", "question:string:FIELDS:optional",
            RETURN_TEXT);
        put(calls, "relate", task(), reasons(WRITE, TOKEN, STATE), ADDRESS, TOKEN_ARGUMENT,
            "curated_in:string:FIELDS:required");
        put(calls, "unrelate", task(), reasons(WRITE, TOKEN, STATE), ADDRESS, TOKEN_ARGUMENT);
        // A tag leaves the conflict token as it is and takes none; a draft
        // takes no tag, which its state refuses.
        put(calls, "tag_attach", task(), reasons(WRITE, List.of(), STATE), ADDRESS, TAG);
        put(calls, "tag_detach", task(), reasons(WRITE, List.of(), STATE), ADDRESS, TAG);
    }

    /** The reads of the same catalogue (D39, D33, D40 to D42): no body, no write. */
    private static void reads(Map<String, Call> calls) {
        put(calls, "read", new Shape("ITEM_READ", "HEAD", OBJECT), reasons(List.of()),
            ADDRESS);
        put(calls, "query", new Shape("COLLECTION_READ", "LISTING", PAGED), reasons(PAGE),
            SCOPE, SELECTOR, "object:string:TOP:optional=task", "state:string:TOP:optional",
            "apparatus:string:TOP:optional", "bracket:string:TOP:optional",
            "address:string:TOP:optional", "tag:string:TOP:optional",
            "activity:string:TOP:optional", "verdict:string:TOP:optional",
            "outcome:string:TOP:optional", "due_until:string:TOP:optional",
            "overdue:string:TOP:optional", "reference:string:TOP:optional",
            "reference_kind:string:TOP:optional", "fields:object:TOP:optional", PAGE_SIZE,
            AFTER, SORT, DIRECTION);
        put(calls, "read_trace", new Shape(READ_CALL, "TRACE", PAGED), reasons(PAGE), ADDRESS,
            PAGE_SIZE, AFTER, SORT, DIRECTION);
        put(calls, "read_free_fields", new Shape(READ_CALL, "FREE_FIELDS", OBJECT),
            reasons(List.of()), ADDRESS);
        put(calls, "read_text", new Shape(READ_CALL, "TEXT", TEXTS), reasons(List.of()),
            ADDRESS, PART);
        put(calls, "read_own_text", new Shape(READ_CALL, "TEXT", TEXTS),
            reasons(List.of("CLAIM_HELD", "CLAIM_ABSENT")), ADDRESS, PART);
        put(calls, "read_definition", new Shape("COLLECTION_READ_CALL", "DEFINITION",
            List.of("fields")), reasons(List.of()), SCOPE, SELECTOR,
            "version:integer:TOP:optional");
    }

    /**
     * The two calls of the appendices of a task (D46): the append, which takes
     * a key and no conflict token and answers the task with the ordinal of its
     * appendix, and the read of them a page at a time, which a draft refuses
     * by its state and which takes no sort.
     */
    private static void appendices(Map<String, Call> calls) {
        put(calls, "appendix_attach", new Shape(TRANSITION, "APPENDED", with(OBJECT, "ordinal")),
            reasons(WRITE, List.of(KEY_REUSED), STATE), ADDRESS, KEY,
            TITLE_REQUIRED, "body:string:FIELDS:required");
        put(calls, "read_appendices", new Shape(READ_CALL, "APPENDICES", PAGED),
            reasons(List.of("PAGE_SIZE_REJECTED", "CURSOR_MALFORMED", "CURSOR_FOREIGN"), STATE),
            ADDRESS, PAGE_SIZE, AFTER);
    }

    /**
     * The two calls of the versions of the type of a selector (REA-0026 D28,
     * D29): custom methods on the collection, as {@code start} is, each
     * answering the version as {@code read_definition} answers it. {@code
     * define} takes under {@code fields} the members that read answers there
     * but the three the service assigns, each list entry with the members the
     * read answers for it and a schema entry with {@code many} and the
     * position of its {@code parent} beside them (REA-0027 D22);
     * {@code activate} takes the number of the draft as {@code version}, as
     * {@code read_definition} takes it, and is refused by the state of a
     * version that is or was in force.
     */
    private static void versions(Map<String, Call> calls) {
        Shape version = new Shape("COLLECTION_COMPOUND", "DEFINITION", List.of("fields"));
        String contract = "{field:string:required;required:boolean:required}";
        put(calls, "define", version, reasons(WRITE), SCOPE, SELECTOR,
            "verdict_required:boolean:FIELDS:required",
            "outcome_required:boolean:FIELDS:required",
            "outcome_labels:array:FIELDS:optional",
            "schema:array:FIELDS:optional{name:string:required;type:string:required;"
                + "enumeration:string:optional;many:boolean:optional=false;"
                + "parent:integer:optional}",
            "enumerations:array:FIELDS:optional{name:string:required;values:array:required}",
            "activities:array:FIELDS:optional{name:string:required;"
                + "verdict_required:boolean:required;outcome_required:boolean:required;"
                + "criteria_required:boolean:required;outcome_labels:array:optional;"
                + "result_contract:array:optional" + contract + ";"
                + "input_kind:string:required;may_ask:boolean:required}",
            "start_contract:array:FIELDS:optional" + contract);
        put(calls, "activate", version, reasons(WRITE, STATE), SCOPE, SELECTOR,
            "version:integer:TOP:required");
    }

    /**
     * The closed sets of values, by call and argument, a member of the
     * elements of a list by its path: the vocabularies of D25 and D34 for a
     * question, of D36 for an answer, of D38 for a return, of D39 for the
     * parts of a text, of D12 for the kinds of a reference, of D37 for the
     * parts an addendum supplements, and the pagination frame's sorts and
     * directions.
     */
    public static final Map<String, List<String>> VALUES_OF = values();

    private static Map<String, List<String>> values() {
        Map<String, List<String>> values = new LinkedHashMap<>();
        List<String> verdicts = List.of("green", "red", "question");
        List<String> kinds = List.of("item", "reference");
        List<String> parts = List.of("dispatch", "return", "thread", "addenda", "input");
        List<String> directions = List.of("asc", "desc");
        values.put("hold.reason", List.of("dependency", "external"));
        values.put("ask.questions.selection", List.of("none", "one", "many"));
        values.put("ask.questions.free_text", List.of("allowed", "not_allowed"));
        values.put("answer.outcome", List.of("answered", "declined"));
        values.put("deliver.verdict", verdicts);
        values.put("deliver.criteria.status", List.of("met", "not_met", "not_applicable"));
        values.put("conclude.verdict", verdicts);
        values.put("instance_withdraw.verdict", verdicts);
        values.put("reference_attach.kind", kinds);
        values.put("reference_detach.kind", kinds);
        values.put("annotate.part", List.of("dispatch", "answer"));
        values.put("read_text.part", parts);
        values.put("read_own_text.part", parts);
        values.put("read_trace.sort", List.of("id", "created_at"));
        values.put("read_trace.direction", directions);
        values.put("query.object", List.of("task", "instance"));
        values.put("query.verdict", verdicts);
        values.put("query.overdue", List.of("true"));
        values.put("query.reference_kind", kinds);
        values.put("query.sort", List.of("id", "created_at", "fields.<name>"));
        values.put("query.direction", directions);
        values.put("define.activities.input_kind", List.of("text", "parameters", "none"));
        return Collections.unmodifiableMap(values);
    }

    /** What a call answers: its effect class, the name of its shape and its members. */
    private record Shape(String effectClass, String name, List<String> members) {
    }

    private static Shape task() {
        return new Shape(TRANSITION, "TASK", OBJECT);
    }

    private static void put(Map<String, Call> calls, String verb, Shape shape,
                            Set<String> refusals, String... arguments) {
        calls.put("dispatch_" + verb, new Call(shape.effectClass(), shape.name(),
            shape.members(), refusals, List.of(arguments)));
    }

    /** The reasons every call meets, and those of the kinds given, and more by name. */
    private static Set<String> reasons(List<String> kind, String... more) {
        Set<String> all = new TreeSet<>(COMMON);
        all.addAll(kind);
        all.addAll(List.of(more));
        return Collections.unmodifiableSet(all);
    }

    /** The reasons of a write of two kinds, and more by name. */
    private static Set<String> reasons(List<String> write, List<String> kind, String... more) {
        Set<String> all = new TreeSet<>(reasons(write, more));
        all.addAll(kind);
        return Collections.unmodifiableSet(all);
    }

    /** The reasons of a holder's call that is fenced by the conflict token as well. */
    private static Set<String> holder() {
        Set<String> all = new TreeSet<>(reasons(WRITE, TOKEN, STATE));
        all.addAll(HOLDER);
        return Collections.unmodifiableSet(all);
    }

    private static List<String> with(List<String> members, String more) {
        List<String> all = new java.util.ArrayList<>(members);
        all.add(more);
        return List.copyOf(all);
    }
}
