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
 * The shape of a call's answer, by its name in the declaration, with the
 * members the answer carries at its top level and what its member {@code
 * fields} carries.
 *
 * <p>The members are this service's, as the records of {@code adapter.payload}
 * write them. A name a router does not know yet is the router's to take up
 * when it binds the declaration (ADR-0039).
 */
public enum AnswerShape {

    /**
     * A seeded definition version. Its {@code fields} carry the head of the
     * version, its schema, its enumerations, its activities, its start
     * contract and the enumerations of the platform's system fields. It
     * carries no address and no conflict token: a version is no object of the
     * address form, and no call writes one.
     */
    DEFINITION(List.of(Member.FIELDS), List.of(Member.SELECTOR, Member.VERSION, Member.STATE,
        "verdict_required", "outcome_required", "outcome_labels", "schema", "enumerations",
        "activities", "start_contract", "system_enumerations")),

    /**
     * An instance, as every act on it answers it (C6.1): its complete address,
     * its head under {@code fields}, its conflict token, and the calls open to
     * the caller under {@code next}. A closed instance has none open and is
     * finished, so it waits for nothing. The resolution stands only on a closed
     * instance, the title only where its start gave one.
     */
    INSTANCE(List.of(Member.ADDRESS, Member.FIELDS, Member.CONFLICT_TOKEN, Member.NEXT),
        List.of(Member.SELECTOR, Member.NUMBER, Member.VERSION, "title", Member.STATE,
            Member.RESOLUTION)),

    /**
     * A task, as {@code create}, {@code update}, {@code send} and the calls of
     * its holder answer it (C6.1): its complete address, its place, its state
     * and the attributes of its state under {@code fields}, its conflict token,
     * the calls open to the caller under {@code next}, and what it waits for
     * under {@code waiting_for} where none is open and it is unfinished. The
     * hold reason stands only on a task on hold, the instant of a deferral only
     * on a deferred task, the end of the lease only for its holder, and the
     * resolution only on a closed task. No writing call answers with a text.
     */
    TASK(List.of(Member.ADDRESS, Member.FIELDS, Member.CONFLICT_TOKEN, Member.NEXT,
        Member.WAITING_FOR), Member.TASK_FIELDS),

    /**
     * A task as {@code claim} answers it: as {@link #TASK}, and the receipt
     * the claim handed out at the top level, which the store does not keep
     * (C6.3, C10.5).
     */
    CLAIMED(List.of(Member.ADDRESS, Member.FIELDS, Member.CONFLICT_TOKEN, Member.NEXT,
        Member.WAITING_FOR, "receipt"), Member.TASK_FIELDS),

    /**
     * A task as {@code appendix_attach} answers it: as {@link #TASK}, and the
     * ordinal of the appendix the call appended at the top level (D46).
     */
    APPENDED(List.of(Member.ADDRESS, Member.FIELDS, Member.CONFLICT_TOKEN, Member.NEXT,
        Member.WAITING_FOR, "ordinal"), Member.TASK_FIELDS),

    /** The address a deleted draft had, and nothing else. */
    ADDRESS(List.of(Member.ADDRESS), List.of()),

    /**
     * A task or an instance as {@code read} answers it (C6.1, D39): as a
     * transition answers it, and besides the members of its control. A task
     * adds its title, its role, its activity, its due date (D47), how the
     * caller stands to its holder, its lapses, whether it is parked, the
     * identifiers of its criteria, the control of the open bundle while it
     * waits for a question, the delivery that waits or holds, the tokens of
     * its tags, the task it was curated into and the number of its
     * appendices, and its texts by type and suffix; an instance its trigger, its references, its values in force with when
     * each was written and accepted, the outcome of its return once closed,
     * and its texts by type. No text, no free field, no uuid and no actor.
     */
    HEAD(List.of(Member.ADDRESS, Member.FIELDS, Member.CONFLICT_TOKEN, Member.NEXT,
        Member.WAITING_FOR), List.of(Member.SELECTOR, Member.NUMBER, "sub", Member.VERSION,
            "title", Member.STATE, "hold_reason", "not_before", "lease_expires_at",
            Member.RESOLUTION, "apparatus", "activity", "due_date", "holder", "lapse_count",
            "parked", "criteria", "bundle", "delivery", "tags", "curated_in", "appendices",
            "trigger", "references", "values", "outcome", "texts")),

    /**
     * One named part of the texts of a task or an instance, the answer that
     * carries the texts of a task: the address, the part, its texts in their
     * order and the number of addenda of the texts read. The trace and the
     * refusal of a call a build adds carry a text the part forms instead:
     * that it holds no text of a task is the part's duty, and the core checks
     * its form alone.
     */
    TEXT(List.of(Member.ADDRESS, "part", "texts", "addenda"), List.of()),

    /**
     * The documents of free fields of a task or an instance (C6.1, D15): a
     * task's commission and the return in force, an instance's start and
     * return; a document there is none of is absent.
     */
    FREE_FIELDS(List.of(Member.ADDRESS, Member.FIELDS, Member.CONFLICT_TOKEN, Member.NEXT,
        Member.WAITING_FOR), List.of("commission", "start", "return")),

    /** One page of the acts of an instance (ADR-0049, C9.2): the acts and the next cursor. */
    TRACE(List.of(Member.OBJECTS, Member.NEXT_CURSOR), List.of()),

    /**
     * One page of the appendices of a task (ADR-0049, C9.2, D46): the
     * appendices, each with its ordinal, title, body, media type, the time
     * and the author of its act, and the next cursor.
     */
    APPENDICES(List.of(Member.OBJECTS, Member.NEXT_CURSOR), List.of()),

    /**
     * One page of a listing (ADR-0049, C9.2): the objects and the next
     * cursor. Each object is an entry of C6.1 with the head a call on it
     * answers -- a task with its tags and its due date (D47), an instance
     * with its title -- and no
     * text, free field, uuid or actor (D40).
     */
    LISTING(List.of(Member.OBJECTS, Member.NEXT_CURSOR), List.of());

    /** The names of the members several answers carry, each written once. */
    private static final class Member {

        static final String ADDRESS = "address";
        static final String FIELDS = "fields";
        static final String CONFLICT_TOKEN = "conflict_token";
        static final String NEXT = "next";
        static final String SELECTOR = "selector";
        static final String NUMBER = "number";
        static final String VERSION = "version";
        static final String STATE = "state";
        static final String RESOLUTION = "resolution";
        static final String WAITING_FOR = "waiting_for";
        static final String OBJECTS = "objects";
        static final String NEXT_CURSOR = "next_cursor";

        /** What {@code fields} of a task carries, in its order. */
        static final List<String> TASK_FIELDS = List.of(SELECTOR, NUMBER, "sub", STATE,
            "hold_reason", "not_before", "lease_expires_at", RESOLUTION);

        private Member() {
        }
    }

    private final List<String> members;
    private final List<String> fields;

    AnswerShape(List<String> members, List<String> fields) {
        this.members = List.copyOf(members);
        this.fields = List.copyOf(fields);
    }

    /** The members of the answer at its top level. */
    public List<String> members() {
        return members;
    }

    /** What the member {@code fields} of the answer carries. */
    public List<String> fields() {
        return fields;
    }
}
