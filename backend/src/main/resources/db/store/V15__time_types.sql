-- Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
-- SPDX-License-Identifier: AGPL-3.0-only
-- This file is part of Kumbuka and is licensed under the GNU Affero
-- General Public License v3.0 only. See the LICENSE file in the
-- repository root for the full licence text.

-- ===========================================================================
-- V15 of the store line: the time types datetime, time and duration.
--
-- The store of step S7 of REA-0026 (D27, D31, annex A6; DEC-0060/C1, C7): the
-- store holds values of the three types, bounds them and finds them by
-- indexes of their own. No statement of the service names anything added
-- here, and the community type check still refuses a declaration of these
-- types at define: checking, wire form and canonical form, listing, and the
-- release follow as steps of their own.
--
-- MEASURED BEFORE, at V14: the typed values stand in the columns
-- boolean_value, number_value, date_value, text_value and choice_value_id of
-- four tables, field_value, field_list_element, instance_field_value and
-- instance_field_member, and of no other table of the line. Five tables carry
-- a type: control_field (ck_control_field_type), field_value, field_list,
-- field_list_element and instance_field_member (ck_<table>_value_type), the
-- checks of field_value and field_list_element in the form of V11, those of
-- instance_field_member in the form of V10, which knows no versioned_ref.
-- field_value (V3), field_list_element (V11) and instance_field_member (V10)
-- hold exactly one typed value by ck_<table>_one_value and the value in the
-- column of its type by ck_<table>_typed_value. instance_field_value carries
-- no type and no check of one value; its runtime role updates the typed
-- columns by a column grant (V4, V7).
--
-- ADDITIVE ONLY, as every migration of this line from V6 on, in the reading
-- of REA-0026 D2: twelve nullable columns without a default, eleven checks
-- widened by dropping and adding them again under their names in this
-- migration, sixteen new checks on the new columns, one column grant, six
-- indexes. Every widened check admits every value it admitted before: a type
-- check takes the types it took and the three new ones; a check of the typed
-- value maps every type as before and the new ones to their columns; a check
-- of one value counts the new columns, which every existing row leaves empty,
-- so its count is unchanged. Every new check holds for an empty column. No
-- drop of a column or a table, no rename, no narrowing constraint, no
-- trigger, no policy, no table, and nothing of V1 to V14 changed. N-1
-- compatible as held by the author: the image before this one names none of
-- the new columns in a statement, so it writes and updates the rows it wrote
-- before, with the new columns empty, and they satisfy the widened checks as
-- they did the old ones.
--
-- 1. THE COLUMNS (D27). datetime_value TIMESTAMPTZ, time_value TIME(3)
--    WITHOUT TIME ZONE and duration_value BIGINT, a length in whole
--    milliseconds, on field_value, field_list_element, instance_field_value
--    and instance_field_member, nullable and without a default. A duration
--    is never an INTERVAL, which can store two equal lengths unequally; a
--    datetime is never a timestamp without zone, a number or a text.
--
-- 2. THE TYPES. ck_control_field_type, ck_field_value_value_type,
--    ck_field_list_value_type, ck_field_list_element_value_type and
--    ck_instance_field_member_value_type take datetime, time and duration
--    after the types they took, in their order. ck_<table>_typed_value of
--    field_value, field_list_element and instance_field_member holds each of
--    the three in its column; ck_<table>_one_value of the three tables counts
--    the three columns, field_list_element in the form of V11, under which an
--    element of kind record or list holds no value. instance_field_member
--    stays without versioned_ref.
--
-- 3. THE BOUNDS (DEC-0060/C7), on each of the four tables, a check per rule:
--      ck_<table>_datetime_value_precision  a whole millisecond;
--      ck_<table>_datetime_value_range      from 0001-01-01T00:00:00Z and
--                                           before 10000-01-01T00:00:00Z,
--                                           which refuses infinity and
--                                           -infinity as well;
--      ck_<table>_time_value_range          from 00:00:00 to 23:59:59.999,
--                                           which refuses 24:00:00;
--      ck_<table>_duration_value_range      not negative.
--    The instants carry their offset, so that their value does not depend on
--    the time zone of the session the migration runs in. instance_field_value
--    gets these checks and no check of a type or of one value (D27): it has
--    none for any type.
--
-- 4. instance_field_value: UPDATE of the three columns for kumbuka_dispatch,
--    which updates the value in force with each accept, beside the typed
--    columns of V4; and one listing index per type in the form of V7, on
--    (tenant_id, scope_id, selector_id, field_name, value, instance_number).
--
-- 5. instance_field_member (D31): one index per type on (tenant_id, scope_id,
--    selector_id, field_name, value, instance_number), partial on its type, on
--    the value itself: a value of these types is short, so no digest.
-- ===========================================================================

-- ---------------------------------------------------------------------------
-- 1. The columns.
-- ---------------------------------------------------------------------------
ALTER TABLE dispatch.field_value
    ADD COLUMN datetime_value TIMESTAMPTZ,
    ADD COLUMN time_value     TIME(3) WITHOUT TIME ZONE,
    ADD COLUMN duration_value BIGINT;

ALTER TABLE dispatch.field_list_element
    ADD COLUMN datetime_value TIMESTAMPTZ,
    ADD COLUMN time_value     TIME(3) WITHOUT TIME ZONE,
    ADD COLUMN duration_value BIGINT;

ALTER TABLE dispatch.instance_field_value
    ADD COLUMN datetime_value TIMESTAMPTZ,
    ADD COLUMN time_value     TIME(3) WITHOUT TIME ZONE,
    ADD COLUMN duration_value BIGINT;

ALTER TABLE dispatch.instance_field_member
    ADD COLUMN datetime_value TIMESTAMPTZ,
    ADD COLUMN time_value     TIME(3) WITHOUT TIME ZONE,
    ADD COLUMN duration_value BIGINT;

-- ---------------------------------------------------------------------------
-- 2. The types: control_field.
-- ---------------------------------------------------------------------------
ALTER TABLE dispatch.control_field
    DROP CONSTRAINT ck_control_field_type;

ALTER TABLE dispatch.control_field
    ADD CONSTRAINT ck_control_field_type
        CHECK (type IN ('boolean', 'number', 'date', 'text', 'choice', 'ref', 'secret_ref',
                        'record', 'versioned_ref', 'datetime', 'time', 'duration'));

-- ---------------------------------------------------------------------------
-- 2. The types: field_value.
-- ---------------------------------------------------------------------------
ALTER TABLE dispatch.field_value
    DROP CONSTRAINT ck_field_value_value_type;

ALTER TABLE dispatch.field_value
    ADD CONSTRAINT ck_field_value_value_type
        CHECK (value_type IN ('boolean', 'number', 'date', 'text', 'choice', 'ref',
                              'secret_ref', 'versioned_ref', 'datetime', 'time', 'duration'));

ALTER TABLE dispatch.field_value
    DROP CONSTRAINT ck_field_value_one_value;

ALTER TABLE dispatch.field_value
    ADD CONSTRAINT ck_field_value_one_value
        CHECK (num_nonnulls(boolean_value, number_value, date_value, text_value,
                            choice_value_id, datetime_value, time_value, duration_value) = 1);

ALTER TABLE dispatch.field_value
    DROP CONSTRAINT ck_field_value_typed_value;

ALTER TABLE dispatch.field_value
    ADD CONSTRAINT ck_field_value_typed_value CHECK (CASE value_type
        WHEN 'boolean'       THEN boolean_value IS NOT NULL
        WHEN 'number'        THEN number_value IS NOT NULL
        WHEN 'date'          THEN date_value IS NOT NULL
        WHEN 'text'          THEN text_value IS NOT NULL
        WHEN 'choice'        THEN choice_value_id IS NOT NULL
        WHEN 'ref'           THEN text_value IS NOT NULL
        WHEN 'secret_ref'    THEN text_value IS NOT NULL
        WHEN 'versioned_ref' THEN text_value IS NOT NULL
        WHEN 'datetime'      THEN datetime_value IS NOT NULL
        WHEN 'time'          THEN time_value IS NOT NULL
        WHEN 'duration'      THEN duration_value IS NOT NULL
    END);

-- ---------------------------------------------------------------------------
-- 2. The types: field_list.
-- ---------------------------------------------------------------------------
ALTER TABLE dispatch.field_list
    DROP CONSTRAINT ck_field_list_value_type;

ALTER TABLE dispatch.field_list
    ADD CONSTRAINT ck_field_list_value_type
        CHECK (value_type IN ('boolean', 'number', 'date', 'text', 'choice', 'ref',
                              'secret_ref', 'record', 'versioned_ref', 'datetime', 'time',
                              'duration'));

-- ---------------------------------------------------------------------------
-- 2. The types: field_list_element, in the form of V11.
-- ---------------------------------------------------------------------------
ALTER TABLE dispatch.field_list_element
    DROP CONSTRAINT ck_field_list_element_value_type;

ALTER TABLE dispatch.field_list_element
    ADD CONSTRAINT ck_field_list_element_value_type
        CHECK (value_type IN ('boolean', 'number', 'date', 'text', 'choice', 'ref',
                              'secret_ref', 'record', 'versioned_ref', 'datetime', 'time',
                              'duration'));

ALTER TABLE dispatch.field_list_element
    DROP CONSTRAINT ck_field_list_element_one_value;

ALTER TABLE dispatch.field_list_element
    ADD CONSTRAINT ck_field_list_element_one_value
        CHECK (num_nonnulls(boolean_value, number_value, date_value, text_value,
                            choice_value_id, datetime_value, time_value, duration_value)
               = CASE WHEN node_kind = 'value' THEN 1 ELSE 0 END);

ALTER TABLE dispatch.field_list_element
    DROP CONSTRAINT ck_field_list_element_typed_value;

ALTER TABLE dispatch.field_list_element
    ADD CONSTRAINT ck_field_list_element_typed_value CHECK (node_kind <> 'value' OR CASE value_type
        WHEN 'boolean'       THEN boolean_value IS NOT NULL
        WHEN 'number'        THEN number_value IS NOT NULL
        WHEN 'date'          THEN date_value IS NOT NULL
        WHEN 'text'          THEN text_value IS NOT NULL
        WHEN 'choice'        THEN choice_value_id IS NOT NULL
        WHEN 'ref'           THEN text_value IS NOT NULL
        WHEN 'secret_ref'    THEN text_value IS NOT NULL
        WHEN 'versioned_ref' THEN text_value IS NOT NULL
        WHEN 'datetime'      THEN datetime_value IS NOT NULL
        WHEN 'time'          THEN time_value IS NOT NULL
        WHEN 'duration'      THEN duration_value IS NOT NULL
    END);

-- ---------------------------------------------------------------------------
-- 2. The types: instance_field_member, in the form of V10, without
-- versioned_ref.
-- ---------------------------------------------------------------------------
ALTER TABLE dispatch.instance_field_member
    DROP CONSTRAINT ck_instance_field_member_value_type;

ALTER TABLE dispatch.instance_field_member
    ADD CONSTRAINT ck_instance_field_member_value_type
        CHECK (value_type IN ('boolean', 'number', 'date', 'text', 'choice', 'ref',
                              'secret_ref', 'datetime', 'time', 'duration'));

ALTER TABLE dispatch.instance_field_member
    DROP CONSTRAINT ck_instance_field_member_one_value;

ALTER TABLE dispatch.instance_field_member
    ADD CONSTRAINT ck_instance_field_member_one_value
        CHECK (num_nonnulls(boolean_value, number_value, date_value, text_value,
                            choice_value_id, datetime_value, time_value, duration_value) = 1);

ALTER TABLE dispatch.instance_field_member
    DROP CONSTRAINT ck_instance_field_member_typed_value;

ALTER TABLE dispatch.instance_field_member
    ADD CONSTRAINT ck_instance_field_member_typed_value CHECK (CASE value_type
        WHEN 'boolean'    THEN boolean_value IS NOT NULL
        WHEN 'number'     THEN number_value IS NOT NULL
        WHEN 'date'       THEN date_value IS NOT NULL
        WHEN 'text'       THEN text_value IS NOT NULL
        WHEN 'choice'     THEN choice_value_id IS NOT NULL
        WHEN 'ref'        THEN text_value IS NOT NULL
        WHEN 'secret_ref' THEN text_value IS NOT NULL
        WHEN 'datetime'   THEN datetime_value IS NOT NULL
        WHEN 'time'       THEN time_value IS NOT NULL
        WHEN 'duration'   THEN duration_value IS NOT NULL
    END);

-- ---------------------------------------------------------------------------
-- 3. The bounds: field_value.
-- ---------------------------------------------------------------------------
ALTER TABLE dispatch.field_value
    ADD CONSTRAINT ck_field_value_datetime_value_precision
        CHECK (datetime_value = date_trunc('milliseconds', datetime_value));

ALTER TABLE dispatch.field_value
    ADD CONSTRAINT ck_field_value_datetime_value_range
        CHECK (datetime_value >= TIMESTAMPTZ '0001-01-01 00:00:00+00'
               AND datetime_value < TIMESTAMPTZ '10000-01-01 00:00:00+00');

ALTER TABLE dispatch.field_value
    ADD CONSTRAINT ck_field_value_time_value_range
        CHECK (time_value BETWEEN TIME '00:00:00' AND TIME '23:59:59.999');

ALTER TABLE dispatch.field_value
    ADD CONSTRAINT ck_field_value_duration_value_range
        CHECK (duration_value >= 0);

-- ---------------------------------------------------------------------------
-- 3. The bounds: field_list_element.
-- ---------------------------------------------------------------------------
ALTER TABLE dispatch.field_list_element
    ADD CONSTRAINT ck_field_list_element_datetime_value_precision
        CHECK (datetime_value = date_trunc('milliseconds', datetime_value));

ALTER TABLE dispatch.field_list_element
    ADD CONSTRAINT ck_field_list_element_datetime_value_range
        CHECK (datetime_value >= TIMESTAMPTZ '0001-01-01 00:00:00+00'
               AND datetime_value < TIMESTAMPTZ '10000-01-01 00:00:00+00');

ALTER TABLE dispatch.field_list_element
    ADD CONSTRAINT ck_field_list_element_time_value_range
        CHECK (time_value BETWEEN TIME '00:00:00' AND TIME '23:59:59.999');

ALTER TABLE dispatch.field_list_element
    ADD CONSTRAINT ck_field_list_element_duration_value_range
        CHECK (duration_value >= 0);

-- ---------------------------------------------------------------------------
-- 3. The bounds: instance_field_value, the projection, without a check of a
-- type or of one value.
-- ---------------------------------------------------------------------------
ALTER TABLE dispatch.instance_field_value
    ADD CONSTRAINT ck_instance_field_value_datetime_value_precision
        CHECK (datetime_value = date_trunc('milliseconds', datetime_value));

ALTER TABLE dispatch.instance_field_value
    ADD CONSTRAINT ck_instance_field_value_datetime_value_range
        CHECK (datetime_value >= TIMESTAMPTZ '0001-01-01 00:00:00+00'
               AND datetime_value < TIMESTAMPTZ '10000-01-01 00:00:00+00');

ALTER TABLE dispatch.instance_field_value
    ADD CONSTRAINT ck_instance_field_value_time_value_range
        CHECK (time_value BETWEEN TIME '00:00:00' AND TIME '23:59:59.999');

ALTER TABLE dispatch.instance_field_value
    ADD CONSTRAINT ck_instance_field_value_duration_value_range
        CHECK (duration_value >= 0);

-- ---------------------------------------------------------------------------
-- 3. The bounds: instance_field_member.
-- ---------------------------------------------------------------------------
ALTER TABLE dispatch.instance_field_member
    ADD CONSTRAINT ck_instance_field_member_datetime_value_precision
        CHECK (datetime_value = date_trunc('milliseconds', datetime_value));

ALTER TABLE dispatch.instance_field_member
    ADD CONSTRAINT ck_instance_field_member_datetime_value_range
        CHECK (datetime_value >= TIMESTAMPTZ '0001-01-01 00:00:00+00'
               AND datetime_value < TIMESTAMPTZ '10000-01-01 00:00:00+00');

ALTER TABLE dispatch.instance_field_member
    ADD CONSTRAINT ck_instance_field_member_time_value_range
        CHECK (time_value BETWEEN TIME '00:00:00' AND TIME '23:59:59.999');

ALTER TABLE dispatch.instance_field_member
    ADD CONSTRAINT ck_instance_field_member_duration_value_range
        CHECK (duration_value >= 0);

-- ---------------------------------------------------------------------------
-- 4. instance_field_value: the grant of the three columns and the listing
-- indexes, each ending on the address.
-- ---------------------------------------------------------------------------
GRANT UPDATE (datetime_value, time_value, duration_value)
    ON dispatch.instance_field_value TO kumbuka_dispatch;

CREATE INDEX idx_instance_field_value_listing_datetime
    ON dispatch.instance_field_value (tenant_id, scope_id, selector_id, field_name,
                                      datetime_value, instance_number);

CREATE INDEX idx_instance_field_value_listing_time
    ON dispatch.instance_field_value (tenant_id, scope_id, selector_id, field_name,
                                      time_value, instance_number);

CREATE INDEX idx_instance_field_value_listing_duration
    ON dispatch.instance_field_value (tenant_id, scope_id, selector_id, field_name,
                                      duration_value, instance_number);

-- ---------------------------------------------------------------------------
-- 5. instance_field_member: one index per type, partial on its type, on the
-- value itself.
-- ---------------------------------------------------------------------------
CREATE INDEX idx_instance_field_member_datetime
    ON dispatch.instance_field_member (tenant_id, scope_id, selector_id, field_name,
                                       datetime_value, instance_number)
    WHERE value_type = 'datetime';

CREATE INDEX idx_instance_field_member_time
    ON dispatch.instance_field_member (tenant_id, scope_id, selector_id, field_name,
                                       time_value, instance_number)
    WHERE value_type = 'time';

CREATE INDEX idx_instance_field_member_duration
    ON dispatch.instance_field_member (tenant_id, scope_id, selector_id, field_name,
                                       duration_value, instance_number)
    WHERE value_type = 'duration';
