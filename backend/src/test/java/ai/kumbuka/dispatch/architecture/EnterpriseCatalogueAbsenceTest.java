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
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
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
 * no SQL literal names either type, its comments removed, but in the checks
 * of {@link #STRUCTURE_CHECKS}. Those are the structure of a record the
 * community store carries since V11 (REA-0027 D1, annex A1, ADR-0018/C12):
 * the type checks that admit both types and the kind of an element. Every
 * other statement, an index, a key or another check among them, is reported
 * (D4: no rule of an enterprise type in the community store). The texts the
 * declaration is built from, read entry by entry: none names
 * {@code versioned_ref}, and none names {@code record} as a type. Two rules decide where {@code record}, a word of
 * its own in any case, is a type. In the texts that describe the arguments
 * and their values ({@code argument.properties}, {@code value.properties};
 * DEC-0043 R17, R21) every entry says what a caller may send, so the word
 * there can only name a type, and every occurrence is reported. In every
 * other text an entry lists the types where it names {@code secret_ref}, the
 * one type no text names in any other sense, and the word is reported there.
 * Elsewhere "record" is prose ("stays on record", "such as a record"), as the
 * Java keyword is in the code, and the plural "records" is a verb; neither is
 * searched for.
 *
 * <p>Runs as a plain unit test: it reads sources and needs no database.
 */
class EnterpriseCatalogueAbsenceTest {

    /** A Java string literal that names an enterprise type. */
    private static final Pattern JAVA_LITERAL = Pattern.compile("\"(record|versioned_ref)\"");

    /** A SQL string literal that names an enterprise type. */
    private static final Pattern SQL_LITERAL = Pattern.compile("'(record|versioned_ref)'");

    /** A comment of a line of SQL. */
    private static final Pattern SQL_COMMENT = Pattern.compile("--[^\n]*");

    /** A statement that adds a check to a table of the store, by table and name. */
    private static final Pattern ADDED_CHECK = Pattern.compile(
        "^\\s*ALTER\\s+TABLE\\s+dispatch\\.(\\w+)\\s+ADD\\s+CONSTRAINT\\s+(\\w+)\\s+CHECK\\b",
        Pattern.CASE_INSENSITIVE);

    /**
     * The checks that name both types as the structure of a record, by table
     * and name, as annex A1 of REA-0027 lists them: the type checks, and the
     * kind of an element, whose kind record is no type.
     */
    private static final Set<String> STRUCTURE_CHECKS = Set.of(
        "control_field ck_control_field_type",
        "field_value ck_field_value_value_type",
        "field_value ck_field_value_typed_value",
        "field_list ck_field_list_value_type",
        "field_list_element ck_field_list_element_value_type",
        "field_list_element ck_field_list_element_typed_value",
        "field_list_element ck_field_list_element_node_kind");

    /** The one enterprise type whose name has no other meaning anywhere. */
    private static final String VERSIONED_REF = "versioned_ref";

    /** A community type that no text names in any other sense: an entry naming it lists the types. */
    private static final String SECRET_REF = "secret_ref";

    /** The word record of its own, in any case: never the plural records. */
    private static final Pattern RECORD = Pattern.compile("\\brecord\\b",
        Pattern.CASE_INSENSITIVE);

    /** The texts that describe the arguments and their values, where record can only be a type. */
    private static final Set<String> ARGUMENT_TEXTS = Set.of("argument.properties",
        "value.properties");

    /** The planted source the red state reads, beside the test resources. */
    private static final String PLANTED = "architecture/planted-enterprise-type-check.java.txt";

    /** The planted declaration texts the red state reads, beside the test resources. */
    private static final String PLANTED_TEXTS = "architecture/planted-declaration-texts.properties";

    /**
     * The planted texts of the arguments, under the name of the file they
     * stand in for, so that the guard reads them as it reads that file.
     */
    private static final String PLANTED_ARGUMENTS =
        "architecture/planted-argument-texts/argument.properties";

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
        assertThat(sqlOffences("V99__planted.sql", """
                -- The type checks of the structure; this comment says 'record'.
                ALTER TABLE dispatch.control_field
                    ADD CONSTRAINT ck_control_field_type
                        CHECK (type IN ('text', 'record', 'versioned_ref'));
                ALTER TABLE dispatch.field_list_element
                    ADD CONSTRAINT ck_field_list_element_node_kind
                        CHECK (node_kind IN ('value', 'record', 'list'));
                CREATE UNIQUE INDEX uq_field_list_element_versioned_ref
                    ON dispatch.field_list_element (field_list_id, text_value)
                    WHERE value_type = 'versioned_ref';
                ALTER TABLE dispatch.field_list_element
                    ADD CONSTRAINT ck_field_list_element_record_member
                        CHECK (value_type <> 'record' OR member_field_id IS NOT NULL);
                ALTER TABLE dispatch.field_value
                    ADD CONSTRAINT ck_control_field_type CHECK (value_type <> 'record');
                """))
            .as("RED STATE, observed: the checks of the structure are taken, and an index, "
                + "another check and a check of the structure's name on another table that "
                + "name an enterprise type are reported")
            .containsExactly("V99__planted.sql names the type versioned_ref",
                "V99__planted.sql names the type record",
                "V99__planted.sql names the type record");
        assertThat(textOffences("argument.properties", "startValues=a versioned_ref as text"))
            .as("RED STATE, observed: a declared text that names versioned_ref is reported")
            .containsExactly("argument.properties names the type versioned_ref in startValues");
        Path texts = SourceTree.root("test").getParent().resolve("resources")
            .resolve(PLANTED_TEXTS);
        assertThat(textOffences("planted-declaration-texts.properties", SourceTree.text(texts)))
            .as("RED STATE, observed: a planted list of the types that adds record is reported, "
                + "and the planted entries that use the word record in prose are not")
            .containsExactly("planted-declaration-texts.properties names the type record in "
                + "startValues");
        Path arguments = SourceTree.root("test").getParent().resolve("resources")
            .resolve(PLANTED_ARGUMENTS);
        assertThat(textOffences(arguments.getFileName().toString(), SourceTree.text(arguments)))
            .as("RED STATE, observed: in a text of the arguments record is reported in every "
                + "entry and in any case, with or without secret_ref, and the plural records is "
                + "not")
            .containsExactly("argument.properties names the type record in kindValues",
                "argument.properties names the type record in recordValues",
                "argument.properties names the type record in startValues");
        assertThat(textOffences("tool.properties",
                "kinds=of a Record the values of its fields, or of a secret_ref a name\n"
                    + "unrelate=Ends the record of the task. The ended curation stays on record."))
            .as("RED STATE, observed: in another text record is reported in any case in a list "
                + "of the types, and prose stays unreported")
            .containsExactly("tool.properties names the type record in kinds");
    }

    /** The enterprise types a Java source names, its comments removed. */
    private static List<String> javaOffences(String name, String code) {
        List<String> offences = named(name, JAVA_LITERAL.matcher(code));
        if (offences.isEmpty() && code.contains(VERSIONED_REF)) {
            offences.add(name + " names the type " + VERSIONED_REF);
        }
        return offences;
    }

    /**
     * The enterprise types a migration of the store names as a literal, its
     * comments removed, statement by statement, but in the checks of the
     * structure of a record.
     */
    private static List<String> sqlOffences(String name, String sql) {
        List<String> offences = new ArrayList<>();
        for (String statement : SQL_COMMENT.matcher(sql).replaceAll("").split(";")) {
            Matcher check = ADDED_CHECK.matcher(statement);
            if (check.find() && STRUCTURE_CHECKS.contains(check.group(1) + " " + check.group(2))) {
                continue;
            }
            offences.addAll(named(name, SQL_LITERAL.matcher(statement)));
        }
        return offences;
    }

    /**
     * The enterprise types the entries of a text of the declaration name:
     * versioned_ref in any entry; record as a word of its own, in any case,
     * in every entry of a text of the arguments and in every other text in an
     * entry that lists the types of the catalogue; by key in their order.
     */
    private static List<String> textOffences(String name, String text) {
        Properties entries = new Properties();
        try {
            entries.load(new StringReader(text));
        } catch (IOException unreadable) {
            throw new UncheckedIOException(unreadable);
        }
        List<String> offences = new ArrayList<>();
        for (String key : new TreeSet<>(entries.stringPropertyNames())) {
            String entry = entries.getProperty(key);
            if (entry.contains(VERSIONED_REF)) {
                offences.add(name + " names the type " + VERSIONED_REF + " in " + key);
            }
            boolean listsTypes = ARGUMENT_TEXTS.contains(name) || entry.contains(SECRET_REF);
            if (listsTypes && RECORD.matcher(entry).find()) {
                offences.add(name + " names the type record in " + key);
            }
        }
        return offences;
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
