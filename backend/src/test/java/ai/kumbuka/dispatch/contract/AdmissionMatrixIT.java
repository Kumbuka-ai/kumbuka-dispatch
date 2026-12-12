/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.contract;

import ai.kumbuka.dispatch.contract.CatalogueWire.Answer;
import ai.kumbuka.dispatch.contract.CatalogueWire.Caller;
import ai.kumbuka.dispatch.contract.CatalogueWire.Stage;
import ai.kumbuka.dispatch.surface.InstanceWire;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The acceptance of step 5 on the admission of the service: for every row of
 * the catalogue, thirty-nine calls, an admitted and a refused call are
 * recorded, on both surfaces, under every combination of the two realm roles
 * (ADR-0053, REA-0010 step 5).
 *
 * <p>The expectation comes from outside the service, from two written
 * sources. The right each call declares is the catalogue of the order,
 * written into {@code admission-matrix.tsv} in the test tree. The rights each
 * realm role stands for are those of the interim source of permissions
 * ({@code InterimRolePermissions}), written out here in {@link #GRANTED}: the
 * console's role stands for every right of the instance and of the
 * commission, the decision, the confirmation, the withdrawal, the tags, the
 * read of the text and the keeping of the versions of a selector (REA-0026
 * D29); the executor's for the execution, the tags, the read and the read of
 * its own text. The probing subjects are persons, whose token names them
 * human, so that {@code activate}, which a person makes, is admitted by its
 * right alone here; {@code EveryRefusalIT} refuses it to a technical
 * identity. A cell is admitted exactly where one of the
 * caller's roles stands for the call's right; it is refused otherwise, as
 * {@code ROLE_INSUFFICIENT} for a token that carries a role of this service,
 * and as {@code NOT_FOUND} for a token that carries none: such a caller sees
 * not even the scope, as {@code ListingAdmissionIT} holds for {@code query}.
 *
 * <p>Every cell is staged afresh through the calls and made with what its
 * proof asks -- the holder's receipt, the current conflict token, a payload
 * the call takes -- by {@link CatalogueWire.Stage#target}, so that the caller
 * decides and not the request: the caller commissions the task where it holds
 * the console's role and holds it where the call is a holder's and it holds
 * the executor's. Admitted means answered; the console's holder calls and the
 * executor's commissions are refused with the same arguments the other
 * admits.
 *
 * <p>Dropped with the old kernel, each with the cells of its table: the cells
 * of {@code recall}, which the catalogue no longer knows (T12 removed it, and
 * {@code ToolNameTest} holds the tool list to the catalogue), and the cells
 * that told a holder's call by another executor as {@code CLAIM_HELD} or
 * {@code CLAIM_ABSENT}: they concern the hold, not the admission. The cases
 * of {@link CatalogueRefusals} carry them -- {@code CLAIM_HELD} for a holder's
 * call and for {@code read_own_text} by an executor on a task another executor
 * holds, {@code CLAIM_ABSENT} for a holder's call on a task nobody holds and
 * after the lease lapsed -- and {@code
 * CodeTableIT#every_code_raised_answers_the_status_and_the_members_of_its_row}
 * and {@code EveryRefusalIT#every_refusal_names_the_call_the_reason_the_state_and_the_way_out}
 * make each of them on both surfaces and hold that it is refused with its
 * code. The old methods
 * {@code the_table_carries_every_call_of_the_surface_with_every_role_combination}
 * and {@code the_completeness_check_reports_a_missing_combination_and_a_foreign_call}
 * are rebuilt as {@link #the_catalogue_names_each_call_of_the_tool_list_once_with_one_right}
 * and its red state; {@code every_cell_is_admitted_or_refused_as_the_table_records_it}
 * as {@link #every_call_admits_the_roles_its_right_stands_for_and_refuses_the_others}.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class AdmissionMatrixIT {

    /** The catalogue: every call with its right, on the classpath. */
    private static final String CATALOGUE = "admission-matrix.tsv";

    /** A test copy of cells written wrong on purpose. */
    private static final String PLANTED = "admission-matrix-planted.tsv";

    private static final String ADMITTED = "admitted";
    private static final String ROLE_INSUFFICIENT = "ROLE_INSUFFICIENT";
    private static final String NOT_FOUND = "NOT_FOUND";

    private static final String TASK_EXECUTE = "task.execute";
    private static final String TASK_TAG = "task.tag";
    private static final String APPENDIX_ATTACH = "task.appendix-attach";
    private static final String INSTANCE_READ = "instance.read";
    private static final String READ_FREE_FIELDS = "instance.read-free-fields";

    /**
     * The rights each realm role stands for, written from the interim source
     * of permissions; a token with both roles holds the union, a token with
     * neither holds none.
     */
    static final Map<String, Set<String>> GRANTED = Map.of(
        "console", Set.of("instance.start", "instance.conclude", "instance.withdraw",
            "instance.refer", "task.commission", "task.decide", "task.confirm",
            "task.withdraw", TASK_TAG, APPENDIX_ATTACH, INSTANCE_READ, READ_FREE_FIELDS,
            "instance.read-text", "schema.manage"),
        "executor", Set.of(TASK_EXECUTE, TASK_TAG, APPENDIX_ATTACH, INSTANCE_READ,
            READ_FREE_FIELDS, "instance.read-text-own"));

    /** The four combinations of the two roles, by the names the tables use. */
    private static final Map<String, Caller> ROLES = roles();

    @Inject TestIdentityAssociation identity;

    private Stage stage;

    @BeforeEach
    void stage() {
        stage = new Stage(identity);
    }

    // =======================================================================
    // The catalogue
    // =======================================================================

    @Test
    void the_catalogue_names_each_call_of_the_tool_list_once_with_one_right() {
        Map<String, String> catalogue = catalogue();
        assertThat(catalogue).as("thirty-nine calls, each with one right").hasSize(39);
        assertThat(catalogue.keySet()).as("the catalogue of the order, in its order")
            .containsExactlyElementsOf(CatalogueWire.CALLS);
        assertThat(uncovered(catalogue, tools()))
            .as("every tool of the assistant surface stands in the catalogue, and the catalogue "
                + "names no call beside them")
            .isEmpty();
        assertThat(catalogue.values()).as("every right is one the interim source grants a role")
            .allSatisfy(right -> assertThat(GRANTED.values().stream()
                .anyMatch(granted -> granted.contains(right))).as(right).isTrue());
    }

    /** The red state of the check of the catalogue, observed on every build. */
    @Test
    void the_check_of_the_catalogue_reports_a_missing_call_and_a_foreign_one() {
        Map<String, String> planted = new LinkedHashMap<>(catalogue());
        planted.remove("claim");
        planted.put("invented", "task.commission");
        assertThat(uncovered(planted, tools()))
            .as("RED STATE, observed: a tool the catalogue misses, and a call it names that "
                + "the surface does not carry, are reported")
            .containsExactly("claim: a tool without a row", "invented: no tool of the surface");
    }

    // =======================================================================
    // The service admits and refuses each call as its right says
    // =======================================================================

    @Test
    void every_call_admits_the_roles_its_right_stands_for_and_refuses_the_others() {
        List<String> offences = new ArrayList<>();
        Map<String, List<String>> recorded = new LinkedHashMap<>();
        catalogue().forEach((call, right) -> {
            for (Map.Entry<String, Caller> roles : ROLES.entrySet()) {
                String expected = expected(right, roles.getValue());
                for (boolean rest : new boolean[] {false, true}) {
                    String observed = observe(call, roles.getValue(), rest);
                    recorded.computeIfAbsent(call, c -> new ArrayList<>()).add(observed);
                    if (!observed.equals(expected)) {
                        offences.add(cell(call, roles.getKey(), rest) + ": expected " + expected
                            + ", observed " + observed);
                    }
                }
            }
        });
        assertThat(offences)
            .as("each call is admitted where one of the caller's roles stands for its right, and "
                + "refused otherwise")
            .isEmpty();
        assertThat(recorded).as("every row of the catalogue was made").hasSize(39);
        assertThat(recorded.values())
            .as("for each row an admitted and a refused call are recorded")
            .allSatisfy(outcomes -> assertThat(outcomes).contains(ADMITTED)
                .anyMatch(outcome -> !ADMITTED.equals(outcome)));
    }

    /** The red state of the comparison, observed on every build against the service. */
    @Test
    void the_comparison_reports_each_cell_the_service_decides_otherwise() {
        List<String> offences = new ArrayList<>();
        for (String[] row : rows(PLANTED, 3)) {
            String observed = observe(row[0], ROLES.get(row[1]), false);
            if (!observed.equals(row[2])) {
                offences.add(cell(row[0], row[1], false) + ": expected " + row[2]
                    + ", observed " + observed);
            }
        }
        assertThat(offences)
            .as("RED STATE, observed: in a test copy of the expectation, a cell written "
                + "admitted that the service refuses, and a cell written with another code than "
                + "the service answers, are reported; the cell written right beside them is not")
            .containsExactly(
                "claim | console | MCP: expected admitted, observed ROLE_INSUFFICIENT",
                "read_text | executor | MCP: expected NOT_FOUND, observed ROLE_INSUFFICIENT");
    }

    // =======================================================================
    // The checks
    // =======================================================================

    /** The outcome a call of the right given has for the caller given. */
    static String expected(String right, Caller caller) {
        if (!caller.console() && !caller.executor()) {
            return NOT_FOUND;
        }
        boolean granted = caller.console() && GRANTED.get("console").contains(right)
            || caller.executor() && GRANTED.get("executor").contains(right);
        return granted ? ADMITTED : ROLE_INSUFFICIENT;
    }

    /**
     * Every tool without a row of the catalogue, and every row naming a call
     * the surface does not carry; empty where the two are the same set.
     */
    static List<String> uncovered(Map<String, String> catalogue, List<String> tools) {
        List<String> found = new ArrayList<>();
        for (String tool : tools) {
            if (!catalogue.containsKey(tool)) {
                found.add(tool + ": a tool without a row");
            }
        }
        for (String call : catalogue.keySet()) {
            if (!tools.contains(call)) {
                found.add(call + ": no tool of the surface");
            }
        }
        return found;
    }

    /** The tools of the assistant surface, by their names without the prefix. */
    private static List<String> tools() {
        return InstanceWire.rpc("tools/list", Map.of()).jsonPath()
            .getList("result.tools.name", String.class).stream()
            .map(name -> name.substring(CatalogueWire.PREFIX.length()))
            .toList();
    }

    /** The catalogue as the test tree writes it, every call with its right. */
    static Map<String, String> catalogue() {
        Map<String, String> catalogue = new LinkedHashMap<>();
        for (String[] row : rows(CATALOGUE, 2)) {
            assertThat(catalogue).as("every call stands once: %s", row[0])
                .doesNotContainKey(row[0]);
            catalogue.put(row[0], row[1]);
        }
        return catalogue;
    }

    /** The rows of a table on the classpath, each of the cells given. */
    private static List<String[]> rows(String resource, int cells) {
        List<String[]> rows = new ArrayList<>();
        try (InputStream in = AdmissionMatrixIT.class.getClassLoader()
                .getResourceAsStream(resource)) {
            assertThat(in).as("%s must be on the classpath", resource).isNotNull();
            for (String line : new String(in.readAllBytes(), StandardCharsets.UTF_8).lines()
                    .toList()) {
                if (line.isBlank() || line.startsWith("#") || line.startsWith("call\t")) {
                    continue;
                }
                String[] row = line.split("\t", -1);
                assertThat(row).as("a row of %s carries %d cells: '%s'", resource, cells, line)
                    .hasSize(cells);
                rows.add(row);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        assertThat(rows).as("an empty table would pass every comparison").isNotEmpty();
        return rows;
    }

    // =======================================================================
    // One cell, staged and made
    // =======================================================================

    /** The call staged for the caller and made by it: admitted, or the code of its refusal. */
    private String observe(String call, Caller caller, boolean rest) {
        Answer answer = CatalogueWire.made(CatalogueWire.call(call, stage.target(call, caller)),
            rest);
        if (answer.admitted()) {
            return ADMITTED;
        }
        return answer.reason() + (ROLE_INSUFFICIENT.equals(answer.reason())
            || NOT_FOUND.equals(answer.reason()) ? "" : " " + answer.describe());
    }

    private static String cell(String call, String roles, boolean rest) {
        return String.join(" | ", call, roles, rest ? "REST" : "MCP");
    }

    private static Map<String, Caller> roles() {
        Map<String, Caller> roles = new LinkedHashMap<>();
        roles.put("console", Caller.CONSOLE);
        roles.put("executor", Caller.EXECUTOR);
        roles.put("both", Caller.BOTH);
        roles.put("none", Caller.NONE);
        return roles;
    }
}
