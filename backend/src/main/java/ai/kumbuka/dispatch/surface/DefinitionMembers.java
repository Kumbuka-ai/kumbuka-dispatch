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
 * C12; ADR-0039), to the declaration of the creation of a task and of the
 * start of an instance (REA-0029 D10), and to the declaration of the answer
 * of the read of a task (REA-0029 D18).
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
 * <p>An added member a call takes as an argument, one of {@link #field()},
 * {@link #activity()}, {@link #task()} or {@link #instance()}, is declared as
 * every argument is, with its type, its requiredness, its fallback and its
 * description. An added member of {@link #taskAnswer()} is declared by its
 * name alone, under {@code answer.fields} of {@code read}: its description is
 * demanded and checked at start-up, but does not stand in the declaration.
 * One that repeats the name of a declared member refuses the start of the
 * service.
 *
 * <p><strong>The creation of a task and the start of an instance.</strong>
 * The members of {@link #task()} are added under {@code fields} to {@code
 * create}, which creates a task; those of {@link #instance()} under {@code
 * fields} to {@code start} and to {@code create}, whose short form without a
 * parent starts an instance, and a create with a parent refuses them as
 * members of the instance it joins. The form check hands each that arrived,
 * unread and by its declared name, to the check of the added members before
 * anything is written; the read of a task and of an instance answers under
 * {@code fields} what the reader of the added members returns for it, and the
 * declaration of the answer of {@code read} names the members of both lists.
 * An added member of these two lists is placed under {@code fields}, and one
 * placed elsewhere, or one that repeats a name the call or the answer of
 * {@code read} declares, refuses the start of the service. The core names
 * none of them; the community build adds none, so it refuses each as an
 * unknown argument (DEC-0055).
 *
 * <p><strong>The answer of the read of a task.</strong> The members of {@link
 * #taskAnswer()} are added to the declaration of the answer of {@code read}
 * alone, after those of both lists above, and to no call: they stand in no
 * argument and no input schema of a tool, so no call takes them, and the
 * read of a task answers them under {@code fields} as it answers the others,
 * from the reader of the added members (REA-0029 D18). The declaration names
 * each by its name alone, as {@code answer.fields} carries names only. Each is
 * described and placed under {@code fields}, and one placed elsewhere, one
 * without a description, or one that repeats a name the answer of {@code
 * read} carries itself or one of the two lists above names, refuses the start
 * of the service. The community build adds none, so its declaration stays as it is.
 *
 * <p><strong>Types, permissions and forms.</strong> The same bean names what
 * else the build adds to the declaration (REA-0027 D28 (3), D29 (2)), each
 * none by default: the types its type check carries beyond the community
 * catalogue ({@link #types()}), which the description of the type of an entry
 * of {@code fields.schema} names after the catalogue; the permissions it
 * checks without a call of its own ({@link #permissions()}), which the
 * declaration carries under {@code permissions} and the start-up check holds
 * as the permission of an added call; and the forms it may answer in place of
 * a value ({@link #forms()}), which the declaration carries under {@code
 * value_forms}. The core names none of them.
 */
public interface DefinitionMembers {

    /** The members added to an entry of {@code fields.schema}, in their order. */
    List<Argument> field();

    /** The members added to an entry of {@code fields.activities}, in their order. */
    List<Argument> activity();

    /**
     * The members added to the creation of a task, under {@code fields} of
     * {@code create}, in their order; none where the build adds none.
     */
    default List<Argument> task() {
        return List.of();
    }

    /**
     * The members added to the start of an instance, under {@code fields} of
     * {@code start} and of {@code create}, in their order; none where the
     * build adds none.
     */
    default List<Argument> instance() {
        return List.of();
    }

    /**
     * The members added to the answer of the read of a task alone, under
     * {@code fields} of the answer of {@code read}, in their order; no call
     * takes them as an argument. None where the build adds none (REA-0029
     * D18).
     */
    default List<Argument> taskAnswer() {
        return List.of();
    }

    /**
     * The types the type check of the build carries beyond the community
     * catalogue, by their names, in their order; none where the build adds
     * none (REA-0027 D28 (3)).
     */
    default List<String> types() {
        return List.of();
    }

    /**
     * The permissions the build checks without a call of its own, by their
     * wire names, in their order; none where the build checks none (REA-0027
     * D29 (2)).
     */
    default List<String> permissions() {
        return List.of();
    }

    /**
     * The forms the build may answer in place of a value, in their order;
     * none where the build answers every value as it is (REA-0027 D29 (2)).
     */
    default List<ValueForm> forms() {
        return List.of();
    }
}
