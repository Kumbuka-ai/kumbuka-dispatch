/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.boundary.RecordedStatements;
import ai.kumbuka.dispatch.contract.Contract;
import ai.kumbuka.dispatch.platform.PlatformFixture;
import ai.kumbuka.dispatch.surface.InstanceWire;
import ai.kumbuka.dispatch.surface.ProbeCatalogue;
import ai.kumbuka.dispatch.surface.ProcessVerb;
import ai.kumbuka.dispatch.surface.ReadWire;
import ai.kumbuka.dispatch.surface.Surface;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.arc.ClientProxy;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.test.security.TestIdentityAssociation;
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
import java.util.function.Supplier;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.regex.Pattern;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The build test of the two questions of the read filter and of the source
 * of the facts of a call (REA-0027 D26, step S4; D14; REA-0026 D26): the
 * filter replaced by {@link ReplacedReadFilter}, the source by {@link
 * ReplacedCallerFactsSource}, and the calls made on REST and on the assistant
 * surface.
 *
 * <ul>
 *   <li><b>R1</b> On every path that answers a control field value today --
 *       the head of an instance, the head of a task with a delivery -- the
 *       filter is told the subject and exactly the names of the rights the
 *       source answered, a name outside the core's catalogue among them; the
 *       source is asked once per call, with the scope addressed, and not by a
 *       read that answers no value.</li>
 *   <li><b>R2</b> A field the filter does not admit: {@code query} with it
 *       under {@code fields}, in {@code sort}, in both, with a malformed value,
 *       a list, a null and a cursor answers the same refusal on REST and MCP
 *       ({@code ROLE_INSUFFICIENT}, the message {@code roleListing}, {@code
 *       data} naming the call and the field by its path); the value sent is
 *       in no answer and no log line, and no row of the instances is
 *       read.</li>
 *   <li><b>R3</b> Of two fields only the second refused: the second is named.
 *       A field two versions declare differently: one question with both
 *       declarations.</li>
 *   <li><b>R4</b> Not asked by {@code query} without a field, {@code query} of
 *       tasks, an undeclared name, or any other call of the declaration; asked
 *       once by a listing that names a field, and again by its next page.</li>
 *   <li><b>R6</b> A source that answers no facts or another subject: {@code
 *       UNEXPECTED_FAILURE} on both surfaces, with no value in an answer or a
 *       log line.</li>
 * </ul>
 *
 * <p>R5, the community build, is held by {@code CommunityDefaultsIT} and the
 * listing suites, which run without this profile. Runs against a real
 * PostgreSQL under the runtime role; every expectation is written here.
 */
@QuarkusTest
@TestProfile(ReadFilterSeamProfile.class)
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class ReadFilterSeamIT {

    private static final String QUERY = "dispatch_query";
    private static final String READ = "dispatch_read";
    private static final String OBJECT = "object";
    private static final String INSTANCE = "instance";
    private static final String SORT = "sort";
    private static final String AFTER = "after";
    private static final String PAGE_SIZE = "page_size";
    private static final String NEXT_CURSOR = "next_cursor";
    private static final String TITLE = "title";
    private static final String VALUES = "values";
    private static final String AMOUNT = "amount";
    private static final String NOTE = "note";
    private static final String TAGS = "tags";
    private static final String SIZE = "size";
    private static final String BY_AMOUNT = "fields.amount";
    private static final String SENT = "zz-sent-value-6631";
    private static final String IN_FORCE = "zz-value-in-force-6632";
    private static final String DENIED = "ROLE_INSUFFICIENT";
    private static final String UNEXPECTED = "UNEXPECTED_FAILURE";

    /** A statement that reads the rows of the instances. */
    private static final Pattern READS_INSTANCES = Pattern.compile(
        "(?i)\\bdispatch\\.instance(\\s|$)");

    @Inject TestIdentityAssociation identity;
    @Inject ReplacedReadFilter filter;
    @Inject ReplacedCallerFactsSource source;
    @Inject ControlFieldReadFilter injectedFilter;
    @Inject CallerFactsSource injectedSource;

    @BeforeEach
    void stage() {
        PlatformFixture.grantDirectoryAccess();
        ReadWire.stage();
        filter.reset();
        source.reset();
        InstanceWire.as(identity, InstanceWire.CONSOLE);
    }

    @Test
    void under_the_profile_the_parts_injected_are_the_doubles() {
        assertThat(List.of(ClientProxy.unwrap(injectedFilter).getClass(),
                ClientProxy.unwrap(injectedSource).getClass()))
            .as("the profile enables the doubles, and not the community defaults "
                + "CommunityDefaultsIT finds")
            .containsExactly(ReplacedReadFilter.class, ReplacedCallerFactsSource.class);
    }

    // -----------------------------------------------------------------------
    // R1
    // -----------------------------------------------------------------------

    @Test
    void the_filter_is_told_the_facts_the_source_answers_on_every_path_that_answers_a_value() {
        String selector = ReadWire.plant("seam-facts");
        String instance = address(ReadWire.started(selector, start("with a value",
            Map.of(AMOUNT, 3))));
        String task = delivered(selector, instance, 9);
        String bare = address(ReadWire.started(selector, start("without a value", Map.of())));

        Map<String, Supplier<Response>> reads = new LinkedHashMap<>();
        reads.put("the head of an instance on MCP", () -> InstanceWire.mcp(READ,
            Map.of(InstanceWire.ADDRESS, instance)));
        reads.put("the head of an instance on REST", () -> given().get(
            InstanceWire.path(instance)));
        reads.put("the head of a task with a delivery on MCP", () -> InstanceWire.mcp(READ,
            Map.of(InstanceWire.ADDRESS, task)));
        reads.put("the head of a task with a delivery on REST", () -> given().get(
            InstanceWire.path(task)));

        List<String> offences = new ArrayList<>();
        for (Map.Entry<String, Supplier<Response>> read : reads.entrySet()) {
            filter.reset();
            source.reset();
            Response answer = read.getValue().get();
            assertThat(answer.statusCode()).as(read.getKey()).isEqualTo(200);
            List<ReplacedCallerFactsSource.Call> asked = source.calls();
            if (asked.size() != 1) {
                offences.add(read.getKey() + ": the source was asked " + asked.size() + " times");
                continue;
            }
            ReplacedCallerFactsSource.Call call = asked.get(0);
            if (!InstanceWire.SUBJECT.equals(call.subject())
                    || !InstanceWire.SCOPE.equals(call.scopeId())
                    || !InstanceWire.SLUG.equals(call.scope())) {
                offences.add(read.getKey() + ": the source was asked with " + call);
            }
            CallerFacts answered = call.answered();
            if (filter.calls().isEmpty()) {
                offences.add(read.getKey() + ": the filter was not asked");
            }
            for (ReplacedReadFilter.Call value : filter.calls()) {
                if (answered == null || !answered.subject().equals(value.caller())
                        || !answered.rights().equals(value.rights())
                        || !value.rights().contains(ReplacedCallerFactsSource.OUTSIDE)) {
                    offences.add(read.getKey() + ": the filter was told " + value.caller() + " "
                        + value.rights() + " for " + value.field());
                }
            }
        }
        assertThat(offences)
            .as("RED STATE, expected before the source: the filter is told the caller and the "
                + "source is never asked. Told the subject and exactly the rights the source "
                + "answered, the source asked once per read with the scope addressed")
            .isEmpty();

        filter.reset();
        source.reset();
        InstanceWire.answer(InstanceWire.mcp(READ, Map.of(InstanceWire.ADDRESS, bare)));
        assertThat(filter.calls()).as("a read that answers no value asks no filter").isEmpty();
        assertThat(source.calls()).as("and so no source").isEmpty();
    }

    // -----------------------------------------------------------------------
    // R2
    // -----------------------------------------------------------------------

    @Test
    void a_field_the_filter_does_not_admit_is_refused_the_same_on_both_surfaces_before_a_row() {
        String selector = plant("seam-listing");
        String cursor = String.valueOf(InstanceWire.answer(InstanceWire.mcp(QUERY,
            arguments(selector, Map.of(SORT, BY_AMOUNT, PAGE_SIZE, 1)))).get(NEXT_CURSOR));
        assertThat(cursor).as("a cursor of the sorted listing").isNotEqualTo("null");
        filter.reset();
        filter.refuse(AMOUNT);

        Map<String, Object> nulled = new LinkedHashMap<>();
        nulled.put(AMOUNT, null);
        List<Case> cases = List.of(
            new Case("a value", Map.of(InstanceWire.FIELDS, Map.of(AMOUNT, 3)), true,
                List.of(BY_AMOUNT)),
            new Case("the sort", Map.of(SORT, BY_AMOUNT), true, List.of(SORT, BY_AMOUNT)),
            new Case("both", Map.of(InstanceWire.FIELDS, Map.of(AMOUNT, 3), SORT, BY_AMOUNT),
                true, List.of(BY_AMOUNT)),
            new Case("a malformed value", Map.of(InstanceWire.FIELDS, Map.of(AMOUNT, SENT)),
                true, List.of(BY_AMOUNT)),
            new Case("a list", Map.of(InstanceWire.FIELDS, Map.of(AMOUNT, List.of(SENT))),
                false, List.of(BY_AMOUNT)),
            new Case("a null", Map.of(InstanceWire.FIELDS, nulled), false, List.of(BY_AMOUNT)),
            new Case("a cursor", Map.of(SORT, BY_AMOUNT, PAGE_SIZE, 1, AFTER, cursor), true,
                List.of(SORT, BY_AMOUNT)));

        String pattern = Contract.messages().get("roleListing")[1];
        List<String> offences = new ArrayList<>();
        List<String> logged = new ArrayList<>();
        for (Case refused : cases) {
            RecordedStatements.clear();
            Response overMcp = logged(logged, () -> InstanceWire.mcp(QUERY,
                arguments(selector, refused.arguments())));
            expectRefused(offences, refused.what() + " on MCP",
                ProbeCatalogue.seenOnMcp(QUERY, overMcp), QUERY, pattern, refused.offenders());
            if (refused.overRest()) {
                Response overRest = logged(logged, () -> rest(selector, refused.arguments()));
                if (overRest.statusCode() != 403) {
                    offences.add(refused.what() + " on REST: status " + overRest.statusCode());
                }
                expectRefused(offences, refused.what() + " on REST",
                    ProbeCatalogue.seenOnRest("query", overRest), "query", pattern,
                    refused.offenders());
                expectNoValue(offences, refused.what() + " on REST", overRest.asString(), cursor);
            }
            expectNoValue(offences, refused.what() + " on MCP", overMcp.asString(), cursor);
            List<String> read = RecordedStatements.recorded().stream()
                .filter(statement -> READS_INSTANCES.matcher(statement).find()).toList();
            if (!read.isEmpty()) {
                offences.add(refused.what() + ": the rows of the instances were read");
            }
        }
        assertThat(offences)
            .as("RED STATE, expected before the question: the listing is answered, or refused "
                + "by the check of the value, the type or the cursor. Refused alike, naming the "
                + "field, no value, no row read")
            .isEmpty();
        assertThat(logged).as("no log line carries a value sent")
            .noneMatch(line -> line.contains(SENT) || line.contains(cursor));

        filter.reset();
        RecordedStatements.clear();
        InstanceWire.answer(InstanceWire.mcp(QUERY, arguments(selector,
            Map.of(InstanceWire.FIELDS, Map.of(AMOUNT, 3)))));
        assertThat(RecordedStatements.recorded())
            .as("RED STATE, observed: the same listing, admitted, reads the rows of the "
                + "instances, so the probe above sees a read where one happens")
            .anyMatch(statement -> READS_INSTANCES.matcher(statement).find());
    }

    // -----------------------------------------------------------------------
    // R3
    // -----------------------------------------------------------------------

    @Test
    void of_two_fields_the_second_refused_is_named_and_two_declarations_are_one_question() {
        String selector = plant("seam-two");
        filter.refuse(NOTE);

        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put(AMOUNT, 3);
        fields.put(NOTE, SENT);
        Map<String, Object> refused = InstanceWire.refusal(InstanceWire.mcp(QUERY,
            arguments(selector, Map.of(InstanceWire.FIELDS, fields))));
        assertThat(List.of(refused.get(InstanceWire.REASON),
                InstanceWire.data(refused).get("offenders")))
            .as("RED STATE, expected before the question: the listing is answered. The second "
                + "field is the one named")
            .containsExactly(DENIED, List.of("fields." + NOTE));
        assertThat(filter.listings()).extracting(ReplacedReadFilter.Listing::field)
            .as("both fields asked, in the order sent").containsExactly(AMOUNT, NOTE);

        filter.reset();
        InstanceWire.answer(InstanceWire.mcp(QUERY, arguments(selector,
            Map.of(InstanceWire.FIELDS, Map.of(SIZE, 3)))));
        assertThat(filter.listings())
            .extracting(ReplacedReadFilter.Listing::field, ReplacedReadFilter.Listing::types)
            .as("a field a number in version 1 and a text in version 2: one question with "
                + "both declarations")
            .containsExactly(org.assertj.core.groups.Tuple.tuple(SIZE,
                List.of("number", "text")));
    }

    // -----------------------------------------------------------------------
    // R4
    // -----------------------------------------------------------------------

    @Test
    void no_call_but_a_listing_that_names_a_field_asks_whether_the_caller_may_list_by_it() {
        String selector = plant("seam-calls");
        String instance = address(ReadWire.started(selector, start("calls",
            Map.of(AMOUNT, 4, NOTE, IN_FORCE))));
        String task = address(ReadWire.sent(selector, instance, Map.of(TITLE, "a task")));
        InstanceWire.as(identity, InstanceWire.CONSOLE, InstanceWire.EXECUTOR);

        List<String> declared = ProcessVerb.names(Surface.REST);
        assertThat(ProbeCatalogue.all()).extracting(ProbeCatalogue.Call::name)
            .as("the catalogue of the probes carries every call of the declaration, so a new "
                + "call is held here too")
            .containsExactlyInAnyOrderElementsOf(declared);

        List<String> offences = new ArrayList<>();
        for (String name : declared) {
            ProbeCatalogue.Call call = ProbeCatalogue.all().stream()
                .filter(candidate -> candidate.name().equals(name)).findFirst().orElseThrow();
            String target = switch (call.target()) {
                case TASK -> task;
                case INSTANCE -> instance;
                case COLLECTION -> null;
            };
            unasked(offences, call.tool(), () -> mcp(call, selector, target));
            unasked(offences, call.name() + " on REST", () -> rest(call, selector, target));
        }
        unasked(offences, "query of instances by an undeclared name", () -> InstanceWire.mcp(
            QUERY, arguments(selector, Map.of(InstanceWire.FIELDS, Map.of("owner", "x")))));
        unasked(offences, "query of instances sorted by an undeclared name", () ->
            InstanceWire.mcp(QUERY, arguments(selector, Map.of(SORT, "fields.owner"))));
        unasked(offences, "query of tasks", () -> InstanceWire.mcp(QUERY, Map.of("scope",
            InstanceWire.SLUG, "selector", selector, OBJECT, "task")));
        assertThat(offences).as("no other call asks whether the caller may list by a field, "
            + "and none asks the source without asking the filter").isEmpty();

        ReadWire.started(selector, start("another", Map.of(AMOUNT, 4)));
        Map<String, Object> first = InstanceWire.answer(InstanceWire.mcp(QUERY,
            arguments(selector, Map.of(InstanceWire.FIELDS, Map.of(AMOUNT, 4), SORT, BY_AMOUNT,
                PAGE_SIZE, 1))));
        assertThat(filter.listings()).extracting(ReplacedReadFilter.Listing::field)
            .as("RED STATE, expected before the question: never asked. A listing that names "
                + "the field under fields and in sort asks once")
            .containsExactly(AMOUNT);
        assertThat(source.calls()).as("and the source once").hasSize(1);
        assertThat(filter.listings().get(0).rights())
            .as("told the rights the source answered")
            .isEqualTo(source.calls().get(0).answered().rights());

        Object cursor = first.get(NEXT_CURSOR);
        assertThat(cursor).as("a page follows").isNotNull();
        filter.reset();
        source.reset();
        InstanceWire.answer(InstanceWire.mcp(QUERY, arguments(selector,
            Map.of(InstanceWire.FIELDS, Map.of(AMOUNT, 4), SORT, BY_AMOUNT, PAGE_SIZE, 1,
                AFTER, cursor))));
        assertThat(filter.listings()).extracting(ReplacedReadFilter.Listing::field)
            .as("the next page asks again").containsExactly(AMOUNT);
        assertThat(source.calls()).as("and the source again, once").hasSize(1);
    }

    // -----------------------------------------------------------------------
    // R6
    // -----------------------------------------------------------------------

    @Test
    void a_source_that_answers_no_facts_or_another_subject_is_an_unexpected_failure() {
        String selector = plant("seam-source");
        String instance = address(ReadWire.started(selector, start("in force",
            Map.of(NOTE, IN_FORCE))));

        List<String> offences = new ArrayList<>();
        List<String> logged = new ArrayList<>();
        for (ReplacedCallerFactsSource.Answer answer : List.of(
                ReplacedCallerFactsSource.Answer.NONE,
                ReplacedCallerFactsSource.Answer.ANOTHER_SUBJECT)) {
            source.arm(answer);
            Map<String, Supplier<Response>> calls = new LinkedHashMap<>();
            calls.put("read on MCP", () -> InstanceWire.mcp(READ,
                Map.of(InstanceWire.ADDRESS, instance)));
            calls.put("query on MCP", () -> InstanceWire.mcp(QUERY, arguments(selector,
                Map.of(InstanceWire.FIELDS, Map.of(NOTE, SENT)))));
            calls.put("read on REST", () -> given().get(InstanceWire.path(instance)));
            calls.put("query on REST", () -> rest(selector,
                Map.of(InstanceWire.FIELDS, Map.of(NOTE, SENT))));
            for (Map.Entry<String, Supplier<Response>> call : calls.entrySet()) {
                Response failed = logged(logged, call.getValue());
                String what = answer + ", " + call.getKey();
                ProbeCatalogue.Seen seen = call.getKey().endsWith("MCP")
                    ? ProbeCatalogue.seenOnMcp("", failed) : ProbeCatalogue.seenOnRest("", failed);
                if (!UNEXPECTED.equals(seen.reason())) {
                    offences.add(what + ": " + failed.asString());
                }
                if (call.getKey().endsWith("REST") && failed.statusCode() != 500) {
                    offences.add(what + ": status " + failed.statusCode());
                }
                String body = failed.asString();
                if (body.contains(IN_FORCE) || body.contains(SENT)
                        || body.contains(ReplacedCallerFactsSource.FOREIGN)
                        || body.contains(ReplacedCallerFactsSource.OUTSIDE)) {
                    offences.add(what + ": the answer carries a value");
                }
            }
        }
        assertThat(offences)
            .as("RED STATE, expected before the source: the source is never asked and every "
                + "call is answered. An unexpected failure on both surfaces, carrying nothing")
            .isEmpty();
        assertThat(logged).as("no log line carries a value, the subject answered or a right")
            .noneMatch(line -> line.contains(IN_FORCE) || line.contains(SENT)
                || line.contains(ReplacedCallerFactsSource.FOREIGN)
                || line.contains(ReplacedCallerFactsSource.OUTSIDE));
        assertThat(filter.calls()).as("the filter is never told facts the core refused")
            .isEmpty();
        assertThat(filter.listings()).isEmpty();
    }

    // -----------------------------------------------------------------------

    /** One refused listing: what it is, its arguments, whether REST can carry them, and the paths named. */
    private record Case(String what, Map<String, Object> arguments, boolean overRest,
                        List<String> offenders) {
    }

    private static void expectRefused(List<String> offences, String what,
                                      ProbeCatalogue.Seen seen, String call, String pattern,
                                      List<String> offenders) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("attempted", call);
        data.put("offenders", offenders);
        if (!seen.refused() || !DENIED.equals(seen.reason())
                || !pattern.replace("{call}", call).equals(seen.message())
                || !data.equals(seen.data())) {
            offences.add(what + ": " + seen.body());
        }
    }

    private static void expectNoValue(List<String> offences, String what, String body,
                                      String cursor) {
        if (body.contains(SENT) || body.contains(cursor) || body.contains(IN_FORCE)
                || body.contains(ReplacedCallerFactsSource.OUTSIDE)) {
            offences.add(what + ": the answer carries a value sent");
        }
    }

    /**
     * Makes a call and adds an offence where it asked whether the caller may
     * list by a field, asked the source more than once, or asked the source
     * without asking the filter.
     */
    private void unasked(List<String> offences, String what, Supplier<Response> call) {
        filter.reset();
        source.reset();
        call.get();
        if (!filter.listings().isEmpty()) {
            offences.add(what + ": asked about " + filter.listings());
        }
        int asked = source.calls().size();
        if (asked > 1 || asked == 1 && filter.calls().isEmpty()) {
            offences.add(what + ": the source asked " + asked + " times, the filter "
                + filter.calls().size() + " times");
        }
    }

    private static Response mcp(ProbeCatalogue.Call call, String selector,
                                @Nullable String address) {
        Map<String, Object> arguments = new LinkedHashMap<>(ProbeCatalogue.arguments(call,
            InstanceWire.SLUG, selector));
        if (address != null) {
            arguments.put(InstanceWire.ADDRESS, address);
        }
        return InstanceWire.mcp(call.tool(), arguments);
    }

    private static Response rest(ProbeCatalogue.Call call, String selector,
                                 @Nullable String address) {
        String at = address == null ? "/api/" + InstanceWire.SLUG + "/" + selector
            : InstanceWire.path(address);
        String path = call.colon() == null ? at : at + ":" + call.colon();
        return ProbeCatalogue.restRequest(call, InstanceWire.SLUG, selector)
            .request(call.method(), path);
    }

    /**
     * A selector of two versions: version 1 in force declares the number
     * {@code amount}, the text {@code note}, the list of texts {@code tags}
     * and the number {@code size}, each optional in its start contract, and
     * the activity {@code review}; version 2, a draft, declares {@code size} a
     * text. Three instances are
     * started on version 1, with the amounts 1, 2 and 3.
     */
    private static String plant(String prefix) {
        DefinitionFixture plant = new DefinitionFixture(InstanceWire.TENANT, InstanceWire.SCOPE);
        String name = prefix + "-" + InstanceWire.suffix();
        long selector = plant.selector(name);
        long first = plant.version(selector, 1, "active", true, false, false);
        for (long field : List.of(plant.field(first, AMOUNT, "number", null),
                plant.field(first, NOTE, "text", null),
                plant.field(first, TAGS, "text", null, true),
                plant.field(first, SIZE, "number", null))) {
            plant.startField(first, field, false);
        }
        plant.activity(first, "review", false, false, false, "text", true);
        long second = plant.version(selector, 2, "draft", true, false, false);
        plant.field(second, SIZE, "text", null);
        for (int amount = 1; amount <= 3; amount++) {
            ReadWire.started(name, start("instance " + amount, Map.of(AMOUNT, amount)));
        }
        return name;
    }

    /** A task of the activity review sent, taken up and delivered with the amount given. */
    private String delivered(String selector, String instance, int amount) {
        String task = address(ReadWire.sent(selector, instance, Map.of(TITLE, "a task")));
        InstanceWire.as(identity, InstanceWire.EXECUTOR);
        Map<String, Object> claimed = InstanceWire.answer(InstanceWire.mcp("dispatch_claim",
            Map.of(InstanceWire.ADDRESS, task)));
        Map<String, Object> delivery = new LinkedHashMap<>();
        delivery.put(InstanceWire.ADDRESS, task);
        delivery.put("receipt", claimed.get("receipt"));
        delivery.put(InstanceWire.TOKEN, claimed.get(InstanceWire.TOKEN));
        delivery.put(InstanceWire.FIELDS, Map.of("text", "zz-return-text", VALUES,
            Map.of(AMOUNT, amount)));
        InstanceWire.answer(InstanceWire.mcp("dispatch_deliver", delivery));
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        return task;
    }

    private static Map<String, Object> start(String title, Map<String, Object> values) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put(TITLE, title);
        if (!values.isEmpty()) {
            fields.put(VALUES, values);
        }
        return fields;
    }

    private static String address(Map<String, Object> answer) {
        return String.valueOf(answer.get(InstanceWire.ADDRESS));
    }

    /** The arguments of {@code query} of the instances of a selector on the assistant surface. */
    private static Map<String, Object> arguments(String selector, Map<String, Object> narrowed) {
        Map<String, Object> arguments = new LinkedHashMap<>();
        arguments.put("scope", InstanceWire.SLUG);
        arguments.put("selector", selector);
        arguments.put(OBJECT, INSTANCE);
        arguments.putAll(narrowed);
        return arguments;
    }

    /** {@code query} of instances on REST: the plain GET, each control field as {@code fields.<name>}. */
    @SuppressWarnings("unchecked")
    private static Response rest(String selector, Map<String, Object> narrowed) {
        RequestSpecification request = given().queryParam(OBJECT, INSTANCE);
        for (Map.Entry<String, Object> argument : narrowed.entrySet()) {
            if (InstanceWire.FIELDS.equals(argument.getKey())) {
                for (Map.Entry<String, Object> field
                        : ((Map<String, Object>) argument.getValue()).entrySet()) {
                    request = request.queryParam(InstanceWire.FIELDS + "." + field.getKey(),
                        String.valueOf(field.getValue()));
                }
            } else {
                request = request.queryParam(argument.getKey(), argument.getValue());
            }
        }
        return request.get("/api/" + InstanceWire.SLUG + "/" + selector);
    }

    private static <T> T logged(List<String> lines, Supplier<T> call) {
        Handler capture = new Handler() {
            @Override
            public void publish(LogRecord logged) {
                lines.add(ai.kumbuka.dispatch.fixture.LogLines.text(logged));
            }

            @Override
            public void flush() {
                // nothing buffered
            }

            @Override
            public void close() {
                // nothing held
            }
        };
        Logger root = Logger.getLogger("");
        root.addHandler(capture);
        try {
            return call.get();
        } finally {
            root.removeHandler(capture);
        }
    }
}
