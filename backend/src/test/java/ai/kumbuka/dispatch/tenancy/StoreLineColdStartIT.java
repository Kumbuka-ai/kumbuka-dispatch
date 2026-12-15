/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.tenancy;

import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The cold start of the store line: an empty database, and afterwards every
 * migration file of the line applied and this service's tables in place.
 *
 * <p>The shared half of a cold start -- the image becomes ready against a
 * database holding only what a deployment provisions, the schema owned by an
 * installer of the history, the runtime role created without superuser or
 * BYPASSRLS, the migrator keeping what it created, a second start leaving the
 * history as it was -- is measured by the conformance kit
 * ({@code ColdStartProbe}, {@code MigratorAttributeProbe},
 * {@code ServiceRoleConformanceProbe}, {@code ServiceRolePrivilegeProbe}). What
 * stays here is this service's own: the count of its migration files and the
 * tables its line names.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class StoreLineColdStartIT {

    @Test
    void flyway_creates_the_schema_and_its_table() throws SQLException, IOException {
        try (Connection c = Db.asAdmin()) {
            assertThat(scalar(c, "SELECT count(*) FROM information_schema.schemata "
                + "WHERE schema_name = 'dispatch'"))
                .as("the service's named schema must exist after boot")
                .isEqualTo("1");

            assertThat(scalar(c, "SELECT count(*) FROM information_schema.tables "
                + "WHERE table_schema = 'dispatch' AND table_name IN "
                + "('definition_version', 'instance', 'act', 'elicitation_question')"))
                .as("V1 of the store line must have created the definition, instance and act "
                    + "tables, and V5 the elicitation complex")
                .isEqualTo("4");

            // The expectation is counted from the migration directory rather
            // than written here as a number. A literal would have to be
            // maintained alongside every new migration, and the failure when
            // somebody forgets reads as "a migration did not apply" — which
            // sends the next reader looking at the database instead of at
            // this line. The two sources are genuinely different: one is the
            // files on disk, the other is what the database recorded running.
            List<String> versions = versionedMigrationFiles();
            long expected = versions.size();
            assertThat(expected)
                .as("the migration directory must have been found at all")
                .isPositive();

            // Only the versioned rows are counted. Flyway records its own
            // schema creation as an unversioned entry, and counting that as a
            // migration would make the assertion drift with the tool rather
            // than with the migration set.
            assertThat(scalar(c, "SELECT count(*) FROM dispatch.flyway_schema_history "
                + "WHERE success AND version IS NOT NULL"))
                .as("every versioned migration on disk must have applied successfully")
                .isEqualTo(String.valueOf(expected));

            // The last one applied, not the largest number: a step between two
            // versions (V16_1, version 16.1) is no integer, and the files run
            // in version order, so the last applied is the highest.
            assertThat(scalar(c, "SELECT version FROM dispatch.flyway_schema_history "
                + "WHERE success AND version IS NOT NULL ORDER BY installed_rank DESC LIMIT 1"))
                .as("and the schema must stand at the highest of them")
                .isEqualTo(versions.get(versions.size() - 1));
        }
    }

    /**
     * The versions the migration files in the migration directory name, as
     * Flyway writes them into its history ({@code V16_1} is {@code 16.1}),
     * lowest first.
     *
     * <p>Deliberately not a constant: this is the one list in the test that
     * would otherwise need editing every time a migration is added, and the
     * edit that gets forgotten produces a failure describing the wrong thing.
     */
    private static List<String> versionedMigrationFiles() throws IOException {
        String store = "src/main/resources/db/store";
        Path dir = Paths.get(Files.isDirectory(Paths.get(store)) ? store : "backend/" + store);
        Pattern versioned = Pattern.compile("V(\\d+)(?:_(\\d+))?__.*\\.sql");
        try (Stream<Path> files = Files.list(dir)) {
            return files.map(f -> versioned.matcher(f.getFileName().toString()))
                .filter(Matcher::matches)
                .sorted(Comparator.comparingInt((Matcher m) -> Integer.parseInt(m.group(1)))
                    .thenComparingInt(m -> m.group(2) == null ? 0 : Integer.parseInt(m.group(2))))
                .map(m -> m.group(2) == null ? m.group(1) : m.group(1) + "." + m.group(2))
                .toList();
        }
    }

    private static String scalar(Connection c, String sql) throws SQLException {
        try (Statement s = c.createStatement(); ResultSet rs = s.executeQuery(sql)) {
            rs.next();
            return rs.getString(1);
        }
    }
}
