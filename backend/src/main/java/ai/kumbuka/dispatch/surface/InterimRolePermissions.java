/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import ai.kumbuka.dispatch.domain.DispatchPermission;
import ai.kumbuka.dispatch.domain.ScopePermission;
import io.quarkus.security.StringPermission;
import io.quarkus.security.identity.AuthenticationRequestContext;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.security.identity.SecurityIdentityAugmentor;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;

import java.security.Permission;
import java.util.EnumSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The interim source of this service's permissions: it reads the four realm
 * roles of the caller's token and hands the identity the permissions each of
 * them stands for today. The one place in the service that names a role.
 *
 * <p>An interim on purpose, and the one deliberate departure from the
 * contract's rule that no service reads a role (C15.3): the platform's
 * security resolver will hand the permissions to the identity itself, and
 * this class goes then, whole. Nothing else changes with it: every call
 * checks its permission on the identity, never a role, so the checks do not
 * see which source filled it.
 *
 * <p>It grants exactly what the roles admit today, nothing wider and nothing
 * narrower: a token with several roles holds the union, a token with none of
 * them holds no permission of this service.
 */
@ApplicationScoped
public class InterimRolePermissions implements SecurityIdentityAugmentor {

    /**
     * The realm role of the console: commissioning and deciding, and keeping
     * the versions of the type of a selector (REA-0026 D29).
     */
    static final String CONSOLE_ROLE = "dispatch-console";

    /** The realm role of an executor: taking tasks up and working them. */
    static final String EXECUTOR_ROLE = "dispatch-executor";

    /**
     * The realm role of a reader: reading tasks and instances, their heads and
     * their free fields, and nothing else. A caller holding it alone is refused
     * every other call with {@code SCOPE_READ_ONLY} (C8.7).
     */
    static final String READER_ROLE = "dispatch-reader";

    /**
     * The realm role of a reader of the texts: what the reader reads, and every
     * text of a scope, the commission, the return, the thread and the
     * appendices. Read permissions only, like the reader's: a caller holding it
     * alone is refused every write with {@code SCOPE_READ_ONLY} (C8.7). The one
     * other role that reads every text, the console's, writes as well.
     */
    static final String TEXT_READER_ROLE = "dispatch-text-reader";

    /** What each role stands for. */
    private static final Map<String, Set<DispatchPermission>> GRANTED = Map.of(
        CONSOLE_ROLE, EnumSet.of(
            DispatchPermission.INSTANCE_START,
            DispatchPermission.INSTANCE_CONCLUDE,
            DispatchPermission.INSTANCE_WITHDRAW,
            DispatchPermission.INSTANCE_REFER,
            DispatchPermission.TASK_COMMISSION,
            DispatchPermission.TASK_DECIDE,
            DispatchPermission.TASK_CONFIRM,
            DispatchPermission.TASK_WITHDRAW,
            DispatchPermission.TASK_TAG,
            DispatchPermission.TASK_APPENDIX_ATTACH,
            DispatchPermission.INSTANCE_READ,
            DispatchPermission.INSTANCE_READ_FREE_FIELDS,
            DispatchPermission.INSTANCE_READ_TEXT,
            DispatchPermission.SCHEMA_MANAGE),
        EXECUTOR_ROLE, EnumSet.of(
            DispatchPermission.TASK_EXECUTE,
            DispatchPermission.TASK_TAG,
            DispatchPermission.TASK_APPENDIX_ATTACH,
            DispatchPermission.INSTANCE_READ,
            DispatchPermission.INSTANCE_READ_FREE_FIELDS,
            DispatchPermission.INSTANCE_READ_TEXT_OWN),
        READER_ROLE, EnumSet.of(
            DispatchPermission.INSTANCE_READ,
            DispatchPermission.INSTANCE_READ_FREE_FIELDS),
        TEXT_READER_ROLE, EnumSet.of(
            DispatchPermission.INSTANCE_READ,
            DispatchPermission.INSTANCE_READ_FREE_FIELDS,
            DispatchPermission.INSTANCE_READ_TEXT));

    @Override
    public Uni<SecurityIdentity> augment(SecurityIdentity identity,
                                         AuthenticationRequestContext context) {
        return Uni.createFrom().item(withPermissions(identity));
    }

    /**
     * The identity with the permissions its roles stand for. The checker is
     * added also where the roles stand for none, so that an identity this
     * source has seen always answers a permission by what was granted, and
     * never by the absence of any checker.
     *
     * <p>A declared call asks for its permission over the scope it addresses,
     * a {@link ScopePermission}. The realm roles are the tenant's, not a
     * scope's, so this source answers it alike for every scope: held where
     * the roles stand for the permission. Which scope the caller may see and
     * write to is the platform's directory, decided by the call itself before
     * and after this check (C1.3, C8.7); the resolver that replaces this source
     * answers the scope as well.
     */
    public static SecurityIdentity withPermissions(SecurityIdentity identity) {
        if (identity.isAnonymous()) {
            return identity;
        }
        Set<String> held = grantedTo(identity.getRoles()).stream()
            .map(DispatchPermission::wireName)
            .collect(Collectors.toUnmodifiableSet());
        return QuarkusSecurityIdentity.builder(identity)
            .addPermissionChecker(required -> Uni.createFrom().item(holds(held, required)))
            .build();
    }

    /** Whether the permissions held, by their names, admit the one a check asks for. */
    static boolean holds(Set<String> held, Permission required) {
        if (required instanceof ScopePermission scoped) {
            return held.contains(scoped.getName());
        }
        return held.stream().map(StringPermission::new)
            .anyMatch(permission -> permission.implies(required));
    }

    /** The permissions a set of realm roles stands for: the union of each role's. */
    static Set<DispatchPermission> grantedTo(Set<String> roles) {
        Set<DispatchPermission> granted = EnumSet.noneOf(DispatchPermission.class);
        roles.stream()
            .map(GRANTED::get)
            .filter(Objects::nonNull)
            .forEach(granted::addAll);
        return granted;
    }
}
