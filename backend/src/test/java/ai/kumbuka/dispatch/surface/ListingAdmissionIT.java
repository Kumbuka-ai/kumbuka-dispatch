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
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Who is admitted to the six calls of T11, on both surfaces (ADR-0053/C10;
 * REA-0010 D5, D37, D40): {@code query} for the console and the executor, and
 * for a token without a role of the service not even the scope; {@code
 * tag_attach} and {@code tag_detach} for both roles; {@code annotate}, {@code
 * relate} and {@code unrelate} for the console, the executor refused for its
 * role.
 *
 * <p>Admitted means the call passed the check of its permission: it is
 * answered, or refused for a reason the check of the permission comes before
 * -- the state of the task, its token -- and never for the role or as not
 * found. The expectations are written here from the order, per call, per
 * surface and per role; the red state is the executor's refusal of the three
 * calls of the console, made in the same run with the same arguments.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class ListingAdmissionIT {

    private static final String PREFIX = "dispatch_";
    private static final String ROLE_INSUFFICIENT = "ROLE_INSUFFICIENT";
    private static final String NOT_FOUND = "NOT_FOUND";

    /** The reasons that say the permission was not passed. */
    private static final List<String> UNADMITTED = List.of(ROLE_INSUFFICIENT, NOT_FOUND);

    @Inject TestIdentityAssociation identity;

    private String selector;
    private Map<String, Object> open;
    private Map<String, Object> closed;
    private String target;
    private String tag;

    @BeforeEach
    void stage() {
        ReadWire.stage();
        SurfaceFixture.asConsole(identity);
        selector = ReadWire.plant("admission");
        String instance = String.valueOf(ReadWire.started(selector, Map.of("title", "admitted"))
            .get(InstanceWire.ADDRESS));
        open = ReadWire.sent(selector, instance, Map.of("title", "open"));
        target = String.valueOf(ReadWire.sent(selector, instance, Map.of("title", "target"))
            .get(InstanceWire.ADDRESS));
        closed = ReadWire.on("dispatch_withdraw", ReadWire.sent(selector, instance,
            Map.of("title", "closed")), Map.of());
        tag = "adm-" + InstanceWire.suffix();
        PlatformFixture.run("INSERT INTO platform.tag (id, tenant_id, scope_id, token, "
            + "created_by) VALUES ('" + UUID.randomUUID() + "', '"
            + SubstrateDatabaseResource.TENANT_ID + "', '" + SubstrateDatabaseResource.SCOPE_ID
            + "', '" + tag + "', 'platform-fixture')");
    }

    @Test
    void query_admits_the_console_and_the_executor_and_a_token_without_a_role_sees_no_scope() {
        for (boolean rest : new boolean[] {true, false}) {
            SurfaceFixture.asConsole(identity);
            assertThat(reason(query(rest), rest)).as("query by the console, rest=%s", rest)
                .isNull();
            SurfaceFixture.asExecutor(identity);
            assertThat(reason(query(rest), rest)).as("query by the executor, rest=%s", rest)
                .isNull();
            SurfaceFixture.asCapacitylessToken(identity);
            assertThat(reason(query(rest), rest)).as("query by a token without a role of the "
                + "service, rest=%s", rest).isEqualTo(NOT_FOUND);
        }
    }

    @Test
    void tag_attach_and_tag_detach_admit_both_roles_on_both_surfaces() {
        for (boolean rest : new boolean[] {true, false}) {
            List<Consumer<TestIdentityAssociation>> roles = List.of(SurfaceFixture::asConsole,
                SurfaceFixture::asExecutor);
            for (Consumer<TestIdentityAssociation> role : roles) {
                role.accept(identity);
                for (String call : List.of("tag_attach", "tag_detach")) {
                    assertThat(reason(on(open, call, Map.of("tag", tag), rest), rest))
                        .as("%s, rest=%s", call, rest).isNull();
                }
            }
        }
    }

    @Test
    void annotate_relate_and_unrelate_admit_the_console_and_refuse_the_executor_its_role() {
        Map<String, Map<String, Object>> calls = new LinkedHashMap<>();
        calls.put("annotate", Map.of("part", "dispatch", "text", "an addendum"));
        calls.put("relate", Map.of("curated_in", target));
        calls.put("unrelate", Map.of());
        List<String> refusedForTheRole = new ArrayList<>();
        for (boolean rest : new boolean[] {true, false}) {
            SurfaceFixture.asExecutor(identity);
            calls.forEach((call, fields) -> {
                String reason = reason(on(call.equals("annotate") ? open : closed, call, fields,
                    rest), rest);
                if (ROLE_INSUFFICIENT.equals(reason)) {
                    refusedForTheRole.add(call + (rest ? " rest" : " mcp"));
                }
            });
            SurfaceFixture.asConsole(identity);
            calls.forEach((call, fields) -> assertThat(reason(on(call.equals("annotate") ? open
                    : closed, call, fields, rest), rest))
                .as("%s by the console, rest=%s: answered, or refused after its permission",
                    call, rest)
                .isNotIn(UNADMITTED));
        }
        assertThat(refusedForTheRole)
            .as("RED STATE, observed: the executor is refused each of the three for its role, "
                + "with the arguments the console is admitted with")
            .containsExactly("annotate rest", "relate rest", "unrelate rest", "annotate mcp",
                "relate mcp", "unrelate mcp");
    }

    // -----------------------------------------------------------------------

    private Response query(boolean rest) {
        if (rest) {
            return given().queryParam("page_size", 5)
                .get("/api/" + InstanceWire.SLUG + "/" + selector);
        }
        Map<String, Object> arguments = new LinkedHashMap<>();
        arguments.put("scope", InstanceWire.SLUG);
        arguments.put("selector", selector);
        arguments.put("page_size", 5);
        return InstanceWire.mcp(PREFIX + "query", arguments);
    }

    /** One call on a task, by the answer that named it, with the fields given. */
    private static Response on(Map<String, Object> task, String call, Map<String, Object> fields,
                               boolean rest) {
        Map<String, Object> body = fields.isEmpty() ? Map.of()
            : Map.of(InstanceWire.FIELDS, fields);
        if (rest) {
            String token = call.startsWith("tag_") ? null
                : String.valueOf(task.get(InstanceWire.TOKEN));
            return TaskWire.rest("POST", String.valueOf(task.get(InstanceWire.ADDRESS)), call,
                body, token);
        }
        Map<String, Object> arguments = new LinkedHashMap<>(body);
        arguments.put(InstanceWire.ADDRESS, task.get(InstanceWire.ADDRESS));
        if (!call.startsWith("tag_")) {
            arguments.put(InstanceWire.TOKEN, task.get(InstanceWire.TOKEN));
        }
        return InstanceWire.mcp(PREFIX + call, arguments);
    }

    /** The reason a call was refused for; absent where it was answered. */
    private static @Nullable String reason(Response response, boolean rest) {
        if (rest) {
            int status = response.statusCode();
            return status >= 200 && status < 300 ? null
                : response.jsonPath().getString("reason");
        }
        if (!Boolean.TRUE.equals(response.jsonPath().get("result.isError"))) {
            return null;
        }
        return String.valueOf(InstanceWire.refusal(response).get(InstanceWire.REASON));
    }
}
