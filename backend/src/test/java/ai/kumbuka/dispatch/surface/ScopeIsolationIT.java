/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import ai.kumbuka.dispatch.contract.Contract;
import ai.kumbuka.dispatch.domain.DefinitionFixture;
import ai.kumbuka.dispatch.domain.InstanceFixture;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestIdentityAssociation;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * What the platform's read contract says about a scope, enforced for every
 * call of the catalogue -- on both address forms and on both surfaces.
 *
 * <h2>Why every call, both address forms, every time</h2>
 *
 * A caller reaches this service two ways: naming a scope and a selector
 * ({@code start}, {@code create}, {@code query}, {@code read_definition}), or
 * naming a whole address, of a task or of an instance (the other thirty-one).
 * They are two forms a check could be written for, and thirty-seven places it
 * could be forgotten, which is the shape a rule drifts out of -- the second
 * form gets the check later, or differently, or not at all. So each statement
 * below is held for all thirty-seven calls of the catalogue of REA-0010, a
 * request of each made with arguments that pass its form check, and the
 * answers are compared with each other across both address forms as well as
 * against the expectation.
 *
 * <h2>Why both surfaces, every time</h2>
 *
 * The assistant surface and REST are two expositions, and each builds its own
 * refusal from its own vocabulary. That the rule holds on one of them says
 * nothing about the other: the scope check is shared, but the ANSWER is not.
 *
 * <h2>Where the expectation comes from</h2>
 *
 * The calls, which of them read (the six permissions {@code instance.read*}
 * of the catalogue) and their requests are written in {@link ProbeCatalogue};
 * the messages are the patterns of the contract copy ({@link
 * Contract#messages()}), the status of {@code SCOPE_READ_ONLY} is the shared
 * code table's, and the statuses of {@code SCOPE_KIND_UNSUPPORTED} (422) and
 * {@code SCOPE_LOCKED} (409) are written here, with their reason at the
 * assertion. Nothing is read from the declaration or the adapters.
 *
 * <h2>What the fixture has to contain for any of this to be observable</h2>
 *
 * Four scopes and two subjects, staged in {@link SubstrateDatabaseResource}:
 * the probing project scope, a global, a private and a locked one, a member
 * and a muted member. {@link SurfaceFixture#stage} declares the selector
 * {@code sprint} in the three beside the probing one, so a call there is not
 * stopped at its selector; where a call has to be answered rather than
 * refused, the version and the instance it needs are planted here in the
 * scope it reads.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class ScopeIsolationIT {

    private static final String KIND = "SCOPE_KIND_UNSUPPORTED";
    private static final String READ_ONLY = "SCOPE_READ_ONLY";
    private static final String LOCKED = "SCOPE_LOCKED";
    private static final Set<String> SCOPE_CODES = Set.of(KIND, READ_ONLY, LOCKED);
    private static final String ATTEMPTED = "attempted";
    private static final String SELECTOR = SurfaceFixture.SELECTOR;
    private static final String TITLE = "title";

    @Inject TestIdentityAssociation identity;

    @BeforeEach
    void stage() {
        SurfaceFixture.stage();
        SurfaceFixture.asConsole(identity);
    }

    // =======================================================================
    // The kind filter is gone: a global scope is addressable
    // =======================================================================

    /**
     * The half of the contract that is not a refusal.
     *
     * <p>The view used to end in {@code WHERE kind = 'project'}, so a global
     * scope did not exist as far as this service was concerned. Now it
     * resolves and the calls work in it: a {@code start} on the assistant
     * surface and a {@code create} on REST write in it, and {@code read},
     * {@code query} and {@code read_definition} read it on both surfaces. And
     * no call of the catalogue meets a scope refusal there.
     *
     * <p>This is the assertion that keeps every refusal below honest. A
     * service that refused every scope would pass all of them.
     */
    @Test
    void a_global_scope_resolves_and_is_written_and_read_on_both_surfaces() {
        String global = SurfaceFixture.GLOBAL_SCOPE;
        String selector = seededVersionIn(SubstrateDatabaseResource.GLOBAL_SCOPE_ID, "global");

        Map<String, Object> started = InstanceWire.answer(Mcp.call("dispatch_start",
            Map.of("scope", global, "selector", selector,
                InstanceWire.FIELDS, Map.of(TITLE, "started in a global scope"))));
        Response created = given().contentType(ContentType.JSON)
            .body(Map.of(InstanceWire.FIELDS, Map.of(TITLE, "created in a global scope")))
            .post("/api/" + global + "/" + selector);
        assertThat(created.statusCode())
            .as("the kind filter is gone from the view, so a global scope is a scope this "
                + "service serves: a create without a parent writes in it: %s", created.asString())
            .isEqualTo(201);

        String instance = String.valueOf(started.get(InstanceWire.ADDRESS));
        InstanceWire.answer(Mcp.call(ReadWire.READ, Map.of(InstanceWire.ADDRESS, instance)));
        assertThat(given().get(InstanceWire.path(instance)).statusCode()).isEqualTo(200);
        InstanceWire.answer(Mcp.call("dispatch_query", Map.of("scope", global,
            "selector", selector)));
        assertThat(given().get("/api/" + global + "/" + selector).statusCode()).isEqualTo(200);
        InstanceWire.answer(Mcp.call("dispatch_read_definition", Map.of("scope", global,
            "selector", selector)));
        assertThat(given().get("/api/" + global + "/" + selector + ":read_definition")
            .statusCode()).isEqualTo(200);

        assertThat(scopeRefusals(both(ProbeCatalogue.all(), global)))
            .as("no call of the catalogue meets a scope refusal in a global scope, on either "
                + "surface")
            .isEmpty();
    }

    // =======================================================================
    // A private scope is refused, identically on both forms
    // =======================================================================

    /**
     * A private scope is visible to this caller and still refused, by every
     * call on REST, with one answer.
     *
     * <p>That combination is the point. The contract publishes the scope, so
     * the refusal cannot be the not-found class without lying about what the
     * directory returned. It is a category statement: a task has no meaning
     * in a container for memory content.
     */
    @Test
    void a_private_scope_is_refused_the_same_way_on_both_address_forms_of_rest() {
        List<ProbeCatalogue.Seen> seen = onRest(ProbeCatalogue.all(),
            SurfaceFixture.PRIVATE_SCOPE);

        assertThat(offences(seen, KIND, 422, pattern("scopeKindUnsupported")))
            .as("422 and not 404: the scope is real and visible, and what is refused is a "
                + "task in a scope of that kind, by every call, the collection form and the "
                + "complete address alike. The message is the contract's, names neither the "
                + "scope nor its kind (DEC-0043 R18), and data names the call alone")
            .isEmpty();
        assertSameAnswer(seen, "the collection form and the complete address are two forms "
            + "of the surface, and a rule written into one of them is a rule the other does "
            + "not have");
    }

    @Test
    void a_private_scope_is_refused_the_same_way_on_both_address_forms_of_the_process_verbs() {
        List<ProbeCatalogue.Seen> seen = onMcp(ProbeCatalogue.all(),
            SurfaceFixture.PRIVATE_SCOPE);

        assertThat(offences(seen, KIND, 200, pattern("scopeKindUnsupported")))
            .as("every call of the assistant surface is refused for the kind of the scope, "
                + "inside a 200 as every refusal of this surface travels")
            .isEmpty();
        assertSameAnswer(seen, "the two address forms are two forms here as well, and this "
            + "surface builds its own answer from them");
    }

    /**
     * Refused for a write as well as for a read, and with the same answer.
     *
     * <p>A service that refused only the write would be saying the read was
     * fine -- a statement about memory content it has no standing to make.
     */
    @Test
    void a_private_scope_refuses_a_write_with_the_same_answer_as_a_read() {
        for (Function<List<ProbeCatalogue.Call>, List<ProbeCatalogue.Seen>> surface
                : List.<Function<List<ProbeCatalogue.Call>, List<ProbeCatalogue.Seen>>>of(
                    calls -> onRest(calls, SurfaceFixture.PRIVATE_SCOPE),
                    calls -> onMcp(calls, SurfaceFixture.PRIVATE_SCOPE))) {
            List<ProbeCatalogue.Seen> reads = surface.apply(ProbeCatalogue.reads());
            List<ProbeCatalogue.Seen> writes = surface.apply(ProbeCatalogue.writes());
            assertThat(reads).as("the catalogue has its eight reads").hasSize(8);
            assertThat(writes).as("and its thirty-one writes, define and activate among them")
                .hasSize(31);
            List<ProbeCatalogue.Seen> all = new ArrayList<>(reads);
            all.addAll(writes);
            assertSameAnswer(all, "the kind of a scope is not a permission that a read "
                + "happens to pass and a write happens to fail. It is what the scheme carries");
        }
    }

    // =======================================================================
    // No write right: refused, and reading still works
    // =======================================================================

    /**
     * The muted member: may read this scope, may not write to it.
     *
     * <p>Every write of the catalogue is refused, on the collection and at a
     * complete address; every read passes the scope, and the reads that have
     * an object to read answer it. The member holds both roles, so every write
     * passes the check of its permission, which comes first (C8.7), and what
     * refuses it is the write right.
     */
    @Test
    void a_caller_without_the_write_right_is_refused_on_both_rest_forms_and_still_reads() {
        String selector = instanceIn(SubstrateDatabaseResource.SCOPE_ID, "muted");
        SurfaceFixture.asMutedHoldingEveryPermission(identity);

        List<ProbeCatalogue.Seen> writes = onRest(ProbeCatalogue.writes(), SurfaceFixture.SCOPE);
        assertThat(offences(writes, READ_ONLY, 403, pattern("scopeReadOnly")))
            .as("403 and not 404: this caller can already SEE the scope, so nothing is "
                + "revealed (the shared code table, SCOPE_READ_ONLY 403). The message names the "
                + "call that writes and speaks of this scope without naming it (DEC-0043 R18)")
            .isEmpty();
        assertSameAnswerBarTheCall(writes, "the write right is the platform's answer about "
            + "the membership and does not depend on how the caller spelled the address");

        assertThat(scopeRefusals(onRest(ProbeCatalogue.reads(), SurfaceFixture.SCOPE)))
            .as("no read is refused for the scope: the refusal is about writing")
            .isEmpty();
        assertReadOnRest(SurfaceFixture.SCOPE, selector);
    }

    @Test
    void a_caller_without_the_write_right_is_refused_on_both_process_verb_forms_too() {
        String selector = instanceIn(SubstrateDatabaseResource.SCOPE_ID, "muted");
        SurfaceFixture.asMutedHoldingEveryPermission(identity);

        List<ProbeCatalogue.Seen> writes = onMcp(ProbeCatalogue.writes(), SurfaceFixture.SCOPE);
        assertThat(offences(writes, READ_ONLY, 200, pattern("scopeReadOnly")))
            .as("the vocabulary is this surface's: the message names the call the caller "
                + "actually made, dispatch_<verb>, and a caller here told to stop making a "
                + "REST verb has been told about something it cannot reach")
            .isEmpty();
        assertSameAnswerBarTheCall(writes, "the write right does not depend on the address "
            + "form here either");

        assertThat(scopeRefusals(onMcp(ProbeCatalogue.reads(), SurfaceFixture.SCOPE)))
            .as("reading is unaffected: a read that failed too would make a read-only scope "
                + "indistinguishable from one this caller may not see")
            .isEmpty();
        assertReadOnMcp(SurfaceFixture.SCOPE, selector);
    }

    // =======================================================================
    // A locked scope: refused with its own code, and still readable
    // =======================================================================

    /**
     * The lock answers apart from the missing write right, and the order of
     * the two checks is what makes that possible.
     *
     * <p>The view derives {@code can_write} as {@code NOT locked AND ...}, so a
     * locked scope always arrives with the write right already false. Checking
     * the write right first would answer every locked scope
     * {@code SCOPE_READ_ONLY} and leave {@code SCOPE_LOCKED} unreachable.
     * This test is what holds the order in place, for every write. The caller
     * holds both roles, so every write passes the check of its permission,
     * which is decided before the lock (C8.7), and meets the lock.
     */
    @Test
    void a_locked_scope_refuses_a_write_with_its_own_code_on_both_rest_forms() {
        SurfaceFixture.asBoth(identity);
        List<ProbeCatalogue.Seen> writes = onRest(ProbeCatalogue.writes(),
            SurfaceFixture.LOCKED_SCOPE);

        assertThat(offences(writes, LOCKED, 409, pattern("scopeLocked")))
            .as("409 and not 403: a lock is the scope's own state, and the same caller with "
                + "the same token gets through once it is lifted. SCOPE_LOCKED and not "
                + "SCOPE_READ_ONLY: the two have different remedies, and sending somebody to "
                + "the wrong one is worse than telling them nothing")
            .isEmpty();
        assertSameAnswer(writes, "a lock is a property of the scope and not of the address "
            + "form used to reach it");
    }

    @Test
    void a_locked_scope_refuses_a_write_with_its_own_code_on_both_process_verb_forms() {
        SurfaceFixture.asBoth(identity);
        List<ProbeCatalogue.Seen> writes = onMcp(ProbeCatalogue.writes(),
            SurfaceFixture.LOCKED_SCOPE);

        assertThat(offences(writes, LOCKED, 200, pattern("scopeLocked")))
            .as("the order of the two checks holds on this surface as well, for every write")
            .isEmpty();
        assertSameAnswer(writes, "a lock is a property of the scope here too");
    }

    @Test
    void a_locked_scope_is_still_read_on_both_surfaces() {
        String selector = instanceIn(SubstrateDatabaseResource.LOCKED_SCOPE_ID, "locked");

        assertThat(scopeRefusals(both(ProbeCatalogue.reads(), SurfaceFixture.LOCKED_SCOPE)))
            .as("a lock freezes the content; it does not withdraw the scope. No read of the "
                + "catalogue is refused for it")
            .isEmpty();
        assertReadOnRest(SurfaceFixture.LOCKED_SCOPE, selector);
        assertReadOnMcp(SurfaceFixture.LOCKED_SCOPE, selector);
    }

    // =======================================================================
    // The two surfaces, on the one thing they must NOT differ on
    // =======================================================================

    /**
     * Where the pattern carries no call, the two surfaces answer alike, call
     * for call.
     *
     * <p>{@code SCOPE_KIND_UNSUPPORTED} and {@code SCOPE_LOCKED} name no call
     * -- they are about the scope and not about what was attempted -- so a
     * difference between the surfaces there would be drift rather than
     * vocabulary.
     */
    @Test
    void the_two_surfaces_word_the_scope_only_refusals_identically() {
        assertSameMessages(onRest(ProbeCatalogue.all(), SurfaceFixture.PRIVATE_SCOPE),
            onMcp(ProbeCatalogue.all(), SurfaceFixture.PRIVATE_SCOPE),
            "the kind refusal names no call, so the two surfaces have nothing to differ about");
        SurfaceFixture.asBoth(identity);
        assertSameMessages(onRest(ProbeCatalogue.writes(), SurfaceFixture.LOCKED_SCOPE),
            onMcp(ProbeCatalogue.writes(), SurfaceFixture.LOCKED_SCOPE),
            "and neither does the lock");
    }

    /** The red state of the checks above, observed on every build. */
    @Test
    void the_checks_report_each_offence_they_exist_for() {
        String pattern = pattern("scopeLocked");
        List<ProbeCatalogue.Seen> planted = List.of(
            new ProbeCatalogue.Seen("claim", true, 403, READ_ONLY, "x", Map.of(ATTEMPTED,
                "claim"), "{}"),
            new ProbeCatalogue.Seen("send", true, 409, LOCKED, "other", Map.of(ATTEMPTED,
                "send"), "{}"),
            new ProbeCatalogue.Seen("read", false, 200, null, null, null, "{}"),
            new ProbeCatalogue.Seen("hold", true, 409, LOCKED, pattern,
                Map.of(ATTEMPTED, "hold", "offenders", List.of()), "{}"));
        assertThat(offences(planted, LOCKED, 409, pattern))
            .as("RED STATE, observed: a write refused under another code, one with another "
                + "message, one answered, and one whose data names more than the call")
            .containsExactly("claim: 403 SCOPE_READ_ONLY", "send: message other",
                "read: 200 null", "hold: data {attempted=hold, offenders=[]}");
    }

    // =======================================================================
    // The calls, the planting, the comparison
    // =======================================================================

    private static List<ProbeCatalogue.Seen> onRest(List<ProbeCatalogue.Call> calls,
                                                    String scope) {
        return calls.stream().map(call -> ProbeCatalogue.seenOnRest(call.name(),
            ProbeCatalogue.rest(call, scope, SELECTOR))).toList();
    }

    private static List<ProbeCatalogue.Seen> onMcp(List<ProbeCatalogue.Call> calls,
                                                   String scope) {
        return calls.stream().map(call -> ProbeCatalogue.seenOnMcp(call.tool(),
            ProbeCatalogue.mcp(call, scope, SELECTOR))).toList();
    }

    private static List<ProbeCatalogue.Seen> both(List<ProbeCatalogue.Call> calls, String scope) {
        List<ProbeCatalogue.Seen> seen = new ArrayList<>(onRest(calls, scope));
        seen.addAll(onMcp(calls, scope));
        return seen;
    }

    /** The pattern of a message of the contract copy. */
    private static String pattern(String message) {
        return Contract.messages().get(message)[1];
    }

    /**
     * Every answer that is not the refusal expected: the code and the status,
     * the message -- the pattern with the call's name for {@code {call}} --
     * and {@code data}, which names the call and nothing else.
     */
    static List<String> offences(List<ProbeCatalogue.Seen> seen, String code, int status,
                                 String pattern) {
        List<String> found = new ArrayList<>();
        for (ProbeCatalogue.Seen one : seen) {
            String expected = pattern.replace("{call}", one.call());
            if (!one.refused() || !code.equals(one.reason()) || one.status() != status) {
                found.add(one.call() + ": " + one.status() + " " + one.reason());
            } else if (!expected.equals(one.message())) {
                found.add(one.call() + ": message " + one.message());
            } else if (!Map.of(ATTEMPTED, one.call()).equals(one.data())) {
                found.add(one.call() + ": data "
                    + (one.data() == null ? null : new TreeMap<>(one.data())));
            }
        }
        return found;
    }

    /** Every answer refused with one of the three scope codes. */
    private static List<String> scopeRefusals(List<ProbeCatalogue.Seen> seen) {
        return seen.stream()
            .filter(one -> one.reason() != null && SCOPE_CODES.contains(one.reason()))
            .map(one -> one.call() + ": " + one.reason()).toList();
    }

    /**
     * All answers alike: the status, the code, the message and the members
     * of {@code data} but {@code attempted}, which names each call.
     */
    private static void assertSameAnswer(List<ProbeCatalogue.Seen> seen, String why) {
        ProbeCatalogue.Seen first = seen.get(0);
        for (ProbeCatalogue.Seen one : seen) {
            assertThat(one.refused()).as("%s: refused", one.call()).isTrue();
            assertThat(List.of(one.status(), String.valueOf(one.reason()),
                    String.valueOf(one.message()), beyondTheCall(one)))
                .as("%s, as %s: %s", why, first.call(), one.call())
                .isEqualTo(List.of(first.status(), String.valueOf(first.reason()),
                    String.valueOf(first.message()), beyondTheCall(first)));
        }
    }

    /**
     * All answers alike, the message after the name of the call it starts
     * with: {@code SCOPE_READ_ONLY} names the call that writes, and each call
     * is its own.
     */
    private static void assertSameAnswerBarTheCall(List<ProbeCatalogue.Seen> seen, String why) {
        ProbeCatalogue.Seen first = seen.get(0);
        for (ProbeCatalogue.Seen one : seen) {
            assertThat(String.valueOf(one.message())).as("%s: names the call", one.call())
                .startsWith(one.call() + " ");
            assertThat(List.of(one.status(), String.valueOf(one.reason()),
                    afterTheCall(one), beyondTheCall(one)))
                .as("%s, as %s: %s", why, first.call(), one.call())
                .isEqualTo(List.of(first.status(), String.valueOf(first.reason()),
                    afterTheCall(first), beyondTheCall(first)));
        }
    }

    /** The messages of two runs of the same calls, call for call. */
    private static void assertSameMessages(List<ProbeCatalogue.Seen> rest,
                                           List<ProbeCatalogue.Seen> mcp, String why) {
        assertThat(rest).hasSameSizeAs(mcp);
        for (int i = 0; i < rest.size(); i++) {
            assertThat(mcp.get(i).message()).as("%s: %s", why, mcp.get(i).call())
                .isNotNull()
                .isEqualTo(rest.get(i).message());
        }
    }

    private static String afterTheCall(ProbeCatalogue.Seen one) {
        return String.valueOf(one.message()).substring(one.call().length());
    }

    private static String beyondTheCall(ProbeCatalogue.Seen one) {
        Map<String, Object> data = one.data() == null ? Map.of() : one.data();
        return data.keySet().stream().filter(key -> !ATTEMPTED.equals(key)).sorted().toList()
            .toString();
    }

    /**
     * A selector in the scope given, with a seeded active version of one
     * activity and nothing required at its start, planted as the scope's
     * deployment would hold it; answers its name.
     */
    private static String seededVersionIn(String scopeId, String prefix) {
        DefinitionFixture plant = new DefinitionFixture(InstanceWire.TENANT,
            UUID.fromString(scopeId));
        String name = prefix + "-" + InstanceWire.suffix();
        long version = plant.version(plant.selector(name), 1, "active", true, false, false);
        plant.activity(version, "review", false, false, false, "text", false);
        return name;
    }

    /**
     * A selector in the scope given with a seeded version and its instance
     * number one, planted by SQL, since no write reaches a scope the test
     * reads under a lock or as a muted member; answers the selector's name.
     */
    private static String instanceIn(String scopeId, String prefix) {
        String name = prefix + "-" + InstanceWire.suffix();
        InstanceFixture.Planted planted = InstanceFixture.plant(InstanceWire.TENANT,
            UUID.fromString(scopeId), name);
        DefinitionFixture.markSeed(planted.version(), true);
        return name;
    }

    /**
     * The reads that have an object to read, answered on REST: the instance,
     * its trace and its free fields, the listing of the selector, and the
     * definition of its version.
     */
    private static void assertReadOnRest(String scope, String selector) {
        String instance = "/api/" + scope + "/" + selector + "/1";
        for (String path : List.of(instance, instance + ":read_trace",
                instance + ":read_free_fields", "/api/" + scope + "/" + selector,
                "/api/" + scope + "/" + selector + ":read_definition")) {
            Response read = given().get(path);
            assertThat(read.statusCode()).as("%s is answered: %s", path, read.asString())
                .isEqualTo(200);
        }
    }

    /** The same reads, answered on the assistant surface. */
    private static void assertReadOnMcp(String scope, String selector) {
        String instance = "dispatch://" + scope + "/" + selector + "/1";
        Map<String, Object> collection = Map.of("scope", scope, "selector", selector);
        for (Map.Entry<String, Map<String, Object>> read : Map.of(
                ReadWire.READ, Map.<String, Object>of(InstanceWire.ADDRESS, instance),
                ReadWire.READ_TRACE, Map.<String, Object>of(InstanceWire.ADDRESS, instance),
                ReadWire.READ_FREE_FIELDS, Map.<String, Object>of(InstanceWire.ADDRESS, instance),
                "dispatch_query", collection,
                "dispatch_read_definition", collection).entrySet()) {
            InstanceWire.answer(Mcp.call(read.getKey(), read.getValue()));
        }
    }
}
