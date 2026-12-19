/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import java.util.UUID;

/**
 * An instance as the additional store and the reader of the added members
 * are handed it (REA-0029 D10): its tenant, its scope, its complete address
 * and its key in the store.
 *
 * @param tenant  the tenant the instance belongs to
 * @param scopeId the scope it stands in
 * @param address its complete address
 * @param id      its surrogate in the store
 */
public record PlacedInstance(UUID tenant, UUID scopeId, InstanceAddress address, long id) {
}
