/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Locale;

/**
 * The answer to the bundle of an {@code ask} (REA-0010 D25, D36, D37; data
 * model A.5 "Question and answer"): {@code answered} with an entry per question
 * answered, or {@code declined} with none.
 *
 * <p>An answer is decided against the youngest bundle of its task, which only
 * the task's lock makes certain, so the rules of an answer against its bundle
 * are a {@link Check} the call hands in and the kernel applies once the lock,
 * the state and the token have let the call through (D36). What the check
 * answers is held to its bundle again here before anything is written: every
 * entry answers a question of that bundle, each once, and names only options
 * of its question, so no answer meets a key of the store first ({@link
 * #heldTo}).
 *
 * @param outcome how the bundle was answered
 * @param entries the questions answered, each with its options and its text;
 *                none for {@link Outcome#DECLINED}
 */
public record Reply(Outcome outcome, List<Entry> entries) {

    /** How a bundle was answered, as the store writes it in {@code act.answer_outcome}. */
    public enum Outcome {
        /** With an entry per question answered, held to the bundle. */
        ANSWERED,
        /** Without an answer; always admitted, whatever the questions require (D25). */
        DECLINED;

        /** The outcome as the store and the surface write it. */
        public String wireName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * One question of the bundle an answer answers, as the store holds it.
     *
     * @param id               the question's surrogate
     * @param identifier       the asker's identifier of it
     * @param place            its place in the bundle, from 1
     * @param selection        how many of its options an answer chooses
     * @param required         whether it needs an answer
     * @param freeTextAdmitted whether an answer may be free text
     * @param options          the options it offers, in their order; none for {@link
     *                         Question.Selection#NONE}
     */
    public record Asked(long id, String identifier, int place, Question.Selection selection,
                        boolean required, boolean freeTextAdmitted, List<Offered> options) {

        public Asked {
            options = List.copyOf(options);
        }
    }

    /**
     * One option a question offers, as the store holds it.
     *
     * @param id         the option's surrogate
     * @param identifier the asker's identifier of it
     */
    public record Offered(long id, String identifier) {
    }

    /**
     * The answer to one question.
     *
     * @param question the question answered
     * @param options  the options chosen, each once, all of the question
     * @param text     the text of the answer; absent where none was given,
     *                 and then none is written (D37)
     */
    public record Entry(Asked question, List<Offered> options, @Nullable String text) {

        public Entry {
            options = List.copyOf(options);
        }
    }

    /**
     * The rules of an answer against the bundle it answers (D25, D36),
     * applied by the kernel under the task's lock. It answers the reply, or
     * refuses the answer, typed, naming the part by its path and no value.
     */
    @FunctionalInterface
    public interface Check {

        /**
         * The reply the answer makes to its bundle.
         *
         * @param bundle the questions of the youngest {@code ask} of the task, in their order
         */
        Reply against(List<Asked> bundle);
    }

    public Reply {
        entries = List.copyOf(entries);
    }

    /**
     * The reply, held to the bundle it answers: a declined one carries no
     * entry, every entry answers a question of the bundle and each question
     * once, and names options of its question alone, each once. A reply
     * beyond that is a defect of the check that made it, never a refusal.
     *
     * @throws IllegalStateException where the reply is not one of this bundle
     */
    Reply heldTo(List<Asked> bundle) {
        if (outcome == Outcome.DECLINED && !entries.isEmpty()) {
            throw new IllegalStateException("a declined answer carries no entry");
        }
        if (entries.stream().map(Entry::question).distinct().count() != entries.size()) {
            throw new IllegalStateException("an answer answers each question once");
        }
        for (Entry entry : entries) {
            if (!bundle.contains(entry.question())) {
                throw new IllegalStateException("an answer answers a question of its bundle");
            }
            if (!entry.question().options().containsAll(entry.options())
                    || entry.options().stream().distinct().count() != entry.options().size()) {
                throw new IllegalStateException("an answer names options of its question, "
                    + "each once");
            }
        }
        return this;
    }
}
