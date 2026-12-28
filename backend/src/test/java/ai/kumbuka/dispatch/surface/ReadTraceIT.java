/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import ai.kumbuka.dispatch.platform.PlatformFixture;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestIdentityAssociation;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code read_trace} on both surfaces: the trace of an instance read page by
 * page in each direction and under each sort, entry by entry against the acts
 * the store holds; the actor and the owner of each act, the acceptance by the
 * identity that delivered among them; the lapse of a hold, carried at its
 * claim and never as an entry of its own; the control of each kind; and every
 * refusal of the arguments of the read.
 *
 * <p>Every expectation is written here from the order: one entry per act of
 * the instance and of its tasks, in the order of the act sequence under both
 * sorts; an answer of {@code objects} and, but on its last page, {@code
 * next_cursor}; the owner of an act that names none is its actor; and a
 * refusal carries its code and the path of the argument concerned and never
 * the value the call sent. The acts are read back by SQL as the store holds
 * them, never through the mapping under test. Every value the trace or a
 * refusal must not repeat is marked {@code zz-}.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class ReadTraceIT {

    private static final String PREFIX = "dispatch_";
    private static final String CLAIM = PREFIX + "claim";
    private static final String ATTACH = PREFIX + "reference_attach";
    private static final String VERB = "read_trace";

    private static final String RECEIPT = "receipt";
    private static final String TITLE = "title";
    private static final String TEXT = "text";
    private static final String OUTCOME = "outcome";
    private static final String OFFENDERS = "offenders";

    private static final String OBJECTS = "objects";
    private static final String NEXT_CURSOR = "next_cursor";
    private static final String PAGE_SIZE = "page_size";
    private static final String AFTER = "after";
    private static final String SORT = "sort";
    private static final String DIRECTION = "direction";
    private static final String ASC = "asc";
    private static final String DESC = "desc";
    private static final String BY_ID = "id";
    private static final String BY_CREATED = "created_at";

    private static final String SEQUENCE = "sequence";
    private static final String KIND = "kind";
    private static final String TASK = "task";
    private static final String AT = "at";
    private static final String TO_STATE = "to_state";
    private static final String REFERS_TO = "refers_to";
    private static final String ACTOR = "actor";
    private static final String OWNER = "owner";
    private static final String PERMISSION = "permission";
    private static final String PATH = "path";
    private static final String LEASE_END = "lease_expires_at";
    private static final String LAPSED_AT = "lapsed_at";
    private static final String CLAIMED = "claim";
    private static final String DELIVER = "deliver";
    private static final String ACCEPT = "accept";
    private static final String VERDICT = "verdict";
    private static final String REFERENCE_KIND = "reference_kind";
    private static final String ITEM = "item";

    private static final String INVALID = "ARGUMENT_INVALID";
    private static final String PAGE_SIZE_REJECTED = "PAGE_SIZE_REJECTED";
    private static final String CURSOR_FOREIGN = "CURSOR_FOREIGN";

    /**
     * The members the entries this test reads may carry, and no other (none
     * of them an {@code added_call}): no text and no free fields.
     */
    private static final List<String> MEMBERS = List.of(SEQUENCE, KIND, TASK, AT, TO_STATE,
        REFERS_TO, ACTOR, OWNER, PERMISSION, PATH, "hold_reason", "not_before", OUTCOME,
        VERDICT, LEASE_END, REFERENCE_KIND, LAPSED_AT);

    /** The acts of an instance as the store holds them, the sub of the task where there is one. */
    private static final String ACTS = "SELECT a.sequence, a.kind, t.sub, a.at, a.to_state, "
        + "a.actor_subject, a.actor_owner_subject, a.permission, a.path, r.sequence AS refers "
        + "FROM dispatch.act a LEFT JOIN dispatch.act r ON r.id = a.refers_to_act_id "
        + "LEFT JOIN dispatch.task t ON t.id = a.task_id WHERE a.instance_id = ? "
        + "ORDER BY a.sequence";

    private static final String MARK = "zz-";
    private static final String REFERENCE = "zz-item-7731";

    @Inject TestIdentityAssociation identity;

    @BeforeEach
    void stage() {
        PlatformFixture.grantDirectoryAccess();
        ReadWire.stage();
    }

    // -----------------------------------------------------------------------
    // Paging, directions and sorts
    // -----------------------------------------------------------------------

    @Test
    void every_act_is_read_once_page_by_page_in_both_directions_and_under_both_sorts() {
        String instance = worked("trace-pages");
        List<Map<String, Object>> acts = actsOf(instance);
        assertThat(acts).as("an instance of more than one page of two").hasSizeGreaterThan(8);
        List<Map<String, Object>> backwards = new ArrayList<>(acts);
        Collections.reverse(backwards);

        for (Reading reading : List.of(new Reading(BY_ID, ASC, false),
                new Reading(BY_ID, DESC, true), new Reading(BY_CREATED, ASC, true),
                new Reading(BY_CREATED, DESC, false))) {
            List<Map<String, Object>> read = readAll(instance, reading);
            assertThat(read).extracting(entry -> entry.get(SEQUENCE))
                .as("%s: none twice", reading).doesNotHaveDuplicates();
            assertThat(read).extracting(ReadTraceIT::entryOf)
                .as("%s: every act once, in the order of its sequence, as the store holds it",
                    reading)
                .containsExactlyElementsOf(DESC.equals(reading.direction()) ? backwards : acts);
        }
    }

    // -----------------------------------------------------------------------
    // Actor and owner
    // -----------------------------------------------------------------------

    @Test
    void the_acceptance_by_the_delivering_identity_names_the_same_actor_and_owner() {
        SurfaceFixture.asBoth(identity);
        String selector = ReadWire.plant("trace-self");
        String instance = startedOf(selector);
        String task = String.valueOf(ReadWire.sent(selector, instance,
            Map.of(TITLE, "a task")).get(InstanceWire.ADDRESS));
        Map<String, Object> claimed = claim(task);
        Map<String, Object> delivered = ReadWire.on(PREFIX + DELIVER, claimed,
            holder(claimed, Map.of(TEXT, "the answer")));
        ReadWire.on(PREFIX + ACCEPT, delivered, Map.of());

        List<Map<String, Object>> trace = objects(InstanceWire.answer(whole(instance)));
        for (String kind : List.of(DELIVER, ACCEPT)) {
            assertThat(entry(trace, kind, task))
                .as("the %s by the identity holding both roles", kind)
                .containsEntry(ACTOR, SurfaceFixture.BOTH)
                .containsEntry(OWNER, SurfaceFixture.BOTH);
        }
        assertThat(trace).as("every act made under that identity, naming no other owner")
            .allSatisfy(entry -> assertThat(entry).containsEntry(ACTOR, SurfaceFixture.BOTH)
                .containsEntry(OWNER, SurfaceFixture.BOTH));
    }

    // -----------------------------------------------------------------------
    // The lapse of a hold
    // -----------------------------------------------------------------------

    @Test
    void a_lapsed_hold_is_carried_at_its_claim_and_is_no_entry_of_its_own() {
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        String selector = ReadWire.plant("trace-lapse");
        String instance = startedOf(selector);
        String lapsing = String.valueOf(ReadWire.sent(selector, instance,
            Map.of(TITLE, "lapsing")).get(InstanceWire.ADDRESS));
        String holding = String.valueOf(ReadWire.sent(selector, instance,
            Map.of(TITLE, "holding")).get(InstanceWire.ADDRESS));
        InstanceWire.as(identity, InstanceWire.EXECUTOR);
        claim(lapsing);
        claim(holding);
        PlatformFixture.run("UPDATE dispatch.lease SET expires_at = now() - interval '1 minute' "
            + "WHERE holding_id IN (SELECT id FROM dispatch.holding WHERE task_id = "
            + TaskWire.taskId(lapsing) + ")");

        List<Map<String, Object>> trace = objects(InstanceWire.answer(whole(instance)));
        Map<Long, Instant> ends = leaseEnds(instance);

        Map<String, Object> lapsed = entry(trace, CLAIMED, lapsing);
        Instant lapsedEnd = ends.get(number(lapsed.get(SEQUENCE)));
        assertThat(lapsedEnd).as("the lease of the claim, read by SQL").isNotNull();
        assertThat(Instant.parse(String.valueOf(lapsed.get(LAPSED_AT))))
            .as("the lapse at the end of the claim's lease").isEqualTo(lapsedEnd);
        assertThat(Instant.parse(String.valueOf(lapsed.get(LEASE_END)))).isEqualTo(lapsedEnd);

        Map<String, Object> held = entry(trace, CLAIMED, holding);
        assertThat(held).as("RED STATE, observed: a claim whose hold holds carries no lapse")
            .doesNotContainKey(LAPSED_AT);
        assertThat(Instant.parse(String.valueOf(held.get(LEASE_END))))
            .isEqualTo(ends.get(number(held.get(SEQUENCE))));
        assertThat(trace).as("one entry per act row, no lapse of its own")
            .hasSize((int) InstanceWire.single("SELECT count(*) FROM dispatch.act "
                + "WHERE instance_id = ?", InstanceWire.instanceId(instance)))
            .extracting(entry -> entry.get(KIND)).doesNotContain("lapse");
    }

    // -----------------------------------------------------------------------
    // The control of each kind
    // -----------------------------------------------------------------------

    @Test
    void each_kind_carries_its_control_and_no_entry_a_value_a_text_or_free_fields() {
        String instance = worked("trace-controls");
        Response read = whole(instance);
        List<Map<String, Object>> trace = objects(InstanceWire.answer(read));

        assertThat(kindOnce(trace, "hold")).containsEntry("hold_reason", "dependency");
        assertThat(kindOnce(trace, DELIVER)).containsEntry(VERDICT, "green")
            .containsEntry(OUTCOME, ReadWire.LABEL);
        assertThat(kindOnce(trace, "answer")).containsEntry(OUTCOME, "answered");
        assertThat(kindOnce(trace, "refer")).containsEntry(REFERENCE_KIND, ITEM);
        assertThat(kindOnce(trace, "unrefer")).containsEntry(REFERENCE_KIND, ITEM);

        Map<Long, Instant> ends = leaseEnds(instance);
        assertThat(ends).as("a lease each for claim, renew, resume and answer").hasSize(4);
        for (Map<String, Object> entry : trace) {
            Instant end = ends.get(number(entry.get(SEQUENCE)));
            Object carried = entry.get(LEASE_END);
            assertThat(carried == null ? null : Instant.parse(String.valueOf(carried)))
                .as("the end of the lease act %s started", entry.get(SEQUENCE)).isEqualTo(end);
        }
        assertThat(trace).as("no member beside the act's own and the control of its kind")
            .allSatisfy(entry -> assertThat(MEMBERS).containsAll(entry.keySet()));
        assertThat(read.asString())
            .as("no reference value, title, remark, question, answer, return, basis or free "
                + "field given in the calls")
            .doesNotContain(MARK);
    }

    // -----------------------------------------------------------------------
    // Refusals
    // -----------------------------------------------------------------------

    @Test
    void a_foreign_or_unreadable_cursor_is_refused_by_its_path_and_without_the_cursor() {
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        String selector = ReadWire.plant("trace-cursor");
        String own = referred(selector);
        String other = referred(selector);
        Object handedOut = InstanceWire.answer(trace(own, query(ASC, null), false))
            .get(NEXT_CURSOR);
        assertThat(handedOut).as("three acts, so a first page of two hands out a cursor")
            .isNotNull();
        String cursor = String.valueOf(handedOut);

        Map<String, Object> foreign = refused(other, query(ASC, cursor), CURSOR_FOREIGN, AFTER,
            cursor);
        assertThat(String.valueOf(foreign.get("message"))).contains("address");
        Map<String, Object> turned = refused(own, query(DESC, cursor), CURSOR_FOREIGN, AFTER,
            cursor);
        assertThat(String.valueOf(turned.get("message"))).contains(DIRECTION);
        refused(own, query(ASC, "zz-not-a-cursor"), "CURSOR_MALFORMED", AFTER, MARK);

        assertThat(InstanceWire.answer(trace(own, query(ASC, cursor), false)).get(OBJECTS))
            .as("RED STATE, observed: the cursor is taken for its instance and its direction")
            .isNotNull();
    }

    @Test
    void a_page_size_out_of_range_a_task_address_and_an_undeclared_sort_are_refused() {
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        String selector = ReadWire.plant("trace-arguments");
        String instance = referred(selector);
        String task = String.valueOf(ReadWire.sent(selector, instance,
            Map.of(TITLE, "a task")).get(InstanceWire.ADDRESS));

        refused(instance, Map.of(PAGE_SIZE, 0), PAGE_SIZE_REJECTED, PAGE_SIZE, "\"page_size\":0");
        refused(instance, Map.of(PAGE_SIZE, 201), PAGE_SIZE_REJECTED, PAGE_SIZE, "201");
        refused(instance, Map.of(PAGE_SIZE, 1.5), PAGE_SIZE_REJECTED, PAGE_SIZE, "1.5");
        refused(instance, Map.of(SORT, "zz-x"), "SORT_UNDECLARED", SORT, MARK);
        refused(instance, Map.of(DIRECTION, "zz-x"), INVALID, DIRECTION, MARK);
        refused(task, Map.of(), INVALID, InstanceWire.ADDRESS, task);

        refusedOverRest(instance, Map.of(PAGE_SIZE, 0), PAGE_SIZE_REJECTED, PAGE_SIZE);
        refusedOverRest(instance, Map.of(PAGE_SIZE, "1.5"), PAGE_SIZE_REJECTED, PAGE_SIZE);
        refusedOverRest(task, Map.of(), INVALID, InstanceWire.ADDRESS);

        assertThat(InstanceWire.answer(trace(instance, Map.of(PAGE_SIZE, 200), false)))
            .as("RED STATE, observed: the largest page size is taken")
            .containsKey(OBJECTS);
    }

    // -----------------------------------------------------------------------

    /** One way of reading a trace: its sort, its direction, and the surface. */
    private record Reading(String sort, String direction, boolean rest) {
    }

    /**
     * An instance worked through by the probing member: started, an item
     * referred to, a task sent, claimed, renewed, held for a dependency and
     * resumed, a question asked and answered, delivered and accepted, and the
     * item no longer referred to. Every title, remark, text and value is
     * marked; answers the instance's address.
     */
    private String worked(String prefix) {
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        String selector = ReadWire.plant(prefix);
        String instance = startedOf(selector);
        InstanceWire.answer(InstanceWire.mcp(ATTACH, reference(instance, REFERENCE)));
        String task = String.valueOf(ReadWire.sent(selector, instance,
            Map.of(TITLE, "zz-title-7731")).get(InstanceWire.ADDRESS));

        InstanceWire.as(identity, InstanceWire.EXECUTOR);
        Map<String, Object> claimed = claim(task);
        Map<String, Object> renewed = ReadWire.on(PREFIX + "renew", claimed,
            Map.of(RECEIPT, claimed.get(RECEIPT)));
        Map<String, Object> held = ReadWire.on(PREFIX + "hold", renewed, holder(claimed,
            Map.of("reason", "dependency", "remark", "zz-remark-7731")));
        Map<String, Object> resumed = ReadWire.on(PREFIX + "resume", held,
            Map.of(RECEIPT, claimed.get(RECEIPT)));
        Map<String, Object> asked = ReadWire.on(PREFIX + "ask", resumed, holder(claimed,
            Map.of("questions", List.of(AskCallsIT.none("zz-question-7731",
                "zz-asked-7731")))));

        InstanceWire.as(identity, InstanceWire.CONSOLE);
        Map<String, Object> answered = ReadWire.on(PREFIX + "answer", asked,
            Map.of(InstanceWire.FIELDS, Map.of(OUTCOME, "answered", "answers",
                List.of(Map.of("question", "zz-question-7731", TEXT, "zz-said-7731")))));

        InstanceWire.as(identity, InstanceWire.EXECUTOR);
        Map<String, Object> delivered = ReadWire.on(PREFIX + DELIVER, answered,
            holder(claimed, Map.of(TEXT, "zz-return-7731", VERDICT, "green",
                OUTCOME, ReadWire.LABEL, "translation_basis", "zz-basis-7731",
                "free_fields", Map.of("zz-free", "zz-free-value-7731"))));

        InstanceWire.as(identity, InstanceWire.CONSOLE);
        ReadWire.on(PREFIX + ACCEPT, delivered, Map.of());
        InstanceWire.answer(InstanceWire.mcp(PREFIX + "reference_detach",
            reference(instance, REFERENCE)));
        return instance;
    }

    /** An instance of three acts: its start and two references set, by the console. */
    private static String referred(String selector) {
        String instance = startedOf(selector);
        InstanceWire.answer(InstanceWire.mcp(ATTACH, reference(instance, "first-ref")));
        InstanceWire.answer(InstanceWire.mcp(ATTACH, reference(instance, "second-ref")));
        return instance;
    }

    private static String startedOf(String selector) {
        return String.valueOf(ReadWire.started(selector, Map.of(TITLE, "an instance"))
            .get(InstanceWire.ADDRESS));
    }

    private static Map<String, Object> reference(String instance, String value) {
        return Map.of(InstanceWire.ADDRESS, instance, InstanceWire.FIELDS,
            Map.of(KIND, ITEM, "value", value));
    }

    private static Map<String, Object> claim(String task) {
        return InstanceWire.answer(InstanceWire.mcp(CLAIM, Map.of(InstanceWire.ADDRESS, task)));
    }

    /** The rest of a holder's call: the receipt of the claim given, and the fields. */
    private static Map<String, Object> holder(Map<String, Object> claimed,
                                              Map<String, Object> fields) {
        return Map.of(RECEIPT, claimed.get(RECEIPT), InstanceWire.FIELDS, fields);
    }

    /** A read of the trace of an address with the query given, on the surface named. */
    private static Response trace(String address, Map<String, Object> query, boolean rest) {
        if (rest) {
            return ReadWire.rest(address, VERB, query);
        }
        Map<String, Object> arguments = new LinkedHashMap<>(query);
        arguments.put(InstanceWire.ADDRESS, address);
        return InstanceWire.mcp(ReadWire.READ_TRACE, arguments);
    }

    /** The whole trace on one page, on the assistant surface. */
    private static Response whole(String instance) {
        Response read = trace(instance, Map.of(PAGE_SIZE, 200), false);
        assertThat(InstanceWire.answer(read)).as("one page holds it all")
            .doesNotContainKey(NEXT_CURSOR);
        return read;
    }

    /** The query of a page of two under the sort by id, the cursor given where there is one. */
    private static Map<String, Object> query(String direction, @Nullable String after) {
        Map<String, Object> query = new LinkedHashMap<>();
        query.put(PAGE_SIZE, 2);
        query.put(DIRECTION, direction);
        if (after != null) {
            query.put(AFTER, after);
        }
        return query;
    }

    /** Every entry of a trace, read page by page of two with the cursor each page hands out. */
    private static List<Map<String, Object>> readAll(String instance, Reading reading) {
        List<Map<String, Object>> entries = new ArrayList<>();
        String after = null;
        for (int pages = 0; pages < 50; pages++) {
            Map<String, Object> query = query(reading.direction(), after);
            query.put(SORT, reading.sort());
            Response response = trace(instance, query, reading.rest());
            Map<String, Object> page = pageOf(response, reading.rest());
            assertThat(page.keySet()).as("%s: an answer of the two members", reading)
                .contains(OBJECTS).isSubsetOf(OBJECTS, NEXT_CURSOR);
            List<Map<String, Object>> objects = objects(page);
            assertThat(objects).as("%s: at most the page size", reading)
                .hasSizeLessThanOrEqualTo(2);
            entries.addAll(objects);
            if (!page.containsKey(NEXT_CURSOR)) {
                return entries;
            }
            after = String.valueOf(page.get(NEXT_CURSOR));
        }
        throw new AssertionError("the pages of " + reading + " did not end");
    }

    private static Map<String, Object> pageOf(Response response, boolean rest) {
        if (rest) {
            assertThat(response.statusCode()).as(response.asString()).isEqualTo(200);
            return InstanceWire.object(response, "$");
        }
        return InstanceWire.answer(response);
    }

    /**
     * A read on the assistant surface refused with the code and the one
     * offender given, its data naming the call, and the value given nowhere
     * in the answer; answers the envelope.
     */
    private static Map<String, Object> refused(String address, Map<String, Object> query,
                                               String code, String offender, String withheld) {
        Response answer = trace(address, query, false);
        Map<String, Object> refusal = InstanceWire.refusal(answer);
        assertThat(refusal.get(InstanceWire.REASON)).as("%s", query).isEqualTo(code);
        assertThat(InstanceWire.data(refusal).get(OFFENDERS)).as("%s", query)
            .isEqualTo(List.of(offender));
        assertThat(InstanceWire.data(refusal).get(InstanceWire.ATTEMPTED))
            .isEqualTo(ReadWire.READ_TRACE);
        assertThat(answer.asString()).as("%s: the value sent is not repeated", query)
            .doesNotContain(withheld);
        return refusal;
    }

    /** A read on the REST surface refused with status 400, the code and the one offender given. */
    private static void refusedOverRest(String address, Map<String, Object> query, String code,
                                        String offender) {
        Response answer = trace(address, query, true);
        assertThat(answer.statusCode()).as("%s over REST: %s", query, answer.asString())
            .isEqualTo(400);
        assertThat(answer.jsonPath().getString(InstanceWire.REASON)).isEqualTo(code);
        assertThat(answer.jsonPath().getList("data." + OFFENDERS, String.class))
            .containsExactly(offender);
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> objects(Map<String, Object> page) {
        return (List<Map<String, Object>>) page.get(OBJECTS);
    }

    /** The one entry of a kind on the task given. */
    private static Map<String, Object> entry(List<Map<String, Object>> trace, String kind,
                                             String task) {
        List<Map<String, Object>> found = trace.stream()
            .filter(entry -> kind.equals(entry.get(KIND)) && task.equals(entry.get(TASK)))
            .toList();
        assertThat(found).as("one %s on %s", kind, task).hasSize(1);
        return found.get(0);
    }

    /** The one entry of a kind in the trace. */
    private static Map<String, Object> kindOnce(List<Map<String, Object>> trace, String kind) {
        List<Map<String, Object>> found = trace.stream()
            .filter(entry -> kind.equals(entry.get(KIND))).toList();
        assertThat(found).as("one %s", kind).hasSize(1);
        return found.get(0);
    }

    /** The end of each lease of an instance, by the sequence of the act that started it, by SQL. */
    private static Map<Long, Instant> leaseEnds(String instance) {
        Map<Long, Instant> ends = new HashMap<>();
        for (Map<String, Object> row : InstanceWire.rows("SELECT a.sequence, l.expires_at "
                + "FROM dispatch.lease l JOIN dispatch.act a ON a.id = l.act_id "
                + "WHERE a.instance_id = ?", InstanceWire.instanceId(instance))) {
            ends.put(number(row.get(SEQUENCE)), ((Timestamp) row.get("expires_at")).toInstant());
        }
        return ends;
    }

    /** The acts of an instance read by SQL, each in the members the order names for its entry. */
    private static List<Map<String, Object>> actsOf(String instance) {
        List<Map<String, Object>> acts = new ArrayList<>();
        for (Map<String, Object> row : InstanceWire.rows(ACTS, InstanceWire.instanceId(instance))) {
            Object actor = row.get("actor_subject");
            Object owner = row.get("actor_owner_subject");
            Object sub = row.get("sub");
            Map<String, Object> act = new LinkedHashMap<>();
            act.put(SEQUENCE, number(row.get(SEQUENCE)));
            act.put(KIND, row.get(KIND));
            act.put(TASK, sub == null ? null : instance + "." + sub);
            act.put(AT, ((Timestamp) row.get(AT)).toInstant());
            act.put(TO_STATE, row.get(TO_STATE));
            act.put(REFERS_TO, number(row.get("refers")));
            act.put(ACTOR, actor);
            act.put(OWNER, owner == null ? actor : owner);
            act.put(PERMISSION, row.get(PERMISSION));
            act.put(PATH, row.get(PATH));
            acts.add(act);
        }
        return acts;
    }

    /** An entry of the wire in the same members, its instant and its numbers as values. */
    private static Map<String, Object> entryOf(Map<String, Object> wire) {
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put(SEQUENCE, number(wire.get(SEQUENCE)));
        entry.put(KIND, wire.get(KIND));
        entry.put(TASK, wire.get(TASK));
        entry.put(AT, Instant.parse(String.valueOf(wire.get(AT))));
        entry.put(TO_STATE, wire.get(TO_STATE));
        entry.put(REFERS_TO, number(wire.get(REFERS_TO)));
        entry.put(ACTOR, wire.get(ACTOR));
        entry.put(OWNER, wire.get(OWNER));
        entry.put(PERMISSION, wire.get(PERMISSION));
        entry.put(PATH, wire.get(PATH));
        return entry;
    }

    private static @Nullable Long number(@Nullable Object value) {
        return value == null ? null : ((Number) value).longValue();
    }
}
