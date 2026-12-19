/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.contract;

import ai.kumbuka.dispatch.contract.CatalogueRefusals.Raised;
import ai.kumbuka.dispatch.contract.CatalogueWire.Answer;
import ai.kumbuka.dispatch.contract.CatalogueWire.Call;
import ai.kumbuka.dispatch.contract.CatalogueWire.Caller;
import ai.kumbuka.dispatch.contract.CatalogueWire.Stage;
import ai.kumbuka.dispatch.contract.CatalogueWire.Target;
import ai.kumbuka.dispatch.surface.RefusalCode;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestIdentityAssociation;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every code a call of the catalogue raises, raised on the wire, on REST with
 * the status and on both surfaces with the members of {@code data} the shared
 * code table fixes (C8.7, the table in force as REA-0010 D45 cites it).
 *
 * <p>The expectation is the copy of the shared table in the test tree, {@code
 * contract/shared-code-table.md}, read here row by row: the status of each code
 * and the members of {@code data} its row names beyond {@code attempted}, the
 * names taken from the table of members of the same copy. The codes the
 * service declares beyond the table are written here in {@link #OWN}, a list
 * written by hand in this test: each status as {@code RefusalCode} declares
 * it, and the members of {@code CHILDREN_UNFINISHED} and {@code
 * OPTION_UNOFFERED} as section 5 of the test copy of the contract describes
 * them in prose. The copy gives none of these codes a status and names no
 * members of {@code DEFERRAL_PENDING}, and nothing compares the statuses and
 * members in {@link #OWN} with the copy or with {@code RefusalCode}. A refusal
 * that falls once the route stands carries {@code attempted}; {@code
 * HEADER_INVALID} and {@code NOT_FOUND} carry no {@code data}, and {@code
 * VERB_NOT_CARRIED} and {@code ADDRESS_TRUNCATED}, whose route does not
 * stand, carry their {@code accepts} and no {@code attempted}. Every member of a row is carried, but {@code
 * waiting_for}, which a refusal carries only where the object waits for
 * someone. No refusal carries a member outside its row.
 *
 * <p>The refusals are provoked by {@link CatalogueRefusals}, one case per
 * condition and several where a code has several causes; a code of the table
 * or of the service that no call raises stands in its written list {@link
 * CatalogueRefusals#UNRAISED} with its reason, and this class holds that every
 * other code of both is raised.
 *
 * <p>Two rows are held further than by their members (REA-0010 D45). A stale
 * token carries {@code state}, {@code next} and {@code waiting_for} as the
 * caller's own {@code read} of the object answers them, {@code waiting_for}
 * included where the read answers one and absent where it does not. A call
 * whose permission the caller lacks carries {@code next} where it names an
 * object -- the calls open to that caller on that object, as its read names
 * them -- and {@code attempted} alone where it names none, over every call of
 * the catalogue one of the two realm roles of the interim source lacks.
 *
 * <p>Dropped with the old kernel: {@code a_withdrawn_bracket_kind_is_selector_withdrawn_422}
 * (the store line keeps no withdrawn selector, see {@link
 * CatalogueRefusals#UNRAISED}), {@code a_root_with_unfinished_children_is_children_unfinished_409}
 * (no task stands under another; {@code CHILDREN_UNFINISHED} is raised here by
 * the closing of an instance with an unfinished task, the case of {@link
 * CatalogueRefusals} for it, made by {@link
 * #every_code_raised_answers_the_status_and_the_members_of_its_row}, and {@code
 * TaskBracketIT#closing_an_instance_with_unfinished_tasks_needs_a_confirmation_and_then_withdraws_them}
 * holds that such an instance closes only on its confirmation), and the draw's route in {@code
 * a_verb_not_carried_at_an_address_is_verb_not_carried_405_with_allow} ({@code
 * claim_next} left the surface). {@code a_token_without_a_capacity_is_role_insufficient_without_a_situation}
 * is dropped as well: a token that carries no role of the service is answered
 * {@code NOT_FOUND} on every call, as {@code ListingAdmissionIT} and {@code
 * AdmissionMatrixIT} hold. The other methods of the old class are each one
 * case of {@link CatalogueRefusals}.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class CodeTableIT {

    private static final String TABLE = "/contract/shared-code-table.md";
    private static final String ATTEMPTED = "attempted";
    private static final String WAITING_FOR = "waiting_for";
    private static final String NEXT = "next";
    private static final String STATE = "state";
    private static final String WITHDRAW = "withdraw";
    private static final String CONCLUDE = "conclude";
    private static final String RENEW = "renew";
    private static final String STALE = "2001-01-01T00:00:00Z";

    /** The refusals that fall before the route stands, and carry no {@code attempted}. */
    private static final Set<String> BEFORE_THE_ROUTE = Set.of("HEADER_INVALID", "NOT_FOUND",
        "VERB_NOT_CARRIED", "ADDRESS_TRUNCATED");

    /**
     * This service's own codes: their status and the members of {@code data}
     * beyond {@code attempted}, written by hand as the class comment says.
     */
    static final Map<String, Row> OWN = Map.of(
        "CHILDREN_UNFINISHED", new Row(409, Set.of("children", "confirmation")),
        "OPTION_UNOFFERED", new Row(409, Set.of("offenders")),
        "DEFERRAL_PENDING", new Row(409, Set.of(STATE, NEXT, WAITING_FOR)),
        "SCOPE_KIND_UNSUPPORTED", new Row(422, Set.of()),
        "ROOT_UNSENT", new Row(409, Set.of()),
        "ROOT_CLOSED", new Row(409, Set.of()),
        "CHILDREN_PRESENT", new Row(409, Set.of("children")));

    @Inject TestIdentityAssociation identity;

    private Stage stage;

    @BeforeEach
    void stage() {
        stage = new Stage(identity);
    }

    /** A row of a table: the status, and the members of {@code data} beyond {@code attempted}. */
    record Row(int status, Set<String> members) {
    }

    // =======================================================================
    // Every code raised answers its row
    // =======================================================================

    @Test
    void every_code_raised_answers_the_status_and_the_members_of_its_row() {
        Map<String, Row> rows = rows();
        List<Raised> raised = CatalogueRefusals.raiseAll(stage);
        List<String> offences = new ArrayList<>();
        for (Raised one : raised) {
            offences.addAll(offences(one, rows.get(one.of().code())));
        }
        assertThat(offences)
            .as("every refusal answers its code, its status and the members of its row, and "
                + "nothing else")
            .isEmpty();

        Raised missing = raised.stream()
            .filter(one -> "CONFLICT_TOKEN_MISSING".equals(one.of().code()) && one.rest())
            .findFirst().orElseThrow();
        assertThat(offences(missing, new Row(400, Set.of("offenders"))))
            .as("RED STATE, observed: the same refusal held to a row written wrong, of another "
                + "status and a member it does not carry, is reported for both")
            .containsExactly(
                "CONFLICT_TOKEN_MISSING by withdraw over REST: status 428, the row says 400",
                "CONFLICT_TOKEN_MISSING by withdraw over REST: carries no offenders");
    }

    @Test
    void every_code_of_the_table_and_of_the_service_is_raised_or_written_down_as_unraised() {
        Set<String> raised = new TreeSet<>();
        CatalogueRefusals.cases().forEach(one -> raised.add(one.code()));
        Map<String, Row> shared = shared();
        Set<String> codes = new LinkedHashSet<>(rows().keySet());
        Arrays.stream(RefusalCode.values()).map(Enum::name).forEach(codes::add);

        assertThat(raised).as("no code is raised and written down as unraised at once")
            .doesNotContainAnyElementsOf(CatalogueRefusals.UNRAISED.keySet());
        assertThat(uncovered(codes, raised, CatalogueRefusals.UNRAISED.keySet()))
            .as("every code of the shared table and of the service is raised by a case, or "
                + "stands in the written list of the codes no call raises, with its reason")
            .isEmpty();
        assertThat(uncovered(codes, raised, Set.of("SELECTOR_UNDECLARED")))
            .as("RED STATE, observed: with the written list cut to one code, every other "
                + "unraised code is reported")
            .containsExactlyInAnyOrder("VALUE_UNDECLARED",
                "PREDICATE_UNKNOWN", "ADDRESS_OCCUPIED", "DRAW_EMPTY", "PROCESS_RULE_VIOLATED",
                "ACTOR_DELEGATED", "SELECTOR_WITHDRAWN",
                "ROOT_UNSENT", "ROOT_CLOSED", "CHILDREN_PRESENT", "UNEXPECTED_FAILURE");
        assertThat(Arrays.stream(RefusalCode.values()).map(Enum::name)
                .filter(code -> !shared.containsKey(code)))
            .as("every code of the service beyond the shared table is written in OWN")
            .containsExactlyInAnyOrderElementsOf(OWN.keySet());
    }

    // =======================================================================
    // The checks
    // =======================================================================

    // =======================================================================
    // A stale token, and a permission the caller lacks
    // =======================================================================

    @Test
    void a_stale_token_carries_state_next_and_waiting_for_as_the_callers_read_answers_them() {
        List<String> offences = new ArrayList<>();
        for (boolean rest : new boolean[] {false, true}) {
            Target task = stage.target(WITHDRAW, Caller.CONSOLE);
            offences.addAll(asTheReadAnswers(CatalogueWire.call(WITHDRAW,
                task.withToken(STALE)), task.task(), rest));
            Target instance = stage.target(CONCLUDE, Caller.CONSOLE);
            offences.addAll(asTheReadAnswers(CatalogueWire.call(CONCLUDE,
                instance.withToken(STALE)), instance.instance(), rest));
            Target held = stage.target(RENEW, Caller.EXECUTOR);
            offences.addAll(asTheReadAnswers(CatalogueWire.call(RENEW, held.withToken(STALE)),
                held.task(), rest));
        }
        assertThat(offences)
            .as("a stale token carries the object's state, the calls open to the caller and "
                + "what it waits for, each as the caller's own read answers it (C8.7)")
            .isEmpty();
    }

    @Test
    void a_permission_the_caller_lacks_carries_the_calls_open_to_it_on_the_object_named() {
        List<String> offences = new ArrayList<>();
        int onAnObject = 0;
        for (Map.Entry<String, Caller> lacking : LACKING.entrySet()) {
            String verb = lacking.getKey();
            for (boolean rest : new boolean[] {false, true}) {
                Target at = stage.target(verb, lacking.getValue());
                Answer refused = CatalogueWire.made(CatalogueWire.call(verb, at), rest);
                String named = NAMES_NO_OBJECT.contains(verb) ? null
                    : INSTANCE_CALLS.contains(verb) ? at.instance() : at.task();
                offences.addAll(permissionOffences(verb, refused, named, rest));
                onAnObject += named == null ? 0 : 1;
            }
        }
        assertThat(offences)
            .as("ROLE_INSUFFICIENT carries next where the call names an object, as the "
                + "caller's read names the calls open to it, and attempted alone where it names "
                + "none (C8.7, REA-0010 D45)")
            .isEmpty();
        assertThat(onAnObject).as("the calls on an object, on both surfaces").isEqualTo(52);

        Target task = stage.target(WITHDRAW, Caller.EXECUTOR);
        Answer refused = CatalogueWire.made(CatalogueWire.call(WITHDRAW, task), true);
        Map<String, Object> withoutNext = new LinkedHashMap<>(refused.envelope());
        withoutNext.put("data", Map.of(ATTEMPTED, WITHDRAW));
        assertThat(permissionOffences(WITHDRAW, new Answer(true, refused.status(),
                refused.reason(), withoutNext, refused.body()), task.task(), true))
            .as("RED STATE, observed: a refusal of the permission on an object without next "
                + "is reported")
            .containsExactly("withdraw over REST: carries next [] where the read names "
                + read(task.task(), true).next());
    }

    /**
     * The calls of the catalogue one realm role of the interim source lacks
     * the permission of, each with the role that lacks it: the executor's
     * role holds {@code task.execute}, {@code instance.read},
     * {@code instance.read-free-fields}, {@code instance.read-text-own} and
     * {@code task.tag}; the console's every other permission of the catalogue
     * but {@code task.execute} and {@code instance.read-text-own}. The calls
     * both roles may make -- the tags, the reads under {@code instance.read}
     * and {@code read_free_fields} -- meet no refusal of their permission
     * under either role.
     */
    static final Map<String, Caller> LACKING = lacking();

    /** The calls of {@link #LACKING} that name no object: a start, a create. */
    static final Set<String> NAMES_NO_OBJECT = Set.of("start", "create");

    /** The calls of {@link #LACKING} that name an instance rather than a task. */
    static final Set<String> INSTANCE_CALLS = Set.of(CONCLUDE, "instance_withdraw",
        "reference_attach", "reference_detach");

    private static Map<String, Caller> lacking() {
        Map<String, Caller> lacking = new LinkedHashMap<>();
        for (String verb : List.of("claim", "release", "defer", RENEW, "ask", "hold", "resume",
                "deliver", "fail", "reject", "read_own_text")) {
            lacking.put(verb, Caller.CONSOLE);
        }
        for (String verb : List.of("send", "answer", "rework", "accept", WITHDRAW, "start",
                CONCLUDE, "instance_withdraw", "reference_attach", "reference_detach", "create",
                "update", "delete", "annotate", "relate", "unrelate", "read_text")) {
            lacking.put(verb, Caller.EXECUTOR);
        }
        return java.util.Collections.unmodifiableMap(lacking);
    }

    /** What a refusal of the permission answers otherwise than the row and the caller's read. */
    private List<String> permissionOffences(String verb, Answer refused, @Nullable String named,
                                            boolean rest) {
        String at = verb + " over " + (rest ? "REST" : "MCP");
        if (!"ROLE_INSUFFICIENT".equals(refused.reason())) {
            return List.of(at + ": " + refused.describe());
        }
        Map<String, Object> data = refused.data();
        if (named == null) {
            return data.keySet().equals(Set.of(ATTEMPTED)) ? List.of()
                : List.of(at + ": names no object and carries " + data.keySet());
        }
        Read read = read(named, rest);
        List<String> next = calls(data.get(NEXT));
        return Objects.equals(next, read.next()) ? List.of()
            : List.of(at + ": carries next " + next + " where the read names " + read.next());
    }

    /** What a stale-token refusal answers otherwise than the caller's read of the object. */
    private List<String> asTheReadAnswers(Call stale, String object, boolean rest) {
        Answer refused = CatalogueWire.made(stale, rest);
        String at = stale.verb() + " over " + (rest ? "REST" : "MCP");
        if (!"CONFLICT_TOKEN_STALE".equals(refused.reason())) {
            return List.of(at + ": " + refused.describe());
        }
        Map<String, Object> data = refused.data();
        Read read = read(object, rest);
        Read told = new Read(String.valueOf(data.get(STATE)), calls(data.get(NEXT)),
            data.get(WAITING_FOR));
        return told.equals(read) ? List.of()
            : List.of(at + ": tells " + told + " where the read answers " + read);
    }

    /** The state, the calls open and what it waits for, as the current caller's read answers them. */
    private static Read read(String address, boolean rest) {
        Answer read = CatalogueWire.made(new Call("read", Map.of(CatalogueWire.ADDRESS,
            address)), rest);
        assertThat(read.admitted()).as("the read: %s", read.describe()).isTrue();
        Object fields = read.envelope().get("fields");
        Object state = fields instanceof Map<?, ?> map ? map.get(STATE) : null;
        return new Read(String.valueOf(state), calls(read.envelope().get(NEXT)),
            read.envelope().get(WAITING_FOR));
    }

    /** The names of the calls of a {@code next}, in their order. */
    private static List<String> calls(@Nullable Object next) {
        List<String> calls = new ArrayList<>();
        if (next instanceof List<?> steps) {
            for (Object step : steps) {
                calls.add(String.valueOf(((Map<?, ?>) step).get("call")));
            }
        }
        return calls;
    }

    /** Where an object stands to a caller: its state, the calls open, what it waits for. */
    record Read(String state, List<String> next, @Nullable Object waitingFor) {
    }

    /** Every code neither raised nor written down as unraised. */
    static List<String> uncovered(Set<String> codes, Set<String> raised, Set<String> unraised) {
        return codes.stream().filter(code -> !raised.contains(code) && !unraised.contains(code))
            .toList();
    }

    /** What one refusal answers otherwise than its row; empty where it answers the row. */
    static List<String> offences(Raised one, Row row) {
        String code = one.of().code();
        String at = code + " by " + one.of().verb() + " over " + (one.rest() ? "REST" : "MCP");
        List<String> found = new ArrayList<>();
        if (!code.equals(one.answer().reason())) {
            found.add(at + ": raised " + one.answer().reason() + ": " + one.answer().describe());
            return found;
        }
        if (one.rest() && one.answer().status() != row.status()) {
            found.add(at + ": status " + one.answer().status() + ", the row says "
                + row.status());
        }
        Set<String> carried = one.answer().data().keySet();
        if (BEFORE_THE_ROUTE.contains(code)) {
            if (carried.contains(ATTEMPTED)) {
                found.add(at + ": carries attempted before the route stands");
            }
        } else if (!carried.contains(ATTEMPTED)) {
            found.add(at + ": carries no attempted");
        }
        for (String member : carried) {
            if (!ATTEMPTED.equals(member) && !row.members().contains(member)) {
                found.add(at + ": carries " + member + " outside its row");
            }
        }
        for (String member : row.members()) {
            if (!WAITING_FOR.equals(member) && !carried.contains(member)) {
                found.add(at + ": carries no " + member);
            }
        }
        return found;
    }

    /** The rows of the shared table, and this service's own. */
    static Map<String, Row> rows() {
        Map<String, Row> rows = new LinkedHashMap<>(shared());
        rows.putAll(OWN);
        return rows;
    }

    /**
     * The rows of the shared table: each code with its status and the members
     * its row names before any explanation of them, a colon or a parenthesis
     * -- what follows names the values of a member, not further members.
     */
    static Map<String, Row> shared() {
        String table = text();
        Set<String> members = new LinkedHashSet<>();
        for (List<String> cells : table(table, "| Member | Meaning |")) {
            Matcher named = BACKTICKED.matcher(cells.get(0));
            while (named.find()) {
                members.add(named.group(1));
            }
        }
        Map<String, Row> rows = new LinkedHashMap<>();
        for (List<String> cells : table(table, "| Condition | Code | Status |")) {
            Set<String> named = new LinkedHashSet<>();
            Matcher member = BACKTICKED.matcher(explained(cells.get(3)));
            while (member.find()) {
                if (members.contains(member.group(1)) && !ATTEMPTED.equals(member.group(1))) {
                    named.add(member.group(1));
                }
            }
            rows.put(cells.get(1).replace("`", ""),
                new Row(Integer.parseInt(cells.get(2).trim()), named));
        }
        assertThat(rows).as("the shared table carries its rows").hasSizeGreaterThan(25);
        return rows;
    }

    private static final Pattern BACKTICKED = Pattern.compile("`([a-z_]+)`");

    /**
     * The cell of a row without what explains its members: what stands in
     * parentheses, after a colon, or after "as" -- the values of a member or
     * the call a member is read by, no members of their own.
     */
    static String explained(String cell) {
        return cell.replaceAll("\\([^)]*\\)", " ").replaceAll(":.*$", " ")
            .replaceAll("\\sas\\s.*$", " ");
    }

    /** The rows of the markdown table under one header, each its cells after the first bar. */
    private static List<List<String>> table(String text, String header) {
        List<List<String>> rows = new ArrayList<>();
        boolean inTable = false;
        for (String line : text.split("\n", -1)) {
            String trimmed = line.trim();
            if (trimmed.startsWith(header)) {
                inTable = true;
            } else if (inTable && !trimmed.startsWith("|")) {
                break;
            } else if (inTable && !trimmed.startsWith("|---")) {
                List<String> cells = new ArrayList<>(List.of(trimmed.split("\\|", -1)));
                rows.add(cells.subList(1, cells.size() - 1).stream().map(String::trim).toList());
            }
        }
        assertThat(rows).as("the table under %s", header).isNotEmpty();
        return rows;
    }

    private static String text() {
        try (InputStream in = CodeTableIT.class.getResourceAsStream(TABLE)) {
            assertThat(in).as("%s must be on the classpath", TABLE).isNotNull();
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
