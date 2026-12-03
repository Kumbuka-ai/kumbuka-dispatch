/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.contract;

import ai.kumbuka.dispatch.contract.CatalogueRefusals.Raised;
import ai.kumbuka.dispatch.contract.CatalogueWire.Stage;
import ai.kumbuka.dispatch.surface.RefusalCode;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestIdentityAssociation;
import jakarta.inject.Inject;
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
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every code a call of the catalogue raises, raised on the wire, on REST with
 * the status and on both surfaces with the members of {@code data} the shared
 * code table fixes (C8.7, contract round 3).
 *
 * <p>The expectation is the copy of the shared table in the test tree, {@code
 * contract/shared-code-table.md}, read here row by row: the status of each code
 * and the members of {@code data} its row names beyond {@code attempted}, the
 * names taken from the table of members of the same copy. The codes the
 * service declares beyond the table are written here in {@link #OWN}, with the
 * status and the members the test copy of the contract gives them. A refusal
 * that falls once the route stands carries {@code attempted}; {@code
 * HEADER_INVALID} and {@code NOT_FOUND} carry no {@code data}, and {@code
 * VERB_NOT_CARRIED}, whose route does not stand, carries its {@code accepts}
 * and no {@code attempted}. Every member of a row is carried, but {@code
 * waiting_for}, which a refusal carries only where the object waits for
 * someone. No refusal carries a member outside its row.
 *
 * <p>The refusals are provoked by {@link CatalogueRefusals}, one case per
 * condition and several where a code has several causes; a code of the table
 * or of the service that no call raises stands in its written list {@link
 * CatalogueRefusals#UNRAISED} with its reason, and this class holds that every
 * other code of both is raised.
 *
 * <p>Where the service answers a row in another form than the table fixes,
 * the difference stands in {@link #OUTSIDE_THE_TABLE}, written as observed, and
 * the comparison holds it exactly: a difference that goes away, or a new one,
 * turns this red. They are findings for the owner of the contract, not
 * expectations of this test.
 *
 * <p>Dropped with the old kernel: {@code a_withdrawn_bracket_kind_is_selector_withdrawn_422}
 * (the store line keeps no withdrawn selector, see {@link
 * CatalogueRefusals#UNRAISED}), {@code a_root_with_unfinished_children_is_children_unfinished_409}
 * (no task stands under another; {@code CHILDREN_UNFINISHED} is raised here by
 * the closing of an instance with an unfinished task, as {@code
 * InstanceCloseIT} holds it), and the draw's route in {@code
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

    /** The refusals that fall before the route stands, and carry no {@code attempted}. */
    private static final Set<String> BEFORE_THE_ROUTE = Set.of("HEADER_INVALID", "NOT_FOUND",
        "VERB_NOT_CARRIED");

    /**
     * This service's own codes: their status and the members of {@code data}
     * beyond {@code attempted}, as the test copy of the contract gives them.
     */
    static final Map<String, Row> OWN = Map.of(
        "CHILDREN_UNFINISHED", new Row(409, Set.of("children", "confirmation")),
        "OPTION_UNOFFERED", new Row(409, Set.of("offenders")),
        "DEFERRAL_PENDING", new Row(409, Set.of(STATE, NEXT, WAITING_FOR)),
        "IDEMPOTENCY_KEY_REUSED", new Row(409, Set.of()),
        "SCOPE_LOCKED", new Row(409, Set.of()),
        "SCOPE_KIND_UNSUPPORTED", new Row(422, Set.of()),
        "ROOT_UNSENT", new Row(409, Set.of()),
        "ROOT_CLOSED", new Row(409, Set.of()),
        "CHILDREN_PRESENT", new Row(409, Set.of("children")));

    /**
     * The answers the service gives in another form than the table fixes, as
     * observed: each case by its code, its call and its surface, and the
     * difference. Findings, held so that none changes unseen.
     */
    static final List<String> OUTSIDE_THE_TABLE = outsideTheTable();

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
                + "nothing else, but where OUTSIDE_THE_TABLE writes the difference down")
            .containsExactlyInAnyOrderElementsOf(OUTSIDE_THE_TABLE);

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
            .containsExactlyInAnyOrder("ADDRESS_TRUNCATED", "VALUE_UNDECLARED",
                "PREDICATE_UNKNOWN", "ALREADY_EXISTS", "DRAW_EMPTY", "SELECTOR_WITHDRAWN",
                "ROOT_UNSENT", "ROOT_CLOSED", "CHILDREN_PRESENT", "UNEXPECTED_FAILURE");
        assertThat(Arrays.stream(RefusalCode.values()).map(Enum::name)
                .filter(code -> !shared.containsKey(code)))
            .as("every code of the service beyond the shared table is written in OWN")
            .containsExactlyInAnyOrderElementsOf(OWN.keySet());
    }

    // =======================================================================
    // The checks
    // =======================================================================

    /**
     * The two differences observed: a stale token is refused with the
     * situation of the object, {@code state} and {@code next}, beside the four
     * members of its row (DEC-0041); and a call whose right the caller lacks
     * is refused with {@code attempted} alone where it names an object, before
     * the object is read, where the row names {@code next}.
     */
    private static List<String> outsideTheTable() {
        List<String> outside = new ArrayList<>();
        for (String call : List.of("withdraw", "conclude")) {
            for (String surface : List.of("MCP", "REST")) {
                String at = "CONFLICT_TOKEN_STALE by " + call + " over " + surface;
                outside.add(at + ": carries state outside its row");
                outside.add(at + ": carries next outside its row");
            }
        }
        outside.add("ROLE_INSUFFICIENT by withdraw over MCP: carries no next");
        outside.add("ROLE_INSUFFICIENT by withdraw over REST: carries no next");
        return List.copyOf(outside);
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
            Matcher member = BACKTICKED.matcher(cells.get(3).split("[:(]", 2)[0]);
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
