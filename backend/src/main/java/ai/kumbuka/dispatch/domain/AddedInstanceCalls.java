/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import java.util.List;

/**
 * The calls the build adds to an instance, as the kernel reads them to decide
 * which are open on an instance (REA-0029 D12 (3)). Answered by the surface,
 * which reads the replaceable part once when the application starts; none in
 * the community build.
 */
public interface AddedInstanceCalls {

    /** The calls the build adds, in their declared order. */
    List<AddedInstanceCall> instanceCalls();
}
