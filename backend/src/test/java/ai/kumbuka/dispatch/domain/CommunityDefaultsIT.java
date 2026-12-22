/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.surface.CommunityDefinitionMembers;
import ai.kumbuka.dispatch.surface.DefinitionMembers;
import ai.kumbuka.dispatch.platform.PlatformFixture;
import ai.kumbuka.dispatch.surface.InstanceWire;
import ai.kumbuka.dispatch.surface.ReadWire;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.arc.ClientProxy;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static ai.kumbuka.dispatch.domain.DeliveryFixture.values;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The community build answers with its defaults (DEC-0060/C11; REA-0026 D26):
 * where no profile enables an alternative, the type check, the read filter
 * and the additional store the service is handed are the three community
 * defaults, and no double of the test tree.
 *
 * <p>The same check under the profile that enables the doubles finds the
 * doubles; that is its red state, observed on every build by {@code
 * ReplaceablePartsIT}.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class CommunityDefaultsIT {

    @Inject ControlFieldTypeCheck typeCheck;
    @Inject ControlFieldReadFilter readFilter;
    @Inject CallerFactsSource factsSource;
    @Inject io.quarkus.test.security.TestIdentityAssociation identity;
    @Inject ControlFieldAdditionalStorage storage;
    @Inject DefinitionMembers added;

    @Inject InstanceService instances;
    @Inject TaskService tasks;
    @Inject HoldingService holdings;
    @Inject DeliveryService deliveries;

    @Test
    void the_parts_injected_are_the_three_community_defaults() {
        assertThat(List.of(ClientProxy.unwrap(typeCheck).getClass(),
                ClientProxy.unwrap(readFilter).getClass(),
                ClientProxy.unwrap(storage).getClass()))
            .as("the ordinary build carries the community defaults, and no double")
            .containsExactly(CommunityControlFieldTypeCheck.class,
                CommunityControlFieldReadFilter.class,
                CommunityControlFieldAdditionalStorage.class);
    }

    /**
     * The source of the facts of a call is the community default too, and the
     * read filter of the community build lets every field be listed by
     * (REA-0027 D26): a listing by a field, a sort by it and both answer on
     * the wire as before, and the refusals of a listing keep their codes and
     * their order. {@code ReadFilterSeamIT} finds the doubles under its
     * profile; that is the red state of the first check.
     */
    @Test
    void the_facts_source_is_the_community_default_and_every_listing_by_a_field_goes_ahead() {
        assertThat(ClientProxy.unwrap(factsSource).getClass())
            .as("the ordinary build carries the community source, and no double")
            .isEqualTo(CommunityCallerFactsSource.class);

        PlatformFixture.grantDirectoryAccess();
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        String selector = ReadWire.plant("community-listing");
        for (int amount = 1; amount <= 3; amount++) {
            ReadWire.started(selector, Map.of("title", "instance " + amount, "values",
                Map.of(DeliveryFixture.AMOUNT, amount)));
        }
        String byAmount = "fields." + DeliveryFixture.AMOUNT;
        Map<String, Object> listing = new java.util.LinkedHashMap<>(Map.of("scope",
            InstanceWire.SLUG, "selector", selector, "object", "instance"));
        listing.put("fields", Map.of(DeliveryFixture.AMOUNT, 2));
        assertThat(objects(InstanceWire.answer(InstanceWire.mcp("dispatch_query", listing))))
            .as("a filter by the field").hasSize(1);
        listing.put("sort", byAmount);
        assertThat(objects(InstanceWire.answer(InstanceWire.mcp("dispatch_query", listing))))
            .as("a filter and a sort by it").hasSize(1);
        listing.remove("fields");
        assertThat(objects(InstanceWire.answer(InstanceWire.mcp("dispatch_query", listing))))
            .as("a sort by it").hasSize(3);
        assertThat(io.restassured.RestAssured.given().queryParam("object", "instance")
                .queryParam(byAmount, 2).queryParam("sort", byAmount)
                .get("/api/" + InstanceWire.SLUG + "/" + selector).statusCode())
            .as("and on REST").isEqualTo(200);

        Map<String, Object> faults = new java.util.LinkedHashMap<>(Map.of("scope",
            InstanceWire.SLUG, "selector", selector, "object", "instance"));
        Map<String, Object> fields = new java.util.LinkedHashMap<>();
        fields.put(DeliveryFixture.AMOUNT, "zz-not-a-number");
        fields.put("owner", "x");
        faults.put("fields", fields);
        assertThat(InstanceWire.refusal(InstanceWire.mcp("dispatch_query", faults))
                .get(InstanceWire.REASON))
            .as("of a malformed value and an undeclared name, the value is refused first, as "
                + "before")
            .isEqualTo("ARGUMENT_INVALID");
        faults.put("fields", Map.of("owner", "x"));
        faults.put("sort", "fields.priority");
        assertThat(InstanceWire.refusal(InstanceWire.mcp("dispatch_query", faults))
                .get(InstanceWire.REASON))
            .as("of an undeclared name and a sort by a choice, the name is refused first")
            .isEqualTo("ARGUMENT_UNKNOWN");
    }

    @SuppressWarnings("unchecked")
    private static List<Object> objects(Map<String, Object> page) {
        return (List<Object>) page.get("objects");
    }

    /**
     * The members the community build adds to the declaration of {@code
     * define}: none, by the community bean (REA-0027 D22). The profile of
     * {@code DefinitionSeamIT} finds its own bean, which adds two.
     */
    @Test
    void the_declaration_of_define_is_the_community_one() {
        assertThat(ClientProxy.unwrap(added).getClass())
            .isEqualTo(CommunityDefinitionMembers.class);
        assertThat(List.of(added.field(), added.activity())).as("no member is added")
            .containsExactly(List.of(), List.of());
    }

    /**
     * A value of a field of the type record or versioned_ref, written by a
     * start and by a delivery, is refused by the community type check as one
     * not of its field's type, at {@code fields.values.<field>}, and nothing is
     * written (REA-0027 D7; S2 acceptance "at every write"). The version is
     * planted in the store, which admits both types since V11.
     */
    @Test
    void a_value_of_a_record_or_a_versioned_ref_is_refused_at_every_act_writing_values() {
        DefinitionFixture plant = new DefinitionFixture(InstanceWire.TENANT, InstanceWire.SCOPE);
        String name = "enterprise-values-" + InstanceWire.suffix();
        long version = plant.version(plant.selector(name), 1, "active", true, false, false);
        long nested = plant.field(version, NESTED, "record", null);
        long pinned = plant.field(version, PINNED, "versioned_ref", null);
        long amount = plant.field(version, DeliveryFixture.AMOUNT, "number", null);
        plant.startField(version, nested, false);
        plant.startField(version, pinned, false);
        plant.startField(version, amount, false);
        long review = plant.activity(version, DeliveryFixture.REVIEW, false, false, false, "text",
            false);
        plant.resultField(version, review, nested, false);
        plant.resultField(version, review, pinned, false);
        plant.resultField(version, review, amount, false);
        DeliveryFixture.Planted planted = new DeliveryFixture.Planted(name, version, review);

        InstanceAddress instance = DeliveryFixture.started(instances, planted, Map.of());
        DeliveryFixture.Held held = DeliveryFixture.held(holdings, tasks, planted, instance,
            List.of(), null);
        Map<String, Long> before = DefinitionFixture.rowCounts();

        for (Map<String, Object> given : List.of(
                values(NESTED, Map.of("street", MARKED)),
                values(PINNED, MARKED),
                values(PINNED, Map.of("address", MARKED, "version", 1)))) {
            String field = given.keySet().iterator().next();
            assertMistyped(field, () -> DeliveryFixture.started(instances, planted, given));
            assertMistyped(field, () -> DeliveryFixture.deliver(deliveries, held, held.token(),
                returned(given)));
        }
        assertThat(DefinitionFixture.rowCounts()).as("no refused start or delivery wrote "
            + "anything").isEqualTo(before);

        DeliveryFixture.started(instances, planted, values(DeliveryFixture.AMOUNT, 3));
        assertThat(DefinitionFixture.rowCounts())
            .as("RED STATE, observed: the same start with a value of a number is taken")
            .isNotEqualTo(before);
    }

    private static final String NESTED = "nested";
    private static final String PINNED = "pinned";
    private static final String MARKED = "zz-marked-value-3307";

    private static DeliveryCall.Returned returned(Map<String, Object> values) {
        return new DeliveryCall.Returned("zz-the-return", null, null, null,
            DeliveryFixture.none(), values, null);
    }

    private static void assertMistyped(String field, Runnable call) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(DispatchException.class,
            refused -> {
                assertThat(refused.reason())
                    .isEqualTo(DispatchException.Reason.CONTRACT_FIELD_MISTYPED);
                assertThat(refused.offenders()).as("the path of the field, no value")
                    .containsExactly("fields.values." + field);
                assertThat(refused.getMessage()).doesNotContain(MARKED);
            });
    }
}
