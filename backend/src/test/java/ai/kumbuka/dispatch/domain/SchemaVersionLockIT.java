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
import ai.kumbuka.dispatch.tenancy.TenantContext;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The lock of {@code define} and {@code activate} on the row of their
 * selector under concurrency (REA-0026 D28): the two calls of one selector
 * are serialized, so that two versions written at once take different numbers
 * without a gap, and two activations of two drafts at once are both taken
 * and leave exactly one version in force, the one activated last (REA-0026
 * D6), which the unique index of the store on the active version of a
 * selector guards besides (D27).
 *
 * <p>Two transactions meet in each case, as in {@code TaskDraftLockIT}: the
 * first is held open in the test thread while the second runs on a thread of
 * its own ({@link Overlap}), and the first commits only once the database
 * reports the second waiting on a lock the first holds ({@link LockWaits}).
 *
 * <p>The red state of each case is the read the lock replaces, observed while
 * the first transaction is open: a read without the lock finds the versions of
 * the selector as they stood before the first, so a second transaction
 * deciding on it would take the number the first took, or keep the version in
 * force the first took out of force.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class SchemaVersionLockIT {

    private static final Actor PERSON = new Actor(InstanceWire.SUBJECT,
        Set.of(DispatchPermission.SCHEMA_MANAGE), IdentityKind.HUMAN);
    private static final Provenance PROVENANCE = new Provenance(InstanceWire.SUBJECT, null,
        DispatchPermission.SCHEMA_MANAGE, Provenance.Path.INTERFACE, null);
    private static final String VERSIONS = "SELECT version, state, activated_at IS NOT NULL "
        + "AS activated, left_force_at IS NOT NULL AS left_force FROM dispatch.definition_version "
        + "WHERE selector_id = (SELECT id FROM dispatch.selector WHERE name = ?) ORDER BY version";

    @Inject DefinitionService definitions;
    @Inject TenantContext tenantContext;
    @Inject EntityManager em;

    private final DefinitionFixture plant = new DefinitionFixture(InstanceWire.TENANT,
        InstanceWire.SCOPE);

    @Test
    void two_defines_of_one_selector_at_once_take_different_numbers_without_a_gap()
            throws Exception {
        String selector = planted("defines");

        Overlap overlap = stage().run(() -> {
            DefinitionView first = define(selector);
            assertThat(InstanceWire.single("SELECT count(*) FROM dispatch.definition_version v "
                    + "JOIN dispatch.selector s ON s.id = v.selector_id WHERE s.name = ?",
                    selector))
                .as("RED STATE, observed: while the first define is open, a read of the "
                    + "versions without the lock still finds the one version before it, and a "
                    + "second define deciding on it would take the number the first took")
                .isEqualTo(1);
            return first;
        }, () -> define(selector));

        assertThat(overlap.waited())
            .as("the second define waited on the lock the first held on the selector's row")
            .isTrue();
        assertThat(List.of(((DefinitionView) overlap.first()).version(),
                ((DefinitionView) overlap.second()).version()))
            .as("the two defines took different numbers, one after the other, without a gap")
            .containsExactly(2, 3);
        assertThat(InstanceWire.rows(VERSIONS, selector)).as("two drafts beside the first")
            .extracting(row -> row.get("state"))
            .containsExactly("active", "draft", "draft");
    }

    @Test
    void two_activations_of_two_drafts_at_once_leave_exactly_one_version_in_force()
            throws Exception {
        String selector = planted("activations");
        int second = definitions.define(InstanceWire.SCOPE, InstanceWire.SLUG, selector,
            content(), PROVENANCE).version();
        int third = definitions.define(InstanceWire.SCOPE, InstanceWire.SLUG, selector,
            content(), PROVENANCE).version();
        assertThat(definitions.read(InstanceWire.SCOPE, selector, null).version())
            .as("the read of the version in force marks version 1 in force, and commits it")
            .isEqualTo(1);

        Overlap overlap = stage().run(() -> {
            DefinitionView first = activate(selector, second);
            assertThat(InstanceWire.rows(VERSIONS + " LIMIT 1", selector))
                .as("RED STATE, observed: while the first activation is open, a read without "
                    + "the lock still finds version 1 in force, and a second activation deciding "
                    + "on it would leave two versions in force")
                .containsExactly(Map.of("version", 1, "state", "active", "activated", true,
                    "left_force", false));
            return first;
        }, () -> activate(selector, third));

        assertThat(overlap.waited())
            .as("the second activation waited on the lock the first held on the selector's row")
            .isTrue();
        assertThat(List.of(overlap.first(), overlap.second()))
            .as("both activations are taken, one after the other, and neither is refused: the "
                + "version in force is the one activated last (REA-0026 D6)")
            .allSatisfy(answered -> assertThat(answered).isInstanceOfSatisfying(
                DefinitionView.class, view -> assertThat(view.state()).isEqualTo("active")));
        assertThat(List.of(((DefinitionView) overlap.first()).version(),
                ((DefinitionView) overlap.second()).version()))
            .containsExactly(second, third);

        List<Map<String, Object>> marks = InstanceWire.rows("SELECT v.version, v.state, "
            + "v.activated_at, v.left_force_at FROM dispatch.definition_version v "
            + "JOIN dispatch.selector s ON s.id = v.selector_id WHERE s.name = ? "
            + "AND v.version IN (?, ?) ORDER BY v.version", selector, second, third);
        Map<String, Object> earlier = marks.get(0);
        Map<String, Object> later = marks.get(1);
        assertThat(later)
            .as("the version activated last is in force: active, activated, not out of force")
            .containsEntry("version", third).containsEntry("state", "active")
            .containsEntry("left_force_at", null);
        assertThat(earlier)
            .as("the other carries its mark of activation and its mark of leaving force, and "
                + "is retired")
            .containsEntry("version", second).containsEntry("state", "retired");
        assertThat(earlier.get("activated_at")).isNotNull();
        assertThat(earlier.get("left_force_at")).isNotNull();
        assertThat(instant(later, "activated_at"))
            .as("the activation that put the later version in force took the earlier one out "
                + "of force at the same instant, one instant for both marks")
            .isEqualTo(instant(earlier, "left_force_at"));
        assertThat(instant(earlier, "left_force_at"))
            .as("and the earlier version left force no sooner than it entered it")
            .isAfterOrEqualTo(instant(earlier, "activated_at"));
        List<Map<String, Object>> versions = InstanceWire.rows(VERSIONS, selector);
        assertThat(versions.stream()
                .filter(row -> Boolean.TRUE.equals(row.get("activated"))
                    && Boolean.FALSE.equals(row.get("left_force")))
                .map(row -> row.get("version"))
                .toList())
            .as("exactly one version is in force").containsExactly(third);
        assertThat(versions.stream().filter(row -> "active".equals(row.get("state"))).count())
            .as("and exactly one is active, as the unique index of V1 admits").isEqualTo(1);
        assertThat(InstanceWire.rows("SELECT v.version, a.sequence FROM dispatch.definition_act a "
                + "JOIN dispatch.definition_version v ON v.id = a.definition_version_id "
                + "JOIN dispatch.selector s ON s.id = v.selector_id "
                + "WHERE s.name = ? AND a.kind = 'activate' ORDER BY v.version", selector))
            .as("and two acts of activation are appended, one on each version")
            .containsExactly(Map.of("version", second, "sequence", 2),
                Map.of("version", third, "sequence", 2));
    }

    @Test
    void two_activations_of_one_draft_at_once_put_it_in_force_once_and_refuse_the_other()
            throws Exception {
        String selector = planted("activation-twice");
        int draft = definitions.define(InstanceWire.SCOPE, InstanceWire.SLUG, selector,
            content(), PROVENANCE).version();

        Overlap overlap = stage().run(() -> activate(selector, draft),
            () -> activate(selector, draft));

        assertThat(overlap.waited()).as("the second waited on the first's lock").isTrue();
        assertThat(((DefinitionView) overlap.first()).state()).isEqualTo("active");
        assertThat(overlap.second())
            .as("the second found the version in force and was refused by its state")
            .isInstanceOfSatisfying(DispatchException.class, refused -> {
                assertThat(refused.reason())
                    .isEqualTo(DispatchException.Reason.VERSION_ACTIVATED);
                assertThat(refused.versionState()).contains("active");
            });
        assertThat(InstanceWire.single("SELECT count(*) FROM dispatch.definition_act a "
                + "JOIN dispatch.definition_version v ON v.id = a.definition_version_id "
                + "JOIN dispatch.selector s ON s.id = v.selector_id "
                + "WHERE s.name = ? AND a.kind = 'activate'", selector))
            .as("exactly one act of activation stands").isEqualTo(1);
    }

    // -----------------------------------------------------------------------

    /** A mark of a version row as an instant. */
    private static java.time.Instant instant(Map<String, Object> row, String mark) {
        return ((java.sql.Timestamp) row.get(mark)).toInstant();
    }

    private Overlap.Stage stage() {
        return new Overlap.Stage(em, tenantContext, InstanceWire.TENANT);
    }

    /** A selector with a seeded version 1, active, which the first call that asks marks in force. */
    private String planted(String prefix) {
        String name = prefix + "-" + InstanceWire.suffix();
        plant.version(plant.selector(name), 1, "active", true, false, false);
        return name;
    }

    private DefinitionView define(String selector) {
        return definitions.define(InstanceWire.SCOPE, InstanceWire.SLUG, selector, content(),
            PROVENANCE);
    }

    private DefinitionView activate(String selector, int version) {
        return definitions.activate(PERSON, InstanceWire.SCOPE, selector, version, PROVENANCE);
    }

    /** The smallest version: what a return needs, nothing declared. */
    private static DefinitionService.Define content() {
        return new DefinitionService.Define(false, false, List.of(), List.of(), List.of(),
            List.of(), List.of());
    }
}
