/*
 * Copyright (c) 2026-2027 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.repository;

import ai.kumbuka.dispatch.domain.Act;
import ai.kumbuka.dispatch.domain.ControlField;
import ai.kumbuka.dispatch.domain.EnumerationValue;
import ai.kumbuka.dispatch.domain.ExternalReference;
import ai.kumbuka.dispatch.domain.FieldList;
import ai.kumbuka.dispatch.domain.FieldListElement;
import ai.kumbuka.dispatch.domain.FieldValue;
import ai.kumbuka.dispatch.domain.Instance;
import ai.kumbuka.dispatch.domain.InstanceFieldValue;
import ai.kumbuka.dispatch.domain.PageCursor;
import ai.kumbuka.dispatch.domain.PageRequest;
import ai.kumbuka.dispatch.domain.Selector;
import ai.kumbuka.dispatch.domain.Task;
import ai.kumbuka.dispatch.tenancy.TenantBound;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.TypedQuery;
import jakarta.transaction.Transactional;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Every statement the acts on an instance issue against {@code selector},
 * {@code instance}, {@code task} and the rows an act writes beside itself:
 * its return, its references, its field values with their projection, and
 * its content -- and the read of the value of a field in force, which an
 * acceptance carries forward; and the reads of an instance: its references,
 * the values in force with when each was written and accepted, and the
 * return of a closing.
 *
 * <p>JPA lives in this package, refusals stay above it, and an absent row is
 * an empty {@link Optional}. Every statement goes through the ORM, so the
 * tenant discriminator applies to each, and through a transaction the tenancy
 * binding has bound, so the row-level security of the store applies as well.
 * Every statement names the scope beside the tenant the discriminator adds.
 * The one native fragment, the digest of a text a filter by membership
 * compares ({@link #DIGEST}), stands inside such a statement and names no
 * table, so neither layer is passed by.
 *
 * <p>A locking read answers the row as it stands under the lock ({@link
 * #underLock}): the persistence context would otherwise answer an object it
 * read before the lock.
 */
@ApplicationScoped
@TenantBound
public class InstanceRepository {

    private static final String P_SCOPE = "scope";
    private static final String P_INSTANCE = "instance";
    private static final String P_SELECTOR = "selector";
    private static final String P_FIELD = "field";
    private static final String P_SORTED = "sorted";
    private static final String P_SORTED_DECLARATIONS = "sortedDeclarations";
    private static final String AND = " AND ";
    private static final String TEXT_COLUMN = "value.textValue";
    private static final String DATETIME_COLUMN = "value.datetimeValue";
    private static final String TIME_COLUMN = "value.timeValue";
    private static final String DURATION_COLUMN = "value.durationValue";

    @Inject EntityManager em;

    /**
     * A reference an instance carries, by its kind and its value.
     *
     * @param kind  the kind, as the store names it
     * @param value the value, as it was given
     */
    public record ReferenceRow(String kind, String value) {
    }

    /**
     * The value of a field in force for an instance, with when it was
     * written and when it was accepted (D18).
     *
     * @param written    the field value the projection names
     * @param writtenAt  the time of the act that wrote it
     * @param acceptedAt the time of the act that put it in force by an
     *                   acceptance; absent for a value the start or an {@code
     *                   added_call} wrote
     */
    public record ValueRow(FieldValue written, Instant writtenAt, @Nullable Instant acceptedAt) {
    }

    /**
     * The return a closing act gave an instance: its verdict and its label.
     *
     * @param verdict        the verdict; absent where none was given
     * @param outcomeLabelId the outcome label; absent where none was given
     */
    public record ReturnRow(@Nullable String verdict, @Nullable Long outcomeLabelId) {
    }

    /**
     * A reference an act set or ended, by its kind.
     *
     * @param setBy   the act that set it
     * @param endedBy the act that ended it; absent while it holds
     * @param kind    the kind, as the store names it
     */
    public record ReferenceAct(long setBy, @Nullable Long endedBy, String kind) {
    }

    /**
     * The references of an instance that hold, ended by no act, in the order
     * they were set: its trigger, its items and its other references.
     */
    @Transactional
    public List<ReferenceRow> currentReferences(UUID scopeId, long instanceId) {
        return em.createQuery("""
                SELECT r.kind, r.value FROM ExternalReference r
                WHERE r.scopeId = :scope AND r.instanceId = :instance AND r.endedByActId IS NULL
                ORDER BY r.id
                """, Object[].class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter(P_INSTANCE, instanceId)
            .getResultList()
            .stream()
            .map(row -> new ReferenceRow((String) row[0], (String) row[1]))
            .toList();
    }

    /**
     * The values in force for an instance, one per field, in the order the
     * projection took the fields up, each with the time of the act that wrote
     * it and of the act that accepted it.
     */
    @Transactional
    public List<ValueRow> valuesInForce(UUID scopeId, long instanceId) {
        return em.createQuery("""
                SELECT fv, w.at, ac.at
                FROM InstanceFieldValue v
                JOIN FieldValue fv ON fv.id = v.fieldValueId
                JOIN Act w ON w.id = fv.actId
                LEFT JOIN Act ac ON ac.id = v.acceptedByActId
                WHERE v.scopeId = :scope AND v.instanceId = :instance
                ORDER BY v.id
                """, Object[].class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter(P_INSTANCE, instanceId)
            .getResultList()
            .stream()
            .map(row -> new ValueRow((FieldValue) row[0], (Instant) row[1], (Instant) row[2]))
            .toList();
    }

    /**
     * The list in force of a field of an instance, with when it was written
     * and when it was accepted (REA-0026 D22).
     *
     * @param list       the list the start, a delivery whose acceptance put
     *                   values in force, or an {@code added_call} wrote
     * @param writtenAt  the time of the act that wrote it
     * @param acceptedAt the time of the act that put it in force by an
     *                   acceptance; absent for a list the start or an {@code
     *                   added_call} wrote
     */
    public record ListRow(FieldList list, Instant writtenAt, @Nullable Instant acceptedAt) {
    }

    /**
     * The lists in force for an instance, one per field held as a list that
     * the start, an accepted delivery or an {@code added_call} wrote, in the
     * order of their fields: of the lists of a field, the one whose start,
     * acceptance or {@code added_call} came last (DEC-0056/C10; REA-0029 D12
     * (3)). A delivery counts only where the act {@code accept} that refers
     * to it carries {@code values_in_force} true, that is, where its
     * acceptance put values in force (REA-0029 D17 (3)); a delivery accepted
     * where the part asked at {@code accept} answered no leaves the list
     * before it in force. Read from the acts, since an empty list in force
     * has no member to name it.
     */
    @Transactional
    public List<ListRow> listsInForce(UUID scopeId, long instanceId) {
        List<Object[]> rows = em.createQuery("""
                SELECT l, w.at, ac.at
                FROM FieldList l
                JOIN Act w ON w.id = l.actId
                LEFT JOIN Act ac ON ac.scopeId = :scope AND ac.refersToActId = w.id
                    AND ac.kind = :accept AND ac.valuesInForce = true
                WHERE l.scopeId = :scope AND w.scopeId = :scope AND w.instanceId = :instance
                  AND (w.kind IN (:start, :addedCall) OR ac.id IS NOT NULL)
                ORDER BY l.controlFieldId, coalesce(ac.id, w.id)
                """, Object[].class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter(P_INSTANCE, instanceId)
            .setParameter("start", Act.Kind.START.wireName())
            .setParameter("accept", Act.Kind.ACCEPT.wireName())
            .setParameter("addedCall", Act.Kind.ADDED_CALL.wireName())
            .getResultList();
        Map<Long, ListRow> latest = new LinkedHashMap<>();
        for (Object[] row : rows) {
            FieldList list = (FieldList) row[0];
            latest.put(list.controlFieldId(), new ListRow(list, (Instant) row[1],
                (Instant) row[2]));
        }
        return List.copyOf(latest.values());
    }

    /** The lists an act wrote, in the order they were written. */
    @Transactional
    public List<FieldList> listsWrittenBy(UUID scopeId, long actId) {
        return em.createQuery("""
                SELECT l FROM FieldList l WHERE l.scopeId = :scope AND l.actId = :act
                ORDER BY l.id
                """, FieldList.class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter("act", actId)
            .getResultList();
    }

    /** The elements of the lists given, by list, each list in the order of its places. */
    @Transactional
    public List<FieldListElement> elementsOf(UUID scopeId, Collection<Long> listIds) {
        if (listIds.isEmpty()) {
            return List.of();
        }
        return em.createQuery("""
                SELECT e FROM FieldListElement e
                WHERE e.scopeId = :scope AND e.fieldListId IN :lists
                ORDER BY e.fieldListId, e.ordinal
                """, FieldListElement.class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter("lists", listIds)
            .getResultList();
    }

    /**
     * Removes the members of the list in force of a field of an instance, so
     * that the act that puts a new list in force writes its elements as the
     * new set (REA-0026 D4). Under the lock of the instance, which every act
     * on the instance or its tasks takes first.
     */
    @Transactional
    public void removeMembers(UUID scopeId, long instanceId, long controlFieldId) {
        em.createQuery("""
                DELETE FROM InstanceFieldMember m
                WHERE m.scopeId = :scope AND m.instanceId = :instance
                  AND m.controlFieldId = :field
                """)
            .setParameter(P_SCOPE, scopeId)
            .setParameter(P_INSTANCE, instanceId)
            .setParameter(P_FIELD, controlFieldId)
            .executeUpdate();
    }

    /** The return a closing act gave its instance; empty where the act gave none. */
    @Transactional
    public Optional<ReturnRow> returnOf(UUID scopeId, long actId) {
        return em.createQuery("""
                SELECT r.verdict, r.outcomeLabelId FROM InstanceReturn r
                WHERE r.scopeId = :scope AND r.actId = :act
                """, Object[].class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter("act", actId)
            .getResultList()
            .stream()
            .findFirst()
            .map(row -> new ReturnRow((String) row[0], (Long) row[1]));
    }

    /** The references of an instance these acts set or ended, by their kind. */
    @Transactional
    public List<ReferenceAct> referencesOf(UUID scopeId, long instanceId,
                                           Collection<Long> actIds) {
        if (actIds.isEmpty()) {
            return List.of();
        }
        return em.createQuery("""
                SELECT r.setByActId, r.endedByActId, r.kind FROM ExternalReference r
                WHERE r.scopeId = :scope AND r.instanceId = :instance
                  AND (r.setByActId IN :acts OR r.endedByActId IN :acts)
                """, Object[].class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter(P_INSTANCE, instanceId)
            .setParameter("acts", actIds)
            .getResultList()
            .stream()
            .map(row -> new ReferenceAct(((Number) row[0]).longValue(), (Long) row[1],
                (String) row[2]))
            .toList();
    }

    /**
     * The selector of this name in a scope, locked for the caller's
     * transaction: the lock that hands out the numbers of its instances one
     * at a time. A second start under the selector waits here until the first
     * one's transaction ends, and then reads the counter the first moved on.
     */
    @Transactional
    public Optional<Selector> lockSelector(UUID scopeId, String selector) {
        return em.createQuery("""
                SELECT s FROM Selector s WHERE s.scopeId = :scope AND s.name = :selector
                """, Selector.class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter(P_SELECTOR, selector)
            .setLockMode(LockModeType.PESSIMISTIC_WRITE)
            .getResultList()
            .stream()
            .findFirst()
            .map(this::underLock);
    }

    /**
     * The instance of a selector by its number, locked for the caller's
     * transaction: every act on an instance decides on the row as it stands
     * under this lock, the one the writer of its acts takes as well.
     */
    @Transactional
    public Optional<Instance> lockInstance(UUID scopeId, String selector, long number) {
        return bySelectorAndNumber(scopeId, selector, number)
            .setLockMode(LockModeType.PESSIMISTIC_WRITE)
            .getResultList()
            .stream()
            .findFirst()
            .map(this::underLock);
    }

    /**
     * The instance of a selector by its number, without a lock: for a read
     * that decides nothing on it. Empty where the scope holds none.
     */
    @Transactional
    public Optional<Instance> findInstance(UUID scopeId, String selector, long number) {
        return bySelectorAndNumber(scopeId, selector, number).getResultList().stream()
            .findFirst();
    }

    private TypedQuery<Instance> bySelectorAndNumber(UUID scopeId, String selector,
                                                     long number) {
        return em.createQuery("""
                SELECT i FROM Instance i, Selector s
                WHERE s.id = i.selectorId AND s.scopeId = :scope AND i.scopeId = :scope
                  AND s.name = :selector AND i.number = :number
                """, Instance.class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter(P_SELECTOR, selector)
            .setParameter("number", number);
    }

    /**
     * The tasks of an instance that are unfinished, in the order of their
     * sub, locked for the caller's transaction: a task closed by another
     * transaction before the lock is read as it stands, closed, and is no
     * longer among them.
     */
    @Transactional
    public List<Task> lockUnfinishedTasks(UUID scopeId, long instanceId) {
        return em.createQuery("""
                SELECT t FROM Task t
                WHERE t.scopeId = :scope AND t.instanceId = :instance
                ORDER BY t.sub
                """, Task.class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter(P_INSTANCE, instanceId)
            .setLockMode(LockModeType.PESSIMISTIC_WRITE)
            .getResultList()
            .stream()
            .map(this::underLock)
            .filter(Task::unfinished)
            .toList();
    }

    /**
     * The reference of an instance of a kind and value that holds, ended by
     * no act; empty where the instance carries none. At most one holds, by a
     * unique index of the store.
     */
    @Transactional
    public Optional<ExternalReference> currentReference(UUID scopeId, long instanceId,
                                                        ExternalReference.Kind kind,
                                                        String value) {
        return em.createQuery("""
                SELECT r FROM ExternalReference r
                WHERE r.scopeId = :scope AND r.instanceId = :instance
                  AND r.kind = :kind AND r.value = :value AND r.endedByActId IS NULL
                """, ExternalReference.class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter(P_INSTANCE, instanceId)
            .setParameter("kind", kind.wireName())
            .setParameter("value", value)
            .getResultList()
            .stream()
            .findFirst();
    }

    /**
     * The value of a field in force for an instance: its row of the
     * projection (D18); empty where the instance has none for the field. At
     * most one stands, by a unique key of the store. Read under the lock of
     * the instance, which every act on the instance or its tasks takes first.
     */
    @Transactional
    public Optional<InstanceFieldValue> fieldInForce(UUID scopeId, long instanceId,
                                                    long controlFieldId) {
        return em.createQuery("""
                SELECT v FROM InstanceFieldValue v
                WHERE v.scopeId = :scope AND v.instanceId = :instance
                  AND v.controlFieldId = :field
                """, InstanceFieldValue.class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter(P_INSTANCE, instanceId)
            .setParameter(P_FIELD, controlFieldId)
            .getResultList()
            .stream()
            .findFirst();
    }

    /** An instance by its surrogate, without a lock; empty where the scope holds none. */
    @Transactional
    public Optional<Instance> instance(UUID scopeId, long instanceId) {
        return em.createQuery("""
                SELECT i FROM Instance i WHERE i.scopeId = :scope AND i.id = :instance
                """, Instance.class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter(P_INSTANCE, instanceId)
            .getResultList()
            .stream()
            .findFirst();
    }

    /** The name of a control field, which a value in force copies (V7). */
    @Transactional
    public String fieldName(UUID scopeId, long controlFieldId) {
        return em.createQuery("""
                SELECT f.name FROM ControlField f WHERE f.scopeId = :scope AND f.id = :field
                """, String.class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter(P_FIELD, controlFieldId)
            .getSingleResult();
    }

    /** The place of a value in its enumeration, which a choice in force copies (V7, D42). */
    @Transactional
    public int choiceOrdinal(UUID scopeId, long enumerationValueId) {
        return em.createQuery("""
                SELECT ev.ordinal FROM EnumerationValue ev
                WHERE ev.scopeId = :scope AND ev.id = :value
                """, Integer.class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter("value", enumerationValueId)
            .getSingleResult();
    }

    /** The selector of a name in a scope, without a lock; empty where the scope declares none. */
    @Transactional
    public Optional<Selector> selector(UUID scopeId, String selector) {
        return em.createQuery("""
                SELECT s FROM Selector s WHERE s.scopeId = :scope AND s.name = :selector
                """, Selector.class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter(P_SELECTOR, selector)
            .getResultList()
            .stream()
            .findFirst();
    }

    /**
     * The control fields every version of a selector declares, in the order
     * of the versions and of their declaration.
     */
    @Transactional
    public List<ControlField> declaredFields(UUID scopeId, long selectorId) {
        return em.createQuery("""
                SELECT f FROM ControlField f, DefinitionVersion v
                WHERE f.scopeId = :scope AND v.scopeId = :scope
                  AND f.definitionVersionId = v.id AND v.selectorId = :selector
                ORDER BY v.version, f.id
                """, ControlField.class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter(P_SELECTOR, selectorId)
            .getResultList();
    }

    /** The values of the enumerations given, by enumeration and place. */
    @Transactional
    public List<EnumerationValue> enumerationValues(UUID scopeId, Collection<Long> enumerations) {
        if (enumerations.isEmpty()) {
            return List.of();
        }
        return em.createQuery("""
                SELECT ev FROM EnumerationValue ev
                WHERE ev.scopeId = :scope AND ev.enumerationId IN :enumerations
                ORDER BY ev.enumerationId, ev.ordinal
                """, EnumerationValue.class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter("enumerations", enumerations)
            .getResultList();
    }

    // ======================================================================
    // The listing of the instances of a selector
    // ======================================================================

    /**
     * What the store narrows a listing of instances by (D40, D42).
     *
     * @param selectorId the selector the instances belong to, by its surrogate
     * @param state      the state of a listed instance; absent for both
     * @param reference  a reference a listed instance carries; absent for every instance
     * @param fields     the values in force a listed instance carries, one
     *                   entry per field, each matched by any of its alternatives
     */
    public record Narrowing(long selectorId, @Nullable String state,
                            @Nullable Reference reference, List<FieldMatch> fields) {

        public Narrowing {
            fields = List.copyOf(fields);
        }
    }

    /** A reference of an instance by its kind and its value. */
    public record Reference(String kind, String value) {
    }

    /**
     * A control field a listing narrows by, by the name its value in force
     * and the members of its list in force copy: the values a value in force
     * is compared with, one per type the versions declare the name with as a
     * field of one value, and the values a list in force is asked to contain,
     * one per type they declare it with marked many; any one of them matches
     * (REA-0010 D42, REA-0026 D31). Only a value or a member written under one
     * of the declarations given is compared: those the read filter was asked
     * about for the name in this call, so that a declaration of the name put
     * in force after the question decides nothing (REA-0027 D26, D14).
     *
     * @param declarations the surrogates of the declarations of the name the
     *                     read filter was asked about, at least one
     */
    public record FieldMatch(String name, Set<Long> declarations, List<Typed> alternatives,
                             List<Member> members) {

        public FieldMatch {
            declarations = Set.copyOf(declarations);
            alternatives = List.copyOf(alternatives);
            members = List.copyOf(members);
            if (declarations.isEmpty()) {
                throw new IllegalArgumentException("a field match binds to at least one "
                    + "declaration");
            }
            if (alternatives.isEmpty() && members.isEmpty()) {
                throw new IllegalArgumentException("a field match compares at least one value");
            }
        }

        /** A match of values in force alone, with no member to compare. */
        public FieldMatch(String name, Set<Long> declarations, List<Typed> alternatives) {
            this(name, declarations, alternatives, List.of());
        }
    }

    /**
     * A value a list in force of a field is asked to contain, in the type a
     * version declares the field with marked many (REA-0026 D31).
     *
     * @param type  the type of the field, one of {@link #MEMBER_COLUMNS}
     * @param value the value, of the Java type of the type's column
     */
    public record Member(String type, Object value) {

        public Member {
            if (!MEMBER_COLUMNS.containsKey(type)) {
                throw new IllegalArgumentException("no type of a member " + type);
            }
        }
    }

    /**
     * The column of a member each type of the community part compares in,
     * below the alias of the row. Each type has its partial index of V10, the
     * time types theirs of V15, and its name stands in a statement as a
     * constant, so that the planner matches the predicate of that index;
     * text, ref and secret_ref compare through the digest of the index, a
     * datetime, a time and a duration by the value itself (REA-0026 D19, D31).
     */
    static final Map<String, String> MEMBER_COLUMNS = Map.of(
        "boolean", "value.booleanValue", "number", "value.numberValue",
        "date", "value.dateValue", "choice", "value.choiceId",
        "text", TEXT_COLUMN, "ref", TEXT_COLUMN, "secret_ref", TEXT_COLUMN,
        "datetime", DATETIME_COLUMN, "time", TIME_COLUMN, "duration", DURATION_COLUMN);

    /**
     * The digest of a text as the indexes of V10 over {@code text_value}
     * write it, whose one place takes the text: the expression of an index is
     * matched by its text (REA-0026 D19, D31).
     */
    static final String DIGEST = "sha256(replace(?, '\\', '\\\\')::bytea)";

    /**
     * The opening of {@link #DIGEST} as a native fragment of a statement of
     * the persistence layer, which has no form of its own for the cast; the
     * operand follows, then the closing parenthesis.
     */
    private static final String DIGEST_OF = "sql('" + DIGEST.replace("'", "''") + "', ";

    /**
     * A value in the column of its type.
     *
     * @param column the typed column, as {@link #COLUMNS} names it
     * @param value  the value, of the column's Java type
     */
    public record Typed(String column, Object value) {

        public Typed {
            if (!COLUMNS.contains(column)) {
                throw new IllegalArgumentException("no typed column " + column);
            }
        }
    }

    /**
     * The typed columns of a value in force a listing compares or sorts by,
     * below the alias of the row: the five of V4, the place of a choice of
     * V7, and the three of the time types of V15.
     */
    public static final List<String> COLUMNS = List.of("value.booleanValue",
        "value.numberValue", "value.dateValue", TEXT_COLUMN, "value.choiceId",
        "choiceOrdinal", DATETIME_COLUMN, TIME_COLUMN, DURATION_COLUMN);

    /**
     * An instance of a page sorted by a control field, with the value of the
     * field it was listed by.
     *
     * @param value the value, of the column's Java type
     */
    public record Valued(Instance instance, Object value) {
    }

    /**
     * One page's rows of a listing of instances by the address or by
     * creation, after the position the page names: one row more than the page
     * holds. Walks the index of its order, which begins with the tenant, the
     * scope and the selector and ends on the number (V1, V7).
     *
     * @param after the position the page continues after; absent for the first rows
     */
    @Transactional
    public List<Instance> listed(UUID scopeId, Narrowing narrowing, PageRequest page,
                                 PageCursor.@Nullable Position after) {
        KeysetClause keyset = KeysetClause.ofInstances(page);
        Statement statement = instances(scopeId, narrowing);
        if (after != null) {
            statement.line(keyset.after());
        }
        statement.line(keyset.orderBy());
        TypedQuery<Instance> query = statement.query(em, Instance.class)
            .setMaxResults(KeysetClause.rowsRead(page));
        if (after != null) {
            keyset.bind(query, after);
        }
        return query.getResultList();
    }

    /**
     * The control field a listing of instances is sorted by. Only a value in
     * force written under one of the declarations given counts as a value of
     * the field: those the read filter was asked about for the name in this
     * call, so that a declaration of the name put in force after the question
     * decides neither the order nor a cursor (REA-0027 D26, D14).
     *
     * @param field        the name of the field, as its value in force copies it
     * @param declarations the surrogates of the declarations of the name the
     *                     read filter was asked about, at least one
     * @param column       the typed column the field's type sorts by, of {@link #COLUMNS}
     */
    public record SortedBy(String field, Set<Long> declarations, String column) {

        public SortedBy {
            declarations = Set.copyOf(declarations);
            if (declarations.isEmpty()) {
                throw new IllegalArgumentException("a sort binds to at least one declaration");
            }
            if (!COLUMNS.contains(column)) {
                throw new IllegalArgumentException("no typed column " + column);
            }
        }
    }

    /**
     * Where the first part of a page sorted by a control field continues:
     * after the instance of this number, listed with this value.
     *
     * @param number the number of the instance
     * @param value  the value it was listed with, of the column's Java type
     */
    public record ValuedAfter(long number, Object value) {
    }

    /**
     * One page's rows of the first part of a listing of instances sorted by a
     * control field: the instances with a value in force of the field under
     * one of the declarations of the sort, by the value and then the number,
     * after the position given. Walks the index of the field's type, which
     * begins with the tenant, the scope, the selector and the field's name and
     * ends on the number (V7); the condition on the name stays beside the one
     * on the declarations for that index. The declarations are compared by
     * {@link #DECLARED_IN}, see there.
     *
     * @param rows  how many rows to read at most
     * @param after the position the rows continue after; absent for the first rows
     */
    @Transactional
    public List<Valued> valued(UUID scopeId, Narrowing narrowing, PageRequest page,
                               SortedBy sorted, int rows, @Nullable ValuedAfter after) {
        KeysetClause keyset = KeysetClause.ofValued(page, sorted.column());
        Map<String, Object> declared = new LinkedHashMap<>();
        String bound = declaredIn("v", sorted.declarations(), declared);
        Statement statement = new Statement("SELECT i, v." + sorted.column()
            + " FROM InstanceFieldValue v, Instance i\n"
            + "WHERE v.scopeId = :scope AND v.selectorId = :selector AND v.fieldName = :sorted\n"
            + "  AND " + bound + "\n"
            + "  AND i.scopeId = :scope AND i.id = v.instanceId\n"
            + "  AND v." + sorted.column() + " IS NOT NULL\n");
        statement.put(P_SCOPE, scopeId);
        statement.put(P_SELECTOR, narrowing.selectorId());
        statement.put(P_SORTED, sorted.field());
        declared.forEach(statement::put);
        narrowInstances(statement, narrowing);
        if (after != null) {
            statement.line(keyset.after());
        }
        statement.line(keyset.orderBy());
        TypedQuery<Object[]> query = statement.query(em, Object[].class).setMaxResults(rows);
        if (after != null) {
            keyset.bind(query, after.number(), after.value());
        }
        return query.getResultList().stream()
            .map(row -> new Valued((Instance) row[0], row[1]))
            .toList();
    }

    /**
     * One page's rows of the second part of a listing of instances sorted by
     * a control field: the instances without a value in force of the field
     * under one of the declarations of the sort, by their number in the
     * direction of the sort, after the number given. An instance whose row of
     * the field carries nothing in the sorted column, or stands under a
     * declaration the sort does not name, which the first part passes over,
     * stands here, so that each instance is listed once. Walks the index of
     * the address of V1.
     *
     * @param sorted the field and the column the first part sorts by
     * @param rows   how many rows to read at most
     * @param after  the number the rows continue after; absent for the first rows
     */
    @Transactional
    public List<Instance> unvalued(UUID scopeId, Narrowing narrowing, PageRequest page,
                                   SortedBy sorted, int rows, @Nullable Long after) {
        KeysetClause keyset = KeysetClause.ofUnvalued(page);
        Statement statement = instances(scopeId, narrowing);
        statement.line("  AND NOT EXISTS (SELECT w FROM InstanceFieldValue w"
            + " WHERE w.scopeId = :scope\n"
            + "                  AND w.instanceId = i.id AND w.fieldName = :sorted"
            + " AND w.controlFieldId IN :" + P_SORTED_DECLARATIONS
            + " AND w." + sorted.column() + " IS NOT NULL)\n");
        statement.put(P_SORTED, sorted.field());
        statement.put(P_SORTED_DECLARATIONS, sorted.declarations());
        if (after != null) {
            statement.line(keyset.after());
        }
        statement.line(keyset.orderBy());
        TypedQuery<Instance> query = statement.query(em, Instance.class).setMaxResults(rows);
        if (after != null) {
            keyset.bind(query, after, null);
        }
        return query.getResultList();
    }

    /**
     * The form in which the first part of a sort compares the declaration of
     * a value in force with those of the sort: the comparison of the column
     * with a list, taken as a truth value. PostgreSQL takes no condition in
     * this form as a condition of an index over {@code control_field_id}, so
     * the indexes of V4, which begin with that column and end on the
     * surrogate of the instance, are no way in to the first part. Measured on
     * {@code TaskListingPlanIT}: the bare comparison of the column let the
     * planner read a number through the index of V4 and sort the page; the
     * comparison of {@code controlFieldId + 0} made it sort the page of a
     * date; in this form each type walks its index of V7 without a sort. The
     * persistence layer has no form of its own for {@code IS TRUE} over a
     * comparison, so it is a native fragment, with one placeholder per
     * declaration in the list. The second part of a sort and a filter by a
     * value or by a member keep the bare comparison: each names the instance
     * of the row, and the plans of the second part and of a filter by a
     * member, which {@code TaskListingPlanIT} and {@code MemberListingPlanIT}
     * hold, walk their indexes with it. No plan probe holds a filter by a
     * value.
     */
    static final String DECLARED_IN = "(? IN (%s)) IS TRUE";

    /**
     * The condition that the row of the alias given stands under one of the
     * declarations given, in the form of {@link #DECLARED_IN}, with one
     * parameter per declaration put into the map given.
     */
    private static String declaredIn(String alias, Set<Long> declarations,
                                     Map<String, Object> parameters) {
        List<String> placeholders = new ArrayList<>();
        List<String> arguments = new ArrayList<>();
        int d = 0;
        for (Long declaration : declarations) {
            String parameter = alias + "Declared" + d++;
            parameters.put(parameter, declaration);
            placeholders.add("?");
            arguments.add(":" + parameter);
        }
        return "cast(sql('" + DECLARED_IN.formatted(String.join(", ", placeholders)) + "', "
            + alias + ".controlFieldId, " + String.join(", ", arguments) + ") AS Boolean)";
    }

    /** The head of a statement on the instances of a selector, narrowed. */
    private static Statement instances(UUID scopeId, Narrowing narrowing) {
        Statement statement = new Statement("""
            SELECT i FROM Instance i WHERE i.scopeId = :scope AND i.selectorId = :selector
            """);
        statement.put(P_SCOPE, scopeId);
        statement.put(P_SELECTOR, narrowing.selectorId());
        narrowInstances(statement, narrowing);
        return statement;
    }

    private static void narrowInstances(Statement statement, Narrowing narrowing) {
        if (narrowing.state() != null) {
            statement.line("  AND i.state = :state\n");
            statement.put("state", narrowing.state());
        }
        Reference reference = narrowing.reference();
        if (reference != null) {
            statement.line("""
                  AND EXISTS (SELECT r FROM ExternalReference r WHERE r.scopeId = :scope
                              AND r.instanceId = i.id AND r.kind = :referenceKind
                              AND r.value = :referenceValue AND r.endedByActId IS NULL)
                """);
            statement.put("referenceKind", reference.kind());
            statement.put("referenceValue", reference.value());
        }
        for (int f = 0; f < narrowing.fields().size(); f++) {
            narrowByField(statement, narrowing.fields().get(f), "x" + f);
        }
    }

    /**
     * The condition that an instance carries a value in force of one field
     * equal to any of the alternatives given, or a list in force of it that
     * contains any of the members given, under the alias given; either
     * written under one of the declarations of the match. The condition on
     * the name stays beside the one on the declarations, as the indexes of
     * V7 and V10 begin with the name.
     */
    private static void narrowByField(Statement statement, FieldMatch match, String alias) {
        List<String> conditions = new ArrayList<>();
        if (!match.alternatives().isEmpty()) {
            List<String> alternatives = new ArrayList<>();
            for (int a = 0; a < match.alternatives().size(); a++) {
                Typed typed = match.alternatives().get(a);
                String parameter = alias + "v" + a;
                alternatives.add(alias + "." + typed.column() + " = :" + parameter);
                statement.putValue(parameter, typed.value());
            }
            conditions.add("EXISTS (SELECT " + alias + " FROM InstanceFieldValue " + alias
                + " WHERE " + alias + ".scopeId = :scope AND " + alias + ".instanceId = i.id AND "
                + alias + ".fieldName = :" + alias + "n AND " + alias + ".controlFieldId IN :"
                + alias + "d AND (" + String.join(" OR ", alternatives) + "))");
        }
        for (int m = 0; m < match.members().size(); m++) {
            conditions.add(member(statement, match.members().get(m), alias + "m" + m,
                alias + "n", alias + "d"));
        }
        statement.line("  AND (" + String.join("\n       OR ", conditions) + ")\n");
        statement.put(alias + "n", match.name());
        statement.put(alias + "d", match.declarations());
    }

    /**
     * The condition that the list in force of a field of an instance contains
     * a value, under the alias given, in the form the partial index of its
     * type of V10 or, for a time type, of V15 answers (REA-0026 D4, D19,
     * D31): the tenant the discriminator adds, the scope, the selector and
     * the field's name, the type as a
     * constant, the value -- a text, a ref and a secret_ref by its digest and
     * then by the text itself -- and the instance by its number, which the
     * index ends on; and the declaration the member was written under, one of
     * those named by the parameter given, beside the name the index begins
     * with. The instance is named by the copies of its selector and
     * its number, which are unique within a scope like its surrogate, so that
     * the walk of the index finds it rather than a walk of all the members of
     * the instance.
     */
    private static String member(Statement statement, Member member, String alias,
                                 String name, String declarations) {
        String column = alias + "." + MEMBER_COLUMNS.get(member.type());
        String parameter = alias + "v";
        statement.putValue(parameter, member.value());
        String compared = column + " = :" + parameter;
        if (TEXT_COLUMN.equals(MEMBER_COLUMNS.get(member.type()))) {
            compared = DIGEST_OF + column + ") = " + DIGEST_OF + ":" + parameter + ")" + AND
                + compared;
        }
        return "EXISTS (SELECT " + alias + " FROM InstanceFieldMember " + alias + " WHERE "
            + alias + ".scopeId = :scope" + AND + alias + ".selectorId = :selector" + AND
            + alias + ".fieldName = :" + name + AND + alias + ".controlFieldId IN :"
            + declarations + AND + alias + ".valueType = '"
            + member.type() + "'" + AND + compared + AND + alias + ".instanceNumber = i.number)";
    }

    /**
     * Writes a row an act writes beside itself, and flushes at once, so a
     * refusal of the store falls in this call and the row has its surrogate.
     */
    @Transactional
    public <T> T insert(T row) {
        em.persist(row);
        em.flush();
        return row;
    }

    /**
     * Writes a row of a list -- an element of a list or a member of the
     * projection of one -- without flushing, so that an act writes its lists
     * in time linear in their length. A flush checks every row the
     * transaction manages for a change, so a flush after each row would make
     * a list quadratic in its length. It relies on the surrogate drawn by the
     * store ({@code GenerationType.IDENTITY} of {@link
     * ai.kumbuka.dispatch.domain.RuntimeRow}): the persistence provider
     * executes the {@code INSERT} at the persist itself, so the row has its
     * surrogate, a child can name it as its parent, and a refusal of the
     * store falls in this call, as with {@link #insert}. Its callers flush
     * once after the last row of their list.
     */
    @Transactional
    public <T> T insertListRow(T row) {
        em.persist(row);
        return row;
    }

    /** Writes the changes made to the managed rows of this transaction at once. */
    @Transactional
    public void flush() {
        em.flush();
    }

    /** The row as it stands under the lock just taken, also where this transaction read it before. */
    private <T> T underLock(T entity) {
        em.refresh(entity);
        return entity;
    }
}
