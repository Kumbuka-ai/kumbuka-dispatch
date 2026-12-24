/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import ai.kumbuka.dispatch.fixture.LogLines;
import ai.kumbuka.dispatch.platform.PlatformFixture;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.security.StringPermission;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.security.runtime.QuarkusPrincipal;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.test.security.TestIdentityAssociation;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import io.smallrye.mutiny.Uni;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * A call a replaceable part adds to an instance, on the whole surface of the
 * core (REA-0029 D12 (3), D15 (2), (5)): the double {@link ReplacedAddedCalls}
 * adds {@value ReplacedAddedCalls#CALL}, which writes the text field {@value
 * ReplacedAddedCalls#FIELD} of an instance through the port, and the core
 * carries it in the declaration, the tool list, as a custom method on REST,
 * and in {@code next}; checks its form, the scope, its permission and its
 * idempotency key as for every call; and hands it to the part only then.
 *
 * <p>Every expectation is written here from the order and from the double's
 * declaration, never read from the service: the names of the call, its
 * argument and its permission are the double's literals, the codes are those
 * of the shared code table (C8.7), and the permission is granted to the test
 * identity by a checker of its own, which no realm role carries. Runs against
 * a real PostgreSQL under the service's runtime role; nothing a refused call
 * would have written is looked for in one table alone, but in every row of
 * every table of the schema ({@link ProbeStore}).
 */
@QuarkusTest
@TestProfile(AddedCallSurfaceIT.AddingACall.class)
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class AddedCallSurfaceIT {

    /** The profile that enables the double of the part, in place of the community default. */
    public static class AddingACall implements QuarkusTestProfile {

        @Override
        public Set<Class<?>> getEnabledAlternatives() {
            return Set.of(ReplacedAddedCalls.class);
        }
    }

    private static final String CALL = ReplacedAddedCalls.CALL;
    private static final String TOOL = "dispatch_" + CALL;
    private static final String PERMISSION = ReplacedAddedCalls.PERMISSION;
    private static final String FIELD = ReplacedAddedCalls.FIELD;
    private static final String CONSOLE = InstanceWire.CONSOLE;
    private static final String READER = "dispatch-reader";
    private static final String ADDRESS = InstanceWire.ADDRESS;
    private static final String FIELDS = InstanceWire.FIELDS;
    private static final String KEY = "idempotency_key";
    private static final String REASON = "reason";
    private static final String ATTEMPTED = "attempted";
    private static final String ACCEPTS = "accepts";
    private static final String NOT_FOUND = "NOT_FOUND";
    private static final String ROLE_INSUFFICIENT = "ROLE_INSUFFICIENT";
    private static final String ADDED_CALL = "added_call";
    private static final String READ = "dispatch.instance.read";
    private static final String REFER = "dispatch.instance.refer";
    private static final String CONCLUDE = "dispatch.instance.conclude";

    /** The reference {@code reference_attach} sets. */
    private static final Map<String, Object> ATTACHED = Map.of("kind", "reference",
        "value", "doc-1");

    /** A name no declaration holds; a refusal names what is accepted, never this. */
    private static final String UNDECLARED = "zz_undeclared_4410";

    /** The core's calls on a running instance a console caller may make, by their tool names. */
    private static final List<String> CORE_STEPS = List.of("dispatch_conclude",
        "dispatch_instance_withdraw", "dispatch_reference_attach", "dispatch_reference_detach");

    @Inject TestIdentityAssociation identity;
    @Inject ReplacedAddedCalls part;

    @BeforeEach
    void stage() {
        PlatformFixture.grantDirectoryAccess();
        holding();
        part.reset();
    }

    // =======================================================================
    // R1: the declaration
    // =======================================================================

    /**
     * R1: the declaration carries the added call after the core's calls as one
     * of them: its identity, its REST name, its effect class, its description,
     * the address and the idempotency key at the top level and its own
     * argument under {@code fields}, the answer of a call on an instance, and
     * the refusals every writing call on an instance shares with the reuse of
     * a key. Its permission is a name, no member of the core's catalogue.
     */
    @Test
    void the_declaration_carries_the_added_call_after_the_core_calls() {
        Response declaration = given().get("/api/declaration");
        List<Map<String, Object>> calls = declaration.jsonPath().getList("calls");
        assertThat(calls).as("the thirty-nine calls of the core and the one the part adds")
            .hasSize(40);
        Map<String, Object> added = calls.get(39);
        assertThat(List.of(added.get("identity"), added.get("call"), added.get("rest_name"),
                added.get("effect_class"), added.get("description")))
            .containsExactly(TOOL, TOOL, CALL, "ITEM_TRANSITION",
                ReplacedAddedCalls.DESCRIPTION);
        assertThat(declaration.jsonPath().getList("calls[39].arguments.name", String.class))
            .containsExactly(ADDRESS, KEY, FIELD, ReplacedAddedCalls.FLAG,
                ReplacedAddedCalls.KIND, ReplacedAddedCalls.MAP, ReplacedAddedCalls.LIST);
        assertThat(declaration.jsonPath().getList("calls[39].arguments.placement",
            String.class)).containsExactly("TOP", "TOP", "FIELDS", "FIELDS", "FIELDS",
            "FIELDS", "FIELDS");
        assertThat(declaration.jsonPath().getList("calls[39].arguments.required",
            Boolean.class)).containsExactly(true, false, true, false, false, false, false);
        assertThat(declaration.jsonPath().getString("calls[39].arguments[2].description"))
            .isEqualTo(ReplacedAddedCalls.ARGUMENT);
        assertThat(declaration.jsonPath().getString("calls[39].answer.shape"))
            .isEqualTo("INSTANCE");
        assertThat(declaration.jsonPath().getList("calls[39].answer.members", String.class))
            .containsExactly(ADDRESS, FIELDS, "conflict_token", "next");
        assertThat(declaration.jsonPath().getList("calls[39].refusals", String.class))
            .as("the refusals of every writing call on an instance, and the reuse of a key")
            .containsExactlyInAnyOrder("ADDRESS_MALFORMED", "ARGUMENT_UNKNOWN",
                "ARGUMENT_MISSING", "ARGUMENT_INVALID", "HEADER_INVALID", ROLE_INSUFFICIENT,
                NOT_FOUND, "VERB_NOT_CARRIED", "SCOPE_KIND_UNSUPPORTED", "UNEXPECTED_FAILURE",
                "PAYLOAD_MALFORMED", "SCOPE_LOCKED", "SCOPE_READ_ONLY", "ADDRESS_TRUNCATED",
                "TRANSITION_REFUSED", "IDEMPOTENCY_KEY_REUSED");
        assertThat(declaration.asString())
            .as("the permission is the part's name, which the declaration of a call does not "
                + "carry, as it carries none of a core call")
            .doesNotContain(PERMISSION);
        assertThat(declaration.jsonPath().getString("version"))
            .as("the version follows from the content, which carries the added call")
            .isNotEqualTo(CommunityAddedCallsIT.MAIN_DECLARATION_VERSION);
    }

    // =======================================================================
    // R2: the assistant surface
    // =======================================================================

    /** R2: the tool list carries the tool after the core's, with its closed schema. */
    @Test
    void the_tool_list_carries_the_added_call_with_its_schema() {
        Response tools = InstanceWire.rpc("tools/list", Map.of());
        List<String> names = tools.jsonPath().getList("result.tools.name", String.class);
        assertThat(names).hasSize(40).last().isEqualTo(TOOL);
        String schema = "result.tools[39].inputSchema.";
        assertThat(tools.jsonPath().getString("result.tools[39].description"))
            .isEqualTo(ReplacedAddedCalls.DESCRIPTION);
        assertThat(tools.jsonPath().getMap(schema + "properties").keySet())
            .containsExactly(ADDRESS, KEY, FIELDS);
        assertThat(tools.jsonPath().getList(schema + "required", String.class))
            .containsExactly(ADDRESS, FIELDS);
        assertThat(tools.jsonPath().getBoolean(schema + "additionalProperties")).isFalse();
        assertThat(tools.jsonPath().getMap(schema + "properties.fields.properties").keySet())
            .containsExactly(FIELD, ReplacedAddedCalls.FLAG, ReplacedAddedCalls.KIND,
                ReplacedAddedCalls.MAP, ReplacedAddedCalls.LIST);
        assertThat(tools.jsonPath().getList(schema + "properties.fields.properties."
            + ReplacedAddedCalls.KIND + ".enum", String.class)).containsExactly("short", "long");
        assertThat(tools.jsonPath().getString(schema + "properties.fields.properties."
            + FIELD + ".type")).isEqualTo("string");
        assertThat(tools.jsonPath().getList(schema + "properties.fields.required",
            String.class)).containsExactly(FIELD);
        assertThat(tools.jsonPath().getBoolean(schema
            + "properties.fields.additionalProperties")).isFalse();
    }

    /**
     * R2: the call over MCP writes the value, which stands in force in the read
     * of the instance, and the trace shows one act {@code added_call} with the
     * call's name and its permission as text.
     */
    @Test
    void the_call_over_mcp_writes_the_value_and_the_act_added_call() {
        String address = started("added-mcp");
        List<String> lines = new java.util.ArrayList<>();
        Map<String, Object> answer = new LinkedHashMap<>();
        LogLines.of(PlatformLog.class, () -> answer.putAll(InstanceWire.answer(
                mcp(address, "zz-summary-mcp", null))))
            .forEach(line -> lines.add(LogLines.text(line)));

        assertThat(lines).as("RED STATE, observed: the capture sees the line of the write, "
                + "naming the call, so its silence on the value below is no capture that saw "
                + "nothing")
            .filteredOn(line -> line.startsWith("written: ") && line.contains(TOOL)).hasSize(1);
        assertThat(lines).as("no line carries the value or the selector (DEC-0056/C21)")
            .noneMatch(line -> line.contains("zz-summary-mcp")
                || line.contains(address.split("/")[3]));

        assertThat(answer.get(ADDRESS)).isEqualTo(address);
        assertThat(Mcp.field(answer, "state")).isEqualTo("running");
        assertThat(inForce(address)).as("the value written stands in force")
            .isEqualTo("zz-summary-mcp");
        assertThat(traced(address, false)).as("the trace ends on the act of the call")
            .containsExactly("added_call " + CALL + " " + PERMISSION);
        assertThat(acts(address)).containsExactly("start", "added_call " + CALL + " "
            + PERMISSION);
        assertThat(part.made()).as("the part was handed the call once").hasSize(1);
        assertThat(part.made().get(0).arguments()).containsExactly(
            Map.entry(FIELD, "zz-summary-mcp"));
        assertThat(part.made().get(0).instance().complete()).isEqualTo(address);
    }

    // =======================================================================
    // R3: REST
    // =======================================================================

    /** R3: the same over the custom method on the address of the instance. */
    @Test
    void the_call_over_rest_writes_the_value_and_the_act_added_call() {
        String address = started("added-rest");
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put(FIELD, "zz-summary-rest");
        fields.put(ReplacedAddedCalls.FLAG, true);
        fields.put(ReplacedAddedCalls.KIND, "short");
        fields.put(ReplacedAddedCalls.MAP, Map.of("k", "v"));
        fields.put(ReplacedAddedCalls.LIST, List.of("ref-1"));
        Response answered = rest(address, Map.of(FIELDS, fields), null);

        assertThat(answered.statusCode()).as(answered.asString()).isEqualTo(200);
        assertThat(answered.jsonPath().getString(ADDRESS)).isEqualTo(address);
        assertThat(answered.getHeader("ETag"))
            .contains(answered.jsonPath().getString("conflict_token"));
        assertThat(inForce(address)).isEqualTo("zz-summary-rest");
        assertThat(part.made().get(0).arguments()).as("every argument handed on by its name")
            .isEqualTo(fields);
        assertThat(traced(address, true)).containsExactly("added_call " + CALL + " "
            + PERMISSION);
        assertThat(acts(address)).containsExactly("start", "added_call " + CALL + " "
            + PERMISSION);
    }

    // =======================================================================
    // R4: the form, on both surfaces
    // =======================================================================

    /**
     * R4: an unknown argument at the top level and under {@code fields}, a
     * missing required one and one of the wrong type are refused with the
     * codes of the code table, on both surfaces, naming what is accepted and
     * never what arrived; nothing is written, and the part is not handed the
     * call.
     */
    @Test
    void the_form_is_checked_on_both_surfaces_and_a_refused_call_writes_nothing() {
        String address = started("added-form");
        Map<String, String> before = ProbeStore.fingerprint();

        Map<String, Object> topUnknown = new LinkedHashMap<>();
        topUnknown.put(FIELDS, Map.of(FIELD, "x"));
        topUnknown.put(UNDECLARED, "x");
        Map<String, Object> fieldUnknown = Map.of(FIELDS, Map.of(FIELD, "x", UNDECLARED, "x"));
        Map<String, Object> missing = Map.of(FIELDS, Map.of());
        Map<String, Object> mistyped = Map.of(FIELDS, Map.of(FIELD, 12));
        List<Map<String, Object>> invalid = List.of(Map.of(FIELDS, "zz-no-object"),
            Map.of(FIELDS, Map.of(FIELD, "x", ReplacedAddedCalls.FLAG, "zz-yes")),
            Map.of(FIELDS, Map.of(FIELD, "x", ReplacedAddedCalls.KIND, "zz-medium")),
            Map.of(FIELDS, Map.of(FIELD, "x", ReplacedAddedCalls.MAP, "zz-no-map")),
            Map.of(FIELDS, Map.of(FIELD, "x", ReplacedAddedCalls.LIST, "zz-no-list")),
            Map.of(FIELDS, Map.of(FIELD, "x", ReplacedAddedCalls.LIST, List.of(12))),
            Map.of(FIELDS, Map.of(FIELD, "x", ReplacedAddedCalls.LIST, List.of("   "))));

        for (boolean overRest : List.of(false, true)) {
            String call = overRest ? CALL : TOOL;
            Map<String, Object> unknown = refused(address, topUnknown, overRest);
            assertThat(unknown.get(REASON)).isEqualTo("ARGUMENT_UNKNOWN");
            assertThat(data(unknown).get(ATTEMPTED)).isEqualTo(call);
            assertThat(data(unknown).get(ACCEPTS)).as("what the call takes at the top level")
                .isEqualTo(List.of(ADDRESS, KEY, FIELDS));
            Map<String, Object> under = refused(address, fieldUnknown, overRest);
            assertThat(under.get(REASON)).isEqualTo("ARGUMENT_UNKNOWN");
            assertThat(data(under).get(ACCEPTS)).as("what the call takes under fields")
                .isEqualTo(List.of("fields." + FIELD, "fields." + ReplacedAddedCalls.FLAG,
                    "fields." + ReplacedAddedCalls.KIND, "fields." + ReplacedAddedCalls.MAP,
                    "fields." + ReplacedAddedCalls.LIST));
            assertThat(String.valueOf(unknown) + under).doesNotContain(UNDECLARED);
            assertThat(refused(address, missing, overRest).get(REASON))
                .isEqualTo("ARGUMENT_MISSING");
            assertThat(refused(address, mistyped, overRest).get(REASON))
                .isEqualTo("ARGUMENT_INVALID");
            for (Map<String, Object> arguments : invalid) {
                Map<String, Object> refusal = refused(address, arguments, overRest);
                assertThat(refusal.get(REASON)).as(String.valueOf(arguments))
                    .isEqualTo("ARGUMENT_INVALID");
                assertThat(String.valueOf(refusal)).as("names no value it was sent")
                    .doesNotContain("zz-");
            }
        }

        assertThat(ProbeStore.fingerprint()).as("no refused call wrote anything")
            .isEqualTo(before);
        assertThat(part.made()).as("and the part was handed none of them").isEmpty();
    }

    // =======================================================================
    // R5: the scope and the permission
    // =======================================================================

    /**
     * R5: a scope the caller does not see is {@code NOT_FOUND}, before the
     * permission, for a caller with the permission and one without; a caller
     * without the permission is refused {@code ROLE_INSUFFICIENT} with the
     * calls open to it; and a token that carries the name of the permission
     * in its scope claim is refused alike, since no source of the service
     * grants it (D15 (2)). Nothing is written.
     */
    @Test
    void an_unseen_scope_is_not_found_and_a_caller_without_the_permission_is_refused() {
        String address = started("added-permission");
        String unseen = address.replace("://" + InstanceWire.SLUG + "/",
            "://zz-unseen-scope-4410/");
        Map<String, String> before = ProbeStore.fingerprint();

        for (boolean overRest : List.of(false, true)) {
            holding();
            assertThat(refused(unseen, Map.of(FIELDS, Map.of(FIELD, "x")), overRest)
                .get(REASON)).as("an unseen scope, with the permission").isEqualTo(NOT_FOUND);
            as(false, false);
            assertThat(refused(unseen, Map.of(FIELDS, Map.of(FIELD, "x")), overRest)
                .get(REASON)).as("an unseen scope, without it").isEqualTo(NOT_FOUND);

            Map<String, Object> without = refused(address, Map.of(FIELDS, Map.of(FIELD, "x")),
                overRest);
            assertThat(without.get(REASON)).isEqualTo(ROLE_INSUFFICIENT);
            assertThat(data(without).get(ATTEMPTED)).isEqualTo(overRest ? CALL : TOOL);
            assertThat(steps(data(without))).as("the calls open to the caller on the instance")
                .isEqualTo(overRest ? restNames(CORE_STEPS) : CORE_STEPS);

            as(false, true);
            assertThat(refused(address, Map.of(FIELDS, Map.of(FIELD, "x")), overRest)
                .get(REASON)).as("a scope claim naming the permission grants nothing")
                .isEqualTo(ROLE_INSUFFICIENT);

            as(false, false, READER);
            assertThat(refused(address, Map.of(FIELDS, Map.of(FIELD, "x")), overRest)
                .get(REASON)).as("a caller with read permissions alone, as for a core call")
                .isEqualTo("SCOPE_READ_ONLY");
        }

        assertThat(ProbeStore.fingerprint()).as("no refused call wrote anything")
            .isEqualTo(before);
        assertThat(part.made()).isEmpty();
    }

    // =======================================================================
    // R6: the idempotency key
    // =======================================================================

    /**
     * R6: a repeat with the same key and the same arguments answers the
     * instance the first call wrote, as it stands now, and writes no second
     * act, over MCP with the argument and over REST with the header (C10.4;
     * nothing acted between, so it stands as the first call answered it); the
     * same key with other arguments is refused, and writes nothing.
     */
    @Test
    void a_repeat_with_the_same_key_answers_the_instance_and_writes_once() {
        String address = started("added-key");
        String key = "zz-key-" + InstanceWire.suffix();

        Map<String, Object> first = InstanceWire.answer(mcp(address, "zz-once", key));
        Map<String, Object> repeat = InstanceWire.answer(mcp(address, "zz-once", key));
        assertThat(repeat).as("the repeat answers the instance, as the first call left it")
            .isEqualTo(first);
        assertThat(acts(address)).containsExactly("start", "added_call " + CALL + " "
            + PERMISSION);
        assertThat(part.made()).as("the repeat is not handed to the part").hasSize(1);

        Map<String, String> before = ProbeStore.fingerprint();
        assertThat(Mcp.reason(mcp(address, "zz-other", key)))
            .isEqualTo("IDEMPOTENCY_KEY_REUSED");
        assertThat(ProbeStore.fingerprint()).isEqualTo(before);

        String restKey = "zz-key-rest-" + InstanceWire.suffix();
        Response once = rest(address, Map.of(FIELDS, Map.of(FIELD, "zz-rest-once")), restKey);
        Response again = rest(address, Map.of(FIELDS, Map.of(FIELD, "zz-rest-once")), restKey);
        assertThat(List.of(once.statusCode(), again.statusCode())).containsExactly(200, 200);
        assertThat(again.jsonPath().getMap("$")).isEqualTo(once.jsonPath().getMap("$"));
        assertThat(acts(address)).filteredOn(act -> act.startsWith(ADDED_CALL)).hasSize(2);
        Response other = rest(address, Map.of(FIELDS, Map.of(FIELD, "zz-rest-other")), restKey);
        assertThat(other.jsonPath().getString(REASON)).isEqualTo("IDEMPOTENCY_KEY_REUSED");
        assertThat(inForce(address)).isEqualTo("zz-rest-once");

        Map<String, String> unchanged = ProbeStore.fingerprint();
        Response inTheBody = rest(address, Map.of(KEY, "zz-key-body",
            FIELDS, Map.of(FIELD, "x")), null);
        Response inTheQuery = given().contentType(ContentType.JSON)
            .body(Map.of(FIELDS, Map.of(FIELD, "x")))
            .post(InstanceWire.path(address) + ":" + CALL + "?" + KEY + "=zz-key-query");
        assertThat(List.of(inTheBody.jsonPath().getString(REASON),
                inTheQuery.jsonPath().getString(REASON)))
            .as("on REST the key travels in its header and nowhere else")
            .containsExactly("ARGUMENT_UNKNOWN", "ARGUMENT_UNKNOWN");
        assertThat(ProbeStore.fingerprint()).isEqualTo(unchanged);
    }

    /**
     * R6: a call that writes no act spends its key all the same, on no act and
     * no task, under the runtime role; its repeat answers the instance and is
     * not handed to the part, and the key with other arguments is refused.
     */
    @Test
    void a_call_that_writes_nothing_spends_its_key_on_no_act() {
        String address = started("added-key-nothing");
        String key = "zz-key-nothing-" + InstanceWire.suffix();
        part.writeNothing();

        Map<String, Object> first = InstanceWire.answer(mcp(address, "zz-nothing", key));
        List<Map<String, Object>> keys = InstanceWire.rows("SELECT task_id, act_id, "
            + "argument_digest IS NOT NULL AS digested FROM dispatch.idempotency_key "
            + "WHERE caller_subject = ? AND idempotency_key = ?", InstanceWire.SUBJECT, key);
        assertThat(keys).as("one key").hasSize(1);
        assertThat(keys.get(0)).as("hung on no act and no task, held against the arguments")
            .containsEntry("task_id", null).containsEntry("act_id", null)
            .containsEntry("digested", true);
        assertThat(InstanceWire.answer(mcp(address, "zz-nothing", key))).isEqualTo(first);
        assertThat(part.made()).as("the repeat is not handed to the part").hasSize(1);
        assertThat(Mcp.reason(mcp(address, "zz-something", key)))
            .isEqualTo("IDEMPOTENCY_KEY_REUSED");
        assertThat(acts(address)).containsExactly("start");
    }

    // =======================================================================
    // R7: next
    // =======================================================================

    /**
     * R7: on a running instance {@code next} names the call, with its text,
     * for a caller holding the permission and not for one without, in the
     * names of each surface; on a closed instance it does not name it.
     */
    @Test
    void next_names_the_call_in_its_states_for_a_caller_with_the_permission() {
        String address = started("added-next");

        Map<String, Object> read = readOverMcp(address);
        assertThat(Mcp.nextCalls(read)).as("the core's calls first, the added one after them")
            .endsWith(TOOL).containsAll(CORE_STEPS);
        assertThat(nextDoes(read, TOOL)).isEqualTo(ReplacedAddedCalls.NEXT);
        Response overRest = given().get(InstanceWire.path(address));
        assertThat(overRest.jsonPath().getList("next.call", String.class)).endsWith(CALL);

        as(false, false);
        assertThat(Mcp.nextCalls(readOverMcp(address))).as("not for a caller without it")
            .isEqualTo(CORE_STEPS);

        holding();
        InstanceWire.answer(InstanceWire.mcp("dispatch_conclude", Map.of(ADDRESS, address,
            "conflict_token", InstanceWire.token(read), FIELDS, Map.of("text", "done"))));
        assertThat(Mcp.nextCalls(readOverMcp(address))).as("nor on a closed instance")
            .isEmpty();
    }

    // =======================================================================
    // R8: a refusal of the part or of the port
    // =======================================================================

    /**
     * R8: the part refuses, before it writes and after it wrote through the
     * port; the port refuses a closed instance. Each refusal leaves no act, no
     * value and no row of the key behind, and names no value.
     */
    @Test
    void a_refusal_of_the_part_or_of_the_port_writes_nothing() {
        String address = started("added-refused");
        Map<String, String> before = ProbeStore.fingerprint();

        for (ReplacedAddedCalls.Refusing when : List.of(
                ReplacedAddedCalls.Refusing.BEFORE_WRITING,
                ReplacedAddedCalls.Refusing.AFTER_WRITING)) {
            part.refuse(when);
            Response refused = mcp(address, "zz-refused-value", "zz-key-" + InstanceWire.suffix());
            assertThat(Mcp.reason(refused)).as(when.name()).isEqualTo("ARGUMENT_INVALID");
            assertThat(data(Mcp.refusal(refused)).get("offenders")).as(when.name())
                .isEqualTo(List.of(ReplacedAddedCalls.REFUSED_PATH));
            assertThat(refused.asString()).doesNotContain("zz-refused-value");
            assertThat(ProbeStore.fingerprint()).as(when.name()
                + ": no act, no value and no key stay written").isEqualTo(before);
        }
        assertThat(part.made()).as("the part was handed both calls").hasSize(2);

        part.reset();
        Map<String, Object> read = readOverMcp(address);
        InstanceWire.answer(InstanceWire.mcp("dispatch_conclude", Map.of(ADDRESS, address,
            "conflict_token", InstanceWire.token(read), FIELDS, Map.of("text", "done"))));
        Map<String, String> closed = ProbeStore.fingerprint();
        Response onClosed = mcp(address, "zz-late", "zz-key-" + InstanceWire.suffix());
        assertThat(Mcp.reason(onClosed)).as("the port refuses a closed instance")
            .isEqualTo("TRANSITION_REFUSED");
        assertThat(ProbeStore.fingerprint()).isEqualTo(closed);
    }

    // =======================================================================
    // R10, R11: a refusal of the permission and what it names
    // =======================================================================

    /**
     * R10: a caller that sees the scope and holds a core step of a running
     * instance without a scope, but neither {@code dispatch.instance.read}
     * nor that step over the scope, is refused an added call and a core call
     * on the instance as on an address where the scope holds no instance:
     * the same code, no {@code next}, the same body but for the address, on
     * both surfaces (C8.7: a refusal says no more of an object the caller may
     * not read than of an absent one). Nothing is written.
     */
    @Test
    void a_refusal_without_the_read_over_the_scope_says_nothing_of_the_instance() {
        String address = started("added-unread");
        String absent = address.substring(0, address.lastIndexOf('/') + 1) + "999999";
        holdingOnly(Set.of(REFER), Set.of());
        Map<String, String> before = ProbeStore.fingerprint();

        for (boolean overRest : List.of(false, true)) {
            for (boolean added : List.of(true, false)) {
                String which = (overRest ? "REST " : "MCP ") + (added ? "added" : "core");
                Response running = refusedCall(address, overRest, added);
                Response none = refusedCall(absent, overRest, added);
                Map<String, Object> refusal = envelope(running, overRest);
                assertThat(refusal.get(REASON)).as(which).isEqualTo(ROLE_INSUFFICIENT);
                assertThat(envelope(none, overRest).get(REASON)).as(which)
                    .isEqualTo(ROLE_INSUFFICIENT);
                assertThat(steps(data(refusal))).as(which + ": no step of the instance")
                    .isEmpty();
                assertThat(running.statusCode()).as(which).isEqualTo(none.statusCode());
                assertThat(withoutAddress(running.asString(), address)).as(which
                        + ": the body says nothing an absent instance would not")
                    .isEqualTo(withoutAddress(none.asString(), absent));
            }
        }

        assertThat(ProbeStore.fingerprint()).as("no refused call wrote anything")
            .isEqualTo(before);
        assertThat(part.made()).isEmpty();
    }

    /**
     * R11: a caller holding {@code dispatch.instance.read} and {@code
     * dispatch.instance.refer} over the scope, and {@code
     * dispatch.instance.conclude} only without a scope, refused an added call
     * or {@code conclude}, is named in {@code next} the steps whose permission
     * it holds over the scope, and not {@code conclude}, on both surfaces. A
     * read is not a refusal and answers its {@code next} as before. A caller
     * holding the read and the added call's permission over the scope, and
     * {@code dispatch.instance.refer} only without a scope, refused {@code
     * conclude}, is named the added call alone.
     */
    @Test
    void a_refusal_names_only_the_steps_held_over_the_scope() {
        String address = started("added-read");
        String token = InstanceWire.token(readOverMcp(address));
        holdingOnly(Set.of(READ, REFER, CONCLUDE), Set.of(READ, REFER));
        List<String> held = List.of("dispatch_reference_attach", "dispatch_reference_detach");

        for (boolean overRest : List.of(false, true)) {
            Map<String, Object> added = envelope(refusedCall(address, overRest, true), overRest);
            assertThat(added.get(REASON)).isEqualTo(ROLE_INSUFFICIENT);
            assertThat(steps(data(added))).as("the steps held over the scope")
                .isEqualTo(overRest ? restNames(held) : held);

            Response concluding = overRest
                ? InstanceWire.rest(address, "conclude", Map.of(FIELDS, Map.of("text", "t")),
                    token)
                : InstanceWire.mcp("dispatch_conclude", Map.of(ADDRESS, address,
                    "conflict_token", token, FIELDS, Map.of("text", "t")));
            Map<String, Object> core = envelope(concluding, overRest);
            assertThat(core.get(REASON)).isEqualTo(ROLE_INSUFFICIENT);
            assertThat(steps(data(core))).as("and alike for a core call")
                .isEqualTo(overRest ? restNames(held) : held);
        }

        assertThat(Mcp.nextCalls(readOverMcp(address)))
            .as("the read keeps its next: only the refusal is narrowed to the scope")
            .isEqualTo(List.of("dispatch_conclude", "dispatch_reference_attach",
                "dispatch_reference_detach"));

        holdingOnly(Set.of(READ, REFER), Set.of(READ, PERMISSION));
        for (boolean overRest : List.of(false, true)) {
            Response concluding = overRest
                ? InstanceWire.rest(address, "conclude", Map.of(FIELDS, Map.of("text", "t")),
                    token)
                : InstanceWire.mcp("dispatch_conclude", Map.of(ADDRESS, address,
                    "conflict_token", token, FIELDS, Map.of("text", "t")));
            Map<String, Object> core = envelope(concluding, overRest);
            assertThat(core.get(REASON)).isEqualTo(ROLE_INSUFFICIENT);
            assertThat(steps(data(core)))
                .as("an added call whose permission the caller holds over the scope is named")
                .isEqualTo(List.of(overRest ? CALL : TOOL));
        }
        assertThat(part.made()).isEmpty();
    }

    // =======================================================================
    // R13, R14: the idempotency key
    // =======================================================================

    /**
     * R13: the same key with numbers that differ only past the precision of a
     * double, {@code 9007199254740993} and {@code 9007199254740992}, is no
     * repeat: the second call is refused {@code IDEMPOTENCY_KEY_REUSED},
     * writes nothing and is not handed to the part, on both surfaces. {@code
     * 1.0} and {@code 1} are one number, and their calls a repeat.
     */
    @Test
    void numbers_that_differ_exactly_are_no_repeat() {
        String address = started("added-numbers");

        for (boolean overRest : List.of(false, true)) {
            String key = "zz-key-exact-" + InstanceWire.suffix();
            Response first = withExtra(address, key, 9007199254740993L, overRest);
            assertThat(envelope(first, overRest)).as("the first call is answered")
                .doesNotContainKey(REASON);
            Map<String, String> before = ProbeStore.fingerprint();
            assertThat(envelope(withExtra(address, key, 9007199254740992L, overRest), overRest)
                .get(REASON)).as(overRest ? "REST" : "MCP").isEqualTo("IDEMPOTENCY_KEY_REUSED");
            assertThat(ProbeStore.fingerprint()).isEqualTo(before);
        }
        assertThat(part.made()).as("each first call once, neither second call").hasSize(2);

        String key = "zz-key-one-" + InstanceWire.suffix();
        Map<String, Object> decimal = InstanceWire.answer(withExtra(address, key, 1.0, false));
        Map<String, Object> integer = InstanceWire.answer(withExtra(address, key, 1, false));
        assertThat(integer).as("1.0 and 1 are a repeat").isEqualTo(decimal);
        assertThat(part.made()).as("the repeat is not handed to the part").hasSize(3);
    }

    /**
     * Two texts that differ only in an unpaired surrogate, each sent as the
     * JSON escape of the code unit U+D800 or U+D801, which the decoder of
     * either surface takes as the one code unit it names: the first call is
     * answered, and the second under the same key is no repeat but refused
     * {@code IDEMPOTENCY_KEY_REUSED}, writes nothing and is not handed to the
     * part, on both surfaces. Written into UTF-8 as they stand, both texts
     * would become the same replacement byte and their digests one.
     */
    @Test
    void texts_that_differ_in_an_unpaired_surrogate_are_no_repeat() {
        String address = started("added-surrogate");

        for (boolean overRest : List.of(false, true)) {
            String key = "zz-key-surrogate-" + InstanceWire.suffix();
            Response first = escaped(address, key, "\\ud800", overRest);
            assertThat(envelope(first, overRest))
                .as("the decoder takes the escape of an unpaired surrogate: answered, %s",
                    first.asString())
                .doesNotContainKey(REASON);
            Map<String, String> before = ProbeStore.fingerprint();
            assertThat(envelope(escaped(address, key, "\\ud801", overRest), overRest)
                .get(REASON)).as(overRest ? "REST" : "MCP").isEqualTo("IDEMPOTENCY_KEY_REUSED");
            assertThat(ProbeStore.fingerprint()).isEqualTo(before);
        }
        assertThat(part.made()).as("each first call once, neither second call").hasSize(2);
    }

    /**
     * R14: a repeat after another act on the instance writes no second act and
     * is not handed to the part again; it answers the instance as it stands
     * now, after the other act (C10.4). This held before; the probe shows it.
     */
    @Test
    void a_repeat_after_another_act_answers_the_instance_as_it_stands_now() {
        String address = started("added-after");
        String key = "zz-key-after-" + InstanceWire.suffix();

        Map<String, Object> first = InstanceWire.answer(mcp(address, "zz-after", key));
        Map<String, Object> attached = InstanceWire.answer(InstanceWire.mcp(
            "dispatch_reference_attach", Map.of(ADDRESS, address, FIELDS, ATTACHED)));
        Map<String, String> before = ProbeStore.fingerprint();
        Map<String, Object> repeat = InstanceWire.answer(mcp(address, "zz-after", key));

        assertThat(ProbeStore.fingerprint()).as("the repeat writes nothing").isEqualTo(before);
        assertThat(part.made()).as("and is not handed to the part again").hasSize(1);
        assertThat(acts(address)).containsExactly("start", "added_call " + CALL + " "
            + PERMISSION, "refer");
        assertThat(InstanceWire.token(attached)).as("the other act moved the token on")
            .isNotEqualTo(InstanceWire.token(first));
        assertThat(repeat).as("the instance as it stands after the other act")
            .isEqualTo(attached);
    }

    // -----------------------------------------------------------------------

    /**
     * Calls as the probing member holding the permissions named in {@code
     * plain} without a scope, as the actor reads them, and those named in
     * {@code overTheScope} over the probing scope, as a call checks them; no
     * realm role.
     */
    private void holdingOnly(Set<String> plain, Set<String> overTheScope) {
        identity.setTestIdentity(QuarkusSecurityIdentity.builder()
            .setPrincipal(new QuarkusPrincipal(InstanceWire.SUBJECT))
            .addPermissionChecker(required -> Uni.createFrom().item(
                required instanceof ai.kumbuka.dispatch.domain.ScopePermission scoped
                    ? InstanceWire.SLUG.equals(scoped.scope())
                        && overTheScope.contains(scoped.getName())
                    : required instanceof StringPermission named
                        && plain.contains(named.getName())))
            .build());
    }

    /** The added call or {@code reference_attach} on the address, over either surface. */
    private static Response refusedCall(String address, boolean overRest, boolean added) {
        if (added) {
            return overRest ? rest(address, Map.of(FIELDS, Map.of(FIELD, "x")), null)
                : mcp(address, "x", null);
        }
        return overRest ? InstanceWire.rest(address, "reference_attach",
                Map.of(FIELDS, ATTACHED), null)
            : InstanceWire.mcp("dispatch_reference_attach", Map.of(ADDRESS, address,
                FIELDS, ATTACHED));
    }

    /** The refusal's envelope, or the answer, of a call over either surface. */
    private static Map<String, Object> envelope(Response response, boolean overRest) {
        return overRest ? InstanceWire.object(response, "$")
            : InstanceWire.object(response, "result.structuredContent");
    }

    /** A body with the address it names, and its path form, written as one placeholder. */
    private static String withoutAddress(String body, String address) {
        return body.replace(address, "<address>")
            .replace(InstanceWire.path(address), "<address>");
    }

    /** The added call with a number under its object argument, with the key given. */
    private static Response withExtra(String address, String key, Number number,
                                      boolean overRest) {
        Map<String, Object> fields = Map.of(FIELD, "zz-number",
            ReplacedAddedCalls.MAP, Map.of("n", number));
        if (overRest) {
            return rest(address, Map.of(FIELDS, fields), key);
        }
        return InstanceWire.mcp(TOOL, Map.of(ADDRESS, address, KEY, key, FIELDS, fields));
    }

    /**
     * The call with a text under a key of {@code extras} written into the
     * body as the JSON text given, unread by the client, so that an escape
     * travels as an escape.
     */
    private static Response escaped(String address, String key, String json,
                                    boolean overRest) {
        String fields = "{\"" + FIELD + "\":\"zz-escaped\",\"" + ReplacedAddedCalls.MAP
            + "\":{\"t\":\"" + json + "\"}}";
        if (overRest) {
            return given().contentType(ContentType.JSON).header("Idempotency-Key", key)
                .body("{\"" + FIELDS + "\":" + fields + "}")
                .post(InstanceWire.path(address) + ":" + CALL);
        }
        return given().contentType(ContentType.JSON)
            .body("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/call\",\"params\":"
                + "{\"name\":\"" + TOOL + "\",\"arguments\":{\"" + ADDRESS + "\":\"" + address
                + "\",\"" + KEY + "\":\"" + key + "\",\"" + FIELDS + "\":" + fields + "}}}")
            .post("/mcp");
    }

    /** Calls as the probing member holding the console role and the permission of the call. */
    private void holding() {
        as(true, false);
    }

    private void as(boolean holding, boolean claimed) {
        as(holding, claimed, CONSOLE);
    }

    /**
     * Calls as the probing member under the realm role given; holding the
     * permission of the call where {@code holding}, granted by a checker of
     * the test's over the probing scope; and with the name of the permission
     * in the token's scope claim where {@code claimed}, as quarkus-oidc maps
     * a scope claim into permissions of the identity.
     */
    private void as(boolean holding, boolean claimed, String role) {
        var builder = QuarkusSecurityIdentity.builder()
            .setPrincipal(new QuarkusPrincipal(InstanceWire.SUBJECT))
            .addRole(role);
        if (claimed) {
            builder.addPermissionsAsString(Set.of(PERMISSION));
        }
        SecurityIdentity caller = InterimRolePermissions.withPermissions(builder.build());
        if (holding) {
            caller = QuarkusSecurityIdentity.builder(caller)
                .addPermissionChecker(required -> Uni.createFrom().item(
                    required instanceof ai.kumbuka.dispatch.domain.ScopePermission scoped
                        && PERMISSION.equals(scoped.getName())
                        && InstanceWire.SLUG.equals(scoped.scope())))
                .build();
        }
        identity.setTestIdentity(caller);
    }

    /** A running instance of a planted selector, started by the console; its address. */
    private static String started(String prefix) {
        return InstanceWire.started(InstanceWire.plant(prefix).selector());
    }

    /** The call over MCP with the summary given, and the key where one is given. */
    private static Response mcp(String address, String summary, @Nullable String key) {
        Map<String, Object> arguments = new LinkedHashMap<>();
        arguments.put(ADDRESS, address);
        if (key != null) {
            arguments.put(KEY, key);
        }
        arguments.put(FIELDS, Map.of(FIELD, summary));
        return InstanceWire.mcp(TOOL, arguments);
    }

    /** The call over REST with the body given, and the key in its header where one is given. */
    private static Response rest(String address, Map<String, Object> body, @Nullable String key) {
        RequestSpecification request = given().contentType(ContentType.JSON).body(body);
        if (key != null) {
            request = request.header("Idempotency-Key", key);
        }
        return request.post(InstanceWire.path(address) + ":" + CALL);
    }

    /** The envelope of a refused call over either surface, with the arguments given. */
    private static Map<String, Object> refused(String address, Map<String, Object> arguments,
                                               boolean overRest) {
        if (overRest) {
            Response refused = rest(address, arguments, null);
            assertThat(refused.statusCode()).as(refused.asString()).isGreaterThanOrEqualTo(400);
            return InstanceWire.object(refused, "$");
        }
        Map<String, Object> withAddress = new LinkedHashMap<>(arguments);
        withAddress.put(ADDRESS, address);
        return InstanceWire.refusal(InstanceWire.mcp(TOOL, withAddress));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> data(Map<String, Object> refusal) {
        return (Map<String, Object>) refusal.get("data");
    }

    /** The calls of the steps of a refusal's {@code data.next}. */
    @SuppressWarnings("unchecked")
    private static List<String> steps(Map<String, Object> data) {
        return ((List<Map<String, Object>>) data.get("next")).stream()
            .map(step -> String.valueOf(step.get("call"))).toList();
    }

    private static List<String> restNames(List<String> tools) {
        return tools.stream().map(tool -> tool.substring("dispatch_".length())).toList();
    }

    /** The read of an instance over MCP. */
    private static Map<String, Object> readOverMcp(String address) {
        return InstanceWire.answer(InstanceWire.mcp("dispatch_read", Map.of(ADDRESS, address)));
    }

    /** What a step of {@code next} says the call does. */
    @SuppressWarnings("unchecked")
    private static String nextDoes(Map<String, Object> answer, String call) {
        return ((List<Map<String, Object>>) answer.get("next")).stream()
            .filter(step -> call.equals(step.get("call")))
            .map(step -> String.valueOf(step.get("does")))
            .findFirst().orElseThrow();
    }

    /** The value in force of the written field, as the read of the instance answers it. */
    @SuppressWarnings("unchecked")
    private static @Nullable String inForce(String address) {
        Map<String, Object> fields = (Map<String, Object>) readOverMcp(address).get(FIELDS);
        return ((List<Map<String, Object>>) fields.get("values")).stream()
            .filter(value -> FIELD.equals(value.get("field")))
            .map(value -> String.valueOf(value.get("value")))
            .findFirst().orElse(null);
    }

    /** The acts of the trace after the start, each as its kind, its call name and its permission. */
    @SuppressWarnings("unchecked")
    private static List<String> traced(String address, boolean overRest) {
        List<Map<String, Object>> objects = overRest
            ? given().get(InstanceWire.path(address) + ":read_trace").jsonPath().getList("objects")
            : (List<Map<String, Object>>) InstanceWire.answer(InstanceWire.mcp(
                "dispatch_read_trace", Map.of(ADDRESS, address))).get("objects");
        return objects.stream().filter(act -> !"start".equals(act.get("kind")))
            .map(act -> act.get("kind") + " " + act.get("call_name") + " " + act.get("permission"))
            .toList();
    }

    /** The acts of the instance as the store holds them, each as its kind and, for an added call, its name and permission. */
    private static List<String> acts(String address) {
        return InstanceWire.rows("SELECT kind, call_name, permission FROM dispatch.act "
                + "WHERE instance_id = ? ORDER BY sequence", InstanceWire.instanceId(address))
            .stream()
            .map(act -> ADDED_CALL.equals(act.get("kind"))
                ? act.get("kind") + " " + act.get("call_name") + " " + act.get("permission")
                : String.valueOf(act.get("kind")))
            .toList();
    }
}
