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
import io.quarkus.security.StringPermission;
import io.quarkus.security.runtime.QuarkusPrincipal;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestIdentityAssociation;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import io.smallrye.mutiny.Uni;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * A filter of {@code query} by a field marked many answers the instances
 * whose list in force contains the value, on both surfaces (REA-0026 S5, D4,
 * D31; DEC-0060/C9; DEC-0056/C10, C22, C23).
 *
 * <p>The filter keeps its form, {@code fields.<name>} with one value. For a
 * field marked many it asks the list in force of each instance: an instance
 * whose list holds the value is listed, one whose list does not, one whose
 * list is empty and one that never wrote the field are not. The list in force
 * is the one the start or the acceptance accepted last wrote; a list of a
 * delivery not accepted is never searched. A text of 4,096 characters is
 * found by itself and not by a text that differs in its last character. A
 * name that one version declares as a single text and another marks many
 * finds the instances of both versions, each by its own kind. A {@code
 * secret_ref} is a type a filter takes, by equality on a single field and by
 * membership on a list.
 *
 * <p>Isolation: the same value held in the lists of instances of another
 * scope of the tenant and of two scopes of another tenant, whose members
 * carry the copies of the caller's selector, of the number of one of its
 * instances and of the field, is never an answer to the caller; and a caller
 * without {@code dispatch.instance.read} is refused a filter and a sort by a
 * list field as {@code ROLE_INSUFFICIENT}, naming no value, before its filter
 * or its sort is held against a declaration or read against the store; only
 * a refusal of the form, which reads the argument alone, may come first
 * (REA-0026 D30).
 *
 * <p>Every expectation is written here from the order: the instances each
 * filter lists are named by the number each start drew. A text of 4,096
 * characters travels on the assistant surface alone: a query string carries
 * it past the length of a request line the HTTP layer takes.
 *
 * <p>RED STATE, observed 2026-12-12 in the checks of the commit that added
 * these probes ahead of the change, against the filter that compared a list
 * field with a value in force, which a list never has: all seven were red,
 * every listing of a list field answering no instance, and the filter by a
 * {@code secret_ref} refused as {@code ARGUMENT_INVALID}.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class QueryMembershipIT {

    private static final String QUERY = "dispatch_query";
    private static final String OBJECT = "object";
    private static final String INSTANCE = "instance";
    private static final String NUMBER = "number";
    private static final String TEXTS = "many_text";
    private static final String TAG_ONLY = "dispatch.task.tag";

    /** Per type, the value a filter asks for and another, as a call sends each. */
    private static final Map<String, List<Object>> VALUES = values();

    @Inject TestIdentityAssociation identity;

    @BeforeEach
    void stage() {
        ReadWire.stage();
        InstanceWire.as(identity, InstanceWire.CONSOLE);
    }

    // -----------------------------------------------------------------------
    // Membership
    // -----------------------------------------------------------------------

    @Test
    void a_filter_by_a_list_of_each_type_lists_the_instances_whose_list_holds_the_value() {
        String selector = ListWire.plant("membership").selector();
        Map<String, Object> holding = new LinkedHashMap<>();
        Map<String, Object> other = new LinkedHashMap<>();
        Map<String, Object> empty = new LinkedHashMap<>();
        VALUES.forEach((type, values) -> {
            holding.put("many_" + type, List.of(values.get(1), values.get(0)));
            other.put("many_" + type, List.of(values.get(1)));
            empty.put("many_" + type, List.of());
        });
        long holds = number(ListWire.started(selector, holding));
        long holdsOther = number(ListWire.started(selector, other));
        number(ListWire.started(selector, empty));
        number(ListWire.started(selector, Map.of()));

        for (Map.Entry<String, List<Object>> type : VALUES.entrySet()) {
            String field = "many_" + type.getKey();
            assertThat(numbers(selector, Map.of(field, type.getValue().get(0))))
                .as("fields.%s: the instance whose list holds the value, and none whose list "
                    + "does not, is empty or was never written", field)
                .containsExactly(holds);
            assertThat(numbers(selector, Map.of(field, type.getValue().get(1))))
                .as("fields.%s: the other value, held by both lists that hold it", field)
                .containsExactly(holds, holdsOther);
        }
    }

    @Test
    void the_list_in_force_is_searched_and_neither_a_replaced_nor_an_unjudged_one() {
        String selector = ListWire.plant("membership-in-force").selector();
        String instance = ListWire.started(selector, Map.of(TEXTS, List.of("zz-started")));
        long replaced = number(instance);
        ListWire.accepted(identity, selector, instance, Map.of(TEXTS, List.of("zz-accepted")));
        ListWire.delivered(identity, selector, instance, Map.of(TEXTS, List.of("zz-unjudged")));

        assertThat(numbers(selector, Map.of(TEXTS, "zz-accepted")))
            .as("the list an accepted delivery put in force").containsExactly(replaced);
        assertThat(numbers(selector, Map.of(TEXTS, "zz-started")))
            .as("the list of the start, replaced by the acceptance").isEmpty();
        assertThat(numbers(selector, Map.of(TEXTS, "zz-unjudged")))
            .as("the list of a delivery not accepted").isEmpty();
    }

    @Test
    void a_text_of_4096_characters_is_found_by_itself_and_not_by_one_differing_at_its_end() {
        String selector = ListWire.plant("membership-long").selector();
        String longest = "x".repeat(4096);
        String differing = "x".repeat(4095) + "y";
        long holds = number(ListWire.started(selector, Map.of(TEXTS, List.of("a", longest))));
        long holdsOther = number(ListWire.started(selector, Map.of(TEXTS, List.of(differing))));

        assertThat(mcpNumbers(selector, Map.of(TEXTS, longest)))
            .as("the text of 4,096 characters").containsExactly(holds);
        assertThat(mcpNumbers(selector, Map.of(TEXTS, differing)))
            .as("the text that differs in its last character").containsExactly(holdsOther);
    }

    @Test
    void a_name_one_version_declares_single_and_another_many_finds_the_instances_of_both() {
        DefinitionFixture plant = new DefinitionFixture(InstanceWire.TENANT, InstanceWire.SCOPE);
        String selector = "membership-either-" + InstanceWire.suffix();
        long selectorId = plant.selector(selector);
        long single = plant.version(selectorId, 1, "active", true, false, false);
        ListWire.declare(plant, single, Map.of("either", false));
        long many = plant.version(selectorId, 2, "draft", true, false, false);
        ListWire.declare(plant, many, Map.of("either", true));

        long first = number(ListWire.started(selector, Map.of("either", "zz-x")));
        long firstOther = number(ListWire.started(selector, Map.of("either", "zz-y")));
        PlatformFixture.run(
            "UPDATE dispatch.definition_version SET state = 'retired', left_force_at = now() "
                + "WHERE id = " + single,
            "UPDATE dispatch.definition_version SET state = 'active', activated_at = now() "
                + "WHERE id = " + many);
        long second = number(ListWire.started(selector, Map.of("either", List.of("zz-y",
            "zz-x"))));
        long secondOther = number(ListWire.started(selector, Map.of("either", List.of("zz-y"))));

        assertThat(numbers(selector, Map.of("either", "zz-x")))
            .as("the single value of the first version and the list of the second that holds it")
            .containsExactly(first, second);
        assertThat(numbers(selector, Map.of("either", "zz-y")))
            .containsExactly(firstOther, second, secondOther);
    }

    @Test
    void a_secret_reference_is_filtered_by_equality_and_by_membership() {
        String selector = ListWire.plant("membership-secret").selector();
        long single = number(ListWire.started(selector, Map.of("one_secret_ref", "vault:zz-solo",
            "many_secret_ref", List.of("vault:zz-other"))));
        long listed = number(ListWire.started(selector, Map.of("one_secret_ref", "vault:zz-other",
            "many_secret_ref", List.of("vault:zz-solo"))));

        assertThat(numbers(selector, Map.of("one_secret_ref", "vault:zz-solo")))
            .as("equality with the single value in force").containsExactly(single);
        assertThat(numbers(selector, Map.of("many_secret_ref", "vault:zz-solo")))
            .as("membership in the list in force").containsExactly(listed);
        assertThat(numbers(selector, Map.of("one_secret_ref", "vault:zz-solo",
                "many_secret_ref", "vault:zz-solo")))
            .as("both filters at once, which no instance meets").isEmpty();
    }

    // -----------------------------------------------------------------------
    // Isolation and permission
    // -----------------------------------------------------------------------

    @Test
    void members_of_another_scope_and_of_another_tenant_are_no_answer_to_the_caller() {
        ListWire.Planted planted = ListWire.plant("membership-isolation");
        String selector = planted.selector();
        long holds = number(ListWire.started(selector, Map.of(TEXTS, List.of("zz-shared"))));
        long lacks = number(ListWire.started(selector, Map.of(TEXTS, List.of("zz-own"))));
        UUID otherTenant = UUID.randomUUID();
        UUID otherScope = UUID.randomUUID();
        UUID otherTenantsScope = UUID.randomUUID();
        foreign(InstanceWire.TENANT, otherScope, planted.selectorId(), lacks);
        foreign(otherTenant, InstanceWire.SCOPE, planted.selectorId(), lacks);
        foreign(otherTenant, otherTenantsScope, planted.selectorId(), lacks);
        assertThat(InstanceWire.single("SELECT count(*) FROM dispatch.instance_field_member "
                + "WHERE selector_id = ? AND instance_number = ? AND text_value = 'zz-shared'",
                planted.selectorId(), lacks))
            .as("RED STATE, observed: read past row level security, as the container's "
                + "superuser, by the copies alone, the value is held three times for the "
                + "number of the caller's instance that lacks it")
            .isEqualTo(3);

        assertThat(numbers(selector, Map.of(TEXTS, "zz-shared")))
            .as("the caller's instance that holds the value, and not the one whose number the "
                + "foreign members copy")
            .containsExactly(holds);
    }

    @Test
    void a_caller_without_instance_read_is_refused_a_filter_and_a_sort_by_a_list() {
        String selector = ListWire.plant("membership-permission").selector();
        ListWire.started(selector, Map.of(TEXTS, List.of("zz-held")));
        Map<String, Object> filtered = Map.of(OBJECT, INSTANCE, InstanceWire.FIELDS,
            Map.of(TEXTS, "zz-held"));
        Map<String, Object> sorted = Map.of(OBJECT, INSTANCE, "sort", "fields.many_number");

        assertThat(numbersOf(objects(InstanceWire.answer(InstanceWire.mcp(QUERY,
                arguments(selector, filtered)))))).as("RED STATE, observed: the console that "
                + "holds the read is answered the same filter").hasSize(1);
        assertThat(InstanceWire.refusal(InstanceWire.mcp(QUERY, arguments(selector, sorted)))
                .get(InstanceWire.REASON))
            .as("RED STATE, observed: and the same sort is read, and refused for the list")
            .isEqualTo("SORT_UNDECLARED");

        asTaggerOnly();
        for (Map<String, Object> narrowed : List.of(filtered, sorted)) {
            Response overMcp = InstanceWire.mcp(QUERY, arguments(selector, narrowed));
            assertThat(InstanceWire.refusal(overMcp).get(InstanceWire.REASON))
                .as("MCP %s", narrowed).isEqualTo("ROLE_INSUFFICIENT");
            Response overRest = rest(selector, narrowed);
            assertThat(overRest.statusCode()).as("REST %s: %s", narrowed, overRest.asString())
                .isEqualTo(403);
            assertThat(overRest.jsonPath().getString(InstanceWire.REASON))
                .isEqualTo("ROLE_INSUFFICIENT");
            for (String body : List.of(overMcp.asString(), overRest.asString())) {
                assertThat(body).as("the refusal carries no value sent").doesNotContain("zz-held");
            }
        }
    }

    /**
     * A caller without {@code dispatch.instance.read} who sends a list, an
     * object or a null as the value of a list field is refused as {@code
     * ROLE_INSUFFICIENT} before its filter is held against a declaration, and
     * never as a refusal of the value naming the field (REA-0026 D30). Only
     * JSON carries these values, so the probe runs on the assistant surface.
     *
     * <p>RED STATE, observed 2026-12-12 with the check of a list or an object
     * moved back into the form for the run: the caller without the read was
     * refused the list as {@code ARGUMENT_INVALID} naming {@code fields},
     * ahead of the permission. Beside it, the console that holds the read is
     * refused each value naming {@code fields.many_text}, so the refusal of
     * the caller without it is the permission's.
     */
    @Test
    void a_caller_without_instance_read_is_refused_before_a_list_value_is_judged() {
        String selector = ListWire.plant("membership-permission-values").selector();
        Map<String, Object> nulled = new LinkedHashMap<>();
        nulled.put(TEXTS, null);
        List<Map<String, Object>> values = List.of(Map.of(TEXTS, List.of("zz-held")),
            Map.of(TEXTS, Map.of("of", "zz-held")), nulled);

        asTaggerOnly();
        for (Map<String, Object> value : values) {
            Response overMcp = InstanceWire.mcp(QUERY,
                arguments(selector, Map.of(OBJECT, INSTANCE, InstanceWire.FIELDS, value)));
            assertThat(InstanceWire.refusal(overMcp).get(InstanceWire.REASON))
                .as("MCP %s: %s", value, overMcp.asString()).isEqualTo("ROLE_INSUFFICIENT");
            assertThat(overMcp.asString()).as("the refusal carries no value sent")
                .doesNotContain("zz-held").doesNotContain(InstanceWire.FIELDS + "." + TEXTS);
        }

        InstanceWire.as(identity, InstanceWire.CONSOLE);
        for (Map<String, Object> value : values) {
            Map<String, Object> refused = InstanceWire.refusal(InstanceWire.mcp(QUERY,
                arguments(selector, Map.of(OBJECT, INSTANCE, InstanceWire.FIELDS, value))));
            assertThat(InstanceWire.data(refused).get("offenders"))
                .as("RED STATE, observed: the console that holds the read is refused %s "
                    + "naming the field, so the refusal above is the permission's", value)
                .isEqualTo(List.of(InstanceWire.FIELDS + "." + TEXTS));
        }
    }

    // -----------------------------------------------------------------------

    private static Map<String, List<Object>> values() {
        Map<String, List<Object>> values = new LinkedHashMap<>();
        values.put("boolean", List.of(true, false));
        values.put(NUMBER, List.of(2.5, 7));
        values.put("date", List.of("2026-03-01", "2026-01-15"));
        values.put("text", List.of("zz-alpha", "zz-beta"));
        values.put("choice", List.of("high", "low"));
        values.put("ref", List.of("document://acme/7", "document://acme/8"));
        values.put("secret_ref", List.of("vault:zz-alpha", "vault:zz-beta"));
        return values;
    }

    /**
     * Plants, as the container's superuser, in the tenant and the scope given,
     * a selector with a version that marks {@code many_text} many, an instance
     * whose start wrote the list {@code zz-shared}, and its member, whose
     * copies name the selector and the number given -- the caller's -- in
     * place of its own.
     */
    private static void foreign(UUID tenant, UUID scope, long selector, long number) {
        DefinitionFixture plant = new DefinitionFixture(tenant, scope);
        long ownSelector = plant.selector("membership-foreign");
        long version = plant.version(ownSelector, 1, "active", true, false, false);
        long field = plant.field(version, TEXTS, "text", null, true);
        String at = "'" + tenant + "'::uuid, '" + scope + "'::uuid";
        PlatformFixture.run("WITH i AS (INSERT INTO dispatch.instance (tenant_id, scope_id, "
            + "selector_id, number, definition_version_id, title) VALUES (" + at + ", "
            + ownSelector + ", " + number + ", " + version + ", 'foreign') RETURNING id), "
            + "a AS (INSERT INTO dispatch.act (tenant_id, scope_id, instance_id, sequence, kind, "
            + "actor_subject, path, at, to_state) SELECT " + at + ", i.id, 1, 'start', "
            + "'foreign', 'interface', now(), 'running' FROM i RETURNING id, instance_id), "
            + "l AS (INSERT INTO dispatch.field_list (tenant_id, scope_id, act_id, "
            + "control_field_id, value_type) SELECT " + at + ", a.id, " + field + ", 'text' "
            + "FROM a RETURNING id), "
            + "e AS (INSERT INTO dispatch.field_list_element (tenant_id, scope_id, field_list_id, "
            + "control_field_id, ordinal, value_type, text_value) SELECT " + at + ", l.id, "
            + field + ", 0, 'text', 'zz-shared' FROM l RETURNING field_list_id) "
            + "INSERT INTO dispatch.instance_field_member (tenant_id, scope_id, instance_id, "
            + "control_field_id, field_list_id, ordinal, value_type, text_value, selector_id, "
            + "instance_number, field_name) SELECT " + at + ", a.instance_id, " + field
            + ", e.field_list_id, 0, 'text', 'zz-shared', " + selector + ", " + number + ", '"
            + TEXTS + "' FROM a, e");
    }

    /**
     * Calls as the probing member holding {@code dispatch.task.tag} alone: a
     * permission of this service, so the scope is resolved, and not the read
     * (as {@code QueryPermissionIT} builds it).
     */
    private void asTaggerOnly() {
        StringPermission held = new StringPermission(TAG_ONLY);
        identity.setTestIdentity(QuarkusSecurityIdentity.builder()
            .setPrincipal(new QuarkusPrincipal(InstanceWire.SUBJECT))
            .addPermissionChecker(required -> Uni.createFrom().item(held.implies(required)))
            .build());
    }

    private static long number(String address) {
        return InstanceWire.number(address);
    }

    /** The numbers a listing of instances narrowed by the fields given answers, on both surfaces. */
    private static List<Long> numbers(String selector, Map<String, Object> fields) {
        List<Long> overMcp = mcpNumbers(selector, fields);
        Map<String, Object> narrowed = Map.of(OBJECT, INSTANCE, InstanceWire.FIELDS, fields);
        Response overRest = rest(selector, narrowed);
        assertThat(overRest.statusCode()).as("REST %s: %s", fields, overRest.asString())
            .isEqualTo(200);
        assertThat(numbersOf(objects(InstanceWire.object(overRest, "$"))))
            .as("both surfaces list the same instances for %s", fields).isEqualTo(overMcp);
        return overMcp;
    }

    /** The numbers a listing of instances narrowed by the fields given answers on MCP. */
    private static List<Long> mcpNumbers(String selector, Map<String, Object> fields) {
        return numbersOf(objects(InstanceWire.answer(InstanceWire.mcp(QUERY,
            arguments(selector, Map.of(OBJECT, INSTANCE, InstanceWire.FIELDS, fields))))));
    }

    private static Map<String, Object> arguments(String selector, Map<String, Object> narrowed) {
        Map<String, Object> arguments = new LinkedHashMap<>();
        arguments.put("scope", InstanceWire.SLUG);
        arguments.put("selector", selector);
        arguments.putAll(narrowed);
        return arguments;
    }

    /** {@code query} on REST: the plain GET on the collection, each control field as {@code fields.<name>}. */
    @SuppressWarnings("unchecked")
    private static Response rest(String selector, Map<String, Object> narrowed) {
        RequestSpecification request = given();
        for (Map.Entry<String, Object> argument : narrowed.entrySet()) {
            if (InstanceWire.FIELDS.equals(argument.getKey())) {
                for (Map.Entry<String, Object> field
                        : ((Map<String, Object>) argument.getValue()).entrySet()) {
                    request = request.queryParam(InstanceWire.FIELDS + "." + field.getKey(),
                        String.valueOf(field.getValue()));
                }
            } else {
                request = request.queryParam(argument.getKey(), argument.getValue());
            }
        }
        return request.get("/api/" + InstanceWire.SLUG + "/" + selector);
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> objects(Map<String, Object> page) {
        return (List<Map<String, Object>>) page.get("objects");
    }

    private static List<Long> numbersOf(List<Map<String, Object>> objects) {
        List<Long> numbers = new ArrayList<>();
        for (Map<String, Object> object : objects) {
            numbers.add(((Number) ReadWire.fields(object).get(NUMBER)).longValue());
        }
        return numbers;
    }
}
