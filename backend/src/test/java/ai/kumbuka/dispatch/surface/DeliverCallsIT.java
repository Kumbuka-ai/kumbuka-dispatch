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
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.LogRecord;
import java.util.regex.Pattern;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code deliver}, {@code rework} and {@code accept} on both surfaces (REA-0010
 * D35, D38; ADR-0053/C10; DEC-0042, DEC-0051, DEC-0056 C21): who may make
 * them, what the tool list and the declaration name, every refusal of the
 * form of a delivery and of its reports on criteria, the refusals of its
 * return against the result contract as the caller is told them, the
 * translation basis without a label refused by the closings of an instance,
 * and what the log keeps.
 *
 * <p>Every expectation is written here from the order: the console's realm
 * role holds {@code dispatch.task.confirm} and the executor's {@code
 * dispatch.task.execute}; a refusal carries its code and the path of the part
 * concerned and none of the values the call sent -- no text, no label, no
 * identifier of a criterion, no field name the contract does not name, no
 * value -- in its message and its data; and no refused call writes anything.
 * Every value a refusal must not repeat is marked {@code zz-} or by the number
 * {@code 4242}.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class DeliverCallsIT {

    private static final String PREFIX = "dispatch_";
    private static final String DELIVER = "deliver";
    private static final String REWORK = "rework";
    private static final String ACCEPT = "accept";
    private static final String APPENDIX_ATTACH = "appendix_attach";
    private static final String RECEIPT = "receipt";
    private static final String OFFENDERS = "offenders";
    private static final String ACCEPTS = "accepts";
    private static final String CRITERIA = "criteria";
    private static final String TEXT = "text";
    private static final String LABEL = "zz-label-9105";
    private static final String MARK = "zz-";
    private static final String NUMBER = "4242";

    @Inject TestIdentityAssociation identity;

    @BeforeEach
    void stage() {
        PlatformFixture.grantDirectoryAccess();
    }

    // -----------------------------------------------------------------------
    // Who may
    // -----------------------------------------------------------------------

    @Test
    void the_holder_delivers_and_the_console_judges_on_both_surfaces_and_neither_the_other() {
        String selector = plant("deliver-who", false, false, false);
        for (boolean rest : List.of(false, true)) {
            String task = sent(selector, List.of());
            Map<String, Object> claimed = claimed(task);
            String receipt = String.valueOf(claimed.get(RECEIPT));

            Map<String, Object> delivered = admitted(task, DELIVER, InstanceWire.EXECUTOR,
                InstanceWire.CONSOLE, Map.of(RECEIPT, receipt, InstanceWire.FIELDS,
                    Map.of(TEXT, "the answer")), InstanceWire.token(claimed), rest);
            assertThat(fields(delivered)).containsEntry(InstanceWire.STATE, "delivered");
            Map<String, Object> reworked = admitted(task, REWORK, InstanceWire.CONSOLE,
                InstanceWire.EXECUTOR, Map.of(InstanceWire.FIELDS, Map.of("remark", "again")),
                InstanceWire.token(delivered), rest);
            assertThat(fields(reworked)).containsEntry(InstanceWire.STATE, "active");
            InstanceWire.as(identity, InstanceWire.EXECUTOR);
            Map<String, Object> again = InstanceWire.answer(InstanceWire.mcp(PREFIX + DELIVER,
                Map.of(InstanceWire.ADDRESS, task, RECEIPT, receipt, InstanceWire.TOKEN,
                    InstanceWire.token(reworked), InstanceWire.FIELDS, Map.of(TEXT, "second"))));
            Map<String, Object> accepted = admitted(task, ACCEPT, InstanceWire.CONSOLE,
                InstanceWire.EXECUTOR, Map.of(), InstanceWire.token(again), rest);
            assertThat(fields(accepted)).containsEntry(InstanceWire.STATE, "closed")
                .containsEntry("resolution", "accepted")
                .doesNotContainKey("self_accepted");
        }
    }

    @Test
    void next_names_deliver_to_the_holder_and_the_judgement_to_the_console() {
        String selector = plant("deliver-next", false, false, false);
        String task = sent(selector, List.of());
        Map<String, Object> claimed = claimed(task);
        assertThat(steps(claimed)).as("the read of the commission first (T10), then the "
                + "holder's calls on an active task, deliver among them, and beside the work "
                + "the appendix (T14) and the tag (T11)")
            .containsExactly(PREFIX + "read_own_text", PREFIX + "renew", PREFIX + "release",
                PREFIX + "defer", PREFIX + "hold", PREFIX + "ask", PREFIX + DELIVER,
                PREFIX + "fail", PREFIX + APPENDIX_ATTACH, PREFIX + "tag_attach");

        Map<String, Object> delivered = deliver(task, claimed, Map.of(TEXT, "t"));
        assertThat(steps(delivered)).as("the holder of a delivered task has no call of the work "
                + "on it, the appendix (T14) and the tag (T11) beside the work alone")
            .containsExactly(PREFIX + APPENDIX_ATTACH, PREFIX + "tag_attach");
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        Response read = InstanceWire.mcp(PREFIX + "withdraw", Map.of(InstanceWire.ADDRESS, task,
            InstanceWire.TOKEN, "2001-01-01T00:00:00Z"));
        assertThat(steps(InstanceWire.data(InstanceWire.refusal(read))))
            .as("the console is offered the read of the answer (T10), rework and accept on the "
                + "delivered task, withdraw, and as its commissioner the appendix (T14) and the "
                + "tag (T11) beside the work")
            .containsExactly(PREFIX + "read_text", PREFIX + REWORK, PREFIX + ACCEPT,
                PREFIX + "withdraw", PREFIX + APPENDIX_ATTACH, PREFIX + "tag_attach");
    }

    // -----------------------------------------------------------------------
    // What the surface offers
    // -----------------------------------------------------------------------

    @Test
    @SuppressWarnings("unchecked")
    void the_tool_list_and_the_declaration_name_the_calls_and_describe_deliver() {
        List<String> tools = InstanceWire.rpc("tools/list", Map.of()).jsonPath()
            .getList("result.tools.name", String.class);
        assertThat(tools).as("thirty-nine tools since define and activate of REA-0026, the "
                + "three of T9 the last of the first twenty-four").hasSize(39)
            .containsSubsequence(PREFIX + DELIVER, PREFIX + REWORK, PREFIX + ACCEPT);
        assertThat(tools.subList(0, 24)).endsWith(PREFIX + DELIVER, PREFIX + REWORK,
            PREFIX + ACCEPT);
        Response declaration = given().get("/api/declaration");
        List<Map<String, Object>> calls = declaration.jsonPath().getList("calls");
        assertThat(calls).extracting(call -> call.get("identity"))
            .as("and the declaration the same calls").containsExactlyElementsOf(tools);

        Map<String, Object> deliver = calls.get(21);
        assertThat(deliver).containsEntry("rest_name", DELIVER)
            .containsEntry("effect_class", "ITEM_TRANSITION");
        List<Map<String, Object>> arguments = (List<Map<String, Object>>) deliver.get("arguments");
        assertThat(arguments).extracting(argument -> argument.get("name"))
            .containsExactly(InstanceWire.ADDRESS, RECEIPT, InstanceWire.TOKEN, TEXT, "verdict",
                "outcome", "translation_basis", CRITERIA, "values", "free_fields");
        assertThat(arguments).as("every argument is described")
            .allSatisfy(argument -> assertThat(String.valueOf(argument.get("description")))
                .isNotBlank());
        Map<String, Object> criteria = arguments.get(7);
        List<Map<String, Object>> members = (List<Map<String, Object>>) criteria.get("items");
        assertThat(members).extracting(member -> member.get("name"))
            .containsExactly("criterion", "status", "evidence");
        assertThat(members).as("every member is described")
            .allSatisfy(member -> assertThat(String.valueOf(member.get("description")))
                .isNotBlank());
        assertThat(members.get(1).get("values"))
            .isEqualTo(List.of("met", "not_met", "not_applicable"));
        assertThat((List<Map<String, Object>>) members.get(1).get("value_descriptions"))
            .as("each status described").hasSize(3)
            .allSatisfy(value -> assertThat(String.valueOf(value.get("description")))
                .isNotBlank());
        assertThat(arguments.get(4).get("values")).isEqualTo(List.of("green", "red", "question"));

        Map<String, Object> schema = InstanceWire.object(InstanceWire.rpc("tools/list",
            Map.of()), "result.tools.find { it.name == 'dispatch_deliver' }.inputSchema");
        Map<String, Object> fields = member(schema, InstanceWire.FIELDS);
        Map<String, Object> report = (Map<String, Object>) member(fields, CRITERIA).get("items");
        assertThat(report).as("a report is a closed object on the assistant surface")
            .containsEntry("additionalProperties", false);
        assertThat((List<String>) report.get("required")).containsExactly("criterion", "status");
    }

    // -----------------------------------------------------------------------
    // The form of a delivery and of its reports
    // -----------------------------------------------------------------------

    @Test
    void every_departure_of_the_reports_is_refused_by_its_path_and_without_a_value() {
        String selector = plant("deliver-reports", false, false, true);
        String task = sent(selector, List.of("the first", "the second"));
        Map<String, Object> claimed = claimed(task);
        Map<String, Long> before = DefinitionFixture.rowCounts();

        refused(task, claimed, Map.of(TEXT, "t", CRITERIA, List.of(report("c1", "met", null))),
            "ARGUMENT_MISSING", List.of("fields.criteria"), "fields.criteria[1]");
        refused(task, claimed, Map.of(TEXT, "t", CRITERIA, List.of(
                report("zz-c9", "met", null), report("c2", "met", null))),
            "ARGUMENT_INVALID", List.of("fields.criteria[0].criterion"), null);
        refused(task, claimed, Map.of(TEXT, "t", CRITERIA, List.of(
                report("c1", "met", null), report("c1", "not_met", null))),
            "ARGUMENT_INVALID", List.of("fields.criteria[1].criterion"), null);
        refused(task, claimed, Map.of(TEXT, "t", CRITERIA, List.of(
                report("c1", "zz-half-met", null), report("c2", "met", null))),
            "ARGUMENT_INVALID", List.of("fields.criteria[0].status"), null);
        refused(task, claimed, Map.of(TEXT, "t", CRITERIA, List.of(
                report("c1", "met", ""), report("c2", "met", null))),
            "ARGUMENT_INVALID", List.of("fields.criteria[0].evidence"), null);
        refused(task, claimed, Map.of(TEXT, "t", CRITERIA, "zz-no-list"),
            "ARGUMENT_INVALID", List.of("fields.criteria"), null);
        refused(task, claimed, Map.of(CRITERIA, List.of()),
            "ARGUMENT_MISSING", List.of("fields.text"), null);
        refused(task, claimed, Map.of(TEXT, ""),
            "ARGUMENT_INVALID", List.of("fields.text"), null);
        Response unknownKey = InstanceWire.mcp(PREFIX + DELIVER, arguments(task, claimed,
            Map.of(TEXT, "t", CRITERIA, List.of(Map.of("criterion", "c1", "status", "met",
                "zz-extra-key", "zz-extra-value")))));
        Map<String, Object> unknown = InstanceWire.refusal(unknownKey);
        assertThat(unknown.get(InstanceWire.REASON)).isEqualTo("ARGUMENT_UNKNOWN");
        assertThat(InstanceWire.data(unknown).get(ACCEPTS))
            .as("the members a report declares").isEqualTo(List.of(
                "fields.criteria[0].criterion", "fields.criteria[0].status",
                "fields.criteria[0].evidence"));
        assertThat(unknownKey.asString()).doesNotContain(MARK);
        assertThat(DefinitionFixture.rowCounts()).as("no refused call wrote anything")
            .isEqualTo(before);

        Map<String, Object> delivered = deliver(task, claimed, Map.of(TEXT, "t", CRITERIA,
            List.of(report("c2", "not_applicable", "why"), report("c1", "met", null))));
        assertThat(fields(delivered)).as("RED STATE, observed: every criterion once is taken")
            .containsEntry(InstanceWire.STATE, "delivered");
    }

    @Test
    void reports_are_free_where_the_activity_requires_none_and_name_its_commission_alone() {
        String selector = plant("deliver-free", false, false, false);
        String task = sent(selector, List.of("the one"));
        Map<String, Object> claimed = claimed(task);
        refused(task, claimed, Map.of(TEXT, "t", CRITERIA, List.of(report("c2", "met", null))),
            "ARGUMENT_INVALID", List.of("fields.criteria[0].criterion"), null);

        Map<String, Object> delivered = deliver(task, claimed, Map.of(TEXT, "t"));
        assertThat(fields(delivered)).as("no report at all is taken")
            .containsEntry(InstanceWire.STATE, "delivered");
    }

    // -----------------------------------------------------------------------
    // The return against the result contract, as the caller is told it
    // -----------------------------------------------------------------------

    @Test
    void a_return_against_the_contract_is_refused_with_its_rule_and_its_path_and_no_value() {
        String selector = plant("deliver-contract", true, true, false, true);
        String task = sent(selector, List.of());
        Map<String, Object> claimed = claimed(task);
        Map<String, Object> amount = Map.of("amount", 4242);
        Map<String, Long> before = DefinitionFixture.rowCounts();

        refused(task, claimed, Map.of(TEXT, "zz-text", "outcome", LABEL,
                "translation_basis", "zz-basis", "values", amount),
            "ARGUMENT_MISSING", List.of("fields.verdict"), null);
        refused(task, claimed, Map.of(TEXT, "zz-text", "verdict", "red", "values", amount),
            "ARGUMENT_MISSING", List.of("fields.outcome"), null);
        refused(task, claimed, Map.of(TEXT, "zz-text", "verdict", "red", "outcome",
                "zz-foreign-label", "translation_basis", "zz-basis", "values", amount),
            "ARGUMENT_INVALID", List.of("fields.outcome"), null);
        refused(task, claimed, Map.of(TEXT, "zz-text", "verdict", "red", "outcome", LABEL,
                "values", amount),
            "ARGUMENT_MISSING", List.of("fields.translation_basis"), null);
        Response undeclared = InstanceWire.mcp(PREFIX + DELIVER, arguments(task, claimed,
            Map.of(TEXT, "zz-text", "verdict", "red", "outcome", LABEL, "translation_basis",
                "zz-basis", "values", Map.of("amount", 4242, "zz-own-field", 4242))));
        Map<String, Object> unknown = InstanceWire.refusal(undeclared);
        assertThat(unknown.get(InstanceWire.REASON)).isEqualTo("ARGUMENT_UNKNOWN");
        assertThat(InstanceWire.data(unknown).get(ACCEPTS))
            .as("the fields the result contract names").isEqualTo(List.of("fields.values.amount",
                "fields.values.priority"));
        assertThat(undeclared.asString()).doesNotContain(MARK).doesNotContain(NUMBER);
        refused(task, claimed, Map.of(TEXT, "zz-text", "verdict", "red", "outcome", LABEL,
                "translation_basis", "zz-basis", "values", Map.of("amount", "zz-no-number")),
            "ARGUMENT_INVALID", List.of("fields.values.amount"), null);
        refused(task, claimed, Map.of(TEXT, "zz-text", "verdict", "red", "outcome", LABEL,
                "translation_basis", "zz-basis", "values", Map.of("amount", 4242,
                    "priority", "zz-medium")),
            "ARGUMENT_INVALID", List.of("fields.values.priority"), null);
        refused(task, claimed, Map.of(TEXT, "zz-text", "verdict", "red", "outcome", LABEL,
                "translation_basis", "zz-basis"),
            "ARGUMENT_MISSING", List.of("fields.values.amount"), null);
        assertThat(DefinitionFixture.rowCounts()).as("no refused call wrote anything")
            .isEqualTo(before);
    }

    @Test
    void a_basis_without_a_label_is_refused_by_deliver_conclude_and_instance_withdraw() {
        String selector = plant("basis-alone", false, false, false);
        String task = sent(selector, List.of());
        Map<String, Object> claimed = claimed(task);
        refused(task, claimed, Map.of(TEXT, "t", "translation_basis", "zz-basis-alone"),
            "ARGUMENT_INVALID", List.of("fields.translation_basis"), null);

        for (String closing : List.of("conclude", "instance_withdraw")) {
            InstanceWire.as(identity, InstanceWire.CONSOLE);
            String instance = TaskWire.started(selector);
            String token = instanceToken(instance);
            Map<String, Long> before = DefinitionFixture.rowCounts();
            Response refused = InstanceWire.mcp(PREFIX + closing, Map.of(InstanceWire.ADDRESS,
                instance, InstanceWire.TOKEN, token, InstanceWire.FIELDS,
                Map.of(TEXT, "the return", "translation_basis", "zz-basis-alone")));
            Map<String, Object> envelope = InstanceWire.refusal(refused);
            assertThat(envelope.get(InstanceWire.REASON)).as(closing)
                .isEqualTo("ARGUMENT_INVALID");
            assertThat(InstanceWire.data(envelope).get(OFFENDERS))
                .isEqualTo(List.of("fields.translation_basis"));
            assertThat(refused.asString()).doesNotContain(MARK);
            Response overRest = InstanceWire.rest(instance, closing, Map.of(InstanceWire.FIELDS,
                Map.of(TEXT, "the return", "translation_basis", "zz-basis-alone")), token);
            assertThat(overRest.statusCode()).as("%s over REST", closing).isEqualTo(400);
            assertThat(DefinitionFixture.rowCounts()).as("%s wrote nothing", closing)
                .isEqualTo(before);
        }
    }

    // -----------------------------------------------------------------------
    // What the log keeps
    // -----------------------------------------------------------------------

    @Test
    void no_log_line_carries_a_return_a_basis_an_evidence_a_label_a_criterion_or_a_value() {
        String selector = plant("deliver-log", false, false, false);
        List<LogRecord> lines = LogLines.of(PlatformLog.class, () -> {
            String task = sent(selector, List.of("zz-criterion-text"));
            Map<String, Object> claimed = claimed(task);
            InstanceWire.refusal(InstanceWire.mcp(PREFIX + DELIVER, arguments(task, claimed,
                Map.of(TEXT, "zz-return", "values", Map.of("amount", 4242, "zz-own", 4242)))));
            Map<String, Object> delivered = deliver(task, claimed, Map.of(TEXT, "zz-return",
                "verdict", "green", "outcome", LABEL, "translation_basis", "zz-basis",
                CRITERIA, List.of(report("c1", "met", "zz-evidence")),
                "values", Map.of("amount", 4242, "priority", "high"),
                "free_fields", Map.of("zz-free", "zz-free-value")));
            InstanceWire.as(identity, InstanceWire.CONSOLE);
            Map<String, Object> reworked = InstanceWire.answer(InstanceWire.mcp(PREFIX + REWORK,
                Map.of(InstanceWire.ADDRESS, task, InstanceWire.TOKEN,
                    InstanceWire.token(delivered), InstanceWire.FIELDS,
                    Map.of("remark", "zz-remark"))));
            Map<String, Object> again = deliver(task, Map.of(RECEIPT, claimed.get(RECEIPT),
                InstanceWire.TOKEN, reworked.get(InstanceWire.TOKEN)), Map.of(TEXT, "zz-again",
                "values", Map.of("amount", 4242)));
            InstanceWire.as(identity, InstanceWire.CONSOLE);
            InstanceWire.answer(InstanceWire.mcp(PREFIX + ACCEPT, Map.of(InstanceWire.ADDRESS,
                task, InstanceWire.TOKEN, InstanceWire.token(again))));
        });

        assertThat(lines).extracting(LogLines::text)
            .as("RED STATE, observed: the capture sees the lines of the writes, so its "
                + "emptiness below is no capture that saw nothing")
            .filteredOn(line -> line.startsWith("written: "))
            .hasSizeGreaterThanOrEqualTo(6);
        Pattern criterion = Pattern.compile("\\bc1\\b");
        assertThat(lines).extracting(LogLines::text)
            .as("no line carries a return, a basis, an evidence, a label, an identifier of a "
                + "criterion, a value, free fields, a title or a role (DEC-0051, D23)")
            .noneMatch(line -> line.contains(MARK) || line.contains(NUMBER)
                || criterion.matcher(line).find() || line.contains("high"));
        assertThat(given().get("/q/metrics").statusCode())
            .as("the service keeps no metric, so no metric can carry any of them")
            .isEqualTo(404);
    }

    // -----------------------------------------------------------------------

    /**
     * A selector with an active seeded version: a start contract of the
     * optional number amount; the activity review with the labels named here
     * and a result contract of the required number amount and the optional
     * choice priority of low and high; and what the activity requires as given.
     */
    private static String plant(String prefix, boolean verdict, boolean outcome,
                                boolean criteria) {
        return plant(prefix, verdict, outcome, criteria, false);
    }

    /** As {@link #plant(String, boolean, boolean, boolean)}, amount required where named so. */
    private static String plant(String prefix, boolean verdict, boolean outcome,
                                boolean criteria, boolean amountRequired) {
        DefinitionFixture plant = new DefinitionFixture(InstanceWire.TENANT, InstanceWire.SCOPE);
        String name = prefix + "-" + InstanceWire.suffix();
        long version = plant.version(plant.selector(name), 1, "active", true, false, false);
        long levels = plant.enumeration(version, "level", List.of("low", "high"));
        long amount = plant.field(version, "amount", "number", null);
        long priority = plant.field(version, "priority", "choice", levels);
        plant.startField(version, amount, false);
        long review = plant.activity(version, "review", verdict, outcome, criteria, "text",
            false);
        plant.activityLabel(review, LABEL, 1);
        plant.versionLabel(version, "zz-foreign-label", 1);
        plant.resultField(version, review, amount, amountRequired);
        plant.resultField(version, review, priority, false);
        return name;
    }

    /** A task of the activity review with the criteria given, created and sent by the console. */
    private String sent(String selector, List<String> criteria) {
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        String instance = TaskWire.started(selector);
        Map<String, Object> draft = InstanceWire.answer(InstanceWire.mcp(TaskWire.CREATE,
            TaskWire.create(selector, instance, Map.of("title", "a task", "activity", "review",
                CRITERIA, criteria))));
        return String.valueOf(InstanceWire.answer(InstanceWire.mcp(TaskWire.SEND,
            TaskWire.on(draft, Map.of()))).get(InstanceWire.ADDRESS));
    }

    /** The task claimed by the executor; answers the claim's answer. */
    private Map<String, Object> claimed(String task) {
        InstanceWire.as(identity, InstanceWire.EXECUTOR);
        return InstanceWire.answer(InstanceWire.mcp(PREFIX + "claim",
            Map.of(InstanceWire.ADDRESS, task)));
    }

    /** The holder's delivery on MCP, answered. */
    private Map<String, Object> deliver(String task, Map<String, Object> held,
                                        Map<String, Object> fields) {
        InstanceWire.as(identity, InstanceWire.EXECUTOR);
        return InstanceWire.answer(InstanceWire.mcp(PREFIX + DELIVER, arguments(task, held,
            fields)));
    }

    /** The arguments of a delivery by the holder: the receipt and the token of its answer. */
    private static Map<String, Object> arguments(String task, Map<String, Object> held,
                                                 Map<String, Object> fields) {
        Map<String, Object> arguments = new LinkedHashMap<>();
        arguments.put(InstanceWire.ADDRESS, task);
        arguments.put(RECEIPT, held.get(RECEIPT));
        arguments.put(InstanceWire.TOKEN, held.get(InstanceWire.TOKEN));
        arguments.put(InstanceWire.FIELDS, fields);
        return arguments;
    }

    /** One report on a criterion, its evidence where one is given. */
    private static Map<String, Object> report(String criterion, String status,
                                              @Nullable String evidence) {
        Map<String, Object> report = new LinkedHashMap<>();
        report.put("criterion", criterion);
        report.put("status", status);
        if (evidence != null) {
            report.put("evidence", evidence);
        }
        return report;
    }

    /**
     * A delivery by the holder on MCP, refused with the code and the offenders
     * given, the message naming the path given where one is, and nothing the
     * call sent in the envelope.
     */
    private void refused(String task, Map<String, Object> held, Map<String, Object> fields,
                         String code, List<String> offenders, @Nullable String named) {
        InstanceWire.as(identity, InstanceWire.EXECUTOR);
        Response answer = InstanceWire.mcp(PREFIX + DELIVER, arguments(task, held, fields));
        Map<String, Object> refusal = InstanceWire.refusal(answer);
        assertThat(refusal.get(InstanceWire.REASON)).as("%s", fields.keySet()).isEqualTo(code);
        assertThat(InstanceWire.data(refusal).get(OFFENDERS)).isEqualTo(offenders);
        if (named != null) {
            assertThat(String.valueOf(refusal.get("message"))).contains(named);
        }
        assertThat(answer.asString()).as("no value the call sent is repeated")
            .doesNotContain(MARK).doesNotContain(NUMBER).doesNotContain("the first");
    }

    /**
     * One call on a task by the caller of the other role, refused, and then by
     * the role named, answered; answers that answer.
     */
    private Map<String, Object> admitted(String task, String call, String role, String other,
                                         Map<String, Object> arguments, String token,
                                         boolean rest) {
        InstanceWire.as(identity, other);
        Response refused = make(task, call, arguments, token, rest);
        if (rest) {
            assertThat(refused.statusCode()).as("%s over REST by %s", call, other).isEqualTo(403);
            assertThat(refused.jsonPath().getString(InstanceWire.REASON))
                .isEqualTo("ROLE_INSUFFICIENT");
        } else {
            assertThat(InstanceWire.refusal(refused).get(InstanceWire.REASON))
                .as("%s over MCP by %s", call, other).isEqualTo("ROLE_INSUFFICIENT");
        }
        InstanceWire.as(identity, role);
        Response answered = make(task, call, arguments, token, rest);
        if (rest) {
            assertThat(answered.statusCode()).as("%s over REST: %s", call, answered.asString())
                .isEqualTo(200);
            assertThat(answered.header("ETag")).as("its token as the entity tag")
                .contains(answered.jsonPath().getString(InstanceWire.TOKEN));
            return InstanceWire.object(answered, "$");
        }
        return InstanceWire.answer(answered);
    }

    private static Response make(String task, String call, Map<String, Object> arguments,
                                 String token, boolean rest) {
        if (rest) {
            RequestSpecification request = given().contentType(ContentType.JSON)
                .header("If-Match", "\"" + token + "\"");
            if (!arguments.isEmpty()) {
                request = request.body(arguments);
            }
            return request.post(InstanceWire.path(task) + ":" + call);
        }
        Map<String, Object> withAddress = new LinkedHashMap<>(arguments);
        withAddress.put(InstanceWire.ADDRESS, task);
        withAddress.put(InstanceWire.TOKEN, token);
        return InstanceWire.mcp(PREFIX + call, withAddress);
    }

    /** The conflict token of an instance: the time of its last act about no task. */
    private static String instanceToken(String instance) {
        return ((java.sql.Timestamp) InstanceWire.rows("SELECT max(at) AS at FROM dispatch.act "
            + "WHERE instance_id = ? AND task_id IS NULL", InstanceWire.instanceId(instance))
            .get(0).get("at")).toInstant().toString();
    }

    @SuppressWarnings("unchecked")
    private static List<String> steps(Map<String, Object> answer) {
        List<String> calls = new ArrayList<>();
        for (Object step : (List<Object>) answer.get(InstanceWire.NEXT)) {
            calls.add(String.valueOf(((Map<String, Object>) step).get("call")));
        }
        return calls;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> fields(Map<String, Object> answer) {
        return (Map<String, Object>) answer.get(InstanceWire.FIELDS);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> member(Map<String, Object> schema, String name) {
        return (Map<String, Object>) ((Map<String, Object>) schema.get("properties")).get(name);
    }
}
