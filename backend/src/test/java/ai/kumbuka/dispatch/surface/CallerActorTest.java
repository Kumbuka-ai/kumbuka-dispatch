/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import ai.kumbuka.dispatch.domain.Actor;
import ai.kumbuka.dispatch.domain.DispatchException;
import ai.kumbuka.dispatch.domain.DispatchPermission;
import ai.kumbuka.dispatch.domain.IdentityKind;
import io.quarkus.security.StringPermission;
import io.quarkus.security.runtime.QuarkusPrincipal;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.smallrye.mutiny.Uni;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * How the actor is derived from the identity: its subject, the permissions
 * of this service the identity holds, whoever handed them to it, and the kind
 * of the identity its verified token names; and what is refused rather than
 * defaulted.
 *
 * <p>The identities here hold permissions directly, as the platform's
 * resolver will hand them over, and carry no role: the actor reads no role.
 * A default would decide a permission by omission, and the omission would be
 * invisible.
 */
class CallerActorTest {

    @Test
    void the_actor_holds_the_permissions_the_identity_holds_and_the_tokens_subject() {
        Actor actor = actorFor("an-agent", List.of("dispatch.task.execute",
            "dispatch.instance.read", "dispatch.instance.read-text-own"));

        assertThat(actor.permissions()).containsExactlyInAnyOrder(
            DispatchPermission.TASK_EXECUTE, DispatchPermission.INSTANCE_READ,
            DispatchPermission.INSTANCE_READ_TEXT_OWN);
        assertThat(actor.subject())
            .as("authorship is derived from the token's stable subject and never accepted "
                + "from a caller, so a surface that read it from a body would let one "
                + "caller sign another's name to a transition")
            .isEqualTo("an-agent");
    }

    @Test
    void a_permission_outside_the_catalogue_is_not_carried() {
        Actor actor = actorFor("an-operator", List.of("dispatch.task.commission",
            "worklist.item.write"));

        assertThat(actor.permissions()).containsExactly(DispatchPermission.TASK_COMMISSION);
    }

    @Test
    void an_identity_holding_no_permission_of_the_service_is_refused_rather_than_defaulted() {
        assertThatThrownBy(() -> actorFor("a-stranger", List.of()))
            .isInstanceOf(DispatchException.class)
            .extracting(e -> ((DispatchException) e).reason())
            .isEqualTo(DispatchException.Reason.ACTOR_UNKNOWN);
    }

    /**
     * A realm role is no permission: an identity that carries the console's
     * role and holds no permission is refused, because the actor reads the
     * permissions and never a role (DEC-0052).
     */
    @Test
    void a_role_without_a_permission_is_no_permission() {
        var identity = QuarkusSecurityIdentity.builder()
            .setPrincipal(new QuarkusPrincipal("a-role-only"))
            .addRole("dispatch-console")
            .addPermissionChecker(required -> Uni.createFrom().item(false));
        CallerActor caller = new CallerActor();
        caller.identity = identity.build();

        assertThatThrownBy(caller::current)
            .isInstanceOf(DispatchException.class)
            .extracting(e -> ((DispatchException) e).reason())
            .isEqualTo(DispatchException.Reason.ACTOR_UNKNOWN);
    }

    /**
     * The kind of the identity is read from the claim {@code identity_kind}
     * of the verified token, the principal quarkus-oidc hands over (DEC-0058/C1):
     * each of the three kinds as named, and nothing where the token carries no
     * such claim, a value that names no kind, or no token at all.
     */
    @Test
    void the_kind_of_the_identity_is_the_one_its_token_names_and_none_without_the_claim() {
        List<String> schema = List.of("dispatch.schema.manage");
        assertThat(actorFor(new TokenPrincipal("a-person", "human"), schema).kind())
            .isEqualTo(IdentityKind.HUMAN);
        assertThat(actorFor(new TokenPrincipal("an-agent", "technical"), schema).kind())
            .isEqualTo(IdentityKind.TECHNICAL);
        assertThat(actorFor(new TokenPrincipal("the-engine", "internal"), schema).kind())
            .isEqualTo(IdentityKind.INTERNAL);
        assertThat(actorFor(new TokenPrincipal("no-claim", null), schema).kind())
            .as("a token without the claim names no kind").isNull();
        assertThat(actorFor(new TokenPrincipal("a-guess", "Human"), schema).kind())
            .as("a value that names no kind names none").isNull();
        Actor person = actorFor(new TokenPrincipal("a-person", "human"), schema);
        assertThat(person.human()).as("and only the human kind is a person").isTrue();
        assertThat(actorFor(new QuarkusPrincipal("not-a-token"), schema).human())
            .as("RED STATE, observed: a principal that is no token names no kind, so the same "
                + "subject is no person without its claim")
            .isFalse();
    }

    /** An identity of {@code subject} holding exactly the permissions named. */
    private static Actor actorFor(String subject, List<String> held) {
        return actorFor(new QuarkusPrincipal(subject), held);
    }

    /** An identity of the principal given holding exactly the permissions named. */
    private static Actor actorFor(java.security.Principal principal, List<String> held) {
        List<StringPermission> permissions = held.stream().map(StringPermission::new).toList();
        var identity = QuarkusSecurityIdentity.builder()
            .setPrincipal(principal)
            .addPermissionChecker(required -> Uni.createFrom().item(
                permissions.stream().anyMatch(p -> p.implies(required))));

        CallerActor caller = new CallerActor();
        caller.identity = identity.build();
        return caller.current();
    }
}
