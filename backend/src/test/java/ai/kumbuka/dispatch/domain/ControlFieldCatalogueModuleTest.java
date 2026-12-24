/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.repository.DefinitionRepository;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

/**
 * The check of the values of a start against the whole catalogue of the
 * community part (DEC-0060/C1, C2, C4, C5, C7, C8; REA-0026 D9, D21), on a
 * version built of mocked rows: the type secret_ref, every type as a field
 * marked many, a text counted in code points, a number as the exact decimal
 * the wire reads, and a type the build does not carry. Each refusal names the
 * field by its path and never the value, and stands beside the call that is
 * taken, its red state.
 *
 * <p>The version planted here declares, in its start contract, an optional
 * secret_ref {@code secret}, an optional text {@code note}, an optional number
 * {@code amount}, the required choice list {@code tags} of the enumeration
 * low, high, the optional ref list {@code links}, the optional text list
 * {@code words}, an optional field {@code nested} of the type record and an
 * optional field {@code pinned} of the type versioned_ref, neither of which
 * the build carries (REA-0027 D7). Every expectation is written here.
 */
class ControlFieldCatalogueModuleTest {

    /** A value the caller sends that no refusal may give back. */
    private static final String MARKED = "zz-marked-8521";

    /** The type check of the community build, which these probes hold (REA-0026 D26). */
    private static final ControlFieldTypeCheck TYPE_CHECK = new CommunityControlFieldTypeCheck();

    private static final String SECRET = "secret";
    private static final String NOTE = "note";
    private static final String AMOUNT = "amount";
    private static final String TAGS = "tags";
    private static final String LINKS = "links";
    private static final String WORDS = "words";
    private static final String NESTED = "nested";
    private static final String PINNED = "pinned";
    private static final String HIGH = "high";
    private static final String LOW = "low";
    private static final String A_DOCUMENT = "document://acme/report/7";

    /** U+1F600, one code point outside the basic plane, two UTF-16 units. */
    private static final String GRINNING = new String(Character.toChars(0x1F600));

    // -----------------------------------------------------------------------
    // secret_ref (DEC-0060/C8)
    // -----------------------------------------------------------------------

    @Test
    void a_secret_ref_outside_the_form_of_c8_is_refused_by_its_path() {
        for (String wrong : List.of("", "a".repeat(255) + "b", MARKED + " x", MARKED + "@x",
                MARKED + "ä", "vault:" + MARKED + "\n")) {
            assertRefused(Map.of(TAGS, List.of(HIGH), SECRET, wrong),
                DispatchException.Reason.CONTRACT_FIELD_MISTYPED, "fields.values.secret");
        }
        for (Object wrong : List.<Object>of(7, true, List.of("vault:x"))) {
            assertRefused(Map.of(TAGS, List.of(HIGH), SECRET, wrong),
                DispatchException.Reason.CONTRACT_FIELD_MISTYPED, "fields.values.secret");
        }

        String longest = "Az09._/:-".repeat(28) + "abc";
        assertThat(longest).hasSize(255);
        assertThat(values(Map.of(TAGS, List.of(HIGH), SECRET, longest)))
            .as("RED STATE, observed: 255 characters of the allowed set are taken as given")
            .containsEntry(SECRET, List.of(new TypedValue(null, null, null, longest, null, null,
                null, null)));
        assertThat(values(Map.of(TAGS, List.of(HIGH), SECRET, "vault:prod/db.password")))
            .as("and a name with a prefix, which the service does not evaluate")
            .containsEntry(SECRET, List.of(new TypedValue(null, null, null,
                "vault:prod/db.password", null, null, null, null)));
    }

    // -----------------------------------------------------------------------
    // Lists (DEC-0060/C2, C4)
    // -----------------------------------------------------------------------

    @Test
    void a_list_of_each_type_is_taken_in_its_order_and_an_empty_one_as_empty() {
        Map<String, List<TypedValue>> taken = values(Map.of(TAGS, List.of(LOW, HIGH),
            LINKS, List.of(A_DOCUMENT, "document://acme/item/1", "document://acme/review/2.1"),
            WORDS, List.of("b", "a", "b")));
        assertThat(taken.get(TAGS)).as("the choices in the order given")
            .containsExactly(new TypedValue(null, null, null, null, 31L, null, null, null),
                new TypedValue(null, null, null, null, 32L, null, null, null));
        assertThat(taken.get(LINKS)).extracting(TypedValue::textValue)
            .containsExactly(A_DOCUMENT, "document://acme/item/1", "document://acme/review/2.1");
        assertThat(taken.get(WORDS)).as("a text list takes a value twice, in its order")
            .extracting(TypedValue::textValue).containsExactly("b", "a", "b");

        assertThat(values(Map.of(TAGS, List.of(HIGH), WORDS, List.of())))
            .as("an optional list arrives empty and is a list without elements")
            .containsEntry(WORDS, List.of());
    }

    @Test
    void a_required_list_that_is_absent_or_empty_is_refused_as_missing() {
        assertRefused(Map.of(WORDS, List.of(MARKED)),
            DispatchException.Reason.CONTRACT_FIELD_MISSING, "fields.values.tags");
        assertRefused(Map.of(TAGS, List.of(), WORDS, List.of(MARKED)),
            DispatchException.Reason.CONTRACT_FIELD_MISSING, "fields.values.tags");

        assertThat(values(Map.of(TAGS, List.of(LOW), WORDS, List.of(MARKED))))
            .as("RED STATE, observed: the same start with one element is taken")
            .containsKeys(TAGS, WORDS);
    }

    @Test
    void a_list_for_a_single_field_and_a_single_value_for_a_list_are_refused_as_mistyped() {
        assertRefused(Map.of(TAGS, HIGH), DispatchException.Reason.CONTRACT_FIELD_MISTYPED,
            "fields.values.tags");
        assertRefused(Map.of(TAGS, List.of(HIGH), WORDS, MARKED),
            DispatchException.Reason.CONTRACT_FIELD_MISTYPED, "fields.values.words");
        assertRefused(Map.of(TAGS, List.of(HIGH), NOTE, List.of(MARKED)),
            DispatchException.Reason.CONTRACT_FIELD_MISTYPED, "fields.values.note");
        assertRefused(Map.of(TAGS, List.of(HIGH), WORDS, Arrays.asList(MARKED, null)),
            DispatchException.Reason.CONTRACT_FIELD_MISTYPED, "fields.values.words");
        assertRefused(Map.of(TAGS, List.of(HIGH), WORDS, List.of(MARKED, 7)),
            DispatchException.Reason.CONTRACT_FIELD_MISTYPED, "fields.values.words");

        assertThat(values(Map.of(TAGS, List.of(HIGH), WORDS, List.of(MARKED), NOTE, MARKED)))
            .as("RED STATE, observed: each field in its own form is taken")
            .containsKeys(TAGS, WORDS, NOTE);
    }

    @Test
    void a_repeated_choice_or_ref_is_refused_and_an_element_outside_the_enumeration_too() {
        assertRefused(Map.of(TAGS, List.of(HIGH, LOW, HIGH)),
            DispatchException.Reason.CONTRACT_FIELD_MISTYPED, "fields.values.tags");
        assertRefused(Map.of(TAGS, List.of(HIGH), LINKS, List.of("document://" + MARKED,
                "document://" + MARKED)),
            DispatchException.Reason.CONTRACT_FIELD_MISTYPED, "fields.values.links");
        assertRefused(Map.of(TAGS, List.of(HIGH, MARKED)),
            DispatchException.Reason.CONTRACT_VALUE_UNENUMERATED, "fields.values.tags");
        assertRefused(Map.of(TAGS, List.of(HIGH), LINKS, List.of("https://" + MARKED)),
            DispatchException.Reason.CONTRACT_FIELD_MISTYPED, "fields.values.links");

        assertThat(values(Map.of(TAGS, List.of(HIGH, LOW), LINKS, List.of("document://a",
                "document://b"))))
            .as("RED STATE, observed: the same lists without a repetition are taken")
            .containsKeys(TAGS, LINKS);
    }

    // -----------------------------------------------------------------------
    // Text and number (DEC-0060/C7, REA-0026 D9, D21)
    // -----------------------------------------------------------------------

    @Test
    void a_text_is_counted_in_code_points_as_the_store_counts_it() {
        assertRefused(Map.of(TAGS, List.of(HIGH), NOTE, "x".repeat(4097)),
            DispatchException.Reason.CONTRACT_FIELD_MISTYPED, "fields.values.note");
        assertRefused(Map.of(TAGS, List.of(HIGH), NOTE, GRINNING.repeat(4097)),
            DispatchException.Reason.CONTRACT_FIELD_MISTYPED, "fields.values.note");
        assertRefused(Map.of(TAGS, List.of(HIGH), WORDS, List.of("x".repeat(4097))),
            DispatchException.Reason.CONTRACT_FIELD_MISTYPED, "fields.values.words");

        String outside = GRINNING.repeat(4096);
        assertThat(outside.length()).as("8192 UTF-16 units").isEqualTo(8192);
        assertThat(values(Map.of(TAGS, List.of(HIGH), NOTE, outside)))
            .as("RED STATE, observed: 4096 characters outside the basic plane are taken as "
                + "sent, which a count of UTF-16 units would refuse")
            .containsEntry(NOTE, List.of(new TypedValue(null, null, null, outside, null, null,
                null, null)));
    }

    @Test
    void a_number_the_store_cannot_hold_or_a_binary_one_is_refused_and_a_decimal_kept_exact() {
        for (Object wrong : List.<Object>of(new BigDecimal("1e200000"),
                new BigDecimal("1e-16384"), 0.1, 0.1f, "0.1")) {
            assertRefused(Map.of(TAGS, List.of(HIGH), AMOUNT, wrong),
                DispatchException.Reason.CONTRACT_FIELD_MISTYPED, "fields.values.amount");
        }

        for (String exact : List.of("0.1", "0.2", "1.50", "123456789012345678901234567890",
                "0.123456789012345678901234567890", "1e131071", "1e-16383")) {
            assertThat(values(Map.of(TAGS, List.of(HIGH), AMOUNT, new BigDecimal(exact)))
                    .get(AMOUNT))
                .as("RED STATE, observed: %s is taken with its digits and its scale", exact)
                .extracting(TypedValue::numberValue)
                .satisfiesExactly(taken -> assertThat(taken.toString())
                    .isEqualTo(new BigDecimal(exact).toString()));
        }
    }

    // -----------------------------------------------------------------------
    // A type the build does not carry (DEC-0060/C11)
    // -----------------------------------------------------------------------

    @Test
    void a_value_of_a_type_the_build_does_not_carry_is_refused_as_mistyped() {
        assertRefused(Map.of(TAGS, List.of(HIGH), NESTED, Map.of("inner", MARKED)),
            DispatchException.Reason.CONTRACT_FIELD_MISTYPED, "fields.values.nested");
        assertRefused(Map.of(TAGS, List.of(HIGH), NESTED, MARKED),
            DispatchException.Reason.CONTRACT_FIELD_MISTYPED, "fields.values.nested");
        assertRefused(Map.of(TAGS, List.of(HIGH), PINNED, MARKED),
            DispatchException.Reason.CONTRACT_FIELD_MISTYPED, "fields.values.pinned");
        assertRefused(Map.of(TAGS, List.of(HIGH), PINNED, Map.of("address", MARKED,
                "version", 2)),
            DispatchException.Reason.CONTRACT_FIELD_MISTYPED, "fields.values.pinned");

        assertThat(values(Map.of(TAGS, List.of(HIGH))))
            .as("RED STATE, observed: the same start without the field is taken")
            .containsOnlyKeys(TAGS);
    }

    // -----------------------------------------------------------------------

    /** The values a start of the version takes, by field name, each with its typed values. */
    private static Map<String, List<TypedValue>> values(Map<String, Object> given) {
        Map<String, List<TypedValue>> taken = new java.util.LinkedHashMap<>();
        for (CheckedField checked : ContractCheck.startValues(TYPE_CHECK, version(), given)) {
            taken.put(checked.field().name(), checked.values());
        }
        return Collections.unmodifiableMap(taken);
    }

    private static void assertRefused(Map<String, Object> given,
                                      DispatchException.Reason reason, String path) {
        assertThatThrownBy(() -> ContractCheck.startValues(TYPE_CHECK, version(), given))
            .isInstanceOfSatisfying(DispatchException.class, refused -> {
                assertThat(refused.reason()).as("refused by its rule: %s", given.keySet())
                    .isEqualTo(reason);
                assertThat(refused.offenders()).as("naming the field by its path")
                    .containsExactly(path);
                assertThat(refused.getMessage() + refused.offenders())
                    .as("and never the value sent").doesNotContain(MARKED);
            });
    }

    /** The planted version: its fields in the order of its start contract. */
    private static DefinitionRepository.Declared version() {
        List<ControlField> fields = new ArrayList<>();
        fields.add(field(1, SECRET, "secret_ref", null, false));
        fields.add(field(2, NOTE, "text", null, false));
        fields.add(field(3, AMOUNT, "number", null, false));
        fields.add(field(4, TAGS, "choice", 30L, true));
        fields.add(field(5, LINKS, "ref", null, true));
        fields.add(field(6, WORDS, "text", null, true));
        fields.add(field(7, NESTED, "record", null, false));
        fields.add(field(8, PINNED, "versioned_ref", null, false));
        List<ContractField> contract = List.of(start(1, false), start(2, false),
            start(3, false), start(4, true), start(5, false), start(6, false), start(7, false),
            start(8, false));
        return new DefinitionRepository.Declared(Mockito.mock(DefinitionVersion.class),
            List.of(), List.of(), List.of(), List.of(value(31L, LOW), value(32L, HIGH)),
            fields, contract);
    }

    private static ControlField field(long id, String name, String type,
                                      @Nullable Long enumeration, boolean many) {
        ControlField field = Mockito.mock(ControlField.class);
        when(field.id()).thenReturn(id);
        when(field.name()).thenReturn(name);
        when(field.type()).thenReturn(type);
        when(field.many()).thenReturn(many);
        when(field.enumerationId()).thenReturn(Optional.ofNullable(enumeration));
        return field;
    }

    private static ContractField start(long field, boolean required) {
        ContractField row = Mockito.mock(ContractField.class);
        when(row.activityId()).thenReturn(Optional.empty());
        when(row.controlFieldId()).thenReturn(field);
        when(row.required()).thenReturn(required);
        return row;
    }

    private static EnumerationValue value(long id, String text) {
        EnumerationValue value = Mockito.mock(EnumerationValue.class);
        when(value.id()).thenReturn(id);
        when(value.enumerationId()).thenReturn(30L);
        when(value.value()).thenReturn(text);
        return value;
    }
}
