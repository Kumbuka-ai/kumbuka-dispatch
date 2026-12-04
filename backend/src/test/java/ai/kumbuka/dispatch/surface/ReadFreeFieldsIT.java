/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import ai.kumbuka.dispatch.platform.PlatformFixture;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestIdentityAssociation;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code dispatch_read_free_fields} (REA-0010 D15; C6.1): the documents of
 * free fields of one task or one instance, as they were given. A task answers
 * under {@code commission} the document of its draft while it is one and of
 * its commission once sent, and under {@code return} the document of the
 * delivery waiting for its judgement or of the one accepted; an instance
 * answers under {@code start} the document of its start and under {@code
 * return} the one of its closing. A document the object lacks is absent, no
 * key. Both surfaces answer alike, REST with the conflict token as its entity
 * tag; both roles of the service read, and an identity with neither role and
 * no membership sees no scope of the service.
 *
 * <p>Every expectation is written here from the order: each document is
 * written in this test, with nested objects, numbers, booleans and lists, and
 * comes back unchanged. Neither {@code start} nor {@code conclude} takes free
 * fields on the wire today, so the documents of an instance are planted here
 * by SQL on the act that carries them, as the store holds them.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class ReadFreeFieldsIT {

    private static final String COMMISSION = "commission";
    private static final String RETURN = "return";
    private static final String START = "start";
    private static final String TITLE = "title";
    private static final String FREE_FIELDS = "free_fields";
    private static final String TEXT = "text";

    private static final Map<String, Object> DRAFTED = Map.of("zz-drafted", "zz-value",
        "nested", Map.of("list", List.of("a", "b"), "count", 42));
    private static final Map<String, Object> SENT = Map.of("zz-sent",
        Map.of("deeper", Map.of("n", 7, "flag", true)), "tags", List.of("x", "y", "z"));
    private static final Map<String, Object> RETURNED = Map.of("zz-returned", List.of(1, 2, 3),
        "object", Map.of(TEXT, "zz-free", "empty", List.of()));

    private static final String START_JSON =
        "{\"origin\": {\"items\": [1, 2, 3], \"by\": \"zz-start\"}, \"open\": false}";
    private static final Map<String, Object> START_DOCUMENT = Map.of("origin",
        Map.of("items", List.of(1, 2, 3), "by", "zz-start"), "open", false);
    private static final String CLOSING_JSON =
        "{\"closing\": {\"why\": [\"zz-done\"], \"count\": 5}}";
    private static final Map<String, Object> CLOSING_DOCUMENT = Map.of("closing",
        Map.of("why", List.of("zz-done"), "count", 5));

    @Inject TestIdentityAssociation identity;

    @BeforeEach
    void stage() {
        PlatformFixture.grantDirectoryAccess();
    }

    @Test
    void a_task_answers_the_document_of_its_draft_then_of_its_commission_and_of_its_return() {
        String selector = ReadWire.plant("free-fields-task");
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        Map<String, Object> draft = ReadWire.drafted(selector, instance(selector),
            Map.of(TITLE, "a draft", FREE_FIELDS, DRAFTED));
        String task = String.valueOf(draft.get(InstanceWire.ADDRESS));
        assertThat(documents(task)).as("a draft: the document of the draft, and no return")
            .isEqualTo(Map.of(COMMISSION, DRAFTED));

        Map<String, Object> updated = ReadWire.on(TaskWire.UPDATE, draft,
            Map.of(InstanceWire.FIELDS, Map.of(FREE_FIELDS, SENT)));
        assertThat(documents(task)).as("the draft's document as it stands after an update")
            .isEqualTo(Map.of(COMMISSION, SENT));
        ReadWire.on(TaskWire.SEND, updated, Map.of());
        assertThat(documents(task)).as("sent: the document of the commission, and no return")
            .isEqualTo(Map.of(COMMISSION, SENT));

        InstanceWire.as(identity, InstanceWire.EXECUTOR);
        Map<String, Object> claimed = InstanceWire.answer(InstanceWire.mcp("dispatch_claim",
            Map.of(InstanceWire.ADDRESS, task)));
        Map<String, Object> delivered = ReadWire.on("dispatch_deliver", claimed,
            Map.of("receipt", claimed.get("receipt"), InstanceWire.FIELDS,
                Map.of(TEXT, "the answer", FREE_FIELDS, RETURNED)));
        assertThat(documents(task))
            .as("delivered: the commission's, and the delivery's that waits for its judgement")
            .isEqualTo(Map.of(COMMISSION, SENT, RETURN, RETURNED));

        InstanceWire.as(identity, InstanceWire.CONSOLE);
        ReadWire.on("dispatch_accept", delivered, Map.of());
        assertThat(documents(task)).as("accepted: the commission's, and the accepted delivery's")
            .isEqualTo(Map.of(COMMISSION, SENT, RETURN, RETURNED));
    }

    @Test
    void an_instance_answers_the_documents_of_its_start_and_its_closing_and_none_it_lacks() {
        String selector = ReadWire.plant("free-fields-instance");
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        Map<String, Object> started = ReadWire.started(selector, Map.of(TITLE, "an instance"));
        String instance = String.valueOf(started.get(InstanceWire.ADDRESS));
        long instanceId = InstanceWire.instanceId(instance);
        assertThat(documents(instance)).as("an instance without any document: fields is empty")
            .doesNotContainKeys(START, RETURN).isEmpty();

        plant(instanceId, START, START_JSON);
        assertThat(documents(instance)).as("the document of its start, as planted")
            .isEqualTo(Map.of(START, START_DOCUMENT));

        Map<String, Object> concluded = InstanceWire.answer(InstanceWire.mcp("dispatch_conclude",
            Map.of(InstanceWire.ADDRESS, instance, InstanceWire.TOKEN, InstanceWire.token(started),
                InstanceWire.FIELDS, Map.of(TEXT, "the return"))));
        assertThat(ReadWire.fields(concluded)).containsEntry(InstanceWire.STATE, "closed");
        assertThat(documents(instance)).as("closed by an act without a document: the start's alone")
            .isEqualTo(Map.of(START, START_DOCUMENT));

        plant(instanceId, "conclude", CLOSING_JSON);
        assertThat(documents(instance)).as("and the document of its closing under return")
            .isEqualTo(Map.of(START, START_DOCUMENT, RETURN, CLOSING_DOCUMENT));
    }

    @Test
    void both_surfaces_answer_the_same_documents_and_rest_the_token_as_its_entity_tag() {
        String task = sent("free-fields-rest");
        Map<String, Object> overMcp = read(task);

        Response overRest = ReadWire.rest(task, "read_free_fields", Map.of());

        assertThat(overRest.statusCode()).as(overRest.asString()).isEqualTo(200);
        String token = overRest.jsonPath().getString(InstanceWire.TOKEN);
        assertThat(overRest.header("ETag")).as("the conflict token, quoted, as the entity tag")
            .isEqualTo("\"" + token + "\"");
        assertThat(token).as("the same token on both surfaces")
            .isEqualTo(InstanceWire.token(overMcp));
        assertThat(InstanceWire.object(overRest, InstanceWire.FIELDS))
            .as("the same documents on both surfaces, unchanged")
            .isEqualTo(ReadWire.fields(overMcp)).isEqualTo(Map.of(COMMISSION, SENT));
    }

    @Test
    void both_roles_read_and_an_identity_without_a_role_of_the_service_sees_no_scope() {
        String task = sent("free-fields-roles");
        for (String role : List.of(InstanceWire.CONSOLE, InstanceWire.EXECUTOR)) {
            InstanceWire.as(identity, role);
            assertThat(documents(task)).as("read as %s", role).isEqualTo(Map.of(COMMISSION, SENT));
        }

        SurfaceFixture.asCapacitylessToken(identity);
        Map<String, Object> refused = InstanceWire.refusal(InstanceWire.mcp(
            ReadWire.READ_FREE_FIELDS, Map.of(InstanceWire.ADDRESS, task)));
        assertThat(refused.get(InstanceWire.REASON))
            .as("a token with neither role, of a subject with no membership, sees no scope")
            .isEqualTo("NOT_FOUND");
        assertThat(String.valueOf(refused)).as("and is told no document").doesNotContain("zz-");
    }

    // -----------------------------------------------------------------------

    /** An instance of the selector started by the current caller; its address. */
    private static String instance(String selector) {
        return String.valueOf(ReadWire.started(selector, Map.of(TITLE, "an instance"))
            .get(InstanceWire.ADDRESS));
    }

    /** A task whose draft carried {@link #SENT}, sent by the console; its address. */
    private String sent(String prefix) {
        String selector = ReadWire.plant(prefix);
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        return String.valueOf(ReadWire.sent(selector, instance(selector),
            Map.of(TITLE, "a task", FREE_FIELDS, SENT)).get(InstanceWire.ADDRESS));
    }

    private static Map<String, Object> read(String address) {
        return InstanceWire.answer(InstanceWire.mcp(ReadWire.READ_FREE_FIELDS,
            Map.of(InstanceWire.ADDRESS, address)));
    }

    private static Map<String, Object> documents(String address) {
        return ReadWire.fields(read(address));
    }

    /** A document of free fields on the act of the kind given of an instance, by SQL. */
    private static void plant(long instance, String kind, String json) {
        InstanceWire.single("INSERT INTO dispatch.free_fields (tenant_id, scope_id, act_id, "
            + "document) SELECT tenant_id, scope_id, id, CAST(? AS jsonb) FROM dispatch.act "
            + "WHERE instance_id = ? AND task_id IS NULL AND kind = ? RETURNING id", json,
            instance, kind);
    }
}
