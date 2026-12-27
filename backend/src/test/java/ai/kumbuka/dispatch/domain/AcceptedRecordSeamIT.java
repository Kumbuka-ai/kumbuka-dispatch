/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.domain.AcceptedListCourse.Surface;
import ai.kumbuka.dispatch.surface.InstanceWire;
import ai.kumbuka.dispatch.surface.ListWire;
import ai.kumbuka.dispatch.surface.ReadWire;
import ai.kumbuka.dispatch.surface.TokenPrincipal;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.test.security.TestIdentityAssociation;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The record in force after an acceptance the part asked at {@code accept}
 * answers no to (REA-0029 D17 (1), (3), (4), case R3): under a profile that
 * enables the double {@link ReplacedValuesInForce}, which answers no, and the
 * type check {@link RecordTypeCheck}, which carries fields with members, a
 * version defined and activated through the calls with the field {@code
 * address} and its members {@code street} and {@code city}; an instance
 * started with a record for it, and a delivery of a task of the activity
 * {@code review} with another record, accepted. {@code read} of the instance
 * answers the record of the start on both surfaces, put there by no
 * acceptance, and the act {@code accept} carries {@code values_in_force}
 * false, as the runtime role reads it.
 *
 * <p>{@code AcceptedListSeamIT} holds the same of a list. Runs against a real
 * PostgreSQL under the runtime role with its forced row level security; every
 * expectation is written here as a literal.
 */
@QuarkusTest
@TestProfile(AcceptedRecordSeamIT.RecordsHeld.class)
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class AcceptedRecordSeamIT {

    /** The profile that enables the double answering no and the type check carrying records. */
    public static class RecordsHeld implements QuarkusTestProfile {

        @Override
        public Set<Class<?>> getEnabledAlternatives() {
            return Set.of(ReplacedValuesInForce.class, RecordTypeCheck.class);
        }
    }

    /** The type of a field with members, as the enterprise part names it; test code only. */
    private static final String RECORD = "record";
    private static final String TEXT = "text";
    private static final String NAME = "name";
    private static final String ADDRESS = "address";
    private static final String STREET = "street";
    private static final String CITY = "city";

    @Inject TestIdentityAssociation identity;
    @Inject ReplacedValuesInForce part;
    @Inject RecordTypeCheck typeCheck;

    @BeforeEach
    void stage() {
        ReadWire.stage();
        part.reset();
        typeCheck.reset();
        InstanceWire.as(identity, InstanceWire.CONSOLE);
    }

    /** R3: a record accepted under no leaves the record of the start in force. */
    @Test
    void a_record_accepted_where_the_part_answers_no_leaves_the_record_of_the_start_in_force() {
        String selector = defined("held-record");
        String instance = ListWire.started(selector,
            Map.of(ADDRESS, Map.of(STREET, "Main 1", CITY, "Berlin")));
        ListWire.accepted(identity, selector, instance,
            Map.of(ADDRESS, Map.of(CITY, "Hamburg")));

        assertThat(part.calls()).as("the part is asked once, for the one acceptance").hasSize(1);
        for (Surface surface : Surface.values()) {
            Map<String, Object> inForce = AcceptedListCourse.read(instance, surface)
                .get(ADDRESS);
            assertThat(inForce).as("read on %s answers a record for the field", surface)
                .isNotNull()
                .as("put in force by no acceptance, on %s", surface)
                .doesNotContainKey("accepted_at");
            assertThat(inForce.get("value"))
                .as("RED STATE, expected before the build: read on %s answers the accepted "
                    + "record {city=Hamburg}", surface)
                .isEqualTo(Map.of(STREET, "Main 1", CITY, "Berlin"));
        }
        assertThat(AcceptedListCourse.marks(instance).stream()
                .filter(mark -> mark.startsWith("accept ")).toList())
            .as("the one act accept carries false")
            .containsExactly("accept false");
    }

    /**
     * Defines and activates a version of a selector of the prefix given,
     * answers its name: the field {@code address} with the members {@code
     * street} and {@code city}, named by the start contract and the result
     * contract of the activity {@code review}.
     */
    private String defined(String prefix) {
        String selector = prefix + "-" + InstanceWire.suffix();
        new DefinitionFixture(InstanceWire.TENANT, InstanceWire.SCOPE).selector(selector);
        InstanceWire.asOfKind(identity, TokenPrincipal.HUMAN, InstanceWire.CONSOLE);
        Map<String, Object> defined = new LinkedHashMap<>();
        defined.put("scope", InstanceWire.SLUG);
        defined.put("selector", selector);
        defined.put(InstanceWire.FIELDS, version());
        Map<String, Object> answer = InstanceWire.answer(InstanceWire.mcp("dispatch_define",
            defined));
        Object number = ReadWire.fields(answer).get("version");
        InstanceWire.answer(InstanceWire.mcp("dispatch_activate", Map.of("scope",
            InstanceWire.SLUG, "selector", selector, "version", number)));
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        return selector;
    }

    private static Map<String, Object> version() {
        List<Map<String, Object>> schema = List.of(
            field(ADDRESS, RECORD, null),
            field(STREET, TEXT, 0),
            field(CITY, TEXT, 0));
        List<Map<String, Object>> contract = List.of(Map.of("field", ADDRESS,
            "required", false));
        Map<String, Object> activity = new LinkedHashMap<>();
        activity.put(NAME, "review");
        activity.put("verdict_required", false);
        activity.put("outcome_required", false);
        activity.put("criteria_required", false);
        activity.put("input_kind", TEXT);
        activity.put("may_ask", false);
        activity.put("result_contract", contract);
        Map<String, Object> version = new LinkedHashMap<>();
        version.put("verdict_required", false);
        version.put("outcome_required", false);
        version.put("schema", schema);
        version.put("activities", List.of(activity));
        version.put("start_contract", contract);
        return version;
    }

    private static Map<String, Object> field(String name, String type, @Nullable Integer parent) {
        Map<String, Object> field = new LinkedHashMap<>();
        field.put(NAME, name);
        field.put("type", type);
        if (parent != null) {
            field.put("parent", parent);
        }
        return field;
    }
}
