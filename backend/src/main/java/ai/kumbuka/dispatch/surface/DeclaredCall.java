/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * One call of the surface as the declaration, the tool list and the routes
 * read it, whether the core declares it ({@link ProcessVerb}) or a
 * replaceable part added it ({@link AddedCall}; REA-0029 D12 (3)): the one
 * view over both, so that an added call is carried as a core call is.
 */
public interface DeclaredCall {

    /** The name on REST, without a prefix. */
    String verb();

    /** The name on the assistant surface, prefixed {@code dispatch_}: the call's identity. */
    String call();

    /** The name this call goes by on one surface. */
    String on(Surface surface);

    /** The call as {@code surface} names it, as a text addressed to a caller or a log line may carry it. */
    VerbName verbName(Surface surface);

    /** The form its HTTP request takes, by the router's name for it. */
    EffectClass effectClass();

    /** The shape of the call's answer. */
    AnswerShape answerShape();

    /** What the call does. */
    String description();

    /** The arguments the call takes, in their declared order. */
    List<Argument> arguments();

    /** The arguments that travel at the top level. */
    List<Argument> topArguments();

    /** The arguments that travel under {@code fields}. */
    List<Argument> fieldArguments();

    /** Whether the call carries a {@code fields} object at all. */
    boolean hasFields();

    /** The declared top-level argument of this name; empty where there is none. */
    Optional<Argument> argument(String name);

    /** The declared argument of this name under {@code fields}; empty where there is none. */
    Optional<Argument> field(String name);

    /** The declared top-level argument of this name; a defect where there is none. */
    Argument declared(String name);

    /** The reasons a refusal of this call may name. */
    Set<RefusalCode> refusals();

    /**
     * Whether the one permission the call checks is a read permission: a
     * caller holding read permissions alone is refused another with {@code
     * SCOPE_READ_ONLY} (C8.7).
     */
    boolean readPermission();
}
