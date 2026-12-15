/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The declaration of the six calls of T11 and of {@code read_definition} in
 * its new effect class (D5, D37, D40, D41, D42; ADR-0049; C4.7), held against
 * a list written here from the order, never read from the declaration: each
 * call with its one permission and its effect class, every argument with its
 * name, placement, requiredness and fallback, and the values of {@code
 * object}, {@code part}, {@code sort} and {@code direction}, each value
 * described in its bundle file; and the twenty-nine calls before keep the
 * arguments they had.
 *
 * <p>The tool schema of a call is built from the texts of the running service,
 * whose bundles only the running service builds, so the shape it takes -- a
 * pattern and no enumeration for {@code sort}, an enumeration for every other
 * closed set -- is held here on the two members of the declaration the schema
 * is read from: {@link Argument#itemPattern()} and {@link Argument#values()}.
 * The served schema is held by the conformance kit's {@code McpProtocolProbe}.
 */
class ListingDeclarationTest {

    private static final String TOP = "TOP";
    private static final String FIELDS = "FIELDS";

    /** An argument as the order declares it: name, placement, required, fallback. */
    private record Declared(String name, String placement, boolean required, String fallback) {
    }

    private static Declared top(String name) {
        return new Declared(name, TOP, true, null);
    }

    private static Declared top(String name, String fallback) {
        return new Declared(name, TOP, false, fallback);
    }

    private static Declared field(String name) {
        return new Declared(name, FIELDS, true, null);
    }

    private static Declared field(String name, String fallback) {
        return new Declared(name, FIELDS, false, fallback);
    }

    /** The arguments of the six calls and of read_definition, written from the order. */
    private static final Map<String, List<Declared>> ARGUMENTS = Map.of(
        "query", List.of(top("scope"), top("selector"), top("object", "task"),
            top("state", ""), top("apparatus", ""), top("bracket", ""), top("address", ""),
            top("tag", ""), top("activity", ""), top("verdict", ""), top("outcome", ""),
            top("due_until", ""), top("overdue", ""), top("reference", ""), top("reference_kind", ""), top("fields", ""),
            top("page_size", "50"), top("after", ""), top("sort", "id"),
            top("direction", "asc")),
        "annotate", List.of(top("address"), top("conflict_token", ""),
            top("idempotency_key", ""), field("part"), field("criterion", ""),
            field("question", ""), field("text")),
        "relate", List.of(top("address"), top("conflict_token", ""), field("curated_in")),
        "unrelate", List.of(top("address"), top("conflict_token", "")),
        "tag_attach", List.of(top("address"), field("tag")),
        "tag_detach", List.of(top("address"), field("tag")),
        "read_definition", List.of(top("scope"), top("selector"), top("version", "")));

    @Test
    void each_call_checks_its_one_permission_and_has_the_form_of_its_effect_class() {
        Map<ProcessVerb, List<Object>> expected = new LinkedHashMap<>();
        expected.put(ProcessVerb.QUERY, List.of("dispatch.instance.read",
            EffectClass.COLLECTION_READ));
        expected.put(ProcessVerb.ANNOTATE, List.of("dispatch.task.commission",
            EffectClass.ITEM_TRANSITION));
        expected.put(ProcessVerb.RELATE, List.of("dispatch.task.commission",
            EffectClass.ITEM_TRANSITION));
        expected.put(ProcessVerb.UNRELATE, List.of("dispatch.task.commission",
            EffectClass.ITEM_TRANSITION));
        expected.put(ProcessVerb.TAG_ATTACH, List.of("dispatch.task.tag",
            EffectClass.ITEM_TRANSITION));
        expected.put(ProcessVerb.TAG_DETACH, List.of("dispatch.task.tag",
            EffectClass.ITEM_TRANSITION));
        expected.put(ProcessVerb.READ_DEFINITION, List.of("dispatch.instance.read",
            EffectClass.COLLECTION_READ_CALL));
        expected.forEach((verb, form) -> {
            assertThat(verb.permissions()).as("%s checks one permission", verb.call()).hasSize(1);
            assertThat(List.of(verb.permissions().get(0).wireName(), verb.effectClass()))
                .as(verb.call()).isEqualTo(form);
        });
        assertThat(ProcessVerb.QUERY.reads()).isTrue();
        assertThat(ProcessVerb.READ_DEFINITION.reads()).isTrue();
        assertThat(List.of(ProcessVerb.ANNOTATE, ProcessVerb.RELATE, ProcessVerb.UNRELATE,
                ProcessVerb.TAG_ATTACH, ProcessVerb.TAG_DETACH))
            .noneMatch(ProcessVerb::reads);
    }

    @Test
    void each_call_takes_the_arguments_the_order_names_in_their_places() {
        List<String> differences = new ArrayList<>();
        ARGUMENTS.forEach((verb, arguments) ->
            differences.addAll(differences(verb, arguments, declared(verb))));
        assertThat(differences).as("every argument of the six calls and of read_definition as "
            + "the order declares it").isEmpty();
    }

    @Test
    void the_comparison_reports_a_missing_argument_a_moved_one_and_another_fallback() {
        List<Declared> planted = new ArrayList<>(ARGUMENTS.get("relate"));
        planted.add(field("remark", ""));
        List<Declared> moved = List.of(top("address"), top("conflict_token", ""),
            top("curated_in"));
        List<Declared> otherFallback = List.of(top("address"), top("conflict_token", "x"),
            field("curated_in"));

        assertThat(differences("relate", planted, declared("relate")))
            .as("RED STATE, observed: an argument the order names and the declaration lacks")
            .containsExactly("relate: remark FIELDS false  is missing");
        assertThat(differences("relate", moved, declared("relate")))
            .as("RED STATE, observed: an argument in another place")
            .containsExactly("relate: curated_in is declared as FIELDS true null, "
                + "the order names TOP true null");
        assertThat(differences("relate", otherFallback, declared("relate")))
            .as("RED STATE, observed: an argument with another fallback")
            .containsExactly("relate: conflict_token is declared as TOP false , "
                + "the order names TOP false x");
    }

    @Test
    void object_part_sort_and_direction_declare_their_values_each_described() {
        Map<String, List<String>> values = new LinkedHashMap<>();
        values.put("query object", List.of("task", "instance"));
        values.put("annotate part", List.of("dispatch", "answer"));
        values.put("query sort", List.of("id", "created_at", "fields.<name>"));
        values.put("query direction", List.of("asc", "desc"));
        values.put("query verdict", List.of("green", "red", "question"));
        values.put("query reference_kind", List.of("item", "reference"));
        assertThat(missingValues(values)).isEmpty();

        for (String key : List.of("objectTask", "objectInstance", "annotatePartDispatch",
                "annotatePartAnswer", "sortId", "sortCreatedAt", "sortField", "directionAsc",
                "directionDesc")) {
            assertThat(BundleFile.template("value", key)).as("the value %s is described", key)
                .isNotBlank();
        }
    }

    @Test
    void the_comparison_of_values_reports_a_value_the_declaration_lacks() {
        Map<String, List<String>> planted = Map.of("annotate part",
            List.of("dispatch", "answer", "remark"));
        assertThat(missingValues(planted))
            .as("RED STATE, observed: a value the order names and the declaration lacks")
            .containsExactly("annotate part: [dispatch, answer, remark] declared as "
                + "[dispatch, answer]");
    }

    @Test
    void sort_carries_its_pattern_open_and_every_other_closed_set_is_enumerated_alone() {
        Argument sort = ProcessVerb.QUERY.declared("sort");
        assertThat(sort.itemPattern()).as("the schema of sort carries a pattern (C4.7)")
            .isEqualTo("^(id|created_at|fields\\.[a-z][a-z0-9_]{0,62})$");
        assertThat("fields.estimate").matches(sort.itemPattern());
        assertThat("created_at").matches(sort.itemPattern());
        assertThat("fields.Estimate").doesNotMatch(sort.itemPattern());
        assertThat("rank").doesNotMatch(sort.itemPattern());

        List<String> patternedClosedSets = new ArrayList<>();
        for (ProcessVerb verb : ProcessVerb.values()) {
            for (Argument argument : verb.arguments()) {
                boolean closedSet = !argument.values().isEmpty();
                boolean list = Argument.ARRAY.equals(argument.type());
                if (closedSet && !list && argument.itemPattern() != null) {
                    patternedClosedSets.add(verb.verb() + " " + argument.name());
                }
            }
        }
        assertThat(patternedClosedSets)
            .as("sort of query alone is open beyond its values; every other closed set is "
                + "enumerated and carries no pattern")
            .containsExactly("query sort");
    }

    @Test
    void the_twenty_nine_calls_before_keep_their_arguments() {
        Map<String, List<Declared>> before = new LinkedHashMap<>();
        before.put("read_trace", List.of(top("address"), top("page_size", "50"),
            top("after", ""), top("sort", "id"), top("direction", "asc")));
        before.put("read_text", List.of(top("address"), top("part")));
        before.put("reference_attach", List.of(top("address"), field("kind"), field("value")));
        before.put("delete", List.of(top("address"), top("conflict_token", "")));
        before.put("conclude", List.of(top("address"), top("conflict_token", ""),
            top("confirmation", ""), field("text"), field("verdict", ""), field("outcome", ""),
            field("translation_basis", "")));
        List<String> differences = new ArrayList<>();
        before.forEach((verb, arguments) ->
            differences.addAll(differences(verb, arguments, declared(verb))));
        assertThat(differences).isEmpty();
        assertThat(ProcessVerb.READ_TRACE.declared("sort").itemPattern())
            .as("the sort of a trace stays a closed set of two").isNull();
        assertThat(ProcessVerb.values()).as("the thirty-seven, and define and activate of "
            + "REA-0026 (D28)").hasSize(39);
    }

    /** The arguments a call declares, in the form the order names them. */
    private static List<Declared> declared(String verb) {
        ProcessVerb call = ProcessVerb.valueOf(verb.toUpperCase(java.util.Locale.ROOT));
        return call.arguments().stream().map(a -> new Declared(a.name(), a.placement().name(),
            a.required(), a.fallback())).toList();
    }

    /** What differs between the arguments the order names and those declared, in order. */
    private static List<String> differences(String verb, List<Declared> expected,
                                            List<Declared> declared) {
        List<String> differ = new ArrayList<>();
        Map<String, Declared> byName = new LinkedHashMap<>();
        declared.forEach(d -> byName.put(d.name(), d));
        for (Declared one : expected) {
            Declared actual = byName.get(one.name());
            if (actual == null) {
                differ.add(verb + ": " + one.name() + " " + one.placement() + " "
                    + one.required() + " " + (one.fallback() == null ? "" : one.fallback())
                    + " is missing");
            } else if (!actual.equals(one)) {
                differ.add(verb + ": " + one.name() + " is declared as " + actual.placement()
                    + " " + actual.required() + " " + actual.fallback() + ", the order names "
                    + one.placement() + " " + one.required() + " " + one.fallback());
            }
        }
        if (differ.isEmpty() && !declared.stream().map(Declared::name).toList()
                .equals(expected.stream().map(Declared::name).toList())) {
            differ.add(verb + ": declares " + declared.stream().map(Declared::name).toList());
        }
        return differ;
    }

    /** The closed sets whose declared values differ from those the order names. */
    private static List<String> missingValues(Map<String, List<String>> expected) {
        List<String> differ = new ArrayList<>();
        expected.forEach((key, values) -> {
            String[] parts = key.split(" ");
            ProcessVerb verb = ProcessVerb.valueOf(parts[0].toUpperCase(java.util.Locale.ROOT));
            Argument argument = verb.argument(parts[1]).orElseGet(() ->
                verb.declaredField(parts[1]));
            if (!argument.valueNames().equals(values)) {
                differ.add(key + ": " + values + " declared as " + argument.valueNames());
            }
        });
        return differ;
    }
}
