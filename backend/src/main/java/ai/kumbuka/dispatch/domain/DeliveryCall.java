/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What the three calls of a delivery hand in to {@link DeliveryService}
 * (REA-0010 D38): the delivery with its return, the rework with its remark,
 * the acceptance with its token, and the check of the reports on criteria the
 * kernel applies against the commission in force. Plain values, written once
 * for the kernel and the surface that reads them.
 */
public final class DeliveryCall {

    private DeliveryCall() {
    }

    /**
     * What a delivery hands in.
     *
     * @param receipt       the receipt the holder presents
     * @param conflictToken the token of the caller's last answer; absent where
     *                      none arrived, which is refused
     * @param returned      the return, in the form the surface read it
     */
    public record Deliver(String receipt, @Nullable String conflictToken, Returned returned) {
    }

    /**
     * The return of a delivery, in the form the surface read it: the parts the
     * kernel holds against the result contract of the activity once the
     * state, the holder and the token let the call through.
     *
     * @param text             the return, of at least one character
     * @param verdict          the verdict; absent where none is given
     * @param outcome          the outcome label; absent where none is given
     * @param translationBasis the translation basis of the label; absent where none is given
     * @param criteria         the check of the criteria the return reports
     *                         against the commission in force
     * @param values           the values of control fields, by field name; a
     *                         value of {@code null} is a value not sent (C7.4)
     * @param freeFields       the free fields of the return; absent where none arrived
     */
    public record Returned(String text, @Nullable String verdict, @Nullable String outcome,
                           @Nullable String translationBasis, Criteria criteria,
                           Map<String, Object> values, @Nullable Map<String, Object> freeFields) {

        public Returned {
            values = Collections.unmodifiableMap(new LinkedHashMap<>(values));
        }
    }

    /**
     * A criterion of the commission in force, as a delivery reports on it.
     *
     * @param id         its surrogate
     * @param identifier the identifier the service gave it: {@code c1}, {@code c2} and so on
     * @param place      its place in the commission, from 1
     */
    public record Commissioned(long id, String identifier, int place) {
    }

    /**
     * What a delivery reports for one criterion of the commission in force.
     *
     * @param criterion the criterion
     * @param status    its status: {@code met}, {@code not_met} or {@code not_applicable}
     * @param evidence  the evidence; absent where none was given
     */
    public record Reported(Commissioned criterion, String status, @Nullable String evidence) {
    }

    /**
     * The check of the criteria a return reports against the commission in
     * force, made under the task's lock once the state, the holder and the
     * token let the call through (D21, I15).
     */
    @FunctionalInterface
    public interface Criteria {

        /**
         * The reports, each resolved to its criterion, or the typed refusal of
         * the first that breaks a rule.
         *
         * @param commission the criteria of the commission in force, in their order
         * @param required   whether the activity requires a report on every one
         */
        List<Reported> against(List<Commissioned> commission, boolean required);
    }

    /**
     * What a rework hands in.
     *
     * @param conflictToken the token of the caller's last answer; absent where
     *                      none arrived, which is refused
     * @param remark        what to change, kept as content of the act
     */
    public record Rework(@Nullable String conflictToken, String remark) {
    }

    /**
     * What an acceptance hands in.
     *
     * @param conflictToken the token of the caller's last answer; absent where
     *                      none arrived, which is refused
     */
    public record Accept(@Nullable String conflictToken) {
    }
}
