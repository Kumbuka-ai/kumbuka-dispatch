/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.repository.DefinitionRepository;
import ai.kumbuka.dispatch.repository.InstanceRepository;
import ai.kumbuka.dispatch.repository.TaskRepository;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import jakarta.inject.Inject;
import jakarta.transaction.TransactionSynchronizationRegistry;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * A test double of the additional store: it records every act it is called
 * for, with the transaction it is called in and the rows the core has
 * written under that act by then, as that transaction sees them, and every
 * version {@code define} calls it for, with the transaction and the rows of
 * the version it was handed; armed, it fails with {@link #FAILURE}. Asked
 * for the added members of a stored version, at the entries of its schema or
 * at its activities, it answers those a test hands it, as stored, and none
 * where no test hands any (REA-0027 D28 (2), D30 (1)).
 *
 * <p>An alternative without a priority, enabled only by the profiles of
 * {@link ReplaceablePartsIT}, {@link DefinitionSeamIT}, {@link CoreStepSeamIT}
 * (and so {@link ActivityMembersSeamIT}) and {@link AddedCallSeamIT}
 * (REA-0026 D26).
 */
@Alternative
@ApplicationScoped
public class ReplacedAdditionalStorage implements ControlFieldAdditionalStorage {

    /** The failure an armed double raises. */
    static final String FAILURE = "the additional store refuses this act";

    /**
     * One act the double was called for.
     *
     * @param kind        the kind of the act
     * @param fields      the names of the fields of the checked values, in their order
     * @param transaction the key of the transaction the call ran in; absent outside one
     * @param coreRows    the single values and the lists the core had written under the act
     */
    record Call(String kind, List<String> fields, Object transaction, int coreRows) {
    }

    /**
     * One version {@code define} called the double for.
     *
     * @param number      the number of the version written
     * @param fields      the names of the fields of the version, as written, in their order
     * @param acts        the acts the version carried in the transaction of the call;
     *                    -1 where no scope is watched
     * @param added       the members added to the entries, as handed over
     * @param transaction the key of the transaction the call ran in; absent outside one
     */
    record DefinitionCall(int number, List<String> fields, int acts,
                          DefinitionService.Added added, Object transaction) {
    }

    @Inject TransactionSynchronizationRegistry transactions;
    @Inject DefinitionRepository definitions;
    @Inject TaskRepository tasks;
    @Inject InstanceRepository instances;

    private final List<Call> calls = new CopyOnWriteArrayList<>();
    private final List<DefinitionCall> definitionCalls = new CopyOnWriteArrayList<>();
    private volatile boolean armed;
    private volatile @Nullable UUID watchedScope;
    private volatile List<Map<String, Object>> stored = List.of();
    private volatile List<Map<String, Object>> storedAtActivities = List.of();

    @Override
    public void store(Act act, List<CheckedField> values) {
        int rows = tasks.writtenBy(act.scopeId(), act.id()).size()
            + instances.listsWrittenBy(act.scopeId(), act.id()).size();
        Object key = transactions.getTransactionKey();
        calls.add(new Call(act.kind(), values.stream().map(value -> value.field().name()).toList(),
            key == null ? "none" : key, rows));
        if (armed) {
            throw new IllegalStateException(FAILURE);
        }
    }

    @Override
    public void storeDefinition(DefinitionRepository.Declared version,
                                DefinitionService.Define sent) {
        Object key = transactions.getTransactionKey();
        UUID scope = watchedScope;
        int acts = scope == null ? -1
            : definitions.nextActSequence(scope, version.version().id()) - 1;
        definitionCalls.add(new DefinitionCall(version.version().version(),
            version.fields().stream().map(ControlField::name).toList(), acts, sent.added(),
            key == null ? "none" : key));
        if (armed) {
            throw new IllegalStateException(FAILURE);
        }
    }

    @Override
    public List<Map<String, Object>> definitionMembers(DefinitionRepository.Declared version) {
        return stored;
    }

    @Override
    public List<Map<String, Object>> activityMembers(DefinitionRepository.Declared version) {
        return storedAtActivities;
    }

    /** Answers these added members, one map per entry of the schema, for every later read. */
    void answerMembers(List<Map<String, Object>> members) {
        stored = List.copyOf(members);
    }

    /**
     * Answers these added members at the activities for every later read, as
     * handed: one map per activity, or as many as a test hands to probe a
     * defective answer.
     */
    void answerActivityMembers(List<Map<String, Object>> members) {
        storedAtActivities = List.copyOf(members);
    }

    /** Counts the acts of every later version called for in this scope. */
    void watch(UUID scope) {
        watchedScope = scope;
    }

    /** Every version called for since the last reset, in the order called. */
    List<DefinitionCall> definitionCalls() {
        return List.copyOf(definitionCalls);
    }

    /** Every act called for since the last reset, in the order called. */
    List<Call> calls() {
        return List.copyOf(calls);
    }

    /** Fails every later call, or none. */
    void arm(boolean failing) {
        armed = failing;
    }

    void reset() {
        calls.clear();
        definitionCalls.clear();
        watchedScope = null;
        armed = false;
        stored = List.of();
        storedAtActivities = List.of();
    }
}
