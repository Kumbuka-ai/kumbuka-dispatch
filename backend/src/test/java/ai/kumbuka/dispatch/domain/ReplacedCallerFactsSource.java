/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import org.jspecify.annotations.Nullable;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * A test double of the source of the facts of a call (REA-0027 D26): it
 * answers the caller's subject and the names of the permissions it holds,
 * and beside them {@link #OUTSIDE}, a name outside the core's catalogue;
 * armed, it answers no facts or facts of {@link #FOREIGN}. It records every
 * call and the facts it answered.
 *
 * <p>An alternative without a priority, enabled only by {@link
 * ReadFilterSeamProfile} and the profile of {@link DeliveriesFilterSeamIT}
 * (REA-0026 D26).
 */
@Alternative
@ApplicationScoped
public class ReplacedCallerFactsSource implements CallerFactsSource {

    /** A name of a right the core's catalogue does not carry. */
    static final String OUTSIDE = "zz-right-outside-the-catalogue";

    /** The subject the double answers where it is armed to answer another one. */
    static final String FOREIGN = "zz-foreign-subject-6620";

    /** What the double answers. */
    enum Answer { FACTS, NONE, ANOTHER_SUBJECT }

    /**
     * One call of the source.
     *
     * @param answered the facts it answered; absent where it answered none
     */
    record Call(String subject, UUID scopeId, String scope, @Nullable CallerFacts answered) {
    }

    private final List<Call> calls = new CopyOnWriteArrayList<>();
    private volatile Answer answer = Answer.FACTS;

    @Override
    public @Nullable CallerFacts facts(Actor caller, UUID scopeId, String scope) {
        Set<String> rights = new HashSet<>(Set.of(OUTSIDE));
        caller.permissions().forEach(permission -> rights.add(permission.wireName()));
        CallerFacts answered = switch (answer) {
            case FACTS -> new CallerFacts(caller.subject(), rights);
            case NONE -> null;
            case ANOTHER_SUBJECT -> new CallerFacts(FOREIGN, rights);
        };
        calls.add(new Call(caller.subject(), scopeId, scope, answered));
        return answered;
    }

    /** Answers as given from now on. */
    void arm(Answer answer) {
        this.answer = answer;
    }

    /** Every call since the last reset, in the order made. */
    List<Call> calls() {
        return List.copyOf(calls);
    }

    /** Answers the facts again and forgets the calls. */
    void reset() {
        calls.clear();
        answer = Answer.FACTS;
    }
}
