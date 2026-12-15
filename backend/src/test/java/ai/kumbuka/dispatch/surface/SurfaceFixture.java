/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import ai.kumbuka.dispatch.platform.PlatformFixture;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.quarkus.test.security.TestIdentityAssociation;

/**
 * The identities the surface probes call as, and the accounts behind them.
 *
 * <p>Two are needed rather than one because the two guarantees this surface
 * carries are permissions bound to the caller: an executing apparatus does not
 * receive the body of an exchange it has not claimed, and it cannot ratify. A
 * suite with one identity could observe neither, and would report the surface
 * as covered.
 *
 * <p>The identity is switched programmatically rather than per test method,
 * because the acts under test form a chain across both capacities — a console
 * commissions, an executor takes up and answers, the console ratifies — and
 * splitting that chain across methods would mean staging the middle of it
 * behind the surface being probed.
 */
public final class SurfaceFixture {

    /** The scope the staged directory publishes, by the name a caller uses. */
    public static final String SCOPE = SubstrateDatabaseResource.PROBE_SCOPE_SLUG;

    /** A selector V5 declares for this deployment's own scope. */
    public static final String SELECTOR = "sprint";

    /** The three scopes beside the ordinary one, by the names a caller uses. */
    public static final String GLOBAL_SCOPE = SubstrateDatabaseResource.GLOBAL_SCOPE_SLUG;
    public static final String PRIVATE_SCOPE = SubstrateDatabaseResource.PRIVATE_SCOPE_SLUG;
    public static final String LOCKED_SCOPE = SubstrateDatabaseResource.LOCKED_SCOPE_SLUG;

    public static final String CONSOLE = "probe-console";
    public static final String EXECUTOR = "probe-executor";
    public static final String OTHER_EXECUTOR = "probe-executor-2";

    /**
     * A second console identity.
     *
     * <p>Exists for one rule that cannot be observed with a single one: an
     * idempotency key is remembered "per caller and per scope", so the
     * statement that another caller's key of the same name is another key
     * needs another caller.
     */
    public static final String OTHER_CONSOLE = "probe-console-2";

    /**
     * A console identity whose membership is muted, and therefore holds no
     * write right over a service channel.
     *
     * <p>A capacity and a write right are different things and this fixture
     * exists to keep them apart: the identity carries the console role, so
     * every refusal it meets is the platform's answer about the membership
     * and not this service's about the caller's capacity.
     *
     * <p>Not in the loop below that registers the others: the substrate
     * already staged it, WITH the mute flag set. Registering it again here
     * would be a second INSERT of the same subject, and the one that carries
     * the flag is the substrate's.
     */
    public static final String MUTED = SubstrateDatabaseResource.MUTED_SUBJECT;

    /**
     * An identity holding both capacities: the person who works alone, or
     * through assistants acting under the person's own login (TAR-0004
     * section 3). It takes whichever part a call asks for.
     */
    public static final String BOTH = "probe-both";

    /**
     * An identity whose permissions of this service are read permissions only:
     * the realm role {@code dispatch-reader}, a member like the others.
     */
    public static final String READER = "probe-reader";

    private SurfaceFixture() {
    }

    /**
     * Grants the directory read and registers the probing subjects as active
     * members of the tenant.
     *
     * <p>Membership is what the read contract answers on: existence in its
     * result IS the permission, so a subject with no account resolves no scope
     * and every probe would fail at stage 2 with a 404 that looks like a
     * missing fixture.
     */
    public static void stage() {
        PlatformFixture.grantDirectoryAccess();
        declareSelectorInTheOtherScopes();
        for (String subject : new String[] {CONSOLE, OTHER_CONSOLE, EXECUTOR,
            OTHER_EXECUTOR, BOTH, READER}) {
            PlatformFixture.run(
                "SELECT set_config('app.tenant_id', '"
                    + SubstrateDatabaseResource.TENANT_ID + "', false)",
                "INSERT INTO public.user_account (tenant_id, subject) SELECT '"
                    + SubstrateDatabaseResource.TENANT_ID + "', '" + subject + "' "
                    + "WHERE NOT EXISTS (SELECT 1 FROM public.user_account WHERE subject = '"
                    + subject + "')",
                "RESET app.tenant_id");
        }
    }

    /** The realm role of a console identity, as the realm names it. */
    public static final String CONSOLE_ROLE = "dispatch-console";

    /** The realm role of an executor, as the realm names it. */
    public static final String EXECUTOR_ROLE = "dispatch-executor";

    /** The realm role of a reader, as the realm names it: read permissions only. */
    public static final String READER_ROLE = "dispatch-reader";

    /** Calls as a human-facing console identity. */
    public static void asConsole(TestIdentityAssociation identity) {
        as(identity, CONSOLE, CONSOLE_ROLE);
    }

    /** Calls as a second console identity, for the rules that are per caller. */
    public static void asOtherConsole(TestIdentityAssociation identity) {
        as(identity, OTHER_CONSOLE, CONSOLE_ROLE);
    }

    /** Calls as the executing apparatus. */
    public static void asExecutor(TestIdentityAssociation identity) {
        as(identity, EXECUTOR, EXECUTOR_ROLE);
    }

    /** Calls as a second executor, which is how "only the holder" is observable. */
    public static void asOtherExecutor(TestIdentityAssociation identity) {
        as(identity, OTHER_EXECUTOR, EXECUTOR_ROLE);
    }

    /** Calls as the identity whose permissions are read permissions only. */
    public static void asReader(TestIdentityAssociation identity) {
        as(identity, READER, READER_ROLE);
    }

    /** Calls as the identity holding both roles. */
    public static void asBoth(TestIdentityAssociation identity) {
        as(identity, BOTH, CONSOLE_ROLE, EXECUTOR_ROLE);
    }

    /**
     * Calls as the member whose membership is muted, under both roles: it holds
     * every permission of the catalogue, so every write passes the check of its
     * permission and meets the platform's answer about the write right (C8.7,
     * permission before object rules).
     */
    public static void asMutedHoldingEveryPermission(TestIdentityAssociation identity) {
        as(identity, MUTED, CONSOLE_ROLE, EXECUTOR_ROLE);
    }

    /** Calls as a console identity whose membership is muted. */
    public static void asMutedConsole(TestIdentityAssociation identity) {
        as(identity, MUTED, CONSOLE_ROLE);
    }

    /**
     * Declares this service's selector in the three scopes V5 does not reach.
     *
     * <p>V5 declares selectors for the ONE scope this deployment is configured
     * for, which is correct and is not widened here. The other three scopes
     * are the substrate's, and without a selector every call into them would
     * stop at stage 3 — so a probe could never tell "the scope rule let me
     * through" from "the scope rule refused me", which is the entire
     * distinction the scope rules are about.
     *
     * <p>Written as the fixture's own act, as the container superuser, for the
     * same reason the platform directory is: it stands in for a deployment
     * step and is not a migration this service performs.
     */
    private static void declareSelectorInTheOtherScopes() {
        for (String scopeId : new String[] {
                SubstrateDatabaseResource.GLOBAL_SCOPE_ID,
                SubstrateDatabaseResource.PRIVATE_SCOPE_ID,
                SubstrateDatabaseResource.LOCKED_SCOPE_ID}) {
            PlatformFixture.run(
                "INSERT INTO dispatch.selector (tenant_id, scope_id, name, next_number) "
                    + "SELECT '" + SubstrateDatabaseResource.TENANT_ID + "', '" + scopeId
                    + "', '" + SELECTOR + "', 1 "
                    + "WHERE NOT EXISTS (SELECT 1 FROM dispatch.selector WHERE scope_id = '"
                    + scopeId + "' AND name = '" + SELECTOR + "')");
        }
    }

    /** Calls as an authenticated token carrying neither role. */
    public static void asCapacitylessToken(TestIdentityAssociation identity) {
        as(identity, CONSOLE);
    }

    /**
     * Calls as a console identity whose token names it technical: a connected
     * system holding the console's role, which {@code activate} refuses
     * (REA-0026 D7, D29).
     */
    public static void asTechnicalConsole(TestIdentityAssociation identity) {
        asKind(identity, CONSOLE, TokenPrincipal.TECHNICAL, CONSOLE_ROLE);
    }

    /**
     * Calls as a token of {@code subject} carrying the realm roles named, and
     * the permissions the service's interim source hands such a token: the
     * test identity takes the path a token takes, roles in, permissions out,
     * so the probes see the admission a caller with those roles meets. The
     * probing subjects are persons: their token names them human in the claim
     * {@code identity_kind} (DEC-0058/C1).
     */
    private static void as(TestIdentityAssociation identity, String subject, String... roles) {
        asKind(identity, subject, TokenPrincipal.HUMAN, roles);
    }

    /** As above, with the kind of identity the token names. */
    private static void asKind(TestIdentityAssociation identity, String subject, String kind,
                               String... roles) {
        var builder = QuarkusSecurityIdentity.builder()
            .setPrincipal(new TokenPrincipal(subject, kind));
        for (String role : roles) {
            builder.addRole(role);
        }
        identity.setTestIdentity(InterimRolePermissions.withPermissions(builder.build()));
    }

    /** The item URI of an exchange, as this surface exposes it. */
    public static String item(String id) {
        return "/api/" + SCOPE + "/" + SELECTOR + "/" + id;
    }

    /** The collection URI of the selector. */
    public static String collection() {
        return "/api/" + SCOPE + "/" + SELECTOR;
    }

    /**
     * Creates a draft over REST as the current identity, with the fields
     * given, and answers the response.
     */
    public static io.restassured.response.Response create(java.util.Map<String, Object> fields) {
        return io.restassured.RestAssured.given()
            .contentType(io.restassured.http.ContentType.JSON)
            .body(java.util.Map.of("fields", fields))
            .post(collection());
    }

    /** The {@code <number>.<sub>} of the task an answer names. */
    public static String idOf(io.restassured.response.Response answer) {
        String address = answer.jsonPath().getString("address");
        return address.substring(address.lastIndexOf('/') + 1);
    }

    /**
     * Creates a task over REST and sends it, as the current identity, which
     * must be a commissioner; answers its {@code <number>.<sub>}.
     */
    public static String open(String title, String apparatus) {
        io.restassured.response.Response created = create(java.util.Map.of(
            "title", title, "apparatus", apparatus, "text", "the commission of " + title));
        created.then().statusCode(201);
        String id = idOf(created);
        io.restassured.RestAssured.given()
            .header("If-Match", created.header("ETag"))
            .post(item(id) + ":send")
            .then().statusCode(200);
        return id;
    }

    /** The complete address of a task, as the MCP form spells one. */
    public static String address(String id) {
        return "dispatch://" + SCOPE + "/" + SELECTOR + "/" + id;
    }
}
