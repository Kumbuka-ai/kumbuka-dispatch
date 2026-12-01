/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.adapter.payload;

import ai.kumbuka.dispatch.domain.DeliveryService;
import ai.kumbuka.dispatch.surface.ProcessVerb;
import ai.kumbuka.dispatch.surface.Surface;
import ai.kumbuka.dispatch.surface.VerbName;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.groups.Tuple.tuple;

/**
 * The reports on criteria of a delivery, read in their form and held to the
 * commission in force, where every report is in its place: each resolves to
 * the criterion its identifier names, in the order the reports came, with its
 * status and its evidence; a report on no criterion at all is taken where the
 * activity requires none; and JSON {@code null} is a member not sent (C7.4).
 * Every expectation is written here from REA-0010 D38; the refusals of a
 * report out of its place speak through the message bundles of the running
 * service and are held by {@code DeliverCallsIT}.
 */
class DeliveryFormTest {

    private static final VerbName CALL = VerbName.of(ProcessVerb.DELIVER, Surface.MCP);
    private static final List<DeliveryService.Commissioned> COMMISSION = List.of(
        new DeliveryService.Commissioned(501L, "c1", 1),
        new DeliveryService.Commissioned(502L, "c2", 2));

    @Test
    void every_report_resolves_to_its_criterion_with_its_status_and_evidence() {
        Map<String, Object> second = new LinkedHashMap<>();
        second.put("criterion", "c2");
        second.put("status", "not_applicable");
        second.put("evidence", null);

        List<DeliveryService.Reported> reports = form(List.of(second,
            Map.of("criterion", "c1", "status", "met", "evidence", "shown")))
            .against(COMMISSION, true);

        assertThat(reports)
            .extracting(report -> report.criterion().id(), DeliveryService.Reported::status,
                DeliveryService.Reported::evidence)
            .as("in the order the reports came, a null evidence as none")
            .containsExactly(tuple(502L, "not_applicable", null), tuple(501L, "met", "shown"));
    }

    @Test
    void no_report_is_taken_where_the_activity_requires_none() {
        assertThat(DeliveryForm.read(CALL, criteria(), commissioned(), null)
                .against(COMMISSION, false))
            .as("the reports left out").isEmpty();
        assertThat(form(List.of()).against(COMMISSION, false)).as("an empty list").isEmpty();
        assertThat(form(List.of(Map.of("criterion", "c2", "status", "not_met")))
                .against(COMMISSION, false))
            .as("a report on some of them")
            .extracting(report -> report.criterion().identifier()).containsExactly("c2");
    }

    private static DeliveryForm form(List<Map<String, Object>> reports) {
        return DeliveryForm.read(CALL, criteria(), commissioned(), reports);
    }

    private static ai.kumbuka.dispatch.surface.Argument criteria() {
        return ProcessVerb.DELIVER.declaredField("criteria");
    }

    private static ai.kumbuka.dispatch.surface.Argument commissioned() {
        return ProcessVerb.CREATE.declaredField("criteria");
    }
}
