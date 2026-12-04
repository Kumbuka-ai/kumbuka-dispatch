/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import ai.kumbuka.dispatch.domain.DefinitionFixture;
import ai.kumbuka.dispatch.fixture.LogLines;
import ai.kumbuka.dispatch.platform.PlatformFixture;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestIdentityAssociation;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.LogRecord;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What the log keeps of {@code tag_attach}, {@code relate} and a filtered
 * {@code query} (DEC-0051 C1, C7; C13.2): no log line carries a tag's token, a
 * curation target or a filter value, whether the call is taken or refused; and
 * of the due date of a task and a value of the field type {@code ref} (V9): no
 * line carries a date or a reference, whether a create, an update, a start or
 * a listing takes or refuses it.
 *
 * <p>The form is that of {@code AnnotateCallsIT.no_log_line_carries_an_addendum}:
 * the lines of {@link PlatformLog} are captured while the calls run, the
 * capture is shown to see the lines of the writes, and then none of them may
 * carry a value the calls were given. Every value is written here and fresh
 * per test.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class CallValuesUnloggedIT {

    private static final String ATTACH = "dispatch_tag_attach";
    private static final String RELATE = "dispatch_relate";
    private static final String QUERY = "dispatch_query";
    private static final String TITLE = "title";

    @Inject TestIdentityAssociation identity;

    private String selector;
    private String instance;

    @BeforeEach
    void stage() {
        ReadWire.stage();
        SurfaceFixture.asConsole(identity);
        selector = ReadWire.plant("unlogged");
        instance = String.valueOf(ReadWire.started(selector, Map.of(TITLE, "an instance"))
            .get(InstanceWire.ADDRESS));
    }

    @Test
    void no_log_line_carries_a_tag_token_a_curation_target_or_a_filter_value() {
        String run = InstanceWire.suffix();
        String token = "zz-logged-tag-" + run;
        String undeclared = "zz-logged-undeclared-" + run;
        String apparatus = "zz-logged-apparatus-" + run + "*";
        String tagged = sent("tagged");
        declare(token);
        Map<String, Object> closed = ReadWire.on("dispatch_withdraw",
            ReadWire.sent(selector, instance, Map.of(TITLE, "curated")), Map.of());
        String target = sent("the target");

        List<LogRecord> lines = LogLines.of(PlatformLog.class, () -> {
            InstanceWire.answer(InstanceWire.mcp(ATTACH, tagging(tagged, token)));
            InstanceWire.refusal(InstanceWire.mcp(ATTACH, tagging(tagged, undeclared)));
            InstanceWire.answer(InstanceWire.mcp(RELATE, TaskWire.on(closed,
                Map.of(InstanceWire.FIELDS, Map.of("curated_in", target)))));
            InstanceWire.answer(InstanceWire.mcp(QUERY, query(Map.of("tag", token,
                "apparatus", apparatus, "address", target))));
            InstanceWire.answer(InstanceWire.mcp(QUERY, query(Map.of("tag", undeclared))));
        });

        assertThat(lines).extracting(LogLines::text)
            .as("RED STATE: the capture sees the lines of the writes, so its emptiness below is "
                + "no capture that saw nothing")
            .anyMatch(line -> line.startsWith("written: ") && line.contains(ATTACH))
            .anyMatch(line -> line.startsWith("written: ") && line.contains(RELATE));
        assertThat(lines).extracting(LogLines::text)
            .as("no line carries a tag token, a curation target or a filter value")
            .noneMatch(line -> line.contains("zz-logged"))
            .noneMatch(line -> line.contains(target));
    }

    @Test
    void no_log_line_carries_a_due_date_or_a_reference_taken_or_refused() {
        String run = InstanceWire.suffix();
        String reference = "worklist://zz-logged-ref-" + run + "/item/12";
        String noReference = "zz-logged-no-ref-" + run;
        String refSelector = plantWithRef();
        String day = "2087-11-23";
        String noDay = "2087-11-31";

        List<LogRecord> lines = LogLines.of(PlatformLog.class, () -> {
            InstanceWire.answer(InstanceWire.mcp("dispatch_start", InstanceWire.startArguments(
                refSelector, Map.of(TITLE, "an instance", "values", Map.of("source",
                    reference)))));
            InstanceWire.refusal(InstanceWire.mcp("dispatch_start", InstanceWire.startArguments(
                refSelector, Map.of(TITLE, "an instance", "values", Map.of("source",
                    noReference)))));
            Map<String, Object> drafted = InstanceWire.answer(InstanceWire.mcp(TaskWire.CREATE,
                TaskWire.create(selector, instance, Map.of(TITLE, "dated", "due_date", day))));
            InstanceWire.refusal(InstanceWire.mcp(TaskWire.CREATE,
                TaskWire.create(selector, instance, Map.of(TITLE, "dated", "due_date", noDay))));
            InstanceWire.answer(InstanceWire.mcp(TaskWire.UPDATE, TaskWire.on(drafted,
                Map.of(InstanceWire.FIELDS, Map.of("due_date", "2087-11-24")))));
            InstanceWire.answer(InstanceWire.mcp(QUERY, query(Map.of("due_until", day,
                "overdue", "true"))));
            InstanceWire.refusal(InstanceWire.mcp(QUERY, query(Map.of("due_until", noDay))));
            Map<String, Object> instances = new LinkedHashMap<>();
            instances.put("scope", InstanceWire.SLUG);
            instances.put("selector", refSelector);
            instances.put("object", "instance");
            instances.put(InstanceWire.FIELDS, Map.of("source", reference));
            InstanceWire.answer(InstanceWire.mcp(QUERY, instances));
        });

        assertThat(lines).extracting(LogLines::text)
            .as("RED STATE: the capture sees the lines of the writes, so its emptiness below is "
                + "no capture that saw nothing")
            .anyMatch(line -> line.startsWith("written: ") && line.contains("dispatch_start"))
            .anyMatch(line -> line.startsWith("written: ") && line.contains(TaskWire.CREATE))
            .anyMatch(line -> line.startsWith("written: ") && line.contains(TaskWire.UPDATE));
        assertThat(lines).extracting(LogLines::text)
            .as("no line carries a due date, a day of a filter or a reference")
            .noneMatch(line -> line.contains("zz-logged"))
            .noneMatch(line -> line.contains("2087-11-"));
    }

    // -----------------------------------------------------------------------

    /** A task created and sent by the console in the instance of the test; answers its address. */
    private String sent(String title) {
        return String.valueOf(ReadWire.sent(selector, instance, Map.of(TITLE, title))
            .get(InstanceWire.ADDRESS));
    }

    /** A selector with an active version whose start contract names the optional ref source. */
    private static String plantWithRef() {
        DefinitionFixture plant = new DefinitionFixture(InstanceWire.TENANT, InstanceWire.SCOPE);
        String name = "unlogged-ref-" + InstanceWire.suffix();
        long version = plant.version(plant.selector(name), 1, "active", true, false, false);
        plant.startField(version, plant.field(version, "source", "ref", null), false);
        return name;
    }

    /** Declares a tag of the probe's scope and tenant as the platform does, as the administrator. */
    private static void declare(String token) {
        PlatformFixture.run("INSERT INTO platform.tag (id, tenant_id, scope_id, token, "
            + "created_by) VALUES ('" + UUID.randomUUID() + "', '"
            + SubstrateDatabaseResource.TENANT_ID + "', '" + SubstrateDatabaseResource.SCOPE_ID
            + "', '" + token + "', 'platform-fixture')");
    }

    private static Map<String, Object> tagging(String address, String token) {
        return Map.of(InstanceWire.ADDRESS, address, InstanceWire.FIELDS, Map.of("tag", token));
    }

    /** {@code query} of the tasks of the selector of the test, with the filters given. */
    private Map<String, Object> query(Map<String, Object> filters) {
        Map<String, Object> call = new LinkedHashMap<>();
        call.put("scope", InstanceWire.SLUG);
        call.put("selector", selector);
        call.putAll(filters);
        return call;
    }
}
