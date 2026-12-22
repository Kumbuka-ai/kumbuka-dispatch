/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.tenancy;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import jakarta.inject.Inject;
import jakarta.ws.rs.NotAuthorizedException;
import org.eclipse.microprofile.config.Config;

import java.util.UUID;

/**
 * The tenant resolver, failing on a switch in one of two ways.
 *
 * <p>Enabled only by the test profile that selects it. Off, it answers the
 * configured tenant as the service's own resolver does. {@link
 * Failure#TECHNICAL} throws an {@link IllegalStateException}, as a resolver
 * whose tenant directory is out of reach would; {@link Failure#REFUSAL} throws
 * a {@link NotAuthorizedException}, as a resolver that refuses the request
 * does.
 */
@Alternative
@ApplicationScoped
public class FailingTenantResolver implements TenantResolver {

    /** The message of the technical failure, which no answer may carry. */
    public static final String DEFECT = "zzdefect5129 the tenant directory is out of reach";

    /** How the resolver fails while switched on. */
    public enum Failure { NONE, TECHNICAL, REFUSAL }

    private static volatile Failure failure = Failure.NONE;

    @Inject Config config;

    /** Fails in the given way from now on; {@link Failure#NONE} switches it off. */
    public static void fail(Failure how) {
        failure = how;
    }

    @Override
    public UUID currentTenant() {
        return switch (failure) {
            case TECHNICAL -> throw new IllegalStateException(DEFECT);
            case REFUSAL -> throw new NotAuthorizedException("Bearer");
            case NONE -> TenancyConfigurationGuard.requireConfigured(config);
        };
    }
}
