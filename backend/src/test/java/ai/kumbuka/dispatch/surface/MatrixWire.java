/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import ai.kumbuka.dispatch.platform.PlatformFixture;
import io.quarkus.test.security.TestIdentityAssociation;
import io.restassured.response.Response;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What the integration tests of the transitions of a task on the wire share:
 * the callers that take part, a task staged through the calls of the
 * assistant surface into each situation of the transition table, and the one
 * well-formed call of each transition.
 *
 * <p>Every expectation stays with the test that uses this. Here stands how a
 * situation is reached -- by the calls a caller makes, and a lapse by the end
 * of a lease written into the past by the administrator, as the clock would
 * let it run out -- and what a well-formed call of a transition carries: the
 * task's address, the holder's receipt, the token of the caller's last read,
 * and a payload the form takes.
 */
public final class MatrixWire {

    /** The callers, each a member of the probing tenant under its realm roles. */
    public enum Caller {
        /** The commissioner: the console's realm role. */
        C,
        /** The executor that holds or held the task. */
        H,
        /** Another executor, that never held it. */
        K,
        /** An identity holding both roles: it holds the tasks staged for it. */
        D;

        /** Calls as this caller from now on. */
        public void act(TestIdentityAssociation identity) {
            switch (this) {
                case C -> SurfaceFixture.asConsole(identity);
                case H -> SurfaceFixture.asExecutor(identity);
                case K -> SurfaceFixture.asOtherExecutor(identity);
                case D -> SurfaceFixture.asBoth(identity);
            }
        }
    }

    /**
     * A task staged into a situation.
     *
     * @param task    its complete address
     * @param receipt the holder's youngest receipt; a receipt of nobody where
     *                nobody ever claimed it
     */
    public record Staged(String task, String receipt) {
    }

    /** The prefix every tool carries. */
    public static final String PREFIX = "dispatch_";

    /** The receipt a well-formed call presents where nobody ever claimed the task. */
    public static final String NOBODY_S_RECEIPT = "zz-a-receipt-of-nobody";

    private static final String RECEIPT = "receipt";
    private static final String FIELDS = InstanceWire.FIELDS;
    private static final String REMARK = "remark";
    private static final String CLAIM = PREFIX + "claim";

    private MatrixWire() {
    }

    /** Grants the directory read and makes the callers members of the probing tenant. */
    public static void stage() {
        ReadWire.stage();
    }

    /** A planted selector and a running instance of it, started by the commissioner. */
    public static String[] instance(TestIdentityAssociation identity, String prefix) {
        Caller.C.act(identity);
        String selector = ReadWire.plant(prefix);
        String instance = String.valueOf(ReadWire.started(selector,
            Map.of("title", "an instance")).get(InstanceWire.ADDRESS));
        return new String[] {selector, instance};
    }

    /**
     * A task of the activity {@code review}, staged into a situation of the
     * transition table by the calls that lead there: the commissioner
     * creates, sends and withdraws, the holder claims, defers, asks, holds and
     * delivers, and a lapse is a lease end written into the past.
     *
     * @param holder the caller that claims the task where the situation has a holder
     */
    public static Staged situation(TestIdentityAssociation identity, String[] instance,
                                   String situation, Caller holder) {
        Caller.C.act(identity);
        Map<String, Object> draft = ReadWire.drafted(instance[0], instance[1],
            Map.of("title", "a task in " + situation));
        String task = String.valueOf(draft.get(InstanceWire.ADDRESS));
        if ("draft".equals(situation)) {
            return new Staged(task, NOBODY_S_RECEIPT);
        }
        Map<String, Object> sent = call(PREFIX + "send", on(task, draft, Map.of()));
        if ("open".equals(situation)) {
            return new Staged(task, NOBODY_S_RECEIPT);
        }
        if ("closed".equals(situation)) {
            call(PREFIX + "withdraw", on(task, sent, Map.of()));
            return new Staged(task, NOBODY_S_RECEIPT);
        }
        holder.act(identity);
        Map<String, Object> claimed = call(CLAIM, Map.of(InstanceWire.ADDRESS, task));
        String receipt = String.valueOf(claimed.get(RECEIPT));
        Map<String, Object> held = withReceipt(receipt);
        switch (situation) {
            case "active" -> {
                // the claim leads there
            }
            case "deferred" -> call(PREFIX + "defer", on(task, claimed, Map.of(RECEIPT, receipt,
                FIELDS, Map.of("not_before", Instant.now().plus(1, ChronoUnit.DAYS).toString()))));
            case "lapsed" -> lapse(task);
            case "parked" -> {
                lapse(task);
                call(CLAIM, Map.of(InstanceWire.ADDRESS, task));
                lapse(task);
                receipt = String.valueOf(call(CLAIM, Map.of(InstanceWire.ADDRESS, task))
                    .get(RECEIPT));
                lapse(task);
            }
            case "asked" -> call(PREFIX + "ask", on(task, claimed, payload("ask", held)));
            case "waiting" -> call(PREFIX + "hold", on(task, claimed, withFields(receipt,
                Map.of("reason", "dependency"))));
            case "blocked" -> call(PREFIX + "hold", on(task, claimed, withFields(receipt,
                Map.of("reason", "external"))));
            case "delivered" -> call(PREFIX + "deliver", on(task, claimed, payload("deliver",
                held)));
            default -> throw new IllegalArgumentException("no such situation: " + situation);
        }
        return new Staged(task, receipt);
    }

    /**
     * The arguments of one well-formed call of a transition on a staged task:
     * its address, the holder's receipt where the call takes one, the token
     * given where the call is fenced by one -- every transition but {@code
     * claim} and {@code release} (DEC-0041 C1) -- and a payload the form takes.
     */
    public static Map<String, Object> wellFormed(String transition, Staged staged,
                                                 String token) {
        Map<String, Object> arguments = new LinkedHashMap<>(payload(transition,
            withReceipt(staged.receipt())));
        arguments.put(InstanceWire.ADDRESS, staged.task());
        if (!List.of("claim", "release").contains(transition)) {
            arguments.put(InstanceWire.TOKEN, token);
        }
        return arguments;
    }

    /** One tool call on the assistant surface, as the current caller, answered or refused. */
    public static Response make(String transition, Map<String, Object> arguments) {
        return InstanceWire.mcp(PREFIX + transition, arguments);
    }

    /** The read of a task by the current caller: its token and the calls open to it. */
    public static Map<String, Object> read(String task) {
        return call(PREFIX + "read", Map.of(InstanceWire.ADDRESS, task));
    }

    /** The calls {@code next} of an answer names, without their prefix. */
    public static List<String> next(Map<String, Object> answer) {
        return ReadWire.steps(answer).stream().map(call -> call.substring(PREFIX.length()))
            .toList();
    }

    /** Lets every lease of the task run out, as the clock would: its end a minute ago. */
    public static void lapse(String task) {
        PlatformFixture.run("UPDATE dispatch.lease SET expires_at = now() - interval '1 minute' "
            + "WHERE holding_id IN (SELECT id FROM dispatch.holding WHERE task_id = "
            + TaskWire.taskId(task) + ")");
    }

    /** The payload of a transition the form takes, beside the receipt given. */
    private static Map<String, Object> payload(String transition, Map<String, Object> held) {
        String receipt = String.valueOf(held.get(RECEIPT));
        return switch (transition) {
            case "release", "renew", "resume" -> held;
            case "defer" -> withFields(receipt, Map.of("not_before",
                Instant.now().plus(1, ChronoUnit.HOURS).toString()));
            case "ask" -> withFields(receipt, Map.of("questions", List.of(Map.of("id", "q1",
                "text", "Which one?", "selection", "none", "required", true))));
            case "hold" -> withFields(receipt, Map.of("reason", "dependency"));
            case "deliver" -> withFields(receipt, Map.of("text", "the return"));
            case "fail" -> withFields(receipt, Map.of(REMARK, "it broke"));
            case "answer" -> Map.of(FIELDS, Map.of("outcome", "declined"));
            case "rework" -> Map.of(FIELDS, Map.of(REMARK, "once more"));
            case "reject" -> Map.of(FIELDS, Map.of(REMARK, "not ours"));
            default -> Map.of();
        };
    }

    private static Map<String, Object> withReceipt(String receipt) {
        return Map.of(RECEIPT, receipt);
    }

    private static Map<String, Object> withFields(String receipt, Map<String, Object> fields) {
        return Map.of(RECEIPT, receipt, FIELDS, fields);
    }

    /** The arguments of a call on a task: its address, the token of the answer given, the rest. */
    private static Map<String, Object> on(String task, Map<String, Object> answer,
                                          Map<String, Object> rest) {
        Map<String, Object> arguments = new LinkedHashMap<>(rest);
        arguments.put(InstanceWire.ADDRESS, task);
        arguments.put(InstanceWire.TOKEN, answer.get(InstanceWire.TOKEN));
        return arguments;
    }

    private static Map<String, Object> call(String tool, Map<String, Object> arguments) {
        return InstanceWire.answer(InstanceWire.mcp(tool, arguments));
    }
}
