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
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;

/**
 * The five reads made on the wire as a caller makes them, and what the
 * integration tests of the reads plant for them: what those tests share,
 * beside {@link InstanceWire} and {@link TaskWire}, whose calls and reads of
 * the store it builds on.
 *
 * <p>Every expectation stays with the test that uses this: the version is
 * planted here row by row, the calls are made by their names on the wire as
 * the current test identity, and nothing here reads the answer of a read for
 * a test.
 */
public final class ReadWire {

    public static final String READ = "dispatch_read";
    public static final String READ_TEXT = "dispatch_read_text";
    public static final String READ_OWN_TEXT = "dispatch_read_own_text";
    public static final String READ_FREE_FIELDS = "dispatch_read_free_fields";
    public static final String READ_TRACE = "dispatch_read_trace";

    /** The outcome label of the activity review, and of the version. */
    public static final String LABEL = "approved";

    private static final String PREFIX = "dispatch_";

    private ReadWire() {
    }

    /**
     * Grants the directory read and registers the identities of {@link
     * SurfaceFixture} as active members of the tenant: the reads tell the
     * holder from another executor, so they need more than the one probing
     * member of the substrate.
     *
     * <p>Not {@link SurfaceFixture#stage}: that also plants a withdrawn
     * selector in a column the store of V1 to V6 does not have, and the reads
     * plant their own selectors.
     */
    public static void stage() {
        PlatformFixture.grantDirectoryAccess();
        for (String subject : new String[] {SurfaceFixture.CONSOLE,
            SurfaceFixture.OTHER_CONSOLE, SurfaceFixture.EXECUTOR,
            SurfaceFixture.OTHER_EXECUTOR, SurfaceFixture.BOTH}) {
            PlatformFixture.run(
                "SELECT set_config('app.tenant_id', '"
                    + SubstrateDatabaseResource.TENANT_ID + "', false)",
                "INSERT INTO public.user_account (tenant_id, subject) SELECT '"
                    + SubstrateDatabaseResource.TENANT_ID + "', '" + subject + "' "
                    + "WHERE NOT EXISTS (SELECT 1 FROM public.user_account WHERE subject = '"
                    + subject + "')",
                "RESET app.tenant_id");
        }
    }

    /**
     * A selector with an active seeded version: a start contract of the
     * optional number {@code amount} and the optional choice {@code priority}
     * of the values low and high; the activity {@code review}, which may ask,
     * with the label {@link #LABEL} and a result contract of the same two
     * optional fields; and the label {@link #LABEL} of the version.
     */
    public static String plant(String prefix) {
        DefinitionFixture plant = new DefinitionFixture(InstanceWire.TENANT, InstanceWire.SCOPE);
        String name = prefix + "-" + InstanceWire.suffix();
        long version = plant.version(plant.selector(name), 1, "active", true, false, false);
        long levels = plant.enumeration(version, "level", List.of("low", "high"));
        long amount = plant.field(version, "amount", "number", null);
        long priority = plant.field(version, "priority", "choice", levels);
        plant.startField(version, amount, false);
        plant.startField(version, priority, false);
        long review = plant.activity(version, "review", false, false, false, "text", true);
        plant.activityLabel(review, LABEL, 1);
        plant.versionLabel(version, LABEL, 1);
        plant.resultField(version, review, amount, false);
        plant.resultField(version, review, priority, false);
        return name;
    }

    /** Starts an instance of the selector with the fields given; answers the start's answer. */
    public static Map<String, Object> started(String selector, Map<String, Object> fields) {
        return InstanceWire.answer(InstanceWire.mcp(PREFIX + "start",
            InstanceWire.startArguments(selector, fields)));
    }

    /**
     * A task of the activity review in the instance given, created with the
     * fields given beside its activity and sent; answers the send's answer.
     */
    public static Map<String, Object> sent(String selector, String instance,
                                           Map<String, Object> fields) {
        return InstanceWire.answer(InstanceWire.mcp(TaskWire.SEND,
            TaskWire.on(drafted(selector, instance, fields), Map.of())));
    }

    /** A task of the activity review in the instance given, created as a draft; answers it. */
    public static Map<String, Object> drafted(String selector, String instance,
                                              Map<String, Object> fields) {
        Map<String, Object> drafting = new LinkedHashMap<>(fields);
        drafting.putIfAbsent("activity", "review");
        return InstanceWire.answer(InstanceWire.mcp(TaskWire.CREATE,
            TaskWire.create(selector, instance, drafting)));
    }

    /** One call of a task on the assistant surface, answered; its address and token from the answer given. */
    public static Map<String, Object> on(String tool, Map<String, Object> answer,
                                         Map<String, Object> rest) {
        return InstanceWire.answer(InstanceWire.mcp(tool, TaskWire.on(answer, rest)));
    }

    /** {@code dispatch_read} of an object, answered. */
    public static Map<String, Object> head(String address) {
        return InstanceWire.answer(InstanceWire.mcp(READ, Map.of(InstanceWire.ADDRESS, address)));
    }

    /** {@code read_text} or {@code read_own_text} of one part of an object, on the assistant surface. */
    public static Response text(String tool, String address, String part) {
        return InstanceWire.mcp(tool, Map.of(InstanceWire.ADDRESS, address, "part", part));
    }

    /**
     * A read on the REST surface: a GET on the address of the object, with
     * the colon verb given or none, and the query given.
     */
    public static Response rest(String address, @Nullable String verb, Map<String, ?> query) {
        RequestSpecification request = given();
        for (Map.Entry<String, ?> parameter : query.entrySet()) {
            request = request.queryParam(parameter.getKey(), parameter.getValue());
        }
        return request.get(InstanceWire.path(address) + (verb == null ? "" : ":" + verb));
    }

    /** The {@code fields} of an answer. */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> fields(Map<String, Object> answer) {
        return (Map<String, Object>) answer.get(InstanceWire.FIELDS);
    }

    /** The calls {@code next} names, in their order. */
    @SuppressWarnings("unchecked")
    public static List<String> steps(Map<String, Object> answer) {
        List<String> calls = new ArrayList<>();
        for (Object step : (List<Object>) answer.get(InstanceWire.NEXT)) {
            calls.add(String.valueOf(((Map<String, Object>) step).get("call")));
        }
        return calls;
    }

    /** The texts an answer of {@code read_text} carries, each as the wire carries it. */
    @SuppressWarnings("unchecked")
    public static List<Map<String, Object>> texts(Map<String, Object> answer) {
        return (List<Map<String, Object>>) answer.get("texts");
    }
}
