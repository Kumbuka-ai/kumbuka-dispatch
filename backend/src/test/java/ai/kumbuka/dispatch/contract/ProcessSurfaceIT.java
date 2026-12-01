/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.contract;

import ai.kumbuka.dispatch.platform.PlatformFixture;
import ai.kumbuka.dispatch.surface.InstanceWire;
import ai.kumbuka.dispatch.surface.Mcp;
import ai.kumbuka.dispatch.surface.ReadWire;
import ai.kumbuka.dispatch.surface.SurfaceFixture;
import ai.kumbuka.dispatch.surface.TaskWire;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestIdentityAssociation;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The main course of a task over the assistant surface, from create to
 * accept, and what each answer carries (D39, TAR-0004 2.9).
 *
 * <p>Criterion 4: no answer of a transition and no answer of a writing call
 * carries a text of the task, and an executor that does not hold a task gets
 * no text of it. Every text written here carries a marker, and every answer
 * but those of {@code dispatch_read_text} and {@code dispatch_read_own_text}
 * is searched for all of them, in its structured content and in its text
 * content alike. After a claim, {@code next} names first the read of the
 * commission the holder may make; a transition answers lean, {@code read} the
 * full head.
 *
 * <p>Red probes, observed: a transition's answer that carried the commission
 * text turns {@link #the_main_course_carries_text_only_in_the_reads_of_text}
 * red; and with the read of the commission not first in {@code next} after a
 * claim, {@link #after_a_claim_next_names_the_read_of_the_commission_first}
 * turns red.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class ProcessSurfaceIT {

    private static final String COMMISSION = "MARK-COMMISSION the work to do";
    private static final String REVISED = "MARK-REVISED the work, revised";
    private static final String QUESTION = "MARK-QUESTION which one?";
    private static final String ANSWER = "MARK-ANSWER the delivered answer";
    private static final String REPLY = "MARK-REPLY the left one, please";
    private static final List<String> MARKERS = List.of("MARK-COMMISSION", "MARK-REVISED",
        "MARK-QUESTION", "MARK-ANSWER", "MARK-REPLY", "MARK-REMARK");
    private static final String RECEIPT = "receipt";
    private static final String STATE = "state";
    private static final String DISPATCH = "dispatch";
    private static final String CLAIM = "dispatch_claim";

    private static final String T11 = "rebuilt in T11: relate and unrelate are built in T11, and "
        + "a closed task is related to what it was curated into through them";

    @Inject TestIdentityAssociation identity;

    private String selector;
    private String instance;

    @BeforeEach
    void stage() {
        PlatformFixture.grantDirectoryAccess();
        SurfaceFixture.stage();
        SurfaceFixture.asConsole(identity);
        selector = ReadWire.plant("process-surface");
        instance = String.valueOf(ReadWire.started(selector, Map.of("title", "the course"))
            .get(InstanceWire.ADDRESS));
    }

    @Test
    void the_main_course_carries_text_only_in_the_reads_of_text() {
        List<Response> answers = new ArrayList<>();

        // The console creates, revises and sends.
        Response created = call(answers, TaskWire.CREATE, TaskWire.create(selector, instance,
            Map.of("title", "the main course", "apparatus", "code", "activity", "review",
                "text", COMMISSION)));
        String address = String.valueOf(Mcp.answer(created).get(InstanceWire.ADDRESS));
        Response updated = call(answers, "dispatch_update", Map.of(InstanceWire.ADDRESS, address,
            InstanceWire.TOKEN, token(created), InstanceWire.FIELDS, Map.of("text", REVISED)));
        Response sent = call(answers, TaskWire.SEND, Map.of(InstanceWire.ADDRESS, address,
            InstanceWire.TOKEN, token(updated)));
        assertThat(Mcp.field(Mcp.answer(sent), STATE)).isEqualTo("open");

        // An executor that does not hold the task reads no text of it.
        SurfaceFixture.asExecutor(identity);
        Response notHeld = ReadWire.text(ReadWire.READ_OWN_TEXT, address, DISPATCH);
        assertThat(Mcp.reason(notHeld)).isEqualTo("CLAIM_ABSENT");
        answers.add(notHeld);

        // It claims, reads the commission, asks.
        Response claimed = call(answers, CLAIM, Map.of(InstanceWire.ADDRESS, address));
        String receipt = String.valueOf(Mcp.answer(claimed).get(RECEIPT));
        Map<String, Object> text = Mcp.answer(ReadWire.text(ReadWire.READ_OWN_TEXT, address,
            DISPATCH));
        assertThat(texts(text)).as("the holder reads the revised commission")
            .containsExactly(REVISED);
        Response asked = call(answers, "dispatch_ask", Map.of(InstanceWire.ADDRESS, address,
            RECEIPT, receipt, InstanceWire.TOKEN, token(claimed), InstanceWire.FIELDS,
            Map.of("questions", List.of(Map.of("id", "q1", "text", QUESTION, "selection", "one",
                "required", true, "free_text", "allowed", "options", List.of(
                    Map.of("id", "left", "label", "left"),
                    Map.of("id", "right", "label", "right")))))));

        // The console reads the head, answers; the holder reads the thread and delivers.
        SurfaceFixture.asConsole(identity);
        Response head = call(answers, ReadWire.READ, Map.of(InstanceWire.ADDRESS, address));
        assertThat(Mcp.field(Mcp.answer(head), "hold_reason")).isEqualTo("question");
        Response answered = call(answers, "dispatch_answer", Map.of(InstanceWire.ADDRESS,
            address, InstanceWire.TOKEN, token(asked), InstanceWire.FIELDS, Map.of("outcome",
                "answered", "answers", List.of(Map.of("question", "q1", "options",
                    List.of("left"), "text", REPLY)))));

        SurfaceFixture.asExecutor(identity);
        Map<String, Object> thread = Mcp.answer(ReadWire.text(ReadWire.READ_OWN_TEXT, address,
            "thread"));
        assertThat(texts(thread)).containsExactly(QUESTION, REPLY);
        Response delivered = call(answers, "dispatch_deliver", Map.of(InstanceWire.ADDRESS,
            address, RECEIPT, receipt, InstanceWire.TOKEN, token(answered),
            InstanceWire.FIELDS, Map.of("text", ANSWER)));

        // The console reads the head, then the answer, and accepts.
        SurfaceFixture.asConsole(identity);
        Response read = call(answers, ReadWire.READ, Map.of(InstanceWire.ADDRESS, address));
        assertThat(Mcp.nextCalls(Mcp.answer(read)))
            .as("for whoever may confirm a delivered task, the read of the answer stands first, "
                + "before rework and accept")
            .startsWith(ReadWire.READ_TEXT, "dispatch_rework", "dispatch_accept");
        Map<String, Object> answerText = Mcp.answer(ReadWire.text(ReadWire.READ_TEXT, address,
            "return"));
        assertThat(texts(answerText)).containsExactly(ANSWER);
        Map<String, Object> commission = Mcp.answer(ReadWire.text(ReadWire.READ_TEXT, address,
            DISPATCH));
        assertThat(texts(commission)).containsExactly(REVISED);
        assertThat(commission.get("addenda")).as("the addenda are counted, not carried")
            .isEqualTo(0);
        call(answers, ReadWire.READ_FREE_FIELDS, Map.of(InstanceWire.ADDRESS, address));
        call(answers, ReadWire.READ_TRACE, Map.of(InstanceWire.ADDRESS, instance));
        Response accepted = call(answers, "dispatch_accept", Map.of(InstanceWire.ADDRESS, address,
            InstanceWire.TOKEN, token(delivered)));
        assertThat(Mcp.field(Mcp.answer(accepted), STATE)).isEqualTo("closed");
        assertThat(Mcp.field(Mcp.answer(accepted), "resolution")).isEqualTo("accepted");

        for (Response answer : answers) {
            String body = answer.asString();
            assertThat(MARKERS.stream().filter(body::contains).toList())
                .as("no answer but those of the reads of text carries a text of the task: %s",
                    body)
                .isEmpty();
        }
    }

    @Test
    void after_a_claim_next_names_the_read_of_the_commission_first() {
        String address = sent("a task to claim");
        SurfaceFixture.asExecutor(identity);

        Map<String, Object> claimed = Mcp.answer(Mcp.call(CLAIM,
            Map.of(InstanceWire.ADDRESS, address)));

        @SuppressWarnings("unchecked")
        Map<String, Object> first = ((List<Map<String, Object>>) claimed.get("next")).get(0);
        assertThat(first.get("call")).isEqualTo(TargetSurface.FIRST_NEXT_CALL);
        assertThat(first.get("does")).isEqualTo(TargetSurface.FIRST_NEXT_DOES);
        assertThat(Mcp.field(claimed, "lease_expires_at"))
            .as("the answer to the holder carries the end of the lease").isNotNull();
        assertThat(claimed.get(RECEIPT)).isNotNull();
    }

    @Test
    void a_transition_answers_lean_and_a_read_the_full_head() {
        String address = sent("a task to read");

        Map<String, Object> head = Mcp.answer(Mcp.call(ReadWire.READ,
            Map.of(InstanceWire.ADDRESS, address)));
        assertThat(Mcp.field(head, "title")).isEqualTo("a task to read");
        assertThat(Mcp.field(head, "apparatus")).isEqualTo("code");
        assertThat(Mcp.field(head, "holder")).isEqualTo("nobody");
        assertThat(Mcp.field(head, "texts")).contains(DISPATCH);
        assertThat(ReadWire.fields(head)).as("no identity: the store holds no uuid of a task")
            .doesNotContainKey("identity");

        SurfaceFixture.asExecutor(identity);
        Map<String, Object> lean = Mcp.answer(Mcp.call(CLAIM,
            Map.of(InstanceWire.ADDRESS, address)));
        assertThat(lean.keySet())
            .containsExactlyInAnyOrder("address", "fields", "conflict_token", "next", RECEIPT);
        @SuppressWarnings("unchecked")
        Map<String, Object> fields = (Map<String, Object>) lean.get("fields");
        assertThat(fields.keySet())
            .as("the place and the state with its attributes, and the end of the lease for the "
                + "holder; no title, no texts, no holder")
            .containsExactlyInAnyOrder("selector", "number", "sub", STATE, "lease_expires_at");
    }

    @Test
    void delete_answers_the_address_and_nothing_else() {
        Map<String, Object> created = ReadWire.drafted(selector, instance,
            Map.of("title", "a draft to delete", "apparatus", "code"));

        Map<String, Object> deleted = Mcp.answer(Mcp.call("dispatch_delete",
            TaskWire.on(created, Map.of())));

        assertThat(deleted).containsOnlyKeys(InstanceWire.ADDRESS);
        assertThat(Mcp.reason(Mcp.call(ReadWire.READ, Map.of(InstanceWire.ADDRESS,
            created.get(InstanceWire.ADDRESS)))))
            .as("and it leaves no trace").isEqualTo("NOT_FOUND");
    }

    @Test
    void a_question_a_hold_and_a_rework_take_their_courses() {
        String address = sent("the long way");
        SurfaceFixture.asExecutor(identity);
        Map<String, Object> claimed = Mcp.answer(Mcp.call(CLAIM,
            Map.of(InstanceWire.ADDRESS, address, "duration", "PT2H")));
        String receipt = String.valueOf(claimed.get(RECEIPT));

        Map<String, Object> held = ReadWire.on("dispatch_hold", claimed, Map.of(RECEIPT, receipt,
            InstanceWire.FIELDS, Map.of("reason", "dependency", "remark", "MARK-REMARK waiting")));
        assertThat(Mcp.field(held, "hold_reason")).isEqualTo("dependency");
        assertThat(Mcp.nextCalls(held)).contains("dispatch_resume", "dispatch_fail");
        Map<String, Object> resumed = ReadWire.on("dispatch_resume", held,
            Map.of(RECEIPT, receipt));
        Map<String, Object> renewed = ReadWire.on("dispatch_renew", resumed,
            Map.of(RECEIPT, receipt, "duration", "PT3H"));
        Map<String, Object> delivered = ReadWire.on("dispatch_deliver", renewed, Map.of(RECEIPT,
            receipt, InstanceWire.FIELDS, Map.of("text", "a first answer")));

        SurfaceFixture.asConsole(identity);
        Map<String, Object> reworked = ReadWire.on("dispatch_rework", delivered,
            Map.of(InstanceWire.FIELDS, Map.of("remark", "MARK-REMARK not yet")));
        assertThat(Mcp.field(reworked, STATE)).isEqualTo("active");
        assertThat(Mcp.nextCalls(reworked)).contains("dispatch_withdraw");
        assertThat(reworked.toString()).doesNotContain("MARK-REMARK");
    }

    @Test
    @Disabled(T11)
    void a_closed_task_is_related_to_what_it_was_curated_into_and_back() {
        String target = SurfaceFixture.address(SurfaceFixture.open("the record", "code"));
        String done = SurfaceFixture.address(SurfaceFixture.open("curated", "code"));
        Mcp.answer(Mcp.call("dispatch_withdraw", Map.of("address", done,
            "conflict_token", token(Mcp.call("dispatch_read", Map.of("address", done))))));

        Response self = Mcp.call("dispatch_relate", Map.of("address", done,
            "conflict_token", token(Mcp.call("dispatch_read", Map.of("address", done))),
            "fields", Map.of("curated_in", done)));
        assertThat(Mcp.reason(self)).as("never the task itself").isEqualTo("ARGUMENT_INVALID");

        Mcp.answer(Mcp.call("dispatch_relate", Map.of("address", done,
            "conflict_token", token(Mcp.call("dispatch_read", Map.of("address", done))),
            "fields", Map.of("curated_in", target))));
        Map<String, Object> related = Mcp.answer(Mcp.call("dispatch_read",
            Map.of("address", done)));
        assertThat(Mcp.field(related, "curated_in")).isEqualTo(target);
        assertThat(Mcp.field(related, "state")).as("the task stays closed").isEqualTo("closed");

        Mcp.answer(Mcp.call("dispatch_unrelate", Map.of("address", done,
            "conflict_token", related.get("conflict_token"))));
        assertThat(Mcp.field(Mcp.answer(Mcp.call("dispatch_read",
            Map.of("address", done))), "curated_in")).isNull();
    }

    @Test
    void an_executor_rejects_an_offered_task_and_fails_a_held_one() {
        Map<String, Object> offered = ReadWire.sent(selector, instance, Map.of("title", "offered"));
        String held = sent("held");
        SurfaceFixture.asExecutor(identity);

        Map<String, Object> rejected = ReadWire.on("dispatch_reject", offered,
            Map.of(InstanceWire.FIELDS, Map.of("remark", "MARK-REMARK not for me")));
        assertThat(Mcp.field(rejected, "resolution")).isEqualTo("rejected");

        Map<String, Object> claimed = Mcp.answer(Mcp.call(CLAIM,
            Map.of(InstanceWire.ADDRESS, held)));
        Map<String, Object> failed = ReadWire.on("dispatch_fail", claimed, Map.of(RECEIPT,
            claimed.get(RECEIPT), InstanceWire.FIELDS, Map.of("remark", "MARK-REMARK it broke")));
        assertThat(Mcp.field(failed, "resolution")).isEqualTo("failed");
        assertThat(failed.toString()).doesNotContain("MARK-REMARK");
    }

    // -----------------------------------------------------------------------

    /** A task with its title and the role code, created and sent by the console. */
    private String sent(String title) {
        SurfaceFixture.asConsole(identity);
        return String.valueOf(ReadWire.sent(selector, instance, Map.of("title", title,
            "apparatus", "code", "text", COMMISSION)).get(InstanceWire.ADDRESS));
    }

    private static Response call(List<Response> into, String tool, Map<String, Object> args) {
        Response response = Mcp.call(tool, args);
        Mcp.answer(response);
        into.add(response);
        return response;
    }

    private static String token(Response answer) {
        return String.valueOf(Mcp.answer(answer).get(InstanceWire.TOKEN));
    }

    @SuppressWarnings("unchecked")
    private static List<String> texts(Map<String, Object> read) {
        return ((List<Map<String, Object>>) read.get("texts")).stream()
            .map(t -> String.valueOf(t.get("text")))
            .toList();
    }
}
