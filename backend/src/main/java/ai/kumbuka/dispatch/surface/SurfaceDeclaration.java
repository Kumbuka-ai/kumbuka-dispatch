/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import ai.kumbuka.dispatch.domain.DispatchPermission;
import ai.kumbuka.dispatch.domain.Instance;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * The declaration of this service's assistant surface, in one machine-readable
 * value.
 *
 * <p><strong>What this is for.</strong> The router in front of these services
 * publishes its own tool list, its own descriptions and its own schemas, and
 * today it writes them a second time — which is how {@code additionalProperties:
 * true} came to stand on {@code create}'s body there while the service's own
 * schema was closed. The next commission has the router take this declaration
 * unchanged. So the shape has to be transportable: plain records, no framework
 * types, no JSON annotations, and a projection to nested maps that any JSON
 * encoder will write.
 *
 * <p><strong>Where it lives.</strong> On the REST surface at {@code GET
 * /api/declaration} and nowhere else (C5.1), which the router reads to build
 * its surface (ADR-0039); it serves {@link #asMap(DefinitionMembers, List)},
 * built with the members the build adds to {@code define}, {@code create}
 * and {@code start} ({@link DefinitionMembers}) and with the calls it adds to
 * an instance ({@link AddedCalls}), which follow the core's calls and are
 * declared as they are (REA-0029 D12 (3)). Per call it carries what
 * {@link ProcessVerb} or the part declares of it: the identity {@code dispatch_<verb>},
 * the name on REST, the effect class by the router's name, the description,
 * the arguments with their names, types, requiredness, defaults and closed
 * sets of values with a description each, the shape of the answer with its
 * members and what its {@code fields} carry, and the reasons a refusal may
 * name. Per reason it carries the templates of its messages and its remedy.
 * Where the build names them ({@link DefinitionMembers}), it carries after
 * the calls the permissions the build checks without a call of its own, under
 * {@code permissions}, and the forms the build may answer in place of a value,
 * under {@code value_forms}; a build that names none, the community build
 * among them, carries neither member (REA-0027 D29 (2)). The whole carries a
 * version.
 */
public final class SurfaceDeclaration {

    /**
     * The revision of the declaration's own shape.
     *
     * <p>Not the service version. A consumer that takes this declaration needs
     * to know when the SHAPE changed — a member added, a member's meaning
     * changed — and the service's version moves for reasons that have nothing
     * to do with it.
     */
    public static final String SHAPE_VERSION = "3";

    /**
     * The most characters a call's description may carry (concept section
     * 3.5). A description over it fails the start of the service, and with it
     * every test that boots the service: the build.
     */
    public static final int DESCRIPTION_BUDGET = 500;

    /**
     * The kinds of object of this service that carry rules for those who read
     * them, as the vocabulary spells them (C5.8): a process definition, the
     * version of the type of a selector a task is written against.
     */
    private static final List<String> RULE_CARRYING = List.of("definition");

    /** The member that carries a text describing a call, an argument or a value. */
    private static final String DESCRIPTION = "description";

    private SurfaceDeclaration() {
    }

    /** The declared calls, in the order of {@link ProcessVerb}. */
    public static List<ProcessVerb> calls() {
        return List.of(ProcessVerb.values());
    }

    /** Every declared refusal, with its messages and its remedy. */
    public static List<RefusalCode.Declared> reasons() {
        return List.copyOf(RefusalCode.catalogue().values());
    }

    /**
     * The whole declaration as nested maps, ready for any JSON encoder, with
     * its version first.
     *
     * <p>Built rather than annotated. An annotated record would tie the shape
     * that travels between two services to whichever JSON library this one
     * happens to use, and the consumer of this declaration is a different
     * service with a different one.
     *
     * <p><strong>The version</strong> is the SHA-256 of the declaration's
     * canonical text ({@link CanonicalJson}), everything but the version
     * itself: names, types, sets, codes and texts. Equal declarations carry
     * equal versions on every start and host, so a consumer can tell when
     * what it serves changed and record which version it served (ADR-0039).
     */
    public static Map<String, Object> asMap(DefinitionMembers added) {
        return asMap(added, List.of());
    }

    /**
     * The whole declaration as {@link #asMap(DefinitionMembers)} builds it,
     * with the calls a build adds to an instance after the core's, each
     * declared as a core call is; with none it is that declaration, byte for
     * byte, under the same version.
     *
     * @param calls the calls the build adds to an instance, in their order
     */
    public static Map<String, Object> asMap(DefinitionMembers added, List<AddedCall> calls) {
        Map<String, Object> content = content(added, calls);
        Map<String, Object> declaration = new LinkedHashMap<>();
        declaration.put("version", CanonicalJson.version(content));
        declaration.putAll(content);
        return java.util.Collections.unmodifiableMap(declaration);
    }

    private static Map<String, Object> content(DefinitionMembers added, List<AddedCall> calls) {
        Map<String, Object> declaration = new LinkedHashMap<>();
        declaration.put("shape_version", SHAPE_VERSION);
        declaration.put("service", "dispatch");
        declaration.put("scheme", "dispatch");
        declaration.put("address_form", "dispatch://<scope>/<selector>/<number>.<sub>");
        declaration.put("technical_address_form", "dispatch://<uuid>");
        declaration.put("effect_classes", java.util.Arrays.stream(EffectClass.values())
            .map(Enum::name).toList());
        declaration.put("rule_carrying", RULE_CARRYING);
        declaration.put("calls", callsAsMaps(added, calls));
        if (!added.permissions().isEmpty()) {
            declaration.put("permissions", List.copyOf(added.permissions()));
        }
        if (!added.forms().isEmpty()) {
            declaration.put("value_forms", formsAsMaps(added.forms()));
        }
        declaration.put("reasons", reasonsAsMaps());
        return declaration;
    }

    /** The forms a build may answer in place of a value, each with what it says. */
    private static List<Map<String, Object>> formsAsMaps(List<ValueForm> forms) {
        List<Map<String, Object>> declared = new ArrayList<>();
        for (ValueForm form : forms) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("form", form.form());
            entry.put(DESCRIPTION, form.description());
            declared.add(entry);
        }
        return List.copyOf(declared);
    }

    private static List<Map<String, Object>> callsAsMaps(DefinitionMembers added,
                                                         List<AddedCall> addedCalls) {
        List<Map<String, Object>> calls = new ArrayList<>();
        for (ProcessVerb verb : ProcessVerb.values()) {
            calls.add(callAsMap(verb, verb.arguments(added), verb.answerFields(added)));
        }
        for (AddedCall call : addedCalls) {
            calls.add(callAsMap(call, call.arguments(), call.answerShape().fields()));
        }
        return List.copyOf(calls);
    }

    /** One call as the declaration carries it, the core's and an added one alike. */
    private static Map<String, Object> callAsMap(DeclaredCall declared, List<Argument> arguments,
                                                 List<String> answerFields) {
        Map<String, Object> call = new LinkedHashMap<>();
        call.put("identity", declared.call());
        call.put("call", declared.call());
        call.put("rest_name", declared.verb());
        call.put("effect_class", declared.effectClass().name());
        call.put(DESCRIPTION, declared.description());
        call.put("arguments", argumentsAsMaps(arguments));
        Map<String, Object> answer = new LinkedHashMap<>();
        answer.put("shape", declared.answerShape().name());
        answer.put("members", declared.answerShape().members());
        answer.put("fields", answerFields);
        call.put("answer", answer);
        call.put("refusals", declared.refusals().stream().map(Enum::name).toList());
        return call;
    }

    private static List<Map<String, Object>> argumentsAsMaps(List<Argument> declared) {
        List<Map<String, Object>> arguments = new ArrayList<>();
        for (Argument argument : declared) {
            arguments.add(argumentAsMap(argument, true));
        }
        return List.copyOf(arguments);
    }

    /**
     * One argument as the declaration carries it (C5.4); a member of the
     * elements of a list of objects without a placement, and a list of
     * objects with the members of its elements under {@code items} and,
     * where its declaration names it, the fewest elements as {@code
     * min_items} (D35). An argument without elements is declared as before.
     *
     * @param placed whether the argument is one of a call, which names its placement
     */
    static Map<String, Object> argumentAsMap(Argument argument, boolean placed) {
        Map<String, Object> declared = new LinkedHashMap<>();
        declared.put("name", argument.name());
        declared.put("type", argument.type());
        declared.put("required", argument.required());
        if (placed) {
            declared.put("placement", argument.placement().name());
        }
        if (!argument.required() && !Argument.UNSET.equals(argument.fallback())) {
            // In its own JSON type (C5.4); an argument whose fallback is
            // to stay unset declares none.
            declared.put("default", typed(argument));
        }
        declared.put(DESCRIPTION, argument.description());
        String itemPattern = argument.itemPattern();
        if (itemPattern != null) {
            declared.put("item_pattern", itemPattern);
        }
        if (!argument.values().isEmpty()) {
            declared.put("values", argument.valueNames());
            declared.put("value_descriptions", argument.values().stream()
                .map(value -> {
                    Map<String, Object> described = new LinkedHashMap<>();
                    described.put("value", value.name());
                    described.put(DESCRIPTION, value.description());
                    return described;
                })
                .toList());
        }
        Argument.Elements elements = argument.elements();
        if (elements != null) {
            Integer minItems = elements.minItems();
            if (minItems != null) {
                declared.put("min_items", minItems);
            }
            declared.put("items", elements.members().stream()
                .map(member -> argumentAsMap(member, false))
                .toList());
        }
        return declared;
    }

    /**
     * A fallback as a value of the argument's own type: a number, a flag or
     * text. Read only for an optional argument, which declares one.
     */
    private static Object typed(Argument argument) {
        String fallback = Objects.requireNonNull(argument.fallback());
        return switch (argument.type()) {
            case Argument.INTEGER -> Long.parseLong(fallback);
            case Argument.BOOLEAN -> Boolean.parseBoolean(fallback);
            default -> fallback;
        };
    }

    /** The reasons, each with its messages as their templates, and its remedy. */
    private static List<Map<String, Object>> reasonsAsMaps() {
        List<Map<String, Object>> reasons = new ArrayList<>();
        for (RefusalCode.Declared reason : reasons()) {
            Map<String, Object> declared = new LinkedHashMap<>();
            declared.put("reason", reason.code().name());
            declared.put("message_pattern", reason.messages().get(0).template());
            declared.put("messages", reason.messages().stream()
                .map(message -> {
                    Map<String, Object> declaredMessage = new LinkedHashMap<>();
                    declaredMessage.put("key", message.key());
                    declaredMessage.put("template", message.template());
                    return declaredMessage;
                })
                .toList());
            declared.put("remedy", reason.remedy());
            reasons.add(declared);
        }
        return List.copyOf(reasons);
    }

    /**
     * Refuses a declaration that cannot be served, at start-up.
     *
     * <p>Eight checks, each a way the surface would be broken in production
     * without anybody noticing until a caller hit it: a duplicate call name
     * makes the tool list ambiguous ({@link #requireDistinctNames}); a call
     * with no description is a call an assistant with no skill cannot use
     * ({@link #requireDescribed}); a description over {@link
     * #DESCRIPTION_BUDGET} is cut by a caller that does not read it whole
     * ({@link #requireWithinBudget}); an argument with no description leaves
     * {@code ARGUMENT_MISSING} with nothing to say the value is; and a call
     * with no arguments at all has an empty closed input schema, against which
     * an undeclared argument cannot be told apart (both {@link
     * #requireDescribedArguments}); a member a build adds to {@code create}
     * or {@code start} outside {@code fields}, or under a name the call or
     * the answer of {@code read} declares already, would be read as the
     * declared one ({@link ProcessVerb#arguments(DefinitionMembers)}, {@link
     * ProcessVerb#answerFields(DefinitionMembers)}); a member a build adds to
     * the answer of the read of a task alone ({@link
     * DefinitionMembers#taskAnswer()}) is held as those of {@link
     * DefinitionMembers#task()} are, to a description and to the placement
     * under {@code fields}, and refused under a name the answer of {@code
     * read} carries itself or names before it ({@link
     * #requireServableTaskAnswer}); and a permission the
     * build checks without a call of its own that is blank or one of the
     * core's catalogue would be granted by the core's own source, or by
     * nobody ({@link #requireOwnPermissions}). That every refusal code can be worded is
     * {@link RefusalCatalogueGuard}'s, which runs whether or not the assistant
     * surface is built.
     */
    public static void requireServable(DefinitionMembers added) {
        requireServable(added, List.of());
    }

    /**
     * Refuses a declaration that cannot be served, at start-up, as {@link
     * #requireServable(DefinitionMembers)} does, with the calls a build adds
     * to an instance held to the same checks and to those of {@link
     * #requireServableAdded}, and the permissions the build checks without a
     * call of its own to those of {@link #requireOwnPermissions}.
     *
     * @param calls the calls the build adds to an instance, in their order
     */
    public static void requireServable(DefinitionMembers added, List<AddedCall> calls) {
        // First, before any text of the declaration is read.
        requireOwnPermissions(added.permissions());
        requireServableTaskAnswer(added);
        List<String> core = Arrays.stream(ProcessVerb.values()).map(ProcessVerb::call).toList();
        requireDistinctNames(core);
        for (ProcessVerb verb : ProcessVerb.values()) {
            requireDescribed(verb.call(), verb.description());
            requireWithinBudget(verb.call(), verb.description());
            requireDescribedArguments(verb.call(), verb.arguments(added));
            // Built for its refusal of a name the answer carries already.
            verb.answerFields(added);
        }
        requireServableAdded(core, calls);
        for (AddedCall call : calls) {
            requireDescribedArguments(call.call(), call.arguments());
        }
    }

    /**
     * Refuses a member a build adds to the answer of the read of a task alone
     * (REA-0029 D18) that cannot be declared, naming it, at start-up: one
     * placed elsewhere than under {@code fields}, one that repeats a name the
     * answer of {@code read} carries itself or names for a member of {@link
     * DefinitionMembers#task()} or {@link DefinitionMembers#instance()} or of
     * this list before it ({@link ProcessVerb#answerFields(DefinitionMembers)}),
     * and one without a description ({@link #requireDescribedArguments}).
     *
     * <p>Reads no text of the declaration but the descriptions of these
     * members, so that each refusal can be observed without the service.
     */
    public static void requireServableTaskAnswer(DefinitionMembers added) {
        ProcessVerb.READ.answerFields(added);
        if (!added.taskAnswer().isEmpty()) {
            requireDescribedArguments(ProcessVerb.READ.call(), added.taskAnswer());
        }
    }

    /**
     * The names a call a build adds may take: lower-case letters, digits and
     * the underscore, beginning with a letter; a name that also reads as a
     * path or a second colon verb has no route.
     */
    private static final Pattern ADDED_NAME = Pattern.compile("[a-z][a-z0-9_]{0,62}");

    /**
     * Refuses a call a build adds to an instance that cannot be served as a
     * core call is (REA-0029 D12 (3), D15 (2)), naming the call, at start-up:
     * a name other than lower-case letters, digits and the underscore after a
     * first letter, up to 63 characters; an identity that repeats a core
     * call's or another added call's, so that a core call would be hidden; a
     * permission that is blank or names a member of the core's catalogue,
     * which the core's own source would grant; an effect class other than
     * {@link EffectClass#ITEM_TRANSITION}, the custom method on the address of
     * an instance that is the one route an added call takes; no state of an
     * instance to offer it in, or the closed state, on which no call is open;
     * a description that is missing or over the
     * budget; and an argument the call declares outside {@code fields}, twice,
     * without a description, or of a form the core does not check: a text,
     * with or without a closed set of values, a flag, an object of the
     * caller's own keys, or a list of texts.
     *
     * <p>Takes the core's identities and the added calls rather than the
     * bean, so that each refusal can be observed against a call that breaks
     * it; the arguments the core puts before the part's are not described
     * here, but in {@link #requireServable(DefinitionMembers, List)}.
     */
    public static void requireServableAdded(List<String> core, List<AddedCall> calls) {
        List<String> names = new ArrayList<>(core);
        Set<String> permissions = corePermissions();
        for (AddedCall call : calls) {
            if (!ADDED_NAME.matcher(call.name()).matches()) {
                throw new IllegalStateException("an added call is named '" + call.name()
                    + "', outside " + ADDED_NAME.pattern() + ".");
            }
            names.add(call.call());
            if (call.permission().isBlank() || permissions.contains(call.permission())) {
                throw new IllegalStateException(call.call() + " checks the permission '"
                    + call.permission() + "'. An added call checks a permission of its own, "
                    + "never one of the core's catalogue (REA-0029 D15 (2)).");
            }
            if (call.effectClass() != EffectClass.ITEM_TRANSITION) {
                throw new IllegalStateException(call.call() + " is declared "
                    + call.effectClass() + ". An added call is a custom method on the "
                    + "address of an instance, ITEM_TRANSITION.");
            }
            if (call.states().isEmpty()) {
                throw new IllegalStateException(call.call() + " names no state of an "
                    + "instance it is offered in.");
            }
            if (call.states().contains(Instance.State.CLOSED)) {
                throw new IllegalStateException(call.call() + " is offered on a closed "
                    + "instance, on which no call is open (REA-0029 D12 (3)).");
            }
            requireDescribed(call.call(), call.description());
            requireWithinBudget(call.call(), call.description());
            requireCheckedFields(call);
        }
        requireDistinctNames(names);
    }

    /**
     * Refuses a permission a build checks without a call of its own
     * (REA-0027 D29 (2)) that cannot be declared, naming it, at start-up, as
     * the permission of a call a build adds is refused (REA-0029 D15 (2)):
     * one that is blank, or names a member of the core's catalogue, which the
     * core's own source would grant.
     *
     * <p>Takes the names rather than the bean, so that each refusal can be
     * observed against a name that breaks it, without the service.
     */
    public static void requireOwnPermissions(List<String> permissions) {
        Set<String> core = corePermissions();
        for (String permission : permissions) {
            if (permission.isBlank() || core.contains(permission)) {
                throw new IllegalStateException("The build declares the permission '"
                    + permission + "'. A permission a build checks without a call of its own "
                    + "is one of its own, never one of the core's catalogue (REA-0027 D29 (2)).");
            }
        }
    }

    /** The wire names of the core's catalogue of permissions. */
    private static Set<String> corePermissions() {
        return Arrays.stream(DispatchPermission.values()).map(DispatchPermission::wireName)
            .collect(Collectors.toSet());
    }

    /** Refuses an argument of an added call outside {@code fields}, twice, undescribed or unchecked. */
    private static void requireCheckedFields(AddedCall call) {
        Set<String> seen = new HashSet<>();
        for (Argument argument : call.fields()) {
            if (!argument.isField() || !seen.add(argument.name())) {
                throw new IllegalStateException(call.call() + " declares '" + argument.name()
                    + "' outside fields or twice. An added call declares its own arguments "
                    + "under fields, each once.");
            }
            boolean checked = switch (argument.type()) {
                case Argument.STRING -> argument.itemPattern() == null;
                case Argument.BOOLEAN, Argument.OBJECT -> argument.values().isEmpty();
                case Argument.ARRAY -> argument.values().isEmpty();
                default -> false;
            };
            if (!checked || argument.elements() != null) {
                throw new IllegalStateException(call.call() + " declares '" + argument.name()
                    + "' as " + argument.type() + " in a form the core does not check for an "
                    + "added call.");
            }
        }
        if (!call.fields().isEmpty()) {
            requireDescribedArguments(call.call(), call.fields());
        }
    }

    /**
     * Refuses two calls declared under one name.
     *
     * <p>Takes the names rather than the enum, for the reason {@link
     * #requireDescribedArguments} takes a list: the real declaration cannot be
     * made to carry a duplicate at runtime.
     */
    public static void requireDistinctNames(List<String> calls) {
        List<String> seen = new ArrayList<>();
        for (String call : calls) {
            if (seen.contains(call)) {
                throw new IllegalStateException(
                    "two calls are declared as '" + call + "'. A tool list is flat, "
                        + "so a duplicate name is a call one of whose declarations no "
                        + "caller can reach.");
            }
            seen.add(call);
        }
    }

    /** Refuses a call declared without a description; takes the text, as above. */
    public static void requireDescribed(String call, String description) {
        if (description == null || description.isBlank()) {
            throw new IllegalStateException(
                call + " is declared without a description. The description is "
                    + "the only thing a caller with no skill has to go on.");
        }
    }

    /**
     * Refuses a description over {@link #DESCRIPTION_BUDGET} characters.
     *
     * <p>Takes the name and the text rather than the constant, so the refusal
     * can be observed against a text over the budget; the real declaration is
     * a constant that cannot be made too long at runtime.
     */
    public static void requireWithinBudget(String call, String description) {
        if (description.length() > DESCRIPTION_BUDGET) {
            throw new IllegalStateException(
                call + "'s description has " + description.length() + " characters, over the "
                    + "budget of " + DESCRIPTION_BUDGET + ". What explains one argument stands "
                    + "at that argument.");
        }
    }

    /**
     * Refuses a call whose arguments cannot be explained to a caller.
     *
     * <p>An argument's description is not documentation: it is the {@code
     * what} of the {@code ARGUMENT_MISSING} pattern, so an argument declared
     * without one produces the refusal "dispatch_commission needs title: ."
     * — a sentence that stops exactly where the caller needed it to start.
     *
     * <p>A call with no arguments at all is refused for the neighbouring
     * reason: its input schema would be an empty closed object, and the check
     * that refuses an undeclared argument would have nothing to compare
     * against.
     *
     * <p>Takes the call's name and its arguments rather than the enum
     * constant, for the reason {@link RefusalCatalogueGuard#requireComplete(Map)}
     * takes a map: the real declaration is a constant that cannot be made
     * broken at runtime, so a check that only ever saw it could never be
     * OBSERVED refusing. A guard nobody has watched fail is a description of a
     * guard.
     */
    public static void requireDescribedArguments(String call, List<Argument> arguments) {
        if (arguments.isEmpty()) {
            throw new IllegalStateException(
                call + " is declared with no arguments. Its input schema would be an "
                    + "empty closed object, and the check that names an undeclared "
                    + "argument would have no declaration to name instead.");
        }
        for (Argument argument : arguments) {
            if (argument.description() == null || argument.description().isBlank()) {
                throw new IllegalStateException(
                    call + " declares '" + argument.name() + "' without a description. "
                        + "The description is what an ARGUMENT_MISSING refusal says the "
                        + "value IS, and without it the refusal stops where the caller "
                        + "needed it to start.");
            }
            Argument.Elements elements = argument.elements();
            if (elements != null) {
                requireDescribedArguments(call, elements.members());
            }
        }
    }
}
