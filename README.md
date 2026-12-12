<!--
Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
SPDX-License-Identifier: AGPL-3.0-only
This file is part of Kumbuka and is licensed under the GNU Affero
General Public License v3.0 only. See the LICENSE file in the
repository root for the full licence text.
-->
# kumbuka-dispatch

The dispatch service.

One party states a task. Another takes it up, performs it, and answers. A
person ratifies the answer. This service holds that exchange as durable,
addressable objects, so that months later it is still readable who asked what,
who answered, and what was accepted.

It is a **prospective** record — a commission and its answer — and not an
account of what a system did. That distinction is its whole boundary.

An agent that takes up, performs and answers tasks, or commissions them, speaks
the protocol in [docs/communication-protocol.md](docs/communication-protocol.md):
the life of a task, the acts of its holder, the bundle of questions and the
delivery against its result contract.

## What is here

The service is being rebuilt on its store line: the migrations
`backend/src/main/resources/db/store`, V1 to V10. An **instance** is one run of
a declared process, numbered under a selector of a scope; its tasks are
addressed as `dispatch://<scope>/<selector>/<number>.<sub>`; every change of
its control is an **act**, appended and never changed, with who made it, by
which permission and by which path (`interface` or `console`).

**The service offers thirty-nine calls: `read_definition`, `define` and
`activate`, the five acts on an instance, the four calls of the draft and the commission of a task, the four
calls that hold a task, the five that interrupt and close it, `ask` and
`answer`, `deliver`, `rework` and `accept`, the five reads `read`,
`read_text`, `read_own_text`, `read_free_fields` and `read_trace`, the listing
`query`, `annotate`, `relate`, `unrelate`, `tag_attach` and `tag_detach`, and
`appendix_attach` and `read_appendices`.** The
calls are rebuilt one family at a time in the changes that
follow, each declared, bound and offered together. `read_definition` reads a
version of the process a selector declares: the head of the version, its
schema of control fields, each with its type and the mark `many`, the
enumerations of its choice fields, its activities with their result
contracts, its start contract, and the enumerations of the platform's system
fields in the same form. With `version` it reads that version, seeded or
written by `define`, a draft included; without it, the version in force. A
selector the scope does not hold, a version the selector does not have, and a
selector without a version in force are one `NOT_FOUND`. It checks the
permission `dispatch.instance.read`. It writes no act; the one thing it may
write are the marks of activation described below.

The versions of a selector, each checking `dispatch.schema.manage`. A version
enters the store as a seed -- by the copy of the cut-over or by a migration of
the installation -- or as a draft written by `define`; it comes into force by
`activate`. Which version is in force is decided by its two marks alone: a
version is in force while it carries a mark of activation and no mark of
leaving force. Both calls run under the lock of the selector's row, append
one act of their kind to the version, declare no selector, and answer the
version as `read_definition` answers it.

- `define` writes a complete new version of the type of a selector the scope
  declares, as a draft at the next number of the selector, with no mark:
  under `fields`, `verdict_required`, `outcome_required` and `outcome_labels`
  of an instance, `schema` (each control field with `name`, `type`,
  `enumeration` for a choice, and `many`, false where none is given),
  `enumerations` (each with `name` and `values`), `activities` (each with
  `name`, `verdict_required`, `outcome_required`, `criteria_required`,
  `outcome_labels`, `result_contract`, `input_kind` and `may_ask`) and
  `start_contract` -- the
  members `read_definition` answers, without the number, the state and the
  system enumerations, which the service assigns. A version carries no rule,
  no order of activities and no condition: such a member is refused as
  unknown. Every type is one of the catalogue this build carries (see
  *Control fields* below). A type outside it, a choice without an
  enumeration and an enumeration on another type, an enumeration or a field
  the version does not declare, and a name, a label or a value given twice
  are refused as `ARGUMENT_INVALID`, each by its path, such as
  `fields.schema[2].type`, and never by a value.
- `activate` puts the draft named by `version` in force and takes the version
  in force before it out of force, at one instant; the state of both follows
  (`active`, `retired`), so that one version of a selector at most is in
  force. It is made by a person: an identity whose token names it technical
  or internal, or names no kind, is refused as `ROLE_INSUFFICIENT`. A version
  that is or was in force enters force no second time and is refused as
  `TRANSITION_REFUSED`, its state in `data`; to go back, write a new version
  with `define` and activate it. A number the selector does not have is
  `NOT_FOUND`. An instance started before keeps the version it was bound to;
  every start after binds the new one.

V10 added the marks. The migration marks the versions of the tenant it runs
under; the versions of every other tenant are marked by the service the first
time it decides, under that tenant, which version is in force -- in
`read_definition` without `version`, in `start` and in `activate` -- by the
statement of the migration with predicates added. It changes only the
versions it finds waiting, those that are no draft and carry no mark of
activation: each takes a mark of activation, and a mark of leaving force as
well, unless it is the highest waiting version of a selector that holds no
version in force, which then enters force. A version that carries a mark of
activation is never changed by it, so a version `activate` put in force stays
in force; a waiting version above it is marked as one that was in force, and
`activate` refuses it.

The acts on an instance, each checking one permission:

- `start` (`dispatch.instance.start`) starts an instance of a selector, bound
  to its version in force, numbered from the selector's counter, with its
  title, an input text, a trigger reference, references to worklist items and
  other objects, and the field values of the start contract, each checked
  against the contract and the schema, a list written whole (see *Control
  fields*); it answers the instance
  `dispatch://<scope>/<selector>/<number>`.
- `conclude` (`dispatch.instance.conclude`) and `instance_withdraw`
  (`dispatch.instance.withdraw`) close a running instance with its return: a
  text, and the verdict and outcome label the version requires, a label with
  its translation basis. Both take the instance's conflict token, the time of
  its last act. With unfinished tasks the first call is refused with a
  confirmation computed from them; the call with it withdraws them, ending the
  hold that stands on each, and closes the instance in one transaction. The act
  `instance_withdraw` writes in the trail is `withdraw`; `withdraw` itself is
  the call on a task.
- `reference_attach` and `reference_detach` (`dispatch.instance.refer`) set
  and end a reference of a running instance, of the kind `item` or
  `reference`; an ended reference stays with the act that ended it.

The draft and the commission of a task, each checking `dispatch.task.commission`:

- `create` writes a task in draft: with `parent`, the address of a running
  instance of the selector, at the instance's next sub, from 1; without it, it
  starts an instance of the selector as `start` does, titled as the task, with
  an optional trigger and references and no field values, and the task is its
  first. The draft holds the title, the role it is addressed to (`apparatus`),
  an activity of the instance's version (the only one where the call names
  none), another task of the instance it concerns, criteria (the service gives
  their identifiers), free fields and a text. It writes no act. An optional
  idempotency key, 1 to 255 printable ASCII characters, belongs to its caller
  for 24 hours: a repeat with the same arguments answers the task, also after
  its send; with other arguments, or once the draft is deleted, it is refused
  as `IDEMPOTENCY_KEY_REUSED`. It answers the task
  `dispatch://<scope>/<selector>/<number>.<sub>`. An optional `due_date`, a
  calendar day `YYYY-MM-DD`, stands on the task as given; the service derives
  none.
- `update` changes the draft: each field given takes its value, each path in
  `clear` is emptied (the title stays), every other stays; `due_date` is
  changed or, by `fields.due_date` in `clear`, emptied while the task is a
  draft.
- `delete` deletes the task and its draft outright; a key on it stays, without
  its task.
- `send` writes the act `send` and the commission from the draft -- its title,
  activity, role, task concerned, criteria, free fields and texts -- and opens
  the task; a draft without an activity is refused.

Each of the three takes the task in draft alone and its conflict token: the
draft's `changed_at`, moved on at every change as the later of the clock and
the previous value plus one microsecond; from the send on, the time of the
task's last act.

The holding of a task, each checking `dispatch.task.execute`:

- `claim` takes an open task up and makes the caller its holder: the act
  `claim`, a holding, a receipt and a lease, and the task `active`. It takes
  an optional `duration`, a positive ISO-8601 duration, 30 minutes where none
  is named, and no conflict token. It answers the task with the receipt --
  32 random bytes in base64url, of which the store keeps the SHA-256 alone --
  and the end of the lease under `fields.lease_expires_at`. A task another
  holds is refused as `CLAIM_HELD`, a deferred one before its instant as
  `DEFERRAL_PENDING`. An optional idempotency key belongs to its caller for 24
  hours: a repeat with the same arguments, while the caller holds the task by
  that claim, answers the task with a new receipt, and the earlier one no
  longer matches; otherwise the repeat takes nothing.
- `renew` extends the holder's lease from the time of its act, 30 minutes or
  the duration named.
- `release` gives the task back, `open`, with an optional remark.
- `defer` gives the task back, `open`, until the instant in
  `fields.not_before`; it is not taken up before it.

Each of the three is the holder's and presents the youngest receipt of its
holding; `renew` and `defer` take the task's conflict token, `release` none.
A lease lapses when its end is reached while the task is `active`, and the
lapse is derived when a task is read or a call is checked, never written: the
task reads `open` without a holder, and from its third lapse on `on_hold`,
`external`, parked. The former holder is then refused as `CLAIM_ABSENT`.

Interrupting and closing a task, each taking the task's conflict token:

- `hold` (`dispatch.task.execute`, the holder's, with its receipt) puts an
  active task `on_hold` for the reason in `fields.reason`, `dependency` or
  `external`, with an optional remark. The holder keeps the task and its
  holding; no lease runs on hold, so no lapse reaches it.
- `resume` (`dispatch.task.execute`, the holder's, with its receipt) makes a
  task on hold for one of those reasons `active` again with a fresh lease, 30
  minutes or the `duration` named; its act refers to the task's youngest act
  `hold`. A task on hold for a question, and a parked one, are refused.
- `fail` (`dispatch.task.execute`, the holder's, with its receipt) closes an
  active or held task as `failed`, with the remark in `fields.remark`.
- `reject` (`dispatch.task.execute`, no hold) closes an open task, a deferred
  one included, as `rejected`, with the remark in `fields.remark`.
- `withdraw` (`dispatch.task.withdraw`) closes an open, active, held -- parked
  included -- or delivered task as `withdrawn`, with an optional remark; it is
  the way out of a parked hold.

A closing ends the hold that stands with its act; a lapsed holding keeps its
empty ending act. The closed task carries no hold reason, no deferral and no
park.

Asking, checking `dispatch.task.execute`, the holder's, with its receipt and
the task's conflict token:

- `ask` puts an active task `on_hold` for `question` with a bundle of one to
  eight questions under `fields.questions`, and `fields.human_required`, false
  where none is given. Each question has an `id`, a `text` of 1 to 2,000
  characters, a `selection` (`none`, `one` or `many`) and `required`; a
  question with `one` or `many` also has two to twelve `options`, each with an
  `id` and a `label` of 1 to 200 characters, and `free_text` (`allowed` or
  `not_allowed`). An identifier is 1 to 64 of A-Z, a-z, 0-9, `.`, `_` and `-`,
  the first a letter or a digit, unique among its siblings; the labels of a
  question differ. Lengths count code points. The act `ask` carries the mark,
  the questions and options stand in `elicitation_question` and
  `elicitation_option`, each text in `elicitation_content`. The holder keeps
  the task and its holding; no lease runs while it waits, so no lapse reaches
  it. Its holder may fail it, and it can be withdrawn. The declaration names
  the members of a question and of an option under `items` of `questions`.

Answering, checking `dispatch.task.decide`, no hold, with the task's conflict
token:

- `answer` answers the youngest bundle of a task `on_hold` for `question`:
  `fields.outcome` is `answered` or `declined`, and `fields.answers` a list of
  at most eight entries, each with `question` (the identifier of a question of
  the bundle), `options` (identifiers of its options) and `text` (at least one
  character). `declined` carries no entries and is always taken. For
  `answered` every question has at most one entry and every required question
  one; an entry to `one` names exactly one option, to `many` one or more, to
  `none` none and a text; each option once, by its identifier; a text only
  where the question admits free text. A departure is refused typed, by its
  path and never by a value: `ARGUMENT_MISSING`, `ARGUMENT_INVALID`, and
  `OPTION_UNOFFERED` for an option or a text the question does not offer; the
  state and the token are decided first. The act `answer` carries the outcome;
  `elicitation_answer`, `elicitation_answer_option` and `elicitation_content`
  hold the entries, their options and their texts. The task is `active` again:
  the holder keeps its holding and its receipt, and a fresh lease of 30
  minutes runs from the act, whatever the claim named. The next question of
  the holder is a new bundle. The declaration names the members of an entry
  under `items` of `answers`.

Delivering and judging a delivery, each taking the task's conflict token:

- `deliver` (`dispatch.task.execute`, the holder's, with its receipt) delivers
  an active task with its return under `fields`: `text` (at least one
  character), `verdict` (`green`, `red` or `question`), `outcome` (a label of
  the activity of the task's commission) with its `translation_basis`,
  `criteria` (a list of reports, each with `criterion`, the identifier `c1`,
  `c2` and so on, `status`, `met`, `not_met` or `not_applicable`, and an
  optional `evidence`), `values` (control fields by name, each in its type as
  *Control fields* below describes it, a field marked `many` as a list
  written whole) and `free_fields`.
  The return is held to the result contract of the activity once the state,
  the holder and the token let the call through: a verdict and a label where
  the activity requires them, a label of the activity's own alone, a
  translation basis with a label and only with one, a report for every
  criterion of the commission where the activity requires criteria, each
  criterion of that commission once, and the values typed against the fields
  of the contract, a required one present. A task whose commission names no
  activity is held to an empty contract. A departure is refused typed, by its
  path and never by a value. The act `deliver` carries a row `delivery`, a row
  `delivery_criterion` per report with its evidence as content, the return and
  the basis as content, a row `field_value` per single value, a row
  `field_list` with a row `field_list_element` per element for each list, and
  the free fields. The task is `delivered`; the holder keeps its holding and its receipt, and no
  lease runs, so an end of a lease that passes is no lapse.
- `rework` (`dispatch.task.confirm`, no hold) sends the delivery back with the
  remark in `fields.remark`: the act refers to the delivery, the task is
  `active` with the same holder and receipt, and a fresh lease of 30 minutes
  runs from the act, whatever the claim named. The holder delivers again.
- `accept` (`dispatch.task.confirm`, no hold) closes the delivered task as
  `accepted`: the act refers to the delivery, the hold ends, and in the same
  transaction each value of the delivery comes into force for the instance in
  `instance_field_value`, carried forward where the field had one, with the
  accepting act, and each list of the delivery replaces the members of its
  field in `instance_field_member` as a set. The value accepted last is the
  one in force. The identity
  that delivered accepts as any other with the permission does, and nothing
  marks it.

A translation basis without an outcome label is refused as `ARGUMENT_INVALID`
on `fields.translation_basis` by `deliver`, `conclude` and
`instance_withdraw` alike.

Reading, each without a lock, writing no act and no row and leaving every token
as it was; state, holder and lapses are derived as every call derives them:

- `read` (`dispatch.instance.read`) answers the control of a task or an
  instance by its `address`, without its texts and its free fields: of a task
  as a transition answers it, and its title, role, activity, `due_date` (the
  calendar day its create or an update of its draft named, absent where none
  is set), `holder` (`self`, `other` or `nobody`), `lapse_count`, `parked`, the
  identifiers of its criteria, on hold for a question the control of the open
  bundle, the delivery waiting for its judgement or accepted (verdict, label,
  statuses and values, a list as a whole), `tags`, the tokens of the tags it carries, `curated_in`,
  the address of the task it was curated into where the caller sees that
  task's scope, `appendices`, the number of its appendices, each of the three
  absent where there is none, and its texts by type and suffix; of an instance as an act on it
  answers it, and its trigger, references, values in force with `written_at`
  and `accepted_at`, the outcome of its return once closed, and its texts. A
  draft answers with the token of its last change. No answer carries a uuid
  or an actor.
- `read_text` (`dispatch.instance.read-text`) answers one `part` of the texts:
  of a task `dispatch`, `return`, `thread`, `addenda` or `input` (its
  instance's), of an instance `input` or `return`; each text with its type,
  its suffix where it is an addendum, and the time of the act that wrote it.
- `read_own_text` (`dispatch.instance.read-text-own`) answers the same parts
  of a task to its holder while its hold stands and to the identity that sent
  its commission; every other caller is refused as `CLAIM_HELD` or
  `CLAIM_ABSENT`.
- `read_free_fields` (`dispatch.instance.read-free-fields`) answers the
  documents of free fields of one object: `commission` and `return` of a task,
  `start` and `return` of an instance.
- `read_trace` (`dispatch.instance.read`) answers the acts of an instance a
  page at a time (`page_size`, `after`, `sort`, `direction`; ADR-0049), each
  with its sequence, kind, task, time, state, the act it refers to, its actor
  and owner, permission, path and the control of its kind; a claim whose hold
  lapsed carries `lapsed_at`.

The listing and the calls beside the work of a task:

- `query` (`dispatch.instance.read`) lists the tasks of a selector, or with
  `object` `instance` its instances, a page at a time by keyset (`page_size`,
  `after`, `sort`, `direction`), each entry as a call on the object answers
  it, a task with its `due_date`. Tasks narrow by `state`, `apparatus`,
  `bracket`, `address`, `tag`, `activity`, `verdict`, `outcome`, `due_until`
  (due on or before a day) and `overdue` (`true`: not closed and due before
  the current day in UTC); instances by `state`, `reference` with
  `reference_kind`, and `fields`, the control field values in force by name:
  a field of one value by equality, a `ref` and a `secret_ref` too, and a
  field marked `many` by membership, an instance listed where its list in
  force holds the value given. The value given for a list field is one
  value; a list, an object or a null under its name is refused as
  `ARGUMENT_INVALID` naming `fields.<name>`. The permission is checked before
  a filter or a sort is held against the declaration.
  Tasks sort by `id` or `created_at`, instances also by `fields.<name>` of a
  field of one value of the type number, date, choice or boolean, the
  instances without a value last; a sort by a field a version marks `many` is
  refused as `SORT_UNDECLARED` naming `sort` and `fields.<name>`.
- `annotate` (`dispatch.task.commission`) adds an addendum to a task whose work
  runs: to the commission in force, to one of its criteria, or to the
  commissioner's own answer to a question. Only the commissioner who sent the
  commission in force adds one, under an idempotency key.
- `relate` and `unrelate` (`dispatch.task.commission`) record and end the task
  a closed task was curated into; `read` names it as `curated_in` to a caller
  who sees its scope.
- `tag_attach` and `tag_detach` (`dispatch.task.tag`) attach and detach a tag
  the platform declares in the task's scope, on a task that was sent. A tag
  leaves the task's conflict token as it is.
- `appendix_attach` (`dispatch.task.appendix-attach`) appends an appendix to a
  task in `open`, `active`, `on_hold` or `delivered`: a title of 1 to 200
  characters and a body in Markdown, at the next `ordinal` of the task, which
  the answer carries beside the task. Only the identity that sent the
  commission in force and the task's holder append one, without a conflict
  token and under an optional idempotency key; the task's state and its
  conflict token stay, and an appendix is never changed or deleted.
- `read_appendices` (`dispatch.instance.read-text`) answers the appendices of
  a task a page at a time (`page_size`, `after`; ADR-0049) in the order of
  their ordinal, each with its title, body, media type, and the time and actor
  of its act; `read` of a task names their number as `appendices`.

- **REST** under `/api` answers `GET /api/{scope}/{selector}`, which is
  `query`, its arguments in the query and each value in force a listing of
  instances narrows by as `fields.<name>`; `GET
  /api/{scope}/{selector}:read_definition` with the optional query `version`;
  `POST
  /api/{scope}/{selector}:start`; `POST /api/{scope}/{selector}:define` and
  `POST /api/{scope}/{selector}:activate`, each answering 200 with the version
  and without `Location` and `ETag`; `POST
  /api/{scope}/{selector}/{number}:<call>` for the four calls on an instance,
  the conflict token in `If-Match`; `POST /api/{scope}/{selector}`, which is
  `create`, its key in the header `Idempotency-Key`; `PATCH` and `DELETE` on
  `/api/{scope}/{selector}/{number}.{sub}`, which are `update` and `delete`,
  and `POST /api/{scope}/{selector}/{number}.{sub}:send`, the conflict token in
  `If-Match`; `POST /api/{scope}/{selector}/{number}.{sub}:<call>` for
  `claim`, its key in the header `Idempotency-Key`, and for `renew`,
  `release`, `defer`, `hold`, `resume`, `fail`, `reject`, `withdraw`, `ask`,
  `answer`, `deliver`, `rework`, `accept`, `relate` and `unrelate`, the
  conflict token in `If-Match`, for `annotate`, the conflict token in
  `If-Match` and its key in the header `Idempotency-Key`, for
  `tag_attach` and `tag_detach`, and for `appendix_attach`, its key in the
  header `Idempotency-Key`;
  `GET /api/{scope}/{selector}/{id}`, which is `read`, and `GET
  /api/{scope}/{selector}/{id}:<call>` for `read_text`, `read_own_text`,
  `read_free_fields`, `read_trace` and `read_appendices`, their arguments in
  the query, where
  `{id}` is `{number}.{sub}` for a task and `{number}` for an instance;
  `GET /api/declaration`, the declaration, which lists the thirty-nine calls;
  and `GET /api/whoami`, the caller's view.
- **MCP** at `POST /mcp`, JSON-RPC 2.0, answers `initialize` and `ping`, lists
  the thirty-nine tools `dispatch_<call>`, and answers a `tools/call` of any other name
  as a call to an unknown tool. Present unless the build sets
  `kumbuka.local-mcp.enabled=false`.

What every request carries already:

- **A request id**: `Kumbuka-Request-Id` is taken where it is a UUID and
  minted otherwise, stands in every log line of the request, and is returned in
  the response header.
- **A refusal** is one envelope, `{reason, message, data}`, on both surfaces;
  `NOT_FOUND` says the same for an absent object, an invisible scope and an
  address no route serves.

The first part of the new kernel is the writer of acts: it appends an act to
an instance and gives it the next number of the instance's sequence, under a
lock on the instance's row, so two writers never take the same number, and a
time that rises strictly within the instance, one microsecond past its last
act where the clock has not moved on. It records the permission and the path
it is handed; the store refuses an authentication level on any path but
`console`.

Permissions are named `dispatch.<object>.<act>`. Until the platform hands them
to the identity, the service reads them off the two realm roles of the token,
in one place: `dispatch-console` and `dispatch-executor`, and both roles for
the union. A token with neither holds no permission of this service.

## Control fields

A version declares its control fields, each with a name, a type and the mark
`many`. This edition carries the community part of the catalogue, seven
types, and a value of each is checked against its type when a start or a
delivery writes it:

- `boolean`: `true` or `false`.
- `number`: a JSON number. It is read exactly from its literal, as a decimal
  with the scale it was written in, never through a binary floating point
  value, and answered as a JSON number in plain notation, never with an
  exponent, keeping that scale; a whole number stays the integer it is. A
  string is no number, and a number beyond what the store's `NUMERIC` holds
  is refused.
- `date`: a calendar day, `YYYY-MM-DD`.
- `text`: up to 4,096 characters, counted as code points.
- `choice`: a value of the field's enumeration, as `read_definition` lists it.
- `ref`: the complete address of a delivery, an item or a document,
  `dispatch://`, `worklist://` or `document://`, up to 4,096 characters,
  checked for its form and never resolved.
- `secret_ref`: the name of a secret, 1 to 255 ASCII letters, digits, dots,
  underscores, slashes, colons and hyphens. **A `secret_ref` holds the name of
  a secret, never the secret itself.** No part of the service resolves it, and
  a prefix means nothing to the service. The service checks the form of the
  name and nothing else: it cannot tell a name from a secret written in the
  same characters, so keeping the secret out of the field is the caller's
  part.

**A list is written whole.** A field marked `many` holds an ordered list of
values of its type. A start or a delivery sends it as a JSON array, every
element a value of the field's type, in the order given; no call adds,
removes or moves one element. Each act writes its list with it, an empty one
too, and never changes it; when the list comes into force, by the start or by
the acceptance of the delivery that wrote it, it replaces the list in force
before it. `read` answers a list -- of an instance in force, of a delivery as
delivered -- as a JSON array in the order of its places, an empty list as
`[]`; a field never written is absent, never an empty list.

A list holds at most 1,000 elements. A longer one is refused at a start and
at a delivery before any of its elements is checked, as a value not of its
field's type; a list of 1,000 elements is taken. The bound belongs to the
type check of this edition (see the replaceable parts below), not to the
declaration of a field, a setting or the store.

A list is refused on the codes every value is refused on, naming the call and
the field by its path `fields.values.<field>`, never a value:
`ARGUMENT_INVALID` for a single value where the field is marked `many`, an
array where it is not, a list of more than 1,000 elements, a null element, an
element not of the field's type or outside its enumeration, and a `choice` or
a `ref` given twice in one list;
`ARGUMENT_MISSING` for an empty list where the contract requires the field;
and, as for every value, `ARGUMENT_UNKNOWN` for a field the contract does not
name. A listing of instances finds an instance by membership in a list in
force and sorts by no list (see `query` above).

**Three replaceable parts.** The checking, the reading and any further
storing of control field values go through three public interfaces in
`ai.kumbuka.dispatch.domain`, each with one default in this repository, a
plain application-scoped bean; another build may replace one by a CDI
alternative with a priority.

| Interface | When the service calls it | Default in this edition |
| --- | --- | --- |
| `ControlFieldTypeCheck` | once for every start and delivery, after a field the contract does not name is refused and before anything is written; it answers an ordered list of refusals on the four contract codes, and the service raises the first | `CommunityControlFieldTypeCheck`: the seven types above and lists of at most 1,000 elements, as described; every other type is refused as not of its field's type |
| `ControlFieldReadFilter` | for every control field value the service answers, of an instance and of a delivery: once for a single value, once for a whole list | `CommunityControlFieldReadFilter`: answers every value unchanged |
| `ControlFieldAdditionalStorage` | once for every start and delivery, in the transaction of its act, after the service wrote the act's rows; a failure it raises rolls the act back | `CommunityControlFieldAdditionalStorage`: writes nothing |

## What this edition does not hold

Records, references with version, protection classes, the schema register and
the schemas of an activity are not part of this edition. This repository
holds no code for them, and a self-hoster running it cannot reach them: no
call, tool, route or type of this service offers them, and `define` refuses a
type outside the catalogue above.

## How isolation is built

Four mechanisms, each of which can be removed independently.

**Two enforcement layers.** The ORM filters every statement it builds on the
tenant. PostgreSQL's row-level security filters everything else — raw SQL,
native queries, any path around the ORM. Either layer alone would carry the
guarantee; both together are the seam. `ActTenancyIT` observes each layer
keeping another tenant's act unread and unwritten with the other one taken out
of the way, so neither can be quietly inert.

**The policy fails closed.** The predicate compares `tenant_id` against a
session setting read with `current_setting('app.tenant_id', true)`. When
nothing bound it, the comparison is against NULL and matches no row. A
transaction that forgot to bind a tenant therefore sees nothing rather than
everything.

**`FORCE`, not just `ENABLE`.** `ENABLE ROW LEVEL SECURITY` exempts the
table's owner. The owner here is the migrating role, and a migration that
carries DML runs under it, so `ENABLE` alone would let a migration write
across the tenant boundary. `FORCE` binds it on every table of the store line,
and `StoreLineIT` removes `FORCE`, watches a foreign tenant's row appear under
the owner, and puts it back. The service role is not the owner and is
therefore bound by `ENABLE` already; holding no ownership, it cannot take
`FORCE` off, `DISABLE` the policy or `DROP` it.

**The service role owns nothing.** Its whole entitlement is `USAGE` on the
schema, `SELECT` and `INSERT` on every table of the store line, `DELETE` on
`task`, the four tables of the draft workspace, `idempotency_key` and
`instance_field_member` alone, and `UPDATE` only on the columns that are
projection and, of `definition_version`, on its `state` and, since V10, its
two marks of activation `activated_at` and `left_force_at`, every grant
written out in the store line. V10 grants `SELECT` and `INSERT` on `field_list` and
`field_list_element`, and `SELECT`, `INSERT` and `DELETE` on
`instance_field_member`, whose rows the act that puts a list in force
replaces as a set. An act, a content, a field value and a list with its
elements are never changed and never deleted.
Nothing at all on `flyway_schema_history`. And in particular no `TRUNCATE`,
which bypasses row-level security completely, independently of every policy and
of whether a tenant is bound. An owner would hold all of those implicitly, with no grant
anywhere to show for it, which is what this arrangement replaces. The price is
accepted and named: a later migration that forgets its grant produces a service
that cannot read its own new table — loudly and immediately, rather than
silently and permanently. `StoreLineIT` reads the catalog and holds the
privileges to the store line's enumeration in both directions, so a grant too
many and a grant too few both fail the build.

**The operator boundary is a missing GRANT.** No privilege exists that would
let the provider's role read a task. It is not a rule in application
code and not a policy: the enforcing artifact is a line that does not exist.
`MissingGrantProbeIT` observes the refusal, then grants the privilege, watches
the access succeed, and revokes it — because an absence that was never seen to
matter is not a boundary. The role it uses carries `BYPASSRLS` on purpose, so
the refusal cannot be attributed to row-level security.

## Roles

Three, kept apart deliberately.

| Role | Holds | Why |
| --- | --- | --- |
| `kumbuka_dispatch` | `USAGE` on its schema, the table privileges written out above, and `SELECT` on the platform's read contract of scopes — and nothing else, anywhere | The service connects as this and nothing else. It owns nothing: an owner holds the full ACL implicitly and can grant itself back whatever is revoked. Neither superuser nor `BYPASSRLS` — either would make every policy in the schema inert. |
| the migrating role | `CREATEROLE`, `CREATE` on the database, and ownership of the schema and everything in it | Creating the service role is the one privileged act the migration set performs. It must carry neither superuser nor `BYPASSRLS`, and `V1` of the store line refuses to apply if it does: the migrator owns every view, and a view without `security_invoker` reads its base tables with its owner's privileges, so either attribute would void the tenant filter silently. |
| the provider role | nothing here | The operator boundary. |

Outside its schema the service role holds one thing: `SELECT` on the
platform's read contract of scopes, which the platform grants and this service
reads to resolve a scope. `ServiceRoleConformanceIT` asks the whole catalog
rather than one table, and refuses anything beyond it. Inside the
schema the entitlement is checked relation by relation and privilege by
privilege by `StoreLineIT`.

## Running it

Configuration is environment variables with a `DISPATCH_` prefix; see
`backend/src/main/resources/application.properties` for the full set and its
development defaults. There is no deployment hostname and no credential in
this repository.

```
DISPATCH_DB_JDBC_URL        jdbc:postgresql://<host>:5432/<database>
DISPATCH_DB_USERNAME        the service role         (default kumbuka_dispatch)
DISPATCH_DB_PASSWORD        its password
DISPATCH_MIGRATOR_USERNAME  the migrating role       (required: see below)
DISPATCH_MIGRATOR_PASSWORD  its password
DISPATCH_OIDC_ISSUER        the tenant realm's issuer URL
DISPATCH_OIDC_CLIENT_ID     this service's client in the realm
DISPATCH_OIDC_AUDIENCE      the audience a token must carry
DISPATCH_TENANT_ID          the tenancy axis for this deployment  (required, no default)
DISPATCH_SCOPE_ID           this deployment's own scope           (required, no default)
```

The service refuses to start without a tenant and without an audience and a
principal claim. The migrating role has no usable default: the development
fallback is the database superuser, which `V1` refuses, so a deployment names a
role that carries `CREATEROLE` and neither superuser nor `BYPASSRLS`.

Every log line has the form
`HH:mm:ss LEVEL [category] (thread) [request id] message` and carries no
exception: an unexpected failure is logged once, under the reference its
refusal hands the caller.

**The service role's password must be rotated.** `V1` of the store line
creates the role with a placeholder so that a cold start against an empty
database needs no manual step. Any deployment reachable from outside a
development machine replaces it with `ALTER ROLE kumbuka_dispatch PASSWORD …`
from its own secret store.

### Build and test

```
cd backend
mvn verify          # unit tests and the full integration suite
docker build -t kumbuka-dispatch .
```

The integration suite starts a PostgreSQL and a Keycloak of its own through
Testcontainers, so Docker must be available. It is **not** behind a profile:
every guarantee this service makes is a statement about a running database or
a running identity provider, and a gate that has to be switched on is one that
will be found switched off.

## Licence

AGPL-3.0-only. See `LICENSE`.
