/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.contract;

import ai.kumbuka.dispatch.CounterProbe;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The surface the catalogue of REA-0010 fixes, as fixed values.
 *
 * <p>Written by hand from {@code platform-specs}: the thirty-seven calls of the
 * catalogue of REA-0010 ("Transitions of a task", "Acts on an instance",
 * "Calls that are not transitions") and the two of the path for versions of
 * REA-0026 (D28), and what each call takes from the
 * realization decisions that fix its arguments: D15 for the free fields, D30 for the trigger and the
 * references of the short form of {@code create}, D34 for the bundle of
 * {@code ask}, D36 for the answer, D38 for {@code deliver}, {@code rework} and
 * {@code accept}, D39 for the five reads, D32 for the two withdrawals, D46
 * for the two calls of the appendices, and
 * DEC-0041 C1 for the conflict token every write on an existing object takes
 * but {@code claim} and {@code release}, whose receipt is the proof of hold.
 * The filters of {@code query} are the ones the description of the call in the
 * contract copy names, and its page is the request of the platform's
 * pagination frame (ADR-0049). Never read from the declaration: a test whose
 * expectation comes from the thing it checks asserts that one copy equals
 * itself.
 */
@CounterProbe
public final class TargetSurface {

    private TargetSurface() {
    }

    private static final String ADDRESS = "address";
    private static final String SCOPE = "scope";
    private static final String SELECTOR = "selector";
    private static final String TOKEN = "conflict_token";
    private static final String RECEIPT = "receipt";
    private static final String DURATION = "duration";
    private static final String KEY = "idempotency_key";
    private static final String CONFIRMATION = "confirmation";
    private static final String REMARK = "remark";
    private static final String TEXT = "text";
    private static final String TITLE = "title";
    private static final String VERDICT = "verdict";
    private static final String OUTCOME = "outcome";
    private static final String TRANSLATION_BASIS = "translation_basis";
    private static final String CRITERIA = "criteria";
    private static final String FREE_FIELDS = "free_fields";
    private static final String PART = "part";
    private static final String PAGE_SIZE = "page_size";
    private static final String AFTER = "after";
    private static final String SORT = "sort";
    private static final String DIRECTION = "direction";
    private static final String TRIGGER = "trigger";
    private static final String REFERENCES = "references";
    private static final String DUE_DATE = "due_date";
    private static final String APPARATUS = "apparatus";
    private static final String ACTIVITY = "activity";
    private static final String CONCERNS = "concerns";
    private static final String TAG = "tag";

    /**
     * The fifteen transitions of a task, REA-0010 catalogue "Transitions of a
     * task", in its order.
     */
    public static final List<String> TRANSITIONS = List.of(
        "send", "claim", "release", "defer", "renew", "ask", "answer",
        "hold", "resume", "deliver", "rework", "accept", "reject", "fail", "withdraw");

    /** The five acts on an instance, REA-0010 catalogue "Acts on an instance". */
    public static final List<String> INSTANCE_ACTS = List.of(
        "start", "conclude", "instance_withdraw", "reference_attach", "reference_detach");

    /**
     * The calls that are not transitions and write, REA-0010 catalogue "Calls
     * that are not transitions", in its order, but the two on the tags.
     */
    public static final List<String> OTHERS = List.of(
        "create", "update", "delete", "annotate", "relate", "unrelate");

    /** The two calls on the tags of a task, of the same catalogue: no transitions. */
    public static final List<String> TAGS = List.of("tag_attach", "tag_detach");

    /** The seven reads of the same catalogue (D39, D40, D33), in its order. */
    public static final List<String> READS = List.of(
        "read", "query", "read_trace", "read_free_fields", "read_text", "read_own_text",
        "read_definition");

    /**
     * The two calls of the appendices of a task (D46): the one that appends
     * an appendix, and the read of them.
     */
    public static final List<String> APPENDICES = List.of("appendix_attach", "read_appendices");

    /**
     * The two calls of the versions of the type of a selector (REA-0026 D28):
     * the one that writes a draft, and the one that puts it in force.
     */
    public static final List<String> VERSIONS = List.of("define", "activate");

    /**
     * Every call on REST, the thirty-seven of the catalogue of REA-0010 and
     * the two of REA-0026.
     */
    public static final List<String> REST = concat(TRANSITIONS, INSTANCE_ACTS, OTHERS, TAGS,
        READS, APPENDICES, VERSIONS);

    /** Every call on the assistant surface: {@code dispatch_<verb>}. */
    public static final List<String> MCP = REST.stream().map(v -> "dispatch_" + v).toList();

    /** One call's arguments: what stands at the top level, and what under {@code fields}. */
    public record Arguments(List<String> top, List<String> fields) {
    }

    /**
     * The arguments of every call of the catalogue, by its REST name.
     * "address" names the target, and "conflict_token", "receipt", "duration",
     * "idempotency_key" and "confirmation" are the transport artefacts; what
     * a call writes stands under {@code fields}. {@code create}, {@code update}
     * and {@code deliver} take the free fields of D15, the return's named as
     * {@code create} names them (D38).
     */
    public static final Map<String, Arguments> ARGUMENTS = arguments();

    private static Map<String, Arguments> arguments() {
        Map<String, Arguments> table = new LinkedHashMap<>();
        // Transitions of a task. A holder's call carries its receipt, and every
        // one but release the conflict token (DEC-0041 C1); claim takes neither.
        table.put("send", top(ADDRESS, TOKEN));
        table.put("claim", top(ADDRESS, DURATION, KEY));
        table.put("release", new Arguments(List.of(ADDRESS, RECEIPT), List.of(REMARK)));
        table.put("defer", new Arguments(List.of(ADDRESS, RECEIPT, TOKEN),
            List.of("not_before", REMARK)));
        table.put("renew", top(ADDRESS, RECEIPT, TOKEN, DURATION));
        // D34: the bundle and its mark of a person.
        table.put("ask", new Arguments(List.of(ADDRESS, RECEIPT, TOKEN),
            List.of("questions", "human_required")));
        // D36: no receipt, the answerer is not the holder.
        table.put("answer", new Arguments(List.of(ADDRESS, TOKEN), List.of(OUTCOME, "answers")));
        table.put("hold", new Arguments(List.of(ADDRESS, RECEIPT, TOKEN),
            List.of("reason", REMARK)));
        table.put("resume", top(ADDRESS, RECEIPT, TOKEN, DURATION));
        // D38: the return, with the free fields named as create names them.
        table.put("deliver", new Arguments(List.of(ADDRESS, RECEIPT, TOKEN),
            List.of(TEXT, VERDICT, OUTCOME, TRANSLATION_BASIS, CRITERIA, "values", FREE_FIELDS)));
        table.put("rework", new Arguments(List.of(ADDRESS, TOKEN), List.of(REMARK)));
        table.put("accept", top(ADDRESS, TOKEN));
        table.put("reject", new Arguments(List.of(ADDRESS, TOKEN), List.of(REMARK)));
        table.put("fail", new Arguments(List.of(ADDRESS, RECEIPT, TOKEN), List.of(REMARK)));
        table.put("withdraw", new Arguments(List.of(ADDRESS, TOKEN), List.of(REMARK)));
        // Acts on an instance: a start with its title, input text, trigger,
        // references of both kinds (D12) and values; a closing with its return.
        table.put("start", new Arguments(List.of(SCOPE, SELECTOR),
            List.of(TITLE, "input", TRIGGER, "items", REFERENCES, "values")));
        Arguments closing = new Arguments(List.of(ADDRESS, TOKEN, CONFIRMATION),
            List.of(TEXT, VERDICT, OUTCOME, TRANSLATION_BASIS));
        table.put("conclude", closing);
        table.put("instance_withdraw", closing);
        Arguments reference = new Arguments(List.of(ADDRESS), List.of("kind", "value"));
        table.put("reference_attach", reference);
        table.put("reference_detach", reference);
        // Calls that are not transitions: the draft, with free fields (D15),
        // the trigger and references of the short form (D30), and the due
        // date of the task (D47).
        table.put("create", new Arguments(List.of(SCOPE, SELECTOR, "parent", KEY),
            List.of(TITLE, APPARATUS, ACTIVITY, CONCERNS, CRITERIA, FREE_FIELDS, TEXT, TRIGGER,
                REFERENCES, DUE_DATE)));
        table.put("update", new Arguments(List.of(ADDRESS, TOKEN, "clear"),
            List.of(TITLE, APPARATUS, ACTIVITY, CONCERNS, CRITERIA, FREE_FIELDS, TEXT,
                DUE_DATE)));
        table.put("delete", top(ADDRESS, TOKEN));
        table.put("annotate", new Arguments(List.of(ADDRESS, TOKEN, KEY),
            List.of(PART, "criterion", "question", TEXT)));
        table.put("relate", new Arguments(List.of(ADDRESS, TOKEN), List.of("curated_in")));
        table.put("unrelate", top(ADDRESS, TOKEN));
        // The tag is what the call writes, so it stands under fields.
        table.put("tag_attach", new Arguments(List.of(ADDRESS), List.of(TAG)));
        table.put("tag_detach", new Arguments(List.of(ADDRESS), List.of(TAG)));
        // The reads (D39). The filters of query are those its description in
        // the contract copy names; fields narrows instances by control field,
        // due_until and overdue tasks by their due date (D47).
        table.put("read", top(ADDRESS));
        table.put("query", top(SCOPE, SELECTOR, "object", "state", APPARATUS, "bracket", ADDRESS,
            TAG, ACTIVITY, VERDICT, OUTCOME, "due_until", "overdue", "reference", "reference_kind",
            "fields", PAGE_SIZE, AFTER, SORT, DIRECTION));
        table.put("read_trace", top(ADDRESS, PAGE_SIZE, AFTER, SORT, DIRECTION));
        table.put("read_free_fields", top(ADDRESS));
        table.put("read_text", top(ADDRESS, PART));
        table.put("read_own_text", top(ADDRESS, PART));
        table.put("read_definition", top(SCOPE, SELECTOR, "version"));
        // The appendices (D46): an append takes a key and no token, and writes
        // its title and body under fields; the read pages as ADR-0049 has it.
        table.put("appendix_attach", new Arguments(List.of(ADDRESS, KEY),
            List.of(TITLE, "body")));
        table.put("read_appendices", top(ADDRESS, PAGE_SIZE, AFTER));
        // The versions of the type of a selector (REA-0026 D28): define writes
        // under fields what the read of a definition answers there but the
        // three the service assigns; activate names the draft by its number.
        table.put("define", new Arguments(List.of(SCOPE, SELECTOR),
            List.of("verdict_required", "outcome_required", "outcome_labels", "schema",
                "enumerations", "activities", "start_contract")));
        table.put("activate", top(SCOPE, SELECTOR, "version"));
        return java.util.Collections.unmodifiableMap(table);
    }

    /** The arguments {@code remark} is mandatory on (catalogue, D38): a closing or a send-back. */
    public static final List<String> REMARK_REQUIRED = List.of("fail", "reject", "rework");

    /**
     * Concept section 3.5, worded positively under DEC-0043 R21 (the concept
     * follows this wording), with the sentence about the text of D39. The line
     * breaks and the paragraphs of the document's code blocks are its layout:
     * the words are compared, whitespace collapsed, as the contract copy's are.
     */
    public static final String CLAIM_DESCRIPTION =
        "Takes up one open task and makes you its holder. Moves the task from open to "
            + "active (intermediate). Call as an executor, naming the task by its address.\n\n"
            + "Returns a receipt and the end of your hold. Keep the receipt: every later "
            + "call on this task needs it.\n\n"
            + "The task's text comes from dispatch_read_own_text, or dispatch_read_text where "
            + "you read every text, part \"dispatch\": read it next, "
            + "before you start working.\n\n"
            + "Your hold lasts 30 minutes, or the duration you state; extend it with "
            + "dispatch_renew.";

    /** The sentence about the text in the description of a take-up (D39). */
    public static final String THE_TEXT_SENTENCE =
        "The task's text comes from dispatch_read_own_text, or dispatch_read_text where you "
            + "read every text, part \"dispatch\": read it next, "
            + "before you start working.";

    /**
     * The first entry of {@code next} after a claim, for a holder that reads
     * its own texts (D39): the executor of the interim mapping.
     */
    public static final String FIRST_NEXT_CALL = "dispatch_read_own_text";

    /** The first entry of {@code next} after a claim, for a holder that reads every text. */
    public static final String FIRST_NEXT_CALL_EVERY_TEXT = "dispatch_read_text";

    /** What that first entry says it does (concept section 3.5, word for word). */
    public static final String FIRST_NEXT_DOES =
        "Reads the commission: the task's text, the work this claim takes on. Call it next, "
            + "before you start the work.";

    private static Arguments top(String... names) {
        return new Arguments(List.of(names), List.of());
    }

    @SafeVarargs
    private static List<String> concat(List<String>... parts) {
        List<String> all = new ArrayList<>();
        for (List<String> part : parts) {
            all.addAll(part);
        }
        return List.copyOf(all);
    }
}
