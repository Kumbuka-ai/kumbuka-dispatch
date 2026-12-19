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
import java.util.Locale;
import java.util.Map;

/**
 * A task as {@code read} answers it: as a transition answers it, and the
 * members of its control besides (C6.1, D39). No text, no free field, no uuid
 * and no actor: the head names the texts the task has by their type and
 * suffix, and how the caller stands to the holder, never who the holder is.
 *
 * @param view        the task as a transition answers it: its place, its
 *                    state with its attributes, its token and the calls open
 * @param title       its title; absent on a task whose stock recorded none
 * @param apparatus   the role it is addressed to (D16); absent where it names none
 * @param activity    the name of its activity; absent where it has none
 * @param dueDate     the day it is due; absent where none was named (D47)
 * @param holder      how the caller stands to the holder of the task
 * @param lapseCount  how many of its holdings lapsed
 * @param parked      whether its lapses parked it
 * @param criteria    the identifiers of the criteria of its commission, or of
 *                    its draft, in their order
 * @param bundle      the control of the bundle it waits on; absent but on a
 *                    task on hold for a question
 * @param delivery    the delivery that waits for its judgement on a delivered
 *                    task, or that holds on a task closed as accepted; absent
 *                    on every other task
 * @param texts       the texts it has, by type and suffix, in the order of the
 *                    acts that wrote them
 * @param references  the tags it carries, the task it was curated into (D40)
 *                    and the number of its appendices (D46)
 * @param added       the members a build adds to the creation of a task, as the
 *                    reader of the added members returns them, by their declared
 *                    names; empty in the community build (REA-0029 D10)
 */
public record TaskHeadView(TaskView view, @Nullable String title, @Nullable String apparatus,
                           @Nullable String activity, @Nullable LocalDate dueDate,
                           Holder holder, int lapseCount,
                           boolean parked, List<String> criteria, @Nullable Bundle bundle,
                           @Nullable DeliveryHead delivery, List<TextHead> texts,
                           References references, Map<String, Object> added) {

    public TaskHeadView {
        criteria = List.copyOf(criteria);
        texts = List.copyOf(texts);
        added = Collections.unmodifiableMap(new LinkedHashMap<>(added));
    }

    /** The head of a task without an added member. */
    public TaskHeadView(TaskView view, @Nullable String title, @Nullable String apparatus,
                        @Nullable String activity, @Nullable LocalDate dueDate, Holder holder,
                        int lapseCount, boolean parked, List<String> criteria,
                        @Nullable Bundle bundle, @Nullable DeliveryHead delivery,
                        List<TextHead> texts, References references) {
        this(view, title, apparatus, activity, dueDate, holder, lapseCount, parked, criteria,
            bundle, delivery, texts, references, Map.of());
    }

    /**
     * The references a task carries that its head names (D40): the tokens of
     * its tags, in the order of their characters, and the complete address of
     * the task it was curated into; and beside them how many appendices it
     * carries (D46), whose texts its read of appendices answers.
     *
     * @param tags       the tokens of its tags; empty where it carries none
     * @param curatedIn  the complete address of the task it was curated into;
     *                   absent where it carries no curation
     * @param appendices the number of its appendices; 0 where it carries none
     */
    public record References(List<String> tags, @Nullable String curatedIn, long appendices) {

        /** No tag, no curation and no appendix. */
        public static final References NONE = new References(List.of(), null, 0);

        public References {
            tags = List.copyOf(tags);
        }
    }

    /** How the caller stands to the holder of a task: it holds it, another does, or none does. */
    public enum Holder {
        SELF, OTHER, NOBODY;

        /** The value as the wire carries it. */
        public String wireName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * The control of an open bundle of questions (D25, D26): whether a person
     * answers it, and per question its control, never its text.
     *
     * @param humanRequired whether the bundle needs the answer of a person
     * @param questions     its questions, in their order
     */
    public record Bundle(boolean humanRequired, List<BundleQuestion> questions) {

        public Bundle {
            questions = List.copyOf(questions);
        }
    }

    /**
     * One question of a bundle, by its control.
     *
     * @param id        the asker's identifier
     * @param selection how many options an answer chooses
     * @param freeText  whether an answer may be free text: {@code allowed} or
     *                  {@code not_allowed}, as an ask names it
     * @param required  whether the question needs an answer
     * @param options   its options, each by its identifier and its label
     */
    public record BundleQuestion(String id, String selection, String freeText, boolean required,
                                 List<Option> options) {

        public BundleQuestion {
            options = List.copyOf(options);
        }
    }

    /** One option of a question: its identifier and its label. */
    public record Option(String id, String label) {
    }

    /**
     * A delivery, by its control: never its return, its basis or an evidence.
     *
     * @param verdict  its verdict; absent where none was given
     * @param outcome  its outcome label; absent where none was given
     * @param criteria the status it reports per criterion of the commission
     * @param values   the values of the control fields it wrote, by field name
     */
    public record DeliveryHead(@Nullable String verdict, @Nullable String outcome,
                               List<Report> criteria, Map<String, Object> values) {

        public DeliveryHead {
            criteria = List.copyOf(criteria);
            values = Collections.unmodifiableMap(new LinkedHashMap<>(values));
        }
    }

    /** The status a delivery reports on one criterion. */
    public record Report(String criterion, String status) {
    }

    /**
     * A text an object has, by its type and, for an addendum, its suffix;
     * never its content.
     *
     * @param type   the type of the text, or of the text an addendum supplements
     * @param suffix the letter of an addendum, a, b and so on in the order of
     *               the acts; absent on a text that is no addendum
     */
    public record TextHead(String type, @Nullable String suffix) {

        /** The text head as the wire carries it: its type, and its suffix where it has one. */
        Map<String, Object> fields() {
            Map<String, Object> head = new LinkedHashMap<>();
            head.put("type", type);
            if (suffix != null) {
                head.put("suffix", suffix);
            }
            return head;
        }
    }

    /**
     * The fields of the answer, in their order: those of a transition, and the
     * members of the control after them; the one mapping of a task to the
     * {@code fields} a read answers (C7.1). A member without a value is left
     * out, never empty.
     */
    public Map<String, Object> fields() {
        Map<String, Object> fields = new LinkedHashMap<>(view.fields());
        putPresent(fields, "title", title);
        putPresent(fields, "apparatus", apparatus);
        putPresent(fields, "activity", activity);
        putPresent(fields, "due_date", dueDate == null ? null : dueDate.toString());
        fields.put("holder", holder.wireName());
        fields.put("lapse_count", lapseCount);
        fields.put("parked", parked);
        fields.put("criteria", criteria);
        if (bundle != null) {
            fields.put("bundle", bundleFields(bundle));
        }
        if (delivery != null) {
            fields.put("delivery", deliveryFields(delivery));
        }
        if (!references.tags().isEmpty()) {
            fields.put("tags", references.tags());
        }
        putPresent(fields, "curated_in", references.curatedIn());
        if (references.appendices() > 0) {
            fields.put("appendices", references.appendices());
        }
        fields.put("texts", texts.stream().map(TextHead::fields).toList());
        putAdded(fields, added);
        return Collections.unmodifiableMap(fields);
    }

    /**
     * Puts the added members of a task or an instance after the members its
     * read answers itself (REA-0029 D10); a name the read answers itself is a
     * defect of the reader of the added members.
     */
    static void putAdded(Map<String, Object> fields, Map<String, Object> added) {
        added.forEach((name, value) -> {
            if (fields.containsKey(name)) {
                throw new IllegalStateException("the reader of the added members answers a "
                    + "member the read answers itself: " + name);
            }
            fields.put(name, value);
        });
    }

    private static Map<String, Object> bundleFields(Bundle bundle) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("human_required", bundle.humanRequired());
        List<Map<String, Object>> questions = new ArrayList<>();
        for (BundleQuestion question : bundle.questions()) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("id", question.id());
            entry.put("selection", question.selection());
            entry.put("free_text", question.freeText());
            entry.put("required", question.required());
            entry.put("options", question.options().stream()
                .map(option -> Map.<String, Object>of("id", option.id(), "label", option.label()))
                .toList());
            questions.add(entry);
        }
        fields.put("questions", questions);
        return fields;
    }

    private static Map<String, Object> deliveryFields(DeliveryHead delivery) {
        Map<String, Object> fields = new LinkedHashMap<>();
        putPresent(fields, "verdict", delivery.verdict());
        putPresent(fields, "outcome", delivery.outcome());
        fields.put("criteria", delivery.criteria().stream()
            .map(report -> Map.<String, Object>of("criterion", report.criterion(),
                "status", report.status()))
            .toList());
        fields.put("values", delivery.values());
        return fields;
    }

    private static void putPresent(Map<String, Object> fields, String name,
                                   @Nullable Object value) {
        if (value != null) {
            fields.put(name, value);
        }
    }
}
