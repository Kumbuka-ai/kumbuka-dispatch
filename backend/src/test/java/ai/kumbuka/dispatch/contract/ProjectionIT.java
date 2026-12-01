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
import ai.kumbuka.dispatch.surface.ReadWire;
import ai.kumbuka.dispatch.surface.SurfaceFixture;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestIdentityAssociation;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Fields a caller may not see are absent, never present and empty (C6.5,
 * DEC-0040), in the answer of {@code read} (D39).
 *
 * <p>The end of a lease is the holder's to read: the holder's read carries
 * {@code lease_expires_at}, and the read of another executor and of the
 * console carries no such member -- not {@code null}, not an empty string, no
 * member. The options of a question are absent until a bundle is asked, and
 * then stand as the control of the bundle under {@code bundle} in every
 * reader's {@code read}, never its text. Held on both surfaces.
 *
 * <p>RED STATE, observed 2026-10-16 with a violation planted for the run: the
 * end of the lease handed to every reader turned the first case red.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class ProjectionIT {

    private static final String LEASE_END = "lease_expires_at";
    private static final String BUNDLE = "bundle";
    private static final String RECEIPT = "receipt";

    @Inject TestIdentityAssociation identity;

    private String task;

    @BeforeEach
    void stage() {
        PlatformFixture.grantDirectoryAccess();
        SurfaceFixture.stage();
        SurfaceFixture.asConsole(identity);
        String selector = ReadWire.plant("projected");
        String instance = String.valueOf(ReadWire.started(selector, Map.of("title", "projected"))
            .get(InstanceWire.ADDRESS));
        task = String.valueOf(ReadWire.sent(selector, instance, Map.of("title", "a task"))
            .get(InstanceWire.ADDRESS));
    }

    @Test
    void the_end_of_a_lease_is_in_the_holders_read_and_absent_from_every_other() {
        SurfaceFixture.asExecutor(identity);
        InstanceWire.answer(InstanceWire.mcp("dispatch_claim",
            Map.of(InstanceWire.ADDRESS, task)));

        assertThat(fieldsOverBoth()).as("the holder reads the end of its lease")
            .allSatisfy(fields -> assertThat(fields.get(LEASE_END)).isNotNull());

        SurfaceFixture.asOtherExecutor(identity);
        assertThat(fieldsOverBoth()).as("another executor reads no such member")
            .allSatisfy(fields -> assertThat(fields).doesNotContainKey(LEASE_END));

        SurfaceFixture.asConsole(identity);
        assertThat(fieldsOverBoth()).as("nor does the console")
            .allSatisfy(fields -> assertThat(fields).doesNotContainKey(LEASE_END)
                .doesNotContainKey(BUNDLE));
    }

    @Test
    void the_options_of_a_question_are_absent_until_it_is_asked_and_then_the_bundles_control() {
        assertThat(fieldsOverBoth()).as("no bundle, and no empty one, before a question")
            .allSatisfy(fields -> assertThat(fields).doesNotContainKey(BUNDLE));

        SurfaceFixture.asExecutor(identity);
        Map<String, Object> claimed = InstanceWire.answer(InstanceWire.mcp("dispatch_claim",
            Map.of(InstanceWire.ADDRESS, task)));
        InstanceWire.answer(InstanceWire.mcp("dispatch_ask", Map.of(InstanceWire.ADDRESS, task,
            RECEIPT, claimed.get(RECEIPT), InstanceWire.TOKEN, InstanceWire.token(claimed),
            InstanceWire.FIELDS, Map.of("questions", List.of(Map.of("id", "which",
                "text", "zz-which-one", "selection", "one", "required", true,
                "free_text", "not_allowed", "options", List.of(Map.of("id", "a", "label", "A"),
                    Map.of("id", "b", "label", "B"))))))));

        SurfaceFixture.asConsole(identity);
        assertThat(fieldsOverBoth()).as("the bundle's control, its options by id and label")
            .allSatisfy(fields -> assertThat(fields.get(BUNDLE)).isEqualTo(Map.of(
                "human_required", false, "questions", List.of(Map.of("id", "which",
                    "selection", "one", "free_text", "not_allowed", "required", true,
                    "options", List.of(Map.of("id", "a", "label", "A"),
                        Map.of("id", "b", "label", "B")))))));
        assertThat(fieldsOverBoth().toString()).as("and never the text of the question")
            .doesNotContain("zz-which-one");
    }

    /** The fields of the task as a read answers them, over MCP and over REST. */
    private List<Map<String, Object>> fieldsOverBoth() {
        Map<String, Object> overMcp = ReadWire.fields(ReadWire.head(task));
        Map<String, Object> overRest = ReadWire.rest(task, null, Map.of()).jsonPath()
            .getMap(InstanceWire.FIELDS);
        return List.of(overMcp, overRest);
    }
}
