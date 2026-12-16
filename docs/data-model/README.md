<!--
Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
SPDX-License-Identifier: AGPL-3.0-only
This file is part of Kumbuka and is licensed under the GNU Affero
General Public License v3.0 only. See the LICENSE file in the
repository root for the full licence text.
-->
# The data model of the dispatch service

This area explains the store of the dispatch service: what each table is for, which rule it keeps,
why it is cut the way it is, and how the model is assessed. A reader who wants to understand the
service starts here; a reader who wants to change the store finds here what a change has to keep.

## The rules the store keeps

The store follows a small set of design rules. The chapters below explain how each table keeps them;
where a chapter states a rule, it is one of these or a consequence of one:

- **What the service carries.** The service carries commissioned work from its issue to its
  acceptance: process instances, the tasks within them, the acts that move them, the gate that
  checks a closing, the reads, and references to the objects of other services.
- **The store line and its cut-over.** The store is one line of migrations (`db/store`), reached
  from the earlier store by one cut-over that copies the stock once.
- **Separations are process rules.** Four eyes and every other separation of duties are rules of a
  process, not properties of a role.
- **Definitions belong to this service.** A process definition belongs to the dispatch service
  alone; what an instance owes a worklist item is a contract of criteria between the two services.
- **The gate reads only what is declared.** The gate evaluates only what a definition declares, and
  the data falls into four kinds: system fields, control fields, free fields and content.
- **Tenant and scope everywhere.** Tenant and scope stand on every row, in a unique key of every
  table and in every foreign key.

This area explains and measures; it does not decide. Where the store and a rule disagree, that is a
finding, resolved in the store or in the rule, never by rewording this area.

## The three levels

The model is described on three levels, and the maturity of the model is how far the three exist and
agree (see `method/maturity.md`):

- **Conceptual** -- the concepts of the domain and their definitions, each traced to the rule it
  serves: what an instance is, what an act is, why a reference has a kind.
- **Logical** -- the entities, attributes, keys and invariants, each attribute assigned to one of the
  four kinds of data.
- **Physical** -- the tables, columns, constraints, indexes and row-level security of the store line.

The physical level is the SQL of the store line (`backend/src/main/resources/db/store/`). The
conceptual and logical levels, and the check that the three agree, are built up in `model/`.

## Layout

| Path | Content |
|---|---|
| `method/evaluation-catalogue.md` | the criteria the model is assessed against, the scale, the knock-out rule, the weights |
| `method/maturity.md` | the maturity levels 0 to 3 and what each requires |
| `method/measurement.md` | how the physical criteria are measured: dataset, volume, queries, recording |
| `method/format.md` | which format carries which level, and why |
| `model/` | the model on the conceptual and logical level, and the physical level derived from the SQL |
| `groups/` | one chapter per group of tables: purpose, invariants, questions answered, cut, rejected alternative |
| `diagrams/` | one diagram per group and an overview |

## Groups

| Group | Chapter | Model | Tables |
|---|---|---|---|
| 1 definition | `groups/01-definition.md` | `model/definition.linkml.yaml` | selector, definition_version, definition_act, definition_tag, activity, outcome_label |
| 2 instance and task | `groups/02-instance-and-task.md` | `model/run.linkml.yaml` | instance, task |
| 3 trace | `groups/03-trace.md` | `model/trace.linkml.yaml` | act, idempotency_key |
| 4 commission and return | `groups/04-commission-and-return.md` | `model/work.linkml.yaml` | commission, commission_criterion, delivery, delivery_criterion, instance_return |
| 5 holding | `groups/05-holding.md` | `model/holding.linkml.yaml` | holding, lease, receipt, hold, deferral |
| 6 dialog | `groups/06-dialog.md` | `model/dialog.linkml.yaml` | question, question_option, answer |
| 7 references | `groups/07-references.md` | `model/reference.linkml.yaml` | external_reference |
| 8 control fields | `groups/08-control-fields.md` | `model/control.linkml.yaml` | enumeration, enumeration_value, control_field, contract_field, field_value |
| 9 free fields and content | `groups/09-free-fields-and-content.md` | `model/payload.linkml.yaml` | free_fields, content |
| 10 draft workspace | `groups/10-draft-workspace.md` | `model/draft.linkml.yaml` | draft, draft_criterion, draft_free_fields, draft_text |

The diagram of each group is `diagrams/<chapter name>.puml`. Diagrams 02 to 10 are generated from the
model; a change to the model regenerates them, never an edit by hand. The scripts in
`../../scripts/data-model/` carry the catalogue checks, the reconciliation, the volume dataset, the
hot paths, the DBML view and the group diagrams.

## State

The model was assessed against the catalogue when the store line held V1 to V3; V4 makes the changes
that assessment led to, and each chapter closes with what V4 changes. After V4 the line takes changes
additively only.

The model and the diagrams carry V4. The chapters describe V1 to V3 in their body; bringing their
bodies to V4 is still to be done. Measured against a database migrated through V4: `reconcile.py`
reports no difference between model and store (against V1 to V3 it reports 17, each a change V4
makes), and the catalogue checks return no row. A target model of the process rules still to be
built, and a trace matrix from rule to concept, are not written yet.

The store line has since grown past V4; the model and the diagrams still carry V4, and the chapters
name what came later where they close, as `groups/08-control-fields.md` does for V10 and V11.
