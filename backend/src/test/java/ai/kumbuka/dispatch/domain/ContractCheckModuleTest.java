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
import java.time.LocalDate;
import java.util.AbstractList;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

/**
 * The checks of a start against the start contract and the schema of its
 * version, and of a closing's return against the version, on a version built
 * of mocked rows: each rule refuses by its reason, names the field by its path
 * and never the value (DEC-0056/C7, C21), and each refusal has its red state
 * beside it, the same call with the value corrected, which is taken.
 *
 * <p>The version planted here: a start contract of a required number {@code
 * amount}, an optional choice {@code priority} of the enumeration low, high,
 * an optional boolean {@code urgent}, an optional date {@code due} and an
 * optional text {@code summary}; a field {@code internal} in the schema that
 * the start contract does not name; and the outcome labels {@code approved}
 * of the version, {@code reviewed} of the activity 9 and {@code foreign} of
 * the activity 10. The result contract of the activity 9 names the required
 * {@code amount} and the optional {@code priority}, that of the activity 10
 * the field {@code internal}. A delivery is held to the activity of its task
 * as a closing is to the version (REA-0010 D38), and a translation basis
 * without a label is refused by both.
 */
class ContractCheckModuleTest {

    /** A value the caller sends that no refusal may give back. */
    private static final String MARKED = "zz-marked-7319";

    /** The type check of the community build, which these probes hold (REA-0026 D26). */
    private static final ControlFieldTypeCheck TYPE_CHECK = new CommunityControlFieldTypeCheck();

    private static final String AMOUNT = "amount";
    private static final String PRIORITY = "priority";
    private static final String URGENT = "urgent";
    private static final String SUMMARY = "summary";
    private static final String APPROVED = "approved";
    private static final String BASIS = "basis";
    private static final String GREEN = "green";
    private static final String REVIEWED = "reviewed";
    private static final String OUTCOME_PATH = "fields.outcome";
    private static final String BASIS_PATH = "fields.translation_basis";
    private static final String AMOUNT_PATH = "fields.values.amount";
    private static final String PRIORITY_PATH = "fields.values.priority";
    private static final String URGENT_PATH = "fields.values.urgent";
    private static final String SUMMARY_PATH = "fields.values.summary";
    private static final String SOURCE = "source";
    private static final String SOURCE_PATH = "fields.values.source";
    private static final String TAGS = "tags";
    private static final String SCORES = "scores";

    /** A number the caller sends in a list that no refusal may give back. */
    private static final String MARKED_NUMBER = "7319.7319";

    /** The paths of every field the start contract names, in its order. */
    private static final List<String> CONTRACT = List.of(AMOUNT_PATH, PRIORITY_PATH,
        URGENT_PATH, "fields.values.due", SUMMARY_PATH);

    // -----------------------------------------------------------------------
    // The start contract
    // -----------------------------------------------------------------------

    @Test
    void every_field_of_every_type_is_taken_in_its_typed_column() {
        List<CheckedField> checked = ContractCheck.startValues(TYPE_CHECK, version(false, false),
            Map.of(AMOUNT, 12, PRIORITY, "high", URGENT, true, "due", "2026-12-01",
                SUMMARY, "a text"));

        assertThat(checked).extracting(c -> c.field().name())
            .as("in the order of the start contract")
            .containsExactly(AMOUNT, PRIORITY, URGENT, "due", SUMMARY);
        assertThat(checked).extracting(CheckedField::value).containsExactly(
            new TypedValue(null, BigDecimal.valueOf(12), null, null, null, null, null, null),
            new TypedValue(null, null, null, null, 32L, null, null, null),
            new TypedValue(true, null, null, null, null, null, null, null),
            new TypedValue(null, null, LocalDate.of(2026, 12, 1), null, null, null, null, null),
            new TypedValue(null, null, null, "a text", null, null, null, null));
    }

    @Test
    void a_ref_takes_the_complete_address_of_a_delivery_an_item_or_a_document_as_given() {
        for (String address : List.of("dispatch://probe/review/7.2", "worklist://probe/item/12",
                "document://probe/contracts/frame-2026", "worklist://" + "x".repeat(4085))) {
            assertThat(ContractCheck.startValues(TYPE_CHECK, withRef(), Map.of(SOURCE, address)))
                .extracting(CheckedField::value)
                .as("the address as given, in text_value (V9)")
                .containsExactly(new TypedValue(null, null, null, address, null, null, null, null));
        }
    }

    @Test
    void a_value_that_is_no_complete_address_is_refused_as_a_ref_by_its_path() {
        for (Object wrong : List.<Object>of("", MARKED, "https://" + MARKED,
                "worklist://" + MARKED + " 12", "dispatch://", "mailto://" + MARKED,
                "WORKLIST://" + MARKED, " worklist://" + MARKED, "worklist://" + MARKED + "\n",
                "worklist:/" + MARKED, 12, true, "worklist://" + "x".repeat(4086))) {
            assertRefused(() -> ContractCheck.startValues(TYPE_CHECK, withRef(), Map.of(SOURCE, wrong)),
                DispatchException.Reason.CONTRACT_FIELD_MISTYPED, List.of(SOURCE_PATH));
        }
        assertThat(ContractCheck.startValues(TYPE_CHECK, withRef(), Map.of(SOURCE,
                "worklist://" + MARKED)))
            .as("RED STATE, observed: the same field with an address is taken").hasSize(1);
    }

    @Test
    void a_required_field_that_did_not_arrive_is_refused_by_its_path() {
        Map<String, Object> without = new HashMap<>();
        without.put(AMOUNT, null);
        without.put(SUMMARY, MARKED);
        assertRefused(() -> ContractCheck.startValues(TYPE_CHECK, version(false, false), without),
            DispatchException.Reason.CONTRACT_FIELD_MISSING, List.of(AMOUNT_PATH));

        assertThat(ContractCheck.startValues(TYPE_CHECK, version(false, false),
                Map.of(AMOUNT, 1, SUMMARY, MARKED)))
            .as("RED STATE, observed: the same start with the field is taken")
            .hasSize(2);
    }

    @Test
    void a_field_the_start_contract_does_not_name_is_refused_with_the_fields_it_names() {
        assertRefused(() -> ContractCheck.startValues(TYPE_CHECK, version(false, false),
                Map.of(AMOUNT, 1, "internal", MARKED)),
            DispatchException.Reason.CONTRACT_FIELD_UNDECLARED, CONTRACT);
        assertRefused(() -> ContractCheck.startValues(TYPE_CHECK, version(false, false),
                Map.of(AMOUNT, 1, MARKED, MARKED)),
            DispatchException.Reason.CONTRACT_FIELD_UNDECLARED, CONTRACT);

        assertThat(ContractCheck.startValues(TYPE_CHECK, version(false, false), Map.of(AMOUNT, 1)))
            .as("RED STATE, observed: the same start without the field is taken").hasSize(1);
    }

    @Test
    void a_value_of_another_type_than_its_field_is_refused_by_its_path() {
        for (Map.Entry<String, Object> wrong : Map.<String, Object>of(AMOUNT, MARKED,
                URGENT, MARKED, "due", MARKED, SUMMARY, 7, PRIORITY, 3).entrySet()) {
            refusedAsMistyped(wrong);
        }
        for (Object binary : List.<Object>of(1.5, 1.5f)) {
            refusedAsMistyped(Map.entry(AMOUNT, binary));
        }
        assertRefused(() -> ContractCheck.startValues(TYPE_CHECK, version(false, false),
                Map.of(AMOUNT, 1, SUMMARY, "x".repeat(TypedValue.TEXT_BOUND + 1))),
            DispatchException.Reason.CONTRACT_FIELD_MISTYPED, List.of(SUMMARY_PATH));

        assertThat(ContractCheck.startValues(TYPE_CHECK, version(false, false),
                Map.of(AMOUNT, new BigDecimal("1.5"), URGENT, false, "due", "2026-01-31",
                    SUMMARY, "x".repeat(TypedValue.TEXT_BOUND))))
            .as("RED STATE, observed: the same fields with values of their types are taken, "
                + "a number as the exact decimal the wire reads (REA-0026 D9)")
            .hasSize(4);
    }

    /** A start whose one value of the entry given is not of its field's type. */
    private static void refusedAsMistyped(Map.Entry<String, Object> wrong) {
        Map<String, Object> given = new HashMap<>(Map.of(AMOUNT, 1));
        given.put(wrong.getKey(), wrong.getValue());
        assertRefused(() -> ContractCheck.startValues(TYPE_CHECK, version(false, false), given),
            DispatchException.Reason.CONTRACT_FIELD_MISTYPED,
            List.of("fields.values." + wrong.getKey()));
    }

    @Test
    void a_choice_outside_its_enumeration_is_refused_by_its_path() {
        assertRefused(() -> ContractCheck.startValues(TYPE_CHECK, version(false, false),
                Map.of(AMOUNT, 1, PRIORITY, MARKED)),
            DispatchException.Reason.CONTRACT_VALUE_UNENUMERATED,
            List.of(PRIORITY_PATH));

        assertThat(ContractCheck.startValues(TYPE_CHECK, version(false, false),
                Map.of(AMOUNT, 1, PRIORITY, "low")))
            .as("RED STATE, observed: the same start with a value of the enumeration is taken")
            .extracting(CheckedField::value)
            .contains(new TypedValue(null, null, null, null, 31L, null, null, null));
    }

    // -----------------------------------------------------------------------
    // The return of a closing
    // -----------------------------------------------------------------------

    @Test
    void a_verdict_and_a_label_the_version_requires_are_refused_by_their_part_where_missing() {
        assertRefused(() -> ContractCheck.closing(version(true, false), null, null, null),
            DispatchException.Reason.RETURN_PART_MISSING, List.of("fields.verdict"));
        assertRefused(() -> ContractCheck.closing(version(false, true), GREEN, null, null),
            DispatchException.Reason.RETURN_PART_MISSING, List.of(OUTCOME_PATH));

        assertThat(ContractCheck.closing(version(true, true), GREEN, APPROVED, BASIS))
            .as("RED STATE, observed: the same return with both is taken, the label by its row")
            .isEqualTo(new ContractCheck.Return(GREEN, 41L));
        assertThat(ContractCheck.closing(version(false, false), null, null, null))
            .as("and a version that requires neither takes a return with neither")
            .isEqualTo(new ContractCheck.Return(null, null));
    }

    @Test
    void a_label_is_one_of_the_versions_labels_and_comes_with_its_translation_basis() {
        assertRefused(() -> ContractCheck.closing(version(false, false), null, MARKED, BASIS),
            DispatchException.Reason.RETURN_OUTCOME_UNDECLARED, List.of(OUTCOME_PATH));
        assertRefused(() -> ContractCheck.closing(version(false, false), null, "reviewed",
                BASIS),
            DispatchException.Reason.RETURN_OUTCOME_UNDECLARED, List.of(OUTCOME_PATH));
        assertRefused(() -> ContractCheck.closing(version(false, false), null, APPROVED, null),
            DispatchException.Reason.RETURN_PART_MISSING, List.of("fields.translation_basis"));

        assertThat(ContractCheck.closing(version(false, false), null, APPROVED, MARKED))
            .as("RED STATE, observed: a label of the version with its basis is taken")
            .isEqualTo(new ContractCheck.Return(null, 41L));
    }

    @Test
    void a_translation_basis_without_a_label_is_refused_on_a_closing() {
        assertRefused(() -> ContractCheck.closing(version(false, false), null, null, MARKED),
            DispatchException.Reason.RETURN_BASIS_UNLABELLED, List.of(BASIS_PATH));

        assertThat(ContractCheck.closing(version(false, false), GREEN, null, null))
            .as("RED STATE, observed: the same return without the basis is taken")
            .isEqualTo(new ContractCheck.Return(GREEN, null));
    }

    // -----------------------------------------------------------------------
    // The return of a delivery, against the activity of its task
    // -----------------------------------------------------------------------

    @Test
    void a_verdict_and_a_label_the_activity_requires_are_refused_by_their_part_where_missing() {
        assertRefused(() -> ContractCheck.delivery(version(false, false), activity(true, false),
                null, null, null),
            DispatchException.Reason.RETURN_PART_MISSING, List.of("fields.verdict"));
        assertRefused(() -> ContractCheck.delivery(version(false, false), activity(false, true),
                GREEN, null, null),
            DispatchException.Reason.RETURN_PART_MISSING, List.of(OUTCOME_PATH));
        assertRefused(() -> ContractCheck.delivery(version(true, true), activity(false, false),
                null, REVIEWED, null),
            DispatchException.Reason.RETURN_PART_MISSING, List.of(BASIS_PATH));

        assertThat(ContractCheck.delivery(version(false, false), activity(true, true), GREEN,
                REVIEWED, MARKED))
            .as("RED STATE, observed: the same return with both is taken, the label of the "
                + "activity by its row")
            .isEqualTo(new ContractCheck.Return(GREEN, 42L));
        assertThat(ContractCheck.delivery(version(true, true), activity(false, false), null,
                null, null))
            .as("and what the version requires binds a delivery in nothing")
            .isEqualTo(new ContractCheck.Return(null, null));
    }

    @Test
    void a_label_is_one_of_the_activitys_own_and_a_basis_stands_with_a_label_alone() {
        assertRefused(() -> ContractCheck.delivery(version(false, false), activity(false, false),
                null, APPROVED, BASIS),
            DispatchException.Reason.RETURN_OUTCOME_UNDECLARED, List.of(OUTCOME_PATH));
        assertRefused(() -> ContractCheck.delivery(version(false, false), activity(false, false),
                null, "foreign", BASIS),
            DispatchException.Reason.RETURN_OUTCOME_UNDECLARED, List.of(OUTCOME_PATH));
        assertRefused(() -> ContractCheck.delivery(version(false, false), activity(false, false),
                null, MARKED, BASIS),
            DispatchException.Reason.RETURN_OUTCOME_UNDECLARED, List.of(OUTCOME_PATH));
        assertRefused(() -> ContractCheck.delivery(version(false, false), activity(false, false),
                null, null, MARKED),
            DispatchException.Reason.RETURN_BASIS_UNLABELLED, List.of(BASIS_PATH));

        assertThat(ContractCheck.delivery(version(false, false), activity(false, false), null,
                REVIEWED, MARKED))
            .as("RED STATE, observed: a label of the activity with its basis is taken")
            .isEqualTo(new ContractCheck.Return(null, 42L));
    }

    @Test
    void a_task_without_an_activity_is_held_to_an_empty_contract() {
        assertThat(ContractCheck.delivery(version(true, true), null, null, null, null))
            .as("nothing is required").isEqualTo(new ContractCheck.Return(null, null));
        assertRefused(() -> ContractCheck.delivery(version(false, false), null, null, REVIEWED,
                BASIS),
            DispatchException.Reason.RETURN_OUTCOME_UNDECLARED, List.of(OUTCOME_PATH));
        assertRefused(() -> ContractCheck.resultValues(TYPE_CHECK, version(false, false), null,
                Map.of(AMOUNT, 1)),
            DispatchException.Reason.CONTRACT_FIELD_UNDECLARED, List.of());
        assertThat(ContractCheck.resultValues(TYPE_CHECK, version(false, false), null, Map.of()))
            .as("RED STATE, observed: no value is taken").isEmpty();
    }

    @Test
    void the_values_of_a_delivery_are_held_to_the_result_contract_of_its_activity() {
        assertRefused(() -> ContractCheck.resultValues(TYPE_CHECK, version(false, false),
                activity(false, false), Map.of(PRIORITY, "low")),
            DispatchException.Reason.CONTRACT_FIELD_MISSING, List.of(AMOUNT_PATH));
        assertRefused(() -> ContractCheck.resultValues(TYPE_CHECK, version(false, false),
                activity(false, false), Map.of(AMOUNT, 1, URGENT, true)),
            DispatchException.Reason.CONTRACT_FIELD_UNDECLARED,
            List.of(AMOUNT_PATH, PRIORITY_PATH));
        assertRefused(() -> ContractCheck.resultValues(TYPE_CHECK, version(false, false),
                activity(false, false), Map.of(AMOUNT, MARKED)),
            DispatchException.Reason.CONTRACT_FIELD_MISTYPED, List.of(AMOUNT_PATH));
        assertRefused(() -> ContractCheck.resultValues(TYPE_CHECK, version(false, false),
                activity(false, false), Map.of(AMOUNT, 1, PRIORITY, MARKED)),
            DispatchException.Reason.CONTRACT_VALUE_UNENUMERATED, List.of(PRIORITY_PATH));

        assertThat(ContractCheck.resultValues(TYPE_CHECK, version(false, false), activity(false, false),
                Map.of(AMOUNT, 3, PRIORITY, "high")))
            .as("RED STATE, observed: the values of the contract in their types are taken, in "
                + "the order of the contract")
            .extracting(CheckedField::value)
            .containsExactly(new TypedValue(null, BigDecimal.valueOf(3), null, null, null, null,
                    null, null),
                new TypedValue(null, null, null, null, 32L, null, null, null));
    }

    // -----------------------------------------------------------------------
    // The type check the build carries (REA-0026 D26)
    // -----------------------------------------------------------------------

    @Test
    void the_first_refusal_a_type_check_answers_refuses_the_act_by_its_code_and_path() {
        List<Map<String, Object>> asked = new ArrayList<>();
        ControlFieldTypeCheck refusing = ofValues((version, contract, values) -> {
            asked.add(values);
            return List.of(new FieldRefusal(FieldRefusal.Code.CONTRACT_VALUE_UNENUMERATED, SUMMARY),
                new FieldRefusal(FieldRefusal.Code.CONTRACT_FIELD_MISTYPED, AMOUNT));
        });

        assertRefused(() -> ContractCheck.startValues(refusing, version(false, false),
                Map.of(AMOUNT, 1, SUMMARY, MARKED)),
            DispatchException.Reason.CONTRACT_VALUE_UNENUMERATED, List.of(SUMMARY_PATH));
        assertThat(asked).as("asked once, with the contract's fields and the values sent")
            .containsExactly(Map.of(AMOUNT, 1, SUMMARY, MARKED));
        assertThat(ContractCheck.startValues(ofValues((version, contract, values) -> List.of()),
                version(false, false), Map.of(AMOUNT, 1, SUMMARY, MARKED)))
            .as("RED STATE, observed: the same values, admitted by a check that answers no "
                + "refusal, are taken").hasSize(2);
    }

    @Test
    void a_field_the_contract_does_not_name_is_refused_before_the_type_check_is_asked() {
        List<Map<String, Object>> asked = new ArrayList<>();
        ControlFieldTypeCheck recording = ofValues((version, contract, values) -> {
            asked.add(values);
            return List.of();
        });

        assertRefused(() -> ContractCheck.startValues(recording, version(false, false),
                Map.of(AMOUNT, 1, MARKED, MARKED)),
            DispatchException.Reason.CONTRACT_FIELD_UNDECLARED, CONTRACT);
        assertThat(asked).as("the check never sees a name the caller chose").isEmpty();
        ContractCheck.startValues(recording, version(false, false), Map.of(AMOUNT, 1));
        assertThat(asked).as("RED STATE, observed: the same start without the field asks it")
            .hasSize(1);
    }

    @Test
    void a_type_check_that_names_a_field_outside_the_contract_or_admits_what_the_store_cannot_hold_fails() {
        assertThatThrownBy(() -> ContractCheck.startValues(ofValues(
                    (version, contract, values) -> List.of(
                        new FieldRefusal(FieldRefusal.Code.CONTRACT_FIELD_MISTYPED, MARKED))),
                version(false, false), Map.of(AMOUNT, 1)))
            .as("a refusal that names no field of the contract is a defect of the check, never "
                + "an answer that could carry a name the caller chose")
            .isInstanceOf(IllegalStateException.class)
            .hasMessageNotContaining(MARKED);
        assertThatThrownBy(() -> ContractCheck.startValues(
                ofValues((version, contract, values) -> List.of()),
                version(false, false), Map.of(AMOUNT, MARKED)))
            .as("a value admitted that is not of the type the store holds is a defect of the "
                + "check, never a row")
            .isInstanceOf(IllegalStateException.class)
            .hasMessageNotContaining(MARKED);
    }

    // -----------------------------------------------------------------------
    // The bound of a list in the community build (REA-0026 D34)
    // -----------------------------------------------------------------------

    /**
     * A list of more than 1,000 elements is refused as one not of its field's
     * type, by its path and without a value, at a start and at a delivery,
     * for a list of texts and a list of numbers; a list of 1,000 is taken.
     *
     * <p>RED STATE, observed 2026-12-12 before the bound was added: both lists
     * of 1,001 elements were taken at a start and at a delivery.
     */
    @Test
    void a_list_above_1000_elements_is_refused_by_its_path_at_a_start_and_a_delivery() {
        for (String field : List.of(TAGS, SCORES)) {
            String path = "fields.values." + field;
            assertRefused(() -> ContractCheck.startValues(TYPE_CHECK, withLists(),
                    Map.of(field, elementsOf(field, 1_001))),
                DispatchException.Reason.CONTRACT_FIELD_MISTYPED, List.of(path));
            assertRefused(() -> ContractCheck.resultValues(TYPE_CHECK, withLists(),
                    activity(false, false), Map.of(field, elementsOf(field, 1_001))),
                DispatchException.Reason.CONTRACT_FIELD_MISTYPED, List.of(path));

            assertThat(ContractCheck.startValues(TYPE_CHECK, withLists(),
                    Map.of(field, elementsOf(field, 1_000))))
                .as("RED STATE, observed: the same list of %s with 1,000 elements is taken at a "
                    + "start, every element", field)
                .singleElement().extracting(checked -> checked.values().size())
                .isEqualTo(1_000);
            assertThat(ContractCheck.resultValues(TYPE_CHECK, withLists(), activity(false, false),
                    Map.of(field, elementsOf(field, 1_000))))
                .as("and at a delivery").singleElement()
                .extracting(checked -> checked.values().size()).isEqualTo(1_000);
        }
    }

    /**
     * The length of a list is refused before any of its elements is typed:
     * the community check reads no element of a list of 1,001 whose first
     * element is not of its field's type.
     *
     * <p>RED STATE, observed 2026-12-12 before the bound was added: the check
     * read the first element and refused the list by it.
     */
    @Test
    void a_list_above_its_bound_is_refused_before_any_element_is_read() {
        DefinitionRepository.Declared version = withLists();
        List<ContractField> contract = version.contracts().stream()
            .filter(row -> row.activityId().isEmpty()).toList();

        CountedList above = new CountedList(1_001, BigDecimal.ONE);
        assertThat(TYPE_CHECK.refusals(version, contract, Map.of(TAGS, above)))
            .as("a list of texts of 1,001 elements, its first a number, is refused as mistyped")
            .containsExactly(new FieldRefusal(FieldRefusal.Code.CONTRACT_FIELD_MISTYPED, TAGS));
        assertThat(above.reads()).as("and not one element was read to refuse it").isZero();

        CountedList within = new CountedList(1_000, BigDecimal.ONE);
        assertThat(TYPE_CHECK.refusals(version, contract, Map.of(TAGS, within)))
            .as("the same list with 1,000 elements is refused by its first element")
            .containsExactly(new FieldRefusal(FieldRefusal.Code.CONTRACT_FIELD_MISTYPED, TAGS));
        assertThat(within.reads())
            .as("RED STATE, observed: within the bound the check reads the first element, so "
                + "the count of none above is a list that was never typed")
            .isPositive();
    }

    /**
     * The bound is the community check's and no other part's: under a check
     * that admits every list, the service's own check of the values takes a
     * list of 1,001 elements and turns each into a typed value (REA-0026 D26,
     * D34).
     */
    @Test
    void a_type_check_without_the_bound_has_a_list_of_1001_elements_taken() {
        ControlFieldTypeCheck unbounded = ofValues((version, contract, values) -> List.of());
        assertThat(ContractCheck.startValues(unbounded, withLists(),
                Map.of(TAGS, elementsOf(TAGS, 1_001))))
            .as("a start takes all 1,001 elements").singleElement()
            .extracting(checked -> checked.values().size()).isEqualTo(1_001);
        assertThat(ContractCheck.resultValues(unbounded, withLists(), activity(false, false),
                Map.of(SCORES, elementsOf(SCORES, 1_001))))
            .as("and so does a delivery").singleElement()
            .extracting(checked -> checked.values().size()).isEqualTo(1_001);
        assertRefused(() -> ContractCheck.startValues(TYPE_CHECK, withLists(),
                Map.of(TAGS, elementsOf(TAGS, 1_001))),
            DispatchException.Reason.CONTRACT_FIELD_MISTYPED, List.of("fields.values." + TAGS));
    }

    /** A list of texts or of numbers of the length given, each element marked. */
    private static List<Object> elementsOf(String field, int length) {
        List<Object> elements = new ArrayList<>();
        for (int i = 0; i < length; i++) {
            elements.add(TAGS.equals(field) ? MARKED + "-" + i
                : new BigDecimal(MARKED_NUMBER).add(BigDecimal.valueOf(i)));
        }
        return elements;
    }

    /**
     * A list of a length, every element a text but the first, which counts
     * every read of an element.
     */
    private static final class CountedList extends AbstractList<Object> {

        private final int size;
        private final Object first;
        private int reads;

        CountedList(int size, Object first) {
            this.size = size;
            this.first = first;
        }

        @Override
        public Object get(int index) {
            reads++;
            return index == 0 ? first : "an element";
        }

        @Override
        public int size() {
            return size;
        }

        int reads() {
            return reads;
        }
    }

    /**
     * A version whose start contract names the optional list of texts {@code
     * tags} and the optional list of numbers {@code scores}, and so does the
     * result contract of the activity 9.
     */
    private static DefinitionRepository.Declared withLists() {
        ControlField tags = field(11, TAGS, "text", null);
        when(tags.many()).thenReturn(true);
        ControlField scores = field(12, SCORES, "number", null);
        when(scores.many()).thenReturn(true);
        return new DefinitionRepository.Declared(Mockito.mock(DefinitionVersion.class),
            List.of(), List.of(), List.of(), List.of(), List.of(tags, scores),
            List.of(start(11, false), start(12, false), result(9L, 11, false),
                result(9L, 12, false)));
    }

    // -----------------------------------------------------------------------

    private static void assertRefused(Runnable call, DispatchException.Reason reason,
                                      List<String> paths) {
        assertThatThrownBy(call::run)
            .isInstanceOfSatisfying(DispatchException.class, refused -> {
                assertThat(refused.reason()).as("refused by its rule").isEqualTo(reason);
                assertThat(refused.offenders()).as("naming the field by its path")
                    .containsExactlyElementsOf(paths);
                assertThat(refused.getMessage() + refused.offenders())
                    .as("and never the value sent").doesNotContain(MARKED, MARKED_NUMBER);
            });
    }

    /** A version whose start contract names the optional ref {@code source} alone. */
    private static DefinitionRepository.Declared withRef() {
        return new DefinitionRepository.Declared(Mockito.mock(DefinitionVersion.class),
            List.of(), List.of(), List.of(), List.of(), List.of(field(7, SOURCE, "ref", null)),
            List.of(start(7, false)));
    }

    /** The planted version, with what its return requires. */
    private static DefinitionRepository.Declared version(boolean verdictRequired,
                                                         boolean outcomeRequired) {
        DefinitionVersion version = Mockito.mock(DefinitionVersion.class);
        when(version.verdictRequired()).thenReturn(verdictRequired);
        when(version.outcomeRequired()).thenReturn(outcomeRequired);

        Enumeration levels = Mockito.mock(Enumeration.class);
        when(levels.id()).thenReturn(30L);
        List<ControlField> fields = List.of(
            field(1, AMOUNT, "number", null), field(2, PRIORITY, "choice", 30L),
            field(3, URGENT, "boolean", null), field(4, "due", "date", null),
            field(5, SUMMARY, "text", null), field(6, "internal", "text", null));
        List<ContractField> contract = List.of(start(1, true), start(2, false), start(3, false),
            start(4, false), start(5, false), result(9L, 1, true), result(9L, 2, false),
            result(10L, 6, true));
        List<OutcomeLabel> labels = List.of(label(41L, null, APPROVED),
            label(42L, 9L, REVIEWED), label(43L, 10L, "foreign"));
        return new DefinitionRepository.Declared(version, List.of(), labels, List.of(levels),
            List.of(value(31L, "low"), value(32L, "high")), fields, contract);
    }

    private static ControlField field(long id, String name, String type,
                                      @Nullable Long enumeration) {
        ControlField field = Mockito.mock(ControlField.class);
        when(field.id()).thenReturn(id);
        when(field.name()).thenReturn(name);
        when(field.type()).thenReturn(type);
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

    /** A row of the result contract of the activity named. */
    private static ContractField result(long activity, long field, boolean required) {
        ContractField row = Mockito.mock(ContractField.class);
        when(row.activityId()).thenReturn(Optional.of(activity));
        when(row.controlFieldId()).thenReturn(field);
        when(row.required()).thenReturn(required);
        return row;
    }

    /** The activity 9 of the version, with what a delivery of its tasks requires. */
    private static Activity activity(boolean verdictRequired, boolean outcomeRequired) {
        Activity activity = Mockito.mock(Activity.class);
        when(activity.id()).thenReturn(9L);
        when(activity.verdictRequired()).thenReturn(verdictRequired);
        when(activity.outcomeRequired()).thenReturn(outcomeRequired);
        return activity;
    }

    private static EnumerationValue value(long id, String text) {
        EnumerationValue value = Mockito.mock(EnumerationValue.class);
        when(value.id()).thenReturn(id);
        when(value.enumerationId()).thenReturn(30L);
        when(value.value()).thenReturn(text);
        return value;
    }

    private static OutcomeLabel label(long id, @Nullable Long activity, String text) {
        OutcomeLabel label = Mockito.mock(OutcomeLabel.class);
        when(label.id()).thenReturn(id);
        when(label.activityId()).thenReturn(Optional.ofNullable(activity));
        when(label.label()).thenReturn(text);
        return label;
    }

    /** The check of the values of an act, as a test writes it; the one a type check answers. */
    private interface ValuesCheck {
        List<FieldRefusal> refusals(DefinitionRepository.Declared version,
                                    List<ContractField> contract, Map<String, Object> values);
    }

    /**
     * A type check whose check of the values of an act is the one given; the
     * tree of an admitted value is the community check's, and the check of a
     * definition is not asked here and admits every version.
     */
    private static ControlFieldTypeCheck ofValues(ValuesCheck check) {
        return new ControlFieldTypeCheck() {
            @Override
            public List<FieldRefusal> refusals(DefinitionRepository.Declared version,
                                               List<ContractField> contract,
                                               Map<String, Object> values) {
                return check.refusals(version, contract, values);
            }

            @Override
            public CheckedNode checked(DefinitionRepository.Declared version, ControlField field,
                                       Object value) {
                return new CommunityControlFieldTypeCheck().checked(version, field, value);
            }

            @Override
            public List<DefinitionRefusal> definitionRefusals(DefinitionService.Define version) {
                return List.of();
            }
        };
    }
}
