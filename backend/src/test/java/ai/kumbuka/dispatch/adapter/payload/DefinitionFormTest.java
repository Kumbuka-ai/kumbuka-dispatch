/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.adapter.payload;

import ai.kumbuka.dispatch.domain.DefinitionService;
import ai.kumbuka.dispatch.domain.DefinitionView;
import ai.kumbuka.dispatch.surface.Surface;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The form of {@code define} and {@code activate} where it is taken (REA-0026
 * D28): a version is read in the members the read of a definition answers,
 * each entry with its members, the mark {@code many} false where it is left
 * out and every list empty where it is left out or sent as {@code null}
 * (C7.4); {@code activate} reads the number of the draft. Every expectation is
 * written here from the order.
 *
 * <p>The refusals of these forms speak through the message bundles of the
 * running service and are held by {@code SchemaVersionIT} and {@code
 * EveryRefusalIT}.
 */
class DefinitionFormTest {

    private static final String SCOPE = "probe";
    private static final String SELECTOR = "sprint";
    private static final String FIELDS = "fields";
    private static final String NAME = "name";
    private static final String TYPE = "type";

    @Test
    void define_reads_a_complete_version_in_the_members_its_read_answers() {
        Map<String, Object> version = new LinkedHashMap<>();
        version.put("verdict_required", true);
        version.put("outcome_required", false);
        version.put("outcome_labels", List.of("approved", "declined"));
        version.put("schema", List.of(Map.of(NAME, "tags", TYPE, "text", "many", true),
            Map.of(NAME, "api_key", TYPE, "secret_ref"),
            Map.of(NAME, "level", TYPE, "choice", "enumeration", "levels")));
        version.put("enumerations", List.of(Map.of(NAME, "levels",
            "values", List.of("low", "high"))));
        version.put("activities", List.of(Map.of(NAME, "review", "verdict_required", true,
            "outcome_required", false, "criteria_required", true,
            "outcome_labels", List.of("done"),
            "result_contract", List.of(Map.of("field", "level", "required", true)),
            "input_kind", "parameters", "may_ask", false)));
        version.put("start_contract", List.of(Map.of("field", "tags", "required", false)));

        DefinitionForm.Define read = DefinitionForm.define(Surface.MCP,
            Map.of("scope", SCOPE, "selector", SELECTOR, FIELDS, version));

        assertThat(read).isEqualTo(new DefinitionForm.Define(SCOPE, SELECTOR,
            new DefinitionService.Define(true, false, List.of("approved", "declined"),
                List.of(new DefinitionView.SchemaField("tags", "text", null, true),
                    new DefinitionView.SchemaField("api_key", "secret_ref", null, false),
                    new DefinitionView.SchemaField("level", "choice", "levels", false)),
                List.of(new DefinitionView.NamedValues("levels", List.of("low", "high"))),
                List.of(new DefinitionView.ActivityEntry("review", true, false, true,
                    List.of("done"), List.of(new DefinitionView.ContractEntry("level", true)),
                    "parameters", false)),
                List.of(new DefinitionView.ContractEntry("tags", false)))));
    }

    @Test
    void define_reads_every_list_left_out_or_null_as_empty() {
        Map<String, Object> version = new LinkedHashMap<>();
        version.put("verdict_required", false);
        version.put("outcome_required", true);
        version.put("schema", null);
        version.put("activities", null);

        DefinitionForm.Define read = DefinitionForm.define(Surface.REST,
            Map.of("scope", SCOPE, "selector", SELECTOR, FIELDS, version));

        assertThat(read.content()).isEqualTo(new DefinitionService.Define(false, true,
            List.of(), List.of(), List.of(), List.of(), List.of()));
    }

    @Test
    void activate_reads_the_number_of_the_draft() {
        assertThat(DefinitionForm.activate(Surface.MCP,
                Map.of("scope", SCOPE, "selector", SELECTOR, "version", 3)))
            .isEqualTo(new DefinitionForm.Activate(SCOPE, SELECTOR, 3));
        assertThat(DefinitionForm.activate(Surface.REST,
                Map.of("scope", SCOPE, "selector", SELECTOR, "version", 7L)).version())
            .as("a whole number as the wire reads a large one").isEqualTo(7);
    }
}
