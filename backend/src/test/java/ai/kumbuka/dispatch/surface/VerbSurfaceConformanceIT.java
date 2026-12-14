/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import ai.kumbuka.dispatch.adapter.mcp.McpTools;
import ai.kumbuka.dispatch.adapter.payload.SchemaPayload;
import ai.kumbuka.dispatch.adapter.payload.ToolPayload;
import ai.kumbuka.dispatch.adapter.rest.CustomMethod;
import ai.kumbuka.dispatch.contract.TargetSurface;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import jakarta.ws.rs.HttpMethod;
import jakarta.ws.rs.Path;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The REST surface against its specification, and the two statements of the
 * surface against each other.
 *
 * <p>Three questions, each with its own source of truth. Whether the
 * framework registered exactly the declared bindings is read from the
 * annotations against the bindings and extensions of {@code verb-surface.tsv}.
 * Whether the routes of {@link CustomMethod}, written by hand, are exactly the
 * calls of the declaration -- one route per call, no route without a call --
 * is the test that holds the two statements together while REST is not
 * generated. And whether those routes take the outward forms the
 * specification writes is read against {@link #FORMS}, the thirty-nine calls
 * of the catalogue of REA-0010 each with its method and its path, written here
 * by hand from the catalogue and from the path form of the service contract
 * (C3.1): {@code /api/{scope}/{selector}} for a collection, {@code
 * /api/{scope}/{selector}/{id}} for an instance or a task, and a call that is
 * not the plain read, write or delete of what its path names in colon
 * notation after the last segment.
 *
 * <p>The forms are read from {@link #FORMS}, and {@code verb-surface.tsv} for
 * its bindings and extensions alone: its rows {@code call} name the same
 * thirty-nine calls, written by hand for the readers of the file, and one
 * written list per probe is enough.
 *
 * <p>The assistant surface carries the same calls under the prefix {@code
 * dispatch_}, each with an argument schema closed at every level the
 * declaration declares; the arguments whose members no declaration of the
 * service names -- free fields, values and filters of control fields by the
 * names a version declares -- stand in {@link #DOCUMENTS}.
 *
 * <p>Red probes, observed: a route in {@link CustomMethod} for a name the
 * declaration does not carry, and a declared call whose route was removed,
 * each turn {@link #every_declared_call_has_exactly_one_route_and_no_route_stands_without_one}
 * red.
 */
// The texts a call answers with come from the message bundles, which the
// running application builds: this test runs with it.
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class VerbSurfaceConformanceIT {

    @Inject DefinitionMembers added;

    /** Where the build puts the application's classes, relative to the module. */
    private static final String CLASS_ROOT = "target/classes";

    /** The application's package, as a path under the class root. */
    private static final String PACKAGE_ROOT = "ai/kumbuka/dispatch";

    /** A path template with a regex, {@code {id: [0-9.]+}}, reduced to {@code {id}}. */
    private static final Pattern TEMPLATE = Pattern.compile("\\{(\\w+)\\s*:[^{}]*}");

    /** Fewer routes than this means the probe is walking the wrong tree. */
    private static final int MINIMUM_ROUTES = 8;

    private static final String COLLECTION = "/api/{scope}/{selector}";
    private static final String ITEM = COLLECTION + "/{id}";
    private static final String GET = "GET ";
    private static final String POST = "POST ";

    /**
     * The outward form of every call of the catalogue, method and path, as the
     * specification writes it. Literal; see the class note.
     */
    static final Map<String, String> FORMS = forms();

    /**
     * The arguments whose members no declaration of the service names, each
     * an object open by its nature: the free fields of a draft and of a
     * delivery, the caller's own document (D15); the values of the control
     * fields a start and a delivery write, by the names their version
     * declares (D18); and the filters of {@code query} by control field, by
     * the same names (D40, D41).
     */
    static final List<String> DOCUMENTS = List.of("dispatch_start.fields.values",
        "dispatch_create.fields.free_fields", "dispatch_update.fields.free_fields",
        "dispatch_deliver.fields.values", "dispatch_deliver.fields.free_fields",
        "dispatch_query.fields");

    private static Map<String, String> forms() {
        Map<String, String> forms = new LinkedHashMap<>();
        forms.put("read_definition", GET + COLLECTION + ":read_definition");
        forms.put("query", GET + COLLECTION);
        forms.put("start", POST + COLLECTION + ":start");
        forms.put("define", POST + COLLECTION + ":define");
        forms.put("activate", POST + COLLECTION + ":activate");
        forms.put("create", POST + COLLECTION);
        for (String act : List.of("conclude", "instance_withdraw", "reference_attach",
                "reference_detach", "send", "claim", "renew", "release", "defer", "hold",
                "resume", "fail", "reject", "withdraw", "ask", "answer", "deliver", "rework",
                "accept", "annotate", "relate", "unrelate", "tag_attach", "tag_detach",
                "appendix_attach")) {
            forms.put(act, POST + ITEM + ":" + act);
        }
        forms.put("update", "PATCH " + ITEM);
        forms.put("delete", "DELETE " + ITEM);
        forms.put("read", GET + ITEM);
        for (String read : List.of("read_text", "read_own_text", "read_free_fields",
                "read_trace", "read_appendices")) {
            forms.put(read, GET + ITEM + ":" + read);
        }
        return Map.copyOf(forms);
    }

    // =======================================================================
    // Closure and coverage, on the bindings
    // =======================================================================

    @Test
    void no_route_exists_outside_the_declared_bindings() {
        Set<String> declared = VerbSurfaceSpecification.routesOf("binding", "extension");
        List<String> undeclared = builtRoutes().stream()
            .filter(route -> !declared.contains(route))
            .toList();

        assertThat(undeclared)
            .as("a route nobody wrote into the specification is a violation and not a "
                + "feature. State changes come from a call, without exception")
            .isEmpty();
    }

    @Test
    void every_declared_binding_is_registered() {
        Set<String> built = builtRoutes();
        List<String> missing = VerbSurfaceSpecification.routesOf("binding", "extension").stream()
            .filter(route -> !built.contains(route))
            .toList();

        assertThat(missing)
            .as("a binding the specification declares and the framework never registered "
                + "is a form nothing can reach")
            .isEmpty();
    }

    @Test
    void the_probe_walked_a_tree_that_has_routes_in_it() {
        assertThat(builtRoutes())
            .as("a probe that finds no routes passes closure while measuring nothing")
            .hasSizeGreaterThanOrEqualTo(MINIMUM_ROUTES);
    }

    // =======================================================================
    // The two statements of the surface
    // =======================================================================

    @Test
    void every_declared_call_has_exactly_one_route_and_no_route_stands_without_one() {
        List<String> declared = ProcessVerb.names(Surface.REST);
        Map<String, Long> routed = Arrays.stream(CustomMethod.values())
            .map(CustomMethod::call)
            .collect(Collectors.groupingBy(Function.identity(), Collectors.counting()));

        assertThat(declared.stream().filter(call -> routed.getOrDefault(call, 0L) != 1L)
                .toList())
            .as("every call of the declaration has exactly one route. A call with none is "
                + "a call no REST caller can make; one with two is a call answered in two "
                + "places that will drift")
            .isEmpty();
        assertThat(routed.keySet().stream().filter(call -> !declared.contains(call)).toList())
            .as("and no route stands without a declared call: a route for a name the "
                + "declaration does not carry is a second surface nobody checks")
            .isEmpty();
    }

    @Test
    void the_routes_take_the_forms_the_specification_writes() {
        assertThat(Arrays.stream(CustomMethod.values())
                .collect(Collectors.toMap(CustomMethod::call, VerbSurfaceConformanceIT::form)))
            .as("the outward form of every call, method and path, as the specification "
                + "writes it by hand")
            .isEqualTo(FORMS);
        assertThat(FORMS.keySet())
            .as("and the specification names the thirty-nine calls of the catalogues of "
                + "REA-0010 and REA-0026")
            .containsExactlyInAnyOrderElementsOf(TargetSurface.REST);
    }

    @Test
    void the_verb_is_split_off_the_end_and_not_off_the_front() {
        String[] split = CustomMethod.split("a:b/164.1:send");
        assertThat(split[0]).isEqualTo("a:b/164.1");
        assertThat(split[1]).isEqualTo("send");
        assertThat(CustomMethod.split("164.1")[1])
            .as("a plain address is not a malformed verb, and the two must not be answered "
                + "the same way")
            .isNull();
    }

    // =======================================================================
    // The MCP projection
    // =======================================================================

    @Test
    void every_mcp_tool_is_a_declared_call_under_the_prefix() {
        assertThat(McpTools.declared(added).stream().map(ToolPayload::name).toList())
            .as("the assistant surface carries the same calls under the same names, each "
                + "prefixed dispatch_ because a tool list is flat and shared with other "
                + "services' tools")
            .containsExactlyInAnyOrderElementsOf(TargetSurface.MCP);
    }

    @Test
    void every_mcp_tool_declares_an_argument_schema_closed_at_every_level() {
        List<String> open = new ArrayList<>();
        List<String> documents = new ArrayList<>();
        for (ToolPayload tool : McpTools.declared(added)) {
            walk(tool.name(), tool.inputSchema(), open, documents);
        }
        assertThat(open)
            .as("an argument the surface does not know is one a caller believes in. Every "
                + "level of every schema the declaration declares closes "
                + "additionalProperties -- the call, its fields and the elements of a list "
                + "of objects; one level of closure is as much use as none, because nothing "
                + "looks inside the other")
            .isEmpty();
        assertThat(documents)
            .as("and an object whose members no declaration of the service names is one of "
                + "the documents written down, and each of them is one")
            .containsExactlyInAnyOrderElementsOf(DOCUMENTS);
    }

    /** Every object of a schema, by its path: closed where it declares members, else a document. */
    private static void walk(String path, SchemaPayload schema, List<String> open,
                             List<String> documents) {
        if (schema.items() != null) {
            walk(path + "[]", schema.items(), open, documents);
        }
        if (!"object".equals(schema.type())) {
            return;
        }
        Map<String, SchemaPayload> properties = schema.properties();
        if (properties == null) {
            documents.add(path);
            return;
        }
        if (!Boolean.FALSE.equals(schema.additionalProperties())) {
            open.add(path);
        }
        properties.forEach((name, member) -> walk(path + "." + name, member, open, documents));
    }

    /** The outward form of a route: its method and its path, the call in colon notation. */
    private static String form(CustomMethod route) {
        String path = route.depth() == CustomMethod.Depth.COLLECTION ? COLLECTION : ITEM;
        return route.method() + " " + path + (route.custom() ? ":" + route.call() : "");
    }

    // =======================================================================
    // What was built
    // =======================================================================

    /** Every JAX-RS route in this application, as {@code METHOD path}. */
    private static Set<String> builtRoutes() {
        Set<String> routes = new LinkedHashSet<>();

        for (Class<?> type : applicationClasses()) {
            Path onClass = type.getAnnotation(Path.class);
            if (onClass == null) {
                continue;
            }
            for (Method method : type.getDeclaredMethods()) {
                String verb = httpMethodOf(method);
                if (verb != null) {
                    Path onMethod = method.getAnnotation(Path.class);
                    routes.add(verb + " " + normalise(onClass.value(),
                        onMethod == null ? "" : onMethod.value()));
                }
            }
        }
        return routes;
    }

    /**
     * The HTTP method a resource method answers, or null if it answers none.
     *
     * <p>Read through {@link HttpMethod} rather than by listing {@code @GET},
     * {@code @POST} and the rest: a meta-annotation is how JAX-RS itself
     * decides, and a hand-written list would miss a custom method the day
     * somebody adds one — which is exactly the day closure needs to notice.
     */
    private static String httpMethodOf(Method method) {
        for (Annotation annotation : method.getAnnotations()) {
            HttpMethod http = annotation.annotationType().getAnnotation(HttpMethod.class);
            if (http != null) {
                return http.value();
            }
        }
        return null;
    }

    /** Joins a class path and a method path, and reduces a template to its name. */
    private static String normalise(String onClass, String onMethod) {
        String joined = (onClass + "/" + onMethod).replaceAll("/{2,}", "/");
        if (joined.length() > 1 && joined.endsWith("/")) {
            joined = joined.substring(0, joined.length() - 1);
        }
        if (!joined.startsWith("/")) {
            joined = "/" + joined;
        }
        return TEMPLATE.matcher(joined).replaceAll("{$1}");
    }

    /** Every class of this application, loaded from where the build put them. */
    private static List<Class<?>> applicationClasses() {
        java.nio.file.Path root = Paths.get(CLASS_ROOT, PACKAGE_ROOT);
        assertThat(root)
            .as("the probe reads the built classes, so the build must have produced them")
            .exists();

        try (Stream<java.nio.file.Path> tree = Files.walk(root)) {
            List<Class<?>> classes = new ArrayList<>();
            for (java.nio.file.Path file : tree.filter(p -> p.toString().endsWith(".class"))
                    .toList()) {
                String name = Paths.get(CLASS_ROOT).relativize(file).toString()
                    .replace(".class", "")
                    .replace(java.io.File.separatorChar, '.');
                classes.add(Class.forName(name, false,
                    VerbSurfaceConformanceIT.class.getClassLoader()));
            }
            return classes;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException("a built class could not be loaded", e);
        }
    }

}
