/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import ai.kumbuka.dispatch.fixture.LogLines;
import io.smallrye.config.PropertiesConfigSource;
import io.smallrye.config.SmallRyeConfigBuilder;
import org.eclipse.microprofile.config.Config;
import org.eclipse.microprofile.config.spi.ConfigSource;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.LogRecord;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The service refuses to start without its own scope.
 *
 * <p>The tenant is the tenancy template's: its start check and the absence of
 * a default in the shipped file are held by the conformance kit
 * ({@code TenancyConfigurationGuardProbe}, and the template's own tests in the
 * kit). The scope is this service's key, checked by
 * {@link ScopeConfigurationGuard}, and its cases stay here.
 *
 * <p>The property under test is an ABSENCE -- that
 * {@code application.properties} carries no default scope -- so the shipped
 * file is loaded from disk, with no environment and no system properties
 * behind it, and the guard is run against exactly that. Beside it, the four
 * ways of leaving the setting out that reach a deployment: absent, empty,
 * blank, and present-but-not-a-uuid.
 */
class ScopeConfigurationGuardTest {

    private static final String A_UUID = "00000000-0000-0000-0000-000000000001";
    private static final String ANOTHER_UUID = "00000000-0000-0000-0000-000000000010";
    private static final String TENANT_KEY = "dispatch.tenant-id";

    /**
     * The refusal stands in a log line of its own: the log format carries no
     * exception (C13.1, C13.2), so the reason a start is refused reaches an
     * operator's crash loop only through that line. It names the problem by
     * its constant and carries no setting's value.
     */
    @Test
    void the_refusal_stands_in_a_log_line_of_its_own() {
        List<LogRecord> lines = LogLines.of(PlatformLog.class, () ->
            ScopeConfigurationGuard.requireConfigured(shipped()));

        assertThat(lines)
            .as("RED STATE, observed with the guard only throwing: no line said why the start "
                + "was refused, and the format no longer prints the exception that did")
            .singleElement()
            .satisfies(line -> {
                assertThat(line.getLevel().intValue()).as("WARN, a configuration anomaly")
                    .isEqualTo(Level.WARNING.intValue());
                assertThat(LogLines.text(line)).isEqualTo("start refused: "
                    + PlatformLog.StartProblem.SCOPE_NOT_SET);
                assertThat(line.getThrown()).as("the line carries no exception").isNull();
            });
    }

    /** The file a deployment ships, with nothing behind it, carries no scope. */
    @Test
    void the_shipped_configuration_does_not_carry_a_scope() {
        Config withTenant = withOverrides(Map.of(TENANT_KEY, A_UUID));

        assertThatThrownBy(() -> ScopeConfigurationGuard.requireConfigured(withTenant))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining(ScopeConfigurationGuard.SCOPE_KEY)
            .as("the message names the variable, because the remedy is to set it")
            .hasMessageContaining(ScopeConfigurationGuard.SCOPE_VARIABLE);
    }

    @Test
    void an_empty_value_is_not_a_set_value() {
        assertThatThrownBy(() -> ScopeConfigurationGuard.requireConfigured(withOverrides(
            Map.of(TENANT_KEY, A_UUID, ScopeConfigurationGuard.SCOPE_KEY, ""))))
            .isInstanceOf(IllegalStateException.class)
            .as("an exported-but-empty variable is the ordinary shape of a misconfigured "
                + "deployment, and it arrives as a present key with a blank value")
            .hasMessageContaining(ScopeConfigurationGuard.SCOPE_KEY);
    }

    @Test
    void a_blank_value_is_not_a_set_value_either() {
        assertThatThrownBy(() -> ScopeConfigurationGuard.requireConfigured(withOverrides(
            Map.of(TENANT_KEY, A_UUID, ScopeConfigurationGuard.SCOPE_KEY, "   "))))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining(ScopeConfigurationGuard.SCOPE_KEY);
    }

    @Test
    void a_value_that_is_not_a_uuid_is_refused_where_it_is_set_and_not_where_it_is_used() {
        assertThatThrownBy(() -> ScopeConfigurationGuard.requireConfigured(withOverrides(
            Map.of(TENANT_KEY, A_UUID, ScopeConfigurationGuard.SCOPE_KEY, "the-home-scope"))))
            .isInstanceOf(IllegalStateException.class)
            .as("it reaches the store line as a placeholder. Failing at a cast there would "
                + "report a SQL error and never mention the setting")
            .hasMessageContaining(ScopeConfigurationGuard.SCOPE_KEY)
            .hasMessageContaining("uuid");
    }

    /**
     * Without this, every assertion above would hold just as well against a
     * guard that refuses unconditionally.
     */
    @Test
    void with_the_scope_set_the_guard_answers_it() {
        assertThat(ScopeConfigurationGuard.requireConfigured(withOverrides(Map.of(
                TENANT_KEY, A_UUID, ScopeConfigurationGuard.SCOPE_KEY, ANOTHER_UUID))))
            .hasToString(ANOTHER_UUID);
    }

    /**
     * The configuration this test assembles actually expands expressions: a
     * configuration that does not expand answers the raw {@code ${…}} text,
     * the guard refuses it as "not a uuid", and every assertion above passes
     * whether or not a default is back. So the instrument is checked first,
     * against a property whose value is nothing BUT an expression.
     */
    @Test
    void the_configuration_under_test_expands_expressions_at_all() {
        Config config = withOverrides(Map.of(
            TENANT_KEY, A_UUID, ScopeConfigurationGuard.SCOPE_KEY, ANOTHER_UUID));

        assertThat(config.getValue("quarkus.flyway.placeholders.dispatchScopeId",
                String.class))
            .as("the shipped file writes this placeholder as a reference to the scope key. "
                + "If it comes back as the reference rather than as the value, this test "
                + "class is measuring nothing")
            .isEqualTo(ANOTHER_UUID);
    }

    /**
     * The shipped file still routes the two values into the migration set: a
     * file that dropped the lines would migrate with an unresolved placeholder
     * rather than refusing. Read as text, because this is a statement about
     * the file.
     */
    @Test
    void the_shipped_file_still_feeds_both_values_to_flyway() {
        String text = shippedText();

        assertThat(text).contains("quarkus.flyway.placeholders.dispatchTenantId="
            + "${" + TENANT_KEY + "}");
        assertThat(text).contains("quarkus.flyway.placeholders.dispatchScopeId="
            + "${" + ScopeConfigurationGuard.SCOPE_KEY + "}");
    }

    /** The shipped file, and nothing else — no environment, no system properties. */
    private static Config shipped() {
        return withOverrides(Map.of());
    }

    /**
     * The shipped file with named values put on top.
     *
     * <p>The overrides go into a source of higher ordinal rather than being
     * edited into the file's own map, so what is under test stays the shipped
     * file in every case and the override is visibly an addition.
     */
    private static Config withOverrides(Map<String, String> overrides) {
        SmallRyeConfigBuilder builder = new SmallRyeConfigBuilder()
            // addDefaultInterceptors() is what makes `${…}` expand. Without
            // it the configuration answers the RAW text of a property, and a
            // default written into the file is never reached — so the guard
            // refuses "not a uuid" on the literal `${DISPATCH_SCOPE_ID:…}`
            // and this test stays green with the default back in place.
            //
            // Measured: it did exactly that, in the red probe of this very
            // assertion, which is the only reason it is not still doing it.
            .addDefaultInterceptors()
            .withSources(shippedSource());
        if (!overrides.isEmpty()) {
            builder.withSources(new PropertiesConfigSource(
                new HashMap<>(overrides), "the deployment's environment", 500));
        }
        return builder.build();
    }

    private static ConfigSource shippedSource() {
        try {
            return new PropertiesConfigSource(shippedPath().toUri().toURL(), 100);
        } catch (Exception e) {
            throw new IllegalStateException("could not read the shipped configuration", e);
        }
    }

    private static String shippedText() {
        try {
            return Files.readString(shippedPath());
        } catch (Exception e) {
            throw new IllegalStateException("could not read the shipped configuration", e);
        }
    }

    /** Same two-candidate form the source-tree guards use, for the same reason. */
    private static Path shippedPath() {
        Path direct = Paths.get("src", "main", "resources", "application.properties");
        Path fromRepoRoot = Paths.get("backend", "src", "main", "resources",
            "application.properties");
        Path path = Files.isRegularFile(direct) ? direct : fromRepoRoot;
        assertThat(Files.isRegularFile(path))
            .as("the shipped configuration %s must exist — run from the module directory",
                path)
            .isTrue();
        return path;
    }
}
