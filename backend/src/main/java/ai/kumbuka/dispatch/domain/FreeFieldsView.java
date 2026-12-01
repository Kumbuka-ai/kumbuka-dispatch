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
 * The documents of free fields of one object, as {@code read_free_fields}
 * answers them (C6.1, D15, D39): the object as a call on it answers it, and
 * its documents by name, each as it was given. A document the object lacks
 * is absent, never empty.
 *
 * @param object    the task or the instance read, as a call on it answers it
 * @param documents the documents by name: {@code commission} and {@code
 *                  return} of a task, {@code start} and {@code return} of an
 *                  instance
 * @param <T>       a {@link TaskView} or an {@link InstanceView}
 */
public record FreeFieldsView<T>(T object, Map<String, Map<String, Object>> documents) {

    public FreeFieldsView {
        documents = Collections.unmodifiableMap(new LinkedHashMap<>(documents));
    }

    /** The fields of the answer: the documents by name, in their order (C7.1). */
    public Map<String, Object> fields() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(documents));
    }
}
