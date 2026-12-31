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
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * A caller whose permissions of this service are read permissions only: the
 * realm role {@code dispatch-reader}, which stands for {@code
 * dispatch.instance.read} and {@code dispatch.instance.read-free-fields}, and
 * the realm role {@code dispatch-text-reader}, which stands for {@code
 * dispatch.instance.read-text} beside them.
 *
 * <p>Every call of the catalogue that declares another permission than a read
 * permission is refused {@code SCOPE_READ_ONLY} 403, on REST and as a tool
 * error on MCP, with a message and nothing under {@code data} but {@code
 * attempted}: the row {@code SCOPE_READ_ONLY} of C8.7 names no member, so no
 * {@code next}. A read whose read permission the caller does not hold, the
 * text and the appendices, is refused {@code ROLE_INSUFFICIENT}, since the
 * caller's lack there is no lack of a write. The reads it holds answer. No
 * refused call writes.
 *
 * <p>The expectation is C8.7's table, the rows {@code ROLE_INSUFFICIENT} and
 * {@code SCOPE_READ_ONLY}; the calls are the thirty-nine of {@link
 * WireCatalogue}, and the permission each declares is the catalogue's.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class ReadOnlyCallerIT {

    private static final String READER = "dispatch-reader";
    private static final String TEXT_READER = "dispatch-text-reader";
    private static final String REASON = "reason";
    private static final String READ_ONLY = "SCOPE_READ_ONLY";

    /** The reads whose permission the reader holds: instance.read and instance.read-free-fields. */
    private static final List<String> READER_HOLDS = List.of("read", "query", "read_trace",
        "read_definition", "read_free_fields");

    /** The reads whose permission the reader does not hold: the text, its own text, the appendices. */
    private static final List<String> READER_LACKS_A_READ = List.of("read_text", "read_own_text",
        "read_appendices");

    /** The reads the permission over every text admits. */
    private static final List<String> TEXT_READS = List.of("read_text", "read_appendices");

    @Inject TestIdentityAssociation identity;

    private WireStore.Staged staged;

    @BeforeEach
    void stage() {
        staged = WireStore.stage(identity, "read-only");
    }

    @Test
    void every_call_beyond_the_reads_is_refused_scope_read_only_on_both_surfaces() {
        every_write_is_refused_scope_read_only_to(READER);
    }

    @Test
    void the_reader_of_the_texts_is_refused_every_write_as_the_reader_is() {
        every_write_is_refused_scope_read_only_to(TEXT_READER);
    }

    @Test
    void the_reader_of_the_texts_reads_a_text_it_neither_holds_nor_commissioned() {
        InstanceWire.as(identity, TEXT_READER);
        for (WireCatalogue.Call call : WireCatalogue.CALLS) {
            if (!READER_HOLDS.contains(call.verb()) && !TEXT_READS.contains(call.verb())) {
                continue;
            }
            Response rest = WireRest.call(call, staged.place());
            assertThat(rest.statusCode()).as("REST %s: %s", call.verb(), rest.asString())
                .isNotEqualTo(403);
        }
        String open = staged.open();
        Response text = given().queryParam("part", "dispatch")
            .get(InstanceWire.path(open) + ":read_text");
        assertThat(text.statusCode()).as(text.asString()).isEqualTo(200);
        assertThat(Mcp.answer(Mcp.call("dispatch_read_text",
                Map.of(InstanceWire.ADDRESS, open, "part", "dispatch"))))
            .containsEntry(InstanceWire.ADDRESS, open);
    }

    private void every_write_is_refused_scope_read_only_to(String role) {
        InstanceWire.as(identity, role);
        Map<String, Object> before = WireStore.fingerprint();
        List<String> offences = new ArrayList<>();
        int refused = 0;
        for (WireCatalogue.Call call : WireCatalogue.CALLS) {
            if (READER_HOLDS.contains(call.verb()) || READER_LACKS_A_READ.contains(call.verb())) {
                continue;
            }
            Response rest = WireRest.call(call, staged.place());
            if (rest.statusCode() != 403 || !READ_ONLY.equals(rest.jsonPath().getString(REASON))
                    || !onlyTheCall(rest.jsonPath().getMap("$"), call.verb())) {
                offences.add("REST " + call.verb() + ": " + rest.statusCode() + " "
                    + rest.asString());
            }
            Response mcp = Mcp.call(call.tool(), WireCatalogue.complete(call, staged.place()));
            Map<String, Object> envelope = mcp.jsonPath().getMap("result.structuredContent");
            if (!Boolean.TRUE.equals(mcp.jsonPath().get("result.isError")) || envelope == null
                    || !READ_ONLY.equals(envelope.get(REASON))
                    || !onlyTheCall(envelope, call.tool())) {
                offences.add("MCP " + call.tool() + ": " + mcp.asString());
            }
            refused++;
        }
        assertThat(offences)
            .as("a caller with read permissions only is refused every other call with "
                + "SCOPE_READ_ONLY, a message, and the call alone under data")
            .isEmpty();
        assertThat(refused).as("the thirty-one calls that are no read").isEqualTo(31);
        assertThat(WireStore.fingerprint()).as("no refused call wrote").isEqualTo(before);
    }

    @Test
    void a_read_the_reader_holds_no_permission_for_is_refused_role_insufficient() {
        InstanceWire.as(identity, READER);
        for (WireCatalogue.Call call : WireCatalogue.CALLS) {
            if (!READER_LACKS_A_READ.contains(call.verb())) {
                continue;
            }
            Response rest = WireRest.call(call, staged.place());
            assertThat(rest.jsonPath().getString(REASON)).as("REST %s: %s", call.verb(),
                rest.asString()).isEqualTo("ROLE_INSUFFICIENT");
            assertThat(rest.statusCode()).isEqualTo(403);
            assertThat(Mcp.reason(Mcp.call(call.tool(),
                WireCatalogue.complete(call, staged.place()))))
                .as("MCP %s", call.tool()).isEqualTo("ROLE_INSUFFICIENT");
        }
    }

    @Test
    void the_reads_the_reader_holds_answer() {
        InstanceWire.as(identity, READER);
        String open = staged.open();
        Response read = given().get(InstanceWire.path(open));
        assertThat(read.statusCode()).as(read.asString()).isEqualTo(200);
        assertThat(Mcp.answer(Mcp.call("dispatch_read", Map.of(InstanceWire.ADDRESS, open))))
            .containsEntry(InstanceWire.ADDRESS, open);
        for (WireCatalogue.Call call : WireCatalogue.CALLS) {
            if (READER_HOLDS.contains(call.verb())) {
                Response rest = WireRest.call(call, staged.place());
                assertThat(rest.statusCode()).as("REST %s: %s", call.verb(), rest.asString())
                    .isNotEqualTo(403);
            }
        }
    }

    /** Whether a refusal carries a message, and under data the call named alone. */
    @SuppressWarnings("unchecked")
    private static boolean onlyTheCall(Map<String, Object> envelope, String name) {
        Object message = envelope.get("message");
        return message instanceof String text && !text.isBlank()
            && envelope.get("data") instanceof Map<?, ?> data
            && ((Map<String, Object>) data).equals(Map.of("attempted", name));
    }
}
