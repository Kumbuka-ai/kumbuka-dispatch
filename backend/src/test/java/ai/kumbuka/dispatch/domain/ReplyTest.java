/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * A reply is held to the bundle it answers before anything is written: the
 * bindings the store leaves to the service (V5) -- an answer answers a
 * question of the youngest {@code ask} of its task, each once, and names
 * options of that question alone, each once -- and a declined answer carries
 * no entry (D25, D36). Every expectation is written here from the order and
 * the head of V5.
 */
class ReplyTest {

    private static final UUID SCOPE = UUID.fromString("00000000-0000-0000-0000-0000000000ef");
    private static final Reply.Offered YES = new Reply.Offered(11L, "yes");
    private static final Reply.Offered NO = new Reply.Offered(12L, "no");
    private static final Reply.Offered RED = new Reply.Offered(21L, "red");
    private static final Reply.Asked ONE = new Reply.Asked(1L, "q-one", 1,
        Question.Selection.ONE, true, false, List.of(YES, NO));
    private static final Reply.Asked MANY = new Reply.Asked(2L, "q-many", 2,
        Question.Selection.MANY, false, true, List.of(RED));
    private static final List<Reply.Asked> BUNDLE = List.of(ONE, MANY);

    @Test
    void a_reply_of_its_bundle_is_held_to_it_as_it_is() {
        Reply answered = new Reply(Reply.Outcome.ANSWERED, List.of(
            new Reply.Entry(ONE, List.of(YES), null), new Reply.Entry(MANY, List.of(RED), "why")));
        Reply declined = new Reply(Reply.Outcome.DECLINED, List.of());

        assertThat(answered.heldTo(BUNDLE)).isSameAs(answered);
        assertThat(declined.heldTo(BUNDLE)).isSameAs(declined);
        assertThat(List.of(Reply.Outcome.ANSWERED.wireName(), Reply.Outcome.DECLINED.wireName()))
            .as("as act.answer_outcome takes them").containsExactly("answered", "declined");
    }

    @Test
    void the_act_answer_carries_its_outcome_and_every_other_act_none() {
        Instance instance = Instance.started(SCOPE, 1L, 4L, 21L, "a title");
        Provenance provenance = new Provenance("cora", null, DispatchPermission.TASK_DECIDE,
            Provenance.Path.INTERFACE, null);
        Instant at = Instant.parse("2026-12-01T10:00:00Z");

        Act answer = Act.of(new Act.Place(instance, 3, at), Act.Kind.ANSWER, Act.State.ACTIVE,
            300L, provenance, null).answering(Reply.Outcome.DECLINED);
        Act ask = Act.of(new Act.Place(instance, 2, at), Act.Kind.ASK, Act.State.ON_HOLD, 300L,
            provenance, null).asking(true);

        assertThat(answer.answerOutcome()).contains("declined");
        assertThat(answer.refersToActId()).as("an answer refers to no act (M8)").isEmpty();
        assertThat(ask.answerOutcome()).isEmpty();
    }

    @Test
    void a_reply_beyond_its_bundle_is_a_defect_of_its_check_and_never_written() {
        Reply.Asked foreign = new Reply.Asked(9L, "q-elsewhere", 1, Question.Selection.NONE,
            false, true, List.of());
        List<Reply> beyond = List.of(
            new Reply(Reply.Outcome.DECLINED, List.of(new Reply.Entry(ONE, List.of(YES), null))),
            new Reply(Reply.Outcome.ANSWERED, List.of(new Reply.Entry(ONE, List.of(YES), null),
                new Reply.Entry(ONE, List.of(NO), null))),
            new Reply(Reply.Outcome.ANSWERED, List.of(new Reply.Entry(foreign, List.of(), "t"))),
            new Reply(Reply.Outcome.ANSWERED, List.of(new Reply.Entry(ONE, List.of(RED), null))),
            new Reply(Reply.Outcome.ANSWERED, List.of(new Reply.Entry(MANY, List.of(RED, RED),
                null))));

        for (Reply reply : beyond) {
            assertThatThrownBy(() -> reply.heldTo(BUNDLE)).as("%s", reply)
                .isInstanceOf(IllegalStateException.class);
        }
    }
}
