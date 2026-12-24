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
import org.eclipse.microprofile.config.ConfigProvider;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static ai.kumbuka.dispatch.domain.HoldingFixture.COMMISSIONER;

/**
 * The planting and the calls of the probes of the port {@link
 * AddedCallValues} (REA-0029 D12 (3), D15): a selector of its own per probe,
 * an instance started on it, and a write through the port as a call a part
 * added would make it, with a declared name and a permission name of its own,
 * neither of them a permission of the core.
 */
final class AddedCallFixture {

    /** The declared name of the call the probes write by; test code only. */
    static final String CALL = "record_figures";

    /** The name of the permission the part declared for the call; test code only. */
    static final String PERMISSION = "example.figures.record";

    /** A single number. */
    static final String AMOUNT = "amount";

    /** A single text. */
    static final String NOTE = "note";

    /** A text marked many. */
    static final String TAGS = "tags";

    /** A single datetime. */
    static final String ONE_DATETIME = "one_datetime";

    /** A single time. */
    static final String ONE_TIME = "one_time";

    /** A single duration. */
    static final String ONE_DURATION = "one_duration";

    /** A datetime marked many. */
    static final String MANY_DATETIME = "many_datetime";

    /** A time marked many. */
    static final String MANY_TIME = "many_time";

    /** A duration marked many. */
    static final String MANY_DURATION = "many_duration";

    /** The path a refusal names for a field. */
    static final String VALUES = "fields.values.";

    private AddedCallFixture() {
    }

    /**
     * A selector with an active version that declares {@link #AMOUNT}, {@link
     * #NOTE} and {@link #TAGS}, in this order, each in the start contract and
     * none required.
     */
    static String plant(String prefix) {
        DefinitionFixture plant = new DefinitionFixture(InstanceWire.TENANT, InstanceWire.SCOPE);
        String name = prefix + "-" + InstanceWire.suffix();
        long version = plant.version(plant.selector(name), 1, "active", true, false, false);
        plant.startField(version, plant.field(version, AMOUNT, "number", null), false);
        plant.startField(version, plant.field(version, NOTE, "text", null), false);
        plant.startField(version, plant.field(version, TAGS, "text", null, true), false);
        return name;
    }

    /**
     * A selector with an active version that declares the time types
     * (REA-0026 S8): {@link #ONE_DATETIME}, {@link #ONE_TIME}, {@link
     * #ONE_DURATION}, {@link #MANY_DATETIME}, {@link #MANY_TIME} and {@link
     * #MANY_DURATION}, in this order, each in the start contract and none
     * required.
     */
    static String plantTimeTypes(String prefix) {
        DefinitionFixture plant = new DefinitionFixture(InstanceWire.TENANT, InstanceWire.SCOPE);
        String name = prefix + "-" + InstanceWire.suffix();
        long version = plant.version(plant.selector(name), 1, "active", true, false, false);
        plant.startField(version, plant.field(version, ONE_DATETIME, "datetime", null), false);
        plant.startField(version, plant.field(version, ONE_TIME, "time", null), false);
        plant.startField(version, plant.field(version, ONE_DURATION, "duration", null), false);
        plant.startField(version, plant.field(version, MANY_DATETIME, "datetime", null, true),
            false);
        plant.startField(version, plant.field(version, MANY_TIME, "time", null, true), false);
        plant.startField(version, plant.field(version, MANY_DURATION, "duration", null, true),
            false);
        return name;
    }

    /** An instance of the selector started with the values given. */
    static InstanceView started(InstanceService instances, String selector,
                                Map<String, Object> values) {
        return instances.start(COMMISSIONER, InstanceWire.SLUG, InstanceWire.SCOPE, selector,
            new InstanceService.Start("an instance", null, null, List.of(), List.of(), values),
            HoldingFixture.provenance(COMMISSIONER, DispatchPermission.INSTANCE_START));
    }

    /** Where the act of the call comes from: the commissioner, under the declared permission. */
    static Provenance.Named provenance() {
        return new Provenance.Named(COMMISSIONER.subject(), null, PERMISSION,
            Provenance.Path.INTERFACE, null);
    }

    /** A write of the entries given through the port, as the call {@link #CALL}. */
    static AddedCallValues.Written write(AddedCallValues port, InstanceAddress instance,
                                         AddedCallValues.Entry... entries) {
        return port.write(COMMISSIONER, instance, InstanceWire.SCOPE, CALL, List.of(entries),
            provenance());
    }

    static AddedCallValues.Entry whole(String field, Object value) {
        return new AddedCallValues.Entry(field, value, AddedCallValues.Mode.WHOLE);
    }

    static AddedCallValues.Entry append(String field, Object value) {
        return new AddedCallValues.Entry(field, value, AddedCallValues.Mode.APPEND);
    }

    /** The values in force for the instance as its read answers them, by field, each as text. */
    static Map<String, String> inForce(ReadService reads, InstanceAddress instance) {
        Map<String, String> values = new LinkedHashMap<>();
        reads.instance(COMMISSIONER, instance, InstanceWire.SCOPE).values().forEach(value ->
            values.put(value.field(), String.valueOf(value.value())));
        return values;
    }

    /** The members of a field of the instance, as text, in the order of their places. */
    static List<String> members(InstanceAddress instance, String field) {
        return InstanceWire.rows("SELECT m.text_value FROM dispatch.instance_field_member m "
                + "JOIN dispatch.control_field f ON f.id = m.control_field_id "
                + "WHERE m.instance_id = ? AND f.name = ? ORDER BY m.ordinal",
                InstanceWire.instanceId(instance.selector(), instance.number()), field).stream()
            .map(row -> String.valueOf(row.get("text_value")))
            .toList();
    }

    /**
     * The values of the elements without a parent of the list of a field an
     * act wrote, as text, in the order of their places; empty where it wrote
     * none.
     */
    static List<String> listUnder(long actId, String field) {
        return InstanceWire.rows("SELECT e.text_value FROM dispatch.field_list_element e "
                + "JOIN dispatch.field_list l ON l.id = e.field_list_id "
                + "JOIN dispatch.control_field f ON f.id = l.control_field_id "
                + "WHERE l.act_id = ? AND f.name = ? AND e.parent_element_id IS NULL "
                + "ORDER BY e.ordinal", actId, field).stream()
            .map(row -> String.valueOf(row.get("text_value")))
            .toList();
    }

    /** The acts of the instance, each as its kind, its task and its call name. */
    static List<String> acts(InstanceAddress instance) {
        return InstanceWire.rows("SELECT kind, task_id, call_name FROM dispatch.act "
                + "WHERE instance_id = ? ORDER BY sequence",
                InstanceWire.instanceId(instance.selector(), instance.number())).stream()
            .map(row -> row.get("kind") + " " + row.get("task_id") + " " + row.get("call_name"))
            .toList();
    }

    /**
     * The first column of every row a statement answers, as text, read as
     * the service's runtime role under the tenant of the probes, its row
     * level security in force.
     */
    static List<String> runtimeRows(String sql, Object... values) {
        var config = ConfigProvider.getConfig();
        try (Connection c = DriverManager.getConnection(
                config.getValue("test.db.url", String.class),
                SubstrateDatabaseResource.SERVICE_ROLE,
                SubstrateDatabaseResource.SERVICE_PASSWORD)) {
            try (Statement st = c.createStatement()) {
                st.execute("SELECT set_config('app.tenant_id', '" + InstanceWire.TENANT
                    + "', false)");
            }
            List<String> rows = new ArrayList<>();
            try (PreparedStatement st = c.prepareStatement(sql)) {
                for (int i = 0; i < values.length; i++) {
                    st.setObject(i + 1, values[i]);
                }
                try (ResultSet rs = st.executeQuery()) {
                    while (rs.next()) {
                        rows.add(rs.getString(1));
                    }
                }
            }
            return rows;
        } catch (SQLException e) {
            throw new IllegalStateException("the rows could not be read", e);
        }
    }
}
