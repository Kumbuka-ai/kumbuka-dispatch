/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.architecture;

import ai.kumbuka.dispatch.adapter.payload.RefusalDataPayload;
import ai.kumbuka.dispatch.surface.RefusalCode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The codes and statuses of the contract's table are the same in every
 * service, a service adds a code only by declaring it, and a refusal carries
 * no member of {@code data} outside the contract's list (C8.7).
 *
 * <p>Both tables and the rule on {@code attempted} are read from a verbatim
 * copy in the test tree, {@code contract/shared-code-table.md}, so the
 * expectation does not come from the catalogue it checks. The column {@code
 * data} of a row names the members beyond {@code attempted}; the rule above
 * the table says which refusals carry no {@code attempted}, because they fall
 * before the route stands. Five statements:
 *
 * <ol>
 *   <li>every code of the table this service carries has the table's
 *       status;</li>
 *   <li>a code of the table this service does not carry is listed in
 *       {@link #NOT_CARRIED}, with the reason it has no occasion for it;</li>
 *   <li>every code this service carries is in the table or is declared in
 *       {@link #SERVICE_CODES} with its status, and every code declared there
 *       is carried;</li>
 *   <li>every member a refusal's {@code data} can carry on the wire is in the
 *       list of members, and so is every member a row of the code table
 *       names;</li>
 *   <li>the codes this service decides before the route stands, {@link
 *       #BEFORE_THE_ROUTE}, are the ones the rule names as carrying no {@code
 *       attempted}. That every other refusal carries it is held on the wire,
 *       by {@code CodeTableIT}.</li>
 * </ol>
 *
 * <p>The two constants, {@link #carried()} and {@link #members()} are the
 * service binding; the rule reads none of the service's words.
 */
class SharedCodeTableTest {

    /** The codes of the table this service has no occasion for, and why. */
    static final Map<String, String> NOT_CARRIED = Map.of(
        "ADDRESS_TRUNCATED", "a collection takes create and query; every other "
            + "call on it is a verb not carried there (VERB_NOT_CARRIED)",
        "VALUE_UNDECLARED", "no argument takes a value from a scope's vocabulary; every "
            + "fixed set is declared, and a value outside it is ARGUMENT_INVALID",
        "PREDICATE_UNKNOWN", "the filters are declared arguments, so an undeclared one is "
            + "ARGUMENT_UNKNOWN",
        "ADDRESS_OCCUPIED", "the service allocates every address it creates",
        "DRAW_EMPTY", "no call draws from a collection since claim_next left the surface",
        "PROCESS_RULE_VIOLATED", "the service carries no process rule of an instance beside "
            + "the permission of a call",
        "ACTOR_DELEGATED", "no call of the service is reserved for a person acting directly");

    /** The codes this service declares beyond the table, with their statuses. */
    static final Map<String, Integer> SERVICE_CODES = Map.of(
        "SCOPE_KIND_UNSUPPORTED", 422,
        "CHILDREN_UNFINISHED", 409,
        "CHILDREN_PRESENT", 409,
        "ROOT_UNSENT", 409,
        "ROOT_CLOSED", 409,
        "OPTION_UNOFFERED", 409,
        "DEFERRAL_PENDING", 409);

    /**
     * The codes this service answers, in some or all of their cases, before
     * the route stands, and so without {@code attempted}: the surface header,
     * a path below a reserved name ({@code ADDRESS_MALFORMED} there and only
     * there), and {@code NOT_FOUND}, which carries nothing.
     */
    static final Set<String> BEFORE_THE_ROUTE =
        Set.of("HEADER_INVALID", "ADDRESS_MALFORMED", "NOT_FOUND");

    /** The rule on {@code attempted}: the paragraph of the copy that opens with it. */
    private static final Pattern ATTEMPTED_RULE = Pattern.compile(
        "\\*\\*`attempted` is not listed per row\\.\\*\\*(.*?)\\n\\n", Pattern.DOTALL);

    /** A sentence of the rule that says a refusal carries none, or nothing. */
    private static final Pattern WITHOUT = Pattern.compile(
        "`([A-Z_]+)`[^.]*\\b(?:none|nothing)\\b[^.]*\\.");

    private static final Pattern ROW = Pattern.compile(
        "^\\|[^|]*\\|\\s*`([A-Z_]+)`\\s*\\|\\s*(\\d{3})\\s*\\|([^|\\n]*)\\|",
        Pattern.MULTILINE);

    /** A row of the list of members: its first cell, which names one member or several. */
    private static final Pattern MEMBER = Pattern.compile(
        "^\\|\\s*(`[a-z_]+`(?:\\s*,\\s*`[a-z_]+`)*)\\s*\\|", Pattern.MULTILINE);

    private static final Pattern NAMED = Pattern.compile("`([a-z_]+)`");

    private static final String MEMBERS_HEADING = "## Members of `data`";

    @Test
    void the_service_speaks_the_shared_table() throws IOException {
        assertThat(offences(table(), carried()))
            .as("one condition answers with one code and one status in every service, so a "
                + "caller that learned one service can read the next (C8.7). Align the code "
                + "and its status with the table, or declare a code the table does not have")
            .isEmpty();
    }

    @Test
    void a_refusal_carries_no_member_outside_the_list() throws IOException {
        assertThat(memberOffences(memberList(), members(), rowMembers()))
            .as("each member of data means one thing on every service, and a refusal carries "
                + "no other (C8.7). Name what the caller acts on with a member of the list")
            .isEmpty();
    }

    @Test
    void the_refusals_before_the_route_are_those_the_rule_names() throws IOException {
        assertThat(withoutAttempted(copy()))
            .as("a refusal that falls once the route stands carries attempted, and the rule "
                + "names the ones that fall before it (C8.7). Align BEFORE_THE_ROUTE with the "
                + "copy, or the service's check order with the rule")
            .containsExactlyInAnyOrderElementsOf(BEFORE_THE_ROUTE);
    }

    /** The red state of the rule, observed on every build. */
    @Test
    void the_check_reads_the_codes_the_rule_says_carry_no_attempted() {
        String planted = """
            **`attempted` is not listed per row.** Every refusal that falls once the route \
            stands carries `attempted`. `HEADER_INVALID` carries none. `ROLE_INSUFFICIENT` \
            carries `next`. `NOT_FOUND` carries nothing (C8.4).

            | Condition | Code |
            """;
        assertThat(withoutAttempted(planted))
            .as("RED STATE, observed: a rule that names HEADER_INVALID and NOT_FOUND without "
                + "attempted reads as those two, and not as the code that carries next, so a "
                + "service that decides a third code before the route is reported")
            .containsExactly("HEADER_INVALID", "NOT_FOUND")
            .doesNotContainSequence(List.copyOf(BEFORE_THE_ROUTE));
    }

    /** The red state, observed on every build. */
    @Test
    void the_check_reports_a_wrong_status_an_undeclared_code_and_a_missing_one()
            throws IOException {
        Map<String, Integer> planted = new LinkedHashMap<>();
        table().forEach(planted::put);
        NOT_CARRIED.keySet().forEach(planted::remove);
        planted.putAll(SERVICE_CODES);
        planted.put("RECEIPT_WRONG", 403);
        planted.put("NOTHING_TO_TAKE", 409);
        planted.remove("CLAIM_HELD");
        planted.remove("CLAIM_ABSENT");
        planted.put("LEASE_LAPSED", 409);
        planted.put("ROLE_INSUFFICIENT", 409);
        planted.remove("OPTION_UNOFFERED");

        assertThat(offences(table(), planted))
            .as("RED STATE, observed: a status that differs from the table, a code the "
                + "table does not have and nobody declared, and a code of the table nobody "
                + "carries must each be reported")
            .containsExactlyInAnyOrder(
                "RECEIPT_WRONG answers 403; the table says 409",
                "ROLE_INSUFFICIENT answers 409; the table says 403",
                "CLAIM_HELD is in the table and not carried, and NOT_CARRIED does not say why",
                "CLAIM_ABSENT is in the table and not carried, and NOT_CARRIED does not say why",
                "NOTHING_TO_TAKE is neither in the table nor declared as a code of the service",
                "LEASE_LAPSED is neither in the table nor declared as a code of the service",
                "OPTION_UNOFFERED is declared as a code of the service and not carried");
    }

    /** The red state of the members, observed on every build. */
    @Test
    void the_check_reports_a_member_outside_the_list() throws IOException {
        List<String> planted = new ArrayList<>(members());
        planted.add("holder");
        Map<String, List<String>> rows = new LinkedHashMap<>(rowMembers());
        rows.put("CLAIM_ABSENT", List.of("attempted", "lease"));
        rows.putAll(rowMembers("| a stale lease | `LEASE_STALE` | 409 | `state`, `lease` as the "
            + "caller's own `read` would answer them |\n"));

        assertThat(memberOffences(memberList(), planted, rows))
            .as("RED STATE, observed: a member on the wire and a member a row names, neither "
                + "in the list, must each be reported, and the call a row names after \"as\" "
                + "is no member")
            .containsExactlyInAnyOrder(
                "data carries holder, which is not in the list of members",
                "the row of CLAIM_ABSENT names lease, which is not in the list of members",
                "the row of LEASE_STALE names lease, which is not in the list of members");
    }

    static List<String> offences(Map<String, Integer> table, Map<String, Integer> carried) {
        List<String> offences = new ArrayList<>();
        table.forEach((code, status) -> {
            Integer actual = carried.get(code);
            if (actual == null) {
                if (!NOT_CARRIED.containsKey(code)) {
                    offences.add(code + " is in the table and not carried, and NOT_CARRIED "
                        + "does not say why");
                }
            } else if (!actual.equals(status)) {
                offences.add(code + " answers " + actual + "; the table says " + status);
            }
        });
        carried.forEach((code, status) -> {
            if (table.containsKey(code)) {
                return;
            }
            if (SERVICE_CODES.containsKey(code)) {
                if (!SERVICE_CODES.get(code).equals(status)) {
                    offences.add(code + " answers " + status + "; declared as "
                        + SERVICE_CODES.get(code));
                }
            } else {
                offences.add(code + " is neither in the table nor declared as a code of the "
                    + "service");
            }
        });
        SERVICE_CODES.keySet().stream().filter(code -> !carried.containsKey(code)).sorted()
            .forEach(code -> offences.add(code + " is declared as a code of the service and "
                + "not carried"));
        return offences;
    }

    static List<String> memberOffences(List<String> list, List<String> onTheWire,
                                       Map<String, List<String>> rows) {
        List<String> offences = new ArrayList<>();
        onTheWire.stream().filter(member -> !list.contains(member)).forEach(member ->
            offences.add("data carries " + member + ", which is not in the list of members"));
        rows.forEach((code, named) -> named.stream().filter(member -> !list.contains(member))
            .forEach(member -> offences.add("the row of " + code + " names " + member
                + ", which is not in the list of members")));
        return offences;
    }

    /** The copy of the code table: code to status, in its order. */
    static Map<String, Integer> table() throws IOException {
        Map<String, Integer> rows = new LinkedHashMap<>();
        Matcher m = ROW.matcher(codeTable());
        while (m.find()) {
            rows.put(m.group(1), Integer.parseInt(m.group(2)));
        }
        assertThat(rows).as("the table's rows must have been read").hasSizeGreaterThan(20);
        return rows;
    }

    /** The codes the rule on {@code attempted} names as carrying none of it, in its order. */
    static List<String> withoutAttempted(String copy) {
        Matcher rule = ATTEMPTED_RULE.matcher(copy);
        assertThat(rule.find()).as("the copy must hold the rule on attempted").isTrue();
        List<String> codes = new ArrayList<>();
        Matcher without = WITHOUT.matcher(rule.group(1).replaceAll("\\s+", " "));
        while (without.find()) {
            codes.add(without.group(1));
        }
        return codes;
    }

    /**
     * The copy of the code table: code to the members of data its row names
     * beyond {@code attempted}. A row's cell may explain a member after a
     * colon, in parentheses, or after "as" -- "as the caller's own
     * {@code read} would answer them" -- naming values or a call there;
     * those are no members and are not read.
     */
    static Map<String, List<String>> rowMembers() throws IOException {
        return rowMembers(codeTable());
    }

    /** The members the rows of a code table name, read as {@link #rowMembers()} reads them. */
    static Map<String, List<String>> rowMembers(String table) {
        Map<String, List<String>> rows = new LinkedHashMap<>();
        Matcher m = ROW.matcher(table);
        while (m.find()) {
            List<String> named = new ArrayList<>();
            String cell = m.group(3).replaceAll("\\([^)]*\\)", " ").replaceAll(":.*$", " ")
                .replaceAll("\\sas\\s.*$", " ");
            Matcher member = NAMED.matcher(cell);
            while (member.find()) {
                named.add(member.group(1));
            }
            rows.put(m.group(1), named);
        }
        return rows;
    }

    /** The copy of the list of members, in its order. */
    static List<String> memberList() throws IOException {
        String text = copy();
        int at = text.indexOf(MEMBERS_HEADING);
        assertThat(at).as("the copy must hold the list of members").isNotNegative();
        List<String> members = new ArrayList<>();
        Matcher m = MEMBER.matcher(text.substring(at));
        while (m.find()) {
            Matcher named = NAMED.matcher(m.group(1));
            while (named.find()) {
                members.add(named.group(1));
            }
        }
        assertThat(members).as("the list's rows must have been read").hasSizeGreaterThan(10);
        return members;
    }

    private static String codeTable() throws IOException {
        String text = copy();
        int at = text.indexOf(MEMBERS_HEADING);
        return at < 0 ? text : text.substring(0, at);
    }

    private static String copy() throws IOException {
        try (InputStream in = SharedCodeTableTest.class.getClassLoader()
                .getResourceAsStream("contract/shared-code-table.md")) {
            assertThat(in).as("the copy of the table must be on the test classpath").isNotNull();
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /** The service binding: every code the service carries, with its status. */
    private static Map<String, Integer> carried() {
        Map<String, Integer> carried = new LinkedHashMap<>();
        Arrays.stream(RefusalCode.values())
            .forEach(code -> carried.put(code.name(), code.status()));
        return carried;
    }

    /**
     * The service binding: every member a refusal's data has on the wire. A
     * plain mapper writes the members with no value too, so an empty payload
     * names them all, under the names the wire carries.
     */
    private static List<String> members() throws IOException {
        int components = RefusalDataPayload.class.getRecordComponents().length;
        Object[] none = new Object[components];
        Class<?>[] types = Arrays.stream(RefusalDataPayload.class.getRecordComponents())
            .map(java.lang.reflect.RecordComponent::getType).toArray(Class<?>[]::new);
        try {
            RefusalDataPayload empty = RefusalDataPayload.class.getDeclaredConstructor(types)
                .newInstance(none);
            List<String> members = new ArrayList<>();
            new ObjectMapper().readTree(new ObjectMapper().writeValueAsString(empty))
                .fieldNames().forEachRemaining(members::add);
            assertThat(members).as("every component is a member").hasSize(components);
            return members;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("the payload of data cannot be built empty", e);
        }
    }
}
