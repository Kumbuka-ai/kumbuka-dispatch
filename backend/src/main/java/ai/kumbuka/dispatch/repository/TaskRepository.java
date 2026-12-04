/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.repository;

import ai.kumbuka.dispatch.domain.Act;
import ai.kumbuka.dispatch.domain.CommissionCriterion;
import ai.kumbuka.dispatch.domain.Draft;
import ai.kumbuka.dispatch.domain.DraftCriterion;
import ai.kumbuka.dispatch.domain.DraftFreeFields;
import ai.kumbuka.dispatch.domain.DraftText;
import ai.kumbuka.dispatch.domain.ExternalReference;
import ai.kumbuka.dispatch.domain.FieldValue;
import ai.kumbuka.dispatch.domain.IdempotencyRecord;
import ai.kumbuka.dispatch.domain.Instance;
import ai.kumbuka.dispatch.domain.PageCursor;
import ai.kumbuka.dispatch.domain.PageRequest;
import ai.kumbuka.dispatch.domain.Task;
import ai.kumbuka.dispatch.tenancy.TenantBound;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceException;
import jakarta.persistence.TypedQuery;
import jakarta.transaction.Transactional;
import org.hibernate.exception.ConstraintViolationException;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Every statement the calls on a task in draft issue against {@code task},
 * the draft workspace -- {@code draft}, {@code draft_criterion}, {@code
 * draft_free_fields} and {@code draft_text} -- and the ledger of idempotency
 * keys, {@code idempotency_key} -- and the reads a delivery and its judgement
 * make: the criteria of the commission in force, the delivery that waits for
 * its judgement, and the field values it wrote; and those the reads of a task
 * make: the texts its acts wrote in {@code content}, the free fields an act
 * attached, and the verdict, label and reports of a delivery. No read locks.
 *
 * <p>JPA lives in this package, refusals stay above it, and an absent row is
 * an empty {@link Optional}. Every statement goes through the ORM, so the
 * tenant discriminator applies to each, and through a transaction the tenancy
 * binding has bound, so the row-level security of the store applies as well.
 * Every statement names the scope beside the tenant the discriminator adds.
 *
 * <p>A locking read answers the row as it stands under the lock ({@link
 * #underLock}). No key of the store deletes along, so the workspace is deleted
 * children first: the texts, then the criteria and the free fields, then the
 * draft; the task after its draft.
 */
@ApplicationScoped
@TenantBound
public class TaskRepository {

    private static final String P_SCOPE = "scope";
    private static final String P_DRAFT = "draft";
    private static final String P_TASK = "task";
    private static final String P_CALLER = "caller";
    private static final String P_INSTANCE = "instance";
    private static final String P_SELECTOR = "selector";

    /** The constraint of the store that holds one key per caller and scope. */
    private static final String KEY_OF_THE_CALLER = "uq_idempotency_key_caller_key";

    private static final String P_ACTS = "acts";
    private static final String P_ACT = "act";
    private static final String P_KIND = "kind";

    @Inject EntityManager em;

    /**
     * One text an act wrote, as the reads of a task and an instance read it.
     *
     * @param id                  the text's surrogate
     * @param actId               the act that wrote it
     * @param kind                its kind, as the store names it
     * @param body                the text
     * @param supplementsContent  the text an addendum supplements; absent but on one
     * @param supplementsAct      the act an addendum supplements, an answer given by
     *                            its options alone; absent but on one
     * @param criterion           the identifier of the criterion of the commission a
     *                            criterion's text or an evidence belongs to; absent
     *                            on every other text
     */
    public record ContentRow(long id, long actId, String kind, String body,
                             @Nullable Long supplementsContent, @Nullable Long supplementsAct,
                             @Nullable String criterion) {
    }

    /**
     * The delivery an act made: its verdict and its outcome label.
     *
     * @param actId          the act {@code deliver}
     * @param verdict        the verdict; absent where none was given
     * @param outcomeLabelId the outcome label; absent where none was given
     */
    public record DeliveryRow(long actId, @Nullable String verdict, @Nullable Long outcomeLabelId) {
    }

    /**
     * The status a delivery reports on one criterion of the commission.
     *
     * @param criterion the identifier of the criterion, c1, c2 and so on
     * @param status    the status reported
     */
    public record CriterionStatus(String criterion, String status) {
    }

    /** The instance of a selector by its number, without a lock; empty where the scope holds none. */
    @Transactional
    public Optional<Instance> instance(UUID scopeId, String selector, long number) {
        return em.createQuery("""
                SELECT i FROM Instance i, Selector s
                WHERE s.id = i.selectorId AND s.scopeId = :scope AND i.scopeId = :scope
                  AND s.name = :selector AND i.number = :number
                """, Instance.class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter(P_SELECTOR, selector)
            .setParameter("number", number)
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
            .setParameter(P_INSTANCE,instanceId)
            .getResultList()
            .stream()
            .findFirst();
    }

    /** The draft of a task, without a lock; empty where the task has none. */
    @Transactional
    public Optional<Draft> draft(UUID scopeId, long taskId) {
        return em.createQuery("""
                SELECT d FROM Draft d WHERE d.scopeId = :scope AND d.taskId = :task
                """, Draft.class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter(P_TASK, taskId)
            .getResultList()
            .stream()
            .findFirst();
    }

    /** The task of an instance by its sub, without a lock; empty where the instance holds none. */
    @Transactional
    public Optional<Task> task(UUID scopeId, long instanceId, int sub) {
        return em.createQuery("""
                SELECT t FROM Task t
                WHERE t.scopeId = :scope AND t.instanceId = :instance AND t.sub = :sub
                """, Task.class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter(P_INSTANCE,instanceId)
            .setParameter("sub", sub)
            .getResultList()
            .stream()
            .findFirst();
    }

    /** A task by its surrogate, without a lock; empty where the scope holds none. */
    @Transactional
    public Optional<Task> task(UUID scopeId, long taskId) {
        return em.createQuery("""
                SELECT t FROM Task t WHERE t.scopeId = :scope AND t.id = :task
                """, Task.class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter(P_TASK, taskId)
            .getResultList()
            .stream()
            .findFirst();
    }

    /**
     * The task of an instance by its sub, locked for the caller's
     * transaction: every call on a task decides on the row as it stands under
     * this lock. A task another transaction deleted before the lock is gone.
     */
    @Transactional
    public Optional<Task> lockTask(UUID scopeId, long instanceId, int sub) {
        return em.createQuery("""
                SELECT t FROM Task t
                WHERE t.scopeId = :scope AND t.instanceId = :instance AND t.sub = :sub
                """, Task.class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter(P_INSTANCE,instanceId)
            .setParameter("sub", sub)
            .setLockMode(LockModeType.PESSIMISTIC_WRITE)
            .getResultList()
            .stream()
            .findFirst()
            .map(this::underLock);
    }

    /**
     * The draft of a task, locked for the caller's transaction: the lock
     * under which its conflict token is compared and moved on, and under
     * which it is sent. Empty where the task has none: it was sent or deleted.
     */
    @Transactional
    public Optional<Draft> lockDraft(UUID scopeId, long taskId) {
        return em.createQuery("""
                SELECT d FROM Draft d WHERE d.scopeId = :scope AND d.taskId = :task
                """, Draft.class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter(P_TASK, taskId)
            .setLockMode(LockModeType.PESSIMISTIC_WRITE)
            .getResultList()
            .stream()
            .findFirst()
            .map(this::underLock);
    }

    /** The criteria of a draft, in their order. */
    @Transactional
    public List<DraftCriterion> criteria(UUID scopeId, long draftId) {
        return em.createQuery("""
                SELECT c FROM DraftCriterion c
                WHERE c.scopeId = :scope AND c.draftId = :draft
                ORDER BY c.ordinal
                """, DraftCriterion.class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter(P_DRAFT, draftId)
            .getResultList();
    }

    /** The texts of a draft: of its commission and of its criteria. */
    @Transactional
    public List<DraftText> texts(UUID scopeId, long draftId) {
        return em.createQuery("""
                SELECT t FROM DraftText t
                WHERE t.scopeId = :scope AND t.draftId = :draft
                ORDER BY t.id
                """, DraftText.class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter(P_DRAFT, draftId)
            .getResultList();
    }

    /** The free fields of a draft; empty where it carries none. */
    @Transactional
    public Optional<DraftFreeFields> freeFields(UUID scopeId, long draftId) {
        return em.createQuery("""
                SELECT f FROM DraftFreeFields f WHERE f.scopeId = :scope AND f.draftId = :draft
                """, DraftFreeFields.class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter(P_DRAFT, draftId)
            .getResultList()
            .stream()
            .findFirst();
    }

    /** Deletes the criteria of a draft with their texts, texts first. */
    @Transactional
    public void deleteCriteria(UUID scopeId, long draftId) {
        em.createQuery("""
                DELETE FROM DraftText t
                WHERE t.scopeId = :scope AND t.draftId = :draft AND t.draftCriterionId IS NOT NULL
                """)
            .setParameter(P_SCOPE, scopeId)
            .setParameter(P_DRAFT, draftId)
            .executeUpdate();
        em.createQuery("""
                DELETE FROM DraftCriterion c WHERE c.scopeId = :scope AND c.draftId = :draft
                """)
            .setParameter(P_SCOPE, scopeId)
            .setParameter(P_DRAFT, draftId)
            .executeUpdate();
    }

    /** Deletes the text of the commission of a draft. */
    @Transactional
    public void deleteCommissionText(UUID scopeId, long draftId) {
        em.createQuery("""
                DELETE FROM DraftText t
                WHERE t.scopeId = :scope AND t.draftId = :draft AND t.draftCriterionId IS NULL
                """)
            .setParameter(P_SCOPE, scopeId)
            .setParameter(P_DRAFT, draftId)
            .executeUpdate();
    }

    /** Deletes the free fields of a draft. */
    @Transactional
    public void deleteFreeFields(UUID scopeId, long draftId) {
        em.createQuery("""
                DELETE FROM DraftFreeFields f WHERE f.scopeId = :scope AND f.draftId = :draft
                """)
            .setParameter(P_SCOPE, scopeId)
            .setParameter(P_DRAFT, draftId)
            .executeUpdate();
    }

    /**
     * Empties the draft workspace of a task: its texts, its criteria, its free
     * fields and the draft, children first, since no key deletes along.
     */
    @Transactional
    public void deleteWorkspace(UUID scopeId, Draft draft) {
        deleteCommissionText(scopeId, draft.id());
        deleteCriteria(scopeId, draft.id());
        deleteFreeFields(scopeId, draft.id());
        em.createQuery("DELETE FROM Draft d WHERE d.scopeId = :scope AND d.id = :draft")
            .setParameter(P_SCOPE, scopeId)
            .setParameter(P_DRAFT, draft.id())
            .executeUpdate();
        em.detach(draft);
    }

    /**
     * Deletes a task outright, its draft workspace emptied before. The key of
     * an idempotency key that names it lets go of it by itself: the store
     * sets its {@code task_id} to NULL.
     */
    @Transactional
    public void deleteTask(UUID scopeId, Task task) {
        em.createQuery("DELETE FROM Task t WHERE t.scopeId = :scope AND t.id = :task")
            .setParameter(P_SCOPE, scopeId)
            .setParameter(P_TASK, task.id())
            .executeUpdate();
        em.detach(task);
    }

    /**
     * The key a caller spent in a scope since the instant given; empty where
     * the caller spent none, or spent it before that instant, which counts as
     * absent (C10.4).
     */
    @Transactional
    public Optional<IdempotencyRecord> spentKey(UUID scopeId, String caller, String key,
                                                Instant since) {
        return em.createQuery("""
                SELECT k FROM IdempotencyRecord k
                WHERE k.scopeId = :scope AND k.callerSubject = :caller
                  AND k.idempotencyKey = :spent AND k.createdAt > :since
                """, IdempotencyRecord.class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter(P_CALLER, caller)
            .setParameter("spent", key)
            .setParameter("since", since)
            .getResultList()
            .stream()
            .findFirst();
    }

    /**
     * Deletes the keys a caller spent in a scope at or before the instant
     * given: the expired ones, deleted when the caller next writes a key, in
     * its transaction and before the insert (C10.4, REA-0010 D30). Another
     * caller's keys stay.
     */
    @Transactional
    public void deleteExpiredKeys(UUID scopeId, String caller, Instant until) {
        em.createQuery("""
                DELETE FROM IdempotencyRecord k
                WHERE k.scopeId = :scope AND k.callerSubject = :caller AND k.createdAt <= :until
                """)
            .setParameter(P_SCOPE, scopeId)
            .setParameter(P_CALLER, caller)
            .setParameter("until", until)
            .executeUpdate();
    }

    /**
     * Writes the key a caller spends, and flushes at once. False where the
     * caller holds the key in the scope already: another transaction wrote it
     * after this one read the ledger, and the store's {@code
     * uq_idempotency_key_caller_key} refused the second row. The insert waits
     * for that transaction to end, so the key it meets is committed. The
     * caller's transaction cannot go on after the refusal and is to be rolled
     * back; every other refusal of the store is thrown as it came.
     */
    @Transactional
    public boolean spendKey(IdempotencyRecord key) {
        try {
            em.persist(key);
            em.flush();
            return true;
        } catch (PersistenceException refused) {
            if (refusedBy(refused, KEY_OF_THE_CALLER)) {
                return false;
            }
            throw refused;
        }
    }

    /**
     * The criteria of the commission in force on a task, the one its youngest
     * act {@code send} wrote, in their order; empty where the task carries no
     * commission or its commission no criterion.
     */
    @Transactional
    public List<CommissionCriterion> commissionCriteria(UUID scopeId, long taskId) {
        List<Long> commissions = em.createQuery("""
                SELECT c.id FROM Commission c, Act a
                WHERE c.scopeId = :scope AND a.scopeId = :scope AND a.id = c.actId
                  AND a.taskId = :task
                ORDER BY a.sequence DESC
                """, Long.class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter(P_TASK, taskId)
            .setMaxResults(1)
            .getResultList();
        if (commissions.isEmpty()) {
            return List.of();
        }
        return em.createQuery("""
                SELECT cc FROM CommissionCriterion cc
                WHERE cc.scopeId = :scope AND cc.commissionId = :commission
                ORDER BY cc.ordinal
                """, CommissionCriterion.class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter("commission", commissions.get(0))
            .getResultList();
    }

    /**
     * The delivery of a task that waits for its judgement: the youngest act
     * {@code deliver} of the task to which no act {@code rework} refers (data
     * model A.5, I7); empty where the task has none.
     */
    @Transactional
    public Optional<Act> pendingDelivery(UUID scopeId, long taskId) {
        return em.createQuery("""
                SELECT a FROM Act a
                WHERE a.scopeId = :scope AND a.taskId = :task AND a.kind = 'deliver'
                  AND NOT EXISTS (SELECT r FROM Act r WHERE r.scopeId = :scope
                                  AND r.refersToActId = a.id AND r.kind = 'rework')
                ORDER BY a.sequence DESC
                """, Act.class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter(P_TASK, taskId)
            .setMaxResults(1)
            .getResultList()
            .stream()
            .findFirst();
    }

    /**
     * The youngest act of a kind on a task: the send of its commission in
     * force, or the accept of its delivery. Empty where the task has none.
     *
     * @param kind the kind as the store writes it
     */
    @Transactional
    public Optional<Act> youngestOfKind(UUID scopeId, long taskId, String kind) {
        return em.createQuery("""
                SELECT a FROM Act a
                WHERE a.scopeId = :scope AND a.taskId = :task AND a.kind = :kind
                ORDER BY a.sequence DESC
                """, Act.class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter(P_TASK, taskId)
            .setParameter("kind", kind)
            .setMaxResults(1)
            .getResultList()
            .stream()
            .findFirst();
    }

    /**
     * The texts these acts wrote in {@code content}, in the order of their
     * acts and of their writing, each with the identifier of the criterion it
     * belongs to where it is a criterion's text or an evidence.
     */
    @Transactional
    public List<ContentRow> contentOf(UUID scopeId, Collection<Long> actIds) {
        if (actIds.isEmpty()) {
            return List.of();
        }
        return em.createQuery("""
                SELECT c.id, c.actId, c.kind, c.body, c.supplementsContentId,
                       c.supplementsActId, cc.identifier, ec.identifier
                FROM Content c JOIN Act a ON a.id = c.actId
                LEFT JOIN CommissionCriterion cc ON cc.id = c.commissionCriterionId
                LEFT JOIN DeliveryCriterion dc ON dc.id = c.deliveryCriterionId
                LEFT JOIN CommissionCriterion ec ON ec.id = dc.commissionCriterionId
                WHERE c.scopeId = :scope AND c.actId IN :acts
                ORDER BY a.sequence, c.id
                """, Object[].class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter(P_ACTS, actIds)
            .getResultList()
            .stream()
            .map(row -> new ContentRow(((Number) row[0]).longValue(),
                ((Number) row[1]).longValue(), (String) row[2], (String) row[3],
                (Long) row[4], (Long) row[5], row[6] != null ? (String) row[6] : (String) row[7]))
            .toList();
    }

    /**
     * The document of free fields an act attached, as it was attached;
     * empty where it attached none.
     */
    @Transactional
    @SuppressWarnings("unchecked")
    public Optional<Map<String, Object>> freeFieldsOf(UUID scopeId, long actId) {
        return em.createQuery("""
                SELECT f.document FROM FreeFields f WHERE f.scopeId = :scope AND f.actId = :act
                """, Object.class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter(P_ACT, actId)
            .getResultList()
            .stream()
            .findFirst()
            .map(document -> (Map<String, Object>) document);
    }

    /** The deliveries these acts made, each with its verdict and its label. */
    @Transactional
    public List<DeliveryRow> deliveriesOf(UUID scopeId, Collection<Long> actIds) {
        if (actIds.isEmpty()) {
            return List.of();
        }
        return em.createQuery("""
                SELECT d.actId, d.verdict, d.outcomeLabelId FROM Delivery d
                WHERE d.scopeId = :scope AND d.actId IN :acts
                """, Object[].class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter(P_ACTS, actIds)
            .getResultList()
            .stream()
            .map(row -> new DeliveryRow(((Number) row[0]).longValue(), (String) row[1],
                (Long) row[2]))
            .toList();
    }

    /**
     * The statuses the delivery of an act reports on the criteria of the
     * commission, in the order of the criteria.
     */
    @Transactional
    public List<CriterionStatus> reported(UUID scopeId, long actId) {
        return em.createQuery("""
                SELECT cc.identifier, dc.status
                FROM DeliveryCriterion dc
                JOIN Delivery d ON d.id = dc.deliveryId
                JOIN CommissionCriterion cc ON cc.id = dc.commissionCriterionId
                WHERE dc.scopeId = :scope AND d.actId = :act
                ORDER BY cc.ordinal
                """, Object[].class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter(P_ACT, actId)
            .getResultList()
            .stream()
            .map(row -> new CriterionStatus((String) row[0], (String) row[1]))
            .toList();
    }

    /** The field values an act wrote, in the order they were written. */
    @Transactional
    public List<FieldValue> writtenBy(UUID scopeId, long actId) {
        return em.createQuery("""
                SELECT v FROM FieldValue v WHERE v.scopeId = :scope AND v.actId = :act
                ORDER BY v.id
                """, FieldValue.class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter("act", actId)
            .getResultList();
    }

    // ======================================================================
    // The references of a task: its tags and its curation
    // ======================================================================

    /**
     * The reference of a task of a kind and value that holds, ended by no
     * act; empty where the task carries none. At most one holds, by a unique
     * index of the store.
     */
    @Transactional
    public Optional<ExternalReference> currentReference(UUID scopeId, long taskId,
                                                        ExternalReference.Kind kind,
                                                        String value) {
        return em.createQuery("""
                SELECT r FROM ExternalReference r
                WHERE r.scopeId = :scope AND r.taskId = :task AND r.kind = :kind
                  AND r.value = :value AND r.endedByActId IS NULL
                """, ExternalReference.class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter(P_TASK, taskId)
            .setParameter(P_KIND, kind.wireName())
            .setParameter("value", value)
            .getResultList()
            .stream()
            .findFirst();
    }

    /**
     * The references of a task of one kind that hold, ended by no act, in the
     * order they were set: of a curation at most one, which {@code relate}
     * keeps so.
     */
    @Transactional
    public List<ExternalReference> currentReferences(UUID scopeId, long taskId,
                                                     ExternalReference.Kind kind) {
        return em.createQuery("""
                SELECT r FROM ExternalReference r
                WHERE r.scopeId = :scope AND r.taskId = :task AND r.kind = :kind
                  AND r.endedByActId IS NULL
                ORDER BY r.id
                """, ExternalReference.class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter(P_TASK, taskId)
            .setParameter(P_KIND, kind.wireName())
            .getResultList();
    }

    // ======================================================================
    // The texts an addendum supplements
    // ======================================================================

    /** The text of the commission an act {@code send} wrote; empty where it wrote none. */
    @Transactional
    public Optional<Long> commissionText(UUID scopeId, long sendActId) {
        return em.createQuery("""
                SELECT c.id FROM Content c
                WHERE c.scopeId = :scope AND c.actId = :act AND c.kind = 'commission'
                """, Long.class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter(P_ACT, sendActId)
            .getResultList()
            .stream()
            .findFirst();
    }

    /** The text of a criterion of a commission; empty where it has none. */
    @Transactional
    public Optional<Long> criterionText(UUID scopeId, long commissionCriterionId) {
        return em.createQuery("""
                SELECT c.id FROM Content c
                WHERE c.scopeId = :scope AND c.commissionCriterionId = :criterion
                """, Long.class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter("criterion", commissionCriterionId)
            .getResultList()
            .stream()
            .findFirst();
    }

    /** How many addenda supplement a text of {@code content}. */
    @Transactional
    public long addendaTo(UUID scopeId, long contentId) {
        return em.createQuery("""
                SELECT COUNT(c) FROM Content c
                WHERE c.scopeId = :scope AND c.supplementsContentId = :content
                """, Long.class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter("content", contentId)
            .getSingleResult();
    }

    // ======================================================================
    // The listing of the tasks of a selector
    // ======================================================================

    /**
     * What the store narrows a listing of tasks by: every condition a
     * column of the task, its draft or its references answers. What only the
     * kernel's derivation answers -- where a task stands, the delivery in
     * force -- is decided above, over the rows this narrowing reads.
     *
     * @param selectorId   the selector the tasks belong to, by its surrogate
     * @param storedStates the states the store may hold a listed task in;
     *                     empty for every state
     * @param apparatus    the patterns of the role a task is addressed to, in
     *                     the form of {@code LIKE} with {@code !} as its escape,
     *                     any one of which matches; empty for every role
     * @param brackets     the numbers of the instances; empty for every one
     * @param addresses    the addresses of the tasks; empty for every task
     * @param tag          the value of a tag reference a listed task carries;
     *                     absent for every task
     * @param activities   the activities a listed task names; empty for every one
     * @param delivered    whether a listed task is delivered or accepted, the
     *                     two that have a delivery in force
     * @param dueUntil     the last day a listed task is due on, the day
     *                     included; absent for every task (D47)
     * @param dueBefore    the day a listed task that is not closed is due
     *                     before, the current day in UTC of an overdue listing;
     *                     absent for every task (D47)
     */
    public record Narrowing(long selectorId, List<String> storedStates, List<String> apparatus,
                            List<Long> brackets, List<Address> addresses, @Nullable String tag,
                            List<Long> activities, boolean delivered,
                            @Nullable LocalDate dueUntil, @Nullable LocalDate dueBefore) {

        public Narrowing {
            storedStates = List.copyOf(storedStates);
            apparatus = List.copyOf(apparatus);
            brackets = List.copyOf(brackets);
            addresses = List.copyOf(addresses);
            activities = List.copyOf(activities);
        }
    }

    /** The address of a task, by the number of its instance and its sub. */
    public record Address(long number, int sub) {
    }

    /**
     * One page's rows of a listing of tasks, in the order and after the
     * position the page names (ADR-0049, C9.3): one row more than the page
     * holds. Walks the index of its order, which begins with the tenant, the
     * scope and the selector and ends on the address (V7).
     *
     * @param after the position the page continues after; absent for the first rows
     */
    @Transactional
    public List<Task> listed(UUID scopeId, Narrowing narrowing, PageRequest page,
                             PageCursor.@Nullable Position after) {
        KeysetClause keyset = KeysetClause.ofTasks(page);
        Statement statement = new Statement("""
            SELECT t FROM Task t WHERE t.scopeId = :scope AND t.selectorId = :selector
            """);
        statement.put(P_SCOPE, scopeId);
        statement.put(P_SELECTOR, narrowing.selectorId());
        narrowTasks(statement, narrowing);
        if (after != null) {
            statement.line(keyset.after());
        }
        statement.line(keyset.orderBy());
        TypedQuery<Task> query = statement.query(em, Task.class)
            .setMaxResults(KeysetClause.rowsRead(page));
        if (after != null) {
            keyset.bind(query, after);
        }
        return query.getResultList();
    }

    private static void narrowTasks(Statement statement, Narrowing narrowing) {
        if (!narrowing.storedStates().isEmpty()) {
            statement.line("  AND t.state IN :states\n");
            statement.put("states", narrowing.storedStates());
        }
        if (!narrowing.apparatus().isEmpty()) {
            statement.line("  AND (" + likeAny("t.addressedRole", narrowing.apparatus(), statement)
                + " OR EXISTS (SELECT d FROM Draft d WHERE d.scopeId = :scope "
                + "AND d.taskId = t.id AND ("
                + likeAny("d.addressedRole", narrowing.apparatus(), statement) + ")))\n");
        }
        if (!narrowing.brackets().isEmpty()) {
            statement.line("  AND t.instanceNumber IN :brackets\n");
            statement.put("brackets", narrowing.brackets());
        }
        if (!narrowing.addresses().isEmpty()) {
            List<String> alternatives = new ArrayList<>();
            for (int i = 0; i < narrowing.addresses().size(); i++) {
                Address address = narrowing.addresses().get(i);
                alternatives.add("(t.instanceNumber = :an" + i + " AND t.sub = :as" + i + ")");
                statement.put("an" + i, address.number());
                statement.put("as" + i, address.sub());
            }
            statement.line("  AND (" + String.join(" OR ", alternatives) + ")\n");
        }
        if (narrowing.tag() != null) {
            statement.line("""
                  AND EXISTS (SELECT r FROM ExternalReference r WHERE r.scopeId = :scope
                              AND r.taskId = t.id AND r.kind = 'tag' AND r.value = :tag
                              AND r.endedByActId IS NULL)
                """);
            statement.put("tag", narrowing.tag());
        }
        if (!narrowing.activities().isEmpty()) {
            statement.line("""
                  AND (t.activityId IN :activities
                       OR EXISTS (SELECT d FROM Draft d WHERE d.scopeId = :scope
                                  AND d.taskId = t.id AND d.activityId IN :activities))
                """);
            statement.put("activities", narrowing.activities());
        }
        if (narrowing.delivered()) {
            statement.line("  AND (t.state = 'delivered' OR t.resolution = 'accepted')\n");
        }
        if (narrowing.dueUntil() != null) {
            statement.line("  AND t.dueDate <= :dueUntil\n");
            statement.put("dueUntil", narrowing.dueUntil());
        }
        if (narrowing.dueBefore() != null) {
            statement.line("  AND t.dueDate < :dueBefore AND t.state <> 'closed'\n");
            statement.put("dueBefore", narrowing.dueBefore());
        }
    }

    /** Any of several patterns of {@code LIKE} on one column, each bound once. */
    private static String likeAny(String column, List<String> patterns, Statement statement) {
        List<String> alternatives = new ArrayList<>();
        for (int i = 0; i < patterns.size(); i++) {
            alternatives.add(column + " LIKE :ap" + i + " ESCAPE '!'");
            statement.put("ap" + i, patterns.get(i));
        }
        return String.join(" OR ", alternatives);
    }

    /**
     * The surrogates of the activities of one name that the versions of a
     * selector declare; empty where none declares it.
     */
    @Transactional
    public List<Long> activitiesNamed(UUID scopeId, long selectorId, String name) {
        return em.createQuery("""
                SELECT a.id FROM Activity a, DefinitionVersion v
                WHERE a.scopeId = :scope AND v.scopeId = :scope
                  AND a.definitionVersionId = v.id AND v.selectorId = :selector
                  AND a.name = :name
                ORDER BY a.id
                """, Long.class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter(P_SELECTOR, selectorId)
            .setParameter("name", name)
            .getResultList();
    }

    /**
     * Writes a row and flushes at once, so a refusal of the store falls in
     * this call and the row has its surrogate.
     */
    @Transactional
    public <T> T insert(T row) {
        em.persist(row);
        em.flush();
        return row;
    }

    /** Writes the changes made to the managed rows of this transaction at once. */
    @Transactional
    public void flush() {
        em.flush();
    }

    /** Whether the store refused a statement by the constraint named, anywhere in its causes. */
    private static boolean refusedBy(Throwable refused, String constraint) {
        for (Throwable cause = refused; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException violated
                    && constraint.equals(violated.getConstraintName())) {
                return true;
            }
        }
        return false;
    }

    /** The row as it stands under the lock just taken, also where this transaction read it before. */
    private <T> T underLock(T entity) {
        em.refresh(entity);
        return entity;
    }
}
