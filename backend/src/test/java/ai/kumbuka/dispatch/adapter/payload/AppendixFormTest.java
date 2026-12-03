/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.adapter.payload;

import ai.kumbuka.dispatch.domain.AppendixService;
import ai.kumbuka.dispatch.domain.AppendixView;
import ai.kumbuka.dispatch.domain.IdempotencyKey;
import ai.kumbuka.dispatch.domain.InstanceAddress;
import ai.kumbuka.dispatch.domain.Page;
import ai.kumbuka.dispatch.domain.PageRequest;
import ai.kumbuka.dispatch.domain.SortKey;
import ai.kumbuka.dispatch.domain.TaskAddress;
import ai.kumbuka.dispatch.domain.TaskView;
import ai.kumbuka.dispatch.surface.Surface;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The form of the two calls of the appendices where it is taken (REA-0010
 * D46), and their answers as the wire writes them: {@code appendix_attach}
 * reads the task, the title, the body and the idempotency key, a title of
 * 200 characters counted as the store counts them, by code point; {@code
 * read_appendices} reads the task and the paging of ADR-0049, 50 where no
 * page size is given. JSON {@code null} is an argument not sent (C7.4). Every
 * expectation is written here from the order.
 *
 * <p>The refusals of these forms -- a title missing, empty or too long, a
 * body missing or empty, the address of an instance, a page size or a cursor
 * out of form -- speak through the message bundles of the running service and
 * are held by {@code AppendixCallsIT}.
 */
class AppendixFormTest {

    private static final String TASK = "dispatch://probe/sprint/7.2";
    private static final TaskAddress ADDRESS = new TaskAddress(
        new InstanceAddress("probe", "sprint", 7), 2);
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String ADDRESS_ARGUMENT = "address";
    private static final String ORDINAL = "ordinal";
    private static final String TITLE = "title";
    private static final String TOKEN = "token";

    static {
        new SerialisationCustomizer().customize(JSON);
    }

    @Test
    void appendix_attach_reads_the_task_the_title_the_body_and_the_key() {
        AppendixCallForm.AppendixAttach read = AppendixCallForm.appendixAttach(Surface.MCP, Map.of(
            ADDRESS_ARGUMENT, TASK, "idempotency_key", "key-1",
            "fields", Map.of(TITLE, "A measurement", "body", "# Result\n\n42 ms")));

        assertThat(read).isEqualTo(new AppendixCallForm.AppendixAttach(ADDRESS,
            new AppendixService.Attach(new IdempotencyKey.Given("key-1"), "A measurement",
                "# Result\n\n42 ms")));
    }

    @Test
    void a_title_of_two_hundred_characters_is_taken_counted_by_code_point() {
        String plain = "t".repeat(200);
        String astral = "📏".repeat(200);
        Map<String, Object> given = new LinkedHashMap<>();
        given.put(ADDRESS_ARGUMENT, TASK);
        given.put("idempotency_key", null);
        for (String title : List.of(plain, astral)) {
            given.put("fields", Map.of(TITLE, title, "body", "b"));
            AppendixCallForm.AppendixAttach read = AppendixCallForm.appendixAttach(Surface.REST,
                given);
            assertThat(read.attach().title()).isEqualTo(title);
            assertThat(read.attach().key()).as("null is a key not sent")
                .isEqualTo(IdempotencyKey.NONE);
        }
        assertThat(astral.length()).as("the witness: 200 code points are 400 chars of Java")
            .isEqualTo(400);
    }

    @Test
    void read_appendices_reads_the_task_and_its_page_fifty_by_default() {
        Map<String, Object> given = new LinkedHashMap<>();
        given.put(ADDRESS_ARGUMENT, TASK);
        given.put("page_size", null);
        given.put("after", null);
        ReadCallForm.ReadAppendices read = ReadCallForm.readAppendices(Surface.MCP, given);

        assertThat(read.address()).isEqualTo(ADDRESS);
        assertThat(read.page()).isEqualTo(new PageRequest(PageRequest.DEFAULT_PAGE_SIZE,
            SortKey.ID, SortKey.Direction.ASC, Optional.empty()));
        assertThat(ReadCallForm.readAppendices(Surface.REST, Map.of(ADDRESS_ARGUMENT, TASK,
                "page_size", 7L)).page().pageSize())
            .isEqualTo(7);
    }

    @Test
    void the_answer_of_an_append_carries_the_ordinal_beside_the_task() {
        TaskView open = new TaskView(1L, ADDRESS, "open", null, TOKEN, List.of());
        JsonNode appended = JSON.valueToTree(new TaskPayload(TASK, open.fields(), TOKEN,
            List.of(), null, null, 27L));

        assertThat(appended.get(ORDINAL).asLong()).isEqualTo(27L);
        assertThat(appended.get(ADDRESS_ARGUMENT).asText()).isEqualTo(TASK);
        assertThat(appended.get("conflict_token").asText()).isEqualTo(TOKEN);
        assertThat(appended.has("receipt")).isFalse();

        JsonNode other = JSON.valueToTree(new TaskPayload(TASK, open.fields(), TOKEN,
            List.of(), null, null));
        assertThat(other.has(ORDINAL)).as("no other answer carries an ordinal").isFalse();
    }

    @Test
    void a_page_of_appendices_carries_each_with_its_act_and_the_cursor_while_more_follow() {
        Instant at = Instant.parse("2026-12-03T10:15:30.123456789Z");
        AppendixView one = new AppendixView(1L, "A title", "A body", "text/markdown", at,
            "an-executor");
        JsonNode page = JSON.valueToTree(Payloads.appendices(new Page<>(List.of(one),
            Optional.of("a-cursor"))));

        JsonNode entry = page.at("/objects/0");
        assertThat(List.of(entry.get(ORDINAL).asText(), entry.get(TITLE).asText(),
                entry.get("body").asText(), entry.get("media_type").asText(),
                entry.get("at").asText(), entry.get("actor").asText()))
            .containsExactly("1", "A title", "A body", "text/markdown",
                "2026-12-03T10:15:30.123456Z", "an-executor");
        assertThat(page.get("next_cursor").asText()).isEqualTo("a-cursor");
        assertThat(JSON.valueToTree(Payloads.appendices(new Page<>(List.of(one),
                Optional.empty()))).has("next_cursor"))
            .as("the last page names no cursor").isFalse();
    }
}
