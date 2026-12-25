/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.contract;

import ai.kumbuka.dispatch.CounterProbe;
import ai.kumbuka.dispatch.domain.DefinitionFixture;
import ai.kumbuka.dispatch.domain.InstanceFixture;
import ai.kumbuka.dispatch.platform.PlatformFixture;
import ai.kumbuka.dispatch.surface.InstanceWire;
import ai.kumbuka.dispatch.surface.ReadWire;
import ai.kumbuka.dispatch.surface.TaskWire;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.test.security.TestIdentityAssociation;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.ConfigProvider;
import org.jboss.logmanager.ExtLogRecord;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import javax.sql.DataSource;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The conformance probe of the control fields of the dispatch service
 * (REA-0026 D8, step S2): the whole catalogue of the community part
 * (DEC-0060/C1), each type as a single field and as a field marked many
 * (C2), written whole with the act that writes it (C3), checked against the
 * version of its instance (C5, DEC-0056/C8), with every number read exactly
 * (C7, C12) and every text stored as it was sent (C7); and the members of a
 * list in force replaced as a set by the act that puts it in force
 * (REA-0026 D4, D22; DEC-0056/C10). The time types {@code datetime}, {@code
 * time} and {@code duration} (REA-0026 S8, D28, D29) are declared with {@code
 * define} on a selector of their own, each single and marked many, written and
 * read through both surfaces and refused outside the form of DEC-0060/C13 and
 * the bounds of C7. A listing compares them (REA-0026 S9, D31; DEC-0060/C9):
 * a filter by a single value compares the value whatever admitted form it
 * was sent in, a filter by membership answers the instances whose list in
 * force holds it, a value outside the form or the bounds is refused by the
 * path of its field, and a sort by a single field orders by the value and
 * then the number, page by page.
 *
 * <p>The whole probe runs with the JVM and every session of the database in a
 * zone other than UTC ({@link NonUtcZoneProfile}), so that no value depends on
 * the zone it is written or read in (REA-0026 section 5, D29).
 *
 * <p>Runs against a real PostgreSQL, the service under its runtime role
 * {@code kumbuka_dispatch} with forced row-level security, through REST and
 * through the assistant surface, with the log of the whole service captured.
 * The versions are planted by the fixtures, since no call defines one yet.
 * Every expectation is a literal of this class, written from the order and
 * from DEC-0060; nothing is read from the production code.
 *
 * <p>Every refusal case of DEC-0060/C5 the community part can meet is made
 * here, on both surfaces, and recorded red on every build: the refusal is
 * expected by its code, its rule and the path of its field, and neither the
 * answer nor a captured log line carries the value sent, in the forms {@link
 * #assertRefused}, {@link #assertUnlogged} and {@link
 * #assertUnloggedInEitherForm} look for. The four codes are
 * those of REA-0026 D21: a value not of its field's type is {@code
 * ARGUMENT_INVALID} by the rule of the mistyped field, a choice outside its
 * enumeration {@code ARGUMENT_INVALID} by the rule of the enumeration, a
 * required field that is absent or an empty required list {@code
 * ARGUMENT_MISSING}, and an undeclared field {@code ARGUMENT_UNKNOWN}. Every
 * refusal is checked to name, under {@code data.attempted}, exactly the call
 * that was refused, as its surface names it: {@code start} or {@code deliver}
 * over REST, {@code dispatch_start} or {@code dispatch_deliver} over MCP. A
 * value of a time type refused is looked for in every captured log line in
 * both forms, as the JSON string it was sent in and bare, with no letter and
 * no digit touching it ({@link LoggedValues}); the other values sent, each a
 * marker of this class or a literal of its case, as they stand.
 */
@QuarkusTest
@TestProfile(NonUtcZoneProfile.class)
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
@CounterProbe
class ControlFieldConformanceIT {

    /**
     * The seven types of the community part of the catalogue besides the
     * time types, in the order of DEC-0060/C1; the time types are probed on a
     * selector of their own, below.
     */
    private static final List<String> TYPES = List.of("boolean", "number", "date", "text",
        "choice", "ref", "secret_ref");

    /** The three time types of the community part, in the order of DEC-0060/C1. */
    private static final List<String> TIME_TYPES = List.of("datetime", "time", "duration");

    private static final String OBJECT = "object";
    private static final String INSTANCE = "instance";
    private static final String SORT = "sort";
    private static final String FIELDS_PREFIX = "fields.";
    private static final String PAGE_SIZE = "page_size";
    private static final String AFTER = "after";
    private static final String START = "start";
    private static final String DELIVER = "deliver";
    private static final String PREFIX = "dispatch_";
    private static final String VALUES = "values";
    private static final String OFFENDERS = "offenders";
    private static final String ACCEPTS = "accepts";
    private static final String INVALID = "ARGUMENT_INVALID";
    private static final String MISSING = "ARGUMENT_MISSING";
    private static final String UNKNOWN = "ARGUMENT_UNKNOWN";

    /** The rules of the four codes, as their messages word them. */
    private static final String MISTYPED = "a value of another type than its field's";
    private static final String UNENUMERATED = "a value outside the enumeration";
    private static final String REQUIRED = "the start contract of the version requires it";
    private static final String UNDECLARED = "a field the start contract of the version does "
        + "not name";

    /** A number no answer and no line may carry. */
    private static final String MARKER_NUMBER = "4242.4242424242";

    /** U+1F600, one code point outside the basic plane, two UTF-16 units. */
    private static final String GRINNING = new String(Character.toChars(0x1F600));

    /** The reader of the answers: every number as the decimal of its literal. */
    private static final ObjectMapper ANSWERS = new ObjectMapper()
        .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);

    /** JSON in UTF-8, the encoding every text of this probe is sent in. */
    private static final String JSON_UTF8 = "application/json; charset=UTF-8";

    /** The two surfaces a call is made on. */
    private enum Way { REST, MCP }

    /**
     * A call by the name each surface gives it under {@code data.attempted}
     * of a refusal: REST by its verb, MCP by its tool.
     */
    private record Call(String rest, String mcp) {

        String on(Way way) {
            return way == Way.REST ? rest : mcp;
        }
    }

    /** A start of an instance, as REST and MCP name it. */
    private static final Call AT_START = new Call("start", "dispatch_start");

    /** A delivery of a task, as REST and MCP name it. */
    private static final Call AT_DELIVERY = new Call("deliver", "dispatch_deliver");

    @Inject TestIdentityAssociation identity;

    /** The pool of the service, whose sessions run in the zone of the profile. */
    @Inject DataSource dataSource;

    /** The text no answer and no line may carry, fresh per test. */
    private String marker;

    /** The selector whose version declares every type, single and marked many. */
    private String selector;
    private long selectorId;
    private final Map<String, Long> fieldIds = new LinkedHashMap<>();

    @AfterAll
    static void restoreZone() {
        TimeZone.setDefault(NonUtcZoneProfile.ORIGINAL);
    }

    @BeforeEach
    void stage() {
        ReadWire.stage();
        marker = "zzmark" + InstanceWire.suffix();
        plantCatalogue();
        InstanceWire.as(identity, InstanceWire.CONSOLE);
    }

    // =======================================================================
    // The refusal cases of DEC-0060/C5, each on both surfaces
    // =======================================================================

    @Test
    void case_01_a_field_the_version_does_not_declare_is_refused_as_unknown() {
        String undeclared = "zzmark_" + InstanceWire.suffix();
        List<String> lines = logged(() -> {
            for (Way way : Way.values()) {
                assertRefused(way, AT_START, "an undeclared field", start(way, selector,
                        "{\"" + undeclared + "\":\"" + marker + "\"}"),
                    UNKNOWN, UNDECLARED, ACCEPTS, startContract(), marker, undeclared);
            }
            taken(Way.MCP, start(Way.MCP, selector, "{\"one_text\":\"a text\"}"));
        });
        assertUnlogged(lines, marker, undeclared);
    }

    @Test
    void case_02_a_value_of_another_type_is_refused_as_mistyped_for_each_type() {
        Map<String, String> wrong = new LinkedHashMap<>();
        wrong.put("one_boolean", "\"" + marker + "-true\"");
        wrong.put("one_number", "\"" + MARKER_NUMBER + "\"");
        wrong.put("one_date", "\"2087-13-31\"");
        wrong.put("one_text", MARKER_NUMBER);
        wrong.put("one_choice", MARKER_NUMBER);
        wrong.put("one_ref", MARKER_NUMBER);
        wrong.put("one_secret_ref", MARKER_NUMBER);
        List<String> lines = logged(() -> {
            for (Way way : Way.values()) {
                for (Map.Entry<String, String> value : wrong.entrySet()) {
                    assertRefused(way, AT_START, value.getKey() + " = " + value.getValue(),
                        start(way, selector, "{\"" + value.getKey() + "\":" + value.getValue()
                            + "}"),
                        INVALID, MISTYPED, OFFENDERS, List.of(path(value.getKey())), marker,
                        MARKER_NUMBER, "2087-13-31");
                }
                for (String example : List.of("{\"one_boolean\":\"true\"}",
                        "{\"one_number\":\"0.1\"}", "{\"one_date\":\"2026-13-01\"}",
                        "{\"one_text\":7}")) {
                    assertRefused(way, AT_START, example, start(way, selector, example),
                        INVALID, MISTYPED, OFFENDERS, List.of(path(example.substring(2, example.indexOf("\":")))));
                }
            }
            taken(Way.REST, start(Way.REST, selector, "{\"one_boolean\":true,\"one_number\":0.1,"
                + "\"one_date\":\"2026-12-01\",\"one_text\":\"7\"}"));
        });
        assertUnlogged(lines, marker, MARKER_NUMBER, "2087-13-31");
    }

    @Test
    void case_03_a_missing_required_field_and_an_empty_required_list_are_refused_as_missing() {
        String required = plantRequired();
        List<String> lines = logged(() -> {
            for (Way way : Way.values()) {
                assertRefused(way, AT_START, "the required single field absent",
                    start(way, required, "{\"need_many\":[\"" + marker + "\"]}"),
                    MISSING, REQUIRED, OFFENDERS, List.of(path("need_one")), marker);
                assertRefused(way, AT_START, "the required list as []", start(way, required,
                        "{\"need_one\":\"" + marker + "\",\"need_many\":[]}"),
                    MISSING, REQUIRED, OFFENDERS, List.of(path("need_many")), marker);
                assertRefused(way, AT_START, "the required list absent", start(way, required,
                        "{\"need_one\":\"" + marker + "\"}"),
                    MISSING, REQUIRED, OFFENDERS, List.of(path("need_many")), marker);
            }
            taken(Way.MCP, start(Way.MCP, required,
                "{\"need_one\":\"a text\",\"need_many\":[\"one element\"]}"));
        });
        assertUnlogged(lines, marker);
    }

    @Test
    void case_04_a_choice_outside_its_enumeration_is_refused_single_and_in_a_list() {
        List<String> lines = logged(() -> {
            for (Way way : Way.values()) {
                assertRefused(way, AT_START, "a single choice", start(way, selector,
                        "{\"one_choice\":\"" + marker + "\"}"),
                    INVALID, UNENUMERATED, OFFENDERS, List.of(path("one_choice")), marker);
                assertRefused(way, AT_START, "an element of a list", start(way, selector,
                        "{\"many_choice\":[\"low\",\"" + marker + "\"]}"),
                    INVALID, UNENUMERATED, OFFENDERS, List.of(path("many_choice")), marker);
            }
            taken(Way.REST, start(Way.REST, selector,
                "{\"one_choice\":\"high\",\"many_choice\":[\"low\",\"high\"]}"));
        });
        assertUnlogged(lines, marker);
    }

    @Test
    void case_05_a_ref_that_is_no_platform_address_is_refused_as_mistyped() {
        List<String> lines = logged(() -> {
            for (Way way : Way.values()) {
                for (String ref : List.of("https://example.org/x", "document://",
                        "document://a b", "https://example.org/" + marker)) {
                    assertRefused(way, AT_START, ref, start(way, selector,
                            "{\"one_ref\":\"" + ref + "\"}"),
                        INVALID, MISTYPED, OFFENDERS, List.of(path("one_ref")), marker,
                        "example.org", "document://a b");
                }
                assertRefused(way, AT_START, "an element of a list", start(way, selector,
                        "{\"many_ref\":[\"document://acme/1\",\"https://example.org/" + marker
                            + "\"]}"),
                    INVALID, MISTYPED, OFFENDERS, List.of(path("many_ref")), marker);
            }
            taken(Way.MCP, start(Way.MCP, selector,
                "{\"one_ref\":\"document://acme/report/7\"}"));
        });
        assertUnlogged(lines, marker, "example.org", "document://a b");
    }

    @Test
    void case_06_a_secret_ref_outside_the_form_of_c8_is_refused_and_the_form_is_taken() {
        String tooLong = marker + "x".repeat(256 - marker.length());
        String longest = "Az09._/:-".repeat(28) + "abc";
        assertThat(tooLong).hasSize(256);
        assertThat(longest).hasSize(255);
        List<String> lines = logged(() -> {
            for (Way way : Way.values()) {
                for (String name : List.of("", tooLong, marker + " x", marker + "@x",
                        marker + "\u00e4")) {
                    assertRefused(way, AT_START, "[" + name + "]", start(way, selector,
                            "{\"one_secret_ref\":\"" + name + "\"}"),
                        INVALID, MISTYPED, OFFENDERS, List.of(path("one_secret_ref")), marker);
                }
                for (String name : List.of(longest, "vault:prod/db.password")) {
                    String instance = address(taken(way, start(way, selector,
                        "{\"one_secret_ref\":\"" + name + "\"}")));
                    assertThat(raw(way, instance))
                        .as("RED STATE, observed: %s is taken and read back as given", name)
                        .contains("\"field\":\"one_secret_ref\",\"value\":\"" + name + "\"");
                }
            }
        });
        assertUnlogged(lines, marker);
    }

    @Test
    void case_07_a_repeated_choice_or_ref_is_refused_and_a_repeated_text_is_kept_in_order() {
        List<String> lines = logged(() -> {
            for (Way way : Way.values()) {
                assertRefused(way, AT_START, "a choice twice", start(way, selector,
                        "{\"many_choice\":[\"high\",\"low\",\"high\"],\"one_text\":\"" + marker
                            + "\"}"),
                    INVALID, MISTYPED, OFFENDERS, List.of(path("many_choice")), marker);
                assertRefused(way, AT_START, "a ref twice", start(way, selector,
                        "{\"many_ref\":[\"document://" + marker + "/1\",\"document://" + marker
                            + "/1\"]}"),
                    INVALID, MISTYPED, OFFENDERS, List.of(path("many_ref")), marker);
                String instance = address(taken(way, start(way, selector,
                    "{\"many_text\":[\"b\",\"a\",\"b\"]}")));
                assertThat(raw(way, instance))
                    .as("RED STATE, observed: a text list takes a value twice, in its order")
                    .contains("\"field\":\"many_text\",\"value\":[\"b\",\"a\",\"b\"]");
            }
        });
        assertUnlogged(lines, marker);
    }

    @Test
    void case_08_a_text_above_4096_characters_is_refused_and_4096_outside_the_plane_taken() {
        String above = marker + "x".repeat(4097 - marker.length());
        String outside = GRINNING.repeat(4096);
        assertThat(outside.length()).as("8192 UTF-16 units").isEqualTo(8192);
        List<String> lines = logged(() -> {
            for (Way way : Way.values()) {
                assertRefused(way, AT_START, "4097 characters", start(way, selector,
                        "{\"one_text\":\"" + above + "\"}"),
                    INVALID, MISTYPED, OFFENDERS, List.of(path("one_text")), marker);
                assertRefused(way, AT_START, "4097 characters in a list", start(way, selector,
                        "{\"many_text\":[\"" + above + "\"]}"),
                    INVALID, MISTYPED, OFFENDERS, List.of(path("many_text")), marker);
                String instance = address(taken(way, start(way, selector,
                    "{\"one_text\":\"" + outside + "\"}")));
                assertThat(valueOf(read(way, instance), "one_text").asText()
                        .getBytes(StandardCharsets.UTF_8))
                    .as("RED STATE, observed: 4096 characters outside the basic plane are "
                        + "taken and read back byte for byte")
                    .isEqualTo(outside.getBytes(StandardCharsets.UTF_8));
            }
        });
        assertUnlogged(lines, marker);
    }

    @Test
    void case_09_a_list_for_a_single_field_and_a_single_value_for_a_list_are_refused() {
        List<String> lines = logged(() -> {
            for (Way way : Way.values()) {
                for (String type : TYPES) {
                    assertRefused(way, AT_START, "a list for one_" + type, start(way, selector,
                            "{\"one_" + type + "\":[\"" + marker + "\"]}"),
                        INVALID, MISTYPED, OFFENDERS, List.of(path("one_" + type)), marker);
                    assertRefused(way, AT_START, "a single value for many_" + type,
                        start(way, selector, "{\"many_" + type + "\":\"" + marker + "\"}"),
                        INVALID, MISTYPED, OFFENDERS, List.of(path("many_" + type)), marker);
                }
            }
            taken(Way.REST, start(Way.REST, selector,
                "{\"one_text\":\"a text\",\"many_text\":[\"a text\"]}"));
        });
        assertUnlogged(lines, marker);
    }

    @Test
    void case_10_a_field_of_a_type_the_build_does_not_carry_is_refused_as_mistyped() {
        String uncarried = plantUncarried();
        try {
            List<String> lines = logged(() -> {
                for (Way way : Way.values()) {
                    assertRefused(way, AT_START, "a record", start(way, uncarried,
                            "{\"nested\":{\"inner\":\"" + marker + "\"}}"),
                        INVALID, MISTYPED, OFFENDERS, List.of(path("nested")), marker);
                    assertRefused(way, AT_START, "a text for a record", start(way, uncarried,
                            "{\"nested\":\"" + marker + "\"}"),
                        INVALID, MISTYPED, OFFENDERS, List.of(path("nested")), marker);
                }
                taken(Way.MCP, start(Way.MCP, uncarried, "{\"plain\":\"a text\"}"));
            });
            assertUnlogged(lines, marker);
        } finally {
            removeUncarried();
        }
    }

    @Test
    void case_11_a_number_the_store_cannot_hold_is_refused_as_mistyped_and_never_fails() {
        List<String> lines = logged(() -> {
            for (Way way : Way.values()) {
                for (String number : List.of("1e200000", "1e-20000", "-1e200000")) {
                    Response refused = start(way, selector, "{\"one_number\":" + number + "}");
                    assertThat(text(refused)).as("no failure: %s", number)
                        .doesNotContain("UNEXPECTED_FAILURE");
                    assertRefused(way, AT_START, number, refused, INVALID, MISTYPED, OFFENDERS,
                        List.of(path("one_number")), number);
                }
                assertRefused(way, AT_START, "in a list", start(way, selector,
                        "{\"many_number\":[1,1e200000]}"),
                    INVALID, MISTYPED, OFFENDERS, List.of(path("many_number")), "1e200000");
            }
            taken(Way.REST, start(Way.REST, selector, "{\"one_number\":1e3}"));
        });
        assertUnlogged(lines, "1e200000", "1e-20000");
    }

    // =======================================================================
    // Exact numbers and texts as sent (DEC-0060/C7, C12; REA-0026 D9, D23)
    // =======================================================================

    /**
     * The bound of a list in the community build (REA-0026 D34): a list of
     * 1,001 elements, of texts and of numbers, is refused at a start and at a
     * delivery on both surfaces as a value not of its field's type, by the path
     * of its field, with no value and no element in the answer or a log line,
     * and writes no row -- no list, no element, no member, no act. A list of
     * 1,000 elements is taken at a start and at a delivery and read back as
     * 1,000.
     *
     * <p>RED STATE, observed 2026-12-12 on the checks of the pull request,
     * before the bound was added: the lists of 1,001 elements were taken.
     */
    @Test
    void case_12_a_list_above_1000_elements_is_refused_and_one_of_1000_taken() {
        List<String> lines = logged(() -> {
            for (Way way : Way.values()) {
                for (String field : List.of("many_text", "many_number")) {
                    Map<String, Long> before = DefinitionFixture.rowCounts();
                    assertRefused(way, AT_START, "1,001 elements of " + field + " at a start",
                        start(way, selector, "{\"" + field + "\":" + elements(field, 1_001) + "}"),
                        INVALID, MISTYPED, OFFENDERS, List.of(path(field)), marker,
                        MARKER_NUMBER);
                    assertThat(DefinitionFixture.rowCounts())
                        .as("the refused start over %s wrote no row of any table", way)
                        .isEqualTo(before);

                    String instance = address(taken(way, start(way, selector,
                        "{\"" + field + "\":" + elements(field, 1_000) + "}")));
                    assertThat(valueOf(read(way, instance), field).size())
                        .as("RED STATE, observed: 1,000 elements of %s are taken at a start over "
                            + "%s and read back as 1,000", field, way)
                        .isEqualTo(1_000);

                    Map<String, Object> claimed = claimed(instance);
                    before = DefinitionFixture.rowCounts();
                    assertRefused(way, AT_DELIVERY,
                        "1,001 elements of " + field + " at a delivery",
                        deliver(way, claimed, "{\"" + field + "\":" + elements(field, 1_001)
                            + "}"),
                        INVALID, MISTYPED, OFFENDERS, List.of(path(field)), marker,
                        MARKER_NUMBER);
                    assertThat(DefinitionFixture.rowCounts())
                        .as("the refused delivery over %s wrote no row of any table", way)
                        .isEqualTo(before);

                    taken(way, deliver(way, claimed, "{\"" + field + "\":"
                        + elements(field, 1_000) + "}"));
                    InstanceWire.as(identity, InstanceWire.CONSOLE);
                    ReadWire.on(PREFIX + "accept",
                        ReadWire.head(String.valueOf(claimed.get(InstanceWire.ADDRESS))), Map.of());
                    assertThat(valueOf(read(way, instance), field).size())
                        .as("1,000 elements of %s are taken at a delivery over %s, and once "
                            + "accepted read back as 1,000", field, way)
                        .isEqualTo(1_000);
                }
            }
        });
        assertUnlogged(lines, marker, MARKER_NUMBER);
    }

    @Test
    void a_number_written_through_rest_and_mcp_reads_back_as_the_same_json_literal() {
        for (Way written : Way.values()) {
            for (String number : List.of("0.1", "0.2", "123456789012345678901234567890",
                    "0.123456789012345678901234567890", "1.50")) {
                String instance = address(taken(written, start(written, selector,
                    "{\"one_number\":" + number + ",\"many_number\":[" + number + ",0.10,3]}")));
                for (Way read : Way.values()) {
                    assertThat(raw(read, instance))
                        .as("%s written over %s, read over %s", number, written, read)
                        .contains("\"field\":\"one_number\",\"value\":" + number + ",")
                        .contains("\"field\":\"many_number\",\"value\":[" + number
                            + ",0.10,3]");
                }
            }
        }
        String instance = address(taken(Way.MCP, start(Way.MCP, selector,
            "{\"one_number\":1e3}")));
        assertThat(raw(Way.REST, instance))
            .as("RED STATE, observed: a decimal is answered without an exponent")
            .contains("\"field\":\"one_number\",\"value\":1000,")
            .doesNotContain("1E+3");
    }

    @Test
    void a_text_reads_back_exactly_as_it_was_sent_and_is_stored_so() {
        String sent = "e\u0301 \"quoted\"\\\nnext";
        String json = "\"e\u0301 \\\"quoted\\\"\\\\\\nnext\"";
        String outside = GRINNING.repeat(4096);
        for (Way way : Way.values()) {
            String instance = address(taken(way, start(way, selector,
                "{\"one_text\":" + json + ",\"many_text\":[" + json + ",\"" + outside + "\"]}")));
            for (Way read : Way.values()) {
                JsonNode head = read(read, instance);
                assertThat(valueOf(head, "one_text").asText().getBytes(StandardCharsets.UTF_8))
                    .as("over %s, read over %s: the text as sent, not normalised", way, read)
                    .isEqualTo(sent.getBytes(StandardCharsets.UTF_8));
                assertThat(valueOf(head, "many_text").get(0).asText())
                    .isEqualTo(sent);
                assertThat(valueOf(head, "many_text").get(1).asText()).isEqualTo(outside);
            }
            assertThat(InstanceWire.rows("SELECT v.text_value FROM dispatch.field_value v "
                    + "JOIN dispatch.act a ON a.id = v.act_id "
                    + "WHERE a.instance_id = ? AND v.control_field_id = ?",
                    InstanceWire.instanceId(instance), fieldIds.get("one_text")))
                .as("RED STATE, observed: the store holds the two code points e and U+0301, "
                    + "not their composition U+00E9")
                .extracting(row -> row.get("text_value"))
                .containsExactly(sent)
                .doesNotContain("\u00e9 \"quoted\"\\\nnext");
        }
    }

    // =======================================================================
    // Lists (DEC-0060/C2, C3, C4)
    // =======================================================================

    @Test
    void a_list_of_each_type_reads_back_in_its_order_an_empty_one_as_empty() {
        Map<String, String> lists = threeOfEach();
        StringBuilder values = new StringBuilder("{");
        lists.forEach((field, list) -> values.append('"').append(field).append("\":")
            .append(list).append(','));
        values.setCharAt(values.length() - 1, '}');
        for (Way way : Way.values()) {
            String instance = address(taken(way, start(way, selector, values.toString())));
            String head = raw(way, instance);
            lists.forEach((field, list) -> assertThat(head)
                .as("%s over %s, in the order given", field, way)
                .contains("\"field\":\"" + field + "\",\"value\":" + list + ","));

            for (String type : TYPES) {
                String empty = address(taken(way, start(way, selector,
                    "{\"many_" + type + "\":[]}")));
                assertThat(raw(way, empty)).as("an empty %s list over %s", type, way)
                    .contains("\"field\":\"many_" + type + "\",\"value\":[],");
                assertThat(valuesOf(read(way, empty)))
                    .as("RED STATE, observed: a field never written is absent, the empty one "
                        + "is there")
                    .containsExactly("many_" + type);
            }
        }
    }

    @Test
    void the_members_in_force_follow_the_start_and_each_accepted_delivery_alone() {
        String instance = address(taken(Way.MCP, start(Way.MCP, selector,
            "{\"many_text\":[\"c\",\"a\",\"b\"],\"many_choice\":[\"high\",\"low\"]}")));
        long instanceId = InstanceWire.instanceId(instance);
        long number = InstanceWire.number(instance);
        assertThat(members(instanceId, "many_text"))
            .as("after the start, the elements of its list, with the copies")
            .containsExactly("0 text c " + selectorId + " " + number + " many_text",
                "1 text a " + selectorId + " " + number + " many_text",
                "2 text b " + selectorId + " " + number + " many_text");
        assertThat(members(instanceId, "many_choice")).extracting(m -> m.split(" ")[2])
            .as("a choice by its value of the enumeration")
            .containsExactly(String.valueOf(choiceId("high")), String.valueOf(choiceId("low")));

        accepted(instance, "{\"many_text\":[\"x\",\"y\"],\"many_number\":[0.1,2.50]}");
        assertThat(members(instanceId, "many_text"))
            .as("after an accepted delivery, its list alone")
            .containsExactly("0 text x " + selectorId + " " + number + " many_text",
                "1 text y " + selectorId + " " + number + " many_text");
        assertThat(members(instanceId, "many_number")).extracting(m -> m.split(" ")[2])
            .containsExactly("0.1", "2.50");
        assertThat(members(instanceId, "many_choice"))
            .as("a field the delivery did not write keeps its members").hasSize(2);

        accepted(instance, "{\"many_text\":[\"z\"]}");
        assertThat(members(instanceId, "many_text"))
            .as("after a second accepted delivery with another list, only its elements")
            .containsExactly("0 text z " + selectorId + " " + number + " many_text");

        delivered(instance, "{\"many_text\":[\"pending-1\",\"pending-2\"]}");
        assertThat(members(instanceId, "many_text"))
            .as("RED STATE, observed: a delivery not accepted changes no member")
            .containsExactly("0 text z " + selectorId + " " + number + " many_text");
        assertThat(raw(Way.REST, instance))
            .as("and the list in force is the accepted one")
            .contains("\"field\":\"many_text\",\"value\":[\"z\"],");
    }

    @Test
    void the_list_accepted_last_is_in_force_whatever_the_order_of_the_deliveries() {
        String instance = address(taken(Way.MCP, start(Way.MCP, selector, "{}")));
        long instanceId = InstanceWire.instanceId(instance);
        long number = InstanceWire.number(instance);
        Map<String, Object> first = delivered(instance, "{\"many_text\":[\"x\"]}");
        Map<String, Object> second = delivered(instance, "{\"many_text\":[\"y\"]}");

        ReadWire.on(PREFIX + "accept", second, Map.of());
        assertThat(members(instanceId, "many_text"))
            .as("RED STATE, observed: after the later delivery is accepted, its list alone")
            .containsExactly("0 text y " + selectorId + " " + number + " many_text");

        ReadWire.on(PREFIX + "accept", first, Map.of());
        assertThat(members(instanceId, "many_text"))
            .as("after the earlier delivery is accepted last, its list alone (DEC-0056/C10)")
            .containsExactly("0 text x " + selectorId + " " + number + " many_text");
        for (Way way : Way.values()) {
            assertThat(raw(way, instance))
                .as("the head over %s reads the list accepted last", way)
                .contains("\"field\":\"many_text\",\"value\":[\"x\"],")
                .doesNotContain("\"value\":[\"y\"]");
        }
    }

    @Test
    void an_accepted_delivery_with_an_empty_list_leaves_no_member_and_reads_as_empty() {
        String instance = address(taken(Way.REST, start(Way.REST, selector,
            "{\"many_ref\":[\"document://acme/1\",\"document://acme/2\"]}")));
        long instanceId = InstanceWire.instanceId(instance);
        assertThat(members(instanceId, "many_ref")).hasSize(2);

        accepted(instance, "{\"many_ref\":[]}");
        assertThat(members(instanceId, "many_ref"))
            .as("RED STATE, observed: after an accepted delivery with [] no member stands")
            .isEmpty();
        for (Way way : Way.values()) {
            assertThat(raw(way, instance)).as("and the list in force reads as [] over %s", way)
                .contains("\"field\":\"many_ref\",\"value\":[],");
        }
    }

    @Test
    void a_delivery_is_checked_against_the_result_contract_as_a_start_is() {
        String instance = address(taken(Way.MCP, start(Way.MCP, selector, "{}")));
        Map<String, Object> claimed = claimed(instance);
        List<String> lines = logged(() -> {
            Response refused = InstanceWire.mcp(PREFIX + DELIVER, TaskWire.on(claimed, Map.of(
                "receipt", claimed.get("receipt"), InstanceWire.FIELDS,
                Map.of("text", "a return", VALUES, Map.of("one_text", List.of(marker))))));
            assertRefused(Way.MCP, AT_DELIVERY, "a list for a single field on a delivery", refused,
                INVALID, MISTYPED, OFFENDERS, List.of(path("one_text")), marker);
            assertThat(InstanceWire.data(InstanceWire.refusal(refused)).get("attempted"))
                .isEqualTo(PREFIX + DELIVER);
            InstanceWire.answer(InstanceWire.mcp(PREFIX + DELIVER, TaskWire.on(claimed, Map.of(
                "receipt", claimed.get("receipt"), InstanceWire.FIELDS,
                Map.of("text", "a return", VALUES, Map.of("many_text", List.of("a text")))))));
        });
        assertUnlogged(lines, marker);
    }

    // =======================================================================
    // The time types (DEC-0060/C1, C5, C6, C7, C13; REA-0026 S8, D28, D29)
    // =======================================================================

    /**
     * A version of the three time types, each single and marked many, is
     * written with {@code define} over REST and put in force; written over
     * REST and over MCP and read over both, each value comes back in the form
     * of DEC-0060/C13, a datetime in UTC with three digits of the fraction, a
     * time with three digits, a duration in its normal form, the bounds of
     * DEC-0060/C7 unchanged -- although the JVM and every session of the
     * database run in {@link NonUtcZoneProfile#ZONE}. The runtime role reads
     * the stored instants as the instants sent, 0001-01-01T00:00:00Z without
     * a shift of the calendar.
     *
     * <p>RED STATE, on the base of this change: {@code define} refused the
     * version, each time type as a type this build does not carry.
     */
    @Test
    void time_types_written_through_rest_and_mcp_read_back_in_their_normal_form_in_utc() {
        assertThat(TimeZone.getDefault().getID()).as("the JVM runs in the zone of the profile")
            .isEqualTo(NonUtcZoneProfile.ZONE);
        assertThat(sessionZone()).as("the sessions of the service run in it as well")
            .isEqualTo(NonUtcZoneProfile.ZONE);
        String time = declaredTimeTypes(Way.REST);
        for (Way written : Way.values()) {
            String first = address(taken(written, start(written, time,
                "{\"one_datetime\":\"2026-12-20T10:18:00+01:00\",\"one_time\":\"12:00:00\","
                    + "\"one_duration\":\"PT90M\","
                    + "\"many_datetime\":[\"2026-12-20t10:18:00z\",\"0001-01-01T00:00:00Z\","
                    + "\"9999-12-31T23:59:59.999Z\",\"2026-12-20t10:18:00z\"],"
                    + "\"many_time\":[\"00:00:00\",\"23:59:59.999\",\"12:00:00.5\",\"00:00:00\"],"
                    + "\"many_duration\":[\"PT0.500S\",\"PT0S\",\"P1DT0.5S\",\"PT86400S\","
                    + "\"PT9223372036854775.807S\",\"PT0S\"]}")));
            String second = address(taken(written, start(written, time,
                "{\"one_datetime\":\"0001-01-01T00:00:00Z\",\"one_time\":\"23:59:59.999\","
                    + "\"one_duration\":\"PT9223372036854775.807S\"}")));
            String third = address(taken(written, start(written, time,
                "{\"one_datetime\":\"9999-12-31T23:59:59.999Z\",\"one_time\":\"00:00:00\","
                    + "\"one_duration\":\"PT0S\"}")));
            for (Way read : Way.values()) {
                String at = "written over " + written + ", read over " + read;
                JsonNode head = read(read, first);
                assertThat(valueOf(head, "one_datetime").asText()).as(at)
                    .isEqualTo("2026-12-20T09:18:00.000Z");
                assertThat(valueOf(head, "one_time").asText()).as(at).isEqualTo("12:00:00.000");
                assertThat(valueOf(head, "one_duration").asText()).as(at).isEqualTo("PT1H30M");
                assertThat(texts(valueOf(head, "many_datetime"))).as(at)
                    .containsExactly("2026-12-20T10:18:00.000Z", "0001-01-01T00:00:00.000Z",
                        "9999-12-31T23:59:59.999Z", "2026-12-20T10:18:00.000Z");
                assertThat(texts(valueOf(head, "many_time"))).as(at)
                    .containsExactly("00:00:00.000", "23:59:59.999", "12:00:00.500",
                        "00:00:00.000");
                assertThat(texts(valueOf(head, "many_duration"))).as(at)
                    .containsExactly("PT0.5S", "PT0S", "P1DT0.5S", "P1D",
                        "P106751991167DT7H12M55.807S", "PT0S");

                head = read(read, second);
                assertThat(valueOf(head, "one_datetime").asText()).as(at)
                    .isEqualTo("0001-01-01T00:00:00.000Z");
                assertThat(valueOf(head, "one_time").asText()).as(at).isEqualTo("23:59:59.999");
                assertThat(valueOf(head, "one_duration").asText()).as(at)
                    .isEqualTo("P106751991167DT7H12M55.807S");

                head = read(read, third);
                assertThat(valueOf(head, "one_datetime").asText()).as(at)
                    .isEqualTo("9999-12-31T23:59:59.999Z");
                assertThat(valueOf(head, "one_time").asText()).as(at).isEqualTo("00:00:00.000");
                assertThat(valueOf(head, "one_duration").asText()).as(at).isEqualTo("PT0S");
            }

            assertThat(runtimeRows("SELECT CASE WHEN v.datetime_value = "
                    + "'2026-12-20T09:18:00Z'::timestamptz THEN 'same' ELSE 'other' END "
                    + "FROM dispatch.field_value v "
                    + "JOIN dispatch.act a ON a.id = v.act_id "
                    + "JOIN dispatch.control_field f ON f.id = v.control_field_id "
                    + "WHERE a.instance_id = ? AND f.name = 'one_datetime'",
                    InstanceWire.instanceId(first)))
                .as("over %s the runtime role reads the stored instant as the one sent", written)
                .containsExactly("same");
            assertThat(runtimeRows("SELECT CASE WHEN datetime_value = "
                    + "'0001-01-01T00:00:00Z'::timestamptz THEN 'same' ELSE 'other' END "
                    + "FROM dispatch.instance_field_value WHERE instance_id = ? "
                    + "AND field_name = 'one_datetime'", InstanceWire.instanceId(second)))
                .as("and the projection holds 0001-01-01T00:00:00Z, not two days off")
                .containsExactly("same");
            assertThat(runtimeRows("SELECT to_char(e.datetime_value AT TIME ZONE 'UTC', "
                    + "'YYYY-MM-DD\"T\"HH24:MI:SS.MS\"Z\"') FROM dispatch.field_list_element e "
                    + "JOIN dispatch.field_list l ON l.id = e.field_list_id "
                    + "JOIN dispatch.act a ON a.id = l.act_id "
                    + "JOIN dispatch.control_field f ON f.id = l.control_field_id "
                    + "WHERE a.instance_id = ? AND f.name = 'many_datetime' ORDER BY e.ordinal",
                    InstanceWire.instanceId(first)))
                .as("and the elements of the list in UTC")
                .containsExactly("2026-12-20T10:18:00.000Z", "0001-01-01T00:00:00.000Z",
                    "9999-12-31T23:59:59.999Z", "2026-12-20T10:18:00.000Z");
            assertThat(runtimeRows("SELECT duration_value::text FROM dispatch.field_value v "
                    + "JOIN dispatch.act a ON a.id = v.act_id "
                    + "JOIN dispatch.control_field f ON f.id = v.control_field_id "
                    + "WHERE a.instance_id = ? AND f.name = 'one_duration'",
                    InstanceWire.instanceId(second)))
                .as("a duration is stored as its whole milliseconds")
                .containsExactly("9223372036854775807");
        }
    }

    /**
     * Every refusal case of DEC-0060/C13 and every bound of DEC-0060/C7 the
     * order names, at a start on both surfaces: refused as a value not of its
     * field's type, naming the field and the start as the call it refused,
     * with no value in the answer (as {@link #trace} holds it) and none in a
     * captured log line, as a JSON string or bare; a list with one such
     * element refuses the whole act and writes no row.
     *
     * <p>RED STATE, on the base of this change: {@code define} refused the
     * version, so no field of a time type could be written at all.
     */
    @Test
    void every_value_outside_the_form_or_the_bounds_of_a_time_type_is_refused_by_its_path() {
        String time = declaredTimeTypes(Way.REST);
        Map<String, String> refused = new LinkedHashMap<>();
        refused.put("2026-12-20T10:18:60Z", "one_datetime");
        refused.put("2026-12-20T10:18:00.1234Z", "one_datetime");
        refused.put("9999-12-31T23:30:00-01:00", "one_datetime");
        refused.put("0001-01-01T00:30:00+01:00", "one_datetime");
        refused.put("2026-12-20T10:18:00", "one_datetime");
        refused.put("2026-02-30T00:00:00Z", "one_datetime");
        refused.put("12:00:00.1234", "one_time");
        refused.put("12:00:00+01:00", "one_time");
        refused.put("12:00:00Z", "one_time");
        refused.put("24:00:00", "one_time");
        refused.put("PT0.1234S", "one_duration");
        refused.put("-PT1S", "one_duration");
        refused.put("+PT1S", "one_duration");
        refused.put("PT1.5M", "one_duration");
        refused.put("P1W", "one_duration");
        refused.put("P1M", "one_duration");
        refused.put("P", "one_duration");
        refused.put("PT", "one_duration");
        refused.put("pt1s", "one_duration");
        refused.put("PT9223372036854775.808S", "one_duration");
        refused.put("P106751991167301D", "one_duration");

        List<String> lines = logged(() -> {
            for (Way way : Way.values()) {
                refused.forEach((value, field) -> {
                    Map<String, Long> before = DefinitionFixture.rowCounts();
                    assertRefused(way, AT_START, field + " = " + value, start(way, time,
                            "{\"" + field + "\":\"" + value + "\"}"),
                        INVALID, MISTYPED, OFFENDERS, List.of(path(field)), trace(value));
                    assertThat(DefinitionFixture.rowCounts()).as("%s wrote no row", value)
                        .isEqualTo(before);
                });
                assertRefused(way, AT_START, "a number for a duration", start(way, time,
                        "{\"one_duration\":5400000}"),
                    INVALID, MISTYPED, OFFENDERS, List.of(path("one_duration")), "5400000");

                Map<String, String> lists = new LinkedHashMap<>();
                lists.put("many_datetime", "[\"2026-12-20T09:18:00Z\",\"2026-12-20T10:18:60Z\"]");
                lists.put("many_time", "[\"12:00:00\",\"24:00:00\"]");
                lists.put("many_duration", "[\"PT1S\",\"-PT1S\"]");
                lists.forEach((field, list) -> {
                    Map<String, Long> before = DefinitionFixture.rowCounts();
                    assertRefused(way, AT_START, "an element of " + field, start(way, time,
                            "{\"one_duration\":\"PT1S\",\"" + field + "\":" + list + "}"),
                        INVALID, MISTYPED, OFFENDERS, List.of(path(field)),
                        "2026-12-20T10:18:60Z", trace("24:00:00"), trace("-PT1S"));
                    assertThat(DefinitionFixture.rowCounts())
                        .as("the start with a refused element of %s wrote no row", field)
                        .isEqualTo(before);
                });
            }
            taken(Way.REST, start(Way.REST, time, "{\"one_datetime\":\"2026-12-20T10:18:59Z\","
                + "\"one_time\":\"23:59:59\",\"one_duration\":\"PT1S\"}"));
        });
        assertUnloggedInEitherForm(lines, refused.keySet());
        assertUnlogged(lines, "5400000");
    }

    /**
     * A delivery is checked as a start is: a list of durations with a week in
     * it is refused by its path on both surfaces, naming the delivery as the
     * call it refused, and no captured log line carries the week, as a JSON
     * string or bare; a delivery of durations without one and of a datetime,
     * a time and a duration is taken, and once accepted the instance reads
     * them in their normal form on both surfaces.
     * The start wrote a value of each single field before, so the acceptance
     * carries the projection of each forward: the runtime role updates the
     * three columns of V15 in place, and reads the new values there.
     *
     * <p>RED STATE, on the base of this change: {@code define} refused the
     * version.
     */
    @Test
    void a_delivery_of_time_values_is_checked_and_once_accepted_read_in_normal_form() {
        String time = declaredTimeTypes(Way.MCP);
        String instance = address(taken(Way.MCP, start(Way.MCP, time,
            "{\"one_datetime\":\"2026-01-01T00:00:00Z\",\"one_time\":\"08:00:00\","
                + "\"one_duration\":\"PT1S\"}")));
        Map<String, Object> claimed = claimed(time, instance);
        List<String> lines = logged(() -> {
            for (Way way : Way.values()) {
                assertRefused(way, AT_DELIVERY, "a week in a list at a delivery",
                    deliver(way, claimed, "{\"many_duration\":[\"PT1S\",\"P1W\"]}"),
                    INVALID, MISTYPED, OFFENDERS, List.of(path("many_duration")), trace("P1W"));
            }
            taken(Way.REST, deliver(Way.REST, claimed, "{\"many_duration\":[\"PT1S\",\"PT90M\"],"
                + "\"one_datetime\":\"2026-12-20T10:18:00+01:00\",\"one_time\":\"12:00:00\","
                + "\"one_duration\":\"PT2M\"}"));
        });
        assertUnloggedInEitherForm(lines, List.of("P1W"));
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        ReadWire.on(PREFIX + "accept",
            ReadWire.head(String.valueOf(claimed.get(InstanceWire.ADDRESS))), Map.of());
        for (Way way : Way.values()) {
            JsonNode head = read(way, instance);
            assertThat(texts(valueOf(head, "many_duration"))).as("over %s", way)
                .containsExactly("PT1S", "PT1H30M");
            assertThat(valueOf(head, "one_datetime").asText()).isEqualTo("2026-12-20T09:18:00.000Z");
            assertThat(valueOf(head, "one_time").asText()).isEqualTo("12:00:00.000");
            assertThat(valueOf(head, "one_duration").asText()).isEqualTo("PT2M");
        }
        assertThat(runtimeRows("SELECT field_name || ' ' || coalesce(to_char(datetime_value "
                + "AT TIME ZONE 'UTC', 'YYYY-MM-DD\"T\"HH24:MI:SS.MS\"Z\"'), "
                + "to_char(time_value, 'HH24:MI:SS.MS'), duration_value::text) "
                + "FROM dispatch.instance_field_value WHERE instance_id = ? "
                + "AND field_name IN ('one_datetime', 'one_time', 'one_duration') "
                + "ORDER BY field_name", InstanceWire.instanceId(instance)))
            .as("the projection of each single field carried forward to the accepted value, "
                + "one row each")
            .containsExactly("one_datetime 2026-12-20T09:18:00.000Z", "one_duration 120000",
                "one_time 12:00:00.000");
    }

    // =======================================================================
    // The listing of the time types (DEC-0060/C9, C13; REA-0026 S9, D31)
    // =======================================================================

    /**
     * The counter-probe of step S8, turned to the admission of step S9: a
     * list of each time type leaves its members, each with its value in the
     * column of its type, and a filter and a sort by a single field of each
     * time type are taken on both surfaces.
     *
     * <p>RED STATE, on the base of this change: the instance left no member,
     * and the filter was refused {@code ARGUMENT_INVALID} as by a field of a
     * type the listing does not compare.
     */
    @Test
    void a_listing_by_a_time_type_is_taken_and_a_list_leaves_its_members() {
        String time = declaredTimeTypes(Way.MCP);
        String instance = address(taken(Way.MCP, start(Way.MCP, time,
            "{\"one_datetime\":\"2026-12-20T09:18:00Z\",\"one_time\":\"12:00:00\","
                + "\"one_duration\":\"PT1S\",\"many_datetime\":[\"2026-12-20T09:18:00Z\"],"
                + "\"many_time\":[\"12:00:00\"],\"many_duration\":[\"PT1S\",\"PT2S\"]}")));
        assertThat(runtimeRows("SELECT field_name || ' ' || ordinal || ' ' || value_type || ' ' "
                + "|| coalesce(to_char(datetime_value AT TIME ZONE 'UTC', "
                + "'YYYY-MM-DD\"T\"HH24:MI:SS.MS\"Z\"'), to_char(time_value, 'HH24:MI:SS.MS'), "
                + "duration_value::text) FROM dispatch.instance_field_member "
                + "WHERE instance_id = ? ORDER BY field_name, ordinal",
                InstanceWire.instanceId(instance)))
            .as("RED STATE: a member per element of each list of a time type, its value in the "
                + "column of its type, a duration as its whole milliseconds")
            .containsExactly("many_datetime 0 datetime 2026-12-20T09:18:00.000Z",
                "many_duration 0 duration 1000", "many_duration 1 duration 2000",
                "many_time 0 time 12:00:00.000");

        Map<String, String> filters = Map.of("one_datetime", "2026-12-20T09:18:00.000Z",
            "one_time", "12:00:00.000", "one_duration", "PT1S");
        filters.forEach((field, value) -> {
            for (Way way : Way.values()) {
                assertThat(page(way, time, Map.of(OBJECT, INSTANCE, InstanceWire.FIELDS,
                        Map.of(field, value))).numbers())
                    .as("RED STATE: a filter by %s over %s is taken", field, way)
                    .containsExactly(1L);
                assertThat(page(way, time, Map.of(OBJECT, INSTANCE, SORT, FIELDS_PREFIX + field))
                        .numbers())
                    .as("a sort by %s over %s is taken", field, way).containsExactly(1L);
            }
        });
    }

    /**
     * A filter by a single value of each time type compares the value, in
     * whatever admitted form of DEC-0060/C13 it was sent, on both surfaces:
     * three forms of one instant, two of one time of day, three of one
     * duration find the same instance; one whose value lies a millisecond
     * beside it is not found, and is found by its own value.
     *
     * <p>RED STATE, on the base of this change: every filter was refused
     * {@code ARGUMENT_INVALID} as by a field of a type the listing does not
     * compare.
     */
    @Test
    void a_filter_by_a_single_time_value_compares_the_value_whatever_admitted_form_was_sent() {
        String time = declaredTimeTypes(Way.MCP);
        List<Long> numbers = new ArrayList<>();
        for (String values : List.of(
                "{\"one_datetime\":\"2026-12-20T09:18:00Z\",\"one_time\":\"12:00:00\","
                    + "\"one_duration\":\"PT90M\"}",
                "{\"one_datetime\":\"2026-12-20T09:18:00.001Z\",\"one_time\":\"12:00:00.001\","
                    + "\"one_duration\":\"PT90M0.001S\"}")) {
            numbers.add(InstanceWire.number(address(taken(Way.MCP, start(Way.MCP, time,
                values)))));
        }
        assertThat(numbers).as("the instances of the fresh selector").containsExactly(1L, 2L);

        Map<String, List<String>> forms = new LinkedHashMap<>();
        forms.put("one_datetime", List.of("2026-12-20T10:18:00+01:00", "2026-12-20t09:18:00z",
            "2026-12-20T09:18:00.000Z"));
        forms.put("one_time", List.of("12:00:00", "12:00:00.000"));
        forms.put("one_duration", List.of("PT90M", "PT1H30M", "PT5400S"));
        Map<String, String> beside = Map.of("one_datetime", "2026-12-20T10:18:00.001+01:00",
            "one_time", "12:00:00.001", "one_duration", "PT1H30M0.001S");
        for (Way way : Way.values()) {
            forms.forEach((field, sent) -> {
                for (String form : sent) {
                    assertThat(page(way, time, Map.of(OBJECT, INSTANCE, InstanceWire.FIELDS,
                            Map.of(field, form))).numbers())
                        .as("RED STATE: fields.%s = %s over %s finds the first instance alone",
                            field, form, way)
                        .containsExactly(1L);
                }
                assertThat(page(way, time, Map.of(OBJECT, INSTANCE, InstanceWire.FIELDS,
                        Map.of(field, beside.get(field)))).numbers())
                    .as("fields.%s a millisecond beside, over %s, finds the second alone",
                        field, way)
                    .containsExactly(2L);
            });
        }
    }

    /**
     * A filter by membership of each time type answers only the instances
     * whose list in force contains the value, in whatever admitted form it
     * was sent, on both surfaces; the list an acceptance puts in force
     * decides from then on, whether it brings the value or takes it away.
     *
     * <p>RED STATE, on the base of this change: every filter was refused
     * {@code ARGUMENT_INVALID} as by a field of a type the listing does not
     * compare, and no list of a time type left a member.
     */
    @Test
    void a_filter_by_membership_of_a_time_type_answers_the_instances_whose_list_holds_it() {
        String time = declaredTimeTypes(Way.MCP);
        List<String> instances = new ArrayList<>();
        for (String values : List.of(
                "{\"many_datetime\":[\"2026-12-21T00:00:00Z\",\"2026-12-20T09:18:00Z\"],"
                    + "\"many_time\":[\"13:00:00\",\"12:00:00\"],"
                    + "\"many_duration\":[\"PT1S\",\"PT90M\"]}",
                "{\"many_datetime\":[\"2026-12-21T00:00:00Z\"],\"many_time\":[\"13:00:00\"],"
                    + "\"many_duration\":[\"PT1S\"]}",
                "{\"many_datetime\":[\"2026-12-20T09:18:00.001Z\"],"
                    + "\"many_time\":[\"12:00:00.001\"],\"many_duration\":[\"PT90M0.001S\"]}")) {
            instances.add(address(taken(Way.MCP, start(Way.MCP, time, values))));
        }
        assertThat(instances).extracting(InstanceWire::number).as("the instances of the fresh "
            + "selector").containsExactly(1L, 2L, 3L);

        Map<String, String> sought = Map.of("many_datetime", "2026-12-20T10:18:00+01:00",
            "many_time", "12:00:00.000", "many_duration", "PT5400S");
        Map<String, String> shared = Map.of("many_datetime", "2026-12-21T00:00:00.000Z",
            "many_time", "13:00:00", "many_duration", "PT1S");
        assertMembers(time, sought, List.of(1L), "RED STATE: after the starts");
        assertMembers(time, shared, List.of(1L, 2L), "a value two lists hold");

        accepted(time, instances.get(2), "{\"many_datetime\":[\"2026-12-20T09:18:00Z\"],"
            + "\"many_time\":[\"12:00:00\"],\"many_duration\":[\"PT1H30M\"]}");
        assertMembers(time, sought, List.of(1L, 3L), "after an acceptance brought the value");

        accepted(time, instances.get(0), "{\"many_datetime\":[\"2026-12-21T00:00:00Z\"],"
            + "\"many_time\":[\"13:00:00\"],\"many_duration\":[\"PT1S\"]}");
        assertMembers(time, sought, List.of(3L), "after an acceptance took the value away");
        assertMembers(time, shared, List.of(1L, 2L), "and the value its new list holds");
    }

    /**
     * A filter value of a time type outside the form of DEC-0060/C13 or the
     * bounds of C7, and a number for a duration, is refused {@code
     * ARGUMENT_INVALID} naming the field by its path, for a single field and
     * for one marked many, on both surfaces, with no value in the answer or in
     * any captured log line; and a value of the same field in the form is
     * taken and finds its instance, so the refusal is of the value and not of
     * the field.
     *
     * <p>On the base of this change the refusals were there, as of a field of
     * a type the listing does not compare. RED STATE there: the message named
     * the compared types, and no value of the field was taken.
     */
    @Test
    void a_filter_value_outside_the_form_or_the_bounds_of_a_time_type_is_refused_by_its_path() {
        String time = declaredTimeTypes(Way.MCP);
        List<Map.Entry<String, String>> refused = List.of(
            Map.entry("one_datetime", "2026-12-20T10:18:60Z"),
            Map.entry("one_datetime", "9999-12-31T23:30:00-01:00"),
            Map.entry("one_datetime", "0001-01-01T00:30:00+01:00"),
            Map.entry("one_datetime", "2026-12-20T10:18:00"),
            Map.entry("one_datetime", "2026-12-20T10:18:00.1234Z"),
            Map.entry("one_time", "24:00:00"),
            Map.entry("one_time", "12:00:00Z"),
            Map.entry("one_time", "12:00:00.1234"),
            Map.entry("one_duration", "P1W"),
            Map.entry("one_duration", "-PT1S"),
            Map.entry("one_duration", "PT9223372036854775.808S"),
            Map.entry("one_duration", "pt1s"),
            Map.entry("many_datetime", "2026-12-20T10:18:60Z"),
            Map.entry("many_time", "24:00:00"),
            Map.entry("many_duration", "P1W"));
        Map<String, String> taken = Map.of("one_datetime", "2026-12-20T10:18:59+01:00",
            "one_time", "23:59:59", "one_duration", "PT90M", "many_datetime",
            "2026-12-20T09:18:59Z", "many_time", "23:59:59.000", "many_duration", "PT5400S");
        List<String> lines = logged(() -> {
            taken(Way.REST, start(Way.REST, time, "{\"one_datetime\":\"2026-12-20T09:18:59Z\","
                + "\"one_time\":\"23:59:59\",\"one_duration\":\"PT90M\","
                + "\"many_datetime\":[\"2026-12-20T09:18:59Z\"],\"many_time\":[\"23:59:59\"],"
                + "\"many_duration\":[\"PT90M\"]}"));
            for (Way way : Way.values()) {
                for (Map.Entry<String, String> sent : refused) {
                    assertFilterRefused(way, time, sent.getKey(), sent.getValue(),
                        trace(sent.getValue()));
                }
                assertFilterRefused(way, time, "one_duration",
                    way == Way.MCP ? 5400000 : "5400000", "5400000");
                assertFilterRefused(way, time, "many_duration",
                    way == Way.MCP ? 5400000 : "5400000", "5400000");
                taken.forEach((field, value) -> assertThat(page(way, time, Map.of(OBJECT,
                        INSTANCE, InstanceWire.FIELDS, Map.of(field, value))).numbers())
                    .as("RED STATE: a value of %s in the form is taken over %s and finds the "
                        + "instance", field, way)
                    .containsExactly(1L));
            }
        });
        assertUnloggedInEitherForm(lines, refused.stream().map(Map.Entry::getValue).toList());
        assertUnlogged(lines, "5400000");
    }

    /**
     * A sort by a single field of each time type orders the instances by the
     * value and then by the number, those without a value after them by their
     * number, ascending and descending, on both surfaces, walked a page of two
     * at a time: equal values sent in different forms stand together and
     * cross a page, and a cursor carries the year 1, the year 9999, a
     * millisecond and the longest duration and continues right after the
     * last instance of its page. A cursor whose value is no value of the type
     * is {@code CURSOR_MALFORMED}, while the same cursor rewritten with the
     * value it carries in another admitted form continues as before, and a sort by a field of a time type marked
     * many is {@code SORT_UNDECLARED} naming {@code sort} and the field. A
     * filter by a value at a bound of its type finds the instance holding it.
     *
     * <p>RED STATE, observed 2026-12-24 in the checks of the commit that added
     * this probe ahead of the change: every sort by a single field was refused
     * {@code SORT_UNDECLARED} as by a field of a type the listing does not
     * compare. Observed again in the checks of the change before the datetime
     * of a keyset was bound as the column maps it: descending by {@code
     * one_datetime} over REST, the page after the cursor at the year 1 listed
     * instance 2 once more, {@code [4, 5, 7, 3, 1, 2, 2, 6]}.
     */
    @Test
    void a_sort_by_a_single_time_field_orders_by_the_value_and_then_the_number() {
        String time = declaredTimeTypes(Way.MCP);
        List<Long> numbers = new ArrayList<>();
        for (String values : List.of(
                "{\"one_datetime\":\"2026-12-20T10:18:00+01:00\",\"one_time\":\"12:00:00\","
                    + "\"one_duration\":\"PT90M\"}",
                "{\"one_datetime\":\"0001-01-01T00:00:00.000Z\",\"one_time\":\"00:00:00\","
                    + "\"one_duration\":\"PT0S\"}",
                "{\"one_datetime\":\"2026-12-20t09:18:00z\",\"one_time\":\"12:00:00.000\","
                    + "\"one_duration\":\"PT1H30M\"}",
                "{\"one_datetime\":\"9999-12-31T23:59:59.999Z\",\"one_time\":\"23:59:59.999\","
                    + "\"one_duration\":\"P106751991167DT7H12M55.807S\"}",
                "{\"one_datetime\":\"2026-12-20T09:18:00.001Z\",\"one_time\":\"12:00:00.001\","
                    + "\"one_duration\":\"PT90M0.001S\"}",
                "{}",
                "{\"one_datetime\":\"2026-12-20T09:18:00.000Z\",\"one_time\":\"12:00:00.0\","
                    + "\"one_duration\":\"PT5400S\"}")) {
            numbers.add(InstanceWire.number(address(taken(Way.MCP, start(Way.MCP, time,
                values)))));
        }
        assertThat(numbers).as("the instances of the fresh selector")
            .containsExactly(1L, 2L, 3L, 4L, 5L, 6L, 7L);
        Map<String, String> bounds = new LinkedHashMap<>();
        bounds.put("0001-01-01T00:00:00Z", "one_datetime");
        bounds.put("9999-12-31T23:59:59.999Z", "one_datetime");
        bounds.put("P106751991167DT7H12M55.807S", "one_duration");
        bounds.put("PT0S", "one_duration");
        bounds.put("23:59:59.999", "one_time");
        for (Way way : Way.values()) {
            bounds.forEach((value, field) -> assertThat(page(way, time, Map.of(OBJECT, INSTANCE,
                    InstanceWire.FIELDS, Map.of(field, value))).numbers())
                .as("fields.%s = %s over %s finds the instance at the bound", field, value, way)
                .containsExactly(value.startsWith("0001") || "PT0S".equals(value) ? 2L : 4L));
        }

        Map<String, String> readable = Map.of("one_datetime", "2026-12-20T10:18:00+01:00",
            "one_time", "12:00:00", "one_duration", "PT90M");
        Map<String, String> unreadable = Map.of("one_datetime", "2026-12-20T09:18:60.000Z",
            "one_time", "24:00:00.000", "one_duration", "-PT1S");
        for (String field : List.of("one_datetime", "one_time", "one_duration")) {
            for (Way way : Way.values()) {
                assertThat(walked(way, time, field, "asc"))
                    .as("RED STATE: fields.%s ascending over %s", field, way)
                    .containsExactly(2L, 1L, 3L, 7L, 5L, 4L, 6L);
                assertThat(walked(way, time, field, "desc"))
                    .as("fields.%s descending over %s", field, way)
                    .containsExactly(4L, 5L, 7L, 3L, 1L, 2L, 6L);

                String cursor = page(way, time, Map.of(OBJECT, INSTANCE, SORT,
                    FIELDS_PREFIX + field, PAGE_SIZE, 2)).next();
                assertThat(cursor).as("a first page of two hands out a cursor").isNotNull();
                assertThat(page(way, time, Map.of(OBJECT, INSTANCE, SORT, FIELDS_PREFIX + field,
                        PAGE_SIZE, 2, AFTER, withValue(cursor, readable.get(field)))).numbers())
                    .as("the cursor rewritten with the value of instance 1 in another admitted "
                        + "form, fields.%s over %s, continues after instance 1", field, way)
                    .containsExactly(3L, 7L);
                for (String value : List.of(unreadable.get(field), "zz")) {
                    Response malformed = listed(way, time, Map.of(OBJECT, INSTANCE, SORT,
                        FIELDS_PREFIX + field, PAGE_SIZE, 2, AFTER, withValue(cursor, value)));
                    assertListingRefused(way, "a cursor of fields." + field + " carrying "
                        + value, malformed, "CURSOR_MALFORMED", List.of(AFTER));
                }
            }
        }
        for (String type : TIME_TYPES) {
            for (Way way : Way.values()) {
                assertListingRefused(way, "a sort by many_" + type, listed(way, time,
                        Map.of(OBJECT, INSTANCE, SORT, FIELDS_PREFIX + "many_" + type)),
                    "SORT_UNDECLARED", List.of(SORT, FIELDS_PREFIX + "many_" + type));
            }
        }
    }

    /**
     * Declares, with {@code define} on the surface given and as a person, a
     * version 2 of a fresh selector: the six fields {@code one_<type>} and
     * {@code many_<type>} of the three time types, all optional in its start
     * contract and in the result contract of its activity {@code review},
     * and puts it in force. Version 1, planted, declares a text alone.
     */
    private String declaredTimeTypes(Way way) {
        PlatformFixture.grantDirectoryAccess();
        DefinitionFixture plant = new DefinitionFixture(InstanceWire.TENANT, InstanceWire.SCOPE);
        String name = "time-types-" + InstanceWire.suffix();
        long version = plant.version(plant.selector(name), 1, "active", true, false, false);
        plant.startField(version, plant.field(version, "plain", "text", null, false), false);

        List<Map<String, Object>> schema = new ArrayList<>();
        List<Map<String, Object>> contract = new ArrayList<>();
        List<String> types = new ArrayList<>();
        for (String prefix : List.of("one_", "many_")) {
            for (String type : TIME_TYPES) {
                Map<String, Object> field = new LinkedHashMap<>();
                field.put("name", prefix + type);
                field.put("type", type);
                field.put("many", "many_".equals(prefix));
                schema.add(field);
                contract.add(Map.of("field", prefix + type, "required", false));
                types.add(type);
            }
        }
        Map<String, Object> activity = new LinkedHashMap<>();
        activity.put("name", "review");
        activity.put("verdict_required", false);
        activity.put("outcome_required", false);
        activity.put("criteria_required", false);
        activity.put("outcome_labels", List.of("done"));
        activity.put("result_contract", contract);
        activity.put("input_kind", "text");
        activity.put("may_ask", true);
        Map<String, Object> defined = new LinkedHashMap<>();
        defined.put("verdict_required", false);
        defined.put("outcome_required", false);
        defined.put("outcome_labels", List.of("approved"));
        defined.put("schema", schema);
        defined.put("activities", List.of(activity));
        defined.put("start_contract", contract);

        InstanceWire.asOfKind(identity, "human", InstanceWire.CONSOLE);
        JsonNode answer = taken(way, onCollection(way, name, "define",
            Map.of(InstanceWire.FIELDS, defined)));
        List<String> answered = new ArrayList<>();
        answer.path(InstanceWire.FIELDS).path("schema")
            .forEach(field -> answered.add(field.path("type").asText()));
        assertThat(answered).as("RED STATE: define over %s takes the three time types", way)
            .isEqualTo(types);
        taken(way, onCollection(way, name, "activate", Map.of("version", 2)));
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        return name;
    }

    /** One call on the collection of a selector, on the surface given. */
    private static Response onCollection(Way way, String selector, String verb,
                                         Map<String, Object> arguments) {
        if (way == Way.REST) {
            return given().contentType(JSON_UTF8).body(json(arguments))
                .post("/api/" + InstanceWire.SLUG + "/" + selector + ":" + verb);
        }
        Map<String, Object> named = new LinkedHashMap<>(arguments);
        named.put("scope", InstanceWire.SLUG);
        named.put("selector", selector);
        return InstanceWire.mcp(PREFIX + verb, named);
    }

    /** {@code query} of a selector on the surface given: REST as the plain GET on the collection. */
    @SuppressWarnings("unchecked")
    private static Response listed(Way way, String selector, Map<String, Object> narrowed) {
        if (way == Way.MCP) {
            Map<String, Object> arguments = new LinkedHashMap<>();
            arguments.put("scope", InstanceWire.SLUG);
            arguments.put("selector", selector);
            arguments.putAll(narrowed);
            return InstanceWire.mcp(PREFIX + "query", arguments);
        }
        var request = given();
        for (Map.Entry<String, Object> argument : narrowed.entrySet()) {
            if (InstanceWire.FIELDS.equals(argument.getKey())) {
                for (Map.Entry<String, Object> field
                        : ((Map<String, Object>) argument.getValue()).entrySet()) {
                    request = request.queryParam(InstanceWire.FIELDS + "." + field.getKey(),
                        field.getValue());
                }
            } else {
                request = request.queryParam(argument.getKey(), argument.getValue());
            }
        }
        return request.get("/api/" + InstanceWire.SLUG + "/" + selector);
    }

    /** The envelope of a refused listing on the surface given. */
    private static JsonNode listingEnvelope(Way way, Response refused) {
        JsonNode body = tree(text(refused));
        return way == Way.REST ? body : body.path("result").path("structuredContent");
    }

    /** A listing refused by its code and the paths it names, with no value given back. */
    private static void assertListingRefused(Way way, String what, Response refused, String code,
                                             List<String> offenders) {
        String body = text(refused);
        if (way == Way.REST) {
            assertThat(refused.statusCode()).as("%s over REST: %s", what, body).isEqualTo(400);
        } else {
            assertThat(tree(body).path("result").path("isError").asBoolean())
                .as("%s over MCP: %s", what, body).isTrue();
        }
        JsonNode envelope = listingEnvelope(way, refused);
        assertThat(envelope.path("reason").asText()).as("%s over %s: %s", what, way, body)
            .isEqualTo(code);
        List<String> named = new ArrayList<>();
        envelope.path("data").path(OFFENDERS).forEach(path -> named.add(path.asText()));
        assertThat(named).as("%s over %s names", what, way).containsExactlyElementsOf(offenders);
    }

    /** A page of a listing that was taken: the numbers of its instances, and its cursor. */
    private record Listed(List<Long> numbers, @Nullable String next) {
    }

    /** One page of {@code query} of instances on the surface given, which must be taken. */
    private static Listed page(Way way, String selector, Map<String, Object> narrowed) {
        JsonNode answer = taken(way, listed(way, selector, narrowed));
        List<Long> numbers = new ArrayList<>();
        answer.path("objects").forEach(object ->
            numbers.add(object.path(InstanceWire.FIELDS).path("number").asLong()));
        JsonNode next = answer.path("next_cursor");
        return new Listed(numbers, next.isTextual() ? next.asText() : null);
    }

    /**
     * The numbers of the instances of a selector sorted by a field in the
     * direction given, on the surface given, walked a page of two at a time,
     * each page continued by the cursor the one before handed out; the walk
     * ends where a page hands out none, and after four pages at most.
     */
    private static List<Long> walked(Way way, String selector, String field, String direction) {
        List<Long> numbers = new ArrayList<>();
        String cursor = null;
        int pages = 0;
        do {
            Map<String, Object> narrowed = new LinkedHashMap<>();
            narrowed.put(OBJECT, INSTANCE);
            narrowed.put(SORT, FIELDS_PREFIX + field);
            narrowed.put("direction", direction);
            narrowed.put(PAGE_SIZE, 2);
            if (cursor != null) {
                narrowed.put(AFTER, cursor);
            }
            Listed listed = page(way, selector, narrowed);
            assertThat(listed.numbers()).as("a page of at most two").hasSizeLessThanOrEqualTo(2);
            numbers.addAll(listed.numbers());
            cursor = listed.next();
            pages++;
        } while (cursor != null && pages < 4);
        assertThat(cursor).as("the fourth page of fields.%s %s over %s is the last", field,
            direction, way).isNull();
        return numbers;
    }

    /**
     * A cursor as it travels with the value of its last instance replaced by
     * the text given: the last of the parts its plain text carries, separated
     * by strokes.
     */
    private static String withValue(String cursor, String value) {
        String plain = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
        String changed = plain.substring(0, plain.lastIndexOf('|') + 1) + value;
        return Base64.getUrlEncoder().withoutPadding()
            .encodeToString(changed.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Every filter by membership given, value by field, on both surfaces
     * finds exactly the instances given, by their numbers.
     */
    private static void assertMembers(String selector, Map<String, String> sought,
                                      List<Long> expected, String when) {
        sought.forEach((field, value) -> {
            for (Way way : Way.values()) {
                assertThat(page(way, selector, Map.of(OBJECT, INSTANCE, InstanceWire.FIELDS,
                        Map.of(field, value))).numbers())
                    .as("%s: fields.%s = %s over %s", when, field, value, way)
                    .containsExactlyElementsOf(expected);
            }
        });
    }

    /**
     * A filter by the field given refused {@code ARGUMENT_INVALID} naming the
     * field by its path, not as by a field of a type the listing does not
     * compare, and its answer without the value in the form given.
     */
    private static void assertFilterRefused(Way way, String selector, String field, Object value,
                                            String trace) {
        String what = "fields." + field + " = " + value;
        Response refused = listed(way, selector, Map.of(OBJECT, INSTANCE, InstanceWire.FIELDS,
            Map.of(field, value)));
        assertListingRefused(way, what, refused, INVALID,
            List.of(InstanceWire.FIELDS + "." + field));
        assertThat(listingEnvelope(way, refused).path("message").asText())
            .as("RED STATE: %s over %s is refused as a value, not as an uncompared type", what,
                way)
            .doesNotContain("a listing compares");
        assertThat(text(refused)).as("%s over %s: no value in the answer", what, way)
            .doesNotContain(trace);
    }

    /** A delivery of the values given as raw JSON to an instance of the selector, accepted. */
    private void accepted(String selector, String instance, String values) {
        Map<String, Object> claimed = claimed(selector, instance);
        taken(Way.MCP, deliver(Way.MCP, claimed, values));
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        ReadWire.on(PREFIX + "accept",
            ReadWire.head(String.valueOf(claimed.get(InstanceWire.ADDRESS))), Map.of());
    }

    /** The texts of a JSON array, in its order. */
    private static List<String> texts(JsonNode array) {
        assertThat(array.isArray()).as("a list: %s", array).isTrue();
        List<String> texts = new ArrayList<>();
        array.forEach(element -> texts.add(element.asText()));
        return texts;
    }

    /**
     * How a value sent may not show in an answer: a value of 12 characters or
     * more as it stands, a shorter one as the JSON string it was sent in,
     * since its bare characters stand in any answer. A log line is held to
     * more, by {@link #assertUnloggedInEitherForm}.
     */
    private static String trace(String value) {
        return value.length() >= 12 ? value : "\"" + value + "\"";
    }

    /** The time zone of a session of the service's own pool. */
    private String sessionZone() {
        try (Connection c = dataSource.getConnection(); Statement st = c.createStatement();
             ResultSet rs = st.executeQuery("SHOW TimeZone")) {
            rs.next();
            return rs.getString(1);
        } catch (SQLException e) {
            throw new IllegalStateException("the zone of a session could not be read", e);
        }
    }

    /**
     * The first column of every row a statement answers, as text, read as
     * the runtime role under the bound tenant.
     */
    private static List<String> runtimeRows(String sql, Object... values) {
        var config = ConfigProvider.getConfig();
        try (Connection c = DriverManager.getConnection(
                config.getValue("test.db.url", String.class),
                SubstrateDatabaseResource.SERVICE_ROLE,
                SubstrateDatabaseResource.SERVICE_PASSWORD)) {
            try (Statement st = c.createStatement()) {
                st.execute("SELECT set_config('app.tenant_id', '" + InstanceWire.TENANT
                    + "', false)");
            }
            List<String> rows = new ArrayList<>();
            try (PreparedStatement st = c.prepareStatement(sql)) {
                for (int i = 0; i < values.length; i++) {
                    st.setObject(i + 1, values[i]);
                }
                try (ResultSet rs = st.executeQuery()) {
                    while (rs.next()) {
                        rows.add(rs.getString(1));
                    }
                }
            }
            return rows;
        } catch (SQLException e) {
            throw new IllegalStateException("the rows could not be read", e);
        }
    }

    private static String json(Object value) {
        try {
            return ANSWERS.writeValueAsString(value);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // =======================================================================
    // The calls
    // =======================================================================

    /** A start of the selector with the values given, as raw JSON, on the surface given. */
    private static Response start(Way way, String selector, String values) {
        String fields = "{\"title\":\"a conformance probe\",\"values\":" + values + "}";
        if (way == Way.REST) {
            return given().contentType(JSON_UTF8).body("{\"fields\":" + fields + "}")
                .post("/api/" + InstanceWire.SLUG + "/" + selector + ":" + START);
        }
        return given().contentType(JSON_UTF8)
            .body("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/call\",\"params\":{"
                + "\"name\":\"" + PREFIX + START + "\",\"arguments\":{\"scope\":\""
                + InstanceWire.SLUG + "\",\"selector\":\"" + selector + "\",\"fields\":" + fields
                + "}}}")
            .post("/mcp");
    }

    /** {@code read} of an instance on the surface given, as the raw text of the answer. */
    private static String raw(Way way, String address) {
        Response read = way == Way.REST ? given().get(InstanceWire.path(address))
            : InstanceWire.mcp(PREFIX + "read", Map.of(InstanceWire.ADDRESS, address));
        assertThat(read.statusCode()).as(text(read)).isEqualTo(200);
        return text(read);
    }

    /** {@code read} of an instance on the surface given: the object it answers. */
    private static JsonNode read(Way way, String address) {
        JsonNode answer = tree(raw(way, address));
        return way == Way.REST ? answer : answer.path("result").path("structuredContent");
    }

    /** The value in force of a field in the answer of a read. */
    private static JsonNode valueOf(JsonNode head, String field) {
        for (JsonNode value : head.path(InstanceWire.FIELDS).path(VALUES)) {
            if (field.equals(value.path("field").asText())) {
                return value.path("value");
            }
        }
        throw new AssertionError("no value in force of " + field + ": " + head);
    }

    /** The names of the fields with a value in force, in the order of the answer. */
    private static List<String> valuesOf(JsonNode head) {
        List<String> names = new ArrayList<>();
        head.path(InstanceWire.FIELDS).path(VALUES)
            .forEach(value -> names.add(value.path("field").asText()));
        return names;
    }

    /** The answer of a call that was taken. */
    private static JsonNode taken(Way way, Response response) {
        if (way == Way.REST) {
            assertThat(response.statusCode()).as("taken: %s", text(response))
                .isBetween(200, 201);
            return tree(text(response));
        }
        JsonNode result = tree(text(response)).path("result");
        assertThat(result.path("isError").asBoolean()).as("taken: %s", text(response))
            .isFalse();
        return result.path("structuredContent");
    }

    private static String address(JsonNode answer) {
        return answer.path(InstanceWire.ADDRESS).asText();
    }

    /**
     * A refusal by its code, the rule its message words, the member that
     * names the field and the paths it names; under {@code data.attempted}
     * exactly the name the surface gives the call that was refused, which the
     * caller says; and none of the values given anywhere in the answer.
     */
    private static void assertRefused(Way way, Call call, String what, Response response,
                                      String code, String rule, String member,
                                      List<String> paths, String... values) {
        String body = text(response);
        JsonNode refusal;
        if (way == Way.REST) {
            assertThat(response.statusCode()).as("%s over REST: %s", what, body).isEqualTo(400);
            refusal = tree(body);
        } else {
            JsonNode result = tree(body).path("result");
            assertThat(result.path("isError").asBoolean()).as("%s over MCP: %s", what, body)
                .isTrue();
            refusal = result.path("structuredContent");
        }
        assertThat(refusal.path("reason").asText())
            .as("RED STATE, observed: %s over %s is refused by its code: %s", what, way, body)
            .isEqualTo(code);
        assertThat(refusal.path("message").asText()).as("by its rule: %s", body).contains(rule);
        List<String> named = new ArrayList<>();
        refusal.path("data").path(member).forEach(path -> named.add(path.asText()));
        if (ACCEPTS.equals(member)) {
            assertThat(named).as("naming the fields the contract names").containsAll(paths);
        } else {
            assertThat(named).as("naming the field by its path").containsExactlyElementsOf(paths);
        }
        assertThat(refusal.path("data").path("attempted").asText())
            .as("%s over %s names the call it refused: %s", what, way, body)
            .isEqualTo(call.on(way));
        for (String value : values) {
            assertThat(body).as("%s over %s carries no value sent", what, way)
                .doesNotContain(value);
        }
    }

    /** A task of the activity review in the instance, sent by the console and claimed. */
    private Map<String, Object> claimed(String instance) {
        return claimed(selector, instance);
    }

    /** A task of the activity review in an instance of the selector given, claimed. */
    private Map<String, Object> claimed(String selector, String instance) {
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        String task = String.valueOf(ReadWire.sent(selector, instance,
            Map.of("title", "a review", "activity", "review")).get(InstanceWire.ADDRESS));
        InstanceWire.as(identity, InstanceWire.EXECUTOR);
        return InstanceWire.answer(InstanceWire.mcp(PREFIX + "claim",
            Map.of(InstanceWire.ADDRESS, task)));
    }

    /** A delivery of a task of the instance with the values given as raw JSON; its answer. */
    private Map<String, Object> delivered(String instance, String values) {
        Map<String, Object> claimed = claimed(instance);
        Map<String, Object> arguments = new LinkedHashMap<>(TaskWire.on(claimed, Map.of()));
        String body = "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/call\",\"params\":{"
            + "\"name\":\"" + PREFIX + DELIVER + "\",\"arguments\":{\"address\":\""
            + arguments.get(InstanceWire.ADDRESS) + "\",\"conflict_token\":\""
            + arguments.get(InstanceWire.TOKEN) + "\",\"receipt\":\"" + claimed.get("receipt")
            + "\",\"fields\":{\"text\":\"a return\",\"values\":" + values + "}}}}";
        Map<String, Object> answer = InstanceWire.answer(given().contentType(JSON_UTF8)
            .body(body).post("/mcp"));
        InstanceWire.as(identity, InstanceWire.CONSOLE);
        return answer;
    }

    /**
     * A delivery of a claimed task with the values given as raw JSON, on the
     * surface given, as the executor; its response, the executor the caller
     * still.
     */
    private static Response deliver(Way way, Map<String, Object> claimed, String values) {
        String fields = "{\"text\":\"a return\",\"values\":" + values + "}";
        if (way == Way.REST) {
            return given().contentType(JSON_UTF8)
                .header("If-Match", "\"" + claimed.get(InstanceWire.TOKEN) + "\"")
                .body("{\"receipt\":\"" + claimed.get("receipt") + "\",\"fields\":" + fields
                    + "}")
                .post(InstanceWire.path(String.valueOf(claimed.get(InstanceWire.ADDRESS)))
                    + ":" + DELIVER);
        }
        return given().contentType(JSON_UTF8)
            .body("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/call\",\"params\":{"
                + "\"name\":\"" + PREFIX + DELIVER + "\",\"arguments\":{\"address\":\""
                + claimed.get(InstanceWire.ADDRESS) + "\",\"conflict_token\":\""
                + claimed.get(InstanceWire.TOKEN) + "\",\"receipt\":\"" + claimed.get("receipt")
                + "\",\"fields\":" + fields + "}}}")
            .post("/mcp");
    }

    /**
     * A list of the field given as raw JSON, of the length given: texts that
     * carry the marker, or numbers that are the marker number.
     */
    private String elements(String field, int length) {
        List<String> elements = new ArrayList<>();
        for (int i = 0; i < length; i++) {
            elements.add("many_text".equals(field) ? "\"" + marker + "-" + i + "\"" : MARKER_NUMBER);
        }
        return "[" + String.join(",", elements) + "]";
    }

    /** A delivery as {@link #delivered}, accepted by the console. */
    private void accepted(String instance, String values) {
        Map<String, Object> delivered = delivered(instance, values);
        ReadWire.on(PREFIX + "accept", delivered, Map.of());
    }

    // =======================================================================
    // The planting
    // =======================================================================

    /**
     * A selector with an active seeded version that declares each type of
     * the catalogue as an optional single field {@code one_<type>} and an
     * optional field marked many {@code many_<type>}, the choices of the
     * enumeration low, mid, high; its start contract names them all, and so
     * does the result contract of its activity {@code review}.
     */
    private void plantCatalogue() {
        DefinitionFixture plant = new DefinitionFixture(InstanceWire.TENANT, InstanceWire.SCOPE);
        selector = "conformance-" + InstanceWire.suffix();
        selectorId = plant.selector(selector);
        long version = plant.version(selectorId, 1, "active", true, false, false);
        long levels = plant.enumeration(version, "level", List.of("low", "mid", "high"));
        long review = plant.activity(version, "review", false, false, false, "text", false);
        fieldIds.clear();
        for (String prefix : List.of("one_", "many_")) {
            for (String type : TYPES) {
                long field = plant.field(version, prefix + type, type,
                    "choice".equals(type) ? levels : null, "many_".equals(prefix));
                fieldIds.put(prefix + type, field);
                plant.startField(version, field, false);
                plant.resultField(version, review, field, false);
            }
        }
    }

    /** The paths of the start contract of the catalogue, in its order. */
    private static List<String> startContract() {
        List<String> paths = new ArrayList<>();
        for (String prefix : List.of("one_", "many_")) {
            TYPES.forEach(type -> paths.add(path(prefix + type)));
        }
        return paths;
    }

    /** A selector whose start contract requires the text need_one and the text list need_many. */
    private static String plantRequired() {
        DefinitionFixture plant = new DefinitionFixture(InstanceWire.TENANT, InstanceWire.SCOPE);
        String name = "required-" + InstanceWire.suffix();
        long version = plant.version(plant.selector(name), 1, "active", true, false, false);
        plant.startField(version, plant.field(version, "need_one", "text", null, false), true);
        plant.startField(version, plant.field(version, "need_many", "text", null, true), true);
        return name;
    }

    /**
     * A selector whose version declares the optional text {@code plain} and
     * the optional field {@code nested} of the type record, which the
     * enterprise part owns and this build does not carry (DEC-0060/C1, C11).
     * The store takes such a row since V11 of its line (REA-0027 D1); it is
     * written as the container's superuser, past the service, and
     * {@link #removeUncarried} removes it again.
     */
    private static String plantUncarried() {
        DefinitionFixture plant = new DefinitionFixture(InstanceWire.TENANT, InstanceWire.SCOPE);
        String name = "uncarried-" + InstanceWire.suffix();
        long version = plant.version(plant.selector(name), 1, "active", true, false, false);
        plant.startField(version, plant.field(version, "plain", "text", null, false), false);
        try (Connection c = InstanceFixture.admin();
             PreparedStatement st = c.prepareStatement("INSERT INTO dispatch.control_field "
                 + "(tenant_id, scope_id, definition_version_id, name, type) "
                 + "VALUES (?, ?, ?, 'nested', 'record') RETURNING id")) {
            st.setObject(1, InstanceWire.TENANT);
            st.setObject(2, InstanceWire.SCOPE);
            st.setLong(3, version);
            long field;
            try (ResultSet rs = st.executeQuery()) {
                rs.next();
                field = rs.getLong(1);
            }
            plant.startField(version, field, false);
        } catch (SQLException e) {
            throw new IllegalStateException("the field of a type not carried was not planted", e);
        }
        return name;
    }

    /** Removes the field of the type record. */
    private static void removeUncarried() {
        try (Connection c = InstanceFixture.admin(); Statement st = c.createStatement()) {
            st.execute("DELETE FROM dispatch.contract_field WHERE control_field_id IN "
                + "(SELECT id FROM dispatch.control_field WHERE type = 'record')");
            st.execute("DELETE FROM dispatch.control_field WHERE type = 'record'");
        } catch (SQLException e) {
            throw new IllegalStateException("the field of a type not carried was not removed", e);
        }
    }

    /** Three elements of each type, as raw JSON, by field. */
    private static Map<String, String> threeOfEach() {
        Map<String, String> lists = new LinkedHashMap<>();
        lists.put("many_boolean", "[true,false,true]");
        lists.put("many_number", "[3,0.1,2.50]");
        lists.put("many_date", "[\"2026-12-10\",\"2026-01-31\",\"2025-06-01\"]");
        lists.put("many_text", "[\"c\",\"a\",\"b\"]");
        lists.put("many_choice", "[\"high\",\"low\",\"mid\"]");
        lists.put("many_ref", "[\"document://acme/3\",\"document://acme/item/1\","
            + "\"document://acme/review/2.1\"]");
        lists.put("many_secret_ref", "[\"vault:b\",\"vault:a\",\"env/c\"]");
        return lists;
    }

    // =======================================================================
    // The store, under the runtime role
    // =======================================================================

    /**
     * The members in force of a field of an instance, as the runtime role
     * reads them under the bound tenant, each as {@code ordinal type value
     * selector number field}.
     */
    private List<String> members(long instanceId, String field) {
        var config = ConfigProvider.getConfig();
        try (Connection c = DriverManager.getConnection(
                config.getValue("test.db.url", String.class),
                SubstrateDatabaseResource.SERVICE_ROLE,
                SubstrateDatabaseResource.SERVICE_PASSWORD)) {
            try (Statement st = c.createStatement()) {
                st.execute("SELECT set_config('app.tenant_id', '" + InstanceWire.TENANT
                    + "', false)");
            }
            List<String> members = new ArrayList<>();
            try (PreparedStatement st = c.prepareStatement("SELECT ordinal, value_type, "
                    + "coalesce(boolean_value::text, number_value::text, date_value::text, "
                    + "text_value, choice_value_id::text) AS value, selector_id, "
                    + "instance_number, field_name FROM dispatch.instance_field_member "
                    + "WHERE instance_id = ? AND control_field_id = ? ORDER BY ordinal")) {
                st.setLong(1, instanceId);
                st.setLong(2, fieldIds.get(field));
                try (ResultSet rs = st.executeQuery()) {
                    while (rs.next()) {
                        members.add(rs.getInt(1) + " " + rs.getString(2) + " " + rs.getString(3)
                            + " " + rs.getLong(4) + " " + rs.getLong(5) + " " + rs.getString(6));
                    }
                }
            }
            return members;
        } catch (SQLException e) {
            throw new IllegalStateException("the members could not be read", e);
        }
    }

    private long choiceId(String value) {
        return InstanceWire.single("SELECT v.id FROM dispatch.enumeration_value v "
            + "JOIN dispatch.enumeration e ON e.id = v.enumeration_id "
            + "JOIN dispatch.definition_version d ON d.id = e.definition_version_id "
            + "WHERE d.selector_id = ? AND v.value = ?", selectorId, value);
    }

    // =======================================================================
    // The log
    // =======================================================================

    /**
     * Runs the calls with every record of the service's log captured, at the
     * root of the log manager, and answers each line as it prints, with the
     * text of what it was thrown with.
     */
    private static List<String> logged(Runnable calls) {
        List<String> lines = new CopyOnWriteArrayList<>();
        Handler capture = new Handler() {
            @Override
            public void publish(LogRecord line) {
                String text = line instanceof ExtLogRecord ext ? ext.getFormattedMessage()
                    : line.getMessage();
                lines.add(line.getLoggerName() + " " + text
                    + (line.getThrown() == null ? "" : " " + line.getThrown()));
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
            calls.run();
        } finally {
            root.removeHandler(capture);
        }
        return List.copyOf(lines);
    }

    /** No captured line carries a value sent, and the capture saw the lines of the writes. */
    private static void assertUnlogged(List<String> lines, String... values) {
        assertThat(lines)
            .as("RED STATE, observed: the capture sees the line of a write the calls made, so "
                + "its silence on the values below is no capture that saw nothing")
            .anyMatch(line -> line.contains("written: "));
        for (String value : values) {
            assertThat(lines).as("no log line carries a value sent")
                .noneMatch(line -> line.contains(value));
        }
    }

    /**
     * No captured line carries a value refused, in either form: as the JSON
     * string it was sent in or bare, no letter and no digit touching it, and
     * a value of 12 characters or more anywhere ({@link LoggedValues#carries},
     * held by {@code LoggedValuesTest}); and the capture saw the lines of the
     * writes.
     */
    private static void assertUnloggedInEitherForm(List<String> lines,
                                                   Collection<String> values) {
        assertUnlogged(lines);
        for (String value : values) {
            assertThat(lines).as("no log line carries %s, bare or as a JSON string", value)
                .noneMatch(line -> LoggedValues.carries(line, value));
        }
    }

    /** The body of an answer, decoded as the UTF-8 it is written in. */
    private static String text(Response response) {
        return new String(response.asByteArray(), StandardCharsets.UTF_8);
    }

    private static String path(String field) {
        return "fields.values." + field;
    }

    private static JsonNode tree(String json) {
        try {
            return ANSWERS.readTree(json);
        } catch (IOException e) {
            throw new UncheckedIOException("an answer is JSON: " + json, e);
        }
    }
}
