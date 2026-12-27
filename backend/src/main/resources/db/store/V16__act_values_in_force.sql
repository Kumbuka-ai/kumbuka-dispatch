-- Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
-- SPDX-License-Identifier: AGPL-3.0-only
-- This file is part of Kumbuka and is licensed under the GNU Affero
-- General Public License v3.0 only. See the LICENSE file in the
-- repository root for the full licence text.

-- ===========================================================================
-- V16 of the store line: the act accept records whether it put values in
-- force.
--
-- At accept the core asks a replaceable part whether the values of the
-- accepted delivery go in force for the instance (REA-0029 D11); the
-- community build's part always answers yes. Where the part answers no, the
-- core puts no single value in force. The act accept now records that answer
-- in a column of its own, and the read of the lists in force counts a
-- delivery only where the act accept that refers to it carries true
-- (REA-0029 D17 (2), (3)).
--
-- MEASURED BEFORE: the act accept carried nothing of the answer. The read of
-- the lists in force (fields marked many or with members) took, per field,
-- the youngest list a start, an added_call or a delivery wrote that some act
-- accept refers to, without asking whether that acceptance put values in
-- force. A list or a record accepted under no was answered as the one in
-- force, though nothing had been put in force (REA-0029 D17 (1)). Acts are
-- appended and never changed: the runtime role holds SELECT and INSERT on
-- dispatch.act (V1) and no UPDATE, so the answer is written with the act, at
-- its insert, or not at all.
--
-- ADDITIVE ONLY, as every migration of this line from V6 on: one column with
-- a constant default, which every row the store holds takes without being
-- rewritten by the application. No drop, no rename, no constraint, no
-- trigger, no new table, no grant: the INSERT the runtime role holds on the
-- table covers the new column. Nothing of V1 to V15 changed. N-1 compatible
-- as held by the author: the image before this one names the column in no
-- statement, so its INSERT takes the default true, which is right for it,
-- since its part always answers yes; every act written before this migration
-- takes true as well, which REA-0029 D17 (2) holds right for the acts of every
-- earlier build.
--
-- 1. act.values_in_force, a boolean, not null, default true: false on an act
--    accept whose part answered no, true on every other act. The column is
--    on no wire and in no answer.
-- ===========================================================================

ALTER TABLE dispatch.act
    ADD COLUMN values_in_force BOOLEAN NOT NULL DEFAULT true;

COMMENT ON COLUMN dispatch.act.values_in_force IS
    'False on an act accept whose replaceable part answered no; true on every other act.';
