/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.adapter.payload;

import ai.kumbuka.dispatch.domain.Question;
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
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The form check of the bundle of an {@code ask}: the one place that holds a
 * bundle to the form of D34 and the bounds of D25 (C1.2), against the members
 * {@code questions} declares for its elements (D35) and the bounds of {@link
 * Question}.
 *
 * <p>Every departure is refused here, typed, before the call reaches the
 * kernel, so that none meets a constraint of the store first: a part that is
 * missing as {@code ARGUMENT_MISSING}, a key a question or an option does not
 * declare as {@code ARGUMENT_UNKNOWN} with the members it declares, and every
 * other as {@code ARGUMENT_INVALID}. Each refusal names the path of the part,
 * such as {@code fields.questions[2].options[0].label}, and never a value the
 * caller sent. A length counts code points, as the store's {@code
 * char_length} does. JSON {@code null} is a part not sent (C7.4).
 */
final class BundleForm {

    private static final String ID = "id";
    private static final String TEXT = "text";
    private static final String SELECTION = "selection";
    private static final String REQUIRED = "required";
    private static final String OPTIONS = "options";
    private static final String FREE_TEXT = "free_text";
    private static final String LABEL = "label";

    /** The value of {@code free_text} that admits free text. */
    private static final String ALLOWED = "allowed";

    private final VerbName call;
    private final Argument questions;

    private BundleForm(VerbName call, Argument questions) {
        this.call = call;
        this.questions = questions;
    }

    /**
     * The questions of a bundle, read in their form, or the refusal of the
     * first part outside it.
     *
     * @param questions the declared argument {@code questions}, with its elements
     * @param value     what arrived under {@code fields.questions}; absent where nothing did
     */
    static List<Question> questions(VerbName call, Argument questions, @Nullable Object value) {
        return new BundleForm(call, questions).read(value);
    }

    private List<Question> read(@Nullable Object value) {
        ArgumentPath path = ArgumentPath.of(questions);
        if (value == null) {
            throw new SurfaceException(Refusal.argumentMissing(call, path));
        }
        if (!(value instanceof List<?> list) || list.size() < Question.MIN_QUESTIONS
                || list.size() > Question.MAX_QUESTIONS) {
            throw invalid(path, Form.QUESTIONS);
        }
        Argument.Elements elements = elementsOf(questions);
        Set<String> identifiers = new HashSet<>();
        List<Question> read = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            ArgumentPath at = path.at(i);
            Map<String, Object> question = object(at, elements, list.get(i));
            String id = identifier(at.member(elements.member(ID)), question.get(ID));
            if (!identifiers.add(id)) {
                throw invalid(at.member(elements.member(ID)), Form.REPEATED);
            }
            read.add(question(at, elements, question, id));
        }
        return List.copyOf(read);
    }

    /** One question, its identifier read: its text, selection, requiredness, options and free text. */
    private Question question(ArgumentPath at, Argument.Elements elements,
                              Map<String, Object> question, String id) {
        String text = text(at.member(elements.member(TEXT)), question.get(TEXT),
            Question.MAX_TEXT, Form.QUESTION_TEXT);
        Argument selectionMember = elements.member(SELECTION);
        Question.Selection selection = Question.Selection.valueOf(
            oneOf(at.member(selectionMember), selectionMember, question.get(SELECTION))
                .toUpperCase(Locale.ROOT));
        boolean required = flag(at.member(elements.member(REQUIRED)), question.get(REQUIRED));
        Argument optionsMember = elements.member(OPTIONS);
        Argument freeTextMember = elements.member(FREE_TEXT);
        ArgumentPath optionsAt = at.member(optionsMember);
        ArgumentPath freeTextAt = at.member(freeTextMember);
        Object freeText = question.get(FREE_TEXT);
        if (selection == Question.Selection.NONE) {
            if (question.get(OPTIONS) != null) {
                throw invalid(optionsAt, Form.SELECTION_NONE);
            }
            if (freeText != null && !ALLOWED.equals(oneOf(freeTextAt, freeTextMember, freeText))) {
                throw invalid(freeTextAt, Form.SELECTION_NONE);
            }
            return new Question(id, text, selection, required, true, List.of());
        }
        List<Question.Option> options = options(optionsAt, optionsMember, question.get(OPTIONS));
        if (freeText == null) {
            throw new SurfaceException(Refusal.argumentMissing(call, freeTextAt));
        }
        boolean admitted = ALLOWED.equals(oneOf(freeTextAt, freeTextMember, freeText));
        return new Question(id, text, selection, required, admitted, options);
    }

    /** The options of a question with a selection: their number, and each in its form. */
    private List<Question.Option> options(ArgumentPath path, Argument member,
                                          @Nullable Object value) {
        if (value == null) {
            throw new SurfaceException(Refusal.argumentMissing(call, path));
        }
        if (!(value instanceof List<?> list) || list.size() < Question.MIN_OPTIONS
                || list.size() > Question.MAX_OPTIONS) {
            throw invalid(path, Form.OPTIONS);
        }
        Argument.Elements elements = elementsOf(member);
        Set<String> identifiers = new HashSet<>();
        Set<String> labels = new HashSet<>();
        List<Question.Option> read = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            ArgumentPath at = path.at(i);
            Map<String, Object> option = object(at, elements, list.get(i));
            ArgumentPath idAt = at.member(elements.member(ID));
            String id = identifier(idAt, option.get(ID));
            if (!identifiers.add(id)) {
                throw invalid(idAt, Form.REPEATED);
            }
            ArgumentPath labelAt = at.member(elements.member(LABEL));
            String label = text(labelAt, option.get(LABEL), Question.MAX_LABEL,
                Form.OPTION_LABEL);
            if (!labels.add(label)) {
                throw invalid(labelAt, Form.REPEATED);
            }
            read.add(new Question.Option(id, label));
        }
        return List.copyOf(read);
    }

    private Map<String, Object> object(ArgumentPath at, Argument.Elements elements,
                                       @Nullable Object value) {
        return object(call, at, elements, value);
    }

    /**
     * An element of a list of objects: an object whose keys are the members
     * its declaration names; a member sent as {@code null} is one not sent.
     * The entries of an answer are read the same way ({@link AnswerForm}).
     */
    static Map<String, Object> object(VerbName call, ArgumentPath at, Argument.Elements elements,
                                      @Nullable Object value) {
        if (!(value instanceof Map<?, ?> map)) {
            throw new SurfaceException(Refusal.argumentInvalid(call, at, Form.OBJECT));
        }
        Map<String, Object> members = new LinkedHashMap<>();
        for (Map.Entry<?, ?> member : map.entrySet()) {
            if (member.getValue() == null) {
                continue;
            }
            String name = String.valueOf(member.getKey());
            if (elements.members().stream().noneMatch(m -> m.name().equals(name))) {
                throw new SurfaceException(Refusal.argumentUnknown(call, true,
                    at.members(elements.members())));
            }
            members.put(name, member.getValue());
        }
        return members;
    }

    /** A required identifier of a question or an option, in the form of D34. */
    private String identifier(ArgumentPath at, @Nullable Object value) {
        String text = string(at, value);
        if (!Question.IDENTIFIER_FORM.matcher(text).matches()) {
            throw invalid(at, Form.IDENTIFIER);
        }
        return text;
    }

    /** A required text of 1 to the most characters given, counted as the store counts them. */
    private String text(ArgumentPath at, @Nullable Object value, int most, Form form) {
        String text = string(at, value);
        int length = Question.length(text);
        if (length < 1 || length > most) {
            throw invalid(at, form);
        }
        return text;
    }

    /** A required value of the closed set the member declares. */
    private String oneOf(ArgumentPath at, Argument member, @Nullable Object value) {
        String text = string(at, value);
        if (!member.valueNames().contains(text)) {
            throw invalid(at, Form.ONE_OF);
        }
        return text;
    }

    /** A required string. */
    private String string(ArgumentPath at, @Nullable Object value) {
        if (value == null) {
            throw new SurfaceException(Refusal.argumentMissing(call, at));
        }
        if (!(value instanceof String text)) {
            throw invalid(at, Form.STRING);
        }
        return text;
    }

    /** A required flag, without a default (D34). */
    private boolean flag(ArgumentPath at, @Nullable Object value) {
        if (value == null) {
            throw new SurfaceException(Refusal.argumentMissing(call, at));
        }
        if (!(value instanceof Boolean flag)) {
            throw invalid(at, Form.BOOLEAN);
        }
        return flag;
    }

    private SurfaceException invalid(ArgumentPath at, Form form) {
        return new SurfaceException(Refusal.argumentInvalid(call, at, form));
    }

    /** The members a list of objects declares for its elements; a defect where it declares none. */
    static Argument.Elements elementsOf(Argument list) {
        Argument.Elements elements = list.elements();
        if (elements == null) {
            throw new IllegalStateException(list.name() + " declares no elements");
        }
        return elements;
    }
}
