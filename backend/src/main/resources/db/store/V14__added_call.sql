-- Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
-- SPDX-License-Identifier: AGPL-3.0-only
-- This file is part of Kumbuka and is licensed under the GNU Affero
-- General Public License v3.0 only. See the LICENSE file in the
-- repository root for the full licence text.

-- ===========================================================================
-- V14 of the store line: the act that records a call a part added.
--
-- A call a replaceable part adds to an instance and that writes values of the
-- instance writes them through a port of the core, which records the write as
-- an act of its own, added_call, with the declared name of the call
-- (REA-0029 D12 (3), D15 (1)). The act is about the instance alone and names
-- no task. Its permission is a name the part declares, not one of the core's
-- own permissions, and stands as text in the column permission, which is text
-- already (D15 (2)). The community build adds no call and never writes the
-- act.
--
-- MEASURED BEFORE: no column of the line carries the name of a call, and
-- ck_act_object demands a task of every kind it does not name, so an act on
-- the instance alone of a new kind would be refused. The name gets a column
-- of its own on act, beside the payload columns of the other kinds
-- (hold_reason, not_before, human_required, answer_outcome, refusal_reason).
--
-- ADDITIVE ONLY, as every migration of this line from V6 on, and in the form
-- V8 and V12 took a kind of act: two checks widened by the new kind, which
-- every row the store holds satisfies, since no row carries that kind; one
-- nullable column and one check on it, which every row satisfies with the
-- column empty; one check of the audit, which every row satisfies, since it
-- binds the kind added_call alone. No drop of a column or a table, no rename,
-- no narrowing constraint on a kind of V13, no trigger, no grant, and
-- nothing of V1 to V13 changed. N-1 compatible as held by the author: the
-- image before this one names neither the column nor the kind in a
-- statement, so it writes the rows it wrote before, and they satisfy the new
-- checks as they did the old ones.
--
-- 1. ck_act_kind takes the kind added_call: the check is dropped and added
--    again under its name with the kinds of V12 in their order and the new
--    one last, and validated once against every act.
--
-- 2. ck_act_object takes added_call among the kinds about the instance alone,
--    which carry no task: the check is dropped and added again under its
--    name, every other kind as before, and validated once against every act.
--
-- 3. act.call_name, a nullable text, the declared name of the call, carried
--    by an act added_call and by no act of another kind, and on that act
--    holding at least one character outside the class [:space:] of the
--    database. The runtime role inserts it with the act, under the INSERT it
--    holds on the table, and never changes it: it holds no UPDATE on act.
--
-- 4. ck_act_added_call_audit makes an act added_call an entry of the audit
--    (D15 (1)): its permission is present and holds at least one character
--    outside the class [:space:], and its path is present, which ck_act_path
--    of V1 holds to interface or console. The permission and the path of every
--    other kind stay as V1 left them, empty where an imported act carries
--    none.
-- ===========================================================================

-- ---------------------------------------------------------------------------
-- 1. The kind of the act that records a call a part added.
-- ---------------------------------------------------------------------------
ALTER TABLE dispatch.act
    DROP CONSTRAINT ck_act_kind;

ALTER TABLE dispatch.act
    ADD CONSTRAINT ck_act_kind CHECK (kind IN (
        'start', 'send', 'recall', 'claim', 'renew', 'release', 'defer', 'ask', 'answer',
        'hold', 'resume', 'deliver', 'rework', 'accept', 'reject', 'fail', 'withdraw',
        'conclude', 'annotate', 'tag', 'untag', 'refer', 'unrefer', 'relate', 'unrelate',
        'import', 'appendix_attach', 'take_up_refused', 'added_call'));

-- ---------------------------------------------------------------------------
-- 2. The object of an act: the instance alone, either, or a task.
-- ---------------------------------------------------------------------------
ALTER TABLE dispatch.act
    DROP CONSTRAINT ck_act_object;

ALTER TABLE dispatch.act
    ADD CONSTRAINT ck_act_object CHECK (CASE
        WHEN kind IN ('start', 'conclude', 'refer', 'unrefer', 'import', 'added_call')
            THEN task_id IS NULL
        WHEN kind IN ('withdraw', 'tag', 'untag') THEN true
        ELSE task_id IS NOT NULL
    END);

-- ---------------------------------------------------------------------------
-- 3. The declared name of the call.
-- ---------------------------------------------------------------------------
ALTER TABLE dispatch.act
    ADD COLUMN call_name TEXT,
    ADD CONSTRAINT ck_act_call_name_kind CHECK (CASE
        WHEN kind = 'added_call'
            THEN call_name IS NOT NULL AND call_name ~ '[^[:space:]]'
        ELSE call_name IS NULL
    END);

COMMENT ON COLUMN dispatch.act.call_name IS
    'The declared name of the call a part added, on an act added_call alone.';

-- ---------------------------------------------------------------------------
-- 4. An act added_call is an entry of the audit.
-- ---------------------------------------------------------------------------
ALTER TABLE dispatch.act
    ADD CONSTRAINT ck_act_added_call_audit CHECK (CASE
        WHEN kind = 'added_call'
            THEN permission IS NOT NULL AND permission ~ '[^[:space:]]' AND path IS NOT NULL
        ELSE true
    END);
