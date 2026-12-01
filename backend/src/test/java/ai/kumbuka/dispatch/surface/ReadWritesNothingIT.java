/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import ai.kumbuka.dispatch.domain.DefinitionFixture;
import ai.kumbuka.dispatch.platform.PlatformFixture;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestIdentityAssociation;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * No read writes (REA-0010, catalogue "Calls that are not transitions"): each
 * of the five reads -- {@code dispatch_read} of a task, an instance and a
 * draft, {@code dispatch_read_text} of every part of a task and of an
 * instance, {@code dispatch_read_own_text} by the holder, {@code
 * dispatch_read_free_fields} of a task, an instance and a draft, and {@code
 * dispatch_read_trace} on its first page and on the next -- leaves every row
 * of the store as it was, and no token moves: neither a task's, the time of
 * its last act, nor a draft's, the time of its last change.
 *
 * <p>Every expectation is written here from the order: the rows of every
 * table of the schema are counted by SQL before and after each read, the time
 * of a task's last act and a draft's {@code changed_at} are read by SQL, and
 * a writing call between two counts shows that the comparison sees a write.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class ReadWritesNothingIT {

    private static final String RECEIPT = "receipt";
    private static final String TITLE = "title";
    private static final String TEXT = "text";
    private static final String PART = "part";
    private static final String PAGE_SIZE = "page_size";
    private static final String NEXT_CURSOR = "next_cursor";
    private static final String FREE_FIELDS = "free_fields";

    /** The parts of the texts of a task, and those of an instance. */
    private static final List<String> TASK_PARTS = List.of("dispatch", "return", "thread",
        "addenda", "input");
    private static final List<String> INSTANCE_PARTS = List.of("input", "return");

    @Inject TestIdentityAssociation identity;

    @BeforeEach
    void stage() {
        PlatformFixture.grantDirectoryAccess();
    }

    @Test
    void no_read_writes_a_row_or_moves_a_token() {
        String selector = ReadWire.plant("read-writes-nothing");
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        String instance = address(ReadWire.started(selector, Map.of(TITLE, "an instance",
            "values", Map.of("amount", 1))));
        String full = withFullHistory(selector, instance);
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        String draft = address(ReadWire.drafted(selector, instance, Map.of(TITLE, "a draft",
            FREE_FIELDS, Map.of("zz-draft", List.of(1, 2)))));
        Map<String, Object> claimed = claimed(selector, instance, "delivered");
        String delivered = address(deliver(claimed, claimed.get(RECEIPT), "waits"));

        Map<String, String> tokens = tokens(full, draft, delivered, instance);
        Instant lastAct = lastAct(full);
        Object changedAt = changedAt(draft);
        assertThat(Instant.parse(tokens.get(full))).as("a task's token is the time of its last act")
            .isEqualTo(lastAct);

        for (String object : List.of(full, draft, delivered, instance)) {
            unwritten(InstanceWire.CONSOLE, ReadWire.READ, Map.of(InstanceWire.ADDRESS, object));
        }
        for (String part : TASK_PARTS) {
            unwritten(InstanceWire.CONSOLE, ReadWire.READ_TEXT,
                Map.of(InstanceWire.ADDRESS, full, PART, part));
            unwritten(InstanceWire.EXECUTOR, ReadWire.READ_OWN_TEXT,
                Map.of(InstanceWire.ADDRESS, delivered, PART, part));
        }
        for (String part : INSTANCE_PARTS) {
            unwritten(InstanceWire.CONSOLE, ReadWire.READ_TEXT,
                Map.of(InstanceWire.ADDRESS, instance, PART, part));
        }
        for (String object : List.of(full, draft, instance)) {
            unwritten(InstanceWire.CONSOLE, ReadWire.READ_FREE_FIELDS,
                Map.of(InstanceWire.ADDRESS, object));
        }
        Map<String, Object> first = unwritten(InstanceWire.CONSOLE, ReadWire.READ_TRACE,
            Map.of(InstanceWire.ADDRESS, instance, PAGE_SIZE, 3));
        assertThat(first).as("the trace holds a second page").containsKey(NEXT_CURSOR);
        unwritten(InstanceWire.CONSOLE, ReadWire.READ_TRACE, Map.of(InstanceWire.ADDRESS,
            instance, PAGE_SIZE, 3, "after", first.get(NEXT_CURSOR)));

        assertThat(tokens(full, draft, delivered, instance)).as("no read moved a token")
            .isEqualTo(tokens);
        assertThat(lastAct(full)).as("no act was written on the task").isEqualTo(lastAct);
        assertThat(changedAt(draft)).as("the draft did not change").isEqualTo(changedAt);

        Map<String, Long> before = DefinitionFixture.rowCounts();
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        InstanceWire.answer(InstanceWire.mcp("dispatch_reference_attach", Map.of(
            InstanceWire.ADDRESS, instance, InstanceWire.FIELDS,
            Map.of("kind", "reference", "value", "doc-1"))));
        Map<String, Long> after = DefinitionFixture.rowCounts();
        assertThat(after.get("act"))
            .as("RED STATE, observed: a writing call between two counts adds its act, so the "
                + "comparison of the counts sees a write")
            .isEqualTo(before.get("act") + 1);
        assertThat(after).as("and the counts differ").isNotEqualTo(before);
    }

    // -----------------------------------------------------------------------

    /**
     * One read as the role given, between two counts of the rows of every
     * table, which it leaves equal; answers the read's answer.
     */
    private Map<String, Object> unwritten(String role, String tool, Map<String, Object> arguments) {
        InstanceWire.as(identity, role);
        Map<String, Long> before = DefinitionFixture.rowCounts();
        Map<String, Object> answer = InstanceWire.answer(InstanceWire.mcp(tool, arguments));
        assertThat(DefinitionFixture.rowCounts()).as("%s %s wrote no row", tool, arguments)
            .isEqualTo(before);
        return answer;
    }

    /**
     * A task with a full history: sent, claimed, asked and answered,
     * delivered, sent back, delivered again and accepted; its address.
     */
    private String withFullHistory(String selector, String instance) {
        Map<String, Object> claimed = claimed(selector, instance, "full");
        Object receipt = claimed.get(RECEIPT);
        Map<String, Object> asked = ReadWire.on("dispatch_ask", claimed, Map.of(RECEIPT, receipt,
            InstanceWire.FIELDS, Map.of("questions", List.of(Map.of("id", "q1", TEXT,
                "What now?", "selection", "none", "required", true)))));
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        Map<String, Object> answered = ReadWire.on("dispatch_answer", asked, Map.of(
            InstanceWire.FIELDS, Map.of("outcome", "answered", "answers",
                List.of(Map.of("question", "q1", TEXT, "go on")))));
        Map<String, Object> first = deliver(answered, receipt, "the first answer");
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        Map<String, Object> reworked = ReadWire.on("dispatch_rework", first,
            Map.of(InstanceWire.FIELDS, Map.of("remark", "once more")));
        Map<String, Object> second = deliver(reworked, receipt, "the second answer");
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        return address(ReadWire.on("dispatch_accept", second, Map.of()));
    }

    /** A task sent by the console and claimed by the executor; the claim's answer. */
    private Map<String, Object> claimed(String selector, String instance, String title) {
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        String task = address(ReadWire.sent(selector, instance, Map.of(TITLE, title,
            FREE_FIELDS, Map.of("zz-commission", Map.of("n", 1)))));
        InstanceWire.as(identity, InstanceWire.EXECUTOR);
        return InstanceWire.answer(InstanceWire.mcp("dispatch_claim",
            Map.of(InstanceWire.ADDRESS, task)));
    }

    /** The holder's delivery, under the token of the latest answer on the task. */
    private Map<String, Object> deliver(Map<String, Object> latest, Object receipt, String text) {
        InstanceWire.as(identity, InstanceWire.EXECUTOR);
        return ReadWire.on("dispatch_deliver", latest, Map.of(RECEIPT, receipt,
            InstanceWire.FIELDS, Map.of(TEXT, text, "values", Map.of("amount", 2),
                FREE_FIELDS, Map.of("zz-return", true))));
    }

    /** The conflict token {@code dispatch_read} answers of each object, by its address. */
    private Map<String, String> tokens(String... objects) {
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        Map<String, String> tokens = new LinkedHashMap<>();
        for (String object : objects) {
            tokens.put(object, InstanceWire.token(ReadWire.head(object)));
        }
        return tokens;
    }

    /** The time of the last act of a task, as the store holds it. */
    private static Instant lastAct(String task) {
        return ((Timestamp) InstanceWire.rows("SELECT max(at) AS at FROM dispatch.act "
            + "WHERE task_id = ?", TaskWire.taskId(task)).get(0).get("at")).toInstant();
    }

    /** The time of the last change of a draft, as the store holds it. */
    private static Object changedAt(String draft) {
        return InstanceWire.rows("SELECT changed_at FROM dispatch.draft WHERE task_id = ?",
            TaskWire.taskId(draft)).get(0).get("changed_at");
    }

    private static String address(Map<String, Object> answer) {
        return String.valueOf(answer.get(InstanceWire.ADDRESS));
    }
}
