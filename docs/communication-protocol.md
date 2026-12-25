<!--
Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
SPDX-License-Identifier: AGPL-3.0-only
This file is part of Kumbuka and is licensed under the GNU Affero
General Public License v3.0 only. See the LICENSE file in the
repository root for the full licence text.
-->
# The communication protocol of the dispatch service

This document is for the author of an agent that takes up, performs and answers tasks of the
dispatch service, and for the author of one that commissions them. It describes what the service
does today and nothing beyond it. Where a statement here and the service disagree, the service is
wrong or this document is: the contract test `CommunicationProtocolIT` reads the table of acts in
section 3 and drives every row of it against the running service, so the table is the expectation
and not a summary of the code.

Every call has two names: the tool `dispatch_<verb>` on the assistant surface (MCP) and the verb on
the REST surface. On REST a call on a task is `POST /api/<scope>/<selector>/<number>.<sub>:<verb>`
with its arguments in a JSON body, the conflict token in the header `If-Match` and an idempotency
key in the header `Idempotency-Key`; the read of a task is `GET /api/<scope>/<selector>/<number>.<sub>`.
On the assistant surface the same arguments travel in the tool call, the address as
`dispatch://<scope>/<selector>/<number>.<sub>` and the token as `conflict_token`. What a call
writes stands under `fields`; what names the target and the transport artefacts (address, receipt,
conflict token, duration, idempotency key) stand at the top level. The service publishes every
call, its arguments, its answer and its refusals at `GET /api/declaration`.

## 1. The life of a task

A task is one commission and its answer inside an **instance**, one run of the process a selector
declares. Its address is `dispatch://<scope>/<selector>/<number>.<sub>`, the instance's
`dispatch://<scope>/<selector>/<number>`. A task is in one of six states:

| State | Meaning |
|---|---|
| `draft` | written by its commissioner and not yet sent; no executor sees work in it |
| `open` | sent and waiting for an executor to take it up, possibly deferred until an instant |
| `active` | taken up: a holder works on it under a running lease |
| `on_hold` | its holder paused it, with the reason `question`, `dependency` or `external`; or it is parked |
| `delivered` | its holder handed the answer in, and the answer waits for its judgement |
| `closed` | finished, with the resolution `accepted`, `rejected`, `failed` or `withdrawn` |

Fifteen calls move a task from one state to another. Each checks exactly one permission of its
caller (the names below drop the prefix `dispatch.`), and the calls of the holder besides that the
caller holds the task.

| Call | REST verb | From | To | Who may make it |
|---|---|---|---|---|
| `dispatch_send` | `send` | `draft` | `open` | `task.commission` |
| `dispatch_claim` | `claim` | `open`, its deferral come | `active` | `task.execute` |
| `dispatch_release` | `release` | `active` | `open` | `task.execute`, as holder |
| `dispatch_defer` | `defer` | `active` | `open`, deferred | `task.execute`, as holder |
| `dispatch_renew` | `renew` | `active` | `active` | `task.execute`, as holder |
| `dispatch_ask` | `ask` | `active` | `on_hold` (`question`) | `task.execute`, as holder |
| `dispatch_answer` | `answer` | `on_hold` (`question`) | `active` | `task.decide` |
| `dispatch_hold` | `hold` | `active` | `on_hold` (`dependency` or `external`) | `task.execute`, as holder |
| `dispatch_resume` | `resume` | `on_hold` (`dependency` or `external`) | `active` | `task.execute`, as holder |
| `dispatch_deliver` | `deliver` | `active` | `delivered` | `task.execute`, as holder |
| `dispatch_rework` | `rework` | `delivered` | `active` | `task.confirm` |
| `dispatch_accept` | `accept` | `delivered` | `closed` (`accepted`) | `task.confirm` |
| `dispatch_reject` | `reject` | `open` | `closed` (`rejected`) | `task.execute` |
| `dispatch_fail` | `fail` | `active` or `on_hold` | `closed` (`failed`) | `task.execute`, as holder |
| `dispatch_withdraw` | `withdraw` | `open`, `active`, `on_hold` or `delivered` | `closed` (`withdrawn`) | `task.withdraw` |

A task comes into being as a draft by `dispatch_create` (`task.commission`), which either joins a
running instance named as `parent` or starts an instance whose first task it is; the draft is
changed by `dispatch_update` and discarded by `dispatch_delete`. A task may carry a due date,
`due_date`, a calendar day `YYYY-MM-DD` that `dispatch_create` names under `fields` and
`dispatch_update` changes or empties (`clear` with `fields.due_date`) while the task is a draft; the
service never derives one, and `dispatch_query` lists the tasks due on or before a day
(`due_until`) and the tasks not closed that are due before the current day in UTC (`overdue=true`).
Beside the work stand
`dispatch_annotate`, `dispatch_relate`, `dispatch_unrelate` (`task.commission`) and
`dispatch_tag_attach`, `dispatch_tag_detach` (`task.tag`) and `dispatch_appendix_attach`
(`task.appendix-attach`), which appends a titled text to a task from `open` to `delivered` for the
identity that sent the commission in force and for the holder; they leave the state as it is. The
reads `dispatch_read`, `dispatch_query` and `dispatch_read_trace` check `instance.read`,
`dispatch_read_text` `instance.read-text`, `dispatch_read_own_text` `instance.read-text-own` and
`dispatch_read_free_fields` `instance.read-free-fields`, and `dispatch_read_appendices`, the
appendices of a task a page at a time, `instance.read-text`. The instance itself is started, closed
and referred to by `dispatch_start`, `dispatch_conclude`, `dispatch_instance_withdraw`,
`dispatch_reference_attach` and `dispatch_reference_detach`, and its definition is read by
`dispatch_read_definition`. A new version of the definition is written as a draft by
`dispatch_define` and put in force by `dispatch_activate`, both `schema.manage`; `dispatch_activate`
is made by a person, and an identity whose token names it technical or internal is refused. An
instance keeps the version it was started with. These are the thirty-nine calls of the service.

**`next`.** Every answer about a task, and every refusal about a task the caller may see, carries
`next`: the calls open to this caller on this task now, in their order, each with one sentence
saying what it does (`{ "call": "...", "does": "..." }`). It is computed from the state as it
stands, the hold reason, whether the caller holds the task, whether the caller sent the commission
in force, and the caller's permissions. Right after a claim the first entry is the read of the
commission (`dispatch_read_own_text`, or `dispatch_read_text` for a caller who may read every
text), and before `dispatch_rework` and `dispatch_accept` stands the read of the delivered return.
Where no call moves the task on for the caller, `waiting_for` says what the task waits for.

`next` is the measure for the fifteen transitions above, for `dispatch_update` and
`dispatch_delete` of a draft, and for the calls beside the work it names, `dispatch_annotate`,
`dispatch_appendix_attach`, `dispatch_relate`, `dispatch_unrelate` and `dispatch_tag_attach`: one
of them that is not in `next` is refused if it is made. Other calls are taken outside `next`.
`dispatch_tag_detach` stands in no `next` and is taken on every task from its first send on, in
every state, from a caller holding `task.tag`. The reads `dispatch_read`, `dispatch_query`,
`dispatch_read_trace`, `dispatch_read_free_fields` and `dispatch_read_appendices` stand in no `next`
and are taken from a caller holding their permission; `dispatch_read_appendices` from the first send
of the task on. `dispatch_read_text` and `dispatch_read_own_text` stand in `next` only as
the two reads named above, and are taken outside it: `dispatch_read_text` from a caller holding
`instance.read-text`, `dispatch_read_own_text` from a caller holding `instance.read-text-own` who
holds the task or sent the commission in force.
`dispatch_create`, `dispatch_read_definition`, `dispatch_define`, `dispatch_activate` and the calls
on the instance concern no single task and stand in the `next` of no task. The answer about an instance carries a `next` of its own: the
calls on the instance its caller holds the permission for, `dispatch_conclude`,
`dispatch_instance_withdraw`, `dispatch_reference_attach` and `dispatch_reference_detach`, and none
once the instance is closed.

**The conflict token.** Every answer about a task carries `conflict_token`, the time of the task's
last act (on REST also as `ETag`). The calls marked so in section 3 are fenced by it: without it a
call is refused as `CONFLICT_TOKEN_MISSING`, with an older one as `CONFLICT_TOKEN_STALE`, which
carries the task as it stands now. Attaching and detaching a tag and appending an appendix do not
move it.

## 2. Holding a task

A **holding** is the claim of one identity on one task, from the act `claim` that opened it to the
act that ends it. The **holder** is the identity that wrote that claim. A holding carries
**receipts** and **leases**:

- The **receipt** is minted by the service, handed out once in the answer of `dispatch_claim`
  under `receipt`, and never accepted from a caller in any other role. The service keeps it as a
  hash only. Every write of the holder presents the youngest receipt of its holding; any other
  receipt is refused.
- The **lease** is the time the hold runs while the task is `active`. A claim starts one of thirty
  minutes or of the `duration` it names (an ISO-8601 duration, such as `PT2H`), and the answer to
  the holder carries its end under `fields.lease_expires_at`. `dispatch_renew` replaces it with a
  new one from the time of the renewal. No lease runs while the task is `on_hold` or `delivered`;
  the holding and its receipt stay, and the holder works on under the same receipt when the task
  comes back.

**A lapse is no act.** A lease whose end has passed has lapsed; nothing is written when it does, and
the service derives it whenever it reads the task. A task whose lease lapsed is `open` again, with
nobody holding it, and any executor may claim it, the former holder included. The former holder's
writes on it are refused as `CLAIM_ABSENT` (its lease ended), whatever receipt they carry.

**Parking.** The lapses of a task are counted across its holdings. With the third lapse the task is
no longer opened again: it is `on_hold` with the reason `external`, `parked`, and nobody holds it.
`dispatch_read` shows `parked: true` and `lapse_count`. A parked task is not claimed, resumed or
answered; it leaves its hold by `dispatch_withdraw`.

**A repeated claim.** `dispatch_claim` takes an optional `idempotency_key` (on REST the header
`Idempotency-Key`), which belongs to its caller for twenty-four hours. A repeat of the claim under
the same key and the same arguments, while the caller holds the task by the holding that claim
opened, hands out a **new receipt** on that holding and writes no act: the earlier receipt is
refused on the next write as `RECEIPT_WRONG`. Where the caller holds the task no longer, the repeat
takes nothing and is refused as the situation gives; with other arguments, or on another call, the
key is refused as `IDEMPOTENCY_KEY_REUSED`. A receipt also goes stale with its holding: a receipt
held across a lapse and a new claim is refused, as `RECEIPT_WRONG` where the new claim is the same
identity's and as `CLAIM_HELD` where another identity claimed the task.

**The holding outlives the delivery.** A delivered task keeps its holder; only its lease ends.
`dispatch_rework` hands the task back to the same holder with a fresh lease, and `dispatch_accept`
ends the holding with the task. Equally `dispatch_answer` hands a task asked about back to its
holder with a fresh lease; neither hands out a receipt.

## 3. The acts of the holder protocol

The holder performs nine acts on a task: `claim`, `renew`, `release`, `defer`, `ask`, `hold`,
`resume`, `deliver` and `fail`. Two acts of others give a task back to its holder with a fresh
lease: `answer` and `rework`. The table states, per act, the permission it checks, whether it
carries the receipt and the conflict token, what it does to the lease and to the holding, and the
refusal a write of the holder meets: on a task whose lease lapsed, with a receipt that is not the
youngest of the holding (one of another holding, one a repeated claim replaced, or one never handed
out), and in a state the act does not take while the holder holds the task. A dash means that the
act is not refused for that reason: `claim` is no write of a holder; `answer` and `rework` carry no
receipt and are not the holder's; and no lease runs on a task on hold, so `resume` meets no lapse.

| Act | Permission | Receipt | Conflict token | Lease | Holding | Lease lapsed | Receipt foreign or stale | Wrong state |
|---|---|---|---|---|---|---|---|---|
| `claim` | `task.execute` | hands one out | no | begins | opens | — | — | `draft`: `TRANSITION_REFUSED` |
| `renew` | `task.execute` | yes | yes | extends | kept | `CLAIM_ABSENT` | `RECEIPT_WRONG` | `on_hold`: `TRANSITION_REFUSED` |
| `release` | `task.execute` | yes | no | ends | ends | `CLAIM_ABSENT` | `RECEIPT_WRONG` | `on_hold`: `TRANSITION_REFUSED` |
| `defer` | `task.execute` | yes | yes | ends | ends | `CLAIM_ABSENT` | `RECEIPT_WRONG` | `on_hold`: `TRANSITION_REFUSED` |
| `ask` | `task.execute` | yes | yes | ends | kept | `CLAIM_ABSENT` | `RECEIPT_WRONG` | `on_hold`: `TRANSITION_REFUSED` |
| `hold` | `task.execute` | yes | yes | ends | kept | `CLAIM_ABSENT` | `RECEIPT_WRONG` | `on_hold`: `TRANSITION_REFUSED` |
| `resume` | `task.execute` | yes | yes | begins | kept | — | `RECEIPT_WRONG` | `active`: `TRANSITION_REFUSED` |
| `deliver` | `task.execute` | yes | yes | ends | kept | `CLAIM_ABSENT` | `RECEIPT_WRONG` | `on_hold`: `TRANSITION_REFUSED` |
| `fail` | `task.execute` | yes | yes | ends | ends | `CLAIM_ABSENT` | `RECEIPT_WRONG` | `delivered`: `TRANSITION_REFUSED` |
| `answer` | `task.decide` | no | yes | begins | kept | — | — | `active`: `TRANSITION_REFUSED` |
| `rework` | `task.confirm` | no | yes | begins | kept | — | — | `active`: `TRANSITION_REFUSED` |

The values mean exactly this, and the contract test observes each of them on the wire:

- **Receipt** `yes`: the act without `receipt` is refused as `ARGUMENT_MISSING` naming `receipt`,
  and with the youngest receipt it is made. `no`: the act is made without one. `hands one out`: its
  answer carries a new `receipt`.
- **Conflict token** `yes`: the act without the token is refused as `CONFLICT_TOKEN_MISSING`.
  `no`: the act is made without one.
- **Lease** `begins`: the answer carries `lease_expires_at` for the holder, where the task before
  the act ran none; `extends`: the answer carries a later `lease_expires_at` than the one before;
  `ends`: the answer carries no `lease_expires_at`.
- **Holding** `opens` and `kept`: after the act `dispatch_read` names the caller of the claim as
  holder (`holder: self` to it); `ends`: after the act nobody holds the task (`holder: nobody`).
- **Lease lapsed**: the act by the former holder, with its receipt and the current token, after its
  lease ran out, is refused with the code named.
- **Receipt foreign or stale**: the act by the holder, with a receipt that is not the youngest of
  its holding and the current token, is refused with the code named.
- **Wrong state**: the act by the holder, with its youngest receipt and the current token, on a task
  in the state named that the holder holds, is refused with the code named.

Every refusal of a write about a task carries the task's `state` and `next` in `data`, names the
call under `data.attempted`, and writes nothing. Another identity's write on a task held by the
holder is refused as `CLAIM_HELD`; a holder's write on a task nobody holds as `CLAIM_ABSENT`.

## 4. Asking and answering

A holder that needs a decision asks with `dispatch_ask`, which puts the task `on_hold` for
`question` and keeps the holder's holding. The question is a **bundle** of one to eight questions.
Each question has:

- `id`, an identifier of 1 to 64 characters of `A-Z`, `a-z`, `0-9`, `.`, `_` and `-`, the first a
  letter or a digit, distinct from the other questions of the bundle;
- `text`, 1 to 2000 characters;
- `selection`, `none` (answered in free text alone), `one` or `many`;
- `required`, whether an answer must answer it;
- `options`, for `one` and `many` a list of 2 to 12 options, each with an `id` of the form above and
  a `label` of 1 to 200 characters, the identifiers and the labels of one question distinct; for
  `none` no options;
- `free_text`, `allowed` or `not_allowed`, whether an answer may be text: required with the
  selections `one` and `many`; with `none` the answer is text, and `free_text` is `allowed` or left
  out.

The bundle carries `human_required`, `false` when left out, which says that a person, and not an
agent, should answer it. The service keeps the mark and shows it with the bundle in
`dispatch_read`; no call lowers it, and it refuses no answer. Bundles outside these limits are
refused as `ARGUMENT_INVALID` naming the offending path, before anything is written.

`dispatch_answer` answers the youngest bundle of a task on hold for a question, with the conflict
token, and gives the task back to its holder with a fresh lease of thirty minutes. Its `outcome` is
`answered` or `declined`:

- `declined` is always admitted, whatever the questions require, and carries no `answers`.
- `answered` carries `answers`, at most one entry per question of the bundle, each naming a
  `question` of the youngest bundle by its identifier, once. An entry names its `options` by their
  identifiers, each once: exactly one for a question with selection `one`, one or more for `many`,
  none for `none`; and it may carry `text` of at least one character where the question admits
  free text. Every question the bundle marks required has an entry.

An option the question does not offer, and text a question does not admit, are refused as
`OPTION_UNOFFERED`; every other breach of these rules as `ARGUMENT_INVALID` or, for a required
question without an entry, `ARGUMENT_MISSING`, each naming the path of the entry concerned and
never a value. The answer is read in `dispatch_read_text`, part `thread`.

## 5. Delivering against the result contract

The holder delivers with `dispatch_deliver`, its receipt and the conflict token. The answer is
checked against the **result contract** of the activity the commission names, which
`dispatch_read_definition` shows:

- `text`, the return, is always required;
- `verdict` (`green`, `red` or `question`) where the activity requires a verdict;
- `outcome`, an outcome label of that activity, where the activity requires one, and with every
  label its `translation_basis`; a basis without a label is refused;
- `criteria`, a report per criterion of the commission (`criterion` by its identifier `c1`, `c2`
  and so on, `status` `met`, `not_met` or `not_applicable`, optional `evidence`), each once, where
  the activity requires them;
- `values`, the control fields of the result contract, each of its declared type as described
  below, the required ones present, none undeclared;
- `free_fields`, a document of the holder's own, unchecked.

**The values of a start and of a delivery.** `dispatch_start` carries the values of the start
contract under `fields.values` as `dispatch_deliver` carries those of the result contract, and both
are checked alike against the type `dispatch_read_definition` gives each field:

- `boolean`: `true` or `false`;
- `number`: a JSON number, read exactly from its literal as a decimal with the scale it was written
  in, never through a binary floating point value; the service answers it as a JSON number in
  plain notation, never with an exponent, keeping that scale, and a whole number as the integer it
  is. A string is no number;
- `date`: `YYYY-MM-DD`;
- `text`: up to 4096 characters;
- `choice`: a value of the field's enumeration;
- `ref`: the complete address of a delivery, an item or a document (`dispatch://`, `worklist://`,
  `document://`), checked for its form and never resolved;
- `secret_ref`: the name of a secret, 1 to 255 ASCII letters, digits, dots, underscores, slashes,
  colons and hyphens. It carries the name of a secret and never the secret itself; the service
  checks the form of the name alone, cannot tell a secret written in those characters from a name,
  and resolves no name;
- `datetime`, `time` and `duration`: a string in the forms of DEC-0060/C13 within the bounds of
  DEC-0060/C7, answered in its normal form, a `datetime` in UTC:
  - `datetime`: `YYYY-MM-DDTHH:MM:SS` with at most three digits of a fraction and the offset `Z` or
    `+HH:MM` / `-HH:MM` (at most 23:59), `T` and `Z` in either case; from 0001-01-01T00:00:00Z to
    9999-12-31T23:59:59.999Z once taken to UTC; answered as `YYYY-MM-DDTHH:MM:SS.sssZ`;
  - `time`: `HH:MM:SS` with at most three digits of a fraction, no date and no offset, from
    00:00:00 to 23:59:59.999; answered as `HH:MM:SS.sss`;
  - `duration`: `P[nD][T[nH][nM][n[.f]S]]` in upper case, at least one component, a fraction of at
    most three digits on the seconds alone, no sign, no year, month or week, a day of 24 hours, up
    to 9223372036854775807 milliseconds; answered in its normal form (`PT1H30M` for `PT90M`,
    `PT0S` for zero).

  A string outside these forms or bounds, and a value that is no string, is `ARGUMENT_INVALID`. A
  listing compares them in their canonical form, a `datetime` as an instant in UTC, so that two
  admitted forms of one value are equal: `dispatch_query` filters by equality on a single field of
  these types and by membership in the list in force of a field marked `many`, and sorts by a
  single field of these types; a sort by a field marked `many` stays `SORT_UNDECLARED`.

A field the definition marks `many` takes a JSON array of such values, written whole, in its order:
a single value there, an array for a field not marked `many`, a null element, and a `choice` or a
`ref` given twice in one list are `ARGUMENT_INVALID`; an empty list for a required field is
`ARGUMENT_MISSING`. An empty list is a value: it is written and read back as `[]`, while a field
never written is absent from every answer.

A part that is missing is refused as `ARGUMENT_MISSING`, and its `data.offenders` names the part
(`fields.verdict`, `fields.outcome`, `fields.translation_basis`, `fields.criteria`); a field of the
contract that is missing names the field (`fields.values.<name>`); a value of the wrong type or
outside its enumeration is `ARGUMENT_INVALID` naming the field; a field the contract does not name
is `ARGUMENT_UNKNOWN` listing the fields it names under `data.accepts`. No refusal repeats a value
the caller sent. A delivery that passes writes the act `deliver` and moves the task to
`delivered`; its values do not come into force yet. The values of a start are in force with the
start.

Whoever holds `task.confirm` judges the delivery: `dispatch_rework` with a required `remark` sends
it back to its holder, who continues with a fresh lease under the receipt it holds and delivers
again; `dispatch_accept` closes the task as accepted, ends the holding, and puts the values of the
delivery in force for the instance, a list replacing the list in force of its field. Among the
instances of a selector, `dispatch_query` with `object` `instance` finds those whose list in force
holds a value under `fields`, by membership; it sorts by no list field (`SORT_UNDECLARED`). No answer marks an acceptance by the identity that delivered.

## 6. Theories and standards

The protocol is a protocol of speech acts between parties, written down so that months later it is
readable who asked what, who answered, and what was accepted.

- **Speech act theory** (J. R. Searle, "A classification of illocutionary acts", *Language in
  Society* 5(1), 1976, pp. 1-23, doi:10.1017/S0047404500006837). A commission and a question are
  directives, a delivery an assertive with a declaration of completion. The service follows it in
  keeping every act as an act of an identity with its kind; it departs from it in having no act for
  a note without an expected answer other than the addendum to a running task.
- **Language/Action Perspective** (T. Winograd, F. Flores, *Understanding Computers and
  Cognition*, Ablex 1986; R. Medina-Mora, T. Winograd, R. Flores, F. Flores, "The Action Workflow
  Approach to Workflow Management Technology", CSCW 1992, pp. 281-288, doi:10.1145/143457.143530).
  The loop of the action workflow maps onto the calls: `send` is the request, `claim` the promise,
  `reject` the decline, `deliver` the declaration of completion, and `accept` or `rework` the
  declaration of satisfaction or of its absence; a question in a running task is a clarification
  inside the loop (`ask`, `answer`). The service departs from the loop where a holder gives a
  task back (`release`, `defer`) or a lapse does: the request then stands open again for another
  promise, and there is no counter-offer.
- **FIPA ACL** (FIPA Communicative Act Library Specification SC00037J, 2002; FIPA ACL Message
  Structure Specification SC00061G). `send` corresponds to `request`, `claim` to `agree`, `reject`
  to `refuse`, `fail` to `failure`, `deliver` to `inform` and `ask` to `query-ref`; the service
  departs from FIPA in carrying no message envelope of its own (sender, receiver, conversation id)
  and no `propose`: the conversation is the task and its address, and its parties are derived from
  the acts.
- **WS-HumanTask 1.1** (OASIS, Committee Specification 01, 17 August 2010) and **BPMN 2.0** (OMG,
  formal/2011-01-03, the user task beside the service task). The states and the holder follow the
  human task (ready, reserved, in progress, completed), with `claim`, `release`, `fail` and
  `withdraw` (skip) as there; the service departs from them in deriving the end of a lease instead
  of writing an escalation event, and in parking a task after its third lapse instead of
  escalating it to another owner.
- **MCP Elicitation** (Model Context Protocol, "Elicitation", revision 2025-06-18). The bundle and
  the answer follow its shape: a flat schema of questions, and an answer that is accepted
  (`answered`) or declined (`declined`); the service departs from it in keeping the question on the
  task instead of in a live session, so that a person may answer days later, and in having no
  `cancel`: an asker that no longer needs the answer fails or withdraws the task.
- **A2A** (Agent2Agent protocol, `specification/a2a.proto` in the repository a2aproject/A2A, 2025).
  A task on hold for a question is the state `TASK_STATE_INPUT_REQUIRED`; the service departs from
  A2A in letting another party than the original requester give the input, any identity holding
  `task.decide`, and in giving the task back to the same holder rather than continuing the
  requester's stream.
