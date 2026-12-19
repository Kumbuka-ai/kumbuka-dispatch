/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.adapter.payload;

import ai.kumbuka.dispatch.domain.DeliveryCall;
import ai.kumbuka.dispatch.domain.TaskAddress;
import ai.kumbuka.dispatch.surface.ProcessVerb;
import ai.kumbuka.dispatch.surface.Surface;
import ai.kumbuka.dispatch.surface.VerbName;

import java.util.Map;

/**
 * The form check of the three calls of a delivery, {@code deliver}, {@code
 * rework} and {@code accept}: their arguments closed against the declaration
 * and read into what the verb surface takes, as {@link CallForm} reads every
 * other call (C1.2), with the same checks of the top level and of {@code
 * fields} ({@link FieldsForm}). Every refusal here is decided without knowing
 * a scope and answers 400 before anything else is read (C1.3), and names
 * declared arguments only, never a value the caller sent (DEC-0043 R18, R19).
 */
public final class DeliveryCallForm {

    private static final String CONFLICT_TOKEN = "conflict_token";
    private static final String TEXT = "text";
    private static final String VERDICT = "verdict";
    private static final String OUTCOME = "outcome";
    private static final String TRANSLATION_BASIS = "translation_basis";
    private static final String CRITERIA = "criteria";
    private static final String VALUES = "values";
    private static final String FREE_FIELDS = "free_fields";
    private static final String REMARK = "remark";

    private DeliveryCallForm() {
    }

    /** The arguments of {@code deliver}, read. */
    public record Deliver(TaskAddress address, DeliveryCall.Deliver deliver)
            implements CallForm.InScope {
        @Override
        public String scope() {
            return address.instance().scope();
        }
    }

    /** The arguments of {@code rework}, read. */
    public record Rework(TaskAddress address, DeliveryCall.Rework rework)
            implements CallForm.InScope {
        @Override
        public String scope() {
            return address.instance().scope();
        }
    }

    /** The arguments of {@code accept}, read. */
    public record Accept(TaskAddress address, DeliveryCall.Accept accept)
            implements CallForm.InScope {
        @Override
        public String scope() {
            return address.instance().scope();
        }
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
        VerbName call = verb.verbName(surface);
        Map<String, Object> present = CallForm.closed(verb, call, given);
        TaskAddress address = CallForm.task(verb, call, present);
        String receipt = CallForm.receipt(verb, call, present);
        String conflictToken = CallForm.optionalTop(verb, call, present, CONFLICT_TOKEN);
        FieldsForm fields = FieldsForm.read(verb, call, present);
        String text = fields.filled(TEXT);
        String verdict = fields.optionalOneOf(VERDICT);
        String outcome = fields.optionalText(OUTCOME);
        String translationBasis = fields.optionalFilled(TRANSLATION_BASIS);
        DeliveryForm criteria = DeliveryForm.read(call, verb.declaredField(CRITERIA),
            ProcessVerb.CREATE.declaredField(CRITERIA), fields.members().get(CRITERIA));
        return new Deliver(address, new DeliveryCall.Deliver(receipt, conflictToken,
            new DeliveryCall.Returned(text, verdict, outcome, translationBasis, criteria,
                fields.object(VALUES), fields.optionalObject(FREE_FIELDS))));
    }

    /** Reads the arguments of {@code rework}, or refuses their form: its remark is required. */
    public static Rework rework(Surface surface, Map<String, Object> given) {
        ProcessVerb verb = ProcessVerb.REWORK;
        VerbName call = verb.verbName(surface);
        Map<String, Object> present = CallForm.closed(verb, call, given);
        TaskAddress address = CallForm.task(verb, call, present);
        String conflictToken = CallForm.optionalTop(verb, call, present, CONFLICT_TOKEN);
        return new Rework(address, new DeliveryCall.Rework(conflictToken,
            FieldsForm.read(verb, call, present).text(REMARK)));
    }

    /** Reads the arguments of {@code accept}, or refuses their form: its address and its token. */
    public static Accept accept(Surface surface, Map<String, Object> given) {
        ProcessVerb verb = ProcessVerb.ACCEPT;
        VerbName call = verb.verbName(surface);
        Map<String, Object> present = CallForm.closed(verb, call, given);
        TaskAddress address = CallForm.task(verb, call, present);
        return new Accept(address, new DeliveryCall.Accept(
            CallForm.optionalTop(verb, call, present, CONFLICT_TOKEN)));
    }
}
