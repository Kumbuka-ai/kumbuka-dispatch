/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.tenancy;

import ai.kumbuka.dispatch.contract.Contract;
import ai.kumbuka.dispatch.surface.InstanceWire;
import ai.kumbuka.dispatch.surface.PlatformLog;
import ai.kumbuka.dispatch.surface.ReadWire;
import ai.kumbuka.dispatch.surface.SurfaceFixture;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.test.security.TestIdentityAssociation;
import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A tenant resolver that fails, on both surfaces (C8.3, C13.2).
 *
 * <p>The request filter asks the resolver before either adapter runs. A
 * technical failure there, such as the tenant directory's database being out
 * of reach, is no refusal of the request: it binds nothing and lets the
 * request run on, the next access to the tenant asks the resolver again, and
 * the failure that reaches the adapter there is answered as an unexpected
 * failure: on MCP a tool error {@code UNEXPECTED_FAILURE} with a fresh
 * reference and the call, on REST the same code with 500. The reference is in
 * one log line at ERROR, with the class names of the failure and never its
 * message. A refusal of the resolver, a {@code WebApplicationException}, is
 * still answered at the HTTP boundary. Once the resolver answers again, the
 * same call runs under the tenant, and after every one of these requests the
 * thread that served it carries no binding.
 *
 * <p>The calls run over the service's runtime connection, the role
 * {@code kumbuka_dispatch} that {@link SubstrateDatabaseResource} configures
 * as the datasource, against a real PostgreSQL.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
@TestProfile(ResolverFailureIT.FailingResolver.class)
class ResolverFailureIT {

    /** A resolver that fails on a switch, and a context that counts what it binds. */
    public static class FailingResolver implements QuarkusTestProfile {

        @Override
        public Set<Class<?>> getEnabledAlternatives() {
            return Set.of(FailingTenantResolver.class, TenantThreadWitness.class);
        }
    }

    private static final String UNEXPECTED = "UNEXPECTED_FAILURE";
    private static final String REST_CALL = "read";
    private static final String TITLE = "an instance read while the resolver fails";
    private static final String REFERENCE_FORM =
        "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";

    @Inject TestIdentityAssociation identity;
    @Inject TenantThreadWitness witness;

    private final List<LogRecord> recorded = new ArrayList<>();
    private final Handler handler = new Handler() {
        @Override
        public void publish(LogRecord line) {
            recorded.add(line);
        }

        @Override
        public void flush() {
            // Nothing is buffered; the list IS the sink.
        }

        @Override
        public void close() {
            // Nothing to release.
        }
    };
    /** The category every line of the surface is written under (DEC-0051, C4). */
    private final Logger watched = Logger.getLogger(PlatformLog.class.getName());

    private String instance;

    @BeforeEach
    void anInstance() {
        FailingTenantResolver.fail(FailingTenantResolver.Failure.NONE);
        ReadWire.stage();
        SurfaceFixture.asConsole(identity);
        String selector = ReadWire.plant("resolver-failure");
        instance = String.valueOf(ReadWire.started(selector, Map.of("title", TITLE))
            .get(InstanceWire.ADDRESS));
        witness.reset();
        handler.setLevel(Level.ALL);
        watched.addHandler(handler);
    }

    @AfterEach
    void switchOff() {
        FailingTenantResolver.fail(FailingTenantResolver.Failure.NONE);
        watched.removeHandler(handler);
    }

    // -----------------------------------------------------------------------
    // (a) MCP: a technical failure of the resolver is a tool error
    // -----------------------------------------------------------------------

    @Test
    void over_mcp_a_failing_resolver_answers_a_tool_error_with_a_reference() {
        FailingTenantResolver.fail(FailingTenantResolver.Failure.TECHNICAL);

        Response first = readOverMcp();
        Response second = readOverMcp();

        assertThat(first.statusCode())
            .as("a JSON-RPC answer, not a failure of the transport: %s", first.asString())
            .isEqualTo(200);
        JsonPath answer = first.jsonPath();
        assertThat(answer.getString("error")).as("no error of the request").isNull();
        assertThat(answer.getBoolean("result.isError")).as("a tool error").isTrue();
        assertThat(answer.getString("result.structuredContent.reason")).isEqualTo(UNEXPECTED);
        assertThat(answer.getString("result.structuredContent.message"))
            .isEqualTo(pattern().replace("{call}", ReadWire.READ));
        assertThat(answer.getMap("result.structuredContent.data").keySet())
            .containsExactlyInAnyOrder("attempted", "reference");
        assertThat(answer.getString("result.structuredContent.data.attempted"))
            .isEqualTo(ReadWire.READ);
        String reference = answer.getString("result.structuredContent.data.reference");
        assertThat(reference).as("the reference to report").matches(REFERENCE_FORM);
        assertThat(first.asString())
            .as("the failure's message stays in the service")
            .doesNotContain(FailingTenantResolver.DEFECT);
        loggedOnce(reference);
        assertThat(second.jsonPath().getString("result.structuredContent.data.reference"))
            .as("each failure has a reference of its own")
            .matches(REFERENCE_FORM)
            .isNotEqualTo(reference);
        assertThreadLeftEmpty();
    }

    // -----------------------------------------------------------------------
    // (b) REST: the same failure is UNEXPECTED_FAILURE 500 with the call
    // -----------------------------------------------------------------------

    @Test
    void over_rest_a_failing_resolver_answers_unexpected_failure_with_a_reference() {
        FailingTenantResolver.fail(FailingTenantResolver.Failure.TECHNICAL);

        Response first = readOverRest();

        assertThat(first.statusCode()).as(first.asString()).isEqualTo(500);
        assertThat(first.jsonPath().getString("reason")).isEqualTo(UNEXPECTED);
        assertThat(first.jsonPath().getString("message"))
            .isEqualTo(pattern().replace("{call}", REST_CALL));
        assertThat(first.jsonPath().getMap("data").keySet())
            .containsExactlyInAnyOrder("attempted", "reference");
        assertThat(first.jsonPath().getString("data.attempted"))
            .as("the call the request made, as the REST surface names it")
            .isEqualTo(REST_CALL);
        String reference = first.jsonPath().getString("data.reference");
        assertThat(reference).as("the reference to report").matches(REFERENCE_FORM);
        assertThat(first.asString())
            .as("the failure's message stays in the service")
            .doesNotContain(FailingTenantResolver.DEFECT);
        loggedOnce(reference);
        assertThreadLeftEmpty();
    }

    // -----------------------------------------------------------------------
    // (c) A refusal of the resolver stays the refusal at the HTTP boundary
    // -----------------------------------------------------------------------

    @Test
    void a_refusing_resolver_is_still_refused_with_401_on_both_surfaces() {
        FailingTenantResolver.fail(FailingTenantResolver.Failure.REFUSAL);

        Response rest = readOverRest();
        assertThat(rest.statusCode()).as(rest.asString()).isEqualTo(401);
        assertThat(rest.asString()).doesNotContain(UNEXPECTED);
        assertThreadLeftEmpty();

        witness.reset();
        Response mcp = readOverMcp();
        assertThat(mcp.statusCode()).as(mcp.asString()).isEqualTo(401);
        assertThat(mcp.asString()).doesNotContain(UNEXPECTED);
        assertThreadLeftEmpty();
        assertThat(witness.anyBound()).as("a refused request binds no tenant").isFalse();
    }

    // -----------------------------------------------------------------------
    // (d) Recovery: once the resolver answers, the same call has its tenant
    // -----------------------------------------------------------------------

    @Test
    void after_a_failure_the_same_call_runs_under_the_tenant() {
        FailingTenantResolver.fail(FailingTenantResolver.Failure.TECHNICAL);
        assertThat(readOverMcp().jsonPath().getBoolean("result.isError")).isTrue();
        assertThat(readOverRest().statusCode()).isEqualTo(500);
        assertThat(witness.anyBound()).as("a failing resolver binds no tenant").isFalse();
        assertThreadLeftEmpty();

        FailingTenantResolver.fail(FailingTenantResolver.Failure.NONE);
        witness.reset();

        Map<String, Object> read = InstanceWire.answer(readOverMcp());
        assertThat(ReadWire.fields(read)).containsEntry("title", TITLE);
        assertThat(witness.anyBound())
            .as("the request filter bound the tenant once the resolver answered")
            .isTrue();
        assertThreadLeftEmpty();

        witness.reset();
        Response rest = readOverRest();
        assertThat(rest.statusCode()).as(rest.asString()).isEqualTo(200);
        assertThat(rest.jsonPath().getString("fields.title")).isEqualTo(TITLE);
        assertThat(witness.anyBound()).isTrue();
        assertThreadLeftEmpty();
    }

    // -----------------------------------------------------------------------

    private Response readOverMcp() {
        return InstanceWire.mcp(ReadWire.READ, Map.of(InstanceWire.ADDRESS, instance));
    }

    private Response readOverRest() {
        return ReadWire.rest(instance, null, Map.of());
    }

    /** The pattern of the message of an unexpected failure in a call, from the contract copy. */
    private static String pattern() {
        return Contract.messages().get("unexpectedFailure")[1];
    }

    /** The thread that served the request carries no binding after it. */
    private void assertThreadLeftEmpty() {
        assertThat(witness.leftOpen())
            .as("no thread carries a binding of the request after its response")
            .isEmpty();
    }

    /**
     * The reference the caller is told to report is in one log line at ERROR,
     * with the class name of the resolver's failure and without its message.
     */
    private void loggedOnce(String reference) {
        List<LogRecord> lines = recorded.stream()
            .filter(line -> formatted(line).contains(reference))
            .toList();
        assertThat(lines).as("one line carries the reference").hasSize(1);
        LogRecord line = lines.get(0);
        assertThat(line.getLevel()).isEqualTo(Level.SEVERE);
        assertThat(formatted(line))
            .as("the line names what failed by its class names")
            .contains(IllegalStateException.class.getName())
            .doesNotContain(FailingTenantResolver.DEFECT);
        assertThat(line.getThrown())
            .as("no exception object is handed to the logger (DEC-0051)")
            .isNull();
    }

    /** The line's text and its parameters, which is all a log line carries out. */
    private static String formatted(LogRecord line) {
        Object[] parameters = line.getParameters();
        return line.getMessage() + " "
            + (parameters == null ? "" : Arrays.toString(parameters));
    }
}
