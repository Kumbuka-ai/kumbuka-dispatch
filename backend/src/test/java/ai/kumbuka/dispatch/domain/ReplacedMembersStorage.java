/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.repository.TaskRepository;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import jakarta.inject.Inject;
import jakarta.transaction.TransactionSynchronizationRegistry;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * A test double of the additional store of the added members: it records
 * every task and every instance it is called for, with the members, the
 * transaction it is called in and whether the core had written the row by
 * then, as that transaction sees it; it keeps the members of each by its key
 * for {@link ReplacedMembersReader}; armed, it fails with {@link #FAILURE}
 * and keeps nothing, at every call or, armed for the task alone, only at
 * {@link #storeTask} (REA-0029 D10).
 *
 * <p>An alternative without a priority, enabled only by the profile of
 * {@link CommissionSeamIT} (REA-0026 D26).
 */
@Alternative
@ApplicationScoped
public class ReplacedMembersStorage implements AddedMembersStorage {

    /** The failure an armed double raises. */
    static final String FAILURE = "the additional store of the added members refuses this call";

    /**
     * One object the double was called for.
     *
     * @param object      {@code task} or {@code instance}
     * @param placed      the task or the instance as handed over
     * @param members     the members as handed over
     * @param transaction the key of the transaction the call ran in; {@code none} outside one
     * @param written     whether the core's row of the object was there in that transaction
     */
    record Call(String object, Object placed, Map<String, Object> members, Object transaction,
                boolean written) {
    }

    @Inject TransactionSynchronizationRegistry transactions;
    @Inject TaskRepository tasks;

    private final List<Call> calls = new CopyOnWriteArrayList<>();
    private final Map<Long, Map<String, Object>> taskMembers = new ConcurrentHashMap<>();
    private final Map<Long, Map<String, Object>> instanceMembers = new ConcurrentHashMap<>();
    private volatile boolean armed;
    private volatile boolean taskArmed;

    @Override
    public void storeTask(PlacedTask task, Map<String, Object> members) {
        calls.add(new Call("task", task, Map.copyOf(members), transaction(),
            tasks.task(task.scopeId(), task.id()).isPresent()));
        if (armed || taskArmed) {
            throw new IllegalStateException(FAILURE);
        }
        taskMembers.put(task.id(), Map.copyOf(members));
    }

    @Override
    public void storeInstance(PlacedInstance instance, Map<String, Object> members) {
        calls.add(new Call("instance", instance, Map.copyOf(members), transaction(),
            tasks.instance(instance.scopeId(), instance.id()).isPresent()));
        if (armed) {
            throw new IllegalStateException(FAILURE);
        }
        instanceMembers.put(instance.id(), Map.copyOf(members));
    }

    private Object transaction() {
        Object key = transactions.getTransactionKey();
        return key == null ? "none" : key;
    }

    /** What the double keeps of a task, by its key; empty where it keeps nothing. */
    Map<String, Object> ofTask(long id) {
        return taskMembers.getOrDefault(id, Map.of());
    }

    /** What the double keeps of an instance, by its key; empty where it keeps nothing. */
    Map<String, Object> ofInstance(long id) {
        return instanceMembers.getOrDefault(id, Map.of());
    }

    /** Every object called for since the last reset, in the order called. */
    List<Call> calls() {
        return List.copyOf(calls);
    }

    /** Fails every later call, or none. */
    void arm(boolean failing) {
        armed = failing;
    }

    /** Fails every later call for a task, or none; a call for an instance is kept. */
    void armTask(boolean failing) {
        taskArmed = failing;
    }

    void reset() {
        calls.clear();
        armed = false;
        taskArmed = false;
    }
}
