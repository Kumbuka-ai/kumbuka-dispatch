/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import java.util.List;

/**
 * The members a build adds to the declaration of {@code define}, beyond the
 * members {@link ProcessVerb#DEFINE} declares for an entry of {@code
 * fields.schema} and of {@code fields.activities} (REA-0027 D22; ADR-0018/C5,
 * C12; ADR-0039).
 *
 * <p><strong>How a build adds them.</strong> The community build carries
 * {@link CommunityDefinitionMembers}, which adds none. A build that adds
 * members carries its own bean of this type as a CDI alternative with a
 * priority, as it replaces the type check and the additional store (REA-0026
 * D26). The bean container of this service resolves beans and the
 * alternatives it enables when the application is built, so which members the
 * declaration of {@code define} carries is fixed with the build: there is no
 * switch and nothing is looked for at run time. Every reader of the
 * declaration is handed the one bean the build resolved: the document {@code
 * GET /api/declaration} serves and the start-up check of it ({@link
 * SurfaceDeclaration#asMap(DefinitionMembers)}), the tool list of the
 * assistant surface, and the form check of {@code define}, which closes an
 * entry against the members declared here and hands each added member that
 * arrived, unread and by its declared name, to the type check of the
 * definition. The core names none of them.
 *
 * <p>An added member is declared as every member is, with its type, its
 * requiredness, its fallback and its description; one that repeats the name
 * of a declared member refuses the start of the service.
 */
public interface DefinitionMembers {

    /** The members added to an entry of {@code fields.schema}, in their order. */
    List<Argument> field();

    /** The members added to an entry of {@code fields.activities}, in their order. */
    List<Argument> activity();
}
