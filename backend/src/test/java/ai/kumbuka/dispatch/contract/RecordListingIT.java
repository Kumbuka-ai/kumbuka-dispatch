/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.contract;

import ai.kumbuka.dispatch.domain.DefinitionFixture;
import ai.kumbuka.dispatch.platform.PlatformFixture;
import ai.kumbuka.dispatch.surface.InstanceWire;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestIdentityAssociation;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * A listing compares only the types the core projects, and narrows and sorts
 * by the fields of a selector alone, the entries without a parent (REA-0027
 * D5, D22, D24), on both surfaces.
 *
 * <p>The planted version declares a number {@code amount}, a field with
 * members not marked many {@code address} (members {@code street} and {@code
 * city}) and one marked many {@code stops} (member {@code place}), each of a
 * type outside the projected set. A filter under the name of either field
 * with members is refused as a value of a field, naming the field, with the
 * message of its own that names the compared types -- before the form of the
 * value is read, so a value, an object and a list are refused alike. A name
 * declared only as a member is a name no version declares, and the fields
 * the refusal accepts are the three without a parent. A sort by a field with
 * members stays SORT_UNDECLARED, naming the field.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class RecordListingIT {

    /** The type of a field with members, as the enterprise part names it; test code only. */
    private static final String RECORD = "record";
    private static final String TEXT = "text";
    private static final String FIELDS = "fields";
    private static final String OBJECT = "object";
    private static final String INSTANCE = "instance";
    private static final String SORT = "sort";
    private static final String QUERY = "dispatch_query";
    private static final String INVALID = "ARGUMENT_INVALID";
    private static final String UNKNOWN = "ARGUMENT_UNKNOWN";
    private static final String SORT_UNDECLARED = "SORT_UNDECLARED";
    private static final String VALUE = "zzvalue4417";

    /**
     * What the message of a filter under an unprojected field says, with the
     * compared types, the time types among them since their listing
     * (REA-0026 S9).
     */
    private static final String COMPARED = "a listing compares the values of control fields of "
        + "the types boolean, number, date, text, choice, ref, secret_ref, datetime, time and "
        + "duration";

    /**
     * What the message of a sort by no field of one sortable type says, the
     * time types among them since their listing (REA-0026 S9).
     */
    private static final String ONE_SORTABLE_TYPE = "of a control field the versions of the "
        + "selector declare with one type of number, date, choice, boolean, datetime, time or "
        + "duration";

    /** What the message of a sort by a field a version marks many says. */
    private static final String NO_VALUE_OF_A_LIST = "a list has no value to sort by";

    @Inject TestIdentityAssociation identity;

    private String selector;

    @BeforeEach
    void stage() {
        PlatformFixture.grantDirectoryAccess();
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        DefinitionFixture plant = new DefinitionFixture(InstanceWire.TENANT, InstanceWire.SCOPE);
        selector = "record-listing-" + InstanceWire.suffix();
        long version = plant.version(plant.selector(selector), 1, "active", true, false, false);
        plant.field(version, "amount", "number", null);
        long address = plant.field(version, "address", RECORD, null);
        plant.member(version, address, "street", TEXT, false);
        plant.member(version, address, "city", TEXT, false);
        long stops = plant.field(version, "stops", RECORD, null, true);
        plant.member(version, stops, "place", TEXT, false);
    }

    /**
     * A value, an object and a list under a field with members, marked many
     * or not, are refused naming the field, with the message that names the
     * compared types and no other; a value on both surfaces, the object and
     * the list on the assistant surface, which alone carries JSON.
     */
    @Test
    void a_filter_under_a_field_with_members_is_refused_naming_the_compared_types() {
        List<String> wrong = new ArrayList<>();
        for (String field : List.of("address", "stops")) {
            List<Refused> refused = new ArrayList<>(both(Map.of(OBJECT, INSTANCE, FIELDS,
                Map.of(field, VALUE))));
            refused.add(overMcp(Map.of(OBJECT, INSTANCE, FIELDS,
                Map.of(field, Map.of("street", VALUE)))));
            refused.add(overMcp(Map.of(OBJECT, INSTANCE, FIELDS,
                Map.of(field, List.of(VALUE)))));
            for (Refused one : refused) {
                one.check(wrong, field, INVALID, List.of(FIELDS + "." + field));
                String message = String.valueOf(one.envelope().get("message"));
                if (!message.contains(COMPARED) || message.contains(RECORD)) {
                    wrong.add(one.surface() + " " + field + ": " + message);
                }
            }
        }
        assertThat(wrong).as("each refused as the filter of an unprojected field").isEmpty();
        assertThat(rest(Map.of(OBJECT, INSTANCE, FIELDS, Map.of("amount", "3"))).statusCode())
            .as("RED STATE, observed: a filter under the number of the same version is taken")
            .isEqualTo(200);
    }

    /**
     * A name declared only as a member of a record is a name no version
     * declares: the refusal accepts the three fields without a parent and
     * names no member.
     */
    @Test
    @SuppressWarnings("unchecked")
    void a_member_name_is_no_field_a_listing_filters_by() {
        List<String> wrong = new ArrayList<>();
        for (String member : List.of("street", "place")) {
            for (Refused refused : both(Map.of(OBJECT, INSTANCE, FIELDS, Map.of(member, VALUE)))) {
                if (!refused.check(wrong, member, UNKNOWN, null)) {
                    continue;
                }
                List<String> accepts = (List<String>) InstanceWire.data(refused.envelope())
                    .get("accepts");
                if (!List.of("fields.amount", "fields.address", "fields.stops").equals(accepts)) {
                    wrong.add(refused.surface() + " " + member + " accepts " + accepts);
                }
            }
        }
        assertThat(wrong).as("a member is unknown, and accepts lists no member").isEmpty();
    }

    /**
     * A sort by a field with members, or by a member, stays SORT_UNDECLARED;
     * a sort by a field with members names the field beside {@code sort}
     * (REA-0026 D32, REA-0027 D24), the one not marked many under the message
     * of a sort by no field of one sortable type, and a member, which is no
     * field a listing names, names {@code sort} alone.
     *
     * <p>RED STATE, observed 2026-12-15 in the checks of a commit with this
     * expectation and without the change: the sort by {@code fields.address}
     * named {@code sort} alone, on both surfaces.
     */
    @Test
    void a_sort_by_a_field_with_members_or_by_a_member_is_undeclared() {
        List<String> wrong = new ArrayList<>();
        Map<String, List<String>> sorts = new LinkedHashMap<>();
        sorts.put("fields.address", List.of(SORT, "fields.address"));
        sorts.put("fields.stops", List.of(SORT, "fields.stops"));
        sorts.put("fields.street", List.of(SORT));
        sorts.forEach((sort, offenders) -> {
            for (Refused refused : both(Map.of(OBJECT, INSTANCE, SORT, sort))) {
                refused.check(wrong, sort, SORT_UNDECLARED, offenders);
            }
        });
        for (Refused refused : both(Map.of(OBJECT, INSTANCE, SORT, "fields.address"))) {
            String message = String.valueOf(refused.envelope().get("message"));
            if (!message.contains(ONE_SORTABLE_TYPE) || message.contains(NO_VALUE_OF_A_LIST)) {
                wrong.add(refused.surface() + " fields.address: " + message);
            }
        }
        assertThat(wrong).as("each sort refused as undeclared").isEmpty();
    }

    // -----------------------------------------------------------------------

    /** One refusal as a surface answered it: its status where it has one, and the envelope. */
    private record Refused(String surface, int status, String body,
                           Map<String, Object> envelope) {

        /**
         * Records what is wrong with the refusal, if anything, and never a
         * value sent in it; answers whether it was refused with the reason.
         */
        boolean check(List<String> wrong, String at, String reason, List<String> offenders) {
            String where = surface + " " + at + ": ";
            if (!reason.equals(envelope.get(InstanceWire.REASON))) {
                wrong.add(where + body);
                return false;
            }
            if (status > 0 && status != 400) {
                wrong.add(where + "status " + status);
            }
            if (offenders != null
                    && !offenders.equals(InstanceWire.data(envelope).get("offenders"))) {
                wrong.add(where + "offenders " + InstanceWire.data(envelope).get("offenders"));
            }
            if (body.contains(VALUE)) {
                wrong.add(where + "gives back the value sent");
            }
            return true;
        }
    }

    /** The same listing refused on both surfaces. */
    private List<Refused> both(Map<String, Object> narrowed) {
        Response overRest = rest(narrowed);
        Map<String, Object> envelope = overRest.statusCode() == 200 ? Map.of()
            : InstanceWire.object(overRest, "$");
        return List.of(overMcp(narrowed),
            new Refused("REST", overRest.statusCode(), overRest.asString(), envelope));
    }

    /** A listing refused on the assistant surface; an answer is recorded as no refusal. */
    private Refused overMcp(Map<String, Object> narrowed) {
        Map<String, Object> arguments = new LinkedHashMap<>();
        arguments.put("scope", InstanceWire.SLUG);
        arguments.put("selector", selector);
        arguments.putAll(narrowed);
        Response overMcp = InstanceWire.mcp(QUERY, arguments);
        Map<String, Object> envelope;
        try {
            envelope = InstanceWire.refusal(overMcp);
        } catch (AssertionError answered) {
            envelope = Map.of();
        }
        return new Refused("MCP", 0, overMcp.asString(), envelope);
    }

    /** {@code query} on REST: the plain GET on the collection, each control field as {@code fields.<name>}. */
    @SuppressWarnings("unchecked")
    private Response rest(Map<String, Object> narrowed) {
        RequestSpecification request = given();
        for (Map.Entry<String, Object> argument : narrowed.entrySet()) {
            if (FIELDS.equals(argument.getKey())) {
                for (Map.Entry<String, Object> field
                        : ((Map<String, Object>) argument.getValue()).entrySet()) {
                    request = request.queryParam(FIELDS + "." + field.getKey(), field.getValue());
                }
            } else {
                request = request.queryParam(argument.getKey(), argument.getValue());
            }
        }
        return request.get("/api/" + InstanceWire.SLUG + "/" + selector);
    }
}
