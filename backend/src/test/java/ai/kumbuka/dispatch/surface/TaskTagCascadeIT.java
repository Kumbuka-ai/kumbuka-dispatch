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
import io.restassured.response.Response;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A draft takes no tag, and deleting a draft leaves the tags of other tasks
 * standing (REA-0010 D5, D29).
 *
 * <p>On the store line a tag is a reference of a task set by an act, and a
 * draft has no act: a tag is taken from the first send on, so the delete of
 * a draft, the one path that removes a task row, has no tag of its own to
 * take along. This test observes both halves over the assistant surface,
 * under the service's runtime role, and reads the references as the
 * administrator, who sees past row-level security.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class TaskTagCascadeIT {

    @Inject TestIdentityAssociation identity;

    private String selector;
    private String instance;
    private String token;

    @BeforeEach
    void stage() {
        ReadWire.stage();
        SurfaceFixture.asConsole(identity);
        selector = ReadWire.plant("tag-cascade");
        instance = String.valueOf(ReadWire.started(selector, Map.of("title", "an instance"))
            .get(InstanceWire.ADDRESS));
        token = "it" + InstanceWire.suffix() + "-component:cascade";
        PlatformFixture.run("INSERT INTO platform.tag (tenant_id, scope_id, token, created_by) "
            + "VALUES ('" + SubstrateDatabaseResource.TENANT_ID + "', '"
            + SubstrateDatabaseResource.SCOPE_ID + "', '" + token + "', 'platform-fixture')");
    }

    @Test
    void a_draft_takes_no_tag_and_nothing_is_written() {
        Map<String, Object> draft = ReadWire.drafted(selector, instance,
            Map.of("title", "a draft to tag"));
        Map<String, Long> before = DefinitionFixture.rowCounts();

        Map<String, Object> refusal = InstanceWire.refusal(attach(address(draft)));

        assertThat(refusal.get(InstanceWire.REASON)).isEqualTo(InstanceWire.TRANSITION_REFUSED);
        assertThat(InstanceWire.data(refusal)).containsEntry(InstanceWire.STATE, "draft");
        assertThat(DefinitionFixture.rowCounts()).as("no reference and no act").isEqualTo(before);
        Map<String, Object> sent = ReadWire.on(TaskWire.SEND, draft, Map.of());
        assertThat(InstanceWire.answer(attach(address(sent))))
            .as("RED STATE: once sent, the same task takes the tag")
            .containsEntry(InstanceWire.ADDRESS, address(draft));
    }

    @Test
    void deleting_a_draft_leaves_the_tags_of_other_tasks_standing() {
        String kept = address(ReadWire.sent(selector, instance,
            Map.of("title", "a tagged task to keep")));
        InstanceWire.answer(attach(kept));
        Map<String, Object> draft = ReadWire.drafted(selector, instance,
            Map.of("title", "a draft to delete"));
        long keptId = TaskWire.taskId(kept);
        long draftId = TaskWire.taskId(address(draft));
        assertThat(references(keptId)).as("the kept task carries the tag before the delete")
            .isEqualTo(1);

        Map<String, Object> deleted = ReadWire.on(TaskWire.DELETE, draft, Map.of());

        assertThat(deleted.get(InstanceWire.ADDRESS)).isEqualTo(address(draft));
        assertThat(InstanceWire.single("SELECT count(*) FROM dispatch.task WHERE id = ?",
            draftId)).as("the draft is gone").isZero();
        assertThat(references(draftId)).as("no reference names the deleted draft").isZero();
        assertThat(references(keptId)).as("the reference of the other task stands")
            .isEqualTo(1);
        assertThat(ReadWire.fields(ReadWire.head(kept))).as("and its read lists the tag")
            .containsEntry("tags", List.of(token));
    }

    private Response attach(String address) {
        return InstanceWire.mcp("dispatch_tag_attach", Map.of(InstanceWire.ADDRESS, address,
            InstanceWire.FIELDS, Map.of("tag", token)));
    }

    /** The references of the kind tag that run on one task, as the administrator. */
    private static long references(long taskId) {
        return InstanceWire.single("SELECT count(*) FROM dispatch.external_reference "
            + "WHERE task_id = ? AND kind = 'tag' AND ended_by_act_id IS NULL", taskId);
    }

    private static String address(Map<String, Object> answer) {
        return String.valueOf(answer.get(InstanceWire.ADDRESS));
    }
}
