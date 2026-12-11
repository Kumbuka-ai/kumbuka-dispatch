/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.contract;

import ai.kumbuka.dispatch.platform.PlatformFixture;
import ai.kumbuka.dispatch.surface.InstanceWire;
import ai.kumbuka.dispatch.surface.ReadWire;
import ai.kumbuka.dispatch.surface.SurfaceFixture;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import io.quarkus.test.security.TestIdentityAssociation;
import org.jspecify.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import static io.restassured.RestAssured.given;

/**
 * The thirty-nine calls of the catalogue made on the wire, on either surface,
 * and the tasks and instances they are made on, staged through the calls
 * themselves: what the contract tests of the catalogue share (the admission,
 * the refusals, the code table, the check order).
 *
 * <p>Every expectation stays with the test that uses this. What is written
 * here is the form of a call as a caller makes it, taken from the catalogue
 * of the order and from the test copy of the contract, never read from the
 * declaration or the adapters: the arguments of each call, the route of each
 * call on the REST surface, and which calls are a holder's. The staging is
 * made over the assistant surface by the identities of {@link
 * SurfaceFixture}, under the realm roles the interim source of permissions
 * reads.
 */
public final class CatalogueWire {

    /** The prefix every call carries on the assistant surface. */
    public static final String PREFIX = "dispatch_";

    /**
     * The calls of the catalogue (REA-0010), in its order, and the two of the
     * versions of the type of a selector (REA-0026 D28) after them:
     * thirty-nine.
     */
    public static final List<String> CALLS = List.of("send", "claim", "release", "defer",
        "renew", "ask", "hold", "resume", "deliver", "fail", "answer", "rework", "accept",
        "reject", "withdraw", "start", "conclude", "instance_withdraw", "reference_attach",
        "reference_detach", "create", "update", "delete", "annotate", "relate", "unrelate",
        "tag_attach", "tag_detach", "read", "query", "read_trace", "read_definition",
        "read_free_fields", "read_text", "read_own_text", "appendix_attach", "read_appendices",
        "define", "activate");

    /** The calls a holder makes on its task, under its receipt (catalogue, "als Halter"). */
    public static final List<String> HOLDERS = List.of("release", "defer", "renew", "ask",
        "hold", "resume", "deliver", "fail");

    /** The value a case puts into a call wherever it sends one, so no answer may carry it. */
    public static final String MARKER = "zzecho7319";

    /** The names of the wire. */
    public static final String ADDRESS = "address";
    public static final String SCOPE = "scope";
    public static final String SELECTOR = "selector";
    public static final String FIELDS = "fields";
    public static final String TOKEN = "conflict_token";
    public static final String RECEIPT = "receipt";
    public static final String REASON = "reason";
    public static final String DATA = "data";
    public static final String TITLE = "title";
    public static final String TEXT = "text";
    public static final String REMARK = "remark";
    public static final String PART = "part";
    public static final String DISPATCH = "dispatch";

    private static final String CREATE = "create";
    private static final String QUERY = "query";
    private static final String READ = "read";
    private static final String START = "start";
    private static final String UPDATE = "update";
    private static final String DELETE = "delete";
    private static final String CONCLUDE = "conclude";
    private static final String INSTANCE_WITHDRAW = "instance_withdraw";
    private static final String READ_DEFINITION = "read_definition";
    private static final String READ_TRACE = "read_trace";
    private static final String READ_OWN_TEXT = "read_own_text";
    private static final String REFERENCE_DETACH = "reference_detach";
    private static final String TAG_DETACH = "tag_detach";
    private static final String APPENDIX_ATTACH = "appendix_attach";
    private static final String READ_APPENDICES = "read_appendices";
    private static final String DEFINE = "define";
    private static final String ACTIVATE = "activate";
    private static final String VERSION = "version";
    private static final String KIND = "kind";
    private static final String VALUE = "value";
    private static final String ITEM = "item";
    private static final String TAG = "tag";
    private static final String SCHEME = "dispatch://";
    private static final String IS_ERROR = "result.isError";
    private static final String STRUCTURED = "result.structuredContent";

    private CatalogueWire() {
    }

    // =======================================================================
    // Who calls
    // =======================================================================

    /** The callers, each a subject of {@link SurfaceFixture} under the realm roles named. */
    public enum Caller {
        CONSOLE(SurfaceFixture::asConsole, true, false),
        EXECUTOR(SurfaceFixture::asExecutor, false, true),
        BOTH(SurfaceFixture::asBoth, true, true),
        NONE(SurfaceFixture::asCapacitylessToken, false, false),
        OTHER_CONSOLE(SurfaceFixture::asOtherConsole, true, false),
        OTHER_EXECUTOR(SurfaceFixture::asOtherExecutor, false, true),
        MUTED(SurfaceFixture::asMutedConsole, true, false),
        /** A connected system holding the console's role: its token names it technical. */
        TECHNICAL(SurfaceFixture::asTechnicalConsole, true, false);

        private final Consumer<TestIdentityAssociation> becomes;
        private final boolean console;
        private final boolean executor;

        Caller(Consumer<TestIdentityAssociation> becomes, boolean console, boolean executor) {
            this.becomes = becomes;
            this.console = console;
            this.executor = executor;
        }

        /** Whether the token carries the realm role of the console. */
        public boolean console() {
            return console;
        }

        /** Whether the token carries the realm role of an executor. */
        public boolean executor() {
            return executor;
        }

        /** Makes this caller the current test identity. */
        public void become(TestIdentityAssociation identity) {
            becomes.accept(identity);
        }
    }

    // =======================================================================
    // What a call is made on, and its arguments
    // =======================================================================

    /**
     * What one call is made on: the scope and selector of a collection, the
     * instance and the task it names, and what its proof and payload need.
     *
     * @param token   the conflict token of the object the call names
     * @param receipt the holder's receipt
     * @param tag     the tag a call on the tags names
     * @param other   a second task, the one a relation is curated into
     * @param version the number of the version of the selector {@code
     *                activate} names: a draft {@code define} wrote
     */
    public record Target(String scope, String selector, String instance, String task,
                         @Nullable String token, @Nullable String receipt, String tag,
                         String other, int version) {

        /** A target nowhere: every address in the scope given, of a task and instance none holds. */
        public static Target nowhere(String scope, String selector) {
            String instance = SCHEME + scope + "/" + selector + "/999999";
            return new Target(scope, selector, instance, instance + ".1", "zz-stale",
                "zz-not-the-receipt", "zz-tag", instance + ".2", 1);
        }

        /** This target, with its token given. */
        public Target withToken(@Nullable String given) {
            return new Target(scope, selector, instance, task, given, receipt, tag, other,
                version);
        }

        /** This target, with its receipt given. */
        public Target withReceipt(@Nullable String given) {
            return new Target(scope, selector, instance, task, token, given, tag, other,
                version);
        }

        /** This target, naming the version of its selector given. */
        public Target withVersion(int given) {
            return new Target(scope, selector, instance, task, token, receipt, tag, other,
                given);
        }
    }

    /** One call of the catalogue: its name without the prefix, and its arguments. */
    public record Call(String verb, Map<String, Object> arguments) {

        public Call {
            arguments = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(arguments));
        }

        /** The name on the assistant surface. */
        public String tool() {
            return PREFIX + verb;
        }

        /** The call with one argument more, or one replaced. */
        public Call with(String name, @Nullable Object value) {
            Map<String, Object> more = new LinkedHashMap<>(arguments);
            more.put(name, value);
            return new Call(verb, more);
        }

        /** The call with one argument under {@code fields} more, or one replaced. */
        @SuppressWarnings("unchecked")
        public Call withField(String name, Object value) {
            Map<String, Object> fields = new LinkedHashMap<>();
            Object held = arguments.get(FIELDS);
            if (held instanceof Map<?, ?> map) {
                fields.putAll((Map<String, Object>) map);
            }
            fields.put(name, value);
            return with(FIELDS, fields);
        }

        /** The call without one argument. */
        public Call without(String name) {
            Map<String, Object> fewer = new LinkedHashMap<>(arguments);
            fewer.remove(name);
            return new Call(verb, fewer);
        }

        /** The call made over the surface named. */
        public Response make(boolean rest) {
            return rest ? rest(this) : mcp(this);
        }
    }

    /** The call of the name given on the target given, in the form the catalogue gives it. */
    public static Call call(String verb, Target at) {
        return new Call(verb, arguments(verb, at));
    }

    /**
     * The arguments of each call, as a caller passes them on the assistant
     * surface: the smallest call that the service takes in the state the
     * staging of {@link Stage#target} leaves its object in.
     */
    static Map<String, Object> arguments(String verb, Target at) {
        Map<String, Object> arguments = new LinkedHashMap<>();
        switch (verb) {
            case READ_DEFINITION, QUERY -> collection(arguments, at);
            case START -> {
                collection(arguments, at);
                arguments.put(FIELDS, Map.of(TITLE, "an instance"));
            }
            case CREATE -> {
                collection(arguments, at);
                arguments.put("parent", at.instance());
                arguments.put(FIELDS, Map.of(TITLE, "a task", TEXT, "the commission"));
            }
            case CONCLUDE, INSTANCE_WITHDRAW -> {
                fenced(arguments, at.instance(), at);
                arguments.put(FIELDS, Map.of(TEXT, "the return"));
            }
            case "reference_attach", REFERENCE_DETACH -> {
                arguments.put(ADDRESS, at.instance());
                arguments.put(FIELDS, Map.of(KIND, ITEM, VALUE, "item-1"));
            }
            case READ_TRACE -> arguments.put(ADDRESS, at.instance());
            case READ, "read_free_fields", "claim", READ_APPENDICES ->
                arguments.put(ADDRESS, at.task());
            case "read_text", READ_OWN_TEXT -> {
                arguments.put(ADDRESS, at.task());
                arguments.put(PART, DISPATCH);
            }
            case "tag_attach", TAG_DETACH -> {
                arguments.put(ADDRESS, at.task());
                arguments.put(FIELDS, Map.of(TAG, at.tag()));
            }
            case APPENDIX_ATTACH -> {
                arguments.put(ADDRESS, at.task());
                arguments.put(FIELDS, Map.of(TITLE, "an appendix", "body", "a record"));
            }
            case DEFINE -> {
                collection(arguments, at);
                arguments.put(FIELDS, version());
            }
            case ACTIVATE -> {
                collection(arguments, at);
                arguments.put(VERSION, at.version());
            }
            case "release" -> {
                arguments.put(ADDRESS, at.task());
                arguments.put(RECEIPT, at.receipt());
            }
            default -> onATask(verb, arguments, at);
        }
        return arguments;
    }

    /** The arguments of the calls on a task that carry its conflict token. */
    private static void onATask(String verb, Map<String, Object> arguments, Target at) {
        if (HOLDERS.contains(verb)) {
            arguments.put(ADDRESS, at.task());
            arguments.put(RECEIPT, at.receipt());
            arguments.put(TOKEN, at.token());
        } else {
            fenced(arguments, at.task(), at);
        }
        Map<String, Object> fields = switch (verb) {
            case "defer" -> Map.of("not_before", "2099-01-01T00:00:00Z");
            case "hold" -> Map.of(REASON, "dependency");
            case "ask" -> Map.of("questions", List.of(question()));
            case "deliver" -> Map.of(TEXT, "the answer");
            case "fail", "reject", "rework" -> Map.of(REMARK, "a remark");
            case UPDATE -> Map.of(TITLE, "changed");
            case "answer" -> Map.of("outcome", "declined");
            case "annotate" -> Map.of(PART, DISPATCH, TEXT, "an addendum");
            case "relate" -> Map.of("curated_in", at.other());
            default -> Map.of();
        };
        if (!fields.isEmpty()) {
            arguments.put(FIELDS, fields);
        }
    }

    private static void collection(Map<String, Object> arguments, Target at) {
        arguments.put(SCOPE, at.scope());
        arguments.put(SELECTOR, at.selector());
    }

    private static void fenced(Map<String, Object> arguments, String address, Target at) {
        arguments.put(ADDRESS, address);
        arguments.put(TOKEN, at.token());
    }

    /**
     * The smallest version {@code define} takes: what a return needs, and
     * one activity, so that a task of the selector finds the activity it is
     * created for once the version is in force (REA-0026 D28).
     */
    public static Map<String, Object> version() {
        Map<String, Object> activity = new LinkedHashMap<>();
        activity.put("name", "review");
        activity.put("verdict_required", false);
        activity.put("outcome_required", false);
        activity.put("criteria_required", false);
        activity.put("input_kind", "text");
        activity.put("may_ask", true);
        Map<String, Object> version = new LinkedHashMap<>();
        version.put("verdict_required", false);
        version.put("outcome_required", false);
        version.put("activities", List.of(activity));
        return version;
    }

    /** One question of a bundle: one of two options, required, no free text (D34). */
    public static Map<String, Object> question() {
        Map<String, Object> question = new LinkedHashMap<>();
        question.put("id", "q1");
        question.put(TEXT, "Which way?");
        question.put("selection", "one");
        question.put("required", true);
        question.put("options", List.of(Map.of("id", "a", "label", "left"),
            Map.of("id", "b", "label", "right")));
        question.put("free_text", "not_allowed");
        return question;
    }

    // =======================================================================
    // The two surfaces
    // =======================================================================

    /** One call on the assistant surface. */
    public static Response mcp(Call call) {
        return InstanceWire.mcp(call.tool(), call.arguments());
    }

    /**
     * The same call on the REST surface, in the route the contract gives it:
     * the collection, the instance or the task its arguments name, the plain
     * method where the call is the plain read, write or delete of what the
     * path names and a colon verb otherwise, the conflict token as {@code
     * If-Match}, the idempotency key as {@code Idempotency-Key}, the arguments
     * of a read and of a delete, which reads no body, in the query, and of
     * every other write in the body.
     */
    public static Response rest(Call call) {
        Map<String, Object> rest = new LinkedHashMap<>(call.arguments());
        Object token = rest.remove(TOKEN);
        Object key = rest.remove("idempotency_key");
        RequestSpecification request = given().contentType(ContentType.JSON);
        if (token != null) {
            request = request.header("If-Match", "\"" + token + "\"");
        }
        if (key != null) {
            request = request.header("Idempotency-Key", String.valueOf(key));
        }
        String verb = call.verb();
        if (rest.containsKey(SCOPE) && rest.containsKey(SELECTOR)) {
            String path = "/api/" + rest.remove(SCOPE) + "/" + rest.remove(SELECTOR);
            return switch (verb) {
                case QUERY -> request.queryParams(rest).get(path);
                case READ_DEFINITION -> request.queryParams(rest).get(path + ":" + verb);
                case CREATE -> request.body(rest).post(path);
                default -> request.body(rest).post(path + ":" + verb);
            };
        }
        String path = InstanceWire.path(String.valueOf(rest.remove(ADDRESS)));
        return switch (verb) {
            case READ -> request.queryParams(rest).get(path);
            case "read_text", READ_OWN_TEXT, "read_free_fields", READ_TRACE, READ_APPENDICES ->
                request.queryParams(rest).get(path + ":" + verb);
            case UPDATE -> request.body(rest).patch(path);
            case DELETE -> request.queryParams(rest).delete(path);
            default -> rest.isEmpty() ? request.post(path + ":" + verb)
                : request.body(rest).post(path + ":" + verb);
        };
    }

    /**
     * What a call was answered, on either surface: on REST its status, on MCP
     * the status of the envelope; the code of a refusal and its envelope.
     */
    public record Answer(boolean rest, int status, @Nullable String reason,
                         Map<String, Object> envelope, String body) {

        /** Whether the call was answered and not refused. */
        public boolean admitted() {
            return reason == null;
        }

        /** The {@code data} of the refusal; empty where it carries none. */
        @SuppressWarnings("unchecked")
        public Map<String, Object> data() {
            Object data = envelope.get(DATA);
            return data instanceof Map<?, ?> ? (Map<String, Object>) data : Map.of();
        }

        /** Whether the refusal carries a {@code data} at all. */
        public boolean carriesData() {
            return envelope.containsKey(DATA);
        }

        /** The message of the refusal. */
        public String message() {
            return String.valueOf(envelope.get("message"));
        }

        /** The name of the call as the surface it was made on names it. */
        public String named(String verb) {
            return rest ? verb : PREFIX + verb;
        }

        /** For the reader of a red run: the surface, the status and the body. */
        public String describe() {
            return (rest ? "REST " + status : "MCP") + " " + body;
        }
    }

    /** The answer of a response of the surface named. */
    @SuppressWarnings("unchecked")
    public static Answer answer(Response response, boolean rest) {
        String body = response.asString();
        if (rest) {
            int status = response.statusCode();
            boolean answered = status >= 200 && status < 300;
            Map<String, Object> envelope = body.startsWith("{")
                ? (Map<String, Object>) (Map<?, ?>) response.jsonPath().getMap("$") : Map.of();
            return new Answer(true, status, answered ? null
                : String.valueOf(envelope.get(REASON)), envelope, body);
        }
        boolean refused = Boolean.TRUE.equals(response.jsonPath().get(IS_ERROR));
        Map<String, Object> envelope = InstanceWire.object(response, STRUCTURED);
        return new Answer(false, response.statusCode(),
            refused ? String.valueOf(envelope.get(REASON)) : null,
            envelope == null ? Map.of() : envelope, body);
    }

    /** The call made over the surface named, and its answer. */
    public static Answer made(Call call, boolean rest) {
        return answer(call.make(rest), rest);
    }

    // =======================================================================
    // The staging
    // =======================================================================

    /**
     * The tasks and instances the calls are made on, each staged afresh
     * through the calls themselves: a selector of one activity that may ask,
     * planted by {@link ReadWire#plant}, and one running instance of it.
     */
    public static final class Stage {

        private final TestIdentityAssociation identity;
        private final String selector;
        private final String instance;
        private final String other;
        private final String run = "cat-" + UUID.randomUUID().toString().substring(0, 8);
        private int tags;

        /** Registers the identities, plants the selector and starts its instance. */
        public Stage(TestIdentityAssociation identity) {
            this.identity = identity;
            SurfaceFixture.stage();
            Caller.CONSOLE.become(identity);
            selector = ReadWire.plant("catalogue");
            instance = startedInstance(Caller.CONSOLE);
            other = String.valueOf(ReadWire.sent(selector, instance, commission()).get(ADDRESS));
        }

        /** The planted selector. */
        public String selector() {
            return selector;
        }

        /** The running instance the tasks are created in. */
        public String instance() {
            return instance;
        }

        /** Becomes the caller given. */
        public void as(Caller caller) {
            caller.become(identity);
        }

        /** A target in the staged collection, of a task and instance none holds. */
        public Target nowhere() {
            return Target.nowhere(SurfaceFixture.SCOPE, selector);
        }

        /**
         * The target of one call for one caller: the object brought into the
         * state the call is made in, commissioned by the caller where it holds
         * the console's role and by another console otherwise, and held by the
         * caller where the call is a holder's or reads the holder's text and
         * it holds the executor's role, by another executor otherwise. An
         * appendix is the call of the commissioner or of the holder, so its
         * task is held by the caller where it holds the executor's role. Leaves
         * the caller as the current identity.
         */
        public Target target(String verb, Caller caller) {
            Caller commissioner = caller.console() && caller != Caller.MUTED ? caller
                : Caller.OTHER_CONSOLE;
            boolean holds = (HOLDERS.contains(verb) || READ_OWN_TEXT.equals(verb)
                || APPENDIX_ATTACH.equals(verb)) && caller.executor();
            Caller holder = holds ? caller : Caller.OTHER_EXECUTOR;
            Target staged = switch (verb) {
                case START, READ_DEFINITION, QUERY, CREATE, DEFINE -> collection(instance);
                case ACTIVATE -> drafted();
                case CONCLUDE, INSTANCE_WITHDRAW, "reference_attach", REFERENCE_DETACH,
                     READ_TRACE -> onAnInstance(verb, commissioner);
                case UPDATE, DELETE, "send" -> onADraft(commissioner);
                case "claim", "reject", "withdraw", READ, "read_text", "read_free_fields",
                     "tag_attach", TAG_DETACH, READ_APPENDICES -> onASentTask(verb, commissioner);
                case "answer" -> asked(commissioner, holder);
                case "rework", "accept" -> delivered(commissioner, holder);
                case "relate", "unrelate" -> closed(verb, commissioner);
                case "resume" -> held(commissioner, holder);
                default -> claimed(commissioner, holder);
            };
            as(caller);
            return staged;
        }

        private Target collection(String in) {
            return new Target(SurfaceFixture.SCOPE, selector, in, other, null, null, "-", other,
                1);
        }

        /**
         * The staged collection, naming a draft of its selector that a person
         * on the console wrote with {@code define} (REA-0026 D28).
         */
        public Target drafted() {
            as(Caller.CONSOLE);
            Map<String, Object> defined = InstanceWire.answer(mcp(call(DEFINE,
                collection(instance))));
            Object number = ((Map<?, ?>) defined.get(FIELDS)).get(VERSION);
            return collection(instance).withVersion(((Number) number).intValue());
        }

        private Target onAnInstance(String verb, Caller commissioner) {
            String started = startedInstance(commissioner);
            if (REFERENCE_DETACH.equals(verb)) {
                InstanceWire.answer(mcp(call("reference_attach", collection(started))));
            }
            return collection(started).withToken(
                String.valueOf(ReadWire.head(started).get(TOKEN)));
        }

        private Target onADraft(Caller commissioner) {
            as(commissioner);
            return task(ReadWire.drafted(selector, instance, commission()), null);
        }

        private Target onASentTask(String verb, Caller commissioner) {
            Target sent = sent(commissioner);
            if (TAG_DETACH.equals(verb)) {
                InstanceWire.answer(mcp(call("tag_attach", sent)));
            }
            return sent;
        }

        private Target sent(Caller commissioner) {
            as(commissioner);
            Target sent = task(ReadWire.sent(selector, instance, commission()), null);
            return new Target(sent.scope(), sent.selector(), sent.instance(), sent.task(),
                sent.token(), null, declaredTag(), sent.other(), 1);
        }

        /** A task sent by the commissioner and claimed by the holder. */
        public Target claimed(Caller commissioner, Caller holder) {
            Target sent = sent(commissioner);
            as(holder);
            Map<String, Object> claimed = InstanceWire.answer(mcp(call("claim", sent)));
            return sent.withToken(String.valueOf(claimed.get(TOKEN)))
                .withReceipt(String.valueOf(claimed.get(RECEIPT)));
        }

        private Target held(Caller commissioner, Caller holder) {
            return moved("hold", claimed(commissioner, holder));
        }

        private Target asked(Caller commissioner, Caller holder) {
            return moved("ask", claimed(commissioner, holder));
        }

        private Target delivered(Caller commissioner, Caller holder) {
            return moved("deliver", claimed(commissioner, holder));
        }

        /** A task withdrawn by its commissioner, and related where the call is unrelate. */
        private Target closed(String verb, Caller commissioner) {
            Target withdrawn = moved("withdraw", sent(commissioner));
            if ("unrelate".equals(verb)) {
                withdrawn = moved("relate", withdrawn);
            }
            return withdrawn;
        }

        /** The target after one call on it by the current identity: its token moved on. */
        public Target moved(String verb, Target at) {
            Map<String, Object> answered = InstanceWire.answer(mcp(call(verb, at)));
            return at.withToken(String.valueOf(answered.get(TOKEN)));
        }

        /** The instance of a target with an unfinished task in it, and its token after it. */
        public Target unfinished(Target at) {
            as(Caller.CONSOLE);
            ReadWire.sent(selector, at.instance(), commission());
            return at.withToken(String.valueOf(ReadWire.head(at.instance()).get(TOKEN)));
        }

        /** A task of the staged instance by its answer, with a second task beside it. */
        private Target task(Map<String, Object> answer, @Nullable String receipt) {
            return new Target(SurfaceFixture.SCOPE, selector, instance,
                String.valueOf(answer.get(ADDRESS)), String.valueOf(answer.get(TOKEN)), receipt,
                "-", other, 1);
        }

        /** An instance of the staged selector started by the caller given; answers its address. */
        public String startedInstance(Caller starter) {
            as(starter);
            return String.valueOf(ReadWire.started(selector, Map.of(TITLE, "an instance"))
                .get(ADDRESS));
        }

        /** An idempotency key no call of this stage spent before, carrying the marker. */
        public String freshKey() {
            return MARKER + "-" + run + "-" + (++tags);
        }

        /** A tag the platform declares in the probe's scope; answers its token. */
        public String declaredTag() {
            String token = run + "-" + (++tags);
            PlatformFixture.run("INSERT INTO platform.tag (id, tenant_id, scope_id, token, "
                + "created_by) VALUES ('" + UUID.randomUUID() + "', '"
                + SubstrateDatabaseResource.TENANT_ID + "', '" + SubstrateDatabaseResource.SCOPE_ID
                + "', '" + token + "', 'platform-fixture')");
            return token;
        }

        /** The fields of a commission: a title and a text, so that its text can be read. */
        private static Map<String, Object> commission() {
            return Map.of(TITLE, "a task", TEXT, "the commission");
        }
    }

    // =======================================================================
    // The scope of another tenant
    // =======================================================================

    /** A project scope of another tenant: the row-level policy hides it from the probe's. */
    public static final String INVISIBLE_SCOPE = "probe-scope-catalogue-elsewhere";

    private static final String OTHER_TENANT = "00000000-0000-0000-0000-0000000000ef";
    private static final String INVISIBLE_SCOPE_ID = "00000000-0000-0000-0000-0000000000e3";

    /** Stages {@link #INVISIBLE_SCOPE} once. */
    public static void stageInvisibleScope() {
        PlatformFixture.run(
            "SELECT set_config('app.tenant_id', '" + OTHER_TENANT + "', false)",
            "INSERT INTO public.scope (id, tenant_id, slug, kind, locked) SELECT '"
                + INVISIBLE_SCOPE_ID + "', '" + OTHER_TENANT + "', '" + INVISIBLE_SCOPE
                + "', 'project', false WHERE NOT EXISTS (SELECT 1 FROM public.scope WHERE id = '"
                + INVISIBLE_SCOPE_ID + "')",
            "RESET app.tenant_id");
    }
}
