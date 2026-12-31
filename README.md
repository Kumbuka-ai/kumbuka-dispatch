<!--
Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
SPDX-License-Identifier: AGPL-3.0-only
This file is part of Kumbuka and is licensed under the GNU Affero
General Public License v3.0 only. See the LICENSE file in the
repository root for the full licence text.
-->

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="https://raw.githubusercontent.com/Kumbuka-ai/kumbuka-designsystem/main/assets/brand/kumbuka-logo-white.svg">
    <img src="https://raw.githubusercontent.com/Kumbuka-ai/kumbuka-designsystem/main/assets/brand/kumbuka-logo-navy.svg" alt="kumbuka.ai" width="200">
  </picture>
</p>

<h1 align="center">kumbuka-dispatch</h1>

<p align="center">
  <b>Commissioned work with an auditable trail.</b><br>
  A self-hostable service that records who asked for what, who took it up, what was delivered and what was accepted, as durable, addressable objects for people and agents alike.
</p>

<p align="center">
  <a href="https://github.com/Kumbuka-ai/kumbuka-dispatch/actions/workflows/ci.yml"><img src="https://img.shields.io/github/actions/workflow/status/Kumbuka-ai/kumbuka-dispatch/ci.yml?branch=main&style=flat-square&label=CI&color=FF5B1F" alt="CI"></a>
  <a href="https://github.com/Kumbuka-ai/kumbuka-dispatch/releases"><img src="https://img.shields.io/github/v/release/Kumbuka-ai/kumbuka-dispatch?style=flat-square&color=15233F&label=release" alt="Release"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-AGPL--3.0--only-FF5B1F?style=flat-square" alt="License: AGPL-3.0-only"></a>
  <a href="https://sonarcloud.io/summary/new_code?id=Kumbuka-ai_kumbuka-dispatch"><img src="https://sonarcloud.io/api/project_badges/measure?project=Kumbuka-ai_kumbuka-dispatch&metric=alert_status" alt="Quality gate"></a>
  <img src="https://img.shields.io/badge/Java-21-15233F?style=flat-square&logo=openjdk&logoColor=white" alt="Java 21">
  <img src="https://img.shields.io/badge/Quarkus-3.33.4-15233F?style=flat-square&logo=quarkus&logoColor=white" alt="Quarkus 3.33.4">
  <img src="https://img.shields.io/badge/PostgreSQL-16-15233F?style=flat-square&logo=postgresql&logoColor=white" alt="PostgreSQL 16">
  <a href="#how-isolation-is-built"><img src="https://img.shields.io/badge/tenant%20isolation-ORM%20%2B%20row--level%20security-15233F?style=flat-square&labelColor=FF5B1F" alt="Tenant isolation: ORM and row-level security"></a>
</p>

<p align="center">
  <a href="#quick-start">Quick start</a> ·
  <a href="#how-it-works">How it works</a> ·
  <a href="#the-calls">The calls</a> ·
  <a href="#configuration">Configuration</a> ·
  <a href="#development">Development</a> ·
  <a href="#architecture">Architecture</a> ·
  <a href="#license">License</a>
</p>

---

## What it is

One party states a task. Another takes it up, performs it and answers. A person
ratifies the answer. This service holds that exchange as durable, addressable
objects, so that months later it is still readable who asked what, who answered,
and what was accepted.

It is a **prospective** record: a commission and its answer, not an account of
what a system did. Every change of control is an **act**, appended and never
changed, carrying who made it, under which permission and by which path
(`interface` or `console`). The state of a task is a projection of its acts.

The same calls are offered on two surfaces: a **REST** API for programs and
consoles, and an **MCP** endpoint for assistants and agents, which see each call
as a tool `dispatch_<call>`. An agent that commissions or performs tasks speaks
the protocol described in
[docs/communication-protocol.md](docs/communication-protocol.md).

This repository is the community edition. Records, versioned references,
protection classes, activity schemas, the outputs of a step, the write of an
engine and the eligibility of a task are not in it; a build that composes the
service adds them through its extension points, as
[What this edition does not do](#what-this-edition-does-not-do) lists.

## Highlights

| | |
|---|---|
| **Append-only trail** | Every transition is an act with actor, permission and path; acts, contents and field values are never changed or deleted. |
| **Declared processes** | A selector declares a versioned process: control fields, activities with result contracts, and a start contract. Deliveries are checked against them. |
| **Holds with leases** | Taking up a task issues a receipt and a lease; a lapsed lease gives the task back, and the third lapse parks it. |
| **Questions in the loop** | A holder can pause a task with a bundle of structured questions; the answer puts it back to work. |
| **Two surfaces, one declaration** | REST and MCP expose the same 39 calls, published as a machine-readable declaration at `GET /api/declaration`. |
| **Two-layer tenant isolation** | The ORM filters every statement on the tenant, and PostgreSQL row-level security filters everything else. |
| **No operator read path** | The service role owns nothing, and the provider's role holds no grant that would let it read a task. |
| **Self-hostable** | One container image, configured entirely by environment variables; no hostname and no credential in the repository. |
| **A stated edition boundary** | What this edition does not do, how it behaves instead and which extension point a composing build replaces: [What this edition does not do](#what-this-edition-does-not-do). |

## What this edition does not do

This repository is the community edition of the dispatch service. The
capabilities below are not in it. At each place where one of them would act,
the core asks an [extension point](#extension-points), and the default of
this edition there adds nothing, refuses or admits everything. A build that
composes the service replaces those defaults and so adds the capability; a
self-hoster who runs this repository's image does not reach it.

| Capability | What this edition does instead | Extension points a composing build replaces |
|---|---|---|
| **Records** (a field with members) and **references with version** (the type `versioned_ref`) | `define` refuses a field of type `record` or `versioned_ref`, and every field with a `parent`, as `ARGUMENT_INVALID` naming the entry `fields.schema[<i>]`; so this edition writes no value of either | `ControlFieldTypeCheck` admits and checks them, `DefinitionMembers` names the types it adds in the declaration; the core writes and reads the tree of a record once the check admits it |
| **Protection classes** of a field, and the **read filter** that withholds a protected value | an entry of `fields.schema` takes only the members `define` declares, so a class on it is refused as `ARGUMENT_UNKNOWN`; every value is answered as stored, and a listing by any control field is admitted | `DefinitionMembers` adds the member to the entries of `define` and declares the withheld form and the permission, `ControlFieldTypeCheck` checks it at `define`, `ControlFieldAdditionalStorage` keeps it and answers it in `read_definition`; `ControlFieldReadFilter`, told the facts of the call by `CallerFactsSource`, answers a withheld form or refuses a listing as `ROLE_INSUFFICIENT` |
| **Input and output schemas of an activity**, and the check of a delivery against the output schema | an entry of `fields.activities` takes only the members `define` declares, so a schema on it is refused as `ARGUMENT_UNKNOWN`; a delivery is checked against the result contract of its activity with the types of this edition, and nothing else | `DefinitionMembers` adds the members to the activities of `define`, `ControlFieldAdditionalStorage` keeps them and answers them on the activities in `read_definition`; `ControlFieldTypeCheck`, asked once per delivery with the result contract, checks the delivery against them |
| **Outputs of a delivery kept per task and round**, and the rule that such a delivery writes no value of the instance | a task carries no round and no outputs of its own: `create` refuses every member it does not declare as `ARGUMENT_UNKNOWN`; every accepted delivery puts its values in force for the instance | `DefinitionMembers`, `AddedMembersCheck`, `AddedMembersStorage` and `AddedMembersReader` add, check, keep and answer members of a task at `create` and `read`; `ControlFieldAdditionalStorage` is handed every delivery with its act and its checked values; `ValuesInForceOnAccept` decides per acceptance whether the values go in force |
| **The write of a process engine**: its internal identity writes values of an instance bound to a run from the outputs of a step, a record only whole and a list only by appending | no call is added to an instance: the declaration, the tool list, the routes and `next` carry the 39 calls alone, the act `added_call` is never written, and `start` takes no binding to a run | `AddedCalls` adds a call to an instance, which writes values through the port of the core as one act `added_call`, a field whole or appended to the list in force of a field marked `many`; the core checks the form, the scope and the permission the part declares, the part whatever else it demands of the caller; `DefinitionMembers` with the three `AddedMembers*` parts adds a member to `start` |
| **Eligibility of a task** (who sees it, who may take it up) and **disjoint releases** of a release chain | every caller its permissions admit sees every task, every take-up the state and the holder admit goes ahead, and the act `take_up_refused` is never written | `TaskVisibility` hides a task, answered `NOT_FOUND` as an absent one; `TakeUpAdmission` hides or refuses a take-up and has it recorded as `take_up_refused` with a reason; the condition and the chain arrive as members of `create` through `DefinitionMembers` and the three `AddedMembers*` parts |

The store of this edition carries the columns and checks a record and a
reference with version need, and the two kinds of act above, without using
them; they are listed in
[docs/architecture](docs/architecture/README.md#columns-this-edition-carries-and-does-not-use).

## How it works

The service, its neighbours and its packages are drawn in
[docs/architecture](docs/architecture/README.md#context).

An **instance** is one run of a declared process, numbered under a selector of a
scope and addressed as `dispatch://<scope>/<selector>/<number>`. Its **tasks**
are addressed as `dispatch://<scope>/<selector>/<number>.<sub>`. Scopes and tags
belong to the surrounding platform: the service reads them through two views the
platform publishes in the same database and holds nothing but `SELECT` on them.

### The life of a task

A reader is told one of six states. A closed task carries its resolution:
`accepted`, `rejected`, `failed` or `withdrawn`.

```mermaid
stateDiagram-v2
    [*] --> draft: create
    draft --> [*]: delete
    draft --> open: send
    open --> active: claim
    active --> active: renew
    active --> open: release, defer or lease lapse
    active --> on_hold: hold or ask
    active --> on_hold: third lapse, parked
    on_hold --> active: resume or answer
    active --> delivered: deliver
    delivered --> active: rework
    delivered --> closed: accept
    open --> closed: reject or withdraw
    active --> closed: fail or withdraw
    on_hold --> closed: fail or withdraw
    delivered --> closed: withdraw
```

An instance is `running` until it is closed by `conclude` or
`instance_withdraw`. A version of a process definition is a `draft` until
`activate` puts it in force (`active`) and takes the previous one out of force
(`retired`).

### The calls

The service offers **39 calls**. Each is a tool `dispatch_<call>` on the MCP
surface and a verb on the REST surface, and each checks one permission named
`dispatch.<object>.<act>`.

| Family | Calls |
|---|---|
| Process definition | `read_definition`, `define`, `activate` |
| Instance | `start`, `conclude`, `instance_withdraw`, `reference_attach`, `reference_detach` |
| Draft and commission | `create`, `update`, `delete`, `send` |
| Holding a task | `claim`, `renew`, `release`, `defer` |
| Interrupting and closing | `hold`, `resume`, `fail`, `reject`, `withdraw` |
| Questions | `ask`, `answer` |
| Delivery and judgement | `deliver`, `rework`, `accept` |
| Reading | `read`, `read_text`, `read_own_text`, `read_free_fields`, `read_trace` |
| Listing | `query` |
| Beside the work | `annotate`, `relate`, `unrelate`, `tag_attach`, `tag_detach`, `appendix_attach`, `read_appendices` |

Until the platform hands permissions to the identity directly, the service
derives them from four realm roles of the access token, in one place:
`dispatch-console` (commissioning, deciding, keeping definitions),
`dispatch-executor` (taking tasks up and working them), `dispatch-reader`
(reading heads and free fields only) and `dispatch-text-reader` (reading every
text of a scope as well, and writing nothing); a token with several holds the union,
and a token with none of them holds no permission of this service.

Every request carries a **request id**: `Kumbuka-Request-Id` is taken where it
is a UUID and minted otherwise, stands in every log line of the request and is
returned in the response header. A **refusal** is one envelope,
`{reason, message, data}`, on both surfaces; `NOT_FOUND` says the same for an
absent object, an invisible scope and an address no route serves.

<details>
<summary><b>Process definitions:</b> <code>read_definition</code>, <code>define</code>, <code>activate</code></summary>

<br>

`read_definition` (`dispatch.instance.read`) reads a version of the process a
selector declares: the head of the version, its schema of control fields (each
with its type, the mark `many` and, on a member, its `parent`), the
enumerations of its choice fields, its activities with their result contracts,
its start contract, and the enumerations of the platform's system fields in the
same form. With `version` it reads that version, a draft included; without it,
the version in force. A selector the scope does not hold, a version the
selector does not have, and a selector without a version in force are one
`NOT_FOUND`.

`define` and `activate` check `dispatch.schema.manage`. A version enters the
store as a seed (by a migration) or as a draft written by `define`, and comes
into force by `activate`. A version is in force while it carries a mark of
activation and no mark of leaving force. Both calls run under the lock of the
selector's row, append one act of their kind, and answer the version as
`read_definition` answers it.

- `define` writes a complete new version of a selector as a draft at the next
  number: under `fields`, `verdict_required`, `outcome_required` and
  `outcome_labels` of an instance, `schema` (each control field with `name`,
  `type`, `enumeration` for a choice, `many`, and optionally `parent`),
  `enumerations`, `activities` (each with `name`, `verdict_required`,
  `outcome_required`, `criteria_required`, `outcome_labels`,
  `result_contract`, `input_kind` and `may_ask`) and `start_contract`. A
  version carries no rule, no order of activities and no condition. `parent`
  is the position of another field earlier in the same list. The type check of
  the build is asked once before anything is written: a field of a type the
  build does not carry, or a field with a parent, is refused as
  `ARGUMENT_INVALID` naming the entry `fields.schema[<i>]`. Other malformed
  input (a choice without an enumeration, a name given twice, an invalid
  parent position) is refused as `ARGUMENT_INVALID` by its path, never by a
  value.
- `activate` puts the draft named by `version` in force and takes the version
  in force before it out of force at one instant (`active`, `retired`). It is
  made by a person: a token that names its identity technical or internal, or
  names no kind, is refused as `ROLE_INSUFFICIENT`. A version that is or was in
  force is refused as `TRANSITION_REFUSED`; to go back, define a new version
  and activate it. An instance keeps the version it was started with.

</details>

<details>
<summary><b>Instances:</b> <code>start</code>, <code>conclude</code>, <code>instance_withdraw</code>, references</summary>

<br>

- `start` (`dispatch.instance.start`) starts an instance of a selector, bound to
  its version in force and numbered from the selector's counter, with its
  title, an input text, a trigger reference, references to worklist items and
  other objects, and the field values of the start contract, each checked
  against the contract and the schema. It answers
  `dispatch://<scope>/<selector>/<number>`.
- `conclude` (`dispatch.instance.conclude`) and `instance_withdraw`
  (`dispatch.instance.withdraw`) close a running instance with its return: a
  text, and the verdict and outcome label the version requires. Both take the
  instance's conflict token, the time of its last act. With unfinished tasks
  the first call is refused with a confirmation computed from them; the call
  with it withdraws them and closes the instance in one transaction.
- `reference_attach` and `reference_detach` (`dispatch.instance.refer`) set and
  end a reference of a running instance, of the kind `item` or `reference`; an
  ended reference stays with the act that ended it.

</details>

<details>
<summary><b>Draft and commission:</b> <code>create</code>, <code>update</code>, <code>delete</code>, <code>send</code></summary>

<br>

Each checks `dispatch.task.commission`.

- `create` writes a task in draft: with `parent`, the address of a running
  instance, at the instance's next sub; without it, it starts an instance as
  `start` does and the task is its first. The draft holds the title, the role
  it is addressed to (`apparatus`), an activity of the instance's version,
  another task of the instance it concerns, criteria (the service gives their
  identifiers), free fields, a text, and an optional `due_date`
  (`YYYY-MM-DD`). An optional idempotency key belongs to its caller for 24
  hours; a repeat with other arguments is refused as
  `IDEMPOTENCY_KEY_REUSED`.
- `update` changes the draft: each field given takes its value, each path in
  `clear` is emptied.
- `delete` deletes the task and its draft outright.
- `send` writes the act `send` and the commission from the draft and opens the
  task; a draft without an activity is refused.

`update`, `delete` and `send` take the draft's conflict token, its
`changed_at`; from the send on, the token is the time of the task's last act.

</details>

<details>
<summary><b>Holding, interrupting and closing a task</b></summary>

<br>

- `claim` (`dispatch.task.execute`) takes an open task up: the act `claim`, a
  holding, a receipt and a lease, and the task `active`. It takes an optional
  `duration` (ISO-8601, 30 minutes where none is named). It answers the
  receipt, 32 random bytes in base64url of which the store keeps only the
  SHA-256, and the end of the lease under `fields.lease_expires_at`. A task
  another holds is refused as `CLAIM_HELD`, a deferred one before its instant
  as `DEFERRAL_PENDING`.
- `renew` extends the lease; `release` gives the task back `open`; `defer`
  gives it back `open` until `fields.not_before`.
- `hold` puts an active task `on_hold` for `dependency` or `external`; no lease
  runs on hold. `resume` makes it `active` again with a fresh lease.
- `fail` closes an active or held task as `failed`; `reject` closes an open
  task as `rejected`; `withdraw` (`dispatch.task.withdraw`) closes an open,
  active, held or delivered task as `withdrawn`, and is the way out of a parked
  hold.

The holder's calls present the youngest receipt of the holding. A lease lapses
when its end is reached while the task is `active`; the lapse is derived when a
task is read or a call is checked, never written. The task then reads `open`
without a holder, and from its third lapse on `on_hold` for `external`, parked.
The former holder is refused as `CLAIM_ABSENT`.

</details>

<details>
<summary><b>Questions:</b> <code>ask</code>, <code>answer</code></summary>

<br>

- `ask` (`dispatch.task.execute`, the holder's) puts an active task `on_hold`
  for `question` with a bundle of one to eight questions under
  `fields.questions`, and `fields.human_required`. Each question has an `id`, a
  `text` of 1 to 2,000 characters, a `selection` (`none`, `one` or `many`) and
  `required`; a question with `one` or `many` also has two to twelve `options`
  and `free_text` (`allowed` or `not_allowed`). The holder keeps the task, and
  no lease runs while it waits.
- `answer` (`dispatch.task.decide`) answers the youngest bundle:
  `fields.outcome` is `answered` or `declined`, and `fields.answers` lists at
  most eight entries, each with `question`, `options` and `text`. A departure
  is refused typed by its path: `ARGUMENT_MISSING`, `ARGUMENT_INVALID`, or
  `OPTION_UNOFFERED`. The task is `active` again with a fresh lease of 30
  minutes.

</details>

<details>
<summary><b>Delivery and judgement:</b> <code>deliver</code>, <code>rework</code>, <code>accept</code></summary>

<br>

- `deliver` (`dispatch.task.execute`, the holder's) delivers an active task
  with its return under `fields`: `text`, `verdict` (`green`, `red` or
  `question`), `outcome` (a label of the activity) with its
  `translation_basis`, `criteria` (a report per criterion: `met`, `not_met` or
  `not_applicable`, with optional evidence), `values` (control fields by name)
  and `free_fields`. The return is held to the result contract of the
  activity; a departure is refused typed, by its path and never by a value. The
  task is `delivered` and no lease runs.
- `rework` (`dispatch.task.confirm`) sends the delivery back with a remark: the
  task is `active` again with the same holder and receipt and a fresh lease.
- `accept` (`dispatch.task.confirm`) closes the delivered task as `accepted`,
  and in the same transaction each delivered value comes into force for the
  instance. The identity that delivered accepts as any other with the
  permission does, and nothing marks it.

</details>

<details>
<summary><b>Reading and listing</b></summary>

<br>

Reads take no lock, write no act and leave every token as it was.

- `read` (`dispatch.instance.read`) answers the control of a task or an
  instance by its `address`, without texts and free fields: state, title,
  role, activity, `due_date`, `holder` (`self`, `other` or `nobody`),
  `lapse_count`, `parked`, criteria, an open question bundle, the delivery,
  `tags`, `curated_in`, `appendices`; of an instance its trigger, references
  and values in force. No answer carries a uuid or an actor.
- `read_text` (`dispatch.instance.read-text`) answers one `part` of the texts:
  of a task `dispatch`, `return`, `thread`, `addenda` or `input`; of an
  instance `input` or `return`.
- `read_own_text` (`dispatch.instance.read-text-own`) answers the same parts to
  the task's holder while its hold stands and to the identity that sent its
  commission.
- `read_free_fields` (`dispatch.instance.read-free-fields`) answers the free
  fields of a commission, return or start.
- `read_trace` (`dispatch.instance.read`) answers the acts of an instance a
  page at a time, each with its sequence, kind, task, time, state, actor,
  permission and path. An act `added_call` names its call under `call_name`,
  and the sources a build names for it under `value_sources`: per source its
  `field`, the `task` it names as a complete address, left out where the
  reader does not see that task, and a `detail`. The community build names
  none, and the member is absent.
- `query` (`dispatch.instance.read`) lists the tasks of a selector, or with
  `object` `instance` its instances, a page at a time by keyset (`page_size`,
  `after`, `sort`, `direction`). Tasks narrow by `state`, `apparatus`,
  `bracket`, `address`, `tag`, `activity`, `verdict`, `outcome`, `due_until`
  and `overdue`; instances by `state`, `reference` with `reference_kind`, and
  `fields.<name>`, the control field values in force: by equality, or by
  membership for a field marked `many`. A listing compares only fields of the
  types `boolean`, `number`, `date`, `text`, `choice`, `ref`, `secret_ref`,
  `datetime`, `time` and `duration` that have no parent, a value of a time type
  by the value its form names; a filter under a field of another type is
  refused as `ARGUMENT_INVALID` naming `fields.<name>`. `sort` takes
  `fields.<name>` of a single field of the type `number`, `date`, `choice`,
  `boolean`, `datetime`, `time` or `duration`.

Beside the work of a task: `annotate` adds an addendum (commissioner only, under
an idempotency key); `relate` and `unrelate` record the task a closed task was
curated into; `tag_attach` and `tag_detach` (`dispatch.task.tag`) attach a tag
the platform declares in the task's scope; `appendix_attach`
(`dispatch.task.appendix-attach`) appends an immutable Markdown appendix, and
`read_appendices` reads them a page at a time.

</details>

<details>
<summary><b>REST and MCP mapping</b></summary>

<br>

**REST** under `/api`:

| Request | Call |
|---|---|
| `GET /api/{scope}/{selector}` | `query`, arguments in the query string |
| `GET /api/{scope}/{selector}:read_definition` | `read_definition`, optional `version` |
| `POST /api/{scope}/{selector}:start` | `start` |
| `POST /api/{scope}/{selector}:define`, `:activate` | `define`, `activate` |
| `POST /api/{scope}/{selector}` | `create`, key in `Idempotency-Key` |
| `POST /api/{scope}/{selector}/{number}:<call>` | the four calls on an instance, token in `If-Match` |
| `PATCH`, `DELETE /api/{scope}/{selector}/{number}.{sub}` | `update`, `delete` |
| `POST /api/{scope}/{selector}/{number}.{sub}:<call>` | every call on a task; conflict token in `If-Match`, idempotency key in `Idempotency-Key` where the call takes one |
| `GET /api/{scope}/{selector}/{id}` | `read`, where `{id}` is `{number}.{sub}` or `{number}` |
| `GET /api/{scope}/{selector}/{id}:<call>` | `read_text`, `read_own_text`, `read_free_fields`, `read_trace`, `read_appendices` |
| `GET /api/declaration` | the declaration of all 39 calls, their arguments, answers and refusals |
| `GET /api/whoami` | the caller's view |

**MCP** at `POST /mcp`, JSON-RPC 2.0: answers `initialize` and `ping`, lists the
39 tools `dispatch_<call>`, and answers a `tools/call` of any other name as a
call to an unknown tool. The endpoint is present unless the build sets
`kumbuka.local-mcp.enabled=false`.

</details>

### Control fields

A version declares its control fields, each with a name, a type and the mark
`many`. The type check in this repository carries the ten types below. A
value of each is checked against its type when a start or a delivery writes
it. A value of a time type is taken in the forms of DEC-0060/C13 and answered
in its normal form, a `datetime` in UTC; the form sent is not kept. A listing
compares a value of a time type sent in any of these forms by the value it
names, and sorts by a single field of a time type by its value. A value outside
the form or the bounds of its type, and a value of a time type that is no
string, is refused as `ARGUMENT_INVALID` (see below).

| Type | Value |
|---|---|
| `boolean` | `true` or `false` |
| `number` | a JSON number, read exactly from its literal as a decimal (never through binary floating point) and answered in plain notation with its scale |
| `date` | a calendar day, `YYYY-MM-DD` |
| `text` | up to 4,096 characters, counted as code points |
| `choice` | a value of the field's enumeration |
| `ref` | the complete address of a delivery, an item or a document (`dispatch://`, `worklist://` or `document://`), checked for its form and never resolved |
| `secret_ref` | the **name** of a secret, never the secret itself: 1 to 255 ASCII letters, digits, `.`, `_`, `/`, `:` and `-`, checked for its form and never resolved |
| `datetime` | an instant, sent as an RFC 3339 date and time with an offset: `YYYY-MM-DDTHH:MM:SS`, at most three digits of a fraction of the second, then `Z` or `+HH:MM` / `-HH:MM` with an offset of at most 23:59; `T` and `Z` in either case. From 0001-01-01T00:00:00Z to 9999-12-31T23:59:59.999Z once taken to UTC, so to the whole millisecond and before 10000-01-01T00:00:00Z; no second 60. Answered as `YYYY-MM-DDTHH:MM:SS.sssZ` in UTC, the offset sent not kept |
| `time` | a time of day without a date and without an offset: `HH:MM:SS` with at most three digits of a fraction, from 00:00:00 to 23:59:59.999. Answered as `HH:MM:SS.sss` |
| `duration` | a length of time, sent as `P[nD][T[nH][nM][n[.f]S]]`: the designators in upper case and in this order, at least one component, hours, minutes and seconds only after a `T` and a `T` only before one of them, whole numbers of days, hours and minutes, at most three digits of a fraction on the seconds alone, leading zeros admitted, no sign, no year, month or week; a day counts 24 hours. So never negative and in whole milliseconds, at most 9223372036854775807 milliseconds. Answered in its normal form: days, then hours below 24, minutes and seconds below 60, a component that is zero left out (`PT1H30M` for `PT90M`), `PT0S` for zero |

**A list is written whole.** A field marked `many` holds an ordered list of
values of its type, sent as a JSON array and replaced as a whole; no call adds,
removes or moves one element. `read` answers it as an array, an empty list as
`[]`; a field never written is absent. A list holds at most 1,000 elements.

<details>
<summary><b>Refusals of a value, and record structures</b></summary>

<br>

A value is refused naming the call and the field by its path
`fields.values.<field>`, never by a value: `ARGUMENT_INVALID` for a value not of
its type or outside its enumeration, a single value where the field is marked
`many` or an array where it is not, a list of more than 1,000 elements, a null
element, and a `choice` or `ref` given twice in one list; `ARGUMENT_MISSING`
for an empty list where the contract requires the field; `ARGUMENT_UNKNOWN` for
a field the contract does not name.

The store also carries the structure of a **record**: a field may have members
(`parent`), and the elements of a list may form a tree. The types `record` and
`versioned_ref` exist in the store, and the service writes and reads the tree of
a field with members. The type check in this repository admits neither type and
no field with a parent, so `define` refuses them; a build that replaces the type
check (see below) can admit them, as
[What this edition does not do](#what-this-edition-does-not-do) states.

</details>

#### Extension points

The checking, reading and additional storing of control field values go through
public interfaces in `ai.kumbuka.dispatch.domain` and
`ai.kumbuka.dispatch.surface`, and so do the members a build adds to the
creation of a task and the start of an instance, the decision whether an
accepted delivery puts its values in force, the source of the facts of a call
the read filter is told, the two decisions at a task:
whether a caller sees it, and whether a caller may take it up, and the calls a
build adds to an instance. These are twelve interfaces. Each has one
default in this repository, a plain
application-scoped bean; a downstream build may replace one with a CDI
alternative with a priority.

| Interface | When the service calls it | Default here |
|---|---|---|
| `ControlFieldTypeCheck` | once per `define`, under the lock of the selector and before anything is written, told the scope and the selector, and once per start, delivery and write through the port for added calls, before anything is written; it answers an ordered list of refusals, and the service raises the first | the ten types above, lists of at most 1,000 elements, no field with a parent |
| `ControlFieldReadFilter` | for every control field value the service answers: once per single value, once per whole list; and in `query` of instances once per field named under `fields` or in `sort`, before the value, the cursor or a row is read: whether the caller may list by it, a field refused answering `ROLE_INSUFFICIENT`. Both questions are told the facts of the call (`CallerFacts`), not the caller | answers every value unchanged and admits every listing |
| `CallerFactsSource` | at most once per call, and only where the call asks the read filter: the subject and the names of the rights the caller holds in the scope addressed. An answer that is absent or names another subject fails the call as an unexpected failure | the subject and the names of the caller's permissions, alike in every scope |
| `ControlFieldAdditionalStorage` | once per `define`, start, delivery and `added_call`, inside its transaction, after the service wrote its rows; a failure rolls the act back. Once per `read_definition` for the entries of the schema and once for the activities: the members a build added to them, which the read answers on them | writes nothing, answers no member |
| `DefinitionMembers` | when the declaration and the tool list are built: members added to the entries of `define`, to `create` and to `start`, and members added to the answer of the read of a task alone, which the declaration of `read` names under `answer.fields` and no call takes; the types the build's check carries beyond the community catalogue; the permissions it checks without a call of its own and the forms it may answer in place of a value | adds none, names none |
| `AddedMembersCheck` | once per `create` and `start`, before anything is written: the check of the added members that arrived | refuses every added member |
| `AddedMembersStorage` | once per `create` and `start`, in its transaction, after the service wrote its rows | writes nothing |
| `AddedMembersReader` | once per read of a task or an instance: what it answers for the added members. The read of a task offers it beside the task the task's deliveries (each with its act, whether an `accept` refers to it, verdict, label and values as the read filter answers them for the facts of the call) and the activity of its commission in force, read only when it asks them (`TaskDeliveries`) | answers none, asks nothing |
| `ValuesInForceOnAccept` | once per `accept`, under its locks and before its act is written: whether the delivered values go in force for the instance. The act `accept` records the answer, and a delivery accepted under no counts in no list or record in force | yes, for every activity |
| `TaskVisibility` | before every other check of a call that answers a task at its address or acts on it, for a task a call names beside it (`concerns`, the target of `relate`), and once per block of rows `query` and `read_trace` read, and once per page of `read_trace` for the tasks the sources of its acts `added_call` name: which tasks the caller sees. A task it hides answers `NOT_FOUND` as an absent one, and its rows and acts are left out of a page, which fills from the rows that follow | every caller sees every task |
| `TakeUpAdmission` | once per `claim`, under its locks, after the checks of state and holder and before anything is written, never for an idempotent repeat: admitted, hidden or refused, with a reason of at most 500 characters. A hidden take-up answers `NOT_FOUND`, a refused one `ROLE_INSUFFICIENT`, neither the reason; each writes the act `take_up_refused` with the caller and the reason after the claim's transaction, without changing state, holder or conflict token | admits every take-up; the act is never written |
| `AddedCalls` | once, when the application starts: the calls a build adds to an instance, each with its name, the name of its permission, its arguments, texts, effect class and the states it is offered in; and once per such call, after the core checked its form, scope, permission and idempotency key, in the transaction that writes the act: the call made, which may write values of the instance through the port of the core, once at most, as one act `added_call`, and may refuse the call with a reason of its own of 1 to 500 characters without a control character, answered `ROLE_INSUFFICIENT` with the call, the reason and `next` of the instance, nothing written; and once per page of `read_trace` that shows an act `added_call`: the sources it names for each such act, each a field, optionally a task of the instance by its sub-number, which the visibility decides for the reader, and a detail of 1 to 200 characters | adds no call; the act `added_call` is never written; names no source |

### How isolation is built

Four mechanisms, each of which can be removed independently.

**Two enforcement layers.** The ORM filters every statement it builds on the
tenant. PostgreSQL's row-level security filters everything else: raw SQL,
native queries, any path around the ORM. `ActTenancyIT` observes each layer
keeping another tenant's act unread and unwritten with the other layer taken
out of the way, so neither can be quietly inert.

**The policy fails closed.** The predicate compares `tenant_id` against
`current_setting('app.tenant_id', true)`. When nothing bound it, the comparison
is against NULL and matches no row: a transaction that forgot to bind a tenant
sees nothing rather than everything.

**`FORCE`, not just `ENABLE`.** `ENABLE ROW LEVEL SECURITY` exempts the table's
owner, which is the migrating role. `FORCE` binds it on every table of the
store, and `StoreLineIT` removes `FORCE`, watches a foreign tenant's row appear
under the owner, and puts it back.

**The operator boundary is a missing grant.** No privilege exists that would let
the provider's role read a task: no role but the service role and the migrating
role holds a privilege in the schema. The probe `MissingGrantProbe` of the
conformance kit [kumbuka-guards](https://github.com/Kumbuka-ai/kumbuka-guards)
measures this on every build, and that a refused grant is answered as a
failure, never as an empty page.

<details>
<summary><b>Roles and grants</b></summary>

<br>

| Role | Holds | Why |
|---|---|---|
| `kumbuka_dispatch` | `USAGE` on its schema, the table privileges written out in the migrations, and `SELECT` on the platform views `platform.scope_access` and `platform.tag_access`; nothing else, anywhere | The service connects as this role alone. It owns nothing, and is neither superuser nor `BYPASSRLS`, either of which would make every policy inert. |
| the migrating role | `CREATEROLE`, `CREATE` on the database, ownership of the schema and everything in it | Creating the service role is the one privileged act of the migrations. `V1` refuses to apply under a migrator that carries superuser or `BYPASSRLS`: the migrator owns every view, and either attribute would void the tenant filter silently. |
| the provider role | nothing here | The operator boundary. |

Inside its schema the service role holds `SELECT` and `INSERT` on every table,
`DELETE` only on `task`, the tables of the draft workspace, `idempotency_key`
and `instance_field_member`, and `UPDATE` only on projection columns and, of
`definition_version`, on `state`, `activated_at` and `left_force_at`. It has no
`TRUNCATE`, which would bypass row-level security, and nothing on
`flyway_schema_history`. An act, a content, a field value and a list with its
elements are never changed and never deleted. The probes
`ServiceRolePrivilegeProbe` and `ServiceRoleConformanceProbe` of the
conformance kit hold the table privileges to the expected enumeration and
refuse any grant outside the schema beyond the two platform views, and
`ColumnPrivilegeIT` holds the columns the role may update, one by one. A later migration that forgets its grant produces a service
that cannot read its own new table: loudly and immediately, rather than
silently and permanently.

</details>

## Quick start

The release workflow publishes a container image for every release tag:

```sh
docker pull ghcr.io/kumbuka-ai/kumbuka-dispatch:latest
```

> [!IMPORTANT]
> The service is a component of a larger deployment, not a standalone
> application. Before it can serve a request it needs:
>
> - a **PostgreSQL** database (the test suite uses PostgreSQL 16) that already
>   publishes the platform views `platform.scope_access` and
>   `platform.tag_access`, with `SELECT` granted to the service role;
> - a **migrating role** that carries `CREATEROLE` and neither superuser nor
>   `BYPASSRLS` (the first migration refuses to run otherwise);
> - an **OIDC issuer** whose access tokens carry the configured audience and the
>   realm roles `dispatch-console`, `dispatch-executor`, `dispatch-reader` or
>   `dispatch-text-reader`.

```sh
docker run --rm -p 8080:8080 \
  -e DISPATCH_DB_JDBC_URL=jdbc:postgresql://db.example:5432/kumbuka \
  -e DISPATCH_DB_PASSWORD=... \
  -e DISPATCH_MIGRATOR_USERNAME=dispatch_migrator \
  -e DISPATCH_MIGRATOR_PASSWORD=... \
  -e DISPATCH_OIDC_ISSUER=https://id.example/realms/kumbuka \
  -e DISPATCH_TENANT_ID=<tenant uuid> \
  -e DISPATCH_SCOPE_ID=<scope uuid> \
  ghcr.io/kumbuka-ai/kumbuka-dispatch:latest
```

On start the service migrates its schema (`dispatch`) and creates its own
runtime role `kumbuka_dispatch`. Health is served at `/q/health`.

> [!WARNING]
> The first migration creates `kumbuka_dispatch` with a placeholder password so
> that a cold start needs no manual step. Any deployment reachable from outside
> a development machine replaces it with
> `ALTER ROLE kumbuka_dispatch PASSWORD …` from its own secret store.

To build the image from source instead:

```sh
cd backend
docker build -t kumbuka-dispatch .
```

## Configuration

Configuration is environment variables with a `DISPATCH_` prefix; see
[`backend/src/main/resources/application.properties`](backend/src/main/resources/application.properties)
for the full set and its development defaults. There is no deployment hostname
and no credential in this repository.

| Variable | Default | Meaning |
|---|---|---|
| `DISPATCH_DB_JDBC_URL` | `jdbc:postgresql://localhost:5432/kumbuka` | JDBC URL, used by the service and by the migrations |
| `DISPATCH_DB_USERNAME` | `kumbuka_dispatch` | the service role |
| `DISPATCH_DB_PASSWORD` | development placeholder | its password |
| `DISPATCH_MIGRATOR_USERNAME` | `postgres` (refused by `V1`) | the migrating role: `CREATEROLE`, neither superuser nor `BYPASSRLS` |
| `DISPATCH_MIGRATOR_PASSWORD` | `postgres` | its password |
| `DISPATCH_OIDC_ISSUER` | `http://localhost:8180/realms/kumbuka` | the tenant realm's issuer URL |
| `DISPATCH_OIDC_CLIENT_ID` | `kumbuka-dispatch` | this service's client in the realm |
| `DISPATCH_OIDC_AUDIENCE` | `kumbuka-dispatch` | the audience a token must carry |
| `DISPATCH_TENANT_ID` | **none, required** | the tenancy axis of this deployment |
| `DISPATCH_SCOPE_ID` | **none, required** | this deployment's own scope |

The service listens on port `8080`. It refuses to start without a tenant and a
scope, and without a checked audience and the token subject as principal.
Every log line has the form
`HH:mm:ss LEVEL [category] (thread) [request id] message` and carries no
exception: an unexpected failure is logged once, under the reference its
refusal hands the caller.

## Development

Requirements: JDK 21, Maven, and Docker.

```sh
cd backend
mvn verify
```

`mvn verify` runs both test layers:

- **Unit and module tests** (Surefire): logic, forms, the declaration and
  architecture rules, without a database.
- **Integration tests** (`*IT`, Failsafe): against a real PostgreSQL 16 and a
  real Keycloak started through Testcontainers, under the real role and grant
  shape. They are **not** behind a profile: every guarantee this service makes
  is a statement about a running database or a running identity provider, and a
  gate that has to be switched on is one that will be found switched off.

Main sources are compiled with NullAway as an error, and JaCoCo collects
coverage for the SonarCloud analysis in CI. The `Dockerfile` builds the image
from source when run on its own; CI and the release pass the tested build in as
a named context instead, so the image carries exactly the build the suite
tested.

### CI

| Workflow | What it does |
|---|---|
| [`ci.yml`](.github/workflows/ci.yml) | `mvn verify`, image build and scan, code quality |
| [`security.yml`](.github/workflows/security.yml) | the shared security gates of the organisation |
| [`release.yml`](.github/workflows/release.yml) | at a tag: suite, image, library and GitHub release |
| [`docs-fragment-check.yml`](.github/workflows/docs-fragment-check.yml) | checks that a documentation fragment can be produced, without publishing it |

### Releases

Each release tag runs the full suite and publishes, from that one build:

- the container image `ghcr.io/kumbuka-ai/kumbuka-dispatch:<tag>` (also under
  the bare version and `latest`);
- the library `ai.kumbuka:kumbuka-dispatch:<version>` and its declaration
  `ai.kumbuka:kumbuka-dispatch:<version>:json:declaration` in GitHub Packages,
  for builds that compose on top of this service.

What changes per release is in [CHANGELOG.md](CHANGELOG.md). A tag whose version
has no section there is refused before anything is built, and the section
becomes the text of the GitHub release.

## Project layout

```text
backend/
  src/main/java/ai/kumbuka/dispatch/
    adapter/      REST resources, the MCP endpoint, request and answer payloads
    surface/      the declaration of the calls, permissions, refusals, texts
    domain/       the services, acts, holdings, control fields and their checks
    repository/   persistence, including the read of the platform views
    tenancy/      tenant binding, start-up guards, the migration callback
    platform/     the scope directory
  src/main/resources/
    db/store/     the Flyway migrations V1 to V16
    messages/     the English texts of tools, arguments and refusals
  Dockerfile
docs/
  architecture/               the architecture: context, containers, components, interfaces, data, operation
  communication-protocol.md   the protocol for agents that commission or perform tasks
  data-model/                 the store explained: tables, rules, assessments
migration/        one-off SQL of the move from the previous store
scripts/          diagram generation and measurements for the data-model documentation
```

## Architecture

One Quarkus service in eight packages, with REST and MCP as two adapters over
one verb surface, and a PostgreSQL schema of its own under row-level security.
The architecture documentation is in
[docs/architecture](docs/architecture/README.md).

## Part of Kumbuka

| Repository | What it is |
|---|---|
| [kumbuka](https://github.com/Kumbuka-ai/kumbuka) | Start here: what Kumbuka is, its concepts and documentation |
| [kumbuka-server](https://github.com/Kumbuka-ai/kumbuka-server) | The core management service: scopes, members, settings and the tenancy directory |
| [kumbuka-memory](https://github.com/Kumbuka-ai/kumbuka-memory) | Memory service: curated rules, decisions and conventions |
| [kumbuka-dispatch](https://github.com/Kumbuka-ai/kumbuka-dispatch) | Dispatch service: commissioned work and its returns **(this repository)** |
| [kumbuka-worklist](https://github.com/Kumbuka-ai/kumbuka-worklist) | Worklist service: the inventory of what is to be done |
| [kumbuka-documents](https://github.com/Kumbuka-ai/kumbuka-documents) | Documents service: documents filed in the folders of a scope |
| [kumbuka-guards](https://github.com/Kumbuka-ai/kumbuka-guards) | Conformance kit: one set of guards run against every service |
| [kumbuka-designsystem](https://github.com/Kumbuka-ai/kumbuka-designsystem) | Design tokens, components and rules for the Kumbuka interfaces |
| [cimd-proxy](https://github.com/Kumbuka-ai/cimd-proxy) | OAuth 2.1 server that lets MCP clients connect by URL alone |
| [workflows](https://github.com/Kumbuka-ai/workflows) | Shared CI security gates as reusable GitHub workflows |

## License

Licensed under the [GNU Affero General Public License v3.0 only](LICENSE)
(`AGPL-3.0-only`).

© 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
