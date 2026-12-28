/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The calls the build adds to an instance, as the kernel reads them to decide
 * which are open on an instance (REA-0029 D12 (3)), and the sources the build
 * names for the acts they wrote, as the trace answers them (D19 (3)).
 * Answered by the surface,
 * which reads the replaceable part once when the application starts; none in
 * the community build.
 */
public interface AddedInstanceCalls {

    /** The calls the build adds, in their declared order. */
    List<AddedInstanceCall> instanceCalls();

    /**
     * The sources the build names for the acts {@code added_call} of one page
     * of the trace of an instance, by the act (REA-0029 D19 (3)): asked once
     * for the page, and only for a page that shows such an act. An act the
     * answer does not name, or names with no source, carries none; an act it
     * names that was not asked about is ignored. None in the community build.
     *
     * @param scopeId  the scope of the instance, as the directory resolved it
     * @param instance the instance the trace reads
     * @param acts     the acts {@code added_call} of the page, in their order
     */
    default Map<Long, List<ValueSource>> sources(UUID scopeId, InstanceAddress instance,
                                                 List<Act> acts) {
        return Map.of();
    }
}
