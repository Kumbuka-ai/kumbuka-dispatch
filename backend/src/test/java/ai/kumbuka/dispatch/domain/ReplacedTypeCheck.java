/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.repository.DefinitionRepository;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BrokenBarrierException;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * A test double of the type check: it records the values of every act it is
 * asked about, and answers the refusal a test arms it with, no refusal at all
 * where a test admits every value, as a replaced check without the bound of
 * the community default would, or the community default's answer where
 * neither is set. It records every version {@code define} asks it about in
 * the same way, with the number of versions the watched selector had in the
 * transaction of the call, and answers the refusal of a definition a test arms
 * it with, none where a test admits every version, or the community default's
 * answer (REA-0027 D7, D22), and the selector and scope it was told where
 * {@code define} asks it in the form that tells them (REA-0027 D29 (2)).
 * Paired, a definition it is asked about first waits for a second one to be
 * asked as well, at most {@link #PAIR_WAIT_SECONDS} seconds, before it counts
 * the versions, so that two calls whose checks can run at once both count
 * before either writes.
 *
 * <p>An alternative without a priority, enabled only by the profiles of
 * {@link ReplaceablePartsIT}, {@link DefinitionSeamIT}, {@link CoreStepSeamIT}
 * and {@code DefinitionCheckRefusalsIT}, so every other test of the suite meets the
 * community default (REA-0026 D26).
 */
@Alternative
@ApplicationScoped
public class ReplacedTypeCheck implements ControlFieldTypeCheck {

    /** The longest a paired definition waits for the second one, in seconds. */
    static final int PAIR_WAIT_SECONDS = 5;

    /**
     * One version {@code define} asked about.
     *
     * @param version  the version as the service handed it in
     * @param versions the versions the watched selector had in the transaction
     *                 of the call; -1 where none is watched
     * @param selector the selector and scope the check was told; absent where
     *                 it was asked without them
     */
    record DefinitionCall(DefinitionService.Define version, int versions,
                          @Nullable DefinedSelector selector) {
    }

    @Inject DefinitionRepository definitions;

    private final ControlFieldTypeCheck community = new CommunityControlFieldTypeCheck();
    private final List<Map<String, Object>> calls = new CopyOnWriteArrayList<>();
    private final List<DefinitionCall> definitionCalls = new CopyOnWriteArrayList<>();
    private volatile @Nullable FieldRefusal armed;
    private volatile boolean admitting;
    private volatile @Nullable DefinitionRefusal armedDefinition;
    private volatile boolean admittingDefinitions;
    private volatile @Nullable UUID watchedScope;
    private volatile long watchedSelector;
    private volatile @Nullable CyclicBarrier pair;

    @Override
    public List<FieldRefusal> refusals(DefinitionRepository.Declared version,
                                       List<ContractField> contract, Map<String, Object> values) {
        calls.add(new LinkedHashMap<>(values));
        FieldRefusal refusal = armed;
        if (refusal != null) {
            return List.of(refusal);
        }
        return admitting ? List.of() : community.refusals(version, contract, values);
    }

    @Override
    public CheckedNode checked(DefinitionRepository.Declared version, ControlField field,
                               Object value) {
        return community.checked(version, field, value);
    }

    @Override
    public List<DefinitionRefusal> definitionRefusals(DefinitionService.Define version) {
        return definition(null, version);
    }

    @Override
    public List<DefinitionRefusal> definitionRefusals(DefinedSelector selector,
                                                      DefinitionService.Define version) {
        return definition(selector, version);
    }

    private List<DefinitionRefusal> definition(@Nullable DefinedSelector selector,
                                               DefinitionService.Define version) {
        awaitPair();
        UUID scope = watchedScope;
        definitionCalls.add(new DefinitionCall(version, scope == null ? -1
            : definitions.versionsOf(scope, watchedSelector).size(), selector));
        DefinitionRefusal refusal = armedDefinition;
        if (refusal != null) {
            return List.of(refusal);
        }
        return admittingDefinitions ? List.of() : community.definitionRefusals(version);
    }

    /** Every version {@code define} asked about since the last reset, in the order asked. */
    List<DefinitionCall> definitionCalls() {
        return List.copyOf(definitionCalls);
    }

    /** Answers the refusal given to every later definition; none answers as the default. */
    public void armDefinition(@Nullable DefinitionRefusal refusal) {
        armedDefinition = refusal;
    }

    /** Answers no refusal to every later definition not armed with one, or the default's again. */
    void admitDefinitions(boolean all) {
        admittingDefinitions = all;
    }

    /**
     * Waits for the partner of a paired definition, at most {@link
     * #PAIR_WAIT_SECONDS} seconds; one that does not come, or came and
     * went, ends the wait.
     */
    private void awaitPair() {
        CyclicBarrier barrier = pair;
        if (barrier == null) {
            return;
        }
        try {
            barrier.await(PAIR_WAIT_SECONDS, TimeUnit.SECONDS);
        } catch (TimeoutException | BrokenBarrierException alone) {
            // The partner was not asked in time: this definition goes on alone.
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    /** Pairs the next two definitions asked about, or none. */
    void pair(boolean paired) {
        pair = paired ? new CyclicBarrier(2) : null;
    }

    /** Counts the versions of this selector at every later definition asked about. */
    void watch(UUID scope, long selector) {
        watchedScope = scope;
        watchedSelector = selector;
    }

    /** The values of every act asked about since the last reset, in the order asked. */
    List<Map<String, Object>> calls() {
        return List.copyOf(calls);
    }

    /** Answers the refusal given to every later act; none answers as the community default. */
    void arm(@Nullable FieldRefusal refusal) {
        armed = refusal;
    }

    /** Answers no refusal to every later act that is not armed with one, or the default's again. */
    void admit(boolean all) {
        admitting = all;
    }

    public void reset() {
        calls.clear();
        armed = null;
        admitting = false;
        definitionCalls.clear();
        armedDefinition = null;
        admittingDefinitions = false;
        watchedScope = null;
        pair = null;
    }
}
