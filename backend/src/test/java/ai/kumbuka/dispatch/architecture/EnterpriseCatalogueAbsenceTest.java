/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.architecture;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The community code carries no logic of the enterprise part of the
 * catalogue (DEC-0060/C1, C11; REA-0026 D26): the types {@code record} and
 * {@code versioned_ref} are known to the enterprise build alone, which
 * replaces the type check to carry them.
 *
 * <p>Three places are searched, each where a type would have to be named to
 * be carried. The Java code of the main tree, its comments removed: no string
 * literal names either type, and nothing names {@code versioned_ref} at all.
 * The store's migration line, where the type of a control field is declared:
 * no SQL literal names either type. The texts the declaration is built from:
 * none names {@code versioned_ref}. The word "record" in prose and the Java
 * keyword are not a type and are not searched for.
 *
 * <p>Runs as a plain unit test: it reads sources and needs no database.
 */
class EnterpriseCatalogueAbsenceTest {

    /** A Java string literal that names an enterprise type. */
    private static final Pattern JAVA_LITERAL = Pattern.compile("\"(record|versioned_ref)\"");

    /** A SQL string literal that names an enterprise type. */
    private static final Pattern SQL_LITERAL = Pattern.compile("'(record|versioned_ref)'");

    /** The one enterprise type whose name has no other meaning anywhere. */
    private static final String VERSIONED_REF = "versioned_ref";

    /** The planted source the red state reads, beside the test resources. */
    private static final String PLANTED = "architecture/planted-enterprise-type-check.java.txt";

    @Test
    void the_main_tree_names_no_type_of_the_enterprise_part_of_the_catalogue() {
        Path java = SourceTree.root("main");
        Path resources = java.getParent().resolve("resources");
        List<Path> sources = SourceTree.files(java);
        List<Path> migrations = files(resources.resolve("db").resolve("store"), ".sql");
        List<Path> texts = files(resources.resolve("messages"), ".properties");
        assertThat(List.of(sources.size(), migrations.size(), texts.size()))
            .as("the code, the store's migrations and the declaration's texts must have been "
                + "found, or the search would pass for want of looking")
            .allSatisfy(count -> assertThat(count).isPositive());

        List<String> offenders = new ArrayList<>();
        sources.forEach(file -> offenders.addAll(javaOffences(file.getFileName().toString(),
            SourceTree.code(file))));
        migrations.forEach(file -> offenders.addAll(sqlOffences(file.getFileName().toString(),
            SourceTree.text(file))));
        texts.forEach(file -> offenders.addAll(textOffences(file.getFileName().toString(),
            SourceTree.text(file))));
        assertThat(offenders)
            .as("the types record and versioned_ref belong to the enterprise part of the "
                + "catalogue (DEC-0060/C1); the community build refuses them as of no type it "
                + "carries, and an enterprise build carries them by replacing the type check "
                + "(DEC-0060/C11). Take the logic out of the community code")
            .isEmpty();
    }

    @Test
    void the_check_reports_an_enterprise_type_planted_in_each_place() {
        Path planted = SourceTree.root("test").getParent().resolve("resources").resolve(PLANTED);
        assertThat(javaOffences("PlantedTypeCheck.java", SourceTree.code(planted)))
            .as("RED STATE, observed: a planted type check that carries both enterprise types "
                + "is reported for each literal")
            .containsExactly("PlantedTypeCheck.java names the type record",
                "PlantedTypeCheck.java names the type versioned_ref");
        assertThat(javaOffences("Documented.java", SourceTree.code(
                "/** A \"record\" is no type here. */ final class Documented { record R() { } }")))
            .as("RED STATE, observed: a comment and the keyword are not a type")
            .isEmpty();
        assertThat(sqlOffences("V99__planted.sql",
                "CHECK (type IN ('boolean', 'record', 'versioned_ref'))"))
            .as("RED STATE, observed: a store that declares the enterprise types is reported")
            .containsExactly("V99__planted.sql names the type record",
                "V99__planted.sql names the type versioned_ref");
        assertThat(textOffences("argument.properties", "startValues=a versioned_ref as text"))
            .as("RED STATE, observed: a declared text that names versioned_ref is reported")
            .containsExactly("argument.properties names the type versioned_ref");
    }

    /** The enterprise types a Java source names, its comments removed. */
    private static List<String> javaOffences(String name, String code) {
        List<String> offences = named(name, JAVA_LITERAL.matcher(code));
        if (offences.isEmpty() && code.contains(VERSIONED_REF)) {
            offences.add(name + " names the type " + VERSIONED_REF);
        }
        return offences;
    }

    /** The enterprise types a migration of the store names as a literal. */
    private static List<String> sqlOffences(String name, String sql) {
        return named(name, SQL_LITERAL.matcher(sql));
    }

    /** Whether a text of the declaration names versioned_ref. */
    private static List<String> textOffences(String name, String text) {
        return text.contains(VERSIONED_REF) ? List.of(name + " names the type " + VERSIONED_REF)
            : List.of();
    }

    private static List<String> named(String name, Matcher literals) {
        List<String> offences = new ArrayList<>();
        while (literals.find()) {
            offences.add(name + " names the type " + literals.group(1));
        }
        return offences;
    }

    /** Every file with the suffix given under a directory, in a stable order. */
    private static List<Path> files(Path directory, String suffix) {
        try (Stream<Path> found = Files.walk(directory)) {
            return found.filter(file -> file.toString().endsWith(suffix)).sorted().toList();
        } catch (IOException unreadable) {
            throw new UncheckedIOException(unreadable);
        }
    }
}
