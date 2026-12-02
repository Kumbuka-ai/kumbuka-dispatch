/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.contract;

import ai.kumbuka.dispatch.surface.InstanceWire;
import ai.kumbuka.dispatch.surface.Mcp;
import ai.kumbuka.dispatch.surface.ReadWire;
import ai.kumbuka.dispatch.surface.SurfaceFixture;
import ai.kumbuka.dispatch.surface.TaskWire;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestIdentityAssociation;
import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * An addendum to a commission whose work runs is visible to whoever reads the
 * task, in the answer as a caller receives it, without guessing an address.
 *
 * <p>The head of {@code read} lists the texts that exist, by type and suffix;
 * the read of the texts of the commission carries the commission alone and
 * counts its addenda; the read of the addenda carries them. The commissioner
 * reads them with {@code read_text}, the holder with {@code read_own_text}.
 * Each is asserted after the claim the addendum waits for (an addendum is
 * added while the work runs), on both surfaces, and on the MCP surface in the
 * structured content and in the text content alike: a client may read either.
 * An entry of {@code query} is the lean head of a call and lists no texts; it
 * names the task, and the head of its read the texts.
 *
 * <p>The head was not pinned at the level of the answer before: the domain
 * keeps the suffix, and nothing failed when the wire dropped it -- which is
 * how an executor once worked through a commission without the addendum that
 * changed it.
 *
 * <p>Red probe: with the suffix left out of {@code TaskHeadView.TextHead.fields},
 * both tests turn red on the head of {@code read}.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class AddendumVisibilityIT {

    private static final String COMMISSION = "the commission, before its addendum";
    private static final String ADDENDUM = "the addendum to the commission";
    private static final String TEXTS = "texts";
    private static final String PART = "part";

    /** The texts a head must list: the commission, and its first addendum. */
    private static final List<Map<String, Object>> HEAD_TEXTS = List.of(
        Map.of("type", "dispatch"),
        Map.of("type", "dispatch", "suffix", "a"));

    @Inject TestIdentityAssociation identity;

    private String selector;
    private String instance;

    @BeforeEach
    void stage() {
        ReadWire.stage();
        SurfaceFixture.asConsole(identity);
        selector = ReadWire.plant("addendum-visibility");
        instance = String.valueOf(ReadWire.started(selector, Map.of("title", "an instance"))
            .get(InstanceWire.ADDRESS));
    }

    @Test
    void over_mcp_the_addendum_is_listed_in_the_head_and_read_in_its_part() {
        String address = annotated(false);

        assertVisibleOverMcp(address, ReadWire.READ_TEXT, "the commissioner");

        SurfaceFixture.asExecutor(identity);
        assertVisibleOverMcp(address, ReadWire.READ_OWN_TEXT, "the holder");
    }

    @Test
    void over_rest_the_addendum_is_listed_in_the_head_and_read_in_its_part() {
        String address = annotated(true);

        assertVisibleOverRest(address, "read_text", "the commissioner");

        SurfaceFixture.asExecutor(identity);
        assertVisibleOverRest(address, "read_own_text", "the holder");
    }

    // -----------------------------------------------------------------------

    /**
     * A task sent by the console with its commission, claimed by the executor
     * and supplemented by the console with one addendum to the commission, on
     * the surface named; answers its address, the console the caller after.
     */
    private String annotated(boolean overRest) {
        String address = String.valueOf(ReadWire.sent(selector, instance,
            Map.of("title", "an annotated commission", "text", COMMISSION))
            .get(InstanceWire.ADDRESS));
        SurfaceFixture.asExecutor(identity);
        mcp("dispatch_claim", Map.of(InstanceWire.ADDRESS, address));
        SurfaceFixture.asConsole(identity);
        Map<String, Object> head = mcp(ReadWire.READ, Map.of(InstanceWire.ADDRESS, address));
        Map<String, Object> fields = Map.of(PART, "dispatch", "text", ADDENDUM);
        if (overRest) {
            Response annotated = TaskWire.rest("POST", address, "annotate",
                Map.of(InstanceWire.FIELDS, fields),
                String.valueOf(head.get(InstanceWire.TOKEN)));
            assertThat(annotated.statusCode()).as("annotate: %s", annotated.asString())
                .isEqualTo(200);
        } else {
            mcp("dispatch_annotate", TaskWire.on(head, Map.of(InstanceWire.FIELDS, fields)));
        }
        return address;
    }

    private void assertVisibleOverMcp(String address, String textRead, String who) {
        Map<String, Object> head = mcp(ReadWire.READ, Map.of(InstanceWire.ADDRESS, address));
        assertThat(texts(ReadWire.fields(head))).as("%s: the texts in the head of dispatch_read",
                who)
            .containsExactlyElementsOf(HEAD_TEXTS);

        Map<String, Object> listed = mcp("dispatch_query", Map.of("scope", InstanceWire.SLUG,
            "selector", selector, InstanceWire.ADDRESS, address));
        assertThat(ReadWire.fields(onlyTask(listed, address)))
            .as("%s: an entry of dispatch_query is the lean head of a call", who)
            .doesNotContainKey(TEXTS);

        assertCommissionPart(mcp(textRead, Map.of(InstanceWire.ADDRESS, address,
            PART, "dispatch")), who);
        assertAddendaPart(mcp(textRead, Map.of(InstanceWire.ADDRESS, address,
            PART, "addenda")), who);
    }

    private void assertVisibleOverRest(String address, String textRead, String who) {
        Map<String, Object> head = rest(InstanceWire.path(address));
        assertThat(texts(ReadWire.fields(head))).as("%s: the texts in the head of read", who)
            .containsExactlyElementsOf(HEAD_TEXTS);

        Response listing = given().queryParam(InstanceWire.ADDRESS, address)
            .get("/api/" + InstanceWire.SLUG + "/" + selector);
        assertThat(listing.statusCode()).as("query: %s", listing.asString()).isEqualTo(200);
        assertThat(ReadWire.fields(onlyTask(listing.jsonPath().getMap(""), address)))
            .as("%s: an entry of query is the lean head of a call", who)
            .doesNotContainKey(TEXTS);

        assertCommissionPart(rest(InstanceWire.path(address) + ":" + textRead
            + "?part=dispatch"), who);
        assertAddendaPart(rest(InstanceWire.path(address) + ":" + textRead + "?part=addenda"),
            who);
    }

    private static void assertCommissionPart(Map<String, Object> part, String who) {
        assertThat(texts(part)).as("%s: the read of the commission carries it alone", who)
            .hasSize(1);
        Map<String, Object> commission = texts(part).get(0);
        assertThat(commission.get("type")).isEqualTo("dispatch");
        assertThat(commission.get("text")).isEqualTo(COMMISSION);
        assertThat(commission).as("%s: the commission itself carries no suffix", who)
            .doesNotContainKey("suffix");
        assertThat(part.get("addenda")).as("%s: and counts its one addendum", who)
            .isEqualTo(1);
    }

    private static void assertAddendaPart(Map<String, Object> part, String who) {
        assertThat(texts(part)).as("%s: the read of the addenda", who).hasSize(1);
        Map<String, Object> addendum = texts(part).get(0);
        assertThat(addendum.get("type")).as("%s: of the type of what it supplements", who)
            .isEqualTo("dispatch");
        assertThat(addendum.get("suffix")).as("%s: the addendum's suffix", who).isEqualTo("a");
        assertThat(addendum.get("text")).as("%s: the addendum's text", who).isEqualTo(ADDENDUM);
    }

    /**
     * A call of the assistant surface that must succeed, answered as its
     * structured content, after asserting that the text content carries the
     * same value.
     */
    private static Map<String, Object> mcp(String tool, Map<String, Object> arguments) {
        Response response = Mcp.call(tool, arguments);
        Map<String, Object> structured = Mcp.answer(response);
        String text = response.jsonPath().getString("result.content[0].text");
        assertThat(JsonPath.from(text).getMap("").toString())
            .as("%s: the text content is the structured content", tool)
            .isEqualTo(structured.toString());
        return structured;
    }

    /** A GET of the REST surface that must succeed, answered as its body. */
    private static Map<String, Object> rest(String path) {
        Response response = given().get(path);
        assertThat(response.statusCode()).as("GET %s: %s", path, response.asString())
            .isEqualTo(200);
        return response.jsonPath().getMap("");
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> onlyTask(Map<String, Object> listing, String address) {
        List<Map<String, Object>> tasks = (List<Map<String, Object>>) listing.get("objects");
        assertThat(tasks).extracting(t -> t.get(InstanceWire.ADDRESS))
            .as("the query narrowed to this task").containsExactly(address);
        return tasks.get(0);
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> texts(Map<String, Object> holder) {
        return (List<Map<String, Object>>) holder.get(TEXTS);
    }
}
