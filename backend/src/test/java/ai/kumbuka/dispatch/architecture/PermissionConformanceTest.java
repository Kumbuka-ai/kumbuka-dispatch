/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.architecture;

import ai.kumbuka.dispatch.adapter.payload.DeclaredCalls;
import ai.kumbuka.dispatch.domain.DispatchPermission;
import ai.kumbuka.dispatch.surface.ProcessVerb;
import io.quarkus.security.PermissionsAllowed;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every declared call names the one permission it checks, and every method of
 * an adapter that makes a declared call checks it with {@code
 * @PermissionsAllowed} (concept roles and permissions, R20; DEC-0052).
 *
 * <p>The expectation is {@link #CATALOGUE}: the permission of each of the
 * thirty-seven calls of the catalogue of REA-0010 and of the two calls of the
 * path for versions of REA-0026 (D28, D29), written here call by call
 * and never read from the declaration or from the adapters. A call declares
 * exactly one permission and checks nothing else about its caller (ADR-0053,
 * D40), so a row names one permission and a call naming more than one is
 * reported. Three statements are held against it:
 *
 * <ol>
 *   <li>every call the declaration carries names exactly the permission of
 *       its row, and no call names none;</li>
 *   <li>the class both adapters make their calls through has one method per
 *       call, it carries {@code @PermissionsAllowed} with exactly the
 *       permission of the call's row, and no public method of it makes a call
 *       without the annotation;</li>
 *   <li>no other class of an adapter makes a prepared call, so no call reaches
 *       the verb surface past the methods that check it.</li>
 * </ol>
 *
 * <p>This holds the call to its permission and nothing beyond. Which roles
 * grant which permission comes, until step S6 of REA-0013, from the interim
 * source of the service, and is not this test's to hold.
 */
class PermissionConformanceTest {

    private static final String PREFIX = "dispatch.";
    private static final String COMMISSION = PREFIX + "task.commission";
    private static final String EXECUTE = PREFIX + "task.execute";
    private static final String CONFIRM = PREFIX + "task.confirm";
    private static final String TAG = PREFIX + "task.tag";
    private static final String READ = PREFIX + "instance.read";
    private static final String READ_TEXT = PREFIX + "instance.read-text";
    private static final String REFER = PREFIX + "instance.refer";

    /** The permission of each call, as the catalogues of REA-0010 and REA-0026 assign it. */
    static final Map<String, String> CATALOGUE = catalogue();

    /** The class whose methods make the declared calls, for both adapters. */
    static final List<Class<?>> GATES = List.of(DeclaredCalls.class);

    /** A prepared call being made: the one way a call reaches the verb surface. */
    private static final Pattern MAKES_A_CALL = Pattern.compile("\\.make\\s*\\(");

    private static Map<String, String> catalogue() {
        Map<String, String> rows = new LinkedHashMap<>();
        rows.put("send", COMMISSION);
        rows.put("claim", EXECUTE);
        for (String call : List.of("release", "defer", "renew", "ask", "hold", "resume",
                "deliver", "fail")) {
            rows.put(call, EXECUTE);
        }
        rows.put("answer", PREFIX + "task.decide");
        rows.put("rework", CONFIRM);
        rows.put("accept", CONFIRM);
        rows.put("reject", EXECUTE);
        rows.put("withdraw", PREFIX + "task.withdraw");
        rows.put("start", PREFIX + "instance.start");
        rows.put("conclude", PREFIX + "instance.conclude");
        rows.put("instance_withdraw", PREFIX + "instance.withdraw");
        rows.put("reference_attach", REFER);
        rows.put("reference_detach", REFER);
        for (String call : List.of("create", "update", "delete", "annotate", "relate",
                "unrelate")) {
            rows.put(call, COMMISSION);
        }
        rows.put("tag_attach", TAG);
        rows.put("tag_detach", TAG);
        for (String call : List.of("read", "query", "read_trace", "read_definition")) {
            rows.put(call, READ);
        }
        rows.put("read_free_fields", PREFIX + "instance.read-free-fields");
        rows.put("read_text", READ_TEXT);
        rows.put("read_own_text", PREFIX + "instance.read-text-own");
        rows.put("appendix_attach", PREFIX + "task.appendix-attach");
        rows.put("read_appendices", READ_TEXT);
        rows.put("define", PREFIX + "schema.manage");
        rows.put("activate", PREFIX + "schema.manage");
        return Map.copyOf(rows);
    }

    @Test
    void the_catalogue_has_a_row_for_each_of_its_thirty_nine_calls() {
        assertThat(CATALOGUE).as("the catalogue of REA-0010 names thirty-seven calls, and "
                + "REA-0026 adds define and activate")
            .hasSize(39);
    }

    @Test
    void every_declared_call_names_the_permission_of_its_row() {
        assertThat(declarationOffences(declared(), CATALOGUE))
            .as("a call checks the one permission the catalogue assigns it, and nothing else "
                + "about its caller (ADR-0053). Name it in ProcessVerb, or change the "
                + "catalogue through the order that changes it")
            .isEmpty();
    }

    @Test
    void every_method_of_an_adapter_that_makes_a_call_checks_its_permission() {
        List<String> offences = new ArrayList<>();
        for (Class<?> gate : GATES) {
            offences.addAll(gateOffences(gate, CATALOGUE));
        }
        assertThat(offences)
            .as("both adapters make a declared call in one method of its own, and the method "
                + "carries @PermissionsAllowed with exactly the permission of the call")
            .isEmpty();
    }

    @Test
    void no_class_of_an_adapter_but_the_gates_makes_a_call() {
        assertThat(callsPastTheGates(adapterSources()))
            .as("a prepared call is made in the methods that check its permission and "
                + "nowhere else: a second place that makes one is a way past the check")
            .isEmpty();
    }

    /**
     * The red state of the first statement, observed on every build: a planted
     * declaration wrong in every way the statement exists for.
     */
    @Test
    void the_declaration_check_reports_each_offence_it_exists_for() {
        Map<String, List<String>> planted = new LinkedHashMap<>();
        planted.put("send", List.of(COMMISSION));
        planted.put("claim", List.of());
        planted.put("read", List.of(READ, READ_TEXT));
        planted.put("relate", List.of(TAG));
        planted.put("stray", List.of(TAG));

        assertThat(declarationOffences(planted, plantedRows()))
            .as("RED STATE, observed: a call that names no permission, one that names two, "
                + "one that names another, one the catalogue has no row for, and one the "
                + "declaration lacks, are each reported")
            .containsExactlyInAnyOrder(
                "claim names no permission",
                "read names more than one permission: [" + READ + ", " + PREFIX
                    + "instance.read-text]",
                "relate names [" + TAG + "]; its row names " + COMMISSION,
                "stray is declared and has no row in the catalogue",
                "query has a row in the catalogue and is not declared");
    }

    /**
     * The red state of the second statement, observed on every build: a
     * planted adapter wrong in every way the statement exists for.
     */
    @Test
    void the_gate_check_reports_each_offence_it_exists_for() {
        assertThat(gateOffences(PlantedCalls.class, plantedRows()))
            .as("RED STATE, observed: a method making a call without @PermissionsAllowed, one "
                + "checking another permission than its call's, one checking two, a public "
                + "method that is no call, and a call without a method, are each reported")
            .containsExactlyInAnyOrder(
                "PlantedCalls.send makes a call without @PermissionsAllowed",
                "PlantedCalls.claim checks [" + COMMISSION + "]; its call names " + EXECUTE,
                "PlantedCalls.read checks more than one permission: [" + READ + ", " + PREFIX
                    + "instance.read-text]",
                "PlantedCalls.sneak makes a call without @PermissionsAllowed",
                "PlantedCalls has no method for query",
                "PlantedCalls has no method for relate");
    }

    /**
     * The red state of the third statement, observed on every build: a
     * resource that makes a prepared call itself.
     */
    @Test
    void the_source_check_reports_a_call_past_the_gates() {
        Map<String, String> sources = new LinkedHashMap<>();
        sources.put("adapter.payload.DeclaredCalls", "Outcome send(Prepared call) { "
            + "return call.make(verbs); }");
        sources.put("adapter.rest.TaskResource", "Response route() { "
            + "return respond(prepared.make(verbs)); }");
        sources.put("surface.VerbSurface", "void act() { tasks.make(it); }");
        assertThat(callsPastTheGates(sources))
            .as("RED STATE, observed: a resource that makes a prepared call itself is reported, "
                + "the gate beside it and a class outside the adapters are not")
            .containsExactly("adapter.rest.TaskResource makes a call past the gates");
    }

    // -----------------------------------------------------------------------

    /** The rows the planted declaration and adapter are held against. */
    private static Map<String, String> plantedRows() {
        Map<String, String> rows = new LinkedHashMap<>();
        rows.put("send", COMMISSION);
        rows.put("claim", EXECUTE);
        rows.put("read", READ);
        rows.put("query", READ);
        rows.put("relate", COMMISSION);
        return rows;
    }

    /** The call names and their permissions, as the declaration carries them. */
    private static Map<String, List<String>> declared() {
        Map<String, List<String>> calls = new LinkedHashMap<>();
        for (ProcessVerb call : ProcessVerb.values()) {
            calls.put(call.verb(), call.permissions().stream()
                .map(DispatchPermission::wireName).toList());
        }
        return calls;
    }

    static List<String> declarationOffences(Map<String, List<String>> declared,
                                            Map<String, String> rows) {
        List<String> offences = new ArrayList<>();
        declared.forEach((call, permissions) -> {
            String row = rows.get(call);
            if (row == null) {
                offences.add(call + " is declared and has no row in the catalogue");
            } else if (permissions.isEmpty()) {
                offences.add(call + " names no permission");
            } else if (permissions.size() > 1) {
                offences.add(call + " names more than one permission: " + sorted(permissions));
            } else if (!permissions.get(0).equals(row)) {
                offences.add(call + " names " + permissions + "; its row names " + row);
            }
        });
        rows.keySet().stream().filter(call -> !declared.containsKey(call))
            .forEach(call -> offences.add(call + " has a row in the catalogue and is not "
                + "declared"));
        return offences;
    }

    static List<String> gateOffences(Class<?> gate, Map<String, String> rows) {
        List<String> offences = new ArrayList<>();
        Map<String, Method> methods = new LinkedHashMap<>();
        for (Method method : gate.getDeclaredMethods()) {
            if (Modifier.isPublic(method.getModifiers()) && !method.isSynthetic()
                    && !method.isBridge()) {
                methods.put(method.getName(), method);
            }
        }
        methods.values().stream()
            .filter(method -> method.getAnnotation(PermissionsAllowed.class) == null)
            .map(method -> gate.getSimpleName() + "." + method.getName()
                + " makes a call without @PermissionsAllowed")
            .forEach(offences::add);
        rows.forEach((call, row) -> {
            Method method = methods.get(methodNameOf(call));
            if (method == null) {
                offences.add(gate.getSimpleName() + " has no method for " + call);
                return;
            }
            PermissionsAllowed allowed = method.getAnnotation(PermissionsAllowed.class);
            if (allowed == null) {
                return;
            }
            List<String> checked = Arrays.asList(allowed.value());
            String name = gate.getSimpleName() + "." + method.getName();
            if (checked.size() > 1) {
                offences.add(name + " checks more than one permission: " + sorted(checked));
            } else if (!checked.get(0).equals(row)) {
                offences.add(name + " checks " + checked + "; its call names " + row);
            }
        });
        return offences;
    }

    static List<String> callsPastTheGates(Map<String, String> sources) {
        Set<String> gates = new TreeSet<>();
        GATES.forEach(gate -> gates.add(gate.getName().substring(SourceTree.BASE.length() + 1)));
        List<String> offences = new ArrayList<>();
        sources.forEach((name, code) -> {
            if (name.startsWith("adapter.") && !gates.contains(name)
                    && MAKES_A_CALL.matcher(code).find()) {
                offences.add(name + " makes a call past the gates");
            }
        });
        return offences;
    }

    /** Every main source of the service, by its name below the service root, as code. */
    private static Map<String, String> adapterSources() {
        Path root = SourceTree.root("main");
        Map<String, String> sources = new LinkedHashMap<>();
        for (Path file : SourceTree.files(root)) {
            sources.put(SourceTree.fqcn(root, file).substring(SourceTree.BASE.length() + 1),
                SourceTree.code(file));
        }
        assertThat(sources).as("the gates must be found, or the check walks the wrong tree")
            .containsKeys("adapter.payload.DeclaredCalls");
        return sources;
    }

    /** The method a call is made in: its name in lower camel case. */
    private static String methodNameOf(String call) {
        StringBuilder name = new StringBuilder();
        boolean upper = false;
        for (char c : call.toCharArray()) {
            if (c == '_') {
                upper = true;
            } else {
                name.append(upper ? Character.toUpperCase(c) : c);
                upper = false;
            }
        }
        return name.toString();
    }

    private static List<String> sorted(List<String> names) {
        return List.copyOf(new TreeSet<>(names));
    }

    /** An adapter wrong in every way the second statement exists for. */
    static final class PlantedCalls {

        public Object send(Object call) {
            return call;
        }

        @PermissionsAllowed("dispatch.task.commission")
        public Object claim(Object call) {
            return call;
        }

        @PermissionsAllowed({"dispatch.instance.read", "dispatch.instance.read-text"})
        public Object read(Object call) {
            return call;
        }

        public Object sneak(Object call) {
            return call;
        }
    }
}
