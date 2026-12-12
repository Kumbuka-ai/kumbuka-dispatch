/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.repository;

import ai.kumbuka.dispatch.domain.Activity;
import ai.kumbuka.dispatch.domain.ContractField;
import ai.kumbuka.dispatch.domain.ControlField;
import ai.kumbuka.dispatch.domain.DefinitionVersion;
import ai.kumbuka.dispatch.domain.Enumeration;
import ai.kumbuka.dispatch.domain.EnumerationValue;
import ai.kumbuka.dispatch.domain.OutcomeLabel;
import ai.kumbuka.dispatch.tenancy.TenantBound;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import jakarta.transaction.Transactional;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Every statement the read, the definition and the activation of a version
 * issue against the definition and schema tables of the store line.
 *
 * <p>Which version of a selector is in force is read from its two marks alone:
 * a version carrying a mark of activation and no mark of leaving force
 * (REA-0026 D27). Neither the state nor the seed mark of a version is read by
 * a selection. Before the service first decides which version of the bound
 * tenant is in force, {@link #fillMarks} marks the versions the migration that
 * added the marks left unmarked under another tenant, and changes no version
 * that carries a mark of activation (D17, D27, D35).
 *
 * <p>A version is read with everything it declares in a fixed number of
 * statements: one for the version, and one each for its activities, its
 * outcome labels, its enumerations, their values, its control fields and its
 * contract rows. Each of the six reads every row of its table that belongs to
 * the version, so the count does not grow with the activities or the
 * enumerations a version declares.
 *
 * <p>JPA lives in this package, refusals stay above it, and an absent row is
 * an empty {@link Optional}. Every statement but the fill goes through the
 * ORM, so the tenant discriminator applies to each, and every statement runs
 * in a transaction the tenancy binding has bound, so the row-level security of
 * the store applies as well. Every statement through the ORM names the scope
 * beside the tenant the discriminator adds; the fill and its test reach every
 * scope of the bound tenant, which D17 asks of them.
 */
@ApplicationScoped
@TenantBound
public class DefinitionRepository {

    private static final String P_SCOPE = "scope";
    private static final String P_VERSION = "version";

    private static final String P_SELECTOR = "selector";

    /**
     * The version of a selector in force: activated and not out of force. At
     * most one is, as {@code activate} keeps the marks with the state, whose
     * unique index admits one active version of a selector (REA-0026 D27).
     */
    private static final String IN_FORCE = """
        SELECT v FROM DefinitionVersion v, Selector s
        WHERE s.id = v.selectorId AND s.scopeId = :scope AND v.scopeId = :scope
          AND s.name = :selector AND v.activatedAt IS NOT NULL AND v.leftForceAt IS NULL
        """;

    /** A version of a selector by its number, seeded or not, draft or not. */
    private static final String NUMBERED = """
        SELECT v FROM DefinitionVersion v, Selector s
        WHERE s.id = v.selectorId AND s.scopeId = :scope AND v.scopeId = :scope
          AND s.name = :selector AND v.version = :version
        """;

    /**
     * Whether a version of the bound tenant waits for its marks: one that is
     * no draft and carries no mark of activation. The discriminator names the
     * tenant; the fill reaches every scope of it (D17).
     */
    private static final String UNMARKED = """
        SELECT count(v) FROM DefinitionVersion v
        WHERE v.activatedAt IS NULL AND v.state <> 'draft'
        """;

    /**
     * The fill of the marks under the bound tenant: the statement of V10
     * section 6 (D17) with the predicate of REA-0026 D27, that a version in
     * state {@code draft} takes no mark and does not count as the highest
     * version of its selector, and the predicates of D35, that the fill marks
     * only the versions it finds waiting -- no draft, no mark of activation --
     * and changes no version that carries a mark of activation before it.
     * Each waiting version takes the mark of activation; it takes the mark of
     * leaving force as well unless it is the highest waiting version of a
     * selector that holds no version in force, which then enters force. So a
     * version {@code activate} put in force is never taken out of force by
     * the fill, and a waiting version above it is marked as one that was in
     * force. Which versions are in force is read by the subquery over the
     * rows as they stood before the statement; the statement does not see its
     * own changes. On a store as V10 left it, where no version of the tenant
     * carries a mark, the outcome is that of D17 with the predicate of D27.
     *
     * <p>It names no tenant: the row-level security of the store under the
     * bound {@code app.tenant_id} confines it to the tenant of the call. It
     * writes the two marks alone, never the state. Convergent and idempotent,
     * as the statement of V10 is; a second run changes no row.
     */
    static final String FILL = """
        UPDATE dispatch.definition_version v
           SET activated_at  = coalesce(v.activated_at, now()),
               left_force_at = CASE WHEN v.left_force_at IS NULL AND (v.version < h.highest
                                         OR EXISTS (SELECT 1 FROM dispatch.definition_version f
                                                     WHERE f.tenant_id = v.tenant_id
                                                       AND f.scope_id = v.scope_id
                                                       AND f.selector_id = v.selector_id
                                                       AND f.activated_at IS NOT NULL
                                                       AND f.left_force_at IS NULL))
                                    THEN now() ELSE v.left_force_at END
          FROM (SELECT d.tenant_id, d.scope_id, d.selector_id, max(d.version) AS highest
                  FROM dispatch.definition_version d
                 WHERE d.state <> 'draft' AND d.activated_at IS NULL
                 GROUP BY d.tenant_id, d.scope_id, d.selector_id) h
         WHERE h.tenant_id = v.tenant_id AND h.scope_id = v.scope_id
           AND h.selector_id = v.selector_id
           AND v.state <> 'draft' AND v.activated_at IS NULL
           AND (v.activated_at IS NULL OR (v.left_force_at IS NULL AND v.version < h.highest))
        """;

    @Inject EntityManager em;

    /**
     * What a version declares, read in one go.
     *
     * @param version      the version itself
     * @param activities   its activities, in the order they were declared
     * @param labels       the outcome labels of the version and of its
     *                     activities, in the order of their ordinal
     * @param enumerations its enumerations, in the order they were declared
     * @param values       the values of those enumerations, by enumeration and ordinal
     * @param fields       its control fields, in the order they were declared
     * @param contracts    the rows of its start and result contracts, in the
     *                     order they were declared
     */
    public record Declared(DefinitionVersion version, List<Activity> activities,
                           List<OutcomeLabel> labels, List<Enumeration> enumerations,
                           List<EnumerationValue> values, List<ControlField> fields,
                           List<ContractField> contracts) {
    }

    /**
     * A version of a selector in a scope with everything it declares: the one
     * named by its number, seeded or not, or the one in force where none is
     * named (REA-0026 D27). Empty where the scope holds no such selector, the
     * selector no such version, or no version of it is in force; the three
     * are not told apart.
     *
     * @param version the number of the version; absent for the one in force
     */
    @Transactional
    public Optional<Declared> selected(UUID scopeId, String selector,
                                       @Nullable Integer version) {
        return selectedVersion(scopeId, selector, version)
            .map(found -> declared(scopeId, found));
    }

    /**
     * Marks the versions of the bound tenant that wait for their marks, by
     * {@link #FILL}, where one waits, and answers the number of rows it
     * changed: none where every version that is no draft carries its mark of
     * activation. Called before the service first decides which version of
     * the tenant is in force (D17, D27, D35); a version a later {@code
     * activate} marks is never marked again, and never taken out of force by
     * a later fill, since the fill changes only versions it finds waiting.
     */
    @Transactional
    public int fillMarks() {
        long unmarked = em.createQuery(UNMARKED, Long.class).getSingleResult();
        return unmarked == 0 ? 0 : em.createNativeQuery(FILL).executeUpdate();
    }

    /** Every version of a selector, by its surrogate, in the order of their numbers. */
    @Transactional
    public List<DefinitionVersion> versionsOf(UUID scopeId, long selectorId) {
        return em.createQuery("""
                SELECT v FROM DefinitionVersion v
                WHERE v.scopeId = :scope AND v.selectorId = :selector
                ORDER BY v.version
                """, DefinitionVersion.class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter(P_SELECTOR, selectorId)
            .getResultList();
    }

    /** The place the next act on a version takes among its acts, from 1. */
    @Transactional
    public int nextActSequence(UUID scopeId, long versionId) {
        Integer last = em.createQuery("""
                SELECT max(a.sequence) FROM DefinitionAct a
                WHERE a.scopeId = :scope AND a.definitionVersionId = :version
                """, Integer.class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter(P_VERSION, versionId)
            .getSingleResult();
        return last == null ? 1 : last + 1;
    }

    /**
     * Writes a row of a version as {@code define} or {@code activate} writes
     * it, and flushes at once, so a refusal of the store falls in this call
     * and the row has its surrogate.
     */
    @Transactional
    public <T> T insert(T row) {
        em.persist(row);
        em.flush();
        return row;
    }

    /**
     * Writes the changes made to the managed versions of this transaction at
     * once: the marks and the state {@code activate} changes, in the order it
     * changes them.
     */
    @Transactional
    public void flush() {
        em.flush();
    }

    /**
     * The version an instance is bound to, with everything it declares, by
     * its surrogate; empty where the scope holds none. The binding of an
     * instance names a version of its own selector, which the store holds by
     * its key.
     */
    @Transactional
    public Optional<Declared> bound(UUID scopeId, long versionId) {
        return version(scopeId, versionId).map(found -> declared(scopeId, found));
    }

    /** A version by its surrogate, without what it declares; empty where the scope holds none. */
    @Transactional
    public Optional<DefinitionVersion> version(UUID scopeId, long versionId) {
        return em.createQuery("""
                SELECT v FROM DefinitionVersion v WHERE v.scopeId = :scope AND v.id = :version
                """, DefinitionVersion.class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter(P_VERSION, versionId)
            .getResultList()
            .stream()
            .findFirst();
    }

    private Declared declared(UUID scopeId, DefinitionVersion found) {
        return new Declared(found,
            activities(scopeId, found.id()),
            labels(scopeId, found.id()),
            enumerations(scopeId, found.id()),
            values(scopeId, found.id()),
            fields(scopeId, found.id()),
            contracts(scopeId, found.id()));
    }

    private Optional<DefinitionVersion> selectedVersion(UUID scopeId, String selector,
                                                        @Nullable Integer version) {
        TypedQuery<DefinitionVersion> query = version == null
            ? em.createQuery(IN_FORCE, DefinitionVersion.class)
            : em.createQuery(NUMBERED, DefinitionVersion.class).setParameter(P_VERSION, version);
        return query
            .setParameter(P_SCOPE, scopeId)
            .setParameter(P_SELECTOR, selector)
            .getResultList()
            .stream()
            .findFirst();
    }

    private List<Activity> activities(UUID scopeId, long versionId) {
        return em.createQuery("""
                SELECT a FROM Activity a
                WHERE a.scopeId = :scope AND a.definitionVersionId = :version
                ORDER BY a.id
                """, Activity.class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter(P_VERSION, versionId)
            .getResultList();
    }

    private List<OutcomeLabel> labels(UUID scopeId, long versionId) {
        return em.createQuery("""
                SELECT l FROM OutcomeLabel l
                WHERE l.scopeId = :scope
                  AND (l.definitionVersionId = :version
                       OR l.activityId IN (SELECT a.id FROM Activity a
                                           WHERE a.scopeId = :scope
                                             AND a.definitionVersionId = :version))
                ORDER BY l.ordinal, l.id
                """, OutcomeLabel.class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter(P_VERSION, versionId)
            .getResultList();
    }

    private List<Enumeration> enumerations(UUID scopeId, long versionId) {
        return em.createQuery("""
                SELECT e FROM Enumeration e
                WHERE e.scopeId = :scope AND e.definitionVersionId = :version
                ORDER BY e.id
                """, Enumeration.class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter(P_VERSION, versionId)
            .getResultList();
    }

    private List<EnumerationValue> values(UUID scopeId, long versionId) {
        return em.createQuery("""
                SELECT ev FROM EnumerationValue ev
                WHERE ev.scopeId = :scope
                  AND ev.enumerationId IN (SELECT e.id FROM Enumeration e
                                           WHERE e.scopeId = :scope
                                             AND e.definitionVersionId = :version)
                ORDER BY ev.enumerationId, ev.ordinal
                """, EnumerationValue.class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter(P_VERSION, versionId)
            .getResultList();
    }

    private List<ControlField> fields(UUID scopeId, long versionId) {
        return em.createQuery("""
                SELECT f FROM ControlField f
                WHERE f.scopeId = :scope AND f.definitionVersionId = :version
                ORDER BY f.id
                """, ControlField.class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter(P_VERSION, versionId)
            .getResultList();
    }

    private List<ContractField> contracts(UUID scopeId, long versionId) {
        return em.createQuery("""
                SELECT c FROM ContractField c
                WHERE c.scopeId = :scope AND c.definitionVersionId = :version
                ORDER BY c.id
                """, ContractField.class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter(P_VERSION, versionId)
            .getResultList();
    }
}
