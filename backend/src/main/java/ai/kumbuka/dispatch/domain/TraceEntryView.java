/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * One act of an instance as {@code read_trace} answers it, in the platform's
 * vocabulary (D13, D17, D39, TAR-0004 2.9): no text of a task or of a caller
 * and never free fields. The one text it may carry is the {@code detail} of a
 * {@link Source}, formed by the part of the edition (1 to 200 characters
 * without a control character, {@link ValueSource}), and only on an {@code
 * added_call} the part names sources for (REA-0029 D19 (3)).
 *
 * @param sequence   its place among the acts of its instance, from 1
 * @param kind       its kind
 * @param task       the complete address of the task it is on; absent on an
 *                   act on the instance alone
 * @param at         its time
 * @param toState    the state it led its task or its instance to
 * @param refersTo   the sequence of the act it refers to; absent where it refers to none
 * @param actor      the subject of the identity that acted (D17)
 * @param owner      the subject of the person that identity belongs to (D13,
 *                   D17); the actor's own where the act names no other
 * @param permission the permission the call checked, on an {@code added_call}
 *                   the name the part declared; absent on an act copied from a
 *                   stock that recorded none
 * @param path       the path the call came by; absent as the permission is
 * @param control    the control its kind carries
 */
public record TraceEntryView(int sequence, String kind, @Nullable String task, Instant at,
                             String toState, @Nullable Integer refersTo, String actor,
                             String owner, @Nullable String permission, @Nullable String path,
                             Control control) {

    /**
     * The control of one act, by its kind; each member absent on every kind
     * that carries none.
     *
     * @param holdReason     why a {@code hold} put its task on hold
     * @param notBefore      the instant a {@code defer} named
     * @param outcome        how an {@code answer} answered its bundle, or the
     *                       outcome label of a {@code deliver}
     * @param verdict        the verdict of a {@code deliver}
     * @param leaseExpiresAt the end of the lease a {@code claim}, {@code renew},
     *                       {@code answer}, {@code resume} or {@code rework} started
     * @param referenceKind  the kind of the reference a {@code refer} set or an
     *                       {@code unrefer} ended
     * @param lapsedAt       the end of the lease at which the hold a {@code
     *                       claim} opened lapsed; absent on a hold that holds or
     *                       an act ended
     * @param callName       the declared name of the call an {@code added_call}
     *                       records (REA-0029 D15 (1))
     * @param valueSources   the sources the build names for an {@code
     *                       added_call}, in its order (D19 (3)); absent on every
     *                       other act and on one it names none for
     */
    public record Control(@Nullable String holdReason, @Nullable Instant notBefore,
                          @Nullable String outcome, @Nullable String verdict,
                          @Nullable Instant leaseExpiresAt, @Nullable String referenceKind,
                          @Nullable Instant lapsedAt, @Nullable String callName,
                          @Nullable List<Source> valueSources) {

        public Control {
            valueSources = valueSources == null ? null : List.copyOf(valueSources);
        }
    }

    /**
     * One source of an {@code added_call}, as the trace answers it (REA-0029
     * D19 (3)).
     *
     * @param field  the name of the field of the instance
     * @param task   the complete address of the task the source names, formed by
     *               the core; absent where it names none, and where the reader
     *               of the trace does not see it (D12 (1))
     * @param detail the detail the build gives
     */
    public record Source(String field, @Nullable String task, String detail) {

        public Source {
            Objects.requireNonNull(field, "field");
            Objects.requireNonNull(detail, "detail");
        }
    }
}
