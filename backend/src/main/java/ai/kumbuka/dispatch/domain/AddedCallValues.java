/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.tenancy.TenantBound;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * The port through which a call a replaceable part added to an instance
 * writes values of that instance (REA-0029 D12 (3), D15): a bean of the core,
 * not replaceable.
 *
 * <p>One write is one act {@code added_call} on the instance, about no task,
 * with the declared name of the call and the name of the permission the part
 * declared for it, or no act at all. Under the lock of the instance, which
 * every act on the instance or its tasks takes first, the port refuses a
 * closed instance, checks every entry against every field without a parent
 * of the version the instance is bound to, none of them required, with the
 * type check the build carries (DEC-0056/C8), and only then writes the act,
 * the values under it, puts them in force as the start does, and hands the
 * act with its checked values to the additional store the build carries, in
 * the same transaction. A refusal of one entry refuses the write before
 * anything is written.
 *
 * <p>An entry writes its field {@link Mode#WHOLE whole}, as a start writes
 * it, or {@link Mode#APPEND appends} to the list in force of a field marked
 * many: under the act stands the whole new list, the elements in force first
 * in their order and the ones given after them, read under the lock of the
 * instance and checked as one list (D15 (4)).
 *
 * <p>Nothing here checks the caller's permission or the form of the call: the
 * call that uses the port does both before it. The community build adds no
 * call, so nothing in it calls the port. Refusals carry the codes of the
 * start and name the path of a field, never a value (DEC-0056/C21). Logs
 * nothing (DEC-0051, C4).
 */
@ApplicationScoped
@TenantBound
public class AddedCallValues {

    /** How an entry writes its field. */
    public enum Mode {

        /**
         * The value replaces what is in force, as a start writes it: a
         * single value, a record or a whole list.
         */
        WHOLE,

        /**
         * The values given, a list, are appended to the list in force of a
         * field marked many; one without a list in force takes them as its
         * list.
         */
        APPEND
    }

    /**
     * One field a call writes.
     *
     * @param field the name of a field without a parent of the instance's version
     * @param value the value as the wire carries it, as a start hands it in: for
     *              {@link Mode#APPEND} the list of the values to append
     * @param mode  how the value is written
     */
    public record Entry(String field, Object value, Mode mode) {

        public Entry {
            Objects.requireNonNull(field, "field");
            Objects.requireNonNull(value, "value");
            Objects.requireNonNull(mode, "mode");
        }
    }

    /**
     * What a write answers: its act, and the values it put in force, each a
     * whole value in the order of the declaration; of an appended list the
     * whole new list.
     */
    public record Written(Act act, List<CheckedField> values) {

        public Written {
            values = List.copyOf(values);
        }
    }

    /**
     * Not yet built: the red state of the probes of the port.
     *
     * @throws UnsupportedOperationException always
     */
    @Transactional
    public Written write(Actor actor, InstanceAddress address, UUID scopeId, String callName,
                         List<Entry> entries, Provenance.Named provenance) {
        throw new UnsupportedOperationException("the port is not built yet");
    }
}
