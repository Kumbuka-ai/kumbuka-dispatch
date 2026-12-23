/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import ai.kumbuka.dispatch.domain.Act;
import ai.kumbuka.dispatch.domain.Actor;
import ai.kumbuka.dispatch.domain.AddedCallValues;
import ai.kumbuka.dispatch.domain.InstanceAddress;
import ai.kumbuka.dispatch.domain.Provenance;
import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The calls a build adds to an instance, beside the core's own (REA-0029 D12
 * (3), D15): a replaceable part of the core.
 *
 * <p><strong>How a build adds them.</strong> The community build carries
 * {@link CommunityAddedCalls}, which adds none. A build that adds calls
 * carries its own bean of this type as a CDI alternative with a priority, as
 * it replaces the other parts (REA-0026 D26). The core reads {@link #calls()}
 * once, when the application starts, and carries every call it lists on its
 * whole surface as one of its own: in the declaration, in the tool list of
 * the assistant surface, as a custom method on the address of an instance on
 * REST, and in {@code next} of an instance in the states the call names. The
 * part brings no route and no tool of its own.
 *
 * <p><strong>What the core decides first.</strong> The form of the
 * arguments against the declaration, the scope, the permission the call
 * declares over that scope, and the idempotency key, as for every call. Only
 * then does it hand the call to {@link #make}, in the transaction that writes
 * the act and the key, with the scope resolved, the instance and the
 * arguments that passed the form check.
 */
public interface AddedCalls {

    /** The calls the build adds, in the order the declaration lists them after the core's. */
    List<AddedCall> calls();

    /**
     * Makes one call this part declared, after the core checked its form, its
     * scope, its permission and its idempotency key. Returning is the call's
     * answer: the core answers the instance as it then stands. A refusal is a
     * {@link ai.kumbuka.dispatch.domain.DispatchException} with a reason of
     * the code table (C8.7), and nothing the call wrote stays written.
     *
     * @param call the call as the core hands it over
     */
    void make(Made call);

    /**
     * One call as the core hands it to the part: which call, by whom, on which
     * instance in which resolved scope, with the arguments under {@code
     * fields} that passed the form check, by their declared names. The values
     * of the instance are written through {@link #write}, once at most, which
     * writes them by the port {@link AddedCallValues} as one act {@code
     * added_call} with the call's name and the name of its permission.
     */
    final class Made {

        private final AddedCall call;
        private final Actor actor;
        private final InstanceAddress instance;
        private final UUID scopeId;
        private final Map<String, Object> arguments;
        private final AddedCallValues port;
        private boolean writing;
        private @Nullable Act written;

        Made(AddedCall call, Actor actor, InstanceAddress instance, UUID scopeId,
             Map<String, Object> arguments, AddedCallValues port) {
            this.call = call;
            this.actor = actor;
            this.instance = instance;
            this.scopeId = scopeId;
            this.arguments = Collections.unmodifiableMap(new LinkedHashMap<>(arguments));
            this.port = port;
        }

        /** The call made, as the part declared it. */
        public AddedCall call() {
            return call;
        }

        /** Who makes the call. */
        public Actor actor() {
            return actor;
        }

        /** The instance the call is made on; its scope is the one resolved. */
        public InstanceAddress instance() {
            return instance;
        }

        /** The scope the call addresses, as the platform's directory resolved it. */
        public UUID scopeId() {
            return scopeId;
        }

        /** The arguments under {@code fields} that arrived, by their declared names. */
        public Map<String, Object> arguments() {
            return arguments;
        }

        /**
         * Writes values of the instance through the port, as one act {@code
         * added_call} that names this call and the permission it declares.
         *
         * @throws IllegalStateException where the call wrote before, or tried
         *                               to: one call writes one act at most
         * @see AddedCallValues#write
         */
        public AddedCallValues.Written write(List<AddedCallValues.Entry> entries) {
            if (writing) {
                throw new IllegalStateException("a call writes one act at most");
            }
            writing = true;
            AddedCallValues.Written done = port.write(actor, instance, scopeId, call.name(),
                entries, new Provenance.Named(actor.subject(), null, call.permission(),
                    Provenance.Path.INTERFACE, null));
            written = done.act();
            return done;
        }

        /** The act the call wrote; empty where it wrote none. */
        Optional<Act> act() {
            return Optional.ofNullable(written);
        }
    }
}
