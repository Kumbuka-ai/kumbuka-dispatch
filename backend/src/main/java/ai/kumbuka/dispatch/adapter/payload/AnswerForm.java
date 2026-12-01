/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.adapter.payload;

import ai.kumbuka.dispatch.domain.Question;
import ai.kumbuka.dispatch.domain.Reply;
import ai.kumbuka.dispatch.surface.Argument;
import ai.kumbuka.dispatch.surface.ArgumentPath;
import ai.kumbuka.dispatch.surface.Form;
import ai.kumbuka.dispatch.surface.Refusal;
import ai.kumbuka.dispatch.surface.SurfaceException;
import ai.kumbuka.dispatch.surface.VerbName;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The check of the answer to a bundle: the one place that holds an answer to
 * the form of D36 and to the rules of D25 and D36 against its bundle, beside
 * {@link BundleForm}, which holds the bundle of an {@code ask} to its form.
 *
 * <p>In two steps, because the second needs what the first may not wait for.
 * {@link #read} takes the form of {@code fields.answers} before anything else
 * is read (C1.2, C1.3): a list of at most eight objects, each closed against
 * the members {@code answers} declares for its elements (D35) -- {@code
 * question} required, {@code options} a list of strings, {@code text} a string
 * of at least one character. {@link #against} holds the answer to the
 * youngest bundle of its task, which the kernel reads under the task's lock
 * and hands in only once the state and the token let the call through (D36):
 * {@code declined} carries no entries and is admitted whatever the questions
 * require; for {@code answered} every entry names a question of the bundle by
 * its identifier, each question once, with exactly one option for {@code one},
 * one or more for {@code many}, none and a text for {@code none}, each option
 * once and by its identifier, never its label, a text only where the question
 * admits free text, and every required question has an entry.
 *
 * <p>Every departure is refused here, typed, so that none meets a key of the
 * store first: a part that is missing as {@code ARGUMENT_MISSING}, a key an
 * entry does not declare as {@code ARGUMENT_UNKNOWN} with the members it
 * declares, an option the question does not offer or a text it does not admit
 * as {@code OPTION_UNOFFERED}, and every other as {@code ARGUMENT_INVALID}.
 * Each refusal names the path of the part, such as {@code
 * fields.answers[1].options[0]}, and never a value the caller sent: no
 * identifier, no label, no text. A required question left without an entry is
 * named by its place in the bundle, as the path its ask sent it under. JSON
 * {@code null} is a part not sent (C7.4).
 */
final class AnswerForm implements Reply.Check {

    private static final String QUESTION = "question";
    private static final String OPTIONS = "options";
    private static final String TEXT = "text";

    /**
     * One entry of an answer, read in its form.
     *
     * @param at       the path of the entry
     * @param question the identifier of the question it answers
     * @param options  the identifiers of the options it names; absent where none arrived
     * @param text     its text, of at least one character; absent where none arrived
     */
    private record Given(ArgumentPath at, String question, @Nullable List<String> options,
                         @Nullable String text) {
    }

    private final VerbName call;
    private final ArgumentPath answers;
    private final Argument.Elements elements;
    private final Argument asked;
    private final Reply.Outcome outcome;

    /** The entries as they arrived; absent where {@code fields.answers} did not arrive. */
    private final @Nullable List<Given> given;

    private AnswerForm(VerbName call, Argument answers, Argument asked, Reply.Outcome outcome,
                       @Nullable List<Given> given) {
        this.call = call;
        this.answers = ArgumentPath.of(answers);
        this.elements = BundleForm.elementsOf(answers);
        this.asked = asked;
        this.outcome = outcome;
        this.given = given;
    }

    /**
     * The answer, read in its form, or the refusal of the first part outside
     * it; its rules against the bundle wait for {@link #against}.
     *
     * @param answers the declared argument {@code answers}, with its elements
     * @param asked   the declared argument {@code questions} of {@code ask}, under
     *                which a question is named by its place
     * @param value   what arrived under {@code fields.answers}; absent where nothing did
     */
    static AnswerForm read(VerbName call, Argument answers, Argument asked,
                           Reply.Outcome outcome, @Nullable Object value) {
        if (value == null) {
            return new AnswerForm(call, answers, asked, outcome, null);
        }
        ArgumentPath path = ArgumentPath.of(answers);
        if (!(value instanceof List<?> list) || list.size() > Question.MAX_QUESTIONS) {
            throw new SurfaceException(Refusal.argumentInvalid(call, path, Form.ANSWERS));
        }
        Argument.Elements elements = BundleForm.elementsOf(answers);
        List<Given> read = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            read.add(entry(call, path.at(i), elements, list.get(i)));
        }
        return new AnswerForm(call, answers, asked, outcome, List.copyOf(read));
    }

    /** One entry in its form: a closed object with its question, options and text. */
    private static Given entry(VerbName call, ArgumentPath at, Argument.Elements elements,
                               @Nullable Object value) {
        Map<String, Object> entry = BundleForm.object(call, at, elements, value);
        ArgumentPath questionAt = at.member(elements.member(QUESTION));
        Object question = entry.get(QUESTION);
        if (question == null) {
            throw new SurfaceException(Refusal.argumentMissing(call, questionAt));
        }
        return new Given(at, string(call, questionAt, question),
            options(call, at.member(elements.member(OPTIONS)), entry.get(OPTIONS)),
            text(call, at.member(elements.member(TEXT)), entry.get(TEXT)));
    }

    /** The identifiers an entry names: a list of strings; absent where none arrived. */
    private static @Nullable List<String> options(VerbName call, ArgumentPath at,
                                                  @Nullable Object value) {
        if (value == null) {
            return null;
        }
        if (!(value instanceof List<?> list)) {
            throw new SurfaceException(Refusal.argumentInvalid(call, at, Form.LIST_OF_STRINGS));
        }
        List<String> read = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            if (!(list.get(i) instanceof String option)) {
                throw new SurfaceException(Refusal.argumentInvalid(call, at.at(i),
                    Form.LIST_OF_STRINGS));
            }
            read.add(option);
        }
        return List.copyOf(read);
    }

    /** The text of an entry: a string of at least one character; absent where none arrived. */
    private static @Nullable String text(VerbName call, ArgumentPath at, @Nullable Object value) {
        if (value == null) {
            return null;
        }
        String text = string(call, at, value);
        if (text.isEmpty()) {
            throw new SurfaceException(Refusal.argumentInvalid(call, at, Form.ANSWER_TEXT));
        }
        return text;
    }

    private static String string(VerbName call, ArgumentPath at, Object value) {
        if (!(value instanceof String text)) {
            throw new SurfaceException(Refusal.argumentInvalid(call, at, Form.STRING));
        }
        return text;
    }

    // ======================================================================
    // Against the bundle
    // ======================================================================

    @Override
    public Reply against(List<Reply.Asked> bundle) {
        if (outcome == Reply.Outcome.DECLINED) {
            if (given != null) {
                throw invalid(answers, Form.ANSWERS_DECLINED);
            }
            return new Reply(Reply.Outcome.DECLINED, List.of());
        }
        Map<String, Reply.Asked> byIdentifier = new LinkedHashMap<>();
        bundle.forEach(question -> byIdentifier.put(question.identifier(), question));
        Set<Reply.Asked> answered = new HashSet<>();
        List<Reply.Entry> entries = new ArrayList<>();
        for (Given entry : given == null ? List.<Given>of() : given) {
            ArgumentPath questionAt = entry.at().member(elements.member(QUESTION));
            Reply.Asked question = byIdentifier.get(entry.question());
            if (question == null) {
                throw invalid(questionAt, Form.QUESTION_UNASKED);
            }
            if (!answered.add(question)) {
                throw invalid(questionAt, Form.ANSWER_REPEATED);
            }
            entries.add(new Reply.Entry(question, chosen(entry, question),
                admitted(entry, question)));
        }
        for (Reply.Asked question : bundle) {
            if (question.required() && !answered.contains(question)) {
                throw new SurfaceException(Refusal.requiredUnanswered(call, answers,
                    ArgumentPath.of(asked, question.place() - 1)));
            }
        }
        return new Reply(Reply.Outcome.ANSWERED, entries);
    }

    /**
     * The options an entry chooses: as many as the selection of its question
     * takes, each once, each one the question offers by its identifier.
     */
    private List<Reply.Offered> chosen(Given entry, Reply.Asked question) {
        ArgumentPath at = entry.at().member(elements.member(OPTIONS));
        List<String> named = entry.options();
        if (named == null) {
            if (question.selection() != Question.Selection.NONE) {
                throw new SurfaceException(Refusal.argumentMissing(call, at));
            }
            return List.of();
        }
        boolean counted = switch (question.selection()) {
            case NONE -> named.isEmpty();
            case ONE -> named.size() == 1;
            case MANY -> !named.isEmpty();
        };
        if (!counted) {
            throw invalid(at, Form.ANSWER_OPTIONS);
        }
        Set<String> seen = new HashSet<>();
        List<Reply.Offered> chosen = new ArrayList<>();
        for (int i = 0; i < named.size(); i++) {
            ArgumentPath optionAt = at.at(i);
            String identifier = named.get(i);
            if (!seen.add(identifier)) {
                throw invalid(optionAt, Form.ANSWER_REPEATED);
            }
            chosen.add(question.options().stream()
                .filter(offered -> offered.identifier().equals(identifier))
                .findFirst()
                .orElseThrow(() -> new SurfaceException(
                    Refusal.optionUnoffered(call, optionAt, false))));
        }
        return List.copyOf(chosen);
    }

    /**
     * The text of an entry, where its question admits free text: required for
     * a question answered in free text alone; absent where none was given.
     */
    private @Nullable String admitted(Given entry, Reply.Asked question) {
        ArgumentPath at = entry.at().member(elements.member(TEXT));
        String text = entry.text();
        if (text == null) {
            if (question.selection() == Question.Selection.NONE) {
                throw new SurfaceException(Refusal.argumentMissing(call, at));
            }
            return null;
        }
        if (!question.freeTextAdmitted()) {
            throw new SurfaceException(Refusal.optionUnoffered(call, at, true));
        }
        return text;
    }

    private SurfaceException invalid(ArgumentPath at, Form form) {
        return new SurfaceException(Refusal.argumentInvalid(call, at, form));
    }
}
