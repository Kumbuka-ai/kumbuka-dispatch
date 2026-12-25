/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.repository;

import ai.kumbuka.dispatch.domain.PageCursor;
import ai.kumbuka.dispatch.domain.PageRequest;
import ai.kumbuka.dispatch.domain.SortKey;
import jakarta.persistence.Query;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.List;

/**
 * The keyset of a listing: where a page continues, in which order, and how
 * many rows it reads (ADR-0049, C9.3). The one place of the service that
 * states it.
 *
 * <p>The keyset is a row-value comparison on the sort's columns with the
 * address always last, so the order is total within a selector and a page
 * continues exactly after the position its cursor names. A page reads one row
 * more than it holds; that row's presence is what says a next page exists,
 * without counting.
 *
 * <p>Five listings state it, each against the alias of what it lists: the
 * tasks of a selector against {@code t}, whose address is the number of its
 * instance and its sub; the instances of a selector against {@code i}, whose
 * address is its number; the instances of a selector with a value in force of
 * one control field against {@code v}, the row of that value, by the value
 * and then the number of its instance; the instances without such a value
 * against {@code i} again, by their number alone (D41, D42); and the acts of
 * an instance against {@code a}, whose address is its sequence. The acts of an
 * instance are timed strictly increasing in their sequence (D29), so both
 * sorts of them read the acts in the order of their sequence. Every listing
 * of tasks and instances walks an index of V7 or V1 whose columns are the
 * ones named here, in their order.
 */
final class KeysetClause {

    private static final String CREATED = "kc";
    private static final String NUMBER = "kn";
    private static final String SUB = "ks";
    private static final String VALUE = "kv";
    private static final String INSTANCE_NUMBER = "i.number";

    /** What a listing lists, and so the alias and the columns of its keyset. */
    private enum Listed { TASKS, INSTANCES, ACTS, VALUED, UNVALUED }

    private final boolean descending;
    private final boolean byCreation;
    private final Listed listed;
    private final String valueColumn;

    private KeysetClause(boolean descending, boolean byCreation, Listed listed, String valueColumn) {
        this.descending = descending;
        this.byCreation = byCreation;
        this.listed = listed;
        this.valueColumn = valueColumn;
    }

    /** The keyset of the page of tasks a listing asks for. */
    static KeysetClause ofTasks(PageRequest page) {
        return new KeysetClause(descending(page), page.sort() == SortKey.CREATED_AT,
            Listed.TASKS, "");
    }

    /** The keyset of the page of instances a listing asks for, by the address or by creation. */
    static KeysetClause ofInstances(PageRequest page) {
        return new KeysetClause(descending(page), page.sort() == SortKey.CREATED_AT,
            Listed.INSTANCES, "");
    }

    /**
     * The keyset of the first part of a page of instances sorted by a control
     * field: the rows of the values in force of that field, by the value the
     * column named holds, then the number of the instance.
     *
     * @param column the path of the typed column of the value, below the alias {@code v}
     */
    static KeysetClause ofValued(PageRequest page, String column) {
        return new KeysetClause(descending(page), false, Listed.VALUED, column);
    }

    /**
     * The keyset of the second part of a page of instances sorted by a
     * control field: the instances without a value in force of that field,
     * by their number, in the direction of the sort.
     */
    static KeysetClause ofUnvalued(PageRequest page) {
        return new KeysetClause(descending(page), false, Listed.UNVALUED, "");
    }

    /** The keyset of the page of the acts of an instance a trace asks for. */
    static KeysetClause ofActs(PageRequest page) {
        return new KeysetClause(descending(page), page.sort() == SortKey.CREATED_AT,
            Listed.ACTS, "");
    }

    private static boolean descending(PageRequest page) {
        return page.direction() == SortKey.Direction.DESC;
    }

    /** The rows a page reads: one more than it holds. */
    static int rowsRead(PageRequest page) {
        return page.pageSize() + 1;
    }

    /** The columns of the keyset, in their order, the address last. */
    private List<String> columns() {
        return switch (listed) {
            case TASKS -> byCreation ? List.of("t.createdAt", "t.instanceNumber", "t.sub")
                : List.of("t.instanceNumber", "t.sub");
            case INSTANCES -> byCreation ? List.of("i.createdAt", INSTANCE_NUMBER)
                : List.of(INSTANCE_NUMBER);
            case VALUED -> List.of("v." + valueColumn, "v.instanceNumber");
            case UNVALUED -> List.of(INSTANCE_NUMBER);
            case ACTS -> byCreation ? List.of("a.at", "a.sequence") : List.of("a.sequence");
        };
    }

    /** The parameters of the keyset, in the order of its columns. */
    private List<String> parameters() {
        return switch (listed) {
            case TASKS -> byCreation ? List.of(CREATED, NUMBER, SUB) : List.of(NUMBER, SUB);
            case INSTANCES, ACTS -> byCreation ? List.of(CREATED, NUMBER) : List.of(NUMBER);
            case VALUED -> List.of(VALUE, NUMBER);
            case UNVALUED -> List.of(NUMBER);
        };
    }

    /** The conjunct that continues after a position, as a line of the statement. */
    String after() {
        String op = descending ? "<" : ">";
        List<String> columns = columns();
        List<String> parameters = parameters().stream().map(p -> ":" + p).toList();
        if (columns.size() == 1) {
            return "  AND " + columns.get(0) + " " + op + " " + parameters.get(0) + "\n";
        }
        return "  AND (" + String.join(", ", columns) + ") " + op + " ("
            + String.join(", ", parameters) + ")\n";
    }

    /** The order of the listing, the address last. */
    String orderBy() {
        String direction = descending ? " DESC" : " ASC";
        return "ORDER BY " + String.join(", ", columns().stream()
            .map(column -> column + direction).toList()) + "\n";
    }

    /**
     * Binds the position {@link #after} continues from: for an act its
     * sequence, which the position carries as its number, and its time; for a
     * task the number of its instance, its sub and its time of creation; for
     * an instance its number and its time of creation.
     */
    void bind(Query query, PageCursor.Position position) {
        if (listed == Listed.ACTS) {
            // The read of the trace refuses a sequence beyond four bytes first.
            query.setParameter(NUMBER, Math.toIntExact(position.number()));
        } else {
            query.setParameter(NUMBER, position.number());
        }
        if (listed == Listed.TASKS) {
            query.setParameter(SUB, position.sub());
        }
        if (byCreation) {
            query.setParameter(CREATED, position.createdAt());
        }
    }

    /**
     * Binds the position of an instance sorted by a control field: its
     * number, and in the first part of the page the value of the field, typed.
     *
     * @param typed the value in the type of its column, a datetime bound as
     *              {@link Statement#DATETIME}; absent in the second part
     */
    void bind(Query query, long number, @Nullable Object typed) {
        query.setParameter(NUMBER, number);
        if (listed == Listed.VALUED && typed instanceof Instant instant) {
            Statement.bindDatetime(query, VALUE, instant);
        } else if (listed == Listed.VALUED) {
            query.setParameter(VALUE, typed);
        }
    }
}
