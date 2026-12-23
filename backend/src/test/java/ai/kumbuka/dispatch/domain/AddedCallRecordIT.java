/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.surface.InstanceWire;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static ai.kumbuka.dispatch.domain.AddedCallFixture.append;
import static ai.kumbuka.dispatch.domain.AddedCallFixture.whole;
import static ai.kumbuka.dispatch.domain.DeliveryFixture.values;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The port through which a call a part added writes values of an instance,
 * for fields with members (REA-0029 D15 (4); REA-0027 D6): a record written
 * whole replaces the record in force, and a list of records appended to
 * keeps the records in force and adds the ones given after them.
 *
 * <p>The type check is replaced by the double that admits fields with
 * members, enabled by the profile of this class alone, as an enterprise build
 * enables its own check; the core writes and reads the trees. Runs against a
 * real PostgreSQL under the service's runtime role.
 */
@QuarkusTest
@TestProfile(AddedCallRecordIT.RecordsAdmitted.class)
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class AddedCallRecordIT {

    /** The profile that enables the type check carrying fields with members. */
    public static class RecordsAdmitted implements QuarkusTestProfile {

        @Override
        public Set<Class<?>> getEnabledAlternatives() {
            return Set.of(RecordTypeCheck.class);
        }
    }

    /** The type of a field with members, as the enterprise part names it; test code only. */
    private static final String RECORD = "record";
    private static final String SITE = "site";
    private static final String CONTACTS = "contacts";

    @Inject AddedCallValues port;
    @Inject InstanceService instances;
    @Inject ReadService reads;
    @Inject RecordTypeCheck typeCheck;

    @BeforeEach
    void reset() {
        typeCheck.reset();
    }

    // =======================================================================
    // R4: a record written whole
    // =======================================================================

    /**
     * A record written whole replaces the record in force: a member it does
     * not carry is no longer in force.
     */
    @Test
    void a_record_written_whole_replaces_the_record_in_force() {
        InstanceAddress instance = started("added-record",
            values(SITE, Map.of("street", "Main 1", "city", "Berlin")));

        AddedCallFixture.write(port, instance, whole(SITE, Map.of("street", "Side 2")));

        assertThat(AddedCallFixture.inForce(reads, instance))
            .as("the record written, alone, in force")
            .containsExactly(Map.entry(SITE, "{street=Side 2}"));
    }

    /**
     * A list of records appended to keeps the records in force, read under
     * the lock in their order, and adds the record given after them.
     */
    @Test
    void a_list_of_records_appended_to_keeps_the_records_in_force_first() {
        InstanceAddress instance = started("added-records-append",
            values(CONTACTS, List.of(Map.of("name", "Ada"))));

        AddedCallFixture.write(port, instance, append(CONTACTS, List.of(Map.of("name", "Bo"))));

        assertThat(AddedCallFixture.inForce(reads, instance))
            .containsExactly(Map.entry(CONTACTS, "[{name=Ada}, {name=Bo}]"));
    }

    // -----------------------------------------------------------------------

    /**
     * An instance of a selector of its own whose version declares the record
     * {@code site} (members {@code street} and {@code city}) and the list of
     * records {@code contacts} (member {@code name}), both in the start
     * contract, none required.
     */
    private InstanceAddress started(String prefix, Map<String, Object> startValues) {
        DefinitionFixture plant = new DefinitionFixture(InstanceWire.TENANT, InstanceWire.SCOPE);
        String selector = prefix + "-" + InstanceWire.suffix();
        long version = plant.version(plant.selector(selector), 1, "active", true, false, false);
        long site = plant.field(version, SITE, RECORD, null);
        plant.member(version, site, "street", "text", false);
        plant.member(version, site, "city", "text", false);
        long contacts = plant.field(version, CONTACTS, RECORD, null, true);
        plant.member(version, contacts, "name", "text", false);
        plant.startField(version, site, false);
        plant.startField(version, contacts, false);
        return AddedCallFixture.started(instances, selector, startValues).address();
    }
}
