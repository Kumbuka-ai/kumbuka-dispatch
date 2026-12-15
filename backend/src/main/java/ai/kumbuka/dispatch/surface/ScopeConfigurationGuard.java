/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import io.quarkus.runtime.StartupEvent;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.interceptor.Interceptor;
import org.eclipse.microprofile.config.Config;
import org.eclipse.microprofile.config.ConfigProvider;

import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.UUID;

/**
 * Refuses to start without this deployment's own scope.
 *
 * <p>The tenant is checked by the tenancy template's
 * {@code tenancy.TenancyConfigurationGuard}, which is the same in every
 * service and names the tenant alone (C19.2). The scope is this service's
 * own key: its value reaches the store line as the Flyway placeholder
 * {@code dispatchScopeId}, and a guessed scope would be written into whatever
 * a migration declares against it, in a database that keeps it, because an
 * applied migration is not edited. So it has no default either, and this
 * class refuses the start where it is absent, empty, blank, unexpandable or
 * no uuid, naming the key and the variable.
 *
 * <p><strong>Empty is not set.</strong> An exported-but-empty environment
 * variable is the ordinary shape of a misconfigured deployment, and it arrives
 * as a present key with a blank value rather than as an absent one.
 *
 * <p>A refusal is one line of its own, at WARN, naming the problem by its
 * constant (C13.1, C13.2), then the exception that stops the start; the key,
 * the variable and the value stay in the exception.
 */
@ApplicationScoped
public class ScopeConfigurationGuard {

    /** This deployment's own scope. Environment: {@link #SCOPE_VARIABLE}. */
    public static final String SCOPE_KEY = "dispatch.scope-id";

    /** The environment variable that serves {@link #SCOPE_KEY}. */
    public static final String SCOPE_VARIABLE = "DISPATCH_SCOPE_ID";

    /** As early as an observer of the startup event can, beside the tenant's check. */
    void refuseToStartWithoutTheScope(
            @Observes @Priority(Interceptor.Priority.PLATFORM_BEFORE) StartupEvent event) {
        requireConfigured(ConfigProvider.getConfig());
    }

    /**
     * The scope, or a refusal naming the key and the variable.
     *
     * <p>Takes the {@link Config}, so that the check can be run against a
     * configuration a test assembles, in particular against the shipped
     * {@code application.properties} with no environment behind it.
     */
    public static UUID requireConfigured(Config config) {
        Optional<String> raw = read(config);
        if (raw.isEmpty() || raw.get().isBlank()) {
            PlatformLog.startRefused(PlatformLog.StartProblem.SCOPE_NOT_SET);
            throw new IllegalStateException(("%s is not set, and it has no default. It is this "
                + "deployment's own scope; it reaches the store line as a Flyway placeholder and "
                + "an applied migration is not edited afterwards. Set the environment variable "
                + "%s to the uuid of this deployment's scope and start again.")
                .formatted(SCOPE_KEY, SCOPE_VARIABLE));
        }
        try {
            return UUID.fromString(raw.get().trim());
        } catch (IllegalArgumentException e) {
            PlatformLog.startRefused(PlatformLog.StartProblem.SCOPE_NOT_A_UUID);
            throw new IllegalStateException(("%s is set to a value that is not a uuid. It is "
                + "this deployment's own scope and is read as a uuid. Set %s to a uuid.")
                .formatted(SCOPE_KEY, SCOPE_VARIABLE));
        }
    }

    /**
     * The value, or empty, also where the value cannot be resolved at all: a
     * property written as an unexpanded reference to an absent variable raises
     * rather than answering empty.
     */
    private static Optional<String> read(Config config) {
        try {
            return config.getOptionalValue(SCOPE_KEY, String.class);
        } catch (NoSuchElementException e) {
            return Optional.empty();
        }
    }
}
