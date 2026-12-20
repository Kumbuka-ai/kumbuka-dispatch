/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The members a build adds to the declaration of {@code create} and of
 * {@code start} that arrived with a call, by their declared names and unread
 * (REA-0029 D10): the form check hands them on as the caller sent them, and
 * the core reads none of them. It hands them to the check of the added
 * members before anything is written ({@link AddedMembersCheck}), and those
 * of the task and of the instance it wrote to the additional store of the
 * added members ({@link AddedMembersStorage}).
 *
 * <p>A value is as the service read it from the wire: JSON objects as maps,
 * arrays as lists, strings, booleans, and every number as an exact decimal; a
 * member not sent is absent, never {@code null}.
 *
 * @param task     the members added to the creation of a task, in their declared
 *                 order; empty for a start, and where none arrived
 * @param instance the members added to the start of an instance, in their declared
 *                 order; empty for a create with a parent, and where none arrived
 */
public record AddedMembers(Map<String, Object> task, Map<String, Object> instance) {

    private static final AddedMembers NONE = new AddedMembers(Map.of(), Map.of());

    public AddedMembers {
        task = Collections.unmodifiableMap(new LinkedHashMap<>(task));
        instance = Collections.unmodifiableMap(new LinkedHashMap<>(instance));
    }

    /** No member arrived: what every call of the community build hands in. */
    public static AddedMembers none() {
        return NONE;
    }

    /** Whether no member arrived. */
    public boolean isEmpty() {
        return task.isEmpty() && instance.isEmpty();
    }

    /**
     * Every member that arrived, in the order of the declaration: those of the
     * task before those of the instance, whatever order the caller sent them in.
     */
    public Map<String, Object> all() {
        Map<String, Object> all = new LinkedHashMap<>(task);
        all.putAll(instance);
        return Collections.unmodifiableMap(all);
    }
}
