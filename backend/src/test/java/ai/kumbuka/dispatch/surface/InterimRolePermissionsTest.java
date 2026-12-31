/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import ai.kumbuka.dispatch.domain.ScopePermission;
import io.quarkus.security.StringPermission;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.security.runtime.QuarkusPrincipal;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The interim source of the permissions: which permissions a token with the
 * realm roles {@code dispatch-console}, {@code dispatch-executor}, {@code
 * dispatch-reader} and {@code dispatch-text-reader} holds once the source has
 * seen it.
 *
 * <p>The expectation is the table "The interim mapping of step 2" of
 * REA-0010, written here name by name, and read back from the identity the
 * way the checks read it, through {@code checkPermission}: never from the
 * source's own table. {@code dispatch.instance.refer} is the console's there
 * and not the executor's. From T10 on the catalogue names {@code
 * dispatch.instance.read-free-fields} where it named {@code read-metadata}
 * (D15), and {@code dispatch.instance.read-text-own} where it named the read
 * as holder and the read as commissioner; the roles reach as far as before.
 */
class InterimRolePermissionsTest {

    /** The permission of the appendices of a task (D46), which both roles hold. */
    private static final String APPENDIX_ATTACH = "dispatch.task.appendix-attach";

    /**
     * Every permission of the catalogue, by name, as REA-0010 lists it, the
     * three names the catalogue retired, which no role may hold any more, and
     * the permission of the versions of a selector (REA-0026 D29).
     */
    private static final List<String> CATALOGUE = List.of(
        "dispatch.task.commission", "dispatch.task.execute", "dispatch.task.decide",
        "dispatch.task.confirm", "dispatch.task.withdraw", "dispatch.task.tag",
        APPENDIX_ATTACH, "dispatch.instance.start", "dispatch.instance.conclude", "dispatch.instance.withdraw",
        "dispatch.instance.refer", "dispatch.instance.read",
        "dispatch.instance.read-free-fields", "dispatch.instance.read-text",
        "dispatch.instance.read-text-own", "dispatch.instance.read-metadata",
        "dispatch.instance.read-text-as-holder", "dispatch.instance.read-text-as-commissioner",
        "dispatch.schema.manage");

    private static final String SCHEMA_MANAGE = "dispatch.schema.manage";

    private static final Set<String> CONSOLE = Set.of(
        "dispatch.instance.start", "dispatch.instance.conclude", "dispatch.instance.withdraw",
        "dispatch.instance.refer",
        "dispatch.task.commission", "dispatch.task.decide", "dispatch.task.confirm",
        "dispatch.task.withdraw", "dispatch.task.tag", APPENDIX_ATTACH,
        "dispatch.instance.read", "dispatch.instance.read-free-fields",
        "dispatch.instance.read-text", SCHEMA_MANAGE);

    private static final Set<String> EXECUTOR = Set.of(
        "dispatch.task.execute", "dispatch.task.tag", APPENDIX_ATTACH,
        "dispatch.instance.read", "dispatch.instance.read-free-fields",
        "dispatch.instance.read-text-own");

    /**
     * The reader's role stands for reading a task or an instance, its head and
     * its free fields, and for nothing else: a caller holding it alone holds
     * read permissions only, the row {@code SCOPE_READ_ONLY} of C8.7.
     */
    private static final Set<String> READER = Set.of(
        "dispatch.instance.read", "dispatch.instance.read-free-fields");

    /** The text reader's role: the reader's permissions and every text of a scope, and no write. */
    private static final Set<String> TEXT_READER = Set.of(
        "dispatch.instance.read", "dispatch.instance.read-free-fields",
        "dispatch.instance.read-text");

    @Test
    void the_text_reader_role_stands_for_reading_the_texts_and_for_no_write() {
        assertThat(held("dispatch-text-reader")).containsExactlyInAnyOrderElementsOf(TEXT_READER);
        assertThat(held("dispatch-reader")).as("the reader alone reads no text")
            .doesNotContain("dispatch.instance.read-text");
        Set<String> union = new TreeSet<>(EXECUTOR);
        union.addAll(TEXT_READER);
        assertThat(held("dispatch-executor", "dispatch-text-reader"))
            .as("beside the executor's role it adds the texts and nothing else")
            .containsExactlyInAnyOrderElementsOf(union);
    }

    @Test
    void the_console_role_stands_for_the_consoles_permissions() {
        assertThat(held("dispatch-console")).containsExactlyInAnyOrderElementsOf(CONSOLE);
    }

    @Test
    void the_reader_role_stands_for_reading_alone() {
        assertThat(held("dispatch-reader")).containsExactlyInAnyOrderElementsOf(READER);
        Set<String> union = new TreeSet<>(CONSOLE);
        union.addAll(READER);
        assertThat(held("dispatch-console", "dispatch-reader"))
            .as("beside another role it adds nothing the other lacks")
            .containsExactlyInAnyOrderElementsOf(union);
    }

    @Test
    void the_executor_role_stands_for_the_executors_permissions() {
        assertThat(held("dispatch-executor")).containsExactlyInAnyOrderElementsOf(EXECUTOR);
    }

    /**
     * The keeping of the versions of a selector is the console's: a person
     * puts a version in force, and the role under which agents run does not
     * stand for it (REA-0026 D29).
     */
    @Test
    void schema_manage_is_the_consoles_and_not_the_executors() {
        assertThat(held("dispatch-console")).contains(SCHEMA_MANAGE);
        assertThat(held("dispatch-executor")).doesNotContain(SCHEMA_MANAGE);
        assertThat(held("dispatch-console", "dispatch-executor"))
            .as("RED STATE, observed: the union of both roles holds it, so its absence above is "
                + "the executor's role and not the check").contains(SCHEMA_MANAGE);
    }

    @Test
    void both_roles_stand_for_the_union() {
        Set<String> union = new TreeSet<>(CONSOLE);
        union.addAll(EXECUTOR);
        assertThat(held("dispatch-console", "dispatch-executor"))
            .containsExactlyInAnyOrderElementsOf(union);
    }

    @Test
    void neither_role_stands_for_no_permission_and_another_role_for_none_either() {
        assertThat(held()).as("a token without a role of the service holds nothing").isEmpty();
        assertThat(held("worklist-editor", "dispatch-admin"))
            .as("a role the source does not name stands for nothing").isEmpty();
    }

    @Test
    void the_retired_names_of_the_reads_are_granted_to_no_role() {
        assertThat(held("dispatch-console", "dispatch-executor"))
            .doesNotContain("dispatch.instance.read-metadata",
                "dispatch.instance.read-text-as-holder",
                "dispatch.instance.read-text-as-commissioner");
    }

    @Test
    void the_executor_reads_its_own_text_and_the_console_every_text() {
        assertThat(held("dispatch-executor")).contains("dispatch.instance.read-text-own")
            .doesNotContain("dispatch.instance.read-text");
        assertThat(held("dispatch-console")).contains("dispatch.instance.read-text")
            .doesNotContain("dispatch.instance.read-text-own");
    }

    @Test
    void a_declared_call_s_permission_over_a_scope_is_held_as_the_roles_stand_for_it() {
        for (String roles : List.of("dispatch-console", "dispatch-executor", "dispatch-reader",
                "dispatch-text-reader")) {
            SecurityIdentity augmented = InterimRolePermissions.withPermissions(
                identity("a-subject", roles));
            Set<String> overAScope = new TreeSet<>();
            for (String name : CATALOGUE) {
                if (augmented.checkPermissionBlocking(new ScopePermission(name, "a-scope"))) {
                    overAScope.add(name);
                }
            }
            assertThat(overAScope).as(roles + ": the realm roles are the tenant's, so a scope "
                    + "changes nothing the source grants").isEqualTo(held(roles));
        }
        SecurityIdentity reader = InterimRolePermissions.withPermissions(
            identity("a-subject", "dispatch-reader"));
        assertThat(reader.checkPermissionBlocking(
                new ScopePermission("dispatch.task.commission", "a-scope")))
            .as("RED STATE, observed: a permission the role does not stand for is refused over "
                + "a scope as well").isFalse();
    }

    @Test
    void the_roles_stay_on_the_identity_and_the_subject_is_kept() {
        SecurityIdentity augmented = InterimRolePermissions.withPermissions(
            identity("a-subject", "dispatch-console"));
        assertThat(augmented.getPrincipal().getName()).isEqualTo("a-subject");
        assertThat(augmented.getRoles()).containsExactly("dispatch-console");
    }

    /** The permissions of the catalogue an identity with these roles holds, read as the checks read them. */
    private static Set<String> held(String... roles) {
        SecurityIdentity augmented = InterimRolePermissions.withPermissions(
            identity("a-subject", roles));
        Set<String> held = new TreeSet<>();
        for (String name : CATALOGUE) {
            if (augmented.checkPermissionBlocking(new StringPermission(name))) {
                held.add(name);
            }
        }
        return held;
    }

    private static SecurityIdentity identity(String subject, String... roles) {
        var builder = QuarkusSecurityIdentity.builder()
            .setPrincipal(new QuarkusPrincipal(subject));
        for (String role : roles) {
            builder.addRole(role);
        }
        return builder.build();
    }
}
