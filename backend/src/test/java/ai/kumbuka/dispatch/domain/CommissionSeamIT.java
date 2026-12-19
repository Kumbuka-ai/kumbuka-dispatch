/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.platform.PlatformFixture;
import ai.kumbuka.dispatch.surface.DefinitionMembers;
import ai.kumbuka.dispatch.surface.InstanceWire;
import ai.kumbuka.dispatch.surface.TokenPrincipal;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.arc.ClientProxy;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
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
import java.util.Set;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The build test of the seam at the commission (REA-0029 D10, step S2a;
 * REA-0026 D26; in the form of the seam at the definition, REA-0027 D7, D22,
 * D23): the declaration of {@code create} and of {@code start} extended by a
 * build with one member each ({@link AddedCommissionMembers}), and the check,
 * the additional store and the reader of the added members replaced by their
 * test doubles.
 *
 * <ul>
 *   <li><b>(a) The check.</b> A {@code create} with {@code probe_fact} reaches
 *       the check with exactly that name and value, the call, its parent and
 *       the caller with the kind of its identity; a {@code start} with {@code
 *       probe_run} as well, and a {@code create} without a parent with both,
 *       on both surfaces.</li>
 *   <li><b>(b) A refusal of the check</b> refuses the {@code create} by its
 *       code and the path of the member, on both surfaces, and the task is
 *       not there afterwards: nothing was written. Where the check refuses
 *       every member, the first refusal raised is that of the member of the
 *       task, whatever order the caller sent them in: the order of the
 *       declaration, the members of the task before those of the
 *       instance.</li>
 *   <li><b>(c) A failure of the additional store</b> rolls a {@code start}
 *       back, and a {@code create} without a parent under an idempotency key,
 *       and a {@code create} with a parent under an idempotency key where the
 *       store fails for the task alone: no instance, no task, no act, no
 *       key.</li>
 *   <li><b>(f) A refusal of the kind of the caller's identity</b> by the check
 *       refuses a {@code create} and a {@code start} as {@code activate}
 *       refuses a caller who is not a person, before any refusal of a member,
 *       on both surfaces: nothing written, the additional store not
 *       called.</li>
 *   <li><b>(d) The reader.</b> The read of the task answers {@code
 *       probe_fact} and the read of the instance {@code probe_run}, on both
 *       surfaces, as the additional store kept them.</li>
 *   <li><b>(e) The declaration.</b> The document {@code GET /api/declaration}
 *       and the tool list name both members under the profile; {@code
 *       CommunityCommissionIT} holds that they name neither without it.</li>
 * </ul>
 *
 * <p>The doubles are alternatives without a priority, enabled by the profile
 * of this class alone. Runs against a real PostgreSQL under the runtime role,
 * through both surfaces; every expectation is written here as a literal, and
 * a refused or failed call is held to write nothing by the rows of every table
 * counted before and after it.
 */
@QuarkusTest
@TestProfile(CommissionSeamIT.ReplacedSeam.class)
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class CommissionSeamIT {

    private static final String FIELDS = InstanceWire.FIELDS;
    private static final String ADDRESS = InstanceWire.ADDRESS;
    private static final String REASON = InstanceWire.REASON;
    private static final String PROBE_FACT = "probe_fact";
    private static final String PROBE_RUN = "probe_run";

    /** Values a caller sends that no refusal may give back. */
    private static final String FACT = "zz-fact-5521";
    private static final String RUN = "zz-run-5521";

    /** The profile that enables the added members and the three doubles. */
    public static class ReplacedSeam implements QuarkusTestProfile {

        @Override
        public Set<Class<?>> getEnabledAlternatives() {
            return Set.of(AddedCommissionMembers.class, ReplacedMembersCheck.class,
                ReplacedMembersStorage.class, ReplacedMembersReader.class);
        }
    }

    @Inject TestIdentityAssociation identity;
    @Inject ReplacedMembersCheck check;
    @Inject ReplacedMembersStorage storage;
    @Inject ReplacedMembersReader reader;

    @Inject DefinitionMembers injectedMembers;
    @Inject AddedMembersCheck injectedCheck;
    @Inject AddedMembersStorage injectedStorage;
    @Inject AddedMembersReader injectedReader;

    private final DefinitionFixture plant = new DefinitionFixture(InstanceWire.TENANT,
        InstanceWire.SCOPE);

    @BeforeEach
    void stage() {
        PlatformFixture.grantDirectoryAccess();
        InstanceWire.asOfKind(identity, TokenPrincipal.INTERNAL, InstanceWire.CONSOLE);
        check.reset();
        storage.reset();
        reader.reset();
    }

    @Test
    void under_the_profile_the_members_and_each_part_injected_are_the_doubles() {
        assertThat(List.of(ClientProxy.unwrap(injectedMembers).getClass(),
                ClientProxy.unwrap(injectedCheck).getClass(),
                ClientProxy.unwrap(injectedStorage).getClass(),
                ClientProxy.unwrap(injectedReader).getClass()))
            .as("the profile enables the added members and the three doubles, and not the "
                + "community defaults CommunityCommissionIT finds")
            .containsExactly(AddedCommissionMembers.class, ReplacedMembersCheck.class,
                ReplacedMembersStorage.class, ReplacedMembersReader.class);
    }

    // =======================================================================
    // (a) The check
    // =======================================================================

    @Test
    void a_create_with_probe_fact_reaches_the_check_with_exactly_that_name_and_value() {
        String selector = planted("seam-create-checked");
        String parent = started(selector);
        List<String> wrong = new ArrayList<>();

        for (boolean rest : new boolean[] {false, true}) {
            check.reset();
            Response created = create(rest, selector, parent, fields("a task", PROBE_FACT, FACT),
                null);
            answered(created);
            if (check.calls().size() != 1) {
                wrong.add((rest ? "REST" : "MCP") + ": asked " + check.calls().size() + " times");
                continue;
            }
            AddedMembersAct asked = check.calls().get(0);
            List<Object> seen = new ArrayList<>();
            seen.add(asked.verb());
            seen.add(asked.scopeId());
            seen.add(asked.selector());
            seen.add(asked.parent() == null ? null : asked.parent().complete());
            seen.add(asked.subject());
            seen.add(asked.kind());
            seen.add(asked.members().task());
            seen.add(asked.members().instance());
            List<Object> expected = new ArrayList<>();
            expected.add(AddedMembersAct.Verb.CREATE);
            expected.add(InstanceWire.SCOPE);
            expected.add(selector);
            expected.add(parent);
            expected.add(InstanceWire.SUBJECT);
            expected.add(IdentityKind.INTERNAL);
            expected.add(Map.of(PROBE_FACT, FACT));
            expected.add(Map.of());
            if (!expected.equals(seen)) {
                wrong.add((rest ? "REST" : "MCP") + ": " + seen);
            }
        }
        assertThat(wrong).as("RED STATE, expected before the seam: the create is refused as an "
            + "unknown argument and never reaches the check").isEmpty();
    }

    @Test
    void a_start_with_probe_run_and_a_create_without_parent_with_both_reach_the_check() {
        String selector = planted("seam-start-checked");

        for (boolean rest : new boolean[] {false, true}) {
            check.reset();
            answered(start(rest, selector, fields("an instance", PROBE_RUN, RUN)));
            assertThat(check.calls()).as("a start asks the check once")
                .singleElement()
                .satisfies(asked -> {
                    assertThat(asked.verb()).isEqualTo(AddedMembersAct.Verb.START);
                    assertThat(asked.parent()).isNull();
                    assertThat(asked.members().task()).isEmpty();
                    assertThat(asked.members().instance()).isEqualTo(Map.of(PROBE_RUN, RUN));
                });

            check.reset();
            Map<String, Object> both = fields("a first task", PROBE_FACT, FACT);
            both.put(PROBE_RUN, RUN);
            answered(create(rest, selector, null, both, null));
            assertThat(check.calls()).as("a create without a parent asks the check once, with "
                    + "the member of the task and the member of the instance it starts")
                .singleElement()
                .satisfies(asked -> {
                    assertThat(asked.verb()).isEqualTo(AddedMembersAct.Verb.CREATE);
                    assertThat(asked.parent()).isNull();
                    assertThat(asked.members().task()).isEqualTo(Map.of(PROBE_FACT, FACT));
                    assertThat(asked.members().instance()).isEqualTo(Map.of(PROBE_RUN, RUN));
                });
        }
    }

    @Test
    void a_create_with_a_parent_refuses_the_member_of_the_instance_it_joins() {
        String selector = planted("seam-create-joined");
        String parent = started(selector);
        Map<String, Long> before = DefinitionFixture.rowCounts();
        check.reset();

        for (boolean rest : new boolean[] {false, true}) {
            Map<String, Object> refused = envelope(rest, create(rest, selector, parent,
                fields("a task", PROBE_RUN, RUN), null));
            assertThat(refused.get(REASON)).as(String.valueOf(refused))
                .isEqualTo("ARGUMENT_INVALID");
            assertThat(InstanceWire.data(refused).get("offenders"))
                .isEqualTo(List.of("fields." + PROBE_RUN));
        }
        assertThat(check.calls()).as("refused by the form check, before the check").isEmpty();
        assertThat(DefinitionFixture.rowCounts()).as("and nothing written").isEqualTo(before);
    }

    // =======================================================================
    // (b) A refusal of the check
    // =======================================================================

    @Test
    void a_refusal_of_the_check_refuses_the_create_by_its_code_and_the_path_of_the_member() {
        String selector = planted("seam-create-refused");
        String parent = started(selector);
        storage.reset();
        long tasksBefore = tasksOf(parent);
        Map<String, Long> before = DefinitionFixture.rowCounts();
        List<String> wrong = new ArrayList<>();

        check.arm(new MemberRefusal(FieldRefusal.Code.CONTRACT_FIELD_MISTYPED, PROBE_FACT));
        for (boolean rest : new boolean[] {false, true}) {
            Response refused = create(rest, selector, parent, fields("a task", PROBE_FACT, FACT),
                null);
            Map<String, Object> envelope = envelope(rest, refused);
            if (!"ARGUMENT_INVALID".equals(envelope.get(REASON))
                    || !List.of("fields.probe_fact").equals(
                        InstanceWire.data(envelope).get("offenders"))) {
                wrong.add((rest ? "REST: " : "MCP: ") + refused.asString());
            }
            if (refused.asString().contains(FACT)) {
                wrong.add((rest ? "REST" : "MCP") + " gives the value back");
            }
        }
        assertThat(wrong).as("each refusal by the code of the double and the path of the member, "
            + "and never its value").isEmpty();
        assertThat(tasksOf(parent)).as("the task is not there afterwards").isEqualTo(tasksBefore);
        assertThat(DefinitionFixture.rowCounts()).as("and nothing was written").isEqualTo(before);
        assertThat(storage.calls()).as("nor was the additional store called").isEmpty();

        check.arm(null);
        answered(create(true, selector, parent, fields("a task", PROBE_FACT, FACT), null));
        assertThat(tasksOf(parent))
            .as("RED STATE, observed: the same create, admitted, writes its task, so it was the "
                + "double alone that refused it")
            .isEqualTo(tasksBefore + 1);
    }

    @Test
    void the_refusals_of_the_check_are_raised_in_the_order_of_the_declaration() {
        String selector = planted("seam-create-ordered");
        Map<String, Long> before = DefinitionFixture.rowCounts();
        List<String> wrong = new ArrayList<>();

        for (boolean rest : new boolean[] {false, true}) {
            check.reset();
            check.armEvery(FieldRefusal.Code.CONTRACT_FIELD_MISTYPED);
            Map<String, Object> reversed = fields("a first task", PROBE_RUN, RUN);
            reversed.put(PROBE_FACT, FACT);
            Response refused = create(rest, selector, null, reversed, null);
            Map<String, Object> envelope = envelope(rest, refused);
            if (!"ARGUMENT_INVALID".equals(envelope.get(REASON))
                    || !List.of("fields.probe_fact").equals(
                        InstanceWire.data(envelope).get("offenders"))) {
                wrong.add((rest ? "REST: " : "MCP: ") + refused.asString());
            }
            if (check.calls().size() != 1 || !List.of("probe_fact", "probe_run").equals(
                    List.copyOf(check.calls().get(0).members().all().keySet()))) {
                wrong.add((rest ? "REST" : "MCP") + ": the check was asked " + check.calls());
            }
        }
        assertThat(wrong).as("sent probe_run first and probe_fact second, refused by both, the "
            + "create is refused at the member of the task: the order of the declaration, the "
            + "task before the instance").isEmpty();
        assertThat(DefinitionFixture.rowCounts()).as("and nothing was written").isEqualTo(before);
        assertThat(storage.calls()).as("nor was the additional store called").isEmpty();
    }

    // =======================================================================
    // (c) A failure of the additional store
    // =======================================================================

    @Test
    void the_additional_store_is_called_once_per_object_after_its_rows_in_the_transaction() {
        String selector = planted("seam-stored");

        Map<String, Object> both = fields("a first task", PROBE_FACT, FACT);
        both.put(PROBE_RUN, RUN);
        Map<String, Object> created = answered(create(false, selector, null, both, "key-5521"));
        String task = String.valueOf(created.get(ADDRESS));
        String instance = task.substring(0, task.lastIndexOf('.'));

        assertThat(storage.calls())
            .as("a create without a parent: once for the instance it started and once for the "
                + "task, each with its members, after its row, within the transaction")
            .extracting(call -> List.of(call.object(), call.members(), call.written(),
                !"none".equals(call.transaction())))
            .containsExactly(List.of("instance", Map.of(PROBE_RUN, RUN), true, true),
                List.of("task", Map.of(PROBE_FACT, FACT), true, true));
        assertThat(storage.calls().get(0).transaction())
            .as("both in the one transaction of the create")
            .isEqualTo(storage.calls().get(1).transaction());
        PlacedInstance placedInstance = (PlacedInstance) storage.calls().get(0).placed();
        PlacedTask placedTask = (PlacedTask) storage.calls().get(1).placed();
        assertThat(List.of(placedInstance.tenant(), placedInstance.scopeId(),
                placedInstance.address().complete(), placedInstance.id()))
            .as("the instance by its tenant, its scope, its address and its key")
            .containsExactly(InstanceWire.TENANT, InstanceWire.SCOPE, instance,
                InstanceWire.instanceId(instance));
        assertThat(List.of(placedTask.tenant(), placedTask.scopeId(),
                placedTask.address().complete(), placedTask.id()))
            .as("the task by its tenant, its scope, its address and its key")
            .containsExactly(InstanceWire.TENANT, InstanceWire.SCOPE, task,
                InstanceWire.single("SELECT id FROM dispatch.task WHERE instance_id = ? AND sub = 1",
                    InstanceWire.instanceId(instance)));
    }

    @Test
    void a_failure_of_the_additional_store_rolls_the_start_and_the_create_back() {
        String selector = planted("seam-failed");
        Map<String, Long> before = DefinitionFixture.rowCounts();

        storage.arm(true);
        for (boolean rest : new boolean[] {false, true}) {
            Map<String, Object> refused = envelope(rest,
                start(rest, selector, fields("an instance", PROBE_RUN, RUN)));
            assertThat(refused.get(REASON)).as(String.valueOf(refused))
                .isEqualTo("UNEXPECTED_FAILURE");
            Map<String, Object> both = fields("a first task", PROBE_FACT, FACT);
            both.put(PROBE_RUN, RUN);
            Map<String, Object> refusedCreate = envelope(rest,
                create(rest, selector, null, both, "key-" + rest + "-5521"));
            assertThat(refusedCreate.get(REASON)).as(String.valueOf(refusedCreate))
                .isEqualTo("UNEXPECTED_FAILURE");
        }
        assertThat(storage.calls()).extracting(ReplacedMembersStorage.Call::object)
            .as("called for each start and each create, and failed at its first call")
            .containsExactly("instance", "instance", "instance", "instance");
        assertThat(DefinitionFixture.rowCounts())
            .as("no instance, no task, no act and no idempotency key stays written")
            .isEqualTo(before);

        storage.arm(false);
        answered(start(true, selector, fields("an instance", PROBE_RUN, RUN)));
        assertThat(DefinitionFixture.rowCounts())
            .as("RED STATE, observed: the same start writes its rows where the store takes it")
            .isNotEqualTo(before);
    }

    @Test
    void a_failure_of_the_additional_store_at_the_task_rolls_a_create_with_a_parent_back() {
        String selector = planted("seam-task-failed");
        String parent = started(selector);
        storage.reset();
        long tasksBefore = tasksOf(parent);
        Map<String, Long> before = DefinitionFixture.rowCounts();

        storage.armTask(true);
        for (boolean rest : new boolean[] {false, true}) {
            Map<String, Object> refused = envelope(rest, create(rest, selector, parent,
                fields("a task", PROBE_FACT, FACT), "key-task-" + rest + "-5521"));
            assertThat(refused.get(REASON)).as(String.valueOf(refused))
                .isEqualTo("UNEXPECTED_FAILURE");
        }
        assertThat(storage.calls())
            .extracting(call -> List.of(call.object(), call.members(), call.written()))
            .as("called for the task of each create, after its row was written, and failed")
            .containsExactly(List.of("task", Map.of(PROBE_FACT, FACT), true),
                List.of("task", Map.of(PROBE_FACT, FACT), true));
        assertThat(DefinitionFixture.rowCounts())
            .as("no task, no act and no idempotency key stays written")
            .isEqualTo(before);
        assertThat(tasksOf(parent)).as("the parent holds no task more").isEqualTo(tasksBefore);

        storage.armTask(false);
        for (boolean rest : new boolean[] {false, true}) {
            answered(create(rest, selector, parent, fields("a task", PROBE_FACT, FACT),
                "key-task-" + rest + "-5521"));
        }
        assertThat(tasksOf(parent))
            .as("RED STATE, observed: the same creates under the same keys, where the store "
                + "takes the task, each write their task")
            .isEqualTo(tasksBefore + 2);
    }

    // =======================================================================
    // (f) A refusal of the kind of the caller's identity
    // =======================================================================

    @Test
    void a_refusal_of_the_kind_refuses_the_create_and_the_start_as_activate_refuses_it() {
        String selector = planted("seam-kind-refused");
        String parent = started(selector);
        storage.reset();
        Map<String, Long> before = DefinitionFixture.rowCounts();
        List<String> wrong = new ArrayList<>();

        check.arm(new MemberRefusal(FieldRefusal.Code.CONTRACT_FIELD_MISTYPED, PROBE_FACT));
        for (boolean rest : new boolean[] {false, true}) {
            String on = rest ? "REST " : "MCP ";
            refusedAsNoPerson(wrong, rest, on + "create", create(rest, selector, parent,
                fields("a task", PROBE_FACT, ReplacedMembersCheck.KIND_REFUSED), null));
            refusedAsNoPerson(wrong, rest, on + "start", start(rest, selector,
                fields("an instance", PROBE_RUN, ReplacedMembersCheck.KIND_REFUSED)));
        }
        assertThat(wrong).as("each refused as activate refuses a caller not a person, before "
            + "the refusal of the member the check is armed with").isEmpty();
        assertThat(DefinitionFixture.rowCounts()).as("and nothing was written").isEqualTo(before);
        assertThat(storage.calls()).as("nor was the additional store called").isEmpty();

        Map<String, Object> member = envelope(true, create(true, selector, parent,
            fields("a task", PROBE_FACT, FACT), null));
        assertThat(List.of(String.valueOf(member.get(REASON)),
                String.valueOf(InstanceWire.data(member).get("offenders"))))
            .as("RED STATE, observed: the same create with another value is refused at its "
                + "member, so it was the kind alone that refused it")
            .containsExactly("ARGUMENT_INVALID", "[fields.probe_fact]");
    }

    /**
     * The refusal {@code activate} gives a caller whose token names it no
     * person, as {@code SchemaVersionIT} holds it: {@code ROLE_INSUFFICIENT},
     * on REST with 403, with the message of a call a person makes, and no
     * path and no value of a member.
     */
    private static void refusedAsNoPerson(List<String> wrong, boolean rest, String what,
                                          Response refused) {
        Map<String, Object> envelope = envelope(rest, refused);
        if (!"ROLE_INSUFFICIENT".equals(envelope.get(REASON))
                || rest && refused.statusCode() != 403) {
            wrong.add(what + ": " + refused.statusCode() + " " + refused.asString());
        }
        if (!String.valueOf(envelope.get("message")).contains("is made by a person")) {
            wrong.add(what + ": not the message of a call a person makes: " + refused.asString());
        }
        if (refused.asString().contains(ReplacedMembersCheck.KIND_REFUSED)
                || refused.asString().contains("fields.probe")) {
            wrong.add(what + ": names a member or gives its value back: " + refused.asString());
        }
    }

    // =======================================================================
    // (d) The reader
    // =======================================================================

    @Test
    void the_read_of_a_task_and_of_an_instance_answers_what_the_reader_returns() {
        String selector = planted("seam-read");
        String instance = String.valueOf(answered(start(false, selector,
            fields("an instance", PROBE_RUN, RUN))).get(ADDRESS));
        String task = String.valueOf(answered(create(false, selector, instance,
            fields("a task", PROBE_FACT, FACT), null)).get(ADDRESS));
        List<String> wrong = new ArrayList<>();

        for (boolean rest : new boolean[] {false, true}) {
            Map<String, Object> taskFields = fieldsOf(answered(read(rest, task)));
            if (!FACT.equals(taskFields.get(PROBE_FACT)) || taskFields.containsKey(PROBE_RUN)) {
                wrong.add((rest ? "REST" : "MCP") + " read of the task: " + taskFields);
            }
            Map<String, Object> instanceFields = fieldsOf(answered(read(rest, instance)));
            if (!RUN.equals(instanceFields.get(PROBE_RUN))
                    || instanceFields.containsKey(PROBE_FACT)) {
                wrong.add((rest ? "REST" : "MCP") + " read of the instance: " + instanceFields);
            }
        }
        assertThat(wrong).as("RED STATE, expected before the seam: neither read answers an added "
            + "member").isEmpty();
        assertThat(reader.calls()).as("the reader asked once per read, with the object read")
            .hasSize(4)
            .allSatisfy(asked -> assertThat(asked).isInstanceOfAny(PlacedTask.class,
                PlacedInstance.class));
        assertThat(((PlacedTask) reader.calls().get(0)).address().complete()).isEqualTo(task);
        assertThat(((PlacedInstance) reader.calls().get(1)).address().complete())
            .isEqualTo(instance);
    }

    // =======================================================================
    // (e) The declaration
    // =======================================================================

    @Test
    @SuppressWarnings("unchecked")
    void the_declaration_and_the_tool_list_name_the_added_members() {
        Response served = given().get("/api/declaration");
        assertThat(served.statusCode()).as(served.asString()).isEqualTo(200);
        List<Map<String, Object>> calls = served.jsonPath().getList("calls");
        assertThat(argumentsOf(calls, "dispatch_create"))
            .as("create declares both members under fields, after its own")
            .endsWith(List.of(PROBE_FACT, "FIELDS"), List.of(PROBE_RUN, "FIELDS"));
        assertThat(argumentsOf(calls, "dispatch_start"))
            .as("start declares the member of the instance under fields, after its own")
            .endsWith(List.of("values", "FIELDS"), List.of(PROBE_RUN, "FIELDS"))
            .doesNotContain(List.of(PROBE_FACT, "FIELDS"));
        Map<String, Object> read = calls.stream()
            .filter(call -> "dispatch_read".equals(call.get("call"))).findFirst().orElseThrow();
        assertThat((List<String>) ((Map<String, Object>) read.get("answer")).get("fields"))
            .as("the answer of read names both members after its own")
            .endsWith("texts", PROBE_FACT, PROBE_RUN);

        Response listed = InstanceWire.rpc("tools/list", Map.of());
        List<Map<String, Object>> tools = listed.jsonPath().getList("result.tools");
        assertThat(fieldsSchemaOf(tools, "dispatch_create"))
            .as("the tool of create takes both under fields")
            .containsKeys(PROBE_FACT, PROBE_RUN);
        assertThat(fieldsSchemaOf(tools, "dispatch_start"))
            .as("the tool of start takes the member of the instance under fields")
            .containsKey(PROBE_RUN).doesNotContainKey(PROBE_FACT);
    }

    // -----------------------------------------------------------------------
    // The planting and the calls
    // -----------------------------------------------------------------------

    /** A selector with an active version of one optional text field and one activity. */
    private String planted(String prefix) {
        String name = prefix + "-" + InstanceWire.suffix();
        long version = plant.version(plant.selector(name), 1, "active", true, false, false);
        long summary = plant.field(version, "summary", "text", null);
        plant.activity(version, "review", false, false, false, "text", false);
        plant.startField(version, summary, false);
        return name;
    }

    /** An instance of the selector, started without an added member; its address. */
    private static String started(String selector) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("title", "a parent");
        return String.valueOf(answered(start(false, selector, fields)).get(ADDRESS));
    }

    /** The fields of a call: its title and one added member. */
    private static Map<String, Object> fields(String title, String member, String value) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("title", title);
        fields.put(member, value);
        return fields;
    }

    /** The tasks of an instance, as the store holds them. */
    private static long tasksOf(String instance) {
        return InstanceWire.single("SELECT count(*) FROM dispatch.task WHERE instance_id = ?",
            InstanceWire.instanceId(instance));
    }

    private static Response start(boolean rest, String selector, Map<String, Object> fields) {
        if (rest) {
            return given().contentType(ContentType.JSON).body(Map.of(FIELDS, fields))
                .post("/api/" + InstanceWire.SLUG + "/" + selector + ":start");
        }
        return InstanceWire.mcp("dispatch_start", InstanceWire.startArguments(selector, fields));
    }

    private static Response create(boolean rest, String selector, @Nullable String parent,
                                   Map<String, Object> fields, @Nullable String key) {
        Map<String, Object> body = new LinkedHashMap<>();
        if (parent != null) {
            body.put("parent", parent);
        }
        body.put(FIELDS, fields);
        if (rest) {
            RequestSpecification request = given().contentType(ContentType.JSON).body(body);
            if (key != null) {
                request = request.header("Idempotency-Key", key);
            }
            return request.post("/api/" + InstanceWire.SLUG + "/" + selector);
        }
        Map<String, Object> named = new LinkedHashMap<>();
        named.put("scope", InstanceWire.SLUG);
        named.put("selector", selector);
        if (key != null) {
            named.put("idempotency_key", key);
        }
        named.putAll(body);
        return InstanceWire.mcp("dispatch_create", named);
    }

    private static Response read(boolean rest, String address) {
        if (rest) {
            return given().get(InstanceWire.path(address));
        }
        return InstanceWire.mcp("dispatch_read", Map.of(ADDRESS, address));
    }

    /** The body of a call answered on either surface. */
    private static Map<String, Object> answered(Response answer) {
        boolean mcp = answer.jsonPath().get("jsonrpc") != null;
        if (mcp) {
            return InstanceWire.answer(answer);
        }
        assertThat(answer.statusCode()).as(answer.asString()).isBetween(200, 201);
        return InstanceWire.object(answer, "$");
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> fieldsOf(Map<String, Object> answer) {
        return (Map<String, Object>) answer.get(FIELDS);
    }

    /** The envelope of a refused call, on the surface it was made on. */
    private static Map<String, Object> envelope(boolean rest, Response refused) {
        return rest ? InstanceWire.object(refused, "$") : InstanceWire.refusal(refused);
    }

    /** Each argument a call declares, by its name and its placement, in their order. */
    @SuppressWarnings("unchecked")
    private static List<List<String>> argumentsOf(List<Map<String, Object>> calls, String name) {
        Map<String, Object> call = calls.stream()
            .filter(declared -> name.equals(declared.get("call"))).findFirst().orElseThrow();
        return ((List<Map<String, Object>>) call.get("arguments")).stream()
            .map(argument -> List.of(String.valueOf(argument.get("name")),
                String.valueOf(argument.get("placement"))))
            .toList();
    }

    /** The properties of {@code fields} in the input schema of a tool. */
    @SuppressWarnings("unchecked")
    private static Map<String, Object> fieldsSchemaOf(List<Map<String, Object>> tools,
                                                      String name) {
        Map<String, Object> tool = tools.stream()
            .filter(listed -> name.equals(listed.get("name"))).findFirst().orElseThrow();
        Map<String, Object> schema = (Map<String, Object>) tool.get("inputSchema");
        Map<String, Object> fields = (Map<String, Object>) ((Map<String, Object>)
            schema.get("properties")).get(FIELDS);
        return (Map<String, Object>) fields.get("properties");
    }
}
