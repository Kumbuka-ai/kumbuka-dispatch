/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import ai.kumbuka.dispatch.contract.Contract;
import ai.kumbuka.dispatch.domain.InstanceCall;
import ai.kumbuka.dispatch.domain.TaskCall;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every remedy and every step of {@code next} the running service serves is
 * worded as the act the caller takes (DEC-0043 R21).
 *
 * <p>The complement of {@code PositivePhrasingLintTest}, which reads the
 * bundle files: this reads what the bundles render, from the running
 * application, so a text that reached a caller by some other way than its
 * bundle file would be read here too. Same words, same rule, no exceptions.
 * The remedies are read twice: as the service serves them, and as the
 * contract copy declares them ({@link Contract#remedyOf}), which is what a
 * caller is promised.
 *
 * <p>The steps are every step a {@code next} list can carry, for every call
 * of the catalogue of REA-0010 and REA-0026: each of the thirty-nine calls is either a step
 * -- the step of a task or of an instance the kernel can name open, on either
 * surface -- or in the list {@link #NEVER_A_STEP} written here with its
 * reason, and the two together are the catalogue ({@link ProbeCatalogue}).
 *
 * <p>Red probe, observed: against the catalogue before the amendment of
 * 2026-10-13 this turned red on {@code CURSOR_MALFORMED} ("repeat the query
 * without after") and {@code CURSOR_FOREIGN} ("... or without after"), and on
 * the sentence of {@code claim_next} ("... without naming one"); against the
 * branch before the bundles of 2026-10-15 it turned red on the first step
 * after a claim ("the claim did not return it").
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class RemedyIsAnInstructionIT {

    /** The words of DEC-0043 R21, whole and in any case. */
    private static final Pattern NEGATION = Pattern.compile(
        "\\b(not|never|no|none|nothing|nobody|neither|nor|cannot|without|avoid|unless|"
            + "refrain)\\b|n't\\b|\\binstead\\s+of\\b", Pattern.CASE_INSENSITIVE);

    /**
     * The calls of the catalogue no {@code next} list names, each with why:
     * a step is a call on the object an answer is about, and these are not.
     */
    static final Map<String, String> NEVER_A_STEP = Map.ofEntries(
        Map.entry("start", "starts an instance: there is no object yet to name it as a step on"),
        Map.entry("create", "creates a task: there is no task yet to name it as a step on"),
        Map.entry("read", "a read is open to every reader of the scope, and is no step of the "
            + "work"),
        Map.entry("query", "lists a selector, not one object"),
        Map.entry("read_trace", "a read is open to every reader of the scope, and is no step "
            + "of the work"),
        Map.entry("read_definition", "reads a selector's definition, not one object"),
        Map.entry("read_free_fields", "a read is open to every reader of the scope, and is no "
            + "step of the work"),
        Map.entry("tag_detach", "the steps of a task name the attaching of a tag, and a tag "
            + "attached is detached by the caller who knows its name"),
        Map.entry("read_appendices", "a read is open to every reader of the scope, and is no "
            + "step of the work"),
        Map.entry("define", "writes a version of a selector's type, not a step on one object"),
        Map.entry("activate", "puts a version of a selector's type in force, not a step on one "
            + "object"));

    @Test
    void every_remedy_of_the_catalogue_is_worded_as_the_act_to_take() {
        Map<String, String> served = new LinkedHashMap<>();
        for (RefusalCode.Declared declared : RefusalCode.catalogue().values()) {
            served.put(declared.code().name(), declared.remedy());
        }
        assertThat(served).hasSize(RefusalCode.values().length);
        assertThat(negated(served)).as("remedies the service serves that say what not to do")
            .isEmpty();

        Map<String, String> promised = new LinkedHashMap<>();
        for (String reason : Contract.declaredReasons()) {
            promised.put(reason, Contract.remedyOf(reason));
        }
        assertThat(promised).as("the contract copy declares a remedy for each reason")
            .isNotEmpty().doesNotContainValue(null);
        assertThat(negated(promised)).as("remedies the contract copy declares that say what "
            + "not to do").isEmpty();
    }

    /**
     * The sentence of every step a {@code next} list can carry: one per call
     * the kernel can name open on a task or on an instance -- the first entry
     * after a claim and the read of the answer for whoever may confirm it
     * among them -- on both surfaces.
     */
    @Test
    void every_step_of_next_is_described_as_the_act_it_takes() {
        Map<String, String> sentences = new LinkedHashMap<>();
        for (Surface surface : Surface.values()) {
            List<NextList.Step> steps = new ArrayList<>(NextList.ofTask(
                List.of(TaskCall.values()), surface));
            steps.addAll(NextList.of(List.of(InstanceCall.values()), surface));
            steps.forEach(step -> sentences.merge(step.call(), step.does(),
                (one, other) -> one + " / " + other));
        }

        Set<String> stepped = new TreeSet<>();
        sentences.keySet().forEach(call -> stepped.add(call.replaceFirst("^dispatch_", "")));
        Set<String> catalogue = new TreeSet<>();
        ProbeCatalogue.all().forEach(call -> catalogue.add(call.name()));
        assertThat(stepped).as("a call that is no step is listed as such, with its reason")
            .doesNotContainAnyElementsOf(NEVER_A_STEP.keySet());
        Set<String> covered = new TreeSet<>(stepped);
        covered.addAll(NEVER_A_STEP.keySet());
        assertThat(covered).as("every call of the catalogue is a step of next, or is listed as "
            + "none, and nothing beside the catalogue is a step").isEqualTo(catalogue);

        assertThat(negated(sentences)).as("steps of next described by what they do not do")
            .isEmpty();
    }

    /** The red state of the rule, observed on every build. */
    @Test
    void the_rule_reports_a_text_that_says_what_not_to_do() {
        assertThat(negated(Map.of("claim", "Takes up this task; you become its holder.",
                "release", "Gives the task back without a remark.",
                "accept", "Do not accept an answer you haven't read.")))
            .as("RED STATE, observed: a sentence with 'without', and one with 'not' and n't")
            .containsOnlyKeys("release", "accept");
    }

    /** The texts among those given that say what not to do, by their key. */
    private static Map<String, String> negated(Map<String, String> texts) {
        Map<String, String> negated = new LinkedHashMap<>();
        texts.forEach((key, text) -> {
            if (NEGATION.matcher(text).find()) {
                negated.put(key, text);
            }
        });
        return negated;
    }
}
