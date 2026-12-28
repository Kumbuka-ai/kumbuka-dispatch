/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.adapter.payload;

import ai.kumbuka.dispatch.domain.Actor;
import ai.kumbuka.dispatch.surface.Surface;
import ai.kumbuka.dispatch.surface.VerbSurface;
import io.quarkus.security.ForbiddenException;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

/**
 * The calls a replaceable part added to an instance, made as {@link
 * DeclaredCalls} makes the core's, by both adapters once they checked the
 * form and resolved the scope the call names (REA-0029 D15 (2), (5)).
 *
 * <p>The permission such a call checks is a name the part declares, known
 * only when the build runs, so it is checked here programmatically rather
 * than by an annotation: the same {@link
 * ai.kumbuka.dispatch.domain.ScopePermission} over the scope the call
 * addresses, put to the caller's identity ({@link Actor#holds(String,
 * String)}). A caller without it is refused before the call is made, with the
 * security layer's exception, which the adapter's edge answers as it answers
 * a core call's ({@link CallRefusals#ofPermission}); the lock of the scope
 * and the write right are decided only after this check, by the call. The
 * check is necessary, never sufficient: the part may check further and
 * refuse, before it writes or after, with a refusal of the code table or with
 * a reason of its own ({@code ADDED_CALL_REFUSED}), which reaches the edge
 * after the transaction of the call rolled back and is answered there, as
 * the refusal of the permission is ({@link CallRefusals#ofAddedCall}).
 */
@ApplicationScoped
public class AddedCallGate {

    @Inject VerbSurface verbs;

    /**
     * A call a part added, under the permission it declares, answered as the
     * instance it was made on, with the calls open to the caller named on the
     * surface the caller came through (C6.2).
     *
     * @throws ForbiddenException where the caller does not hold the permission
     *                            over the scope the call addresses
     */
    public InstancePayload make(Actor actor, AddedCallForm.Checked call, Surface surface) {
        if (!actor.holds(call.call().permission(), call.scope())) {
            throw new ForbiddenException();
        }
        return Payloads.instance(verbs.added(actor, call.call(), call.address(),
            call.arguments(), call.key()), surface);
    }
}
