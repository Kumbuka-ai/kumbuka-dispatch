/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.adapter.payload;

import ai.kumbuka.dispatch.domain.DeliveryService;
import ai.kumbuka.dispatch.surface.Argument;
import ai.kumbuka.dispatch.surface.ArgumentPath;
import ai.kumbuka.dispatch.surface.Form;
import ai.kumbuka.dispatch.surface.Refusal;
import ai.kumbuka.dispatch.surface.SurfaceException;
import ai.kumbuka.dispatch.surface.VerbName;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The check of the criteria a delivery reports: the one place that holds the
 * reports to their form and, against the commission in force, to the rules of
 * REA-0010 D38 and data model A.11 (I15), beside {@link BundleForm} and {@link
 * AnswerForm}.
 *
 * <p>In two steps, because the second needs what the first may not wait for.
 * {@link #read} takes the form of {@code fields.criteria} before anything else
 * is read (C1.2, C1.3): a list of objects, each closed against the members
 * {@code criteria} declares for its elements (D35) -- {@code criterion} and
 * {@code status} required, {@code status} one of its declared values, {@code
 * evidence} a text of at least one character. {@link #against} holds the
 * reports to the commission in force on the task, which the kernel reads under
 * the task's lock and hands in only once the state, the holder and the token
 * let the call through: every report names a criterion of that commission by
 * the identifier the service gave it, each criterion once, and where the
 * activity requires criteria, every criterion of the commission has a report.
 *
 * <p>Every departure is refused here, typed, so that none meets a key of the
 * store first: a part that is missing as {@code ARGUMENT_MISSING}, a key a
 * report does not declare as {@code ARGUMENT_UNKNOWN} with the members it
 * declares, and every other as {@code ARGUMENT_INVALID}. Each refusal names the
 * path of the part, such as {@code fields.criteria[1].criterion}, and never a
 * value the caller sent: no identifier, no status, no evidence. A criterion
 * left without a report is named by its place in the commission, as the path
 * its draft sent it under. JSON {@code null} is a part not sent (C7.4).
 */
final class DeliveryForm implements DeliveryService.Criteria {

    private static final String CRITERION = "criterion";
    private static final String STATUS = "status";
    private static final String EVIDENCE = "evidence";

    /**
     * One report, read in its form.
     *
     * @param at        the path of the report
     * @param criterion the identifier of the criterion it reports on
     * @param status    its status, one of the declared values
     * @param evidence  its evidence, of at least one character; absent where none arrived
     */
    private record Given(ArgumentPath at, String criterion, String status,
                         @Nullable String evidence) {
    }

    private final VerbName call;
    private final ArgumentPath criteria;
    private final Argument.Elements elements;
    private final Argument commissioned;

    /** The reports as they arrived; empty where {@code fields.criteria} did not arrive. */
    private final List<Given> given;

    private DeliveryForm(VerbName call, Argument criteria, Argument commissioned,
                         List<Given> given) {
        this.call = call;
        this.criteria = ArgumentPath.of(criteria);
        this.elements = BundleForm.elementsOf(criteria);
        this.commissioned = commissioned;
        this.given = given;
    }

    /**
     * The reports, read in their form, or the refusal of the first part
     * outside it; their rules against the commission wait for {@link #against}.
     *
     * @param criteria     the declared argument {@code criteria} of {@code deliver},
     *                     with its elements
     * @param commissioned the declared argument {@code criteria} of the draft, under
     *                     which a criterion of the commission is named by its place
     * @param value        what arrived under {@code fields.criteria}; absent where nothing did
     */
    static DeliveryForm read(VerbName call, Argument criteria, Argument commissioned,
                             @Nullable Object value) {
        if (value == null) {
            return new DeliveryForm(call, criteria, commissioned, List.of());
        }
        ArgumentPath path = ArgumentPath.of(criteria);
        if (!(value instanceof List<?> list)) {
            throw new SurfaceException(Refusal.argumentInvalid(call, path, Form.CRITERIA));
        }
        Argument.Elements elements = BundleForm.elementsOf(criteria);
        List<Given> read = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            read.add(report(call, path.at(i), elements, list.get(i)));
        }
        return new DeliveryForm(call, criteria, commissioned, List.copyOf(read));
    }

    /** One report in its form: a closed object with its criterion, status and evidence. */
    private static Given report(VerbName call, ArgumentPath at, Argument.Elements elements,
                                @Nullable Object value) {
        Map<String, Object> report = BundleForm.object(call, at, elements, value);
        String criterion = string(call, at.member(elements.member(CRITERION)),
            report.get(CRITERION));
        Argument statusMember = elements.member(STATUS);
        ArgumentPath statusAt = at.member(statusMember);
        String status = string(call, statusAt, report.get(STATUS));
        if (!statusMember.valueNames().contains(status)) {
            throw new SurfaceException(Refusal.argumentInvalid(call, statusAt, Form.ONE_OF));
        }
        ArgumentPath evidenceAt = at.member(elements.member(EVIDENCE));
        Object evidence = report.get(EVIDENCE);
        String text = null;
        if (evidence != null) {
            if (!(evidence instanceof String given)) {
                throw new SurfaceException(Refusal.argumentInvalid(call, evidenceAt,
                    Form.STRING));
            }
            if (given.isEmpty()) {
                throw new SurfaceException(Refusal.argumentInvalid(call, evidenceAt,
                    Form.TEXT_EMPTY));
            }
            text = given;
        }
        return new Given(at, criterion, status, text);
    }

    /** A required string. */
    private static String string(VerbName call, ArgumentPath at, @Nullable Object value) {
        if (value == null) {
            throw new SurfaceException(Refusal.argumentMissing(call, at));
        }
        if (!(value instanceof String text)) {
            throw new SurfaceException(Refusal.argumentInvalid(call, at, Form.STRING));
        }
        return text;
    }

    // ======================================================================
    // Against the commission
    // ======================================================================

    @Override
    public List<DeliveryService.Reported> against(List<DeliveryService.Commissioned> commission,
                                                  boolean required) {
        Map<String, DeliveryService.Commissioned> byIdentifier = new LinkedHashMap<>();
        commission.forEach(criterion -> byIdentifier.put(criterion.identifier(), criterion));
        Set<DeliveryService.Commissioned> reported = new HashSet<>();
        List<DeliveryService.Reported> reports = new ArrayList<>();
        for (Given report : given) {
            ArgumentPath criterionAt = report.at().member(elements.member(CRITERION));
            DeliveryService.Commissioned criterion = byIdentifier.get(report.criterion());
            if (criterion == null) {
                throw invalid(criterionAt, Form.CRITERION_UNKNOWN);
            }
            if (!reported.add(criterion)) {
                throw invalid(criterionAt, Form.CRITERION_REPEATED);
            }
            reports.add(new DeliveryService.Reported(criterion, report.status(),
                report.evidence()));
        }
        if (required) {
            for (DeliveryService.Commissioned criterion : commission) {
                if (!reported.contains(criterion)) {
                    throw new SurfaceException(Refusal.criterionUnreported(call, criteria,
                        ArgumentPath.of(commissioned, criterion.place() - 1)));
                }
            }
        }
        return List.copyOf(reports);
    }

    private SurfaceException invalid(ArgumentPath at, Form form) {
        return new SurfaceException(Refusal.argumentInvalid(call, at, form));
    }
}
