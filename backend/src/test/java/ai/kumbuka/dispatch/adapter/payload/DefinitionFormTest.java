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
import ai.kumbuka.dispatch.surface.Argument;
import ai.kumbuka.dispatch.surface.CommunityDefinitionMembers;
import ai.kumbuka.dispatch.surface.DefinitionMembers;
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
 * (C7.4); {@code activate} reads the number of the draft. A field carries
 * the position of its parent, a name repeats under another parent, and the
 * type of a field outside the community part of the catalogue is read and
 * left to the type check of the definition; a member a build adds to an entry
 * reaches the type check unread, by its declared name (REA-0027 D22). Every
 * expectation is written here from the order.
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
    private static final String PARENT = "parent";
    private static final DefinitionMembers COMMUNITY = new CommunityDefinitionMembers();

    /** Two members a build adds, one to a field and one to an activity, named for this test. */
    private static final DefinitionMembers ADDED = new DefinitionMembers() {
        @Override
        public List<Argument> field() {
            return List.of(Argument.member("test_mark", Argument.STRING, Argument.UNSET,
                () -> "a member added to a field"));
        }

        @Override
        public List<Argument> activity() {
            return List.of(Argument.member("test_note", Argument.OBJECT, Argument.UNSET,
                () -> "a member added to an activity"));
        }
    };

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
            Map.of("scope", SCOPE, "selector", SELECTOR, FIELDS, version), COMMUNITY);

        assertThat(read).isEqualTo(new DefinitionForm.Define(SCOPE, SELECTOR,
            new DefinitionService.Define(true, false, List.of("approved", "declined"),
                List.of(new DefinitionView.SchemaField("tags", "text", null, true, null),
                    new DefinitionView.SchemaField("api_key", "secret_ref", null, false, null),
                    new DefinitionView.SchemaField("level", "choice", "levels", false, null)),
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
            Map.of("scope", SCOPE, "selector", SELECTOR, FIELDS, version), COMMUNITY);

        assertThat(read.content()).isEqualTo(new DefinitionService.Define(false, true,
            List.of(), List.of(), List.of(), List.of(), List.of()));
    }

    /**
     * A field and two members under it, a name repeated under another parent,
     * and types the community build does not carry: the form reads them all
     * and refuses none, so that the type check of the definition decides on
     * the types and on the parent (REA-0027 D22). A contract names the field
     * of the name that has no parent.
     */
    @Test
    void define_reads_the_parent_of_a_member_and_leaves_every_type_to_the_type_check() {
        Map<String, Object> version = minimal();
        version.put("schema", List.of(Map.of(NAME, "address", TYPE, "record"),
            Map.of(NAME, "street", TYPE, "text", PARENT, 0),
            Map.of(NAME, "address", TYPE, "text", PARENT, 0L),
            Map.of(NAME, "pinned", TYPE, "versioned_ref", "many", true),
            Map.of(NAME, "street", TYPE, "date")));
        version.put("start_contract", List.of(Map.of("field", "street", "required", false)));

        DefinitionForm.Define read = DefinitionForm.define(Surface.MCP,
            Map.of("scope", SCOPE, "selector", SELECTOR, FIELDS, version), COMMUNITY);

        assertThat(read.content().schema()).containsExactly(
            new DefinitionView.SchemaField("address", "record", null, false, null),
            new DefinitionView.SchemaField("street", "text", null, false, 0),
            new DefinitionView.SchemaField("address", "text", null, false, 0),
            new DefinitionView.SchemaField("pinned", "versioned_ref", null, true, null),
            new DefinitionView.SchemaField("street", "date", null, false, null));
        assertThat(read.content().startContract())
            .containsExactly(new DefinitionView.ContractEntry("street", false));
        assertThat(read.content().added()).as("the community build adds nothing")
            .isEqualTo(DefinitionService.Added.none(5, 0));
    }

    /**
     * A member a build adds reaches the type check unread, under its declared
     * name, at the entry it arrived on; an entry without one carries an empty
     * map; and the core names none of them (REA-0027 D22).
     */
    @Test
    void define_hands_each_member_a_build_adds_to_the_type_check_unread_by_its_entry() {
        Map<String, Object> mark = Map.of("level", 3, "free", List.of("x"));
        Map<String, Object> version = minimal();
        version.put("schema", List.of(Map.of(NAME, "summary", TYPE, "text"),
            Map.of(NAME, "amount", TYPE, "number", "test_mark", "strict")));
        version.put("activities", List.of(Map.of(NAME, "review", "verdict_required", false,
            "outcome_required", false, "criteria_required", false, "input_kind", "text",
            "may_ask", false, "test_note", mark)));

        DefinitionForm.Define read = DefinitionForm.define(Surface.MCP,
            Map.of("scope", SCOPE, "selector", SELECTOR, FIELDS, version), ADDED);

        assertThat(read.content().added()).isEqualTo(new DefinitionService.Added(
            List.of(Map.of(), Map.of("test_mark", "strict")),
            List.of(Map.of("test_note", mark))));
        assertThat(read.content().schema()).extracting(DefinitionView.SchemaField::name)
            .containsExactly("summary", "amount");
    }

    /** The members every version needs, and nothing else. */
    private static Map<String, Object> minimal() {
        Map<String, Object> version = new LinkedHashMap<>();
        version.put("verdict_required", false);
        version.put("outcome_required", false);
        return version;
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
