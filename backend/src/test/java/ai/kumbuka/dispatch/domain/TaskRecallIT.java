/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.surface.InstanceWire;
import ai.kumbuka.dispatch.surface.ReadWire;
import ai.kumbuka.dispatch.surface.SurfaceFixture;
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

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code recall} is offered on neither surface (REA-0010 step 5): it left the
 * verb surface with the fifth step of the dispatch wave and returns as an
 * intervention of a web surface in a later wave. The state {@code recalled}
 * stays in the store, and no call of this wave reaches it.
 *
 * <p>Held against a running database under the service role: {@code recall}
 * on an open task answers on REST and on the assistant surface exactly as a
 * call of an invented name answers on the same task, and in both cases the
 * task keeps its state, its conflict token and its trail; the tool list and
 * the declaration do not name it.
 *
 * <p>The class stood for fourteen tests of the recall of the old kernel. They
 * are gone or carried elsewhere:
 * <ul>
 *   <li>{@code an_open_task_never_taken_up_is_recalled_changed_and_sent_again},
 *       {@code recall_after_claim_and_release_is_refused}, {@code
 *       recall_after_claim_and_defer_is_refused_before_and_after_its_instant},
 *       {@code recall_after_a_lapsed_lease_is_refused}, {@code
 *       recall_of_a_root_with_a_task_under_it_is_refused_whatever_the_task_s_state},
 *       {@code a_child_never_taken_up_is_recalled_while_its_root_stays_open},
 *       {@code recall_of_a_task_that_is_not_open_is_refused_for_its_state},
 *       {@code recall_by_an_identity_without_the_commissioning_capacity_is_refused}
 *       and {@code recall_under_a_stale_token_is_refused}: gone, since the
 *       catalogue of REA-0010 has no recall; that it is not offered is
 *       {@link #recall_is_offered_on_neither_surface}.</li>
 *   <li>{@code the_first_take_up_is_stored_at_the_first_claim_and_never_changed}
 *       and {@code a_stock_task_without_the_instant_is_taken_up_where_its_traces_say_so}:
 *       gone, since the catalogue knows no first take-up as a lock on the
 *       commission; the commission is kept as sent from {@code send} on.</li>
 *   <li>{@code annotate_is_refused_in_open_delivered_and_closed_for_every_part}:
 *       carried by {@code AnnotateCallsIT.an_addendum_is_taken_while_the_work_runs_and_refused_in_open_delivered_and_closed},
 *       for a part the task has, and by {@code
 *       AnnotateCallsIT.a_stale_or_missing_token_and_a_text_the_task_lacks_are_refused_naming_their_path}
 *       for the parts it lacks.</li>
 *   <li>{@code the_refusal_names_recall_on_an_open_task_and_rework_on_a_delivered_one}:
 *       its delivered half carried by {@code
 *       AnnotateCallsIT.an_addendum_is_taken_while_the_work_runs_and_refused_in_open_delivered_and_closed},
 *       which holds that the refusal names {@code dispatch_rework}; its open
 *       half gone with the recall, an open task being refused for its
 *       state.</li>
 *   <li>{@code annotate_is_accepted_while_the_work_runs_active_and_on_hold}:
 *       carried by {@code
 *       AnnotateCallsIT.an_addendum_is_taken_while_the_work_runs_and_refused_in_open_delivered_and_closed}
 *       on hold and {@code
 *       AnnotateCallsIT.addenda_to_the_commission_and_to_a_criterion_are_read_by_type_and_suffix}
 *       while active.</li>
 * </ul>
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class TaskRecallIT {

    private static final String RECALL = "recall";

    /** A name no call of the catalogue carries, nor ever did. */
    private static final String INVENTED = "reconsider";

    private static final String TOOL = "dispatch_";
    private static final String CONFLICT_TOKEN = "conflict_token";

    @Inject TestIdentityAssociation identity;

    private String selector;
    private String instance;

    @BeforeEach
    void stage() {
        ReadWire.stage();
        SurfaceFixture.asConsole(identity);
        selector = ReadWire.plant(RECALL);
        instance = String.valueOf(ReadWire.started(selector, Map.of("title", "an instance"))
            .get(InstanceWire.ADDRESS));
    }

    @Test
    void recall_is_offered_on_neither_surface() {
        Map<String, Object> open = ReadWire.sent(selector, instance,
            Map.of("title", "open", "text", "the commission"));
        String address = String.valueOf(open.get(InstanceWire.ADDRESS));
        String token = InstanceWire.token(open);
        Map<String, Object> before = ReadWire.head(address);
        List<Object> trailBefore = trail();

        Response restRecall = InstanceWire.rest(address, RECALL, Map.of(), token);
        Response restInvented = InstanceWire.rest(address, INVENTED, Map.of(), token);
        assertThat(restRecall.statusCode())
            .as("REST answers recall with the status of a call it does not have")
            .isEqualTo(restInvented.statusCode())
            .isGreaterThanOrEqualTo(400);
        assertThat(restRecall.jsonPath().getString("reason"))
            .as("and with its reason").isEqualTo(restInvented.jsonPath().getString("reason"));
        assertThat(restRecall.jsonPath().getString("message"))
            .as("and its message").isEqualTo(restInvented.jsonPath().getString("message"));
        assertThat(restRecall.jsonPath().getMap("data"))
            .as("and its data").isEqualTo(restInvented.jsonPath().getMap("data"));

        Map<String, Object> arguments = Map.of(InstanceWire.ADDRESS, address, CONFLICT_TOKEN,
            token);
        Response mcpRecall = InstanceWire.mcp(TOOL + RECALL, arguments);
        Response mcpInvented = InstanceWire.mcp(TOOL + INVENTED, arguments);
        assertThat(mcpRecall.statusCode()).isEqualTo(mcpInvented.statusCode());
        assertThat(mcpRecall.jsonPath().getMap("error"))
            .as("the assistant surface answers dispatch_recall as a tool it does not have: "
                + "the same error, code, message and data")
            .isNotNull()
            .isEqualTo(mcpInvented.jsonPath().getMap("error"));
        assertThat(mcpRecall.jsonPath().getMap("result")).as("and no result").isNull();

        Map<String, Object> after = ReadWire.head(address);
        assertThat(ReadWire.fields(after).get(InstanceWire.STATE))
            .as("the task stays open").isEqualTo("open")
            .isEqualTo(ReadWire.fields(before).get(InstanceWire.STATE));
        assertThat(after.get(CONFLICT_TOKEN)).as("its token stays")
            .isEqualTo(before.get(CONFLICT_TOKEN));
        assertThat(trail()).as("and its trail gains no act").isEqualTo(trailBefore);

        assertThat(InstanceWire.rpc("tools/list", Map.of()).jsonPath()
                .getList("result.tools.name", String.class))
            .as("the tool list does not name it").doesNotContain(TOOL + RECALL)
            .contains(TOOL + "send");
        assertThat(given().get("/api/declaration").jsonPath()
                .getList("calls.rest_name", String.class))
            .as("nor does the declaration").doesNotContain(RECALL).contains("send");
    }

    /** The acts of the instance, as its trace reads them. */
    private List<Object> trail() {
        Object acts = InstanceWire.answer(InstanceWire.mcp(ReadWire.READ_TRACE,
            Map.of(InstanceWire.ADDRESS, instance))).get("objects");
        return List.copyOf((List<?>) acts);
    }
}
