/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.repository;

import ai.kumbuka.dispatch.tenancy.TenantBound;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The platform's vocabulary of tags, and which tags the tasks of this service
 * carry (ADR-0054, D5): a tag is declared by the platform and read through the
 * view {@code platform.tag_access}; that a task carries it is a reference of
 * the kind {@code tag} of the task, its value the platform's identifier of the
 * tag as text, set by an act {@code tag} and ended by an act {@code untag}.
 *
 * <p>The vocabulary is read through {@code platform.tag_access} and nothing
 * else, as scopes are read through {@code platform.scope_access}: a view the
 * platform publishes, filtered to the scopes the bound subject may see, on
 * which this service holds {@code SELECT} and nothing more.
 *
 * <h2>Native, and why</h2>
 *
 * The view has no entity and should have none, for the reason {@link
 * ScopeAccessRepository} gives: an entity would make it look like a table this
 * service maps and could write. Its two statements are native; every
 * statement on the references is JPQL, so the tenant discriminator applies to
 * them, and every one names the scope beside it.
 */
@ApplicationScoped
@TenantBound
public class TagRepository {

    private static final String P_SCOPE = "scope";

    @Inject EntityManager em;

    /**
     * A tag of the platform's vocabulary.
     *
     * @param tagId     the platform's identifier of the tag
     * @param withdrawn whether the platform withdrew it
     */
    public record Tag(UUID tagId, boolean withdrawn) {
    }

    /**
     * The tag of a token in one scope, as the bound subject sees it; empty for
     * a token the scope does not declare, and for a scope the subject may not
     * see, alike.
     */
    @Transactional
    public Optional<Tag> find(UUID scopeId, String token) {
        List<?> rows = em.createNativeQuery("""
                SELECT tag_id, status
                FROM platform.tag_access
                WHERE scope_id = :scope AND token = :token
                """)
            .setParameter(P_SCOPE, scopeId)
            .setParameter("token", token)
            .getResultList();
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        Object[] row = (Object[]) rows.get(0);
        return Optional.of(new Tag((UUID) row[0], "withdrawn".equals(row[1])));
    }

    /**
     * The tokens of the tags several tasks carry, by task, in the order of
     * their characters; withdrawn tags included. A task that carries none is
     * absent from the answer. Two statements for a page of a listing at most:
     * the references of the tasks first, from this service's own table, and
     * the vocabulary for the tags they name alone, so a page none of whose
     * tasks carries a tag reads nothing of the platform's.
     *
     * <p>Sorted here rather than by the database, so the order is the order
     * of the characters and not the collation's, which may pass over the
     * colon and the hyphen.
     */
    @Transactional
    public Map<Long, List<String>> tokens(UUID scopeId, Collection<Long> taskIds) {
        if (taskIds.isEmpty()) {
            return Map.of();
        }
        List<Object[]> carried = em.createQuery("""
                SELECT r.taskId, r.value FROM ExternalReference r
                WHERE r.scopeId = :scope AND r.taskId IN :tasks AND r.kind = 'tag'
                  AND r.endedByActId IS NULL
                ORDER BY r.id
                """, Object[].class)
            .setParameter(P_SCOPE, scopeId)
            .setParameter("tasks", taskIds)
            .getResultList();
        if (carried.isEmpty()) {
            return Map.of();
        }
        Map<UUID, String> named = new LinkedHashMap<>();
        for (Object entry : em.createNativeQuery("""
                SELECT tag_id, token FROM platform.tag_access
                WHERE scope_id = :scope AND tag_id IN (:tags)
                """)
            .setParameter(P_SCOPE, scopeId)
            .setParameter("tags", carried.stream().map(row -> UUID.fromString((String) row[1]))
                .distinct().toList())
            .getResultList()) {
            Object[] row = (Object[]) entry;
            named.put((UUID) row[0], (String) row[1]);
        }
        Map<Long, List<String>> tokens = new LinkedHashMap<>();
        for (Object[] row : carried) {
            String token = named.get(UUID.fromString((String) row[1]));
            if (token != null) {
                tokens.computeIfAbsent(((Number) row[0]).longValue(), id -> new ArrayList<>())
                    .add(token);
            }
        }
        tokens.values().forEach(list -> list.sort(String::compareTo));
        return tokens;
    }
}
