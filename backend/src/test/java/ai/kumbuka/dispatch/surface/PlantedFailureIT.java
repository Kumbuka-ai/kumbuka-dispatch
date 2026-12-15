/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import ai.kumbuka.dispatch.contract.Contract;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusMock;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestIdentityAssociation;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * A failure that is ours, on both surfaces, for every call, and in the log
 * (C8.3, DEC-0051).
 *
 * <p>Each adapter has a catch-all: everything that is no refusal and no
 * answer of the framework is {@code UNEXPECTED_FAILURE} with {@code
 * data.reference}, a fresh UUID -- 500 on REST, a refused call on the
 * assistant surface. The failure is logged once at ERROR by {@link
 * UnexpectedFailures}, with the reference and the class names of the
 * exception chain, and never with the exception object: a stack trace carries
 * what the failing code held, and a log shipper carries it out of the
 * container.
 *
 * <p>The verb surface is replaced for the run by one whose every method fails
 * with a caller's value in its message, so the failure is provoked where a
 * real one would arise, below the adapter, for each of the thirty-seven calls
 * of the catalogue of REA-0010 ({@link ProbeCatalogue}): each is made with
 * arguments that pass its form check, so that the first thing it reaches
 * beyond its adapter is the verb surface. The answer is read for that value,
 * and held against the shared code table ({@code UNEXPECTED_FAILURE} 500,
 * {@code data} with {@code reference} beside {@code attempted}) and the
 * pattern of the contract copy.
 *
 * <p>The black-box half -- a failure forced by stopping the database, read
 * on the wire and in the container's output -- is the conformance kit's
 * {@code UnexpectedFailureProbe}; this class plants the failure in the process,
 * below each adapter, for every call of the catalogue, which no black-box
 * probe can.
 *
 * <p>RED STATE, observed 2026-10-16 against the tree of the guards' commit, with
 * this class copied in: on both surfaces the log record carried the exception
 * object.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class PlantedFailureIT {

    private static final String MARKER = "zzecho4411";
    private static final String REFERENCE = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";
    private static final String UNEXPECTED = "UNEXPECTED_FAILURE";

    @Inject TestIdentityAssociation identity;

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

    @BeforeEach
    void failBelowTheAdapter() {
        VerbSurface failing = mock(VerbSurface.class, invocation -> {
            throw new IllegalStateException("broke on " + MARKER,
                new IllegalArgumentException("deeper, " + MARKER));
        });
        QuarkusMock.installMockForType(failing, VerbSurface.class);
        SurfaceFixture.asBoth(identity);
        handler.setLevel(Level.ALL);
        watched.addHandler(handler);
    }

    @AfterEach
    void stopListening() {
        watched.removeHandler(handler);
    }

    @Test
    void over_rest_an_unexpected_failure_answers_500_with_a_reference_and_no_value() {
        for (ProbeCatalogue.Call call : ProbeCatalogue.all()) {
            Response answer = ProbeCatalogue.rest(call, SurfaceFixture.SCOPE,
                SurfaceFixture.SELECTOR);

            assertThat(answer.statusCode()).as("%s: %s", call.name(), answer.asString())
                .isEqualTo(500);
            assertThat(answer.jsonPath().getString("reason")).as(call.name())
                .isEqualTo(UNEXPECTED);
            assertThat(answer.jsonPath().getString("message")).as(call.name())
                .isEqualTo(pattern().replace("{call}", call.name()));
            assertThat(answer.jsonPath().getMap("data").keySet()).as(call.name())
                .containsExactlyInAnyOrder("attempted", "reference");
            assertThat(answer.jsonPath().getString("data.attempted")).as(call.name())
                .isEqualTo(call.name());
            assertThat(answer.jsonPath().getString("data.reference")).as(call.name())
                .matches(REFERENCE);
            assertThat(answer.asString()).as(call.name()).doesNotContain(MARKER);
            loggedOnce(answer.jsonPath().getString("data.reference"));
        }
    }

    @Test
    void over_mcp_an_unexpected_failure_is_a_refused_call_with_a_reference_and_no_value() {
        for (ProbeCatalogue.Call call : ProbeCatalogue.all()) {
            Response answer = ProbeCatalogue.mcp(call, SurfaceFixture.SCOPE,
                SurfaceFixture.SELECTOR);

            Map<String, Object> refusal = Mcp.refusal(answer);
            assertThat(refusal.get("reason")).as(call.tool()).isEqualTo(UNEXPECTED);
            assertThat(refusal.get("message")).as(call.tool())
                .isEqualTo(pattern().replace("{call}", call.tool()));
            @SuppressWarnings("unchecked")
            Map<String, Object> data = (Map<String, Object>) refusal.get("data");
            assertThat(data).as(call.tool()).containsOnlyKeys("attempted", "reference")
                .containsEntry("attempted", call.tool());
            assertThat(String.valueOf(data.get("reference"))).as(call.tool()).matches(REFERENCE);
            assertThat(answer.asString()).as(call.tool()).doesNotContain(MARKER);
            loggedOnce(String.valueOf(data.get("reference")));
        }
    }

    /** A route the framework does not serve is the framework's answer, unchanged. */
    @Test
    void the_framework_s_own_answer_passes_the_catch_all_unchanged() {
        Response answer = given().get("/api/" + SurfaceFixture.SCOPE + "/sprint/7.0/more");

        assertThat(answer.statusCode()).isEqualTo(404);
        assertThat(answer.asString()).doesNotContain(UNEXPECTED);
    }

    /** The pattern of the message of an unexpected failure in a call, from the contract copy. */
    private static String pattern() {
        return Contract.messages().get("unexpectedFailure")[1];
    }

    /**
     * The reference the caller is told to report is in one log line at ERROR,
     * with the class names of the failure and without the failure itself.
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
            .contains(IllegalArgumentException.class.getName())
            .doesNotContain(MARKER);
        assertThat(line.getThrown())
            .as("no exception object is handed to the logger (DEC-0051)")
            .isNull();
    }

    /** The line's text and its parameters, which is all a log line carries out. */
    private static String formatted(LogRecord line) {
        Object[] parameters = line.getParameters();
        return line.getMessage() + " "
            + (parameters == null ? "" : java.util.Arrays.toString(parameters));
    }
}
