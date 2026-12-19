/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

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
 * {@code Kumbuka-Surface: assistant} changes the names of a refusal and
 * nothing else, held for every one of the thirty-nine calls of this service's
 * catalogue (C14.4, C6.2).
 *
 * <p>The conformance kit's {@code wire.SurfaceHeaderProbe} and {@code
 * isolation.ReadOnlySurfaceHeaderProbe} hold the header on the calls of the
 * probe fixture -- a read, a page, create and update -- and the values the
 * header cannot take. What they do not reach is held here: an undeclared
 * argument on each of the thirty-nine calls, a refusal for the permission on
 * each call the console's or the executor's realm role does not hold, and the
 * delete of a caller who may only read.
 *
 * <p>The thirty-nine calls and their forms are written in {@link
 * WireCatalogue}; the prefix {@code dispatch_} is the assistant surface's of
 * TAR-0004 section 3; the header and its one value are C14.4's.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class SurfaceHeaderNamingIT {

    private static final String HEADER = "Kumbuka-Surface";
    private static final String ASSISTANT = "assistant";
    private static final String REASON = "reason";
    private static final String ATTEMPTED = "data.attempted";
    private static final String INVENTED = "invented";

    /**
     * The calls whose permission the console's realm role does not hold: the
     * catalogue's {@code task.execute} and {@code instance.read-text-own},
     * against the console's permissions in the interim source of REA-0010.
     */
    private static final List<String> CONSOLE_LACKS = List.of("claim", "release", "defer",
        "renew", "ask", "hold", "resume", "deliver", "fail", "reject", "read_own_text");

    /**
     * The calls whose permission the executor's realm role does not hold:
     * {@code task.commission}, {@code task.decide}, {@code task.confirm},
     * {@code task.withdraw}, the four of an instance, {@code
     * instance.read-text}, which the read of the appendices checks too, and
     * {@code schema.manage} of the versions of a selector (REA-0026 D29).
     */
    private static final List<String> EXECUTOR_LACKS = List.of("send", "answer", "rework",
        "accept", "withdraw", "start", "conclude", "instance_withdraw", "reference_attach",
        "reference_detach", "create", "update", "delete", "annotate", "relate", "unrelate",
        "read_text", "read_appendices", "define", "activate");

    /**
     * The calls whose permission both roles hold -- {@code task.tag}, {@code
     * task.appendix-attach}, {@code instance.read} and {@code
     * instance.read-free-fields} -- so no role of the two meets their refusal
     * for the permission. Their names under the header are held by
     * {@link #with_the_header_every_call_of_the_catalogue_is_named_by_its_assistant_name}.
     */
    private static final List<String> BOTH_HOLD = List.of("tag_attach", "tag_detach",
        "appendix_attach", "read", "query", "read_trace", "read_definition", "read_free_fields");

    @Inject TestIdentityAssociation identity;

    private WireStore.Staged staged;

    @BeforeEach
    void stage() {
        staged = WireStore.stage(identity, "header-naming");
    }

    @Test
    void with_the_header_every_call_of_the_catalogue_is_named_by_its_assistant_name() {
        List<String> differing = new ArrayList<>();
        for (WireCatalogue.Call call : WireCatalogue.CALLS) {
            Response without = invented(given(), call);
            Response with = invented(assistant(), call);
            assertThat(with.jsonPath().getString(REASON)).as(call.verb())
                .isEqualTo("ARGUMENT_UNKNOWN");
            assertThat(with.jsonPath().getString(ATTEMPTED))
                .as("the refusal names its call as the assistant surface does")
                .isEqualTo(call.tool());
            if (!sameButTheNames(with, without)) {
                differing.add(call.verb() + ": " + with.asString() + " / " + without.asString());
            }
        }
        assertThat(differing)
            .as("and differs from the refusal without the header in the names alone, for each "
                + "of the thirty-nine")
            .isEmpty();
    }

    @Test
    void the_header_decides_nothing_but_the_names() {
        assertThat(concat(concat(CONSOLE_LACKS, EXECUTOR_LACKS), BOTH_HOLD))
            .as("the three lists name the thirty-nine calls of the catalogue, each once")
            .containsExactlyInAnyOrderElementsOf(WireCatalogue.verbs());
        Map<String, Object> before = WireStore.fingerprint();
        List<String> differing = new ArrayList<>();
        for (WireCatalogue.Call call : WireCatalogue.CALLS) {
            if (BOTH_HOLD.contains(call.verb())) {
                continue;
            }
            InstanceWire.as(identity, CONSOLE_LACKS.contains(call.verb())
                ? InstanceWire.CONSOLE : InstanceWire.EXECUTOR);
            Response without = WireRest.call(given(), call, staged.place(),
                WireCatalogue.complete(call, staged.place()));
            Response with = WireRest.call(assistant(), call, staged.place(),
                WireCatalogue.complete(call, staged.place()));

            assertThat(without.jsonPath().getString(REASON))
                .as("%s by a role without its permission: %s", call.verb(), without.asString())
                .isEqualTo("ROLE_INSUFFICIENT");
            assertThat(with.jsonPath().getString(ATTEMPTED)).as("the header changes the names")
                .isEqualTo(call.tool());
            if (!sameButTheNames(with, without)) {
                differing.add(call.verb() + ": " + with.asString() + " / " + without.asString());
            }
        }
        assertThat(differing).as("and nothing but the names").isEmpty();
        assertThat(WireStore.fingerprint()).as("none wrote").isEqualTo(before);
    }

    /**
     * The delete of a caller with read permissions only, with and without the
     * header: {@code SCOPE_READ_ONLY} 403 both times, {@code data.attempted}
     * the REST name, then the tool name, and the bodies otherwise equal; and
     * nothing deleted.
     */
    @Test
    void a_readers_delete_under_the_header_differs_in_the_name_of_the_call_alone() {
        WireCatalogue.Call delete = WireCatalogue.CALLS.stream()
            .filter(call -> "delete".equals(call.verb())).findFirst().orElseThrow();
        InstanceWire.as(identity, SurfaceFixture.READER_ROLE);
        Map<String, Object> before = WireStore.fingerprint();

        Response without = WireRest.call(given(), delete, staged.place(),
            WireCatalogue.complete(delete, staged.place()));
        Response with = WireRest.call(assistant(), delete, staged.place(),
            WireCatalogue.complete(delete, staged.place()));

        for (Response refused : List.of(without, with)) {
            assertThat(refused.statusCode()).as(refused.asString()).isEqualTo(403);
            assertThat(refused.jsonPath().getString(REASON)).isEqualTo("SCOPE_READ_ONLY");
        }
        assertThat(without.jsonPath().getString(ATTEMPTED)).isEqualTo(delete.verb());
        assertThat(with.jsonPath().getString(ATTEMPTED)).isEqualTo(delete.tool());
        assertThat(withoutTheName(body(with))).as("the bodies beside the name")
            .isEqualTo(withoutTheName(body(without)));
        assertThat(WireStore.fingerprint()).as("nothing deleted").isEqualTo(before);
    }

    // -----------------------------------------------------------------------

    private static RequestSpecification assistant() {
        return given().header(HEADER, ASSISTANT);
    }

    /**
     * The complete call with an invented argument: in the query of a read and
     * a delete, which carry no body, and in the body of every other.
     */
    private Response invented(RequestSpecification request, WireCatalogue.Call call) {
        Map<String, Object> arguments = new LinkedHashMap<>(
            WireCatalogue.complete(call, staged.place()));
        if ("GET".equals(call.method()) || "DELETE".equals(call.method())) {
            return WireRest.call(request.queryParam(INVENTED, 1), call, staged.place(),
                arguments);
        }
        arguments.put(INVENTED, 1);
        return WireRest.call(request, call, staged.place(), arguments);
    }

    /** The same status, and the same body once the prefix of the assistant names is taken out. */
    private static boolean sameButTheNames(Response with, Response without) {
        return with.statusCode() == without.statusCode()
            && with.asString().replace(WireCatalogue.PREFIX, "").equals(without.asString());
    }

    /** A refusal without the name of its call under {@code data.attempted}. */
    @SuppressWarnings("unchecked")
    private static Map<String, Object> withoutTheName(Map<String, Object> refusal) {
        Map<String, Object> copy = new LinkedHashMap<>(refusal);
        if (copy.get("data") instanceof Map<?, ?> data) {
            Map<String, Object> rest = new LinkedHashMap<>((Map<String, Object>) data);
            rest.remove("attempted");
            copy.put("data", rest);
        }
        return copy;
    }

    private static Map<String, Object> body(Response response) {
        return response.jsonPath().getMap("$");
    }

    private static List<String> concat(List<String> first, List<String> second) {
        List<String> all = new ArrayList<>(first);
        all.addAll(second);
        return all;
    }
}
