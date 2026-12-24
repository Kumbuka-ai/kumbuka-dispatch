/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.repository.InstanceRepository;
import ai.kumbuka.dispatch.surface.RefusalCode;
import org.assertj.core.api.ThrowableAssert;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

/**
 * The kernel's refusals of a listing carry no value the caller sent, neither
 * in the message nor in what they name; they name the declared argument
 * (DEC-0042, DEC-0043 R18).
 *
 * <p>The surface used to rebuild these refusals from its own texts, so a value
 * the kernel named never reached a caller. The surface now maps the kernel's
 * refusal as the kernel gives it, so the kernel names what a caller may read:
 * {@code page_size}, {@code after}, {@code sort}, {@code direction}, a filter
 * by its name, and a value's position where it is one of several. A control
 * field a listing of instances narrows by is named by its path {@code
 * fields.<name>}, and a name no version declares by the declared paths alone
 * (C7.8, D42).
 *
 * <p>RED STATE, observed 2026-10-16 against the kernel that named the values:
 * every case here was red, each refusal carrying the value it was sent.
 */
class ListingRefusalsTest {

    private static final String VALUE = "zzvalue7319";
    private static final String ESTIMATE = "estimate";
    private static final String LABEL = "label";
    private static final String TAGS = "tags";
    private static final String COUNTS = "counts";
    private static final String PLACE = "place";
    private static final String STREET = "street";
    private static final long PLACE_ID = 31L;
    private static final UUID SCOPE = UUID.fromString("00000000-0000-0000-0000-00000000a11c");
    private static final long SELECTOR_ID = 7L;
    private static final long ENUMERATION_ID = 11L;

    @Test
    void a_page_size_outside_the_page_names_page_size() {
        refusal(() -> PageRequest.of(73190731L, null, SortKey.Direction.ASC, null))
            .names(DispatchException.Reason.PAGE_SIZE_REJECTED, "page_size", "73190731");
        refusal(() -> PageRequest.of(0L, null, SortKey.Direction.ASC, null))
            .names(DispatchException.Reason.PAGE_SIZE_REJECTED, "page_size", null);
    }

    @Test
    void a_cursor_this_service_did_not_hand_out_names_after() {
        refusal(() -> PageCursor.decode(VALUE))
            .names(DispatchException.Reason.CURSOR_MALFORMED, "after", VALUE);
    }

    @Test
    void an_undeclared_sort_or_direction_names_the_argument() {
        refusal(() -> SortKey.of(VALUE))
            .names(DispatchException.Reason.SORT_UNDECLARED, "sort", VALUE);
        refusal(() -> SortKey.Direction.of(VALUE))
            .names(DispatchException.Reason.SORT_UNDECLARED, "direction", VALUE);
    }

    /**
     * A value under {@code fields} that fits none of the types the versions
     * declare its field with, and a choice outside the field's enumeration,
     * are named by the filter's path {@code fields.<name>}: a field filter
     * carries one value per name, so its path is its position. The position of
     * one of several comma-separated values of a filter of tasks is the form's
     * to name ({@code state[1]}, {@code bracket[1]}), and is held on both
     * surfaces by {@code ListingRefusalsEchoNoValueIT}.
     */
    @Test
    void a_filter_value_the_field_cannot_take_names_the_filter_and_its_position() {
        refusal(() -> listed(Map.of(ESTIMATE, VALUE)))
            .names(DispatchException.Reason.FILTER_VALUE_REFUSED, "fields." + ESTIMATE, VALUE);
        refusal(() -> listed(Map.of(LABEL, VALUE)))
            .names(DispatchException.Reason.FILTER_VALUE_REFUSED, "fields." + LABEL, VALUE);
        refusal(() -> listed(Map.of(ESTIMATE, true)))
            .names(DispatchException.Reason.FILTER_VALUE_REFUSED, "fields." + ESTIMATE, null);

        assertThat(listed(Map.of(ESTIMATE, "2026-01-15")).objects())
            .as("a value that fits one of the two declarations of the field, a date, is taken")
            .isEmpty();
        assertThat(listed(Map.of(ESTIMATE, 3L, LABEL, "high")).objects())
            .as("a number, and a choice of the enumeration, are taken").isEmpty();
    }

    @Test
    void an_undeclared_filter_names_the_declared_ones_and_not_the_one_sent() {
        DispatchException e = catchThrowableOfType(DispatchException.class,
            () -> listed(Map.of(VALUE, "3")));
        assertThat(e).as("refused").isNotNull();
        assertThat(e.reason()).isEqualTo(DispatchException.Reason.FILTER_FIELD_UNKNOWN);
        assertThat(e.offenders()).as("the fields the versions declare, each once, by their paths")
            .containsExactly("fields." + ESTIMATE, "fields." + LABEL)
            .doesNotContain("fields." + VALUE);
        assertThat(e.getMessage()).as("the message carries no name sent").doesNotContain(VALUE);
    }

    /**
     * A list, an object and a null under the name of a field a version marks
     * many are refused naming the field by its path (REA-0026 D31); a list or
     * an object under any other name, declared or not, names {@code fields}
     * as the form always did, and never the name sent; a null there is a value
     * not sent (C7.4). A sort by a field a version marks many names {@code
     * sort} and the field (REA-0026 D32).
     *
     * <p>RED STATE, observed 2026-12-12 with the change taken out piece by
     * piece: without the check of a composite value the list under {@code
     * tags} was answered, without the check of a null the null under {@code
     * tags} was answered, and without the check of the mark the sort by
     * {@code counts} was answered.
     */
    @Test
    void a_composite_or_null_value_of_a_list_field_and_a_sort_by_it_name_the_field() {
        refusal(() -> listedLists(List.of(TAGS), List.of(), null))
            .names(DispatchException.Reason.FILTER_VALUE_REFUSED, "fields." + TAGS, null);
        refusal(() -> listedLists(List.of(), List.of(TAGS), null))
            .names(DispatchException.Reason.FILTER_VALUE_REFUSED, "fields." + TAGS, null);
        refusal(() -> listedLists(List.of(ESTIMATE), List.of(), null))
            .names(DispatchException.Reason.FILTER_VALUE_REFUSED, "fields", null);
        refusal(() -> listedLists(List.of(VALUE), List.of(), null))
            .names(DispatchException.Reason.FILTER_VALUE_REFUSED, "fields", VALUE);
        assertThat(listedLists(List.of(), List.of(ESTIMATE, VALUE), null).objects())
            .as("a null under a field of one value, or under no field, narrows nothing")
            .isEmpty();

        DispatchException sorted = catchThrowableOfType(DispatchException.class,
            () -> listedLists(List.of(), List.of(), COUNTS));
        assertThat(sorted).as("refused").isNotNull();
        assertThat(sorted.reason()).isEqualTo(DispatchException.Reason.SORT_UNDECLARED);
        assertThat(sorted.offenders()).as("the argument and the field, by their paths")
            .containsExactly("sort", "fields." + COUNTS);
    }

    /**
     * A filter under a field every version declares with a type outside the
     * projected set is refused naming the field before the form of its value
     * is read -- a value, a list or an object, and a null alike -- as the
     * refusal of an unprojected field; a name declared only as a member of a
     * record is no field a listing names, and the declared ones it is told
     * are the fields without a parent (REA-0027 D24). The message of the
     * refusal names every projected type and the word for no other; the time
     * types are projected since their listing (REA-0026 S9, D31).
     *
     * <p>RED STATE, observed 2026-12-14: with the check of an unprojected
     * field and the restriction to fields without a parent taken out of the
     * core, this test failed.
     */
    @Test
    void a_filter_under_an_unprojected_field_names_the_field_before_the_form_of_its_value() {
        for (DispatchException e : List.of(
                catchThrowableOfType(DispatchException.class,
                    () -> listedRecords(Map.of(PLACE, VALUE), List.of(), List.of())),
                catchThrowableOfType(DispatchException.class,
                    () -> listedRecords(Map.of(), List.of(PLACE), List.of())),
                catchThrowableOfType(DispatchException.class,
                    () -> listedRecords(Map.of(), List.of(), List.of(PLACE))))) {
            new Refused(e).names(DispatchException.Reason.FILTER_VALUE_REFUSED,
                "fields." + PLACE, VALUE);
            assertThat(e.unprojected()).as("refused as the filter of an unprojected field")
                .isTrue();
        }
        DispatchException member = catchThrowableOfType(DispatchException.class,
            () -> listedRecords(Map.of(STREET, VALUE), List.of(), List.of()));
        assertThat(member).as("refused").isNotNull();
        assertThat(member.reason()).isEqualTo(DispatchException.Reason.FILTER_FIELD_UNKNOWN);
        assertThat(member.offenders()).as("the fields without a parent, and no member")
            .containsExactly("fields." + ESTIMATE, "fields." + LABEL, "fields." + PLACE);

        DispatchException typed = catchThrowableOfType(DispatchException.class,
            () -> listed(Map.of(ESTIMATE, VALUE)));
        assertThat(typed.unprojected()).as("a value a projected field cannot take is no "
            + "refusal of an unprojected field").isFalse();

        List<String> projected = List.of("boolean", "number", "date", "text", "choice", "ref",
            "secret_ref", "datetime", "time", "duration");
        assertThat(ControlField.PROJECTED_TYPES).as("the projected types are those of D24")
            .containsExactlyInAnyOrderElementsOf(projected);
        String message = RefusalCode.Message.FILTER_FIELD_UNPROJECTED.template();
        assertThat(message).as("the message names every projected type")
            .contains(projected);
        assertThat(message).as("and no other").doesNotContainPattern("\\brecord\\b");
    }

    /**
     * A sort by a field every version declares with a type outside the
     * projected set stays SORT_UNDECLARED and names {@code sort} and the
     * field by its path, as a refusal of an unprojected field; a sort by a
     * name declared only as a member names {@code sort} alone (REA-0027 D24).
     *
     * <p>RED STATE, observed 2026-12-15 in the checks of the commit that added
     * this case ahead of the change: the sort by {@code place} named {@code
     * sort} alone.
     */
    @Test
    void a_sort_by_an_unprojected_field_names_sort_and_the_field() {
        DispatchException sorted = catchThrowableOfType(DispatchException.class,
            () -> sortedRecords(PLACE));
        assertThat(sorted).as("refused").isNotNull();
        assertThat(sorted.reason()).isEqualTo(DispatchException.Reason.SORT_UNDECLARED);
        assertThat(sorted.offenders()).as("the argument and the field, by their paths")
            .containsExactly("sort", "fields." + PLACE);
        assertThat(sorted.unprojected()).as("refused as the sort by an unprojected field")
            .isTrue();

        DispatchException member = catchThrowableOfType(DispatchException.class,
            () -> sortedRecords(STREET));
        assertThat(member).as("refused").isNotNull();
        assertThat(member.reason()).isEqualTo(DispatchException.Reason.SORT_UNDECLARED);
        assertThat(member.offenders()).as("a member is no field a listing names")
            .containsExactly("sort");
        assertThat(member.unprojected()).isFalse();
    }

    // -----------------------------------------------------------------------

    private record Refused(DispatchException e) {

        void names(DispatchException.Reason reason, String path, String sent) {
            assertThat(e).as("refused").isNotNull();
            assertThat(e.reason()).isEqualTo(reason);
            assertThat(e.offenders()).as("the declared argument, by its path")
                .isEqualTo(List.of(path));
            if (sent != null) {
                assertThat(e.getMessage()).as("the message carries no value sent")
                    .doesNotContain(sent);
            }
        }
    }

    private static Refused refusal(ThrowableAssert.ThrowingCallable call) {
        return new Refused(catchThrowableOfType(DispatchException.class, call));
    }

    /**
     * A listing of the instances of a selector whose two versions declare
     * {@code estimate} as a number and as a date, and {@code label} as a
     * choice of low and high, narrowed by the values given; the store is a
     * plain stand-in that answers the declarations written here and no
     * instance.
     */
    private static Page<Listing.Entry> listed(Map<String, Object> fields) {
        QueryService service = new QueryService(null, new Declared(), null, null, null,
            Clock.systemUTC());
        return service.query(new Actor("probe-console", DispatchPermission.INSTANCE_READ),
            "probe", SCOPE, "sprint", new Listing.Query(Listing.Listed.INSTANCE,
                Listing.TaskFilter.none(), new Listing.InstanceFilter(null, null, null, fields),
                new PageRequest(PageRequest.DEFAULT_PAGE_SIZE, SortKey.ID,
                    SortKey.Direction.ASC, Optional.empty()), null));
    }

    /**
     * A listing of the instances of the selector of {@link #listed} whose
     * versions mark {@code tags}, a text, and {@code counts}, a number, many
     * besides, with the names given sent with a list or an object and with a
     * null, sorted by the field given where one is.
     */
    private static Page<Listing.Entry> listedLists(List<String> composite, List<String> unset,
                                                   String sortField) {
        QueryService service = new QueryService(null, new Lists(), null, null, null,
            Clock.systemUTC());
        return service.query(new Actor("probe-console", DispatchPermission.INSTANCE_READ),
            "probe", SCOPE, "sprint", new Listing.Query(Listing.Listed.INSTANCE,
                Listing.TaskFilter.none(), new Listing.InstanceFilter(null, null, null, Map.of(),
                    composite, unset),
                new PageRequest(PageRequest.DEFAULT_PAGE_SIZE,
                    sortField == null ? SortKey.ID : SortKey.FIELD, SortKey.Direction.ASC,
                    Optional.empty()), sortField));
    }

    /**
     * A listing of the instances of the selector of {@link #listed} whose
     * versions declare besides {@code place}, a field of a type outside the
     * projected set with the member {@code street}, with the names given sent
     * with a value, with a list or an object, and with a null.
     */
    private static Page<Listing.Entry> listedRecords(Map<String, Object> fields,
                                                     List<String> composite,
                                                     List<String> unset) {
        QueryService service = new QueryService(null, new Records(), null, null, null,
            Clock.systemUTC());
        return service.query(new Actor("probe-console", DispatchPermission.INSTANCE_READ),
            "probe", SCOPE, "sprint", new Listing.Query(Listing.Listed.INSTANCE,
                Listing.TaskFilter.none(), new Listing.InstanceFilter(null, null, null, fields,
                    composite, unset),
                new PageRequest(PageRequest.DEFAULT_PAGE_SIZE, SortKey.ID,
                    SortKey.Direction.ASC, Optional.empty()), null));
    }

    /**
     * A listing of the instances of the selector of {@link #listedRecords},
     * sorted by the field given.
     */
    private static Page<Listing.Entry> sortedRecords(String sortField) {
        QueryService service = new QueryService(null, new Records(), null, null, null,
            Clock.systemUTC());
        return service.query(new Actor("probe-console", DispatchPermission.INSTANCE_READ),
            "probe", SCOPE, "sprint", new Listing.Query(Listing.Listed.INSTANCE,
                Listing.TaskFilter.none(), new Listing.InstanceFilter(null, null, null, Map.of()),
                new PageRequest(PageRequest.DEFAULT_PAGE_SIZE, SortKey.FIELD,
                    SortKey.Direction.ASC, Optional.empty()), sortField));
    }

    /** The store of {@link Declared}, whose versions declare a field with a member besides. */
    private static final class Records extends Declared {

        @Override
        public List<ControlField> declaredFields(UUID scopeId, long selectorId) {
            List<ControlField> fields = new java.util.ArrayList<>(super.declaredFields(scopeId,
                selectorId));
            fields.add(field(PLACE, "zz_unprojected", null, false));
            fields.add(new ControlField() {
                @Override
                public String name() {
                    return STREET;
                }

                @Override
                public String type() {
                    return "text";
                }

                @Override
                public Optional<Long> parentFieldId() {
                    return Optional.of(PLACE_ID);
                }
            });
            return fields;
        }
    }

    /** The store of {@link Declared}, whose versions mark two fields many besides. */
    private static final class Lists extends Declared {

        @Override
        public List<ControlField> declaredFields(UUID scopeId, long selectorId) {
            List<ControlField> fields = new java.util.ArrayList<>(super.declaredFields(scopeId,
                selectorId));
            fields.add(field(TAGS, "text", null, true));
            fields.add(field(COUNTS, "number", null, true));
            return fields;
        }
    }

    /** The store of a selector with the declarations of {@link #listed}, and no instance. */
    private static class Declared extends InstanceRepository {

        /** The surrogates of the declarations written here, each drawn once. */
        private static final AtomicLong SURROGATES = new AtomicLong(100);

        @Override
        public Optional<Selector> selector(UUID scopeId, String selector) {
            return Optional.of(new Selector() {
                @Override
                public Long id() {
                    return SELECTOR_ID;
                }
            });
        }

        @Override
        public List<ControlField> declaredFields(UUID scopeId, long selectorId) {
            return List.of(field(ESTIMATE, "number", null), field(ESTIMATE, "date", null),
                field(LABEL, "choice", ENUMERATION_ID));
        }

        @Override
        public List<EnumerationValue> enumerationValues(UUID scopeId,
                                                        Collection<Long> enumerations) {
            return List.of(value(21L, "low"), value(22L, "high"));
        }

        @Override
        public List<Instance> listed(UUID scopeId, InstanceRepository.Narrowing narrowing,
                                     PageRequest page, PageCursor.Position after) {
            return List.of();
        }

        private static ControlField field(String name, String type, Long enumeration) {
            return field(name, type, enumeration, false);
        }

        /**
         * A declaration without a parent, with a surrogate of its own, as the
         * listing binds its filter and its sort to the surrogates it read.
         */
        static ControlField field(String name, String type, Long enumeration, boolean many) {
            long id = SURROGATES.incrementAndGet();
            return new ControlField() {
                @Override
                public Long id() {
                    return id;
                }

                @Override
                public boolean many() {
                    return many;
                }

                @Override
                public String name() {
                    return name;
                }

                @Override
                public String type() {
                    return type;
                }

                @Override
                public Optional<Long> enumerationId() {
                    return Optional.ofNullable(enumeration);
                }
            };
        }

        private static EnumerationValue value(long id, String value) {
            return new EnumerationValue() {
                @Override
                public Long id() {
                    return id;
                }

                @Override
                public Long enumerationId() {
                    return ENUMERATION_ID;
                }

                @Override
                public String value() {
                    return value;
                }
            };
        }
    }
}
