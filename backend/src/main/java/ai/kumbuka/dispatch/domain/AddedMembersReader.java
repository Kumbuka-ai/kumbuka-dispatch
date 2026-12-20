/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import java.util.Map;

/**
 * The reader of the members a build adds to {@code create} and to {@code
 * start}, one of the three parts of the seam at the commission a build
 * replaces (REA-0029 D10; REA-0026 D26).
 *
 * <p>The community build carries {@link CommunityAddedMembersReader}, which
 * answers none, so no answer of the community build changes. An enterprise
 * build replaces it by a CDI alternative with a priority (ADR-0018/C5).
 *
 * <p>The read of a task and of an instance asks it once, in the transaction
 * of the read, and answers what it returns under {@code fields}, by the
 * declared names, after the members the read answers itself. A name the read
 * answers itself is a defect of the reader.
 */
public interface AddedMembersReader {

    /**
     * The added members of a task, by their declared names, in the order they
     * are answered; empty where it has none.
     *
     * @param task the task read
     */
    Map<String, Object> task(PlacedTask task);

    /**
     * The added members of an instance, by their declared names, in the order
     * they are answered; empty where it has none.
     *
     * @param instance the instance read
     */
    Map<String, Object> instance(PlacedInstance instance);
}
