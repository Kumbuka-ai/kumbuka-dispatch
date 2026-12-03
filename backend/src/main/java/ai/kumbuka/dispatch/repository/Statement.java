/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.repository;

import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A JPQL statement a listing assembles from the conditions it narrows by:
 * its text, line by line, and the parameters each line binds. Every value
 * travels as a parameter and never in the text, which holds only the names
 * this package writes.
 */
final class Statement {

    private final StringBuilder text;
    private final Map<String, Object> parameters = new LinkedHashMap<>();

    Statement(String head) {
        this.text = new StringBuilder(head);
    }

    /** Appends a line of the statement. */
    void line(String line) {
        text.append(line);
    }

    /** Binds a parameter a line names. */
    void put(String name, Object value) {
        parameters.put(name, value);
    }

    /** The statement as a query of the entity manager, every parameter bound. */
    <T> TypedQuery<T> query(EntityManager em, Class<T> type) {
        TypedQuery<T> query = em.createQuery(text.toString(), type);
        parameters.forEach(query::setParameter);
        return query;
    }
}
