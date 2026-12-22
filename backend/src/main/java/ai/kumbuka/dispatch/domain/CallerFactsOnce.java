/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import org.jspecify.annotations.Nullable;

import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * The facts of one call, asked of the source the first time the read filter
 * needs them and kept for the rest of the call, so the source is asked at
 * most once per call and not at all by a call that does not ask the filter
 * (REA-0027 D26).
 *
 * <p>An answer that is absent or names another subject than the caller's
 * fails the call as an {@link IllegalStateException}, which the surface
 * answers as an unexpected failure; its message names neither the subject nor
 * a right, and the log of an unexpected failure carries class names alone.
 */
final class CallerFactsOnce implements Supplier<CallerFacts> {

    private final CallerFactsSource source;
    private final Actor caller;
    private final UUID scopeId;
    private final String scope;
    private @Nullable CallerFacts facts;

    CallerFactsOnce(CallerFactsSource source, Actor caller, UUID scopeId, String scope) {
        this.source = Objects.requireNonNull(source, "source");
        this.caller = caller;
        this.scopeId = scopeId;
        this.scope = scope;
    }

    @Override
    public CallerFacts get() {
        if (facts == null) {
            CallerFacts answered = source.facts(caller, scopeId, scope);
            if (answered == null) {
                throw new IllegalStateException("the source of the facts of a call answered none");
            }
            if (!caller.subject().equals(answered.subject())) {
                throw new IllegalStateException(
                    "the source of the facts of a call answered another subject than the caller's");
            }
            facts = answered;
        }
        return facts;
    }
}
