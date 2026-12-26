/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.surface.InstanceWire;
import ai.kumbuka.dispatch.surface.ReadWire;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.arc.ClientProxy;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.test.security.TestIdentityAssociation;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The build test of the read filter and the source of the facts of a call
 * over the deliveries the read of a task offers its reader of the added
 * members (REA-0029 D16 (5); REA-0027 D26; REA-0026 D26): the reader replaced
 * by {@link ReplacedDeliveriesReader}, the filter by {@link
 * ReplacedReadFilter}, which withholds {@code amount}, and the source by
 * {@link ReplacedCallerFactsSource}, which counts its calls; every read made
 * on the assistant surface and on REST.
 *
 * <ul>
 *   <li><b>R2</b> Of a task delivered twice, the reader is offered for both
 *       deliveries the answer of the filter in place of {@code amount}, the
 *       same the read answers under {@code delivery} for the delivery in
 *       force; the source of the facts is asked once by that read, for the
 *       offer and the delivery in force together.</li>
 *   <li><b>R3</b> Of a task sent back, which has no delivery in force, a
 *       reader that asks the offer nothing: the source of the facts is not
 *       asked by the read. Beside it, the same task read by a reader that asks
 *       the offer: the source is asked once.</li>
 * </ul>
 *
 * <p>The doubles are alternatives without a priority, which the profile of
 * this class enables together. Runs against a real PostgreSQL under the
 * runtime role; every expectation is written here as a literal.
 */
@QuarkusTest
@TestProfile(DeliveriesFilterSeamIT.ReplacedSeam.class)
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class DeliveriesFilterSeamIT {

    /** What the filter double answers in place of {@code amount}. */
    private static final Map<String, Object> WITHHELD = Map.of("amount",
        "zz-replaced-by-the-filter");

    /** The profile that enables the doubles of the reader, the filter and the source. */
    public static class ReplacedSeam implements QuarkusTestProfile {

        @Override
        public Set<Class<?>> getEnabledAlternatives() {
            return Set.of(ReplacedDeliveriesReader.class, ReplacedReadFilter.class,
                ReplacedCallerFactsSource.class);
        }
    }

    @Inject TestIdentityAssociation identity;
    @Inject ReplacedDeliveriesReader reader;
    @Inject ReplacedReadFilter filter;
    @Inject ReplacedCallerFactsSource source;
    @Inject AddedMembersReader injectedReader;
    @Inject ControlFieldReadFilter injectedFilter;
    @Inject CallerFactsSource injectedSource;

    @BeforeEach
    void stage() {
        ReadWire.stage();
        reader.reset();
        filter.reset();
        source.reset();
    }

    @Test
    void under_the_profile_the_parts_injected_are_the_doubles() {
        assertThat(List.of(ClientProxy.unwrap(injectedReader).getClass(),
                ClientProxy.unwrap(injectedFilter).getClass(),
                ClientProxy.unwrap(injectedSource).getClass()))
            .as("the profile enables the doubles, and not the community defaults")
            .containsExactly(ReplacedDeliveriesReader.class, ReplacedReadFilter.class,
                ReplacedCallerFactsSource.class);
    }

    // -----------------------------------------------------------------------
    // R2
    // -----------------------------------------------------------------------

    @Test
    void the_reader_is_offered_the_values_as_the_filter_answers_them_as_the_read_does() {
        String task = new DeliveriesCourse(identity, "offer-filtered").deliveredTwice();

        for (String surface : DeliveriesCourse.READS.keySet()) {
            InstanceWire.as(identity, InstanceWire.CONSOLE);
            reader.reset();
            source.reset();
            Map<String, Object> read = DeliveriesCourse.read(surface, task);
            assertThat(reader.calls()).as("the read asks the reader once (%s)", surface)
                .hasSize(1);
            ReplacedDeliveriesReader.Asked asked = reader.calls().get(0);
            assertThat(asked.offered())
                .as("RED STATE, expected before the seam: the read offers the reader the task "
                    + "alone (%s)", surface)
                .isTrue();
            assertThat(asked.deliveries().stream()
                    .map(ReplacedDeliveriesReader.Delivery::values).toList())
                .as("both deliveries with the answer of the filter in place of amount (%s)",
                    surface)
                .containsExactly(WITHHELD, WITHHELD);
            assertThat(read).as("the read answers the same under delivery (%s)", surface)
                .containsEntry("delivery", Map.of("verdict", "green", "outcome", "approved",
                    "criteria", List.of(), "values", WITHHELD));
            assertThat(source.calls())
                .as("the offer and the delivery in force share the facts of the call: the "
                    + "source asked once by the read (%s)", surface)
                .hasSize(1);
        }
    }

    // -----------------------------------------------------------------------
    // R3
    // -----------------------------------------------------------------------

    @Test
    void a_reader_that_asks_the_offer_nothing_leaves_the_source_of_the_facts_unasked() {
        String task = new DeliveriesCourse(identity, "offer-unasked").reworked()
            .get(InstanceWire.ADDRESS).toString();

        for (String surface : DeliveriesCourse.READS.keySet()) {
            InstanceWire.as(identity, InstanceWire.CONSOLE);
            reader.reset();
            reader.askNothing();
            filter.reset();
            source.reset();
            Map<String, Object> read = DeliveriesCourse.read(surface, task);
            assertThat(read).as("the task has no delivery in force (%s)", surface)
                .doesNotContainKey("delivery");
            assertThat(reader.calls()).as("the read asks the reader once (%s)", surface)
                .hasSize(1);
            assertThat(source.calls()).as("the source of the facts is not asked (%s)", surface)
                .isEmpty();
            assertThat(filter.calls()).as("nor the filter (%s)", surface).isEmpty();
        }
    }

    @Test
    void a_reader_that_asks_the_offer_has_the_source_of_the_facts_asked_once() {
        String task = new DeliveriesCourse(identity, "offer-asked").reworked()
            .get(InstanceWire.ADDRESS).toString();

        for (String surface : DeliveriesCourse.READS.keySet()) {
            InstanceWire.as(identity, InstanceWire.CONSOLE);
            reader.reset();
            filter.reset();
            source.reset();
            DeliveriesCourse.read(surface, task);
            assertThat(source.calls())
                .as("RED STATE, expected before the seam: nothing reads the delivery sent back, "
                    + "so nothing asks the source. Asked once (%s)", surface)
                .hasSize(1);
            assertThat(filter.calls().stream().map(ReplacedReadFilter.Call::field).toList())
                .as("the filter asked for the value of the delivery sent back (%s)", surface)
                .containsExactly("amount");
        }
    }
}
