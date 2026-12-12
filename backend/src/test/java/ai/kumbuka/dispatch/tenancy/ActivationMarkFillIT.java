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
import ai.kumbuka.dispatch.domain.IdentityKind;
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
import java.util.Set;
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
 * <p>The fill changes only versions it finds waiting (REA-0026 D35): on a
 * tenant whose versions all carry their marks, a read and a start change no
 * row; a draft that {@code activate} put in force below a version that was in
 * force stays in force when a version of another selector waits; and a
 * version planted to wait above it is marked as one that was in force and is
 * refused by {@code activate}. On a tenant as V10 leaves it, without any mark,
 * the outcome is that of D17 with the predicate of D27.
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
    private static final String ACTIVATED = "activated";
    private static final String WAITING = "waiting";
    private static final String ACTIVE = "active";
    private static final String RETIRED = "retired";
    private static final Actor PERSON = new Actor("fill-probe",
        Set.of(DispatchPermission.SCHEMA_MANAGE), IdentityKind.HUMAN);
    private static final Provenance MANAGE = new Provenance("fill-probe", null,
        DispatchPermission.SCHEMA_MANAGE, Provenance.Path.INTERFACE, null);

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
    // The fill changes only the versions it finds waiting (REA-0026 D35)
    // -----------------------------------------------------------------------

    /**
     * On a tenant whose every version that is no draft carries its marks --
     * among them a lower draft {@code activate} put in force and the higher
     * version that was in force before it -- a read without a version and a
     * start change no row of {@code definition_version}: no mark and no state.
     */
    @Test
    void on_a_marked_tenant_a_read_and_a_start_change_no_version() throws Exception {
        UUID tenant = UUID.randomUUID();
        DefinitionFixture plant = activatedLowerDraft(tenant);
        Map<String, String> before = snapshot(tenant);

        try (AutoCloseable ignored = tenantContext.bind(tenant)) {
            assertThat(definitions.read(scope, ACTIVATED, null).version())
                .as("the activated draft is the version in force").isEqualTo(1);
            instances.start(STARTER, "probe", scope, ACTIVATED,
                new InstanceService.Start("a title", null, null, List.of(), List.of(), Map.of()),
                PROVENANCE);
        }
        assertThat(boundVersions(tenant)).as("the start was made, bound to the activated draft")
            .containsExactly(1);
        assertThat(snapshot(tenant))
            .as("and neither the read nor the start changed a mark or a state of any version")
            .isEqualTo(before);

        plant.version(plant.selector(WAITING), 1, ACTIVE, true, false, false);
        try (AutoCloseable ignored = tenantContext.bind(tenant)) {
            definitions.read(scope, ACTIVATED, null);
        }
        assertThat(snapshot(tenant))
            .as("RED STATE, observed: once a version waits, the same read writes its marks, so "
                + "the comparison above sees a change where one is made")
            .isNotEqualTo(before);
    }

    /**
     * The case the build of S4 met: a lower draft {@code activate} put in
     * force, and in another selector of the same tenant a version that waits
     * for its marks, as a migration of the stock writes one. After a read
     * without a version the activated draft is still in force, its marks
     * unchanged, and the waiting version of the other selector is in force.
     *
     * <p>RED STATE, observed 2026-12-12 on the checks of the pull request,
     * before the fill was changed: the fill took the activated draft out of
     * force, since a version above it that is no draft counted as the highest
     * of its selector.
     */
    @Test
    void a_fill_for_another_selector_leaves_the_activated_lower_draft_in_force() throws Exception {
        UUID tenant = UUID.randomUUID();
        DefinitionFixture plant = activatedLowerDraft(tenant);
        plant.version(plant.selector(WAITING), 1, ACTIVE, true, false, false);
        Map<String, String> activated = stampsOf(tenant, ACTIVATED);

        try (AutoCloseable ignored = tenantContext.bind(tenant)) {
            assertThat(definitions.read(scope, WAITING, null).version())
                .as("the waiting version of the other selector enters force").isEqualTo(1);
            assertThat(definitions.read(scope, ACTIVATED, null).version())
                .as("and the activated draft is still the version in force").isEqualTo(1);
        }
        assertThat(marks(tenant))
            .as("RED STATE, observed: the waiting version was marked in force, so a fill ran")
            .containsEntry(WAITING + " 1", List.of(ACTIVE, true, false));
        assertThat(marks(tenant))
            .as("and the activated draft is in force, the version above it out of force")
            .containsEntry(ACTIVATED + " 1", List.of(ACTIVE, true, false))
            .containsEntry(ACTIVATED + " 2", List.of(RETIRED, true, true));
        assertThat(stampsOf(tenant, ACTIVATED))
            .as("and the fill changed no mark of the activated selector, not even a time")
            .isEqualTo(activated);
    }

    /**
     * A version planted to wait above the activated draft, in a state the
     * unique index on the active version admits: after a read without a
     * version it carries both marks, as one that was in force, the activated
     * draft stays the only version in force, and {@code activate} refuses
     * the planted version.
     *
     * <p>RED STATE, observed 2026-12-12 on the checks of the pull request,
     * before the fill was changed: the planted version entered force and the
     * activated draft left it.
     */
    @Test
    void a_waiting_version_above_the_activated_draft_takes_both_marks_and_is_refused_by_activate()
            throws Exception {
        UUID tenant = UUID.randomUUID();
        DefinitionFixture plant = activatedLowerDraft(tenant);
        plant.version(selectorOf(tenant, ACTIVATED), 3, RETIRED, true, false, false);
        Map<String, String> draft = stampsOf(tenant, ACTIVATED);

        try (AutoCloseable ignored = tenantContext.bind(tenant)) {
            assertThat(definitions.read(scope, ACTIVATED, null).version())
                .as("the activated draft is still the version in force").isEqualTo(1);
        }
        assertThat(marks(tenant))
            .as("the planted version carries both marks, the activated draft is in force")
            .containsEntry(ACTIVATED + " 1", List.of(ACTIVE, true, false))
            .containsEntry(ACTIVATED + " 2", List.of(RETIRED, true, true))
            .containsEntry(ACTIVATED + " 3", List.of(RETIRED, true, true));
        assertThat(stampsOf(tenant, ACTIVATED).get(ACTIVATED + " 1"))
            .as("and the marks of the activated draft did not move")
            .isEqualTo(draft.get(ACTIVATED + " 1"));
        assertThat(marks(tenant).entrySet())
            .as("the activated draft is the only version of its selector in force")
            .filteredOn(entry -> entry.getKey().startsWith(ACTIVATED + " ")
                && Boolean.TRUE.equals(entry.getValue().get(1))
                && Boolean.FALSE.equals(entry.getValue().get(2)))
            .extracting(Map.Entry::getKey).containsExactly(ACTIVATED + " 1");

        try (AutoCloseable ignored = tenantContext.bind(tenant)) {
            assertThatThrownBy(() -> definitions.activate(PERSON, scope, ACTIVATED, 3, MANAGE))
                .as("activate refuses the planted version, which counts as one that was in "
                    + "force (D29), by the reason the wire answers as TRANSITION_REFUSED")
                .isInstanceOfSatisfying(DispatchException.class, refused ->
                    assertThat(refused.reason())
                        .isEqualTo(DispatchException.Reason.VERSION_ACTIVATED));
        }
    }

    /**
     * On a tenant as V10 leaves it, without any mark, the fill marks as D17
     * with the predicate of D27: in each selector the highest version that
     * is no draft in force, every lower one with both marks, every draft --
     * below or above -- without a mark; and a second run changes no row.
     */
    @Test
    void on_an_unmarked_tenant_the_fill_marks_as_d17_with_the_predicate_of_d27() throws Exception {
        UUID tenant = UUID.randomUUID();
        DefinitionFixture plant = new DefinitionFixture(tenant, scope);
        long three = plant.selector("three");
        plant.version(three, 1, RETIRED, true, false, false);
        plant.version(three, 2, RETIRED, true, false, false);
        plant.version(three, 3, ACTIVE, true, false, false);
        plant.version(three, 4, DRAFT, false, false, false);
        long below = plant.selector("below");
        plant.version(below, 1, DRAFT, false, false, false);
        plant.version(below, 2, ACTIVE, true, false, false);

        try (AutoCloseable ignored = tenantContext.bind(tenant)) {
            assertThat(definitions.read(scope, "three", null).version()).isEqualTo(3);
        }
        assertThat(marks(tenant))
            .as("the highest version that is no draft in force, the lower ones out of force, "
                + "the drafts without a mark")
            .containsEntry("three 1", List.of(RETIRED, true, true))
            .containsEntry("three 2", List.of(RETIRED, true, true))
            .containsEntry("three 3", List.of(ACTIVE, true, false))
            .containsEntry("three 4", List.of(DRAFT, false, false))
            .containsEntry("below 1", List.of(DRAFT, false, false))
            .containsEntry("below 2", List.of(ACTIVE, true, false));

        Map<String, String> stamped = stamps(tenant);
        try (AutoCloseable ignored = tenantContext.bind(tenant)) {
            assertThat(repository.fillMarks()).as("a second fill finds no version waiting")
                .isZero();
            assertThat(definitions.read(scope, "below", null).version()).isEqualTo(2);
        }
        assertThat(stamps(tenant)).as("and a second run changes no row, not even a time")
            .isEqualTo(stamped);
    }

    /**
     * A tenant with the selector {@code activated}: the draft 1, put in force
     * by {@code activate} after the version 2 was in force, which left force
     * by it. Every version that is no draft carries its marks.
     */
    private DefinitionFixture activatedLowerDraft(UUID tenant) throws Exception {
        DefinitionFixture plant = new DefinitionFixture(tenant, scope);
        long selector = plant.selector(ACTIVATED);
        plant.version(selector, 1, DRAFT, false, false, false);
        DefinitionFixture.markInForce(plant.version(selector, 2, ACTIVE, true, false, false));
        try (AutoCloseable ignored = tenantContext.bind(tenant)) {
            definitions.activate(PERSON, scope, ACTIVATED, 1, MANAGE);
        }
        assertThat(marks(tenant))
            .as("the planting: the draft 1 in force by activate, the version 2 out of force")
            .containsEntry(ACTIVATED + " 1", List.of(ACTIVE, true, false))
            .containsEntry(ACTIVATED + " 2", List.of(RETIRED, true, true));
        return plant;
    }

    /** The surrogate of a selector of one tenant in this test's scope. */
    private long selectorOf(UUID tenant, String name) throws SQLException {
        try (Connection c = Db.asAdmin();
             PreparedStatement st = c.prepareStatement("SELECT id FROM dispatch.selector "
                 + "WHERE tenant_id = ? AND scope_id = ? AND name = ?")) {
            st.setObject(1, tenant);
            st.setObject(2, scope);
            st.setString(3, name);
            try (ResultSet rs = st.executeQuery()) {
                assertThat(rs.next()).as("the selector %s is planted", name).isTrue();
                long id = rs.getLong(1);
                c.rollback();
                return id;
            }
        }
    }

    /** The numbers of the versions the instances of one tenant are bound to, in their order. */
    private List<Integer> boundVersions(UUID tenant) throws SQLException {
        List<Integer> versions = new ArrayList<>();
        try (Connection c = Db.asAdmin();
             PreparedStatement st = c.prepareStatement("SELECT v.version "
                 + "FROM dispatch.instance i JOIN dispatch.definition_version v "
                 + "ON v.id = i.definition_version_id WHERE i.tenant_id = ? ORDER BY i.id")) {
            st.setObject(1, tenant);
            try (ResultSet rs = st.executeQuery()) {
                while (rs.next()) {
                    versions.add(rs.getInt(1));
                }
            }
            c.rollback();
        }
        return versions;
    }

    /** The state and the two marks of each version of one tenant, as text. */
    private Map<String, String> snapshot(UUID tenant) throws SQLException {
        Map<String, String> rows = new LinkedHashMap<>();
        for (Map<String, Object> row : versions(tenant)) {
            rows.put(row.get("name") + " " + row.get("version"), row.get("state") + " / "
                + row.get("activated_at") + " / " + row.get("left_force_at"));
        }
        return rows;
    }

    /** The two marks of each version of one selector of one tenant, as text. */
    private Map<String, String> stampsOf(UUID tenant, String selector) throws SQLException {
        Map<String, String> stamps = new LinkedHashMap<>(stamps(tenant));
        stamps.keySet().removeIf(key -> !key.startsWith(selector + " "));
        return stamps;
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
