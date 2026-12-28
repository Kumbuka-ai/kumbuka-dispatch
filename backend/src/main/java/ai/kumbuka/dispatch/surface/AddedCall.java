/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import ai.kumbuka.dispatch.domain.AddedInstanceCall;
import ai.kumbuka.dispatch.domain.Instance;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

/**
 * One call a replaceable part adds to an instance, as the part declares it
 * (REA-0029 D12 (3); ADR-0053/C2, C10), and as the surface carries it beside
 * the core's calls ({@link DeclaredCall}).
 *
 * <p>The part declares the arguments under {@code fields}; the core puts the
 * two every added call takes at the top level before them: {@code address},
 * the instance the call is made on, and {@code idempotency_key} (C10.4). Its
 * answer is the instance, as every act on an instance answers it, and its
 * refusals are those every writing call on an instance shares, the reuse of
 * an idempotency key, and those the part names. Which declarations the core
 * serves is held at the start of the service ({@link
 * SurfaceDeclaration#requireServableAdded}).
 *
 * @param name        the call's name on REST, in colon notation after the
 *                    address of an instance; on the assistant surface it is
 *                    prefixed {@code dispatch_}, as every call is
 * @param permission  the name of the one permission the call checks about its
 *                    caller, over the scope it addresses; a name the part
 *                    declares, never a member of the core's catalogue of
 *                    permissions (D15 (2))
 * @param effectClass the form its HTTP request takes, by the router's name
 * @param text        what the call does, as the declaration and the tool list
 *                    carry it
 * @param fields      the arguments the call takes under {@code fields}, in
 *                    the form every call declares its arguments
 * @param does        what the call does, as {@code next} names it
 * @param states      the states of an instance in which the call is offered;
 *                    the closed state is none, and naming it refuses the start
 * @param refusals    the reasons the part refuses the call for beyond those
 *                    every call on an instance shares
 */
public record AddedCall(String name, String permission, EffectClass effectClass,
                        Supplier<String> text, List<Argument> fields,
                        Supplier<String> does, Set<Instance.State> states,
                        Set<RefusalCode> refusals) implements DeclaredCall {

    /** The argument that names the instance the call is made on. */
    static final String ADDRESS = "address";

    /** The argument of the idempotency key (C10.4). */
    static final String IDEMPOTENCY_KEY = "idempotency_key";

    public AddedCall {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(permission, "permission");
        Objects.requireNonNull(effectClass, "effectClass");
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(does, "does");
        fields = List.copyOf(fields);
        states = states.isEmpty() ? Set.of() : Set.copyOf(EnumSet.copyOf(states));
        refusals = refusals.isEmpty() ? Set.of() : Set.copyOf(EnumSet.copyOf(refusals));
    }

    /** A call a part added, by its declared name, as {@code surface} names it. */
    static VerbName verbName(String name, Surface surface) {
        return VerbName.of(surface == Surface.MCP ? ProcessVerb.PREFIX + name : name);
    }

    @Override
    public String verb() {
        return name;
    }

    @Override
    public String call() {
        return ProcessVerb.PREFIX + name;
    }

    @Override
    public String on(Surface surface) {
        return surface == Surface.MCP ? call() : name;
    }

    @Override
    public VerbName verbName(Surface surface) {
        return verbName(name, surface);
    }

    @Override
    public AnswerShape answerShape() {
        return AnswerShape.INSTANCE;
    }

    @Override
    public String description() {
        return text.get();
    }

    /** The address and the idempotency key at the top level, then the part's under {@code fields}. */
    @Override
    public List<Argument> arguments() {
        List<Argument> arguments = new ArrayList<>(List.of(
            Argument.top(ADDRESS, Argument.STRING, () -> Texts.arguments().instanceAddress()),
            Argument.top(IDEMPOTENCY_KEY, Argument.STRING, Argument.UNSET,
                () -> Texts.arguments().addedCallIdempotencyKey())));
        arguments.addAll(fields);
        return List.copyOf(arguments);
    }

    @Override
    public List<Argument> topArguments() {
        return arguments().stream().filter(argument -> !argument.isField()).toList();
    }

    @Override
    public List<Argument> fieldArguments() {
        return fields;
    }

    @Override
    public boolean hasFields() {
        return !fields.isEmpty();
    }

    @Override
    public Optional<Argument> argument(String name) {
        return topArguments().stream().filter(a -> a.name().equals(name)).findFirst();
    }

    @Override
    public Optional<Argument> field(String name) {
        return fields.stream().filter(a -> a.name().equals(name)).findFirst();
    }

    @Override
    public Argument declared(String name) {
        return argument(name).orElseThrow(() ->
            new IllegalStateException(call() + " declares no " + name));
    }

    /**
     * Those every call of its effect class shares, the reuse of an
     * idempotency key, and those the part names. {@code ROLE_INSUFFICIENT} is
     * among those every call shares, and answers besides a refusal the part
     * gives with a reason of its own ({@link AddedCalls.Made#refuse}).
     */
    @Override
    public Set<RefusalCode> refusals() {
        Set<RefusalCode> all = ProcessVerb.shared(effectClass);
        all.add(RefusalCode.IDEMPOTENCY_KEY_REUSED);
        all.addAll(refusals);
        return Collections.unmodifiableSet(all);
    }

    /** No: a call a part added writes, and its permission is none of the core's reads. */
    @Override
    public boolean readPermission() {
        return false;
    }

    /** The call as the kernel decides whether it is open on an instance. */
    AddedInstanceCall instanceCall() {
        return new AddedInstanceCall(name, permission, states, does);
    }
}
