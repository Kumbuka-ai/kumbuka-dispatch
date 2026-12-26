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
import ai.kumbuka.dispatch.surface.TaskWire;
import io.quarkus.test.security.TestIdentityAssociation;
import io.restassured.response.Response;
import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;

import static io.restassured.RestAssured.given;

/**
 * The course the build tests of the deliveries a read offers its reader of
 * the added members share (REA-0029 D16 (5)), on the assistant surface: a
 * selector planted by {@link ReadWire#plant}, an instance of it, and tasks of
 * the activity {@code review} sent by the console, taken up by the executor,
 * delivered, sent back and accepted as a test asks. What the course leaves
 * behind is read as a caller reads it, on both surfaces.
 *
 * <p>Every expectation stays with the test that uses this.
 */
final class DeliveriesCourse {

    static final String AMOUNT = "amount";

    private static final String PREFIX = "dispatch_";
    private static final String RECEIPT = "receipt";
    private static final String TITLE = "title";

    /** The two reads of a task: on the assistant surface and on REST, by name. */
    static final Map<String, Function<String, Map<String, Object>>> READS = reads();

    private final TestIdentityAssociation identity;
    private final String selector;
    private final String instance;

    /** Plants a selector of the prefix given and starts an instance of it, as the console. */
    DeliveriesCourse(TestIdentityAssociation identity, String prefix) {
        this.identity = identity;
        this.selector = ReadWire.plant(prefix);
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        this.instance = address(ReadWire.started(selector, Map.of(TITLE, "an instance")));
    }

    /** A task of the activity review, sent and not taken up; its address. */
    String sent() {
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        return address(ReadWire.sent(selector, instance, Map.of(TITLE, "a task")));
    }

    /** A task of the activity review created as a draft; its address. */
    String draft() {
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        return address(ReadWire.drafted(selector, instance, Map.of(TITLE, "a draft")));
    }

    /**
     * A task created as a draft that names no activity, in an instance of a
     * selector of the prefix given whose version declares none, so {@code
     * create} takes none for it; its address.
     */
    static String draftWithoutActivity(TestIdentityAssociation identity, String prefix) {
        String name = TaskWire.plant(prefix).selector();
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        String instance = TaskWire.started(name);
        return address(InstanceWire.answer(InstanceWire.mcp(TaskWire.CREATE,
            TaskWire.create(name, instance, Map.of(TITLE, "a draft")))));
    }

    /**
     * A task sent, taken up and delivered with {@code amount} at 7, the
     * verdict red and the label approved, and sent back with {@code rework};
     * the answer of the rework.
     */
    Map<String, Object> reworked() {
        Map<String, Object> claimed = claimed();
        Map<String, Object> first = deliver(claimed, claimed.get(RECEIPT), "red", 7);
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        Map<String, Object> reworked = new LinkedHashMap<>(ReadWire.on(PREFIX + "rework", first,
            Map.of(InstanceWire.FIELDS, Map.of("remark", "once more"))));
        reworked.put(RECEIPT, claimed.get(RECEIPT));
        return reworked;
    }

    /**
     * A task delivered twice: first with {@code amount} at 7, the verdict red
     * and the label approved, sent back with {@code rework}; then with {@code
     * amount} at 9, the verdict green and the label approved, accepted; its
     * address.
     */
    String deliveredTwice() {
        Map<String, Object> reworked = reworked();
        Map<String, Object> second = deliver(reworked, reworked.get(RECEIPT), "green", 9);
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        return address(ReadWire.on(PREFIX + "accept", second, Map.of()));
    }

    /** A task sent by the console and claimed by the executor; the claim's answer. */
    private Map<String, Object> claimed() {
        String task = sent();
        InstanceWire.as(identity, InstanceWire.EXECUTOR);
        return InstanceWire.answer(InstanceWire.mcp(PREFIX + "claim",
            Map.of(InstanceWire.ADDRESS, task)));
    }

    /** The holder's delivery, under the token of the latest answer on the task. */
    private Map<String, Object> deliver(Map<String, Object> latest, Object receipt,
                                        String verdict, int amount) {
        InstanceWire.as(identity, InstanceWire.EXECUTOR);
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("text", "zz-return-text");
        fields.put("verdict", verdict);
        fields.put("outcome", ReadWire.LABEL);
        fields.put("translation_basis", "zz-basis");
        fields.put("values", Map.of(AMOUNT, amount));
        return ReadWire.on(PREFIX + "deliver", latest, Map.of(RECEIPT, receipt,
            InstanceWire.FIELDS, fields));
    }

    /** The {@code fields} of the head of a task read on the surface named. */
    static Map<String, Object> read(String surface, String task) {
        return READS.get(surface).apply(task);
    }

    private static Map<String, Function<String, Map<String, Object>>> reads() {
        Map<String, Function<String, Map<String, Object>>> reads = new LinkedHashMap<>();
        reads.put("MCP", task -> ReadWire.fields(ReadWire.head(task)));
        reads.put("REST", task -> {
            Response head = given().get(InstanceWire.path(task));
            if (head.statusCode() != 200) {
                throw new AssertionError("read on REST answered " + head.statusCode() + ": "
                    + head.asString());
            }
            return InstanceWire.object(head, InstanceWire.FIELDS);
        });
        return Collections.unmodifiableMap(reads);
    }

    /** A number as a plain decimal, whatever the wire or the driver made of it. */
    static @Nullable String decimal(@Nullable Object number) {
        return number == null ? null
            : new BigDecimal(number.toString()).stripTrailingZeros().toPlainString();
    }

    private static String address(Map<String, Object> answer) {
        return String.valueOf(answer.get(InstanceWire.ADDRESS));
    }
}
