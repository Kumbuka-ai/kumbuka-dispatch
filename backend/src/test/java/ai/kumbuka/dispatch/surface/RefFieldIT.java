/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import ai.kumbuka.dispatch.domain.DefinitionFixture;
import ai.kumbuka.dispatch.platform.PlatformFixture;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestIdentityAssociation;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The field type {@code ref} on the wire (REQ-0222, REA-0010 D47 N1): a field
 * of a start contract and of a result contract declared of the type takes the
 * complete address of a delivery, of an item and of a document, and the read
 * of the instance answers it as it was delivered; a value that is no such
 * address is refused naming the field and never the value, and nothing is
 * written; a listing of instances narrows by it for equality alone and sorts
 * nothing by it.
 *
 * <p>Every expectation is written here from the order: the form is the scheme
 * {@code dispatch}, {@code worklist} or {@code document}, then {@code ://} and
 * a rest of at least one character without a space, and the service resolves
 * none of them, so every address here is invented and names nothing the
 * store holds. Every value the calls send carries the marker {@code zz}.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class RefFieldIT {

    private static final String DELIVER = "dispatch_deliver";
    private static final String RECEIPT = "receipt";
    private static final String VALUES = "values";
    private static final String SOURCE = "source";
    private static final String RELEASED = "released";
    private static final String RELEASE = "release";
    private static final String REF = "ref";
    private static final String REASON = "reason";
    private static final String OFFENDERS = "offenders";
    private static final String RELEASED_PATH = "fields.values.released";
    private static final String MARK = "zz";

    /** A delivery, an item and a document, each by an invented address. */
    private static final String A_DELIVERY = "dispatch://probe-zz/review/7.2";
    private static final String AN_ITEM = "worklist://probe-zz/item/12";
    private static final String A_DOCUMENT = "document://probe-zz/contracts/frame-2026";

    @Inject TestIdentityAssociation identity;

    private String selector;

    @BeforeEach
    void stage() {
        ReadWire.stage();
        PlatformFixture.grantDirectoryAccess();
        selector = plant();
    }

    @Test
    void a_ref_to_a_delivery_an_item_and_a_document_is_taken_and_read_as_delivered() {
        String instance = started(Map.of(SOURCE, AN_ITEM));
        assertThat(inForce(instance, SOURCE)).as("the start contract takes a ref to an item")
            .isEqualTo(AN_ITEM);

        for (String address : List.of(A_DELIVERY, AN_ITEM, A_DOCUMENT)) {
            Map<String, Object> delivered = deliver(instance, address);
            assertThat(deliveredValues(delivered)).as("the delivery carries %s", address)
                .containsEntry(RELEASED, address);
            InstanceWire.as(identity, InstanceWire.CONSOLE);
            ReadWire.on("dispatch_accept", delivered, Map.of());
            assertThat(inForce(instance, RELEASED))
                .as("the read of the instance answers the ref as it was delivered")
                .isEqualTo(address);
        }
        assertThat(InstanceWire.rows("SELECT text_value, value_type FROM dispatch.field_value v "
                + "JOIN dispatch.control_field f ON f.id = v.control_field_id "
                + "WHERE f.name = ? AND f.definition_version_id = ("
                + "SELECT definition_version_id FROM dispatch.instance WHERE id = ?) "
                + "ORDER BY v.id", RELEASED, InstanceWire.instanceId(instance)))
            .as("each ref stands in text_value, typed ref, as the store holds it")
            .extracting(row -> row.get("text_value") + " " + row.get("value_type"))
            .containsExactly(A_DELIVERY + " ref", AN_ITEM + " ref", A_DOCUMENT + " ref");
    }

    @Test
    void a_value_that_is_no_address_is_refused_naming_the_field_and_nothing_is_written() {
        String instance = started(Map.of());
        Map<String, Object> claimed = claimed(instance);
        long deliveries = deliveries(instance);
        for (String value : List.of("", "zz-item-12", "https://zz.example.org/item/12",
                "worklist://zz item 12", "dispatch://", "mailto://zz", "WORKLIST://zz/item/1",
                " worklist://zz/item/1")) {
            Response refused = InstanceWire.mcp(DELIVER, TaskWire.on(claimed, Map.of(
                RECEIPT, claimed.get(RECEIPT), InstanceWire.FIELDS,
                Map.of("text", "a return", VALUES, Map.of(RELEASED, value)))));
            Map<String, Object> refusal = InstanceWire.refusal(refused);
            assertThat(refusal.get(REASON)).as("[%s]: %s", value, refused.asString())
                .isEqualTo("ARGUMENT_INVALID");
            assertThat(InstanceWire.data(refusal).get(OFFENDERS)).as("it names the field")
                .isEqualTo(List.of(RELEASED_PATH));
            if (value.contains(MARK)) {
                assertThat(refused.asString()).as("and never the value").doesNotContain(value);
            }
            assertThat(deliveries(instance)).as("[%s]: nothing is written", value)
                .isEqualTo(deliveries);
        }
        Map<String, Object> taken = InstanceWire.answer(InstanceWire.mcp(DELIVER,
            TaskWire.on(claimed, Map.of(RECEIPT, claimed.get(RECEIPT), InstanceWire.FIELDS,
                Map.of("text", "a return", VALUES, Map.of(RELEASED, AN_ITEM))))));
        assertThat(deliveries(instance))
            .as("RED STATE, observed: the same call with an address is taken by the same task")
            .isEqualTo(deliveries + 1);
        assertThat(deliveredValues(taken)).containsEntry(RELEASED, AN_ITEM);
    }

    @Test
    void a_listing_of_instances_narrows_by_a_ref_for_equality_and_sorts_nothing_by_it() {
        String withItem = started(Map.of(SOURCE, AN_ITEM));
        String withDocument = started(Map.of(SOURCE, A_DOCUMENT));
        started(Map.of());

        Map<String, Object> arguments = new LinkedHashMap<>();
        arguments.put("scope", InstanceWire.SLUG);
        arguments.put("selector", selector);
        arguments.put("object", "instance");
        arguments.put(InstanceWire.FIELDS, Map.of(SOURCE, AN_ITEM));
        assertThat(addresses(InstanceWire.answer(InstanceWire.mcp("dispatch_query",
                arguments))))
            .as("the instance whose ref equals the value").containsExactly(withItem);

        Response overRest = given().queryParam("object", "instance")
            .queryParam("fields." + SOURCE, A_DOCUMENT)
            .get("/api/" + InstanceWire.SLUG + "/" + selector);
        assertThat(overRest.statusCode()).as(overRest.asString()).isEqualTo(200);
        assertThat(overRest.jsonPath().getList("objects.address", String.class))
            .containsExactly(withDocument);

        Response sorted = given().queryParam("object", "instance")
            .queryParam("sort", "fields." + SOURCE)
            .get("/api/" + InstanceWire.SLUG + "/" + selector);
        assertThat(sorted.statusCode()).as("a ref sorts nothing").isEqualTo(400);
        assertThat(sorted.jsonPath().getString(REASON)).isEqualTo("SORT_UNDECLARED");
    }

    // -----------------------------------------------------------------------

    /**
     * A selector with an active seeded version: a start contract of the
     * optional ref {@code source}, and the activity {@code release} with a
     * result contract of the optional ref {@code released}.
     */
    private static String plant() {
        DefinitionFixture plant = new DefinitionFixture(InstanceWire.TENANT, InstanceWire.SCOPE);
        String name = "ref-field-" + InstanceWire.suffix();
        long version = plant.version(plant.selector(name), 1, "active", true, false, false);
        long source = plant.field(version, SOURCE, REF, null);
        long released = plant.field(version, RELEASED, REF, null);
        plant.startField(version, source, false);
        long release = plant.activity(version, RELEASE, false, false, false, "text", false);
        plant.resultField(version, release, released, false);
        return name;
    }

    /** An instance started by the console with the values given; its address. */
    private String started(Map<String, Object> values) {
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        return String.valueOf(ReadWire.started(selector, Map.of("title", "an instance", VALUES,
            values)).get(InstanceWire.ADDRESS));
    }

    /** A task of release in the instance, sent by the console and claimed by the executor. */
    private Map<String, Object> claimed(String instance) {
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        String task = String.valueOf(ReadWire.sent(selector, instance,
            Map.of("title", "a release", "activity", RELEASE)).get(InstanceWire.ADDRESS));
        InstanceWire.as(identity, InstanceWire.EXECUTOR);
        return InstanceWire.answer(InstanceWire.mcp("dispatch_claim",
            Map.of(InstanceWire.ADDRESS, task)));
    }

    /** A task claimed and delivered with the ref given; answers the delivery. */
    private Map<String, Object> deliver(String instance, String ref) {
        Map<String, Object> claimed = claimed(instance);
        return InstanceWire.answer(InstanceWire.mcp(DELIVER, TaskWire.on(claimed, Map.of(
            RECEIPT, claimed.get(RECEIPT), InstanceWire.FIELDS,
            Map.of("text", "a return", VALUES, Map.of(RELEASED, ref))))));
    }

    /** The values of the delivery the read of the delivered task answers. */
    @SuppressWarnings("unchecked")
    private Map<String, Object> deliveredValues(Map<String, Object> delivered) {
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        Map<String, Object> delivery = (Map<String, Object>) ReadWire.fields(ReadWire.head(
            String.valueOf(delivered.get(InstanceWire.ADDRESS)))).get("delivery");
        return (Map<String, Object>) delivery.get(VALUES);
    }

    /** The value in force of a field, as {@code dispatch_read} of the instance answers it. */
    @SuppressWarnings("unchecked")
    private Object inForce(String instance, String field) {
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        List<Map<String, Object>> values = (List<Map<String, Object>>) ReadWire.fields(
            ReadWire.head(instance)).get(VALUES);
        return values.stream().filter(value -> field.equals(value.get("field"))).findFirst()
            .map(value -> value.get("value"))
            .orElseThrow(() -> new AssertionError("no value in force of " + field));
    }

    private static long deliveries(String instance) {
        return InstanceWire.single("SELECT count(*) FROM dispatch.act "
            + "WHERE instance_id = ? AND kind = 'deliver'", InstanceWire.instanceId(instance));
    }

    @SuppressWarnings("unchecked")
    private static List<String> addresses(Map<String, Object> page) {
        return ((List<Map<String, Object>>) page.get("objects")).stream()
            .map(entry -> String.valueOf(entry.get(InstanceWire.ADDRESS))).toList();
    }
}
