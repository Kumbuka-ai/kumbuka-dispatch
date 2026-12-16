<!--
Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
SPDX-License-Identifier: AGPL-3.0-only
This file is part of Kumbuka and is licensed under the GNU Affero
General Public License v3.0 only. See the LICENSE file in the
repository root for the full licence text.
-->
# Evaluation catalogue for the data model

The criteria the data model of the dispatch service is assessed against. An assessment applies every
criterion to every group of tables (see `../groups/`) and records each grade with its evidence in a
dated assessment report.

## Sources

The structure follows the quality framework of Moody and Shanks: every criterion is a quality, measured
by a stated method, with a weight that says how much it counts here. The content draws on two
established catalogues and adds the guarantees this platform makes:

- D. L. Moody and G. G. Shanks, *What makes a good data model? A framework for evaluating and improving
  the quality of entity relationship models*, Australian Computer Journal, 1998; and *Improving the
  quality of data models: empirical validation of a quality management framework*, Information Systems
  28 (2003). Qualities: completeness, integrity, understandability, simplicity, integration,
  implementability.
- S. Hoberman, *Data Model Scorecard: Applying the Industry Standard on Data Model Quality*,
  Technics Publications, 2015. Ten categories: correctness against the requirements, completeness,
  structure, abstraction, standards, readability, definitions, real-world (physical) context,
  consistency with the enterprise, metadata matching the data.
- The north-star invariants of the platform (private memory, tenant isolation, no content for the
  operator), tenant and scope on every key, and the separation of the four kinds of data.

## Scale

Each criterion is graded per group of tables:

| Grade | Meaning |
|---|---|
| 2 | met, with evidence |
| 1 | partly met; the gap is named |
| 0 | not met; the violation is named |

A grade without evidence is not a grade. Evidence is a location (file and line), a measurement (a dated
assessment report), or the output of a script named in `measurement.md`.

## Knock-out rule

A criterion marked **knock-out** that is graded 0 for any group blocks the model, whatever the other
grades are. A knock-out criterion protects a guarantee the platform makes to its customers; no sum of
other qualities compensates for breaking it.

## Weights

`high`, `medium`, `low`. The weight orders the findings of an assessment and decides which gaps are
resolved before the model is accepted: every gap on a `high` criterion is resolved or accepted by the
operator with a written reason; gaps on `medium` and `low` are reported.

## The criteria

### Conceptual level

| # | Criterion | Source | Method | Weight |
|---|---|---|---|---|
| F1 | Every requirement on stored data of the service, the worklist contract and the separation of the kinds of data has a carrier in the model | Hoberman 1 (correctness), Moody/Shanks completeness | a trace table from clause to concept, built from the clauses | high |
| F2 | Every concept has a definition a reader understands without the SQL | Hoberman 7 (definitions), Moody/Shanks understandability | review; the model format makes the definition a mandatory field | high |
| F3 | Terms agree across the services: item, instance, task, act, reference mean the same in every service that uses them | Hoberman 9 (consistency), Moody/Shanks integration | comparison against the other services | medium |
| F4 | No concept without a requirement: nothing is stored for a use no clause names | Moody/Shanks simplicity | a trace table from concept to clause | medium |

### Logical level

| # | Criterion | Source | Method | Weight |
|---|---|---|---|---|
| L1 | Third normal form or Boyce-Codd normal form; every deviation carries its reason | Hoberman 3 (structure) | per table, the functional dependencies written out | high |
| L2 | The level of abstraction fits: no schema per customer, no entity-attribute-value table standing in for declared fields | Hoberman 4 (abstraction) | review against the rules for declared fields | medium |
| L3 | No column that is filled only some of the time without a stated reason | review criterion 16 of the code conventions | per nullable column, the condition under which it is null | medium |
| L4 | **knock-out.** The kinds of data are kept apart: every column is a system field, a control field, a free field or content, and no column is two | the four kinds of data | every column assigned to exactly one kind | knock-out |
| L5 | **knock-out.** What is written once is never changed: commissions, returns, addenda, field values, start values and the trace | the service: start values, commission and addenda are fixed when written, and what happened stays establishable (trace, return); an accepted field value is never changed | per table, the constraint, trigger or grant that refuses the update | knock-out |
| L6 | Names follow one convention | Hoberman 5 (standards) | a lint over the physical names | low |

### Physical level

| # | Criterion | Source | Method | Weight |
|---|---|---|---|---|
| P1 | **knock-out.** Tenant isolation: every table carries the columns `tenant_id` and `scope_id`, a unique key over (`tenant_id`, `scope_id`, `id`), and every foreign key runs over tenant, scope and the referenced id; row-level security is enabled and forced with a tenant policy on every table. The primary key is the identity column alone and is not one of these keys | tenant and scope on every key, north star | queries over the system catalogue (`measurement.md`, P1): no table, key or policy missing | knock-out |
| P2 | **knock-out.** No content where the operator reads: the text of the work stands only in the tables that hold content, and no role of the operator reads them | north star (ops-no-content, private memory) | the grants of every role against the tables that hold content | knock-out |
| P3 | Integrity is kept by the database where it can be: every invariant of the logical level that a foreign key, a check or a unique constraint can express is expressed by one | Moody/Shanks integrity | per invariant, the constraint that keeps it, or the reason none can | high |
| P4 | The hot paths are fast enough: `query`, the next acts of a task, `read_trace`, writing one act, and the check of the gate | Hoberman 8 (physical), Moody/Shanks implementability | `EXPLAIN (ANALYZE, BUFFERS)` on a store of ten times the current stock (`measurement.md`) | high |
| P5 | The cost of writing one act: rows and index entries per kind of act | Moody/Shanks implementability | a count per kind of act | medium |
| P6 | The build of the process rules adds to the store without rebuilding what is there | additive migrations | the delta of that build against the store line | medium |

### Across the levels

| # | Criterion | Source | Method | Weight |
|---|---|---|---|---|
| R1 | Every table maps to a concept and every concept to at least one table | Hoberman 10 (metadata matches the data) | the reconciliation script (`measurement.md`) | high |
| R2 | The model is readable: grouped, with its core named, one diagram per group | Hoberman 6 (readability) | review by the operator | medium |

## What the catalogue does not assess

The maturity of data management in an organisation, the quality of the data in operation (ISO/IEC
25012), and the volume of the stock. Each is legitimate and none is a property of the schema.

## Changing the catalogue

The catalogue is changed by a pull request like any other file of this repository. An assessment names
the commit of the catalogue it applied, so that two assessments are comparable only when they name the
same one.
