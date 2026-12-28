/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.adapter.payload;

import com.fasterxml.jackson.annotation.JsonProperty;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.List;

/**
 * One act of an instance as {@code read_trace} answers it, in the platform's
 * vocabulary (D13, D17, D39): no text of a task or of a caller and never free
 * fields. The one text it may carry is the {@code detail} of a source under
 * {@code value_sources}, formed by the part of the edition (1 to 200
 * characters without a control character), and only on an {@code added_call}
 * the part names sources for (REA-0029 D19 (3)). A member of the control
 * stands only on an act whose kind carries it.
 *
 * @param task           absent on an act on the instance alone
 * @param refersTo       absent where the act refers to no other
 * @param permission     absent on an act copied from a stock that recorded none
 * @param path           absent as the permission is
 * @param holdReason     absent but on a {@code hold}
 * @param notBefore      absent but on a {@code defer}
 * @param outcome        absent but on an {@code answer} and on a {@code deliver}
 *                       that names a label
 * @param verdict        absent but on a {@code deliver} that gives one
 * @param leaseExpiresAt absent but on an act that started a lease
 * @param referenceKind  absent but on a {@code refer} and an {@code unrefer}
 * @param lapsedAt       absent but on a {@code claim} whose hold lapsed
 * @param callName       absent but on an {@code added_call}: the declared name of
 *                       the call a part added
 * @param valueSources   absent but on an {@code added_call} the build names
 *                       sources for: each source as the build names it, in its
 *                       order (REA-0029 D19 (3))
 */
public record TraceEntryPayload(
    @JsonProperty("sequence") int sequence,
    @JsonProperty("kind") String kind,
    @JsonProperty("task") @Nullable String task,
    @JsonProperty("at") Instant at,
    @JsonProperty("to_state") String toState,
    @JsonProperty("refers_to") @Nullable Integer refersTo,
    @JsonProperty("actor") String actor,
    @JsonProperty("owner") String owner,
    @JsonProperty("permission") @Nullable String permission,
    @JsonProperty("path") @Nullable String path,
    @JsonProperty("hold_reason") @Nullable String holdReason,
    @JsonProperty("not_before") @Nullable Instant notBefore,
    @JsonProperty("outcome") @Nullable String outcome,
    @JsonProperty("verdict") @Nullable String verdict,
    @JsonProperty("lease_expires_at") @Nullable Instant leaseExpiresAt,
    @JsonProperty("reference_kind") @Nullable String referenceKind,
    @JsonProperty("lapsed_at") @Nullable Instant lapsedAt,
    @JsonProperty("call_name") @Nullable String callName,
    @JsonProperty("value_sources") @Nullable List<Source> valueSources) {

    /**
     * One source of an {@code added_call}: the field of the instance, the
     * task it names as its complete address, and the detail the build gives.
     *
     * @param task absent where the source names no task, and where the reader
     *             of the trace does not see the task it names (D12 (1))
     */
    public record Source(
        @JsonProperty("field") String field,
        @JsonProperty("task") @Nullable String task,
        @JsonProperty("detail") String detail) {
    }
}
