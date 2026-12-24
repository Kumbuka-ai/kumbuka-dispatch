<!--
Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
SPDX-License-Identifier: AGPL-3.0-only
This file is part of Kumbuka and is licensed under the GNU Affero
General Public License v3.0 only. See the LICENSE file in the
repository root for the full licence text.
-->
# Group 8: control fields

The fields a definition declares, the contracts that name them, and the values acts write for them.
Model: `../model/control.linkml.yaml`. Physical level: store line V3 (`enumeration`,
`enumeration_value`, `control_field`, `contract_field`, `field_value`), changed by V4, V10, V11,
V13 and V15 as the closing sections say. Diagram: `../diagrams/08-control-fields.puml`.

## Purpose

DEC-0056 separates four kinds of data: system fields the platform defines, control fields a definition
declares, free fields, and content. The gate and the rules of the next wave evaluate only system and
control fields. A control field is declared per definition version with a name and a type of the
platform's catalogue (boolean, number, date, text, choice); a start contract names the fields a start
carries, a result contract the fields a delivery of an activity carries. An act writes one typed value
per field; a later act writes a new one and never changes an earlier one. The value in force is the last
one written by the start of the instance or by a delivery that was accepted; a value from a delivery
that was not accepted never steers (DEC-0056/C9, C10).

## Concepts

| Concept | Table | In one sentence |
|---|---|---|
| Enumeration | `enumeration` | A named list of values a version declares for its choice fields. |
| Enumeration value | `enumeration_value` | One value of an enumeration, by its text and place. |
| Control field | `control_field` | A field the schema of a version declares, with name, type and, for a choice, its enumeration. |
| Contract field | `contract_field` | A field a contract names: the start contract of the version or the result contract of an activity. |
| Field value | `field_value` | The value one act writes for one field, in the column of its type. |

## Invariants and what keeps them

| Invariant | Kept by |
|---|---|
| A field name is unique among the declarations of one parent in its version, an enumeration name in its version; both are identifiers. | `uq_control_field_version_parent_name` (V11; up to V10 `uq_control_field_version_name`, unique in the version), `uq_enumeration_version_name`; the name pattern checks |
| A choice field has an enumeration of the same version; no other type has one. | `ck_control_field_enumeration`; the foreign key over `(definition_version_id, enumeration_id)` |
| A contract names a field at most once; activity and field belong to the version of the contract. | two partial unique indexes; foreign keys over `definition_version_id` |
| A value has exactly one typed column set, the one its type names. | `ck_field_value_one_value`, `ck_field_value_typed_value` |
| The type of a value is the type of its field. | the foreign key over `(control_field_id, value_type)` into `uq_control_field_id_type` |
| A choice is a value of its field's enumeration. | the keys over `(control_field_id, enumeration_id)` and `(enumeration_id, choice_value_id)`; under MATCH SIMPLE they bind only where `enumeration_id` is set |
| An act writes a field at most once. | `uq_field_value_act_control_field` |
| Nothing changes once written. | no UPDATE grant on any table of this group |
| The field belongs to the version of the act's instance; a value hangs only on a start or deliver; a field name shadows no system field. | the service (REA-0010 S5); without triggers and without the version on the act the store cannot |

## Questions this group answers

- Which control fields does a version declare, of which type, with which values for a choice?
- What must a start carry, and what must a delivery of this activity carry?
- What is the value in force of a field on this instance, and which act wrote it?
- Which instances have a field with a given value (the rule and selection reads of wave 3)?

## Why it is cut this way

- **Typed columns, not one text column.** A rule compares a number as a number and a date as a date;
  with one text column every comparison would parse. The cost is five nullable columns and two checks
  (eight columns since V15, which adds the three of the time types).
- **Type and enumeration carried into the value's keys.** This lets the store, not only the service,
  refuse a value of the wrong type or a choice outside its enumeration, without triggers.
- **Fields per version, not per scope.** A field is part of the declaration (group 1) and changes with
  it (P7).
- **Values on the act, not on the instance.** The history of a value is part of the trace; the current
  value in force is folded from the start and the accepted deliveries.

## Rejected alternatives

Reconstructed for this chapter from the corpus; DEC-0056 records the main choice.

- **Control data in a JSONB document with a JSON schema per version.** Rejected in DEC-0056: the gate
  would evaluate unchecked structure, and no key could hold a choice to its enumeration.
- **One table per declared field (columns generated per definition).** Rejected: a definition would
  become a migration.
- **Entity-attribute-value with a single text value.** The current cut is an EAV form; it is kept
  typed to avoid the parsing cost that makes plain EAV weak.

## What the next wave adds here

Derived fields of an instance (computed from control fields, TAR-0004 2.3) and the conditions of
process rules and restrictions, which read field values by name; both attach to `control_field`.

## Assessed, and what V4 changes

Assessment: `../assessments/2026-11-20-assessment.md`; decisions: `../assessments/2026-11-20-decisions.md`.
The tables above describe V1 to V3; the model and the diagram carry V4.

- **The projection of the values in force.** `instance_field_value` holds one row per instance and
  field with the value in force (DEC-0056/C10), written by the service with `start` and `accept`.
  The row names the written value and the accept that put it in force, so both times are read from
  it: when the value was written and when it was accepted. Deliveries of one field are ordered by
  their acceptance (DEC-0056, Consequences): every accept replaces the row.
  A listing by a control field read every value of the field in the scope without it: 692 ms against
  0.06 ms in the assessment. The gate of the next wave reads the same rows. It is a projection like
  the state of a task: updatable by grant, rebuilt from the trace at any time, compared by a test.
- Indexes for number, date and choice; none for text, whose 4,096 characters exceed what an index
  row holds, and none for boolean. A filter by a text reads the rows of the field, one per instance.
- `field_value` is not an entity-attribute-value table standing in for declared fields: the fields
  are declared, the types are a closed set, and keys bind type and enumeration.
- **Kept by the service** (REA-0010 S5): that a field belongs to the version of the act's instance,
  that a value hangs only on a start or a deliver, that a name shadows no system field.

## Columns the text above does not name

`field_value.boolean_value`, `number_value`, `date_value` and `text_value`, beside `choice_value_id`: the typed columns, of which exactly the one `value_type` names is set; V15 adds `datetime_value`, `time_value` and `duration_value` among them. `contract_field.required`: whether the contract requires the field.

## What V10 adds

V10 (`V10__lists_secret_ref_and_activation.sql`, REA-0026 D1 to D4, D6, D17, D19) adds lists, the
type `secret_ref` and the marks of activation. It is additive: one column with a default, two
nullable columns, three checks widened by dropping and adding them under their names, three tables
with their indexes, policies and grants. The tables and the diagram of this chapter above do not
show it yet; the model and the diagrams carry V4.

- **`control_field.many`**, `BOOLEAN NOT NULL DEFAULT false`: a field marked `many` holds an
  ordered list of values of its type. Every field V10 found comes out unmarked.
- **The type `secret_ref`**, the name of a secret, held in `text_value` like a `ref`. The checks
  `ck_control_field_type`, `ck_field_value_value_type` and `ck_field_value_typed_value` take it as
  their last type; each new set contains the old one. No part of the store or the service resolves
  it.
- **`field_list`**: one row per act and field marked `many`, also for an empty list, so that an
  empty list differs from a field never written; unique on act and field, bound to its act and, by
  type, to its field, as `field_value` is. Never changed.
- **`field_list_element`**: one row per element, with the typed columns, checks and keys of
  `field_value`, bound to its list together with the list's field, at its `ordinal` from 0, unique
  among the elements of the same parent in its list (`uq_field_list_element_ordinal`, a missing
  parent folded to 0); since this service sets no parent, the ordinal is unique in every list it
  writes. `parent_element_id`, nullable and bound to another element of the same list, is set
  by no path of this service; every element it writes has none. Partial unique indexes refuse a
  repeated `choice` and a repeated `ref` among the elements without a parent (DEC-0060/C2). Never
  changed.
- **`instance_field_member`**: one row per instance, field and element of the list in force, with
  the typed value and the copies `selector_id`, `instance_number` and `field_name` that
  `instance_field_value` carries since V7, here `NOT NULL`. The act that puts a list in force, a
  start or an accept, replaces the rows of its field as a set: the service role holds `SELECT`,
  `INSERT` and `DELETE` on it and no `UPDATE`. An empty list leaves no member. It is a projection
  like `instance_field_value`: the listing of instances asks it whether a list in force holds a
  value (REA-0026 D31).
- **Indexes over the SHA-256 digest.** `instance_field_member` carries one partial index per type,
  `idx_instance_field_member_<type>`, on tenant, scope, selector, field name, value and instance
  number. For `boolean`, `number`, `date` and `choice` the value is its column; for `text`, `ref`
  and `secret_ref` it is `sha256(replace(text_value, '\', '\\')::bytea)`, the digest of the
  text, because a text of up to 4,096 characters exceeds what a btree entry holds. The unique index
  on a repeated `ref` in `field_list_element` stands on the same digest. Doubling the backslash
  first keeps the cast from reading the text as the input syntax of `bytea`; the listing compares
  by the same expression and checks the value itself as well.
- **The marks of activation**, on `definition_version` of group 1: `activated_at` and
  `left_force_at`, `TIMESTAMPTZ`, nullable, without a default. A version is in force while it
  carries `activated_at` and no `left_force_at`; `activate` sets both marks and keeps the state in
  step, and the service role holds `UPDATE` of the two columns. V10 fills them for the versions of
  the tenant it runs under, by one convergent statement: every version without `activated_at` takes
  it, every version below the highest of its selector without `left_force_at` takes that. The
  versions of every other tenant stay without marks until the service runs the same statement under
  that tenant, before it first decides which version is in force (REA-0026 D17), there with the
  predicate of REA-0026 D27 that a version in state `draft` takes no mark and does not count as the
  highest of its selector.
- Every new table carries `tenant_id` and `scope_id` and `UNIQUE (tenant_id, scope_id, id)`; every
  foreign key and every further uniqueness leads with the tenant and the scope, while the primary key
  is the identity `id` alone. Each has `ENABLE` and `FORCE` row-level security with one policy
  `<table>_tenant_isolation`, and the grants written out: `SELECT` and `INSERT` on `field_list` and
  `field_list_element`, `SELECT`, `INSERT` and `DELETE` on `instance_field_member`.
- **Kept by the service**, as V3 leaves it: that the field of a list is marked `many` and a field
  marked `many` has no `field_value`; that a list hangs on an act of its instance's version; that
  the members of an instance are the elements of its list in force.

## What V11 adds

V11 (`V11__records_structure.sql`, REA-0027 D1 to D5, D21, annex A1) adds the structure of a record:
a record is held as a tree of elements under a list, and a declaration has a parent. It writes no
row, adds no table and no grant, and leaves `instance_field_member` unchanged. It is additive with the
three exceptions REA-0027 D1 admits: the uniqueness of a field name per version is replaced by a
weaker one per parent; the type and enumeration keys of an element move from `control_field_id` onto
`typed_field_id`, which equals `control_field_id` on every row an image before V11 writes; three
predicates on `parent_element_id`, which no image writes, are narrowed. The tables and the diagram of
this chapter above do not show it yet.

- **The precondition.** Before anything else, V11 adds a check that refuses a parent on
  `field_list_element` and drops it again. The validation of a check reads every row of the table,
  whatever the policy and the tenant the migration is bound to; where an element of any tenant has a
  parent, V11 stops with the application-defined SQLSTATE `KD004`, rolls back and writes nothing.
- **`control_field.parent_field_id`**, `BIGINT`, nullable: the record a field is a member of, empty
  at the top. `fk_control_field_control_field_parent` keys it onto a field of the same version
  (over tenant, scope, `definition_version_id` and `id`); `ck_control_field_parent_before` requires
  `parent_field_id < id`, so that every chain of parents is finite.
- **The name per parent.** `uq_control_field_version_name` is dropped; the unique index
  `uq_control_field_version_parent_name` on tenant, scope, `definition_version_id`,
  `COALESCE(parent_field_id, 0)` and `name` holds a name once among the declarations of one parent, a
  missing parent folded to 0, which no identity takes.
- **The types `record` and `versioned_ref`.** `ck_control_field_type`, `ck_field_list_value_type`
  and `ck_field_list_element_value_type` take both after the types of V10;
  `ck_field_value_value_type` takes `versioned_ref` and not `record`, since a record is never a field
  value but a list (REA-0027 D2). In `ck_field_value_typed_value` and `ck_field_list_element_typed_value` a
  `versioned_ref` is held in `text_value`.
- **`idx_field_list_control_field_act`** on `field_list` (tenant, scope, `control_field_id`,
  `act_id`): the list of a field by its act, the read of the value in force of a record.
- **`field_list_element.node_kind`**, `TEXT NOT NULL DEFAULT 'value'`, one of `value`, `record` and
  `list` (`ck_field_list_element_node_kind`). An element of kind `value` holds exactly one value, a
  record or a list none (`ck_field_list_element_one_value`); the typed value check holds kind `value`
  alone.
- **`field_list_element.member_field_id`**, `BIGINT`, nullable: the declaration a nested element is
  a member of. It is set exactly when the element has a parent
  (`ck_field_list_element_parent_member`). A parent precedes its child,
  `parent_element_id < id` (`ck_field_list_element_parent_before`, in place of
  `ck_field_list_element_parent_other` of V10, which only required the two to differ).
- **`field_list_element.typed_field_id`**, `BIGINT GENERATED ALWAYS AS (COALESCE(member_field_id,
  control_field_id)) STORED`: the member where there is one, the field of the list otherwise. The
  keys of type and enumeration stand on it: `fk_field_list_element_control_field_typed_type` over
  (tenant, scope, `typed_field_id`, `value_type`) and
  `fk_field_list_element_control_field_typed_enumeration` over (tenant, scope, `typed_field_id`,
  `enumeration_id`), both into `control_field`, in place of `fk_field_list_element_control_field_type`
  and `fk_field_list_element_control_field_enumeration` on `control_field_id`. Every element is of the
  type of its declaration, whatever its kind.
- **A choice and a ref once under a parent, per member.** The partial unique indexes
  `uq_field_list_element_choice_parent` (on `choice_value_id`, where `value_type = 'choice'`) and
  `uq_field_list_element_ref_parent` (on the SHA-256 digest of `text_value` that V10 uses, where
  `value_type = 'ref'`) stand on tenant, scope, `field_list_id`, `parent_element_id` and, since V13,
  `member_field_id`, where `parent_element_id IS NOT NULL`, beside the indexes of V10 that hold a
  choice and a ref once among the elements without a parent. V11 keyed them on the parent alone;
  see below for what V13 changes.
- **Kept by the enterprise check, not by the store** (REA-0027 D6): no check, key or index names
  `record` or `versioned_ref` beyond the type checks, the typed value checks and the kind of an
  element. That a member belongs
  to the record of its parent element, that the kind of an element fits its declaration, that a
  member is declared under the field of its record, that a `versioned_ref` is held once, and the
  bounds of depth and size are left to the enterprise check before the write.

## What V13 changes

V13 (`V13__member_keyed_parent_uniqueness.sql`, REA-0027 D4 as corrected) drops
`uq_field_list_element_choice_parent` and `uq_field_list_element_ref_parent` and creates them again
under their names, each with `member_field_id` right after `parent_element_id` in the key; the
predicates and the digest of a ref are unchanged. Nothing else changes: no column, check, table,
grant or trigger.

- **Under a list** whose children carry the member of the list, as the service writes them, the rule
  is the one of V11: the same choice or the same ref twice in one list is refused. That a child fits
  its parent is kept before the write, not by the store (REA-0027 D6).
- **Under a record** the children are different members. Two members of type `ref` with the same
  address (a `reporter` and an `owner`), or two members of type `choice` of one enumeration with the
  same value, are taken; under V11 they violated the index. The same member twice with the same
  value under one record element is still refused.
- **Existing rows.** The new key is the old key with one column more and the predicate is the old
  one, so every row that satisfied the old index satisfies the new one. It is the exception to the
  additive rule the operator admitted for exactly this case; the image before V13 names neither
  index. `StoreLineV13IT` runs V13 over rows written at V12, among them elements under a parent.

## What V15 adds

V15 (`V15__time_types.sql`, REA-0026 S7, D27, D31, annex A6; DEC-0060/C1, C7) lets the store hold the
three time types of the community catalogue, `datetime`, `time` and `duration`. When V15 was
written the service did not take them yet. Since step S8 of REA-0026 it does: `define` admits a field
of each, every act that writes field values checks them, and the service writes the three columns of
`field_value`, `field_list_element` and `instance_field_value` and answers the values. Step S8 did not
list them: a field of a time type wrote no row of `instance_field_member`, and a listing refused to
filter or sort by it. Since step S9 the service lists them: a list of a time type writes its members, and a listing
filters by a value and by membership and sorts by a single field of a time type, on the indexes V15
added. V15 is additive: twelve nullable columns, eleven checks widened
by dropping and adding them under their names, sixteen new checks, one column grant and six indexes;
no table, policy or trigger.

- **The columns**, nullable and without a default, on `field_value`, `field_list_element`,
  `instance_field_value` and `instance_field_member`: `datetime_value TIMESTAMPTZ`, an instant;
  `time_value TIME(3) WITHOUT TIME ZONE`, a time of day; `duration_value BIGINT`, a length in whole
  milliseconds. A duration is never an `INTERVAL`, under which two equal lengths could be stored
  unequally; a datetime is never a timestamp without a zone, a number or a text (D27).
- **The types.** `ck_control_field_type`, `ck_field_value_value_type`, `ck_field_list_value_type`,
  `ck_field_list_element_value_type` and `ck_instance_field_member_value_type` take `datetime`, `time`
  and `duration` after the types they took, in their order; `instance_field_member` still takes no
  `versioned_ref`. `ck_<table>_typed_value` of `field_value`, `field_list_element` and
  `instance_field_member` holds each of the three in its column, and `ck_<table>_one_value` counts the
  three columns, on `field_list_element` in the form of V11: an element of kind `record` or `list`
  holds no value.
- **The bounds** (DEC-0060/C7), on each of the four tables: `ck_<table>_datetime_value_precision`
  (a whole millisecond), `ck_<table>_datetime_value_range` (from 0001-01-01T00:00:00Z and before
  10000-01-01T00:00:00Z, which refuses `infinity` and `-infinity` too), `ck_<table>_time_value_range`
  (from 00:00:00 to 23:59:59.999, which refuses 24:00:00) and `ck_<table>_duration_value_range` (not
  negative). The instants are written with their offset, so their value does not depend on the time
  zone of a session. `instance_field_value` gets the bounds and no check of a type or of one value,
  as it has none for any type (D27).
- **A finer fraction**, handed to the store directly, as `StoreLineV15IT` observes it on PostgreSQL 16:
  a datetime with a fraction below a millisecond is refused by its precision check; a time is rounded
  to the millisecond by `TIME(3)`, so that 23:59:59.9996 becomes 24:00:00 and is refused by its range
  check; a duration given as a decimal number is rounded to a whole number by the assignment to
  `BIGINT`, and given as a text with a fraction is refused by the input of `BIGINT`.
- **The projection.** `kumbuka_dispatch` holds `UPDATE` of the three columns of `instance_field_value`
  beside the typed columns of V4, and three listing indexes in the form of V7 stand on it:
  `idx_instance_field_value_listing_datetime`, `_time` and `_duration`, on tenant, scope, selector,
  field name, the value and the instance number.
- **The members** (D31): `idx_instance_field_member_datetime`, `_time` and `_duration` on tenant, scope,
  selector, field name, the value and the instance number, each partial on its `value_type`, on the
  value itself and not on a digest.
- **Existing rows.** Every row the store holds leaves the three columns empty, so it satisfies the
  widened checks and the bounds; the image before V15 names none of the new columns and writes and
  updates its rows as before. `StoreLineV15IT` runs V15 over a stock that holds, in each of the
  six tables, every type that table takes at V14 -- the projection `instance_field_value`, which
  carries no type of its own, every type of the field value it names -- and on an empty database.
