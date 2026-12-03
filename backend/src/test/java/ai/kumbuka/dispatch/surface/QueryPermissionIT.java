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

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Who may list: {@code query} checks {@code dispatch.instance.read} and
 * nothing else, on both surfaces, with and without a filter of control fields
 * (REA-0010 D40, D42; C1.3; REQ-0017; DEC-0056/C23 in this wave).
 *
 * <p>Three callers are held apart: a token that carries no permission of this
 * service sees no scope, so its listing is {@code NOT_FOUND}, as an address
 * it may not see; an identity that holds a permission of this service, but not
 * {@code dispatch.instance.read}, sees the scope and is refused with {@code
 * ROLE_INSUFFICIENT}; and the console, which holds it, is answered. The second
 * caller is built here by hand, as the platform's resolver will hand it out
 * once the interim mapping of the roles goes: no realm role of the interim
 * mapping stands for a permission of this service without the read, so the
 * identity carries a permission checker granting {@code dispatch.task.tag}
 * alone, written here from the catalogue.
 *
 * <p>The answered call stands beside every refused one, the same call made by
 * the console: it is the red state of each check, observed on every run, and
 * shows that the refusal is the permission's and not the call's.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class QueryPermissionIT {

    private static final String QUERY = "dispatch_query";
    private static final String TAG_ONLY = "dispatch.task.tag";
    private static final String OBJECT = "object";
    private static final String INSTANCE = "instance";

    @Inject TestIdentityAssociation identity;

    private String selector;

    @BeforeEach
    void stage() {
        PlatformFixture.grantDirectoryAccess();
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        selector = InstanceWire.plant("query-permission").selector();
        InstanceWire.started(selector);
    }

    @Test
    void a_token_without_a_permission_of_the_service_sees_no_scope_and_lists_nothing() {
        for (Map<String, Object> narrowed : listings()) {
            InstanceWire.as(identity, InstanceWire.CONSOLE);
            answered(narrowed);

            SurfaceFixture.asCapacitylessToken(identity);
            refused(narrowed, "NOT_FOUND", 404);
        }
    }

    @Test
    void an_identity_without_instance_read_is_refused_with_role_insufficient() {
        for (Map<String, Object> narrowed : listings()) {
            InstanceWire.as(identity, InstanceWire.CONSOLE);
            answered(narrowed);

            asTaggerOnly();
            refused(narrowed, "ROLE_INSUFFICIENT", 403);
        }
    }

    @Test
    void the_executor_who_holds_instance_read_lists_as_the_console_does() {
        for (Map<String, Object> narrowed : listings()) {
            InstanceWire.as(identity, InstanceWire.EXECUTOR);
            answered(narrowed);
        }
    }

    // -----------------------------------------------------------------------

    /**
     * The listings each check is made on: of tasks, of instances, and of
     * instances narrowed by a control field and sorted by one.
     */
    private static List<Map<String, Object>> listings() {
        return List.of(Map.of(), Map.of(OBJECT, INSTANCE),
            Map.of(OBJECT, INSTANCE, InstanceWire.FIELDS, Map.of("amount", "1"), "sort",
                "fields.amount"));
    }

    /**
     * Calls as the probing member holding {@code dispatch.task.tag} alone: a
     * permission of this service, so the scope is resolved, and not the read.
     */
    private void asTaggerOnly() {
        StringPermission held = new StringPermission(TAG_ONLY);
        identity.setTestIdentity(QuarkusSecurityIdentity.builder()
            .setPrincipal(new QuarkusPrincipal(InstanceWire.SUBJECT))
            .addPermissionChecker(required -> Uni.createFrom().item(held.implies(required)))
            .build());
    }

    /** The listing answered on both surfaces. */
    private void answered(Map<String, Object> narrowed) {
        Map<String, Object> page = InstanceWire.answer(InstanceWire.mcp(QUERY,
            arguments(narrowed)));
        assertThat(page).as("a page of the listing %s", narrowed).containsKey("objects");
        Response overRest = rest(narrowed);
        assertThat(overRest.statusCode()).as("RED STATE, observed: the same listing %s by a "
                + "caller holding dispatch.instance.read is answered, so the refusal beside it "
                + "is the permission's: %s", narrowed, overRest.asString())
            .isEqualTo(200);
    }

    /** The listing refused on both surfaces with the code and the status given. */
    private void refused(Map<String, Object> narrowed, String code, int status) {
        assertThat(InstanceWire.refusal(InstanceWire.mcp(QUERY, arguments(narrowed)))
                .get(InstanceWire.REASON))
            .as("MCP %s", narrowed).isEqualTo(code);
        Response overRest = rest(narrowed);
        assertThat(overRest.statusCode()).as("REST %s: %s", narrowed, overRest.asString())
            .isEqualTo(status);
        assertThat(overRest.jsonPath().getString(InstanceWire.REASON)).isEqualTo(code);
    }

    private Map<String, Object> arguments(Map<String, Object> narrowed) {
        Map<String, Object> arguments = new LinkedHashMap<>();
        arguments.put("scope", InstanceWire.SLUG);
        arguments.put("selector", selector);
        arguments.putAll(narrowed);
        return arguments;
    }

    @SuppressWarnings("unchecked")
    private Response rest(Map<String, Object> narrowed) {
        RequestSpecification request = given();
        for (Map.Entry<String, Object> argument : narrowed.entrySet()) {
            if (InstanceWire.FIELDS.equals(argument.getKey())) {
                for (Map.Entry<String, Object> field
                        : ((Map<String, Object>) argument.getValue()).entrySet()) {
                    request = request.queryParam(InstanceWire.FIELDS + "." + field.getKey(),
                        field.getValue());
                }
            } else {
                request = request.queryParam(argument.getKey(), argument.getValue());
            }
        }
        return request.get("/api/" + InstanceWire.SLUG + "/" + selector);
    }
}
