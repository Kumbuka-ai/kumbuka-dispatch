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
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every call form the catalogue names, called end to end over REST against a
 * running service and database, is answered by the surface for that call: a
 * success, or a refusal in the surface's envelope that names the call as the
 * one attempted. Never the framework's not-found or method-not-allowed, nor
 * the surface's refusal of a verb the address does not carry, which would
 * mean the form is named and no route reaches its call.
 *
 * <p>The thirty-five forms are written in {@link WireCatalogue}, from the
 * catalogue of REA-0010 step 5 and the forms of ADR-0039, and never read from
 * the declaration or the routes this class checks. Each is called at a task,
 * an instance or a selector this class plants, with the arguments a complete
 * call carries, as the probing member holding both realm roles, so that no
 * form is answered for a missing argument or a missing permission alone.
 *
 * <p>The forms were read from {@code verb-surface.tsv} before the store line;
 * this class writes them itself, so that its expectation stands beside the
 * statement it checks.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class SurfaceConformanceIT {

    @Inject TestIdentityAssociation identity;

    private WireStore.Staged staged;

    @BeforeEach
    void stage() {
        staged = WireStore.stage(identity, "conformance");
    }

    @Test
    void every_call_form_of_the_catalogue_is_answered_by_the_surface_for_its_call() {
        List<String> unanswered = new ArrayList<>();
        for (WireCatalogue.Call form : WireCatalogue.CALLS) {
            Response answer = WireRest.call(form, staged.place());
            if (!answeredFor(form, answer)) {
                unanswered.add(form.form() + " -> " + answer.statusCode() + " "
                    + answer.asString());
            }
        }
        assertThat(unanswered)
            .as("a form the catalogue names and no route answers for its call is a call no "
                + "REST caller can make")
            .isEmpty();
    }

    @Test
    void the_catalogue_names_thirty_five_call_forms_each_once() {
        assertThat(WireCatalogue.CALLS).extracting(WireCatalogue.Call::form)
            .as("thirty-five forms, no two the same route")
            .hasSize(35)
            .doesNotHaveDuplicates();
    }

    /**
     * Whether the surface answered the call itself: a success, or a refusal
     * in the envelope whose {@code data.attempted} is the call's REST name.
     */
    private static boolean answeredFor(WireCatalogue.Call form, Response answer) {
        if (answer.statusCode() >= 500) {
            return false;
        }
        if (answer.statusCode() < 300) {
            return true;
        }
        if (!ContentType.JSON.matches(String.valueOf(answer.getContentType()))) {
            return false;
        }
        Map<String, Object> body = answer.jsonPath().getMap("$");
        return body.get("reason") != null
            && ("probe-" + form.verb()).equals(answer.jsonPath().getString("data.attempted"));
    }
}
