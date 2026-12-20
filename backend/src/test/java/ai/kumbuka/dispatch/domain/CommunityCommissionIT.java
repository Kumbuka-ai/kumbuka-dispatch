/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.platform.PlatformFixture;
import ai.kumbuka.dispatch.surface.CommunityDefinitionMembers;
import ai.kumbuka.dispatch.surface.DefinitionMembers;
import ai.kumbuka.dispatch.surface.InstanceWire;
import ai.kumbuka.dispatch.surface.TokenPrincipal;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.arc.ClientProxy;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestIdentityAssociation;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The seam at the commission in the community build (REA-0029 D10): the
 * declaration adds no member to {@code create} and to {@code start}, the
 * check, the additional store and the reader of the added members are the
 * community defaults, and a member the declaration of the community build does
 * not know is refused as an unknown argument at {@code create} and at {@code
 * start}, on both surfaces, before anything is written (DEC-0055). The
 * declaration and the tool list name none of the members the profile of
 * {@code CommissionSeamIT} adds; that is their red state, observed on every
 * build there.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class CommunityCommissionIT {

    private static final String FIELDS = InstanceWire.FIELDS;

    /** The members a build may add, which the community build declares none of. */
    private static final List<String> UNDECLARED = List.of("step", "round", "eligibility",
        "release_chain", "run");

    /** A value sent with each, which no refusal may give back. */
    private static final String SENT = "zz-sent-7719";

    @Inject TestIdentityAssociation identity;
    @Inject DefinitionMembers added;
    @Inject AddedMembersCheck check;
    @Inject AddedMembersStorage storage;
    @Inject AddedMembersReader reader;

    @BeforeEach
    void stage() {
        PlatformFixture.grantDirectoryAccess();
        InstanceWire.asOfKind(identity, TokenPrincipal.INTERNAL, InstanceWire.CONSOLE);
    }

    @Test
    void the_members_and_the_parts_injected_are_the_community_ones() {
        assertThat(List.of(ClientProxy.unwrap(added).getClass(),
                ClientProxy.unwrap(check).getClass(), ClientProxy.unwrap(storage).getClass(),
                ClientProxy.unwrap(reader).getClass()))
            .as("the ordinary build carries the community defaults, and no double")
            .containsExactly(CommunityDefinitionMembers.class, CommunityAddedMembersCheck.class,
                CommunityAddedMembersStorage.class, CommunityAddedMembersReader.class);
        assertThat(List.of(added.task(), added.instance())).as("no member is added")
            .containsExactly(List.of(), List.of());
    }

    @Test
    void create_and_start_refuse_each_undeclared_member_as_an_unknown_argument() {
        String selector = planted();
        String parent = String.valueOf(answered(call(false, "start", selector, null,
            Map.of("title", "a parent"))).get(InstanceWire.ADDRESS));
        Map<String, Long> before = DefinitionFixture.rowCounts();
        List<String> wrong = new ArrayList<>();

        for (String member : UNDECLARED) {
            for (boolean rest : new boolean[] {false, true}) {
                Map<String, Object> fields = new LinkedHashMap<>();
                fields.put("title", "a title");
                fields.put(member, SENT);
                expect(wrong, member, rest, "create with a parent",
                    call(rest, "create", selector, parent, fields));
                expect(wrong, member, rest, "create without a parent",
                    call(rest, "create", selector, null, fields));
                expect(wrong, member, rest, "start", call(rest, "start", selector, null, fields));
            }
        }
        assertThat(wrong).as("each member refused as an unknown argument under fields, the "
            + "accepted arguments listed and the value never given back").isEmpty();
        assertThat(DefinitionFixture.rowCounts()).as("and nothing was written")
            .isEqualTo(before);

        answered(call(true, "create", selector, parent, Map.of("title", "a title")));
        assertThat(DefinitionFixture.rowCounts())
            .as("RED STATE, observed: the same create without the member is taken")
            .isNotEqualTo(before);
    }

    @Test
    @SuppressWarnings("unchecked")
    void the_declaration_and_the_tool_list_name_no_added_member() {
        Response served = given().get("/api/declaration");
        assertThat(served.statusCode()).as(served.asString()).isEqualTo(200);
        List<Map<String, Object>> calls = served.jsonPath().getList("calls");
        for (String name : List.of("dispatch_create", "dispatch_start")) {
            Map<String, Object> call = calls.stream()
                .filter(declared -> name.equals(declared.get("call"))).findFirst().orElseThrow();
            assertThat(((List<Map<String, Object>>) call.get("arguments")).stream()
                    .map(argument -> String.valueOf(argument.get("name"))).toList())
                .as(name + " declares no added member")
                .doesNotContain("probe_fact", "probe_run");
        }
        Map<String, Object> read = calls.stream()
            .filter(call -> "dispatch_read".equals(call.get("call"))).findFirst().orElseThrow();
        assertThat((List<String>) ((Map<String, Object>) read.get("answer")).get("fields"))
            .as("the answer of read names no added member").endsWith("outcome", "texts")
            .doesNotContain("probe_fact", "probe_run");

        List<Map<String, Object>> tools = InstanceWire.rpc("tools/list", Map.of()).jsonPath()
            .getList("result.tools");
        for (String name : List.of("dispatch_create", "dispatch_start")) {
            Map<String, Object> tool = tools.stream()
                .filter(listed -> name.equals(listed.get("name"))).findFirst().orElseThrow();
            Map<String, Object> schema = (Map<String, Object>) tool.get("inputSchema");
            Map<String, Object> fields = (Map<String, Object>) ((Map<String, Object>)
                schema.get("properties")).get(FIELDS);
            assertThat(((Map<String, Object>) fields.get("properties")).keySet())
                .as(name + " takes no added member under fields")
                .doesNotContain("probe_fact", "probe_run");
        }
    }

    // -----------------------------------------------------------------------

    /** A selector with an active version of one optional text field and one activity. */
    private static String planted() {
        DefinitionFixture plant = new DefinitionFixture(InstanceWire.TENANT, InstanceWire.SCOPE);
        String name = "community-commission-" + InstanceWire.suffix();
        long version = plant.version(plant.selector(name), 1, "active", true, false, false);
        long summary = plant.field(version, "summary", "text", null);
        plant.activity(version, "review", false, false, false, "text", false);
        plant.startField(version, summary, false);
        return name;
    }

    private static Response call(boolean rest, String verb, String selector,
                                 @Nullable String parent, Map<String, Object> fields) {
        Map<String, Object> body = new LinkedHashMap<>();
        if (parent != null) {
            body.put("parent", parent);
        }
        body.put(FIELDS, fields);
        if (rest) {
            return given().contentType(ContentType.JSON).body(body)
                .post("/api/" + InstanceWire.SLUG + "/" + selector
                    + ("start".equals(verb) ? ":start" : ""));
        }
        Map<String, Object> named = new LinkedHashMap<>();
        named.put("scope", InstanceWire.SLUG);
        named.put("selector", selector);
        named.putAll(body);
        return InstanceWire.mcp("dispatch_" + verb, named);
    }

    private static Map<String, Object> answered(Response answer) {
        if (answer.jsonPath().get("jsonrpc") != null) {
            return InstanceWire.answer(answer);
        }
        assertThat(answer.statusCode()).as(answer.asString()).isBetween(200, 201);
        return InstanceWire.object(answer, "$");
    }

    /** One refusal: an unknown argument under fields, listing fields.title, never the value. */
    @SuppressWarnings("unchecked")
    private static void expect(List<String> wrong, String member, boolean rest, String what,
                               Response refused) {
        String at = member + " at " + what + (rest ? " over REST" : " over MCP");
        Map<String, Object> envelope = rest ? InstanceWire.object(refused, "$")
            : InstanceWire.refusal(refused);
        List<Object> accepts = (List<Object>) InstanceWire.data(envelope).get("accepts");
        if (!"ARGUMENT_UNKNOWN".equals(envelope.get(InstanceWire.REASON))
                || accepts == null || !accepts.contains("fields.title")
                || accepts.contains("fields." + member)) {
            wrong.add(at + ": " + refused.asString());
        }
        if (refused.asString().contains(SENT)) {
            wrong.add(at + ": gives the value back");
        }
    }
}
