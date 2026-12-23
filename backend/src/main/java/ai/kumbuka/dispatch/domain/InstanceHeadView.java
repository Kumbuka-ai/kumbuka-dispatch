/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * An instance as {@code read} answers it: as an act on it answers it, and the
 * members of its control besides (C6.1, D18, D19, D39). No text, no free
 * field, no uuid and no actor.
 *
 * @param view       the instance as an act on it answers it
 * @param trigger    the trigger reference its start was given, unchanged;
 *                   absent where it was given none
 * @param references the references it carries, by kind and value, in the
 *                   order they were set; its trigger stands apart
 * @param values     its values in force, one per field
 * @param outcome    the outcome label of the return of its closing; absent
 *                   while it runs, and where its return names none
 * @param texts      the texts it has, by type: its input and its return
 * @param added      the members a build adds to the start of an instance, as the
 *                   reader of the added members returns them, by their declared
 *                   names; empty in the community build (REA-0029 D10)
 */
public record InstanceHeadView(InstanceView view, @Nullable String trigger,
                               List<Reference> references, List<Value> values,
                               @Nullable String outcome, List<TaskHeadView.TextHead> texts,
                               Map<String, Object> added) {

    public InstanceHeadView {
        references = List.copyOf(references);
        values = List.copyOf(values);
        texts = List.copyOf(texts);
        added = Collections.unmodifiableMap(new LinkedHashMap<>(added));
    }

    /** The head of an instance without an added member. */
    public InstanceHeadView(InstanceView view, @Nullable String trigger,
                            List<Reference> references, List<Value> values,
                            @Nullable String outcome, List<TaskHeadView.TextHead> texts) {
        this(view, trigger, references, values, outcome, texts, Map.of());
    }

    /** A reference an instance carries: its kind and its value. */
    public record Reference(String kind, String value) {
    }

    /**
     * A value in force for an instance (D18).
     *
     * @param field      the name of its control field
     * @param value      the value, in its field's type; of a field marked
     *                   many the list in force, in the order of its places
     * @param writtenAt  when the act that wrote it was made
     * @param acceptedAt when the acceptance that put it in force was made;
     *                   absent for a value the start or an {@code added_call}
     *                   wrote
     */
    public record Value(String field, Object value, Instant writtenAt,
                        @Nullable Instant acceptedAt) {
    }

    /**
     * The fields of the answer, in their order: those of an act on the
     * instance, and the members of the control after them; the one mapping
     * of an instance to the {@code fields} a read answers (C7.1). A member
     * without a value is left out, never empty.
     */
    public Map<String, Object> fields() {
        Map<String, Object> fields = new LinkedHashMap<>(view.fields());
        if (trigger != null) {
            fields.put("trigger", trigger);
        }
        fields.put("references", references.stream()
            .map(reference -> Map.<String, Object>of("kind", reference.kind(),
                "value", reference.value()))
            .toList());
        fields.put("values", values.stream().map(InstanceHeadView::valueFields).toList());
        if (outcome != null) {
            fields.put("outcome", outcome);
        }
        fields.put("texts", texts.stream().map(TaskHeadView.TextHead::fields).toList());
        TaskHeadView.putAdded(fields, added);
        return Collections.unmodifiableMap(fields);
    }

    private static Map<String, Object> valueFields(Value value) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("field", value.field());
        fields.put("value", value.value());
        fields.put("written_at", value.writtenAt());
        if (value.acceptedAt() != null) {
            fields.put("accepted_at", value.acceptedAt());
        }
        return fields;
    }
}
