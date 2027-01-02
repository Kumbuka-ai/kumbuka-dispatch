/*
 * Copyright (c) 2027 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.surface.InstanceWire;
import ai.kumbuka.dispatch.surface.ListWire;
import ai.kumbuka.dispatch.surface.ReadWire;
import ai.kumbuka.dispatch.surface.TaskWire;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.test.security.TestIdentityAssociation;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * An act writes the rows of a list without a flush per row: a start, and a
 * delivery with its acceptance, flush as often for a list of 1000 elements as
 * for one of 3, for the same projected field ({@code many_text} of a selector
 * of {@link ListWire}). A flush checks every row the transaction manages, so
 * a flush per row makes the act quadratic in the length of its list.
 *
 * <p>The flushes are counted by the statistics of the persistence provider,
 * which the profile of this class alone switches on. No duration is asserted.
 * Beside the count, every element of the list and every member of its
 * projection is read as the store holds it, in the order written. The profile
 * also enables the type check {@link RecordTypeCheck}, which admits every
 * value, so that a list the store refuses reaches the store.
 *
 * <ul>
 *   <li><b>F1</b> A start flushes as often for the long list as for the short
 *       one, and writes every element and every member in order.</li>
 *   <li><b>F2</b> A delivery with its acceptance flushes as often for the
 *       long list as for the short one, and writes every element and puts
 *       every member in force in order.</li>
 *   <li><b>F3</b> A list the store refuses -- a choice twice, a text longer
 *       than its check admits -- stops the start or the delivery with an
 *       internal error, and no row of the act stays.</li>
 * </ul>
 *
 * <p>Runs against a real PostgreSQL under the runtime role with its forced row
 * level security.
 */
@QuarkusTest
@TestProfile(ListRowsFlushIT.FlushesCounted.class)
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class ListRowsFlushIT {

    /**
     * The profile that switches on the statistics of the persistence provider
     * and enables the type check that admits every value.
     */
    public static class FlushesCounted implements QuarkusTestProfile {

        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("quarkus.hibernate-orm.statistics", "true");
        }

        @Override
        public Set<Class<?>> getEnabledAlternatives() {
            return Set.of(RecordTypeCheck.class);
        }
    }

    private static final String TEXTS = "many_text";
    private static final String CHOICES = "many_choice";
    private static final String UNEXPECTED = "UNEXPECTED_FAILURE";
    private static final int SHORT = 3;
    private static final int LONG = 1000;

    @Inject TestIdentityAssociation identity;
    @Inject SessionFactory sessionFactory;
    @Inject RecordTypeCheck typeCheck;

    @BeforeEach
    void stage() {
        ReadWire.stage();
        typeCheck.reset();
        InstanceWire.as(identity, InstanceWire.CONSOLE);
    }

    /** F1: the flushes of a start do not grow with its list. */
    @Test
    void a_start_flushes_as_often_for_a_long_list_as_for_a_short_one() {
        String selector = ListWire.plant("flush-start").selector();

        Statistics statistics = statistics();
        String shortInstance = ListWire.started(selector, Map.of(TEXTS, texts(SHORT)));
        long shortFlushes = statistics.getFlushCount();
        statistics.clear();
        String longInstance = ListWire.started(selector, Map.of(TEXTS, texts(LONG)));
        long longFlushes = statistics.getFlushCount();

        assertThat(shortFlushes).as("a start flushes at all").isPositive();
        assertThat(longFlushes)
            .as("a start with 1000 elements flushes as often as one with 3")
            .isEqualTo(shortFlushes);
        assertWritten(shortInstance, "start", SHORT);
        assertWritten(longInstance, "start", LONG);
    }

    /** F2: the flushes of a delivery with its acceptance do not grow with its list. */
    @Test
    void a_delivery_with_its_acceptance_flushes_as_often_for_a_long_list_as_for_a_short_one() {
        String selector = ListWire.plant("flush-accept").selector();
        String shortInstance = ListWire.started(selector, Map.of(TEXTS, List.of("s")));
        String longInstance = ListWire.started(selector, Map.of(TEXTS, List.of("s")));

        long shortFlushes = deliveredAndAccepted(selector, shortInstance, SHORT);
        long longFlushes = deliveredAndAccepted(selector, longInstance, LONG);

        assertThat(shortFlushes).as("a delivery with its acceptance flushes at all")
            .isPositive();
        assertThat(longFlushes)
            .as("a delivery with its acceptance of 1000 elements flushes as often as one of 3")
            .isEqualTo(shortFlushes);
        assertWritten(shortInstance, "deliver", SHORT);
        assertWritten(longInstance, "deliver", LONG);
    }

    /**
     * F3: a choice twice in a list (the unique index of the elements of a
     * list) and a text of 4097 characters (the check of the text of an
     * element) stop a start with an internal error and leave no row; a choice
     * twice stops a delivery in the same way. The same start with a fitting
     * list is written.
     */
    @Test
    void a_list_the_store_refuses_stops_the_act_and_leaves_no_row() {
        String selector = ListWire.plant("flush-refused").selector();
        String instance = ListWire.started(selector, Map.of(TEXTS, List.of("s")));
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        String task = String.valueOf(ReadWire.sent(selector, instance,
            Map.of("title", "a review", "activity", "review")).get(InstanceWire.ADDRESS));
        InstanceWire.as(identity, InstanceWire.EXECUTOR);
        Map<String, Object> claimed = InstanceWire.answer(InstanceWire.mcp("dispatch_claim",
            Map.of(InstanceWire.ADDRESS, task)));
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        Map<String, Long> before = DefinitionFixture.rowCounts();

        Response twice = InstanceWire.mcp("dispatch_start", InstanceWire.startArguments(selector,
            Map.of("title", "a list probe", "values", Map.of(CHOICES, List.of("mid", "mid")))));
        assertThat(InstanceWire.refusal(twice).get(InstanceWire.REASON))
            .as("a choice twice in the list of a start").isEqualTo(UNEXPECTED);
        assertThat(DefinitionFixture.rowCounts()).as("no row of the start stays")
            .isEqualTo(before);

        typeCheck.arm(TEXTS, new CheckedNode.Items(List.of(
            new CheckedNode.Value(TypedValue.ofText("e")),
            new CheckedNode.Value(TypedValue.ofText("x".repeat(4097))))));
        Response tooLong = InstanceWire.mcp("dispatch_start", InstanceWire.startArguments(
            selector, Map.of("title", "a list probe", "values", Map.of(TEXTS, List.of("e")))));
        assertThat(InstanceWire.refusal(tooLong).get(InstanceWire.REASON))
            .as("a text longer than its check admits in the list of a start")
            .isEqualTo(UNEXPECTED);
        assertThat(DefinitionFixture.rowCounts()).as("no row of the start stays")
            .isEqualTo(before);
        typeCheck.reset();

        InstanceWire.as(identity, InstanceWire.EXECUTOR);
        Response delivered = InstanceWire.mcp("dispatch_deliver", TaskWire.on(claimed,
            Map.of("receipt", claimed.get("receipt"), InstanceWire.FIELDS, Map.of("text",
                "a return", "values", Map.of(CHOICES, List.of("low", "low"))))));
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        assertThat(InstanceWire.refusal(delivered).get(InstanceWire.REASON))
            .as("a choice twice in the list of a delivery").isEqualTo(UNEXPECTED);
        assertThat(DefinitionFixture.rowCounts()).as("no row of the delivery stays")
            .isEqualTo(before);

        ListWire.started(selector, Map.of(CHOICES, List.of("low", "mid")));
        assertThat(DefinitionFixture.rowCounts())
            .as("the same start with a fitting list is written")
            .isNotEqualTo(before);
    }

    // -----------------------------------------------------------------------
    // The calls and the rows
    // -----------------------------------------------------------------------

    /**
     * A task of the activity review sent and claimed, then delivered with a
     * list of the length given and accepted; answers the flushes of the
     * delivery and the acceptance alone.
     */
    private long deliveredAndAccepted(String selector, String instance, int length) {
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        String task = String.valueOf(ReadWire.sent(selector, instance,
            Map.of("title", "a review", "activity", "review")).get(InstanceWire.ADDRESS));
        InstanceWire.as(identity, InstanceWire.EXECUTOR);
        Map<String, Object> claimed = InstanceWire.answer(InstanceWire.mcp("dispatch_claim",
            Map.of(InstanceWire.ADDRESS, task)));

        Statistics statistics = statistics();
        Map<String, Object> delivered = InstanceWire.answer(InstanceWire.mcp("dispatch_deliver",
            TaskWire.on(claimed, Map.of("receipt", claimed.get("receipt"), InstanceWire.FIELDS,
                Map.of("text", "a return", "values", Map.of(TEXTS, texts(length)))))));
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        ReadWire.on("dispatch_accept", delivered, Map.of());
        return statistics.getFlushCount();
    }

    /** The statistics of the persistence provider, counted from now on. */
    private Statistics statistics() {
        Statistics statistics = sessionFactory.getStatistics();
        assertThat(statistics.isStatisticsEnabled()).as("the profile switches the statistics on")
            .isTrue();
        statistics.clear();
        return statistics;
    }

    /**
     * Every element of the one list the act of the kind given wrote for the
     * field, in the order written, at the ordinals 0 to length - 1 with the
     * texts sent; and every member of the projection of the instance, of that
     * list, in the same order.
     */
    private static void assertWritten(String instance, String kind, int length) {
        long id = InstanceWire.instanceId(instance);
        long list = InstanceWire.single("SELECT l.id FROM dispatch.field_list l "
            + "JOIN dispatch.act a ON a.id = l.act_id "
            + "JOIN dispatch.control_field f ON f.id = l.control_field_id "
            + "WHERE a.instance_id = ? AND a.kind = ? AND f.name = ?", id, kind, TEXTS);

        List<String> elements = InstanceWire.rows("SELECT e.ordinal, e.text_value, "
                + "e.parent_element_id FROM dispatch.field_list_element e "
                + "WHERE e.field_list_id = ? ORDER BY e.id", list).stream()
            .map(row -> row.get("ordinal") + " " + row.get("text_value") + " "
                + row.get("parent_element_id"))
            .toList();
        assertThat(elements).as("every element of the %s, in the order written", kind)
            .hasSize(length)
            .startsWith("0 e0000 null")
            .endsWith((length - 1) + " " + text(length - 1) + " null")
            .containsExactlyElementsOf(lines(length, " null"));

        List<String> members = InstanceWire.rows("SELECT m.ordinal, m.text_value, "
                + "m.field_list_id FROM dispatch.instance_field_member m "
                + "WHERE m.instance_id = ? AND m.field_name = ? ORDER BY m.id", id, TEXTS)
            .stream()
            .map(row -> row.get("ordinal") + " " + row.get("text_value") + " "
                + (((Number) row.get("field_list_id")).longValue() == list ? "of-the-list"
                    : "of-another-list"))
            .toList();
        assertThat(members).as("every member of the projection after the %s, in order", kind)
            .hasSize(length)
            .startsWith("0 e0000 of-the-list")
            .containsExactlyElementsOf(lines(length, " of-the-list"));
    }

    /** The lines "ordinal text suffix" for the ordinals 0 to length - 1. */
    private static List<String> lines(int length, String suffix) {
        List<String> lines = new ArrayList<>();
        for (int ordinal = 0; ordinal < length; ordinal++) {
            lines.add(ordinal + " " + text(ordinal) + suffix);
        }
        return lines;
    }

    /** The texts e0000, e0001, ... of a list of the length given. */
    private static List<String> texts(int length) {
        List<String> texts = new ArrayList<>();
        for (int ordinal = 0; ordinal < length; ordinal++) {
            texts.add(text(ordinal));
        }
        return texts;
    }

    private static String text(int ordinal) {
        return String.format("e%04d", ordinal);
    }
}
