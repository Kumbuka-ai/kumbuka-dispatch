/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.repository;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import jakarta.persistence.TypedQuery;
import jakarta.persistence.metamodel.Type;
import org.hibernate.type.descriptor.java.InstantJavaType;
import org.hibernate.type.descriptor.jdbc.TimestampUtcAsOffsetDateTimeJdbcType;
import org.hibernate.type.internal.BasicTypeImpl;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A JPQL statement a listing assembles from the conditions it narrows by:
 * its text, line by line, and the parameters each line binds. Every value
 * travels as a parameter and never in the text, which holds only the names
 * this package writes.
 */
final class Statement {

    /**
     * The type a value of a datetime field is bound as where a listing
     * compares it, by {@link #putValue} and in the keyset of a sort: an
     * instant handed to the driver as an offset date and time in UTC, as the
     * column maps it ({@code TypedValue}), not through {@code
     * java.sql.Timestamp} (REA-0026 D29). An instant bound without it takes
     * the provider's default for an instant where it is not told the column's
     * type: observed on the
     * row-value comparison of a continued page sorted by a datetime, where the
     * page after a cursor at 0001-01-01T00:00:00.000Z, descending, listed the
     * instance the cursor named once more ({@code ControlFieldConformanceIT}).
     */
    static final Type<Instant> DATETIME = new BasicTypeImpl<>(InstantJavaType.INSTANCE,
        TimestampUtcAsOffsetDateTimeJdbcType.INSTANCE);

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

    /**
     * Binds a value of a control field a line compares: an instant, the value
     * of a datetime, as {@link #DATETIME}, every other value as it is.
     */
    void putValue(String name, Object value) {
        parameters.put(name, value instanceof Instant instant ? new Datetime(instant) : value);
    }

    /** The statement as a query of the entity manager, every parameter bound. */
    <T> TypedQuery<T> query(EntityManager em, Class<T> type) {
        TypedQuery<T> query = em.createQuery(text.toString(), type);
        parameters.forEach((name, value) -> {
            if (value instanceof Datetime datetime) {
                bindDatetime(query, name, datetime.instant());
            } else {
                query.setParameter(name, value);
            }
        });
        return query;
    }

    /** Binds the value of a datetime field to the parameter named, as {@link #DATETIME}. */
    @SuppressWarnings("unchecked")
    static void bindDatetime(Query query, String name, Instant instant) {
        query.unwrap(org.hibernate.query.Query.class).setParameter(name, instant, DATETIME);
    }

    /** The value of a datetime field among the parameters, bound as {@link #DATETIME}. */
    private record Datetime(Instant instant) {
    }
}
