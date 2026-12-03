/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static ai.kumbuka.dispatch.domain.MatrixSituations.C;
import static ai.kumbuka.dispatch.domain.MatrixSituations.D;
import static ai.kumbuka.dispatch.domain.MatrixSituations.H;
import static ai.kumbuka.dispatch.domain.MatrixSituations.K;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every row of the transition table, for every situation of a task and every
 * relation of a caller to it: whether the kernel offers the call to that
 * caller there, as the catalogue prescribes.
 *
 * <h2>Where the expectation comes from</h2>
 *
 * {@link #MATRIX} is written out, cell by cell, from the catalogue
 * "Transitions of a task" of REA-0010 -- its fifteen transitions, the states
 * {@code draft}, {@code open}, {@code active}, {@code on_hold} (for a
 * dependency, something external or a question, and parked after the third
 * lapse), {@code delivered} and {@code closed}, and the one permission each
 * transition needs -- and from the holding (TAR-0004 2.5, D27): the holder's
 * calls ({@code release}, {@code defer}, {@code renew}, {@code ask}, {@code
 * hold}, {@code resume}, {@code deliver}, {@code fail}) need, beside {@code
 * task.execute}, the caller to hold the task. It is NOT read from {@link
 * TaskCall} or computed from any rule: a test that derives its expectation
 * with the same case distinction as the code stays green under a misreading
 * the two share. Every cell is a literal.
 *
 * <h2>The situations</h2>
 *
 * Eleven, covering every state a reader is told and every attribute a
 * transition's condition reads, each built from the rows the store holds and
 * derived by {@link EffectiveState} ({@link MatrixSituations}): {@code draft};
 * {@code open}; {@code deferred} (open, before the instant a {@code defer}
 * named); {@code active} (H's lease runs); {@code lapsed} (stored active, H's
 * lease ended -- open, without a holder); {@code asked}, {@code waiting},
 * {@code blocked} (on hold for a question, a dependency, something external;
 * H holds); {@code parked} (stored active, the third lapse -- on hold for
 * something external, parked, without a holder); {@code delivered} (H
 * delivered and holds on, D27); {@code closed}. {@link #READS_AS} writes what
 * each reads as, so that a situation the derivation does not make is seen
 * before a cell is judged on it.
 *
 * <h2>The callers</h2>
 *
 * C, the commissioner (the console's permissions of the calls on a task:
 * {@code task.commission}, {@code task.decide}, {@code task.confirm}, {@code
 * task.withdraw}). H, the executor that holds or held the task ({@code
 * task.execute}). K, another executor, that never held it. D, H's identity
 * holding both sets of permissions: the person who works alone, who holds the
 * task where H does and delivers and accepts as any other does (D13).
 *
 * <h2>The cells</h2>
 *
 * {@code ok}: the kernel offers the call to the caller in {@code next}. {@code
 * -}: it does not. Whether an offered call succeeds and an unoffered one is
 * refused, for the state or the caller's entitlement, against the running
 * database, is {@link TaskLifecycleIT}'s. Each row is offered to some caller in
 * at least one situation and withheld from each caller in at least one.
 */
class TransitionMatrixTest {

    /** The expected offer per transition, situation and caller. Literal; see the class note. */
    static final String MATRIX = """
        send     | draft     | ok | -  | -  | ok
        send     | open      | -  | -  | -  | -
        send     | deferred  | -  | -  | -  | -
        send     | active    | -  | -  | -  | -
        send     | lapsed    | -  | -  | -  | -
        send     | asked     | -  | -  | -  | -
        send     | waiting   | -  | -  | -  | -
        send     | blocked   | -  | -  | -  | -
        send     | parked    | -  | -  | -  | -
        send     | delivered | -  | -  | -  | -
        send     | closed    | -  | -  | -  | -
        claim    | draft     | -  | -  | -  | -
        claim    | open      | -  | ok | ok | ok
        claim    | deferred  | -  | -  | -  | -
        claim    | active    | -  | -  | -  | -
        claim    | lapsed    | -  | ok | ok | ok
        claim    | asked     | -  | -  | -  | -
        claim    | waiting   | -  | -  | -  | -
        claim    | blocked   | -  | -  | -  | -
        claim    | parked    | -  | -  | -  | -
        claim    | delivered | -  | -  | -  | -
        claim    | closed    | -  | -  | -  | -
        release  | draft     | -  | -  | -  | -
        release  | open      | -  | -  | -  | -
        release  | deferred  | -  | -  | -  | -
        release  | active    | -  | ok | -  | ok
        release  | lapsed    | -  | -  | -  | -
        release  | asked     | -  | -  | -  | -
        release  | waiting   | -  | -  | -  | -
        release  | blocked   | -  | -  | -  | -
        release  | parked    | -  | -  | -  | -
        release  | delivered | -  | -  | -  | -
        release  | closed    | -  | -  | -  | -
        defer    | draft     | -  | -  | -  | -
        defer    | open      | -  | -  | -  | -
        defer    | deferred  | -  | -  | -  | -
        defer    | active    | -  | ok | -  | ok
        defer    | lapsed    | -  | -  | -  | -
        defer    | asked     | -  | -  | -  | -
        defer    | waiting   | -  | -  | -  | -
        defer    | blocked   | -  | -  | -  | -
        defer    | parked    | -  | -  | -  | -
        defer    | delivered | -  | -  | -  | -
        defer    | closed    | -  | -  | -  | -
        renew    | draft     | -  | -  | -  | -
        renew    | open      | -  | -  | -  | -
        renew    | deferred  | -  | -  | -  | -
        renew    | active    | -  | ok | -  | ok
        renew    | lapsed    | -  | -  | -  | -
        renew    | asked     | -  | -  | -  | -
        renew    | waiting   | -  | -  | -  | -
        renew    | blocked   | -  | -  | -  | -
        renew    | parked    | -  | -  | -  | -
        renew    | delivered | -  | -  | -  | -
        renew    | closed    | -  | -  | -  | -
        ask      | draft     | -  | -  | -  | -
        ask      | open      | -  | -  | -  | -
        ask      | deferred  | -  | -  | -  | -
        ask      | active    | -  | ok | -  | ok
        ask      | lapsed    | -  | -  | -  | -
        ask      | asked     | -  | -  | -  | -
        ask      | waiting   | -  | -  | -  | -
        ask      | blocked   | -  | -  | -  | -
        ask      | parked    | -  | -  | -  | -
        ask      | delivered | -  | -  | -  | -
        ask      | closed    | -  | -  | -  | -
        answer   | draft     | -  | -  | -  | -
        answer   | open      | -  | -  | -  | -
        answer   | deferred  | -  | -  | -  | -
        answer   | active    | -  | -  | -  | -
        answer   | lapsed    | -  | -  | -  | -
        answer   | asked     | ok | -  | -  | ok
        answer   | waiting   | -  | -  | -  | -
        answer   | blocked   | -  | -  | -  | -
        answer   | parked    | -  | -  | -  | -
        answer   | delivered | -  | -  | -  | -
        answer   | closed    | -  | -  | -  | -
        hold     | draft     | -  | -  | -  | -
        hold     | open      | -  | -  | -  | -
        hold     | deferred  | -  | -  | -  | -
        hold     | active    | -  | ok | -  | ok
        hold     | lapsed    | -  | -  | -  | -
        hold     | asked     | -  | -  | -  | -
        hold     | waiting   | -  | -  | -  | -
        hold     | blocked   | -  | -  | -  | -
        hold     | parked    | -  | -  | -  | -
        hold     | delivered | -  | -  | -  | -
        hold     | closed    | -  | -  | -  | -
        resume   | draft     | -  | -  | -  | -
        resume   | open      | -  | -  | -  | -
        resume   | deferred  | -  | -  | -  | -
        resume   | active    | -  | -  | -  | -
        resume   | lapsed    | -  | -  | -  | -
        resume   | asked     | -  | -  | -  | -
        resume   | waiting   | -  | ok | -  | ok
        resume   | blocked   | -  | ok | -  | ok
        resume   | parked    | -  | ok | -  | ok
        resume   | delivered | -  | -  | -  | -
        resume   | closed    | -  | -  | -  | -
        deliver  | draft     | -  | -  | -  | -
        deliver  | open      | -  | -  | -  | -
        deliver  | deferred  | -  | -  | -  | -
        deliver  | active    | -  | ok | -  | ok
        deliver  | lapsed    | -  | -  | -  | -
        deliver  | asked     | -  | -  | -  | -
        deliver  | waiting   | -  | -  | -  | -
        deliver  | blocked   | -  | -  | -  | -
        deliver  | parked    | -  | -  | -  | -
        deliver  | delivered | -  | -  | -  | -
        deliver  | closed    | -  | -  | -  | -
        rework   | draft     | -  | -  | -  | -
        rework   | open      | -  | -  | -  | -
        rework   | deferred  | -  | -  | -  | -
        rework   | active    | -  | -  | -  | -
        rework   | lapsed    | -  | -  | -  | -
        rework   | asked     | -  | -  | -  | -
        rework   | waiting   | -  | -  | -  | -
        rework   | blocked   | -  | -  | -  | -
        rework   | parked    | -  | -  | -  | -
        rework   | delivered | ok | -  | -  | ok
        rework   | closed    | -  | -  | -  | -
        accept   | draft     | -  | -  | -  | -
        accept   | open      | -  | -  | -  | -
        accept   | deferred  | -  | -  | -  | -
        accept   | active    | -  | -  | -  | -
        accept   | lapsed    | -  | -  | -  | -
        accept   | asked     | -  | -  | -  | -
        accept   | waiting   | -  | -  | -  | -
        accept   | blocked   | -  | -  | -  | -
        accept   | parked    | -  | -  | -  | -
        accept   | delivered | ok | -  | -  | ok
        accept   | closed    | -  | -  | -  | -
        reject   | draft     | -  | -  | -  | -
        reject   | open      | -  | ok | ok | ok
        reject   | deferred  | -  | ok | ok | ok
        reject   | active    | -  | -  | -  | -
        reject   | lapsed    | -  | ok | ok | ok
        reject   | asked     | -  | -  | -  | -
        reject   | waiting   | -  | -  | -  | -
        reject   | blocked   | -  | -  | -  | -
        reject   | parked    | -  | -  | -  | -
        reject   | delivered | -  | -  | -  | -
        reject   | closed    | -  | -  | -  | -
        fail     | draft     | -  | -  | -  | -
        fail     | open      | -  | -  | -  | -
        fail     | deferred  | -  | -  | -  | -
        fail     | active    | -  | ok | -  | ok
        fail     | lapsed    | -  | -  | -  | -
        fail     | asked     | -  | ok | -  | ok
        fail     | waiting   | -  | ok | -  | ok
        fail     | blocked   | -  | ok | -  | ok
        fail     | parked    | -  | -  | -  | -
        fail     | delivered | -  | -  | -  | -
        fail     | closed    | -  | -  | -  | -
        withdraw | draft     | -  | -  | -  | -
        withdraw | open      | ok | -  | -  | ok
        withdraw | deferred  | ok | -  | -  | ok
        withdraw | active    | ok | -  | -  | ok
        withdraw | lapsed    | ok | -  | -  | ok
        withdraw | asked     | ok | -  | -  | ok
        withdraw | waiting   | ok | -  | -  | ok
        withdraw | blocked   | ok | -  | -  | ok
        withdraw | parked    | ok | -  | -  | ok
        withdraw | delivered | ok | -  | -  | ok
        withdraw | closed    | -  | -  | -  | -
        """;

    /** The state each situation reads as, at the instant of the check. Literal. */
    static final Map<String, String> READS_AS = Map.ofEntries(
        Map.entry("draft", "draft"), Map.entry("open", "open"), Map.entry("deferred", "open"),
        Map.entry("active", "active"), Map.entry("lapsed", "open"),
        Map.entry("asked", "on_hold question"), Map.entry("waiting", "on_hold dependency"),
        Map.entry("blocked", "on_hold external"), Map.entry("parked", "on_hold external parked"),
        Map.entry("delivered", "delivered"), Map.entry("closed", "closed"));

    private static final String CELL = "\\|";
    private static final String OFFERED = "ok";

    @Test
    void every_situation_reads_as_the_state_it_stands_for() {
        for (String situation : MatrixSituations.SITUATIONS) {
            EffectiveState state = MatrixSituations.state(situation);
            String read = state.state() + (state.holdReason() == null ? "" : " "
                + state.holdReason()) + (state.parked() ? " parked" : "");
            assertThat(read).as(situation).isEqualTo(READS_AS.get(situation));
        }
    }

    @Test
    void every_row_decides_as_the_catalogue_prescribes_for_every_relation() {
        List<String> wrong = new ArrayList<>();
        int cells = 0;
        for (String line : MATRIX.strip().split("\n")) {
            String[] cell = line.split(CELL);
            String transition = cell[0].strip();
            String situation = cell[1].strip();
            Map<Actor, String> expected = new LinkedHashMap<>();
            expected.put(C, cell[2].strip());
            expected.put(H, cell[3].strip());
            expected.put(K, cell[4].strip());
            expected.put(D, cell[5].strip());
            for (Map.Entry<Actor, String> e : expected.entrySet()) {
                cells++;
                boolean offered = MatrixSituations.offered(situation, e.getKey())
                    .contains(transition);
                if (offered != OFFERED.equals(e.getValue())) {
                    wrong.add(transition + " in " + situation + " to " + name(e.getKey())
                        + ": expected " + e.getValue() + ", offered " + offered);
                }
            }
        }
        assertThat(cells)
            .as("fifteen transitions, eleven situations, four callers")
            .isEqualTo(15 * 11 * 4);
        assertThat(wrong)
            .as("a cell where the kernel offers other than the catalogue and the holding "
                + "prescribe")
            .isEmpty();
    }

    @Test
    void every_row_is_permitted_somewhere_and_refused_somewhere() {
        for (String transition : MatrixSituations.TRANSITIONS) {
            List<String> lines = MATRIX.strip().lines()
                .filter(l -> l.split(CELL)[0].strip().equals(transition))
                .toList();
            assertThat(lines).as("the matrix has a block for %s", transition).hasSize(11);
            assertThat(lines).as("%s is offered in some situation", transition)
                .anyMatch(l -> l.contains(OFFERED));
            for (int column = 2; column <= 5; column++) {
                int c = column;
                assertThat(lines).as("%s is withheld from caller column %d somewhere",
                        transition, c)
                    .anyMatch(l -> !l.split(CELL)[c].strip().equals(OFFERED));
            }
        }
    }

    private static String name(Actor caller) {
        if (caller == C) {
            return "C";
        }
        if (caller == H) {
            return "H";
        }
        return caller == K ? "K" : "D";
    }
}
