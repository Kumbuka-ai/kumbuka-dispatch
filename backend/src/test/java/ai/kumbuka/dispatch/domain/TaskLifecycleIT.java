/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.surface.InstanceWire;
import ai.kumbuka.dispatch.surface.MatrixWire;
import ai.kumbuka.dispatch.surface.MatrixWire.Caller;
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
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Against a running database under the service role, on the assistant
 * surface: over every situation of the transition table, every transition
 * the answer of a read names in {@code next} to a caller succeeds, and every
 * transition it does not name is refused for the state or for the caller's
 * entitlement; and a call that breaks two checks is refused by the earlier
 * one.
 *
 * <p>The fifteen transitions and the eleven situations are those of {@link
 * TransitionMatrixTest}, the catalogue "Transitions of a task" of the catalogue of calls.
 * Each situation is reached through the calls that lead there ({@link
 * MatrixWire#situation}); the callers are the commissioner C, the executor H
 * that holds or held the task, another executor K, and D, an identity holding
 * both realm roles, for which the task is staged with D as its holder. Each
 * attempt presents what a well-formed request presents -- the holder's
 * receipt, the token of the caller's own read, a payload the form takes -- so
 * a refusal about the request rather than the situation shows up as a
 * failure here. A refused attempt writes nothing, so the attempts that are
 * refused share a staged task; after one that succeeded the next attempt gets
 * a fresh one.
 *
 * <p>The refusals of the state and of the entitlement, as the shared code
 * table names them: {@code TRANSITION_REFUSED}, {@code DEFERRAL_PENDING},
 * {@code CLAIM_ABSENT}, {@code CLAIM_HELD} and {@code ROLE_INSUFFICIENT}. The
 * closing of a closed task with the outcome it closed with, admitted as a
 * no-op by the old kernel, has no subject in the catalogue: a closed task
 * takes no transition.
 *
 * <p>The order of the checks, pair by pair in {@link
 * #a_call_that_breaks_two_checks_is_refused_by_the_earlier_one}, is written
 * from the order the check-order statement names (state, condition,
 * relation, proof, payload) and from C1.3 and the permission rule for the
 * permission, which the surface checks before the call is made and so
 * before any of them. One pair stays out of it, named here as an open
 * question: the holder's calls and {@code claim} name the identity that holds
 * a task before its state, so another executor's {@code renew} of a
 * delivered task is refused as {@code CLAIM_HELD} where the order would name
 * the state ({@code TaskJudgementIT
 * #a_delivered_task_takes_no_call_of_its_holder_no_answer_and_no_claim} holds
 * the kernel's answer for {@code claim}).
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class TaskLifecycleIT {

    /** The refusals that say "not in this state" or "not this caller". */
    static final Set<String> STATE_OR_ENTITLEMENT = Set.of("TRANSITION_REFUSED",
        "DEFERRAL_PENDING", "CLAIM_ABSENT", "CLAIM_HELD", "ROLE_INSUFFICIENT");

    /** What each staged situation reads as on the wire: its state and its hold reason. Literal. */
    static final Map<String, String> READS_AS = Map.ofEntries(
        Map.entry("draft", "draft"), Map.entry("open", "open"), Map.entry("deferred", "open"),
        Map.entry("active", "active"), Map.entry("lapsed", "open"),
        Map.entry("asked", "on_hold question"), Map.entry("waiting", "on_hold dependency"),
        Map.entry("blocked", "on_hold external"), Map.entry("parked", "on_hold external"),
        Map.entry("delivered", "delivered"), Map.entry("closed", "closed"));

    private static final String STALE = "2001-01-01T00:00:00Z";
    private static final String WRONG_RECEIPT = "zz-another-receipt";
    private static final String REASON = "reason";

    @Inject TestIdentityAssociation identity;

    private String[] instance;

    @BeforeEach
    void stage() {
        MatrixWire.stage();
        instance = MatrixWire.instance(identity, "lifecycle");
    }

    @Test
    void every_listed_call_succeeds_and_every_other_is_refused_for_state_or_entitlement() {
        List<String> wrong = new ArrayList<>();
        int attempts = 0;
        for (String situation : MatrixSituations.SITUATIONS) {
            for (Caller caller : Caller.values()) {
                attempts += attempt(situation, caller, wrong);
            }
        }
        assertThat(attempts).isEqualTo(15 * 11 * 4);
        assertThat(wrong)
            .as("next must be the list of calls that succeed: one that fails is a list that "
                + "misleads, and one that succeeds unlisted is a call nobody was told of")
            .isEmpty();
    }

    @Test
    void a_call_that_breaks_two_checks_is_refused_by_the_earlier_one() {
        List<String> expected = new ArrayList<>();
        List<String> answered = new ArrayList<>();
        pair(expected, answered, "the permission before the state: withdraw of a closed task "
            + "by an executor", "ROLE_INSUFFICIENT",
            refusal("closed", Caller.H, "withdraw", null, null));
        pair(expected, answered, "the state before the proof: withdraw of a closed task under "
            + "a stale token", "TRANSITION_REFUSED",
            refusal("closed", Caller.C, "withdraw", null, STALE));
        pair(expected, answered, "the condition before the relation: resume of a task on hold "
            + "for a question by another executor", "TRANSITION_REFUSED",
            refusal("asked", Caller.K, "resume", null, null));
        pair(expected, answered, "the condition before the proof: answer of a task on hold for "
            + "a dependency under a stale token", "TRANSITION_REFUSED",
            refusal("waiting", Caller.C, "answer", null, STALE));
        pair(expected, answered, "the relation before the proof: release by another executor "
            + "with a wrong receipt", "CLAIM_HELD",
            refusal("active", Caller.K, "release", WRONG_RECEIPT, null));
        pair(expected, answered, "the receipt before the token: renew by the holder with a "
            + "wrong receipt under a stale token", "RECEIPT_WRONG",
            refusal("active", Caller.H, "renew", WRONG_RECEIPT, STALE));
        pair(expected, answered, "the token before the payload: deliver of an outcome the "
            + "activity does not declare under a stale token", "CONFLICT_TOKEN_STALE",
            undeclaredOutcome(STALE));

        assertThat(answered).as("each pair is refused by the earlier check")
            .containsExactlyElementsOf(expected);
        assertThat(undeclaredOutcome(null))
            .as("and the later check refuses on its own: the payload under the current token")
            .isNotEqualTo("CONFLICT_TOKEN_STALE");
    }

    private static void pair(List<String> expected, List<String> answered, String what,
                             String earlier, String reason) {
        expected.add(what + ": " + earlier);
        answered.add(what + ": " + reason);
    }

    // -----------------------------------------------------------------------

    /**
     * Every transition, by one caller, in one situation: a listed one on a
     * task of its own, the unlisted ones on a task they share until one of
     * them is taken. Answers the number of attempts.
     */
    private int attempt(String situation, Caller caller, List<String> wrong) {
        Caller holder = caller == Caller.D ? Caller.D : Caller.H;
        MatrixWire.Staged staged = MatrixWire.situation(identity, instance, situation, holder);
        caller.act(identity);
        Map<String, Object> read = MatrixWire.read(staged.task());
        String state = readAs(read);
        if (!READS_AS.get(situation).equals(state)) {
            wrong.add(situation + " is reached and reads as " + state);
        }
        List<String> listed = MatrixWire.next(read);
        int attempts = 0;
        for (String transition : MatrixSituations.TRANSITIONS) {
            attempts++;
            boolean open = listed.contains(transition);
            if (open || read == null) {
                staged = MatrixWire.situation(identity, instance, situation, holder);
                caller.act(identity);
                read = MatrixWire.read(staged.task());
            }
            Response made = MatrixWire.make(transition, MatrixWire.wellFormed(transition, staged,
                InstanceWire.token(read)));
            String where = transition + " in " + situation + " by " + caller;
            boolean refused = Boolean.TRUE.equals(made.jsonPath().get("result.isError"));
            String reason = refused ? made.jsonPath().getString("result.structuredContent.reason")
                : "taken";
            if (open && refused) {
                wrong.add(where + " is listed as open and was refused: " + reason);
            }
            if (!open && !(refused && STATE_OR_ENTITLEMENT.contains(reason))) {
                wrong.add(where + " is not listed and ended: " + reason);
            }
            read = refused ? read : null;
        }
        return attempts;
    }

    /** The code of one call made on a task staged with H as its holder. */
    private String refusal(String situation, Caller caller, String transition,
                           String receipt, String token) {
        MatrixWire.Staged staged = MatrixWire.situation(identity, instance, situation, Caller.H);
        caller.act(identity);
        String current = InstanceWire.token(MatrixWire.read(staged.task()));
        Map<String, Object> arguments = MatrixWire.wellFormed(transition,
            receipt == null ? staged : new MatrixWire.Staged(staged.task(), receipt),
            token == null ? current : token);
        return reason(MatrixWire.make(transition, arguments));
    }

    /** The code of a delivery by the holder of an outcome its activity does not declare. */
    private String undeclaredOutcome(String token) {
        MatrixWire.Staged staged = MatrixWire.situation(identity, instance, "active", Caller.H);
        Caller.H.act(identity);
        String current = InstanceWire.token(MatrixWire.read(staged.task()));
        Map<String, Object> arguments = MatrixWire.wellFormed("deliver", staged,
            token == null ? current : token);
        arguments.put(InstanceWire.FIELDS, Map.of("text", "the return", "outcome",
            "zz-undeclared-outcome"));
        return reason(MatrixWire.make("deliver", arguments));
    }

    private static String reason(Response made) {
        return String.valueOf(InstanceWire.refusal(made).get(REASON));
    }

    @SuppressWarnings("unchecked")
    private static String readAs(Map<String, Object> read) {
        Map<String, Object> fields = (Map<String, Object>) read.get(InstanceWire.FIELDS);
        Object holdReason = fields.get("hold_reason");
        return fields.get(InstanceWire.STATE) + (holdReason == null ? "" : " " + holdReason);
    }
}
