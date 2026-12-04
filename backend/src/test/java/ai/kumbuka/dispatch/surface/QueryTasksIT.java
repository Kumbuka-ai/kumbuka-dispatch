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
import io.restassured.specification.RequestSpecification;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code query} of the tasks of a selector on both surfaces (REA-0010 D40,
 * D41; ADR-0049; C6.1, C9.2): each filter narrows to the tasks written here,
 * two filters to the tasks both admit, a tag the scope does not declare to an
 * empty page; an entry is the task as a call on it answers it, with its tags,
 * and carries no text, no free field, no uuid and no subject; the plain GET on
 * the collection is {@code query}, and {@code read_definition} answers on its
 * colon verb.
 *
 * <p>The selector is planted here with the activities {@code review} and
 * {@code triage}, and six tasks are made on the wire in two instances, each in
 * a state of its own, the addresses as the answers hand them out:
 *
 * <ul>
 *   <li>1.1 a draft of review, addressed to {@code code_review};</li>
 *   <li>1.2 open, of triage, addressed to {@code code}, tagged;</li>
 *   <li>1.3 active, of review, addressed to {@code codeXreview};</li>
 *   <li>2.1 delivered with the verdict green and the label approved;</li>
 *   <li>2.2 accepted after a delivery red, declined, tagged;</li>
 *   <li>2.3 delivered green, approved, and sent back for rework, so active
 *       again and without a delivery in force.</li>
 * </ul>
 *
 * <p>Every expectation is written here from the order and D40: which task
 * each filter admits, in the order of the address. Every text and free field
 * the calls send carries the marker {@code zz-}.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class QueryTasksIT {

    private static final String QUERY = "dispatch_query";
    private static final String MARK = "zz-";
    private static final String TEXT = "zz-commission-text";
    private static final String FREE = "zz-free-value";
    private static final String RETURNED = "zz-return-text";
    private static final String BASIS = "zz-basis-text";
    private static final String REMARK = "zz-remark-text";
    private static final String REVIEW = "review";
    private static final String TRIAGE = "triage";
    private static final String APPROVED = "approved";
    private static final String DECLINED = "declined";
    private static final String GREEN = "green";
    private static final String RED = "red";
    private static final String STATE = "state";
    private static final String ACTIVE = "active";
    private static final String APPARATUS = "apparatus";
    private static final String OPS = "ops";
    private static final String TEXT_TYPE = "text";
    private static final String BRACKET = "bracket";
    private static final String ACTIVITY = "activity";
    private static final String VERDICT = "verdict";
    private static final String OUTCOME = "outcome";
    private static final String TAG = "tag";
    private static final String OBJECTS = "objects";
    private static final String NEXT_CURSOR = "next_cursor";
    private static final String RECEIPT = "receipt";
    private static final Pattern UUID_SHAPE = Pattern.compile(
        "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");

    /** The subjects of the probing identities, which no entry may name. */
    private static final List<String> SUBJECTS = List.of(InstanceWire.SUBJECT,
        SurfaceFixture.CONSOLE, SurfaceFixture.EXECUTOR, SurfaceFixture.OTHER_EXECUTOR,
        SurfaceFixture.BOTH);

    @Inject TestIdentityAssociation identity;

    private String selector;
    private String token;
    private Map<String, Object> draft;
    private Map<String, Object> open;
    private String active;
    private String delivered;
    private Map<String, Object> accepted;
    private String reworked;

    @BeforeEach
    void stage() {
        PlatformFixture.grantDirectoryAccess();
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        selector = plant();
        String first = TaskWire.started(selector);
        String second = TaskWire.started(selector);

        draft = drafted(first, "code_review", REVIEW);
        open = sent(first, "code", TRIAGE);
        active = address(claimed(address(sent(first, "codeXreview", REVIEW))));
        delivered = address(deliver(address(sent(second, OPS, REVIEW)), GREEN, APPROVED));
        Map<String, Object> declined = deliver(address(sent(second, OPS, REVIEW)), RED,
            DECLINED);
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        accepted = ReadWire.on("dispatch_accept", declined, Map.of());
        Map<String, Object> sentBack = deliver(address(sent(second, OPS, REVIEW)), GREEN,
            APPROVED);
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        reworked = address(ReadWire.on("dispatch_rework", sentBack, Map.of(InstanceWire.FIELDS,
            Map.of("remark", REMARK))));

        token = "query-" + InstanceWire.suffix();
        PlatformFixture.run("INSERT INTO platform.tag (tenant_id, scope_id, token, created_by) "
            + "VALUES ('" + SubstrateDatabaseResource.TENANT_ID + "', '"
            + SubstrateDatabaseResource.SCOPE_ID + "', '" + token + "', 'platform-fixture')");
        for (Map<String, Object> tagged : List.of(open, accepted)) {
            InstanceWire.answer(InstanceWire.mcp("dispatch_tag_attach", Map.of(
                InstanceWire.ADDRESS, address(tagged), InstanceWire.FIELDS, Map.of(TAG, token))));
        }
    }

    // -----------------------------------------------------------------------
    // The filters
    // -----------------------------------------------------------------------

    @Test
    void the_state_filter_admits_each_of_its_alternatives_a_draft_among_them() {
        assertThat(listed(Map.of(STATE, "open,active")))
            .as("the open task, the active one and the one sent back for rework")
            .containsExactly(address(open), active, reworked);
        assertThat(listed(Map.of(STATE, "draft"))).containsExactly(address(draft));
        assertThat(listed(Map.of(STATE, "draft,closed")))
            .containsExactly(address(draft), address(accepted));
        assertThat(listed(Map.of(STATE, "delivered"))).containsExactly(delivered);
    }

    @Test
    void the_apparatus_filter_takes_a_star_for_any_run_and_an_underscore_as_itself() {
        assertThat(listed(Map.of(APPARATUS, "code_*")))
            .as("the underscore is the character, so codeXreview stays out")
            .containsExactly(address(draft));
        assertThat(listed(Map.of(APPARATUS, "code*")))
            .containsExactly(address(draft), address(open), active);
        assertThat(listed(Map.of(APPARATUS, "*review")))
            .containsExactly(address(draft), active);
        assertThat(listed(Map.of(APPARATUS, "code,ops")))
            .containsExactly(address(open), delivered, address(accepted), reworked);
    }

    @Test
    void the_bracket_and_the_address_filters_admit_the_instances_and_the_tasks_named() {
        assertThat(listed(Map.of(BRACKET, "2")))
            .containsExactly(delivered, address(accepted), reworked);
        assertThat(listed(Map.of(BRACKET, "1,2"))).hasSize(6);
        assertThat(listed(Map.of("address", String.join(",", address(open), delivered,
                reworked))))
            .containsExactly(address(open), delivered, reworked);
    }

    @Test
    void the_tag_filter_admits_the_tasks_carrying_the_tag_and_an_undeclared_tag_none() {
        assertThat(listed(Map.of(TAG, token))).containsExactly(address(open), address(accepted));

        Map<String, Object> none = page(Map.of(TAG, "undeclared-" + InstanceWire.suffix()));
        assertThat(objects(none)).as("a tag the scope does not declare lists no task").isEmpty();
        assertThat(none.get(NEXT_CURSOR)).as("and hands out no cursor").isNull();
    }

    @Test
    void the_activity_filter_admits_the_tasks_of_the_activity_named() {
        assertThat(listed(Map.of(ACTIVITY, TRIAGE))).containsExactly(address(open));
        assertThat(listed(Map.of(ACTIVITY, REVIEW))).containsExactly(address(draft), active,
            delivered, address(accepted), reworked);
        assertThat(listed(Map.of(ACTIVITY, "undeclared"))).as("an activity no version declares")
            .isEmpty();
    }

    @Test
    void verdict_and_outcome_admit_the_delivery_in_force_and_never_one_sent_back() {
        assertThat(listed(Map.of(VERDICT, GREEN)))
            .as("the delivered task; the one sent back has no delivery in force")
            .containsExactly(delivered);
        assertThat(listed(Map.of(VERDICT, RED))).as("the accepted task, by its delivery")
            .containsExactly(address(accepted));
        assertThat(listed(Map.of(OUTCOME, APPROVED))).containsExactly(delivered);
        assertThat(listed(Map.of(OUTCOME, DECLINED))).containsExactly(address(accepted));
    }

    @Test
    void two_filters_admit_the_tasks_both_admit() {
        assertThat(listed(Map.of(BRACKET, "1", ACTIVITY, REVIEW)))
            .containsExactly(address(draft), active);
        assertThat(listed(Map.of(STATE, ACTIVE, BRACKET, "2"))).containsExactly(reworked);
        assertThat(listed(Map.of(TAG, token, STATE, "closed")))
            .containsExactly(address(accepted));
        assertThat(listed(Map.of(APPARATUS, OPS, VERDICT, GREEN))).containsExactly(delivered);
    }

    // -----------------------------------------------------------------------
    // The entry
    // -----------------------------------------------------------------------

    @Test
    void an_entry_is_the_task_as_a_call_on_it_answers_it_with_its_tags() {
        Map<String, Object> listed = page(Map.of());
        assertThat(objects(listed)).extracting(entry -> entry.get(InstanceWire.ADDRESS))
            .containsExactly(address(draft), address(open), active, delivered,
                address(accepted), reworked);

        sameAs(entry(listed, address(open)), open, List.of(token));
        sameAs(entry(listed, address(accepted)), accepted, List.of(token));
        sameAs(entry(listed, address(draft)), draft, List.of());
    }

    @Test
    void an_entry_carries_no_text_no_free_field_no_uuid_and_no_subject() {
        for (String body : List.of(InstanceWire.mcp(QUERY, arguments(Map.of())).asString(),
                rest(Map.of()).asString())) {
            assertThat(body).as("no text and no free field").doesNotContain(MARK);
            assertThat(SUBJECTS).as("no subject: %s", body).noneMatch(body::contains);
            assertThat(UUID_SHAPE.matcher(body).find()).as("no uuid: %s", body).isFalse();
        }
    }

    // -----------------------------------------------------------------------
    // The routes on the collection
    // -----------------------------------------------------------------------

    @Test
    void the_plain_get_on_the_collection_is_query_and_read_definition_its_colon_verb() {
        Response listing = given().get(collection());
        assertThat(listing.statusCode()).as(listing.asString()).isEqualTo(200);
        assertThat(listing.jsonPath().getList("objects.address", String.class))
            .containsExactly(address(draft), address(open), active, delivered,
                address(accepted), reworked);

        Response definition = given().get(collection() + ":read_definition");
        assertThat(definition.statusCode()).as(definition.asString()).isEqualTo(200);
        assertThat(definition.jsonPath().getInt("fields.version")).isEqualTo(1);
        assertThat(definition.jsonPath().getString("fields.state")).isEqualTo(ACTIVE);

        Response sorted = given().queryParam("object", "instance")
            .queryParam("sort", "fields.summary").get(collection());
        assertThat(sorted.statusCode()).as("a sort by a field of the type text").isEqualTo(400);
        assertThat(sorted.jsonPath().getString(InstanceWire.REASON))
            .isEqualTo("SORT_UNDECLARED");
        assertThat(sorted.jsonPath().getList("data.offenders")).containsExactly("sort");
    }

    // -----------------------------------------------------------------------

    /**
     * A selector with an active seeded version of the activities review, with
     * the labels approved and declined, and triage, and a start contract of
     * the optional text field {@code summary}.
     */
    private static String plant() {
        DefinitionFixture plant = new DefinitionFixture(InstanceWire.TENANT, InstanceWire.SCOPE);
        String name = "query-tasks-" + InstanceWire.suffix();
        long version = plant.version(plant.selector(name), 1, ACTIVE, true, false, false);
        long summary = plant.field(version, "summary", TEXT_TYPE, null);
        plant.startField(version, summary, false);
        long review = plant.activity(version, REVIEW, false, false, false, TEXT_TYPE, false);
        plant.activityLabel(review, APPROVED, 1);
        plant.activityLabel(review, DECLINED, 2);
        plant.activity(version, TRIAGE, false, false, false, TEXT_TYPE, false);
        plant.versionLabel(version, APPROVED, 1);
        return name;
    }

    /** A draft in the instance given, by the console, with its text and free fields. */
    private Map<String, Object> drafted(String instance, String apparatus, String activity) {
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("title", "a task to list");
        fields.put(APPARATUS, apparatus);
        fields.put(ACTIVITY, activity);
        fields.put(TEXT_TYPE, TEXT);
        fields.put("free_fields", Map.of("note", FREE));
        return InstanceWire.answer(InstanceWire.mcp(TaskWire.CREATE,
            TaskWire.create(selector, instance, fields)));
    }

    /** A task drafted and sent by the console; answers the send's answer. */
    private Map<String, Object> sent(String instance, String apparatus, String activity) {
        Map<String, Object> drafted = drafted(instance, apparatus, activity);
        return InstanceWire.answer(InstanceWire.mcp(TaskWire.SEND, TaskWire.on(drafted,
            Map.of())));
    }

    /** The task claimed by the executor; answers the claim's answer. */
    private Map<String, Object> claimed(String task) {
        InstanceWire.as(identity, InstanceWire.EXECUTOR);
        return InstanceWire.answer(InstanceWire.mcp("dispatch_claim",
            Map.of(InstanceWire.ADDRESS, task)));
    }

    /** The task claimed and delivered by the executor with the verdict and label given. */
    private Map<String, Object> deliver(String task, String verdict, String label) {
        Map<String, Object> claimed = claimed(task);
        Map<String, Object> arguments = new LinkedHashMap<>();
        arguments.put(InstanceWire.ADDRESS, task);
        arguments.put(RECEIPT, claimed.get(RECEIPT));
        arguments.put(InstanceWire.TOKEN, claimed.get(InstanceWire.TOKEN));
        arguments.put(InstanceWire.FIELDS, Map.of(TEXT_TYPE, RETURNED, VERDICT, verdict, OUTCOME,
            label, "translation_basis", BASIS));
        return InstanceWire.answer(InstanceWire.mcp("dispatch_deliver", arguments));
    }

    /**
     * The addresses a listing of the planted selector answers on both
     * surfaces, the two alike, in their order; the page holds them all.
     */
    private List<String> listed(Map<String, Object> narrowed) {
        Map<String, Object> page = page(narrowed);
        assertThat(page.get(NEXT_CURSOR)).as("one page holds the six tasks").isNull();
        return addresses(objects(page));
    }

    /** One page of the listing on the assistant surface, held against the REST surface. */
    private Map<String, Object> page(Map<String, Object> narrowed) {
        Map<String, Object> page = InstanceWire.answer(InstanceWire.mcp(QUERY,
            arguments(narrowed)));
        Response overRest = rest(narrowed);
        assertThat(overRest.statusCode()).as("REST %s: %s", narrowed, overRest.asString())
            .isEqualTo(200);
        assertThat(overRest.jsonPath().getList("objects.address", String.class))
            .as("both surfaces list the same tasks for %s", narrowed)
            .isEqualTo(addresses(objects(page)));
        return page;
    }

    private Map<String, Object> arguments(Map<String, Object> narrowed) {
        Map<String, Object> arguments = new LinkedHashMap<>();
        arguments.put("scope", InstanceWire.SLUG);
        arguments.put("selector", selector);
        arguments.putAll(narrowed);
        return arguments;
    }

    private Response rest(Map<String, Object> narrowed) {
        RequestSpecification request = given();
        for (Map.Entry<String, Object> argument : narrowed.entrySet()) {
            request = request.queryParam(argument.getKey(), argument.getValue());
        }
        return request.get(collection());
    }

    private String collection() {
        return "/api/" + InstanceWire.SLUG + "/" + selector;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> objects(Map<String, Object> page) {
        return (List<Map<String, Object>>) page.get(OBJECTS);
    }

    private static List<String> addresses(List<Map<String, Object>> objects) {
        List<String> addresses = new ArrayList<>();
        for (Map<String, Object> object : objects) {
            addresses.add(String.valueOf(object.get(InstanceWire.ADDRESS)));
        }
        return addresses;
    }

    private static Map<String, Object> entry(Map<String, Object> page, String address) {
        return objects(page).stream()
            .filter(object -> address.equals(object.get(InstanceWire.ADDRESS)))
            .findFirst()
            .orElseThrow(() -> new AssertionError("no entry " + address));
    }

    /**
     * The entry is the answer of the last call on the task: its address, its
     * fields with the tags given besides, where it carries any, its token,
     * its next and what it waits for. A tag attached later moves no token
     * (D40).
     */
    private static void sameAs(Map<String, Object> entry, Map<String, Object> answer,
                               List<String> tags) {
        Map<String, Object> fields = new LinkedHashMap<>(ReadWire.fields(answer));
        if (!tags.isEmpty()) {
            fields.put("tags", tags);
        }
        assertThat(entry.get(InstanceWire.ADDRESS)).isEqualTo(answer.get(InstanceWire.ADDRESS));
        assertThat(ReadWire.fields(entry)).as("the fields of %s", answer.get(
            InstanceWire.ADDRESS)).isEqualTo(fields);
        assertThat(entry.get(InstanceWire.TOKEN)).isEqualTo(answer.get(InstanceWire.TOKEN));
        assertThat(entry.get(InstanceWire.NEXT)).isEqualTo(answer.get(InstanceWire.NEXT));
        assertThat(entry.get("waiting_for")).isEqualTo(answer.get("waiting_for"));
    }

    private static String address(Map<String, Object> answer) {
        return String.valueOf(answer.get(InstanceWire.ADDRESS));
    }
}
