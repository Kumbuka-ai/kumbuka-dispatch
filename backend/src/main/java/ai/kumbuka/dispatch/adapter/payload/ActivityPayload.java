/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.adapter.payload;

import com.fasterxml.jackson.annotation.JsonAnyGetter;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.Map;

/**
 * One activity of a definition version: what a delivery of its tasks needs,
 * the outcome labels it may carry, the fields of its result contract, the
 * input its tasks take and whether their executor may ask, and after them the
 * members a build added to it, as its additional store answered them
 * (REA-0027 D30 (1)).
 *
 * @param added the members a build added, by their declared names, each
 *              written as a member of the activity itself after the members
 *              above; none in the community build
 */
public record ActivityPayload(
    @JsonProperty("name") String name,
    @JsonProperty("verdict_required") boolean verdictRequired,
    @JsonProperty("outcome_required") boolean outcomeRequired,
    @JsonProperty("criteria_required") boolean criteriaRequired,
    @JsonProperty("outcome_labels") List<String> outcomeLabels,
    @JsonProperty("result_contract") List<ContractFieldPayload> resultContract,
    @JsonProperty("input_kind") String inputKind,
    @JsonProperty("may_ask") boolean mayAsk,
    @JsonAnyGetter Map<String, Object> added) {
}
