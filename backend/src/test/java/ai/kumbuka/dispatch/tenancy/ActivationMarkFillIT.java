/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.tenancy;

import ai.kumbuka.dispatch.domain.Actor;
import ai.kumbuka.dispatch.domain.DefinitionFixture;
import ai.kumbuka.dispatch.domain.DefinitionService;
import ai.kumbuka.dispatch.domain.DispatchException;
import ai.kumbuka.dispatch.domain.DispatchPermission;
import ai.kumbuka.dispatch.domain.InstanceService;
import ai.kumbuka.dispatch.domain.Provenance;
import ai.kumbuka.dispatch.repository.DefinitionRepository;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The fill of the marks of activation under the tenant of a call (REA-0026
 * D17, D27): in a store with two tenants whose second holds versions without
 * marks, as V10 leaves the tenants it did not bind, the first call under the
 * second tenant that decides which version is in force marks exactly that
 * tenant's versions -- the highest version of each selector that is no draft
 * in force, every lower one out of force, a draft without a mark -- and
 * touches no row of the first tenant; a second call changes no row. A
 * selector whose versions are all drafts has no version in force afterwards,
 * and is refused at {@code read_definition} without a version and at {@code
 * start} as one without a version.
 *
 * <p>The fill runs as the service runs it, under the runtime role with forced
 * row-level security, bound to the tenant of the call; it names no tenant. The
 * red state takes the row-level security of {@code definition_version} out of
 * force and makes the same call under the second tenant: the fill then marks
 * the first tenant's versions too, so it is the security that keeps the fill
 * to its tenant.
 *
 * <p>Every expectation is the planting, written here, and the store as the
 * admin reads it.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class ActivationMarkFillIT {

    private static final String SELECTOR = "sprint";
    private static final String DRAFTS = "drafts";
    private static final String DRAFT = "draft";
    private static final Actor STARTER = new Actor("fill-probe",
        DispatchPermission.INSTANCE_START);
    private static final Provenance PROVENANCE = new Provenance("fill-probe", null,
        DispatchPermission.INSTANCE_START, Provenance.Path.INTERFACE, null);

    @Inject DefinitionService definitions;
    @Inject InstanceService instances;
    @Inject DefinitionRepository repository;
    @Inject TenantContext tenantContext;

    private final UUID scope = UUID.randomUUID();
    private UUID first;
    private UUID second;

    /** Fresh tenants, so no mark depends on another test. */
    @BeforeEach
    void plant() {
        first = UUID.randomUUID();
        second = UUID.randomUUID();
        plantIn(first);
        plantIn(second);
    }

    @Test
    void the_first_call_under_a_tenant_marks_exactly_its_versions_and_a_second_changes_nothing()
            throws Exception {
        Map<String, List<Object>> firstBefore = marks(first);
        assertThat(marks(second).values())
            .as("before any call, no version of either tenant is marked")
            .allSatisfy(marked -> assertThat(marked.subList(1, 3)).containsOnly(false));

        try (AutoCloseable ignored = tenantContext.bind(second)) {
            assertThat(definitions.read(scope, SELECTOR, null).version())
                .as("the version in force is the highest that is no draft: 2, not the draft 3")
                .isEqualTo(2);
        }

        Map<String, List<Object>> filled = marks(second);
        assertThat(filled)
            .as("the second tenant's versions marked: the highest that is no draft in force, "
                + "the lower one out of force, the drafts without a mark")
            .containsEntry(SELECTOR + " 1", List.of("retired", true, true))
            .containsEntry(SELECTOR + " 2", List.of("active", true, false))
            .containsEntry(SELECTOR + " 3", List.of(DRAFT, false, false))
            .containsEntry(DRAFTS + " 1", List.of(DRAFT, false, false));
        assertThat(marks(first)).as("and no row of the first tenant").isEqualTo(firstBefore);

        Map<String, String> stamped = stamps(second);
        try (AutoCloseable ignored = tenantContext.bind(second)) {
            assertThat(repository.fillMarks()).as("a second fill finds no version waiting")
                .isZero();
            definitions.read(scope, SELECTOR, null);
        }
        assertThat(stamps(second)).as("and a second call changes no row, not even a time")
            .isEqualTo(stamped);
    }

    @Test
    void a_selector_of_drafts_alone_has_no_version_in_force_and_is_refused_as_without_one()
            throws Exception {
        try (AutoCloseable ignored = tenantContext.bind(second)) {
            assertThatThrownBy(() -> definitions.read(scope, DRAFTS, null))
                .as("read_definition without a version")
                .isInstanceOfSatisfying(DispatchException.class, refused ->
                    assertThat(refused.reason()).isEqualTo(DispatchException.Reason.NOT_FOUND));
            assertThatThrownBy(() -> instances.start(STARTER, "probe", scope, DRAFTS,
                    new InstanceService.Start("a title", null, null, List.of(), List.of(),
                        Map.of()), PROVENANCE))
                .as("and start, as when no version is active")
                .isInstanceOfSatisfying(DispatchException.class, refused ->
                    assertThat(refused.reason()).isEqualTo(DispatchException.Reason.NOT_FOUND));
            assertThat(definitions.read(scope, DRAFTS, 1).state())
                .as("RED STATE, observed: the draft is there and read by its number, so the "
                    + "refusals above are that no version is in force")
                .isEqualTo(DRAFT);
        }
    }

    @Test
    void with_the_row_level_security_out_of_force_the_same_fill_reaches_the_first_tenant()
            throws Exception {
        Map<String, List<Object>> firstBefore = marks(first);
        try (Connection measuring = Db.asService()) {
            try {
                Db.switchPolicyAsOwner(measuring,
                    "ALTER TABLE dispatch.definition_version DISABLE ROW LEVEL SECURITY");
                try (AutoCloseable ignored = tenantContext.bind(second)) {
                    definitions.read(scope, SELECTOR, null);
                }
                assertThat(marks(first))
                    .as("RED STATE, observed: without the security of definition_version, the "
                        + "fill bound to the second tenant marks the first tenant's versions "
                        + "as well, since it names no tenant")
                    .isNotEqualTo(firstBefore);
            } finally {
                Db.switchPolicyAsOwner(measuring,
                    "ALTER TABLE dispatch.definition_version ENABLE ROW LEVEL SECURITY");
            }
        }
        assertThat(marks(second).get(SELECTOR + " 2"))
            .as("and the second tenant's version in force as before")
            .isEqualTo(List.of("active", true, false));
    }

    // -----------------------------------------------------------------------

    /**
     * The versions of one tenant without marks, as V10 leaves a tenant it did
     * not bind: a selector with a retired version 1, an active version 2 and
     * a draft 3; a selector with a draft alone.
     */
    private void plantIn(UUID tenant) {
        DefinitionFixture plant = new DefinitionFixture(tenant, scope);
        long selector = plant.selector(SELECTOR);
        plant.version(selector, 1, "retired", true, false, false);
        plant.version(selector, 2, "active", true, false, false);
        plant.version(selector, 3, DRAFT, false, false, false);
        plant.version(plant.selector(DRAFTS), 1, DRAFT, false, false, false);
    }

    /**
     * The versions of one tenant in this test's scope, by selector and number:
     * their state, whether they carry a mark of activation, and whether one of
     * leaving force.
     */
    private Map<String, List<Object>> marks(UUID tenant) throws SQLException {
        Map<String, List<Object>> marks = new LinkedHashMap<>();
        for (Map<String, Object> row : versions(tenant)) {
            marks.put(row.get("name") + " " + row.get("version"), List.of(row.get("state"),
                row.get("activated_at") != null, row.get("left_force_at") != null));
        }
        return marks;
    }

    /** The two marks of each version of one tenant, as text, to see that no time moved. */
    private Map<String, String> stamps(UUID tenant) throws SQLException {
        Map<String, String> stamps = new LinkedHashMap<>();
        for (Map<String, Object> row : versions(tenant)) {
            stamps.put(row.get("name") + " " + row.get("version"),
                row.get("activated_at") + " / " + row.get("left_force_at"));
        }
        return stamps;
    }

    private List<Map<String, Object>> versions(UUID tenant) throws SQLException {
        List<Map<String, Object>> rows = new ArrayList<>();
        try (Connection c = Db.asAdmin();
             PreparedStatement st = c.prepareStatement("""
                 SELECT s.name, v.version, v.state, v.activated_at, v.left_force_at
                   FROM dispatch.definition_version v
                   JOIN dispatch.selector s ON s.id = v.selector_id
                  WHERE v.tenant_id = ? AND v.scope_id = ?
                  ORDER BY s.name, v.version
                 """)) {
            st.setObject(1, tenant);
            st.setObject(2, scope);
            try (ResultSet rs = st.executeQuery()) {
                while (rs.next()) {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("name", rs.getString(1));
                    row.put("version", rs.getInt(2));
                    row.put("state", rs.getString(3));
                    row.put("activated_at", rs.getObject(4));
                    row.put("left_force_at", rs.getObject(5));
                    rows.add(row);
                }
            }
            c.rollback();
        }
        return rows;
    }
}
