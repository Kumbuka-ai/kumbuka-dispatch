<!--
Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
SPDX-License-Identifier: AGPL-3.0-only
This file is part of Kumbuka and is licensed under the GNU Affero
General Public License v3.0 only. See the LICENSE file in the
repository root for the full licence text.
-->
# Where `assistant-surface.md` came from

`assistant-surface.md` is **written by hand** from

    platform-specs @ aa425214ce66cefa3ce4a5789c76a4d778db560d
    docs/architecture/targets/TAR-0004-the-dispatch-service-carries-commissioned-work-from-issue-to-acceptance.md
    docs/concepts/concept-dispatch-store-kernel-and-surface.md

on 2026-10-06. It replaces the verbatim copy of the
earlier contract of the assistant surface, whose process verbs this surface no
longer carries.

## The amendment of 2026-10-11: the page of a listing

The request and answer of `dispatch_query` and its four refusals were rewritten
from the platform's pagination frame, which the operator ratified on
2026-10-11 and which ADR-0049 is to record. The frame fixes the names
(`page_size`, `after`, `sort`, `direction`, `next_cursor`), the bounds (50 by
default, 200 at most), the two sort keys and their second key, and the four
reason codes; the description of the call and the message patterns are this
surface's proposal, as the rest of the descriptions are.

## The amendment of 2026-10-12: the list under `objects`, and `offenders`

Rewritten from ADR-0049 and DEC-0042 as ratified on 2026-10-12
(platform-specs, branch `docs/refusal-form-and-paging-alignment`): a page
carries its objects under `objects`; every `page_size` a listing cannot take,
a value that is no whole number included, is `PAGE_SIZE_REJECTED`; a refusal of
a call's arguments names them in `data.offenders`, by name and never by value.

## The amendment of 2026-10-13: no value, an instruction, and `children`

Rewritten from DEC-0042 as sharpened on 2026-10-13 (platform-specs PR #9,
commit `57951ef`): every member of `data` means one thing on every service, so
`CHILDREN_UNFINISHED`, which concerns no argument, names the unfinished
children under `data.children` and no longer under `data.offenders`; neither
a message nor a member of `data` returns a value the caller sent, so the
patterns that carried `{value}`, `{key}` or `{selector}` name the argument and
the form it takes instead; every remedy is an instruction, worded as the act
the caller takes, and so is the sentence of every step in `next`. The
descriptions of the calls are left as they were: their wording follows a
decision of its own.

## The amendment of 2026-10-15: the platform's vocabulary, and null

Rewritten from DEC-0043 R17 to R19 and DEC-0042 as ratified on 2026-10-15
(platform-specs PR #9). JSON `null` on an argument is the argument absent, and
every optional argument's description names its fallback. A refusal repeats
neither the caller's input nor the tenant's vocabulary: no message names a
scope, a bracket kind, an address, a state, a conflict token or the instant of
a deferral, and each points at the member of `data` or the read that shows
it. A name a call does not declare is answered with the names it does declare,
under `data.accepts`, and a wrong value of several is named by its position.
Each refusal is now worded from one of several declared messages, so the
table lists messages beside the reasons they are raised under, and the forms
an argument takes are a declared set of their own. The first entry of `next`
after a claim is concept section 3.5 as amended on the same branch. The
descriptions of the calls are left as they were; their positive wording
follows in the next change.

## The amendment of 2026-10-15, second part: the texts in their bundles

Every text the service addresses to a caller now lives in a Qute message
bundle under `src/main/resources/messages/`, one per kind of text, and this
copy states them as those files hold them: the descriptions of the calls, the
messages of the refusals as their templates, the remedies. Every text that
tells a caller what to do is worded positively under DEC-0043 R21, the
descriptions of `dispatch_claim` and `dispatch_claim_next` included; the
concept's section 3.5 follows this wording. Each form an argument takes is a
message of its own, so the separate table of forms is gone.

## The amendment of 2026-10-15, third part: the declaration published

Section 6 is written from ADR-0039 as ratified on 2026-10-15: the declaration
held by the service, on its REST surface, with an effect class drawn from the
router's closed set, under a version. The counter-probe of the endpoint is
`contract/DeclarationTranscript.java`, transcribed from the router's
definitions, concept section 3.2 and DEC-0043 R17, and importing nothing from
the service.

## What is word for word, and what is not

The description of the argument `apparatus` and the first entry of `next`
after a claim are concept section 3.5 word for word, and the descriptions of
`dispatch_claim` and `dispatch_claim_next` are that section worded positively; the line breaks of the concept's code blocks
are its layout and are not part of the text. The concept fixes no other
wording, so the remaining descriptions and the refusal patterns are written
here, beside the surface, and are the service's proposal until the concept
apparatus ratifies them.

## Why a document and not a list in Java

The conformance tests hold the declaration against this document and against
the fixed values in `contract/TargetSurface.java`, both written from the
specification and neither from the code. A copy that is stale turns a test red
and somebody looks; an expectation derived from the declaration it checks is
green for ever and says nothing.

## The amendment of 2026-10-16: the service contract

Rewritten from the platform service contract, `code-conventions/service-contract.md`
(platform-specs commit `df81898`, ratified 2026-10-15). The codes and statuses are the
contract's table C8.7 wherever it names the condition: a holder's call by a caller who holds
nothing is `CLAIM_HELD` where another executor holds the task, the state's refusal where nobody
does, and `LEASE_LAPSED` where the caller's own lease ended; `NOTHING_TO_TAKE` is `DRAW_EMPTY`,
`SELECTOR_UNKNOWN` is `SELECTOR_UNDECLARED` beside a new `SELECTOR_WITHDRAWN`, a call at an
address it does not apply at or a verb this service does not carry is `VERB_NOT_CARRIED` with
`data.accepts`, an address out of the grammar is `ADDRESS_MALFORMED`, a body that is no object
`PAYLOAD_MALFORMED`, a lease that is no positive duration `ARGUMENT_INVALID`, and a call fenced
by the conflict token that arrives without one `CONFLICT_TOKEN_MISSING`, refused by the kernel
after the scope resolves. `CONFLICT_TOKEN_STALE` carries the task as it stands (DEC-0041). The
declaration is served at `/api/declaration` alone, with placements `TOP` and `FIELDS`, defaults
in their own JSON type, and a role only on a restricted call (C5.1, C5.4). The texts are
unchanged but for the messages and remedies of the codes that are new.

## The amendment of 2026-10-16, second: the contract change of that day

The operator changed rows of table C8.7 on 2026-10-16; until the change is on platform-specs
`main`, the change as it was handed to this service is the source. A holder's call by a caller
who holds no claim, because nobody holds the task or the caller's own lease ended, whatever
receipt it carried, is `CLAIM_ABSENT` 409 with `attempted`, `state` and `next`; `LEASE_LAPSED`
is no longer declared, and `RECEIPT_WRONG` stays for a hold that stands. The state's refusal is
`TRANSITION_REFUSED` 409, the call of another part `ROLE_INSUFFICIENT` 403 with `attempted` and
`next`, decided after the address resolves, and `SCOPE_READ_ONLY` 403 is a row of the table and
carries no `data`. A `Kumbuka-Surface` header with another value than `assistant`, or twice, is
`HEADER_INVALID` 400 with no `data`, decided after authentication and before anything else; the
MCP adapter does not read the header (C14.4, C14.5). The messages are unchanged but for the one
of the header, which names no call because none is known when it is decided.

## The amendment of 2026-10-16, third: the second contract change and the guards of the copy

Codes and table are those of platform-specs `ff0a4ba` (contract round 2), whose wording the
copy in `contract/shared-code-table.md` holds verbatim. The two codes below are not rows of the
table; they are this service's own, from the operator's addendum of the same day: a root
with unfinished children is `CHILDREN_UNFINISHED` 409 with `attempted`, `children` and the
confirmation handed out now, and `data.children` names each child by its complete address, as the
list of members has it; an answer the question does not offer, an option or free text, is
`OPTION_UNOFFERED` 409 with the field in `offenders`, decided against the question the task holds;
`DEFERRAL_PENDING` stays 409 with the task's situation. The names `declaration` and `whoami` are
the REST surface's literal paths and no scope: `ADDRESS_MALFORMED` 400 with no `data`, refused
before the route. The texts of the two new codes and of the reserved name were written with this
surface.

## The amendment of 2026-10-16, fourth: the bracket rule and the addendum after delivery

From TAR-0004 sections 2 and 3 and the concept's section 2.5 as they stand on platform-specs
`ff0a4ba`: a child is created only under a root that is neither in `draft` nor `closed` --
`ROOT_UNSENT` 409 under a draft root, `ROOT_CLOSED` 409 under a closed one, each with `attempted`;
a draft root under which any task stands is not deleted -- `CHILDREN_PRESENT` 409 with
`attempted` and `children`, the complete address of each; and a delivered task takes no addendum to
its commission -- `TRANSITION_REFUSED`, with `rework` in `next`. The three codes are this
service's own; the texts were written with this surface.

## The amendment of 2026-10-16, fifth: contract round 3

From platform-specs `37f4d6e` (contract round 3), whose rule C8.7 the copy in
`contract/shared-code-table.md` now holds verbatim: every refusal that falls once the route stands
carries `attempted`, and a row's `data` names the members beyond it; `HEADER_INVALID`, a path below
a reserved name and `NOT_FOUND` carry no `data`. `SCOPE_READ_ONLY` carries `attempted`. A body that
does not parse is `PAYLOAD_MALFORMED` with `attempted` alone, so the message `invalidBody` names the
call and no transport location. The framework's 404 is `NOT_FOUND`, the same bytes as any other;
its 405 is `VERB_NOT_CARRIED` with `Allow` and the calls at the address, under the message
`methodNotCarried`, which was written with this surface.

## The amendment of 2026-10-22: two capacities on one identity, and `self_accepted`

From REQ-0034 and TAR-0004 section 3 as changed on platform-specs `ff87988`: an identity may hold
the commissioning and the executing capacity at once, and every acceptance is stamped
`self_accepted`, true where the identity that delivered accepts, which `read` and `query` answer. Sections
1 and 4 say so. The tool descriptions and the message patterns quoted here are unchanged, because
they are the declaration's, and the router serves the declaration it was built from (DEC-0043):
the description of `dispatch_accept` still names acceptance as the act of an identity other than
the one that delivered, the message `roleOtherThanTheDeliverer` is no longer reached, and
`roleCapacity` still says "exactly one of them". Each waits for a release of service and router
together.

Corrected the same day by the operator's addendum: the stamp has three values, `true`, `false`
and unknown, and unknown is absent on the wire as every member without a value is. `query` gets
no filter on it here, because a fifth filter changes the description of `dispatch_query`.

## The amendment of 2026-11-10: tags (sprint/210, tag system v1)

From the commission of sprint/210 and the platform contract it names: the vocabulary of tags is
the platform's, published per scope in `platform.tag_access`; the service holds which task carries
which tag. Section 3.2a adds `dispatch_tag_attach` and `dispatch_tag_detach`, section 4 the field
`tags` and the filter `tag`, and the description of `dispatch_query` changes with that fifth
filter, which is the release of service and router together the amendment above waited for: the
router builds its forms from the declaration (ADR-0039). The descriptions of the two calls and the
messages `invalidTagUnknown`, `invalidTagWithdrawn` and `invalidTagFilter` were written with this
surface and are the service's proposal. An unknown and a withdrawn tag are refused as
`ARGUMENT_INVALID` naming `fields.tag`, because `NOT_FOUND` carries no `data` and the same bytes
whatever its cause, and so cannot name the argument.

## The amendment of 2026-11-14: the draw leaves the surface (REA-0010 S2)

From REA-0010 S2 as of 2026-11-12 (platform-specs, ratified): `dispatch_claim_next` leaves the
surface, which the amendment of 4978ca9 announced by marking it retiring. Section 3.1 loses its
description, section 3.3, the argument `apparatus` of the draw, goes with it, and the message
`invalidApparatusUnbounded`, which only the draw raised, leaves the table of messages. The reason
`DRAW_EMPTY`, its remedy and its message `nothingToTake` leave the tables with it, since no call
raises the code any more; the platform's code table keeps the code whatever the service answers.

## The amendment of 2026-11-23: `read_definition` (REA-0010 S5, second order)

From REA-0010 S5 and its catalogue as revised on 2026-11-23: `read_definition` declares the one
permission `instance.read` and takes a version as a whole number from 1. Two messages join the
table, both written with this surface and the service's proposal: `rolePermission`, under
`ROLE_INSUFFICIENT`, for a caller that sees the scope and does not hold the one permission a call
declares (ADR-0053/C10), where no message of a part fits, since the call belongs to no part of a
task; and `invalidWholeNumberFromOne`, under `ARGUMENT_INVALID`, for a version outside its bound.

## The amendment of 2026-11-24: the acts on an instance (REA-0010 S5, third order)

From REA-0010 S5 and its catalogue "Acts on an instance" (platform-specs `e858bb1`), TAR-0004
section 2.3, DEC-0056/C7 and C21, and the operator's answers of 2026-11-24 to the questions of this
order: `start`, `conclude`, `withdraw`, `reference_attach` and `reference_detach` join
`read_definition`. Twelve messages join the table, each written with this surface and the
service's proposal; no code joins the catalogue, each is raised under a code the table names.
`instanceClosed`, under `TRANSITION_REFUSED`, for an act on a closed instance. `tasksUnfinished`
and `tasksConfirmationStale`, under `CHILDREN_UNFINISHED`, for a closing of an instance with
unfinished tasks, which hands out a confirmation computed from their set and their closing, and
names each task under `data.children`. `instanceTokenStale`, under `CONFLICT_TOKEN_STALE`, for a
closing under a token that is not the time of the instance's last act. The four refusals of the
start contract name the rule by their message and the field by its path, never its value:
`contractFieldMissing` under `ARGUMENT_MISSING`, `contractFieldUndeclared` under
`ARGUMENT_UNKNOWN` with the fields the contract names under `data.accepts`, since the name the
caller sent is not repeated, and `contractFieldMistyped` and `contractValueUnenumerated` under
`ARGUMENT_INVALID`. `returnPartMissing` under `ARGUMENT_MISSING` and `returnOutcomeUndeclared`
under `ARGUMENT_INVALID` for the return of a closing; `referenceAbsent` under `ARGUMENT_INVALID`
for ending a reference the instance does not carry; and `invalidInstanceAddress` under
`ADDRESS_MALFORMED` for an address outside the form `dispatch://<scope>/<selector>/<number>`.
`VALUE_UNDECLARED` stays a code this service does not carry: a value of the version's vocabulary
outside it is `ARGUMENT_INVALID`, as `SharedCodeTableTest` records.

## The amendment of 2026-11-24, second: the draft and the commission (REA-0010 S5, fourth order)

From REA-0010 S5, its catalogues "Calls that are not transitions" and "Transitions of a task",
D16, D24, D29 and D30 as revised on 2026-11-24 (platform-specs `0cdc111`), DEC-0014, DEC-0015,
C7.7 and C10.4, and the operator's answers of 2026-11-24 to the questions of this order: `create`,
`update`, `delete` and `send` join the six calls, each under `dispatch.task.commission`. `create`
is the plain POST on the collection, with and without `parent`; `update` the PATCH and `delete`
the DELETE on the address of a task; `send` a custom method on it. Eight messages join the table,
each written with this surface and the service's proposal; no code joins the catalogue, each is
raised under a code the table names. `invalidApparatus`, `invalidClear`, `invalidClearAndValue`
and `invalidOnlyWithoutParent`, under `ARGUMENT_INVALID`, for a role outside the form of D16, a
path in `clear` that is none of the fields a draft may empty (C7.7), a field both cleared and
given, and a trigger or references beside a parent. `activityMissing`, under `ARGUMENT_MISSING`,
for a task that names no activity in a version that declares several; `activityUndeclared` and
`concernsUnrelated`, under `ARGUMENT_INVALID`, for an activity the version does not declare and a
task concerned that is no other task of the same instance; each names the field under
`data.offenders` and never the value. `draftIncomplete`, under `TRANSITION_REFUSED`, for the send
of a draft that names no activity, with the state and the calls open, the update among them. A
call on a task outside draft is refused with the messages of the state that stand already, and a
stale token of a draft with `conflictTokenStale`, which carries the task as it stands (DEC-0041).
A repeat under a spent key with other arguments, or after the draft was deleted, is
`idempotencyKeyReused`.

## The amendment of 2026-11-27: the holding of a task (REA-0010 S5, fifth order)

From REA-0010 S5, its catalogue "Transitions of a task" and the parameters of the wave, TAR-0004
sections 2.5, 2.8 and 4, DEC-0041 C1, the data model A.5, ADR-0002 and C10.4, C10.5, C11.1 and
C11.2: `claim`, `renew`, `release` and `defer` join the ten calls, each under
`dispatch.task.execute`, each a custom method on a task. Their descriptions in the bundle are
those of section 3.1 here. Their answers are those of section 4: `fields` with the state and its
attributes, `hold_reason` and `not_before`, and for the holder `lease_expires_at`, and the receipt
beside them in the answer of a claim. No code and no message joins the catalogue; each refusal is
raised under a code and a message the table names: `holderOther`, `holderNobody`,
`holderLapsed`, `receiptWrong`, `deferralPending`, `claimDurationInvalid`, `invalidLeaseEnd`,
`invalidInstant` and `invalidInstantRange`. One message changes: `deferralPending` named the read
of a task, which the service does not offer before T10, as the call that shows the instant; it
now says that the task is deferred until an instant that has not come, and names no call but the
refused one.

## The amendment of 2026-11-29: interrupting and closing a task (REA-0010 S5, sixth order)

From REA-0010 S5, its catalogues "Transitions of a task" and "Acts on an instance", D27, D29 and
D32, the data model A.5, "Lapses" and A.11, TAR-0004 sections 2.5, 2.8 and 4, DEC-0041 C1 and
ADR-0053/C10: `hold`, `resume`, `fail`, `reject` and `withdraw` join the fourteen calls, the first
four under `dispatch.task.execute`, `withdraw` under `dispatch.task.withdraw`, each a custom method
on a task, and each carrying the conflict token (DEC-0041 C1 excepts `claim` and `release` alone).
The closing of an instance, bound in T3 as `withdraw`, is renamed `instance_withdraw` (D32); the
act it writes in the trail stays `withdraw`, and the task keeps `withdraw`. Section 3.1 changes in
two descriptions, and the bundle carries the five as section 3.1 now states them. `dispatch_fail`
loses the sentence on a bracket root with unfinished children, and `dispatch_withdraw` the two on
it and its confirmation: the new model has no bracket root and a task no children, so neither call
takes a confirmation. `dispatch_withdraw` no longer says "Call as the commissioner": the call checks
the one permission it declares and nothing else about its caller (ADR-0053/C10), and the
description names that permission and the token instead, and that a parked task leaves its hold
this way (TAR-0004 2.5). No code and no message joins the catalogue; each refusal of the five is
raised under a code and a message the table names: `holderOther`, `holderNobody`, `holderLapsed`,
`receiptWrong`, the messages of the state, `conflictTokenMissing`, `conflictTokenStale`,
`claimDurationInvalid` and `invalidLeaseEnd`. The step of `next` that names the closing of an
instance is `instanceWithdraw` in the bundle, formerly `withdrawInstance`.

## The amendment of 2026-12-01: asking a bundle of questions (REA-0010 S5, seventh order)

From REA-0010 D25, D26, D34 and D35 (platform-specs `100a65b`), the concept of process
interaction section 4a, the data model A.5, and C5.4 and C4.7 of the service contract as amended
with D35: `ask` joins the nineteen calls under `dispatch.task.execute`, a custom method on a task,
the holder's, with its receipt and the conflict token. Its description in section 3.1 changes to the
bundle: one to eight questions in place of one, the conflict token named, and two sentences gone
-- the commissioner as the one who answers, since the routing of a question comes with the rules of
the next wave, and the read of part "thread", which `dispatch_read_text` offers from a later
order on. The members of a question and of an option are declared under `items` of the argument
`questions` (D35); their values `none`, `one`, `many`, `allowed` and `not_allowed` stand as
declared values, each with its description. No code joins the catalogue. Seven messages join the
table under `ARGUMENT_INVALID`, each written with this surface and the service's proposal:
`invalidQuestions` and `invalidOptions` for a list of questions or options outside its bounds,
`invalidIdentifier` for an identifier outside the form of D34, `invalidQuestionText` and
`invalidOptionLabel` for a text or a label outside its length, counted in code points,
`invalidSelectionNone` for options or a `free_text` other than `allowed` on a question answered in
free text alone, and `invalidRepeated` for an identifier or a label that repeats within its list.
Every other departure of a bundle is raised under a message the table names: `argumentMissing`,
`argumentUnknownUnderFields`, `invalidString`, `invalidOneOf`, `invalidBoolean` and
`invalidObject`, each naming the path of the part, such as
`fields.questions[2].options[0].label`.

## The amendment of 2026-12-01, second: answering a bundle (REA-0010 S5, eighth order)

From REA-0010 D25, D26, D36 and D37 as the tracker recorded them on 2026-12-01, the concept of
process interaction section 4a with its addendum "Wire form of the answer", the data model A.5
and A.11, and C5.4 and C4.7 of the service contract: `answer` joins the twenty calls under
`dispatch.task.decide`, a custom method on a task, with the conflict token and no receipt, since it
is no holder's call. Its description in section 3.1 changes to the bundle: an answer is
`answered`, with an entry per question naming its options by their identifiers or giving text, or
`declined`; and two parts are gone -- "Call as the commissioner", since the routing of a question
comes with the rules of the next wave, and the read of part "thread", which `dispatch_read_text`
offers from a later order on. The members of an entry, `question`, `options` and `text`, are
declared under `items` of the argument `answers` (D35); `outcome` declares its values `answered`
and `declined`, each with its description. No code joins the catalogue: an option the question
does not offer and a text it does not admit are `OPTION_UNOFFERED` under `optionUnoffered` and
`freeTextUnoffered`, which the table names already. Seven messages join the table, each written
with this surface and the service's proposal, where none of the messages the table names states
the rule: under `ARGUMENT_INVALID` `invalidAnswers` for a list of more than eight entries or one
that is no list, `invalidAnswerText` for an empty text, `invalidAnswersDeclined` for entries
beside `declined`, `invalidQuestionUnasked` for an identifier no question of the youngest bundle
carries, `invalidAnswerRepeated` for a question or an option named twice -- `invalidRepeated`
states the rule of a bundle, not of its answer -- and `invalidAnswerOptions` for a number of
options the selection does not take; and under `ARGUMENT_MISSING` `argumentMissingRequired` for a
required question without an entry, which names the question by its place in the bundle, as the
path its ask sent it under, and never by its identifier. Every other departure of an answer is
raised under a message the table names: `argumentMissing`, `argumentUnknownUnderFields`,
`invalidString`, `invalidOneOf`, `invalidListOfStrings` and `invalidObject`, each naming the path
of the part, such as `fields.answers[1].options[0]`.

## The amendment of 2026-12-01, third: delivery, rework and acceptance (REA-0010 S5, ninth order)

From REA-0010 D9, D13, D18, D27, D35 and D38 as the tracker recorded them on 2026-12-01
(platform-specs `4ec02ba`), the data model A.5 "Delivery and return" and "Holding" and A.11,
TAR-0004 2.4, REQ-0034 as amended 2026-11-17, and C5.4 and C4.7 of the service contract:
`deliver` joins under `dispatch.task.execute`, the holder's, with its receipt and the conflict
token, and `rework` and `accept` under `dispatch.task.confirm`, with the conflict token and no
receipt; each a custom method on a task. Twenty-four calls are declared. The three descriptions in
section 3.1 change: `dispatch_deliver` names the parts of the return -- text, verdict, outcome label
with its translation basis, the status of each criterion, field values and free fields -- in place
of "its text and your metadata", and the conflict token; `dispatch_rework` and `dispatch_accept`
name the permission to confirm in place of "Call as the commissioner", since the call checks the
one permission it declares and nothing else about its caller (ADR-0053/C10); neither points to
`dispatch_read_text` part "return", which a later order offers; `dispatch_accept` no longer says
that acceptance is the act of an identity other than the one that delivered (D13), names no
confirmation of a bracket root, and says that the hold ends and the values of the answer come
into force for the instance (D18, D27). Section 1 states D13 in place of the stamp
`self_accepted`, which section 4 no longer lists among the attributes of an answer; the steps of
`next` for `dispatch_deliver` and `dispatch_accept` in section 4 change with the bundle. The
members of a report on a criterion, `criterion`, `status` and `evidence`, are declared under
`items` of the argument `criteria` (D35); `status` declares `met`, `not_met` and `not_applicable`,
and `verdict` `green`, `red` and `question`, each value with its description. No code joins the
catalogue and no code of the refusals is new. Ten messages join the table, each written with this
surface and the service's proposal, where none of the messages the table names states the rule:
under `ARGUMENT_INVALID` `returnBasisUnlabelled` for a translation basis without an outcome label,
raised by `deliver`, `conclude` and `instance_withdraw` alike (D38), `deliveryOutcomeUndeclared`
for a label outside the labels of the task's activity, `invalidCriteria` for reports that are no
list, `invalidCriterionUnknown` for an identifier no criterion of the commission in force carries,
`invalidCriterionRepeated` for a criterion reported twice and `invalidTextEmpty` for a text, a
basis or an evidence without a character; under `ARGUMENT_MISSING` `deliveryPartMissing` for a
verdict, a label or a basis the activity requires, `resultFieldMissing` for a field the result
contract requires and `criterionUnreported` for a criterion of the commission without a report
where the activity requires criteria, which names the criterion by its place in the commission, as
the path its draft sent it under, and never by its identifier; and under `ARGUMENT_UNKNOWN`
`resultFieldUndeclared` for a field the result contract does not name. `returnPartMissing`,
`returnOutcomeUndeclared`, `contractFieldMissing` and `contractFieldUndeclared` name the version
and the start contract, and stay the messages of `start`, `conclude` and `instance_withdraw`. Every
other departure of a delivery is raised under a message the table names: `argumentMissing`,
`argumentUnknownUnderFields`, `invalidString`, `invalidOneOf`, `invalidObject`,
`contractFieldMistyped` and `contractValueUnenumerated`, each naming the path of the part, such as
`fields.criteria[1].status` or `fields.values.amount`.

## The amendment of 2026-12-01, fourth: the five reads (REA-0010 S5, tenth order)

From REA-0010 D39 as the tracker recorded it on 2026-12-01 (platform-specs `9c7e683f`), with D13,
D15, D17, D18 and D19, TAR-0004 2.9, ADR-0049 and C6.1 and C6.5 of the service contract: `read`
under `dispatch.instance.read`, `read_text` under `dispatch.instance.read-text`, `read_own_text`
under `dispatch.instance.read-text-own`, `read_free_fields` under
`dispatch.instance.read-free-fields` and `read_trace` under `dispatch.instance.read` join the
twenty-four calls; twenty-nine calls are declared. Section 3.2 states the descriptions of
`dispatch_read` and `dispatch_read_text` adapted to D39 -- a task or an instance, no metadata, five
parts with `input`, and `dispatch_read_own_text` for the holder and the commissioner -- and adds
those of `dispatch_read_own_text`, `dispatch_read_free_fields` and `dispatch_read_trace`, each
written with this surface and the service's proposal. Section 3.1 changes in the description of
`dispatch_claim` alone: the commission comes from `dispatch_read_own_text`, or `dispatch_read_text`
where the caller reads every text. Section 4 states the answers of the reads as D39 fixes
them -- no `identity`, no metadata, no actor and no mark of self-acceptance in the head -- and the
first entry of `next` after a claim with the name of the read the holder's permission admits, the
sentence word for word; the read of the part `return` stands before `dispatch_rework` and
`dispatch_accept` for whoever may confirm the task. The descriptions of `dispatch_query`,
`dispatch_annotate`, `dispatch_relate` and `dispatch_unrelate` stay as they are, for the order
that offers them. No code joins the catalogue. Four messages join the table, each written with
this surface and the service's proposal, where none of the messages the table names states the
rule: under `ADDRESS_MALFORMED` `invalidObjectAddress` for an address of `read`, `read_text` or
`read_free_fields` in neither form; under `ARGUMENT_INVALID` `invalidAddressOfATask` for the
address of a task where `read_trace` reads an instance, `invalidAddressOfAnInstance` for the
address of an instance where `read_own_text` reads a task, and `invalidPartOfAnInstance` for a part
an instance does not carry. Every other refusal of the reads is raised under a message the table
names: `argumentMissing`, `argumentUnknown`, `invalidString`, `invalidOneOf`, `invalidAddress`,
`invalidInstanceAddress`, `textHolderOther`, `textHolderNobody`, `textHolderLapsed`,
`pageSizeRejected`, `cursorMalformed`, `cursorForeign` and `sortUndeclared`.

## The amendment of 2026-12-02: the listing, the addendum, the curation and the tags (REA-0010 S5, eleventh order)

From REA-0010 D40, D41 and D42 (platform-specs `727ab312`), with D17, D18 and D37, ADR-0049 and C6.5,
C7.8 and C8.7 of the service contract, and the operator's answers of 2026-12-02 to the questions of
this order: `query` under `dispatch.instance.read`, `annotate`, `relate` and `unrelate` under
`dispatch.task.commission`, and `tag_attach` and `tag_detach` under `dispatch.task.tag` join the
twenty-nine calls; thirty-five calls are declared. `query` is the plain GET on a collection, and
`read_definition` moves to its colon verb, `GET /api/{scope}/{selector}:read_definition`, under the
effect class `COLLECTION_READ_CALL` (D41). Sections 3.2 and 3.2a state the six descriptions as the
bundle holds them, each written with this surface and the service's proposal: `dispatch_query`
lists tasks or, with `object` `instance`, instances, with the filters of D40 and D42 and the sort
`fields.<name>` for instances; `dispatch_annotate` names the commissioner who sent the commission in
force and the three parts an addendum supplements; `dispatch_relate` and `dispatch_unrelate` name the
permission and the one curation a task carries; the tag calls take effect from the first send on, a
draft takes none, and answer lean. Section 4 states the answers: `tags` and `curated_in` in the
head of `read`, `curated_in` only where the caller sees the target's scope (C6.5), and the entries
of a listing in the lean head of a call, a task with `tags`, an instance with its `title`, without
text, free field or curation; the sort by a field takes the address as its second key and lists the
instances without a value last. No code joins the catalogue. Six messages join the table, each
written with this surface and the service's proposal, where none of the messages the table names
states the rule: under `ARGUMENT_INVALID` `invalidObjectFilter` for a filter of the other object,
`invalidReferencePair` for `reference` without `reference_kind` or the reverse, `invalidFieldValue`
for a value under `fields` the field cannot take, and `invalidPartMember` for a criterion beside the
part `answer` or a question beside the part `dispatch`; under `ARGUMENT_UNKNOWN`
`filterFieldUndeclared`, which names the declared fields under `data.accepts` and never the name sent
(C7.8); and under `SORT_UNDECLARED` `sortUndeclaredOfAListing`. One message changes:
`invalidApparatusPattern` states the form of D16 with `*` as the only wildcard, since the comparison
escapes every other character. An addendum by another identity than the commissioner is
`ROLE_INSUFFICIENT`, a target the task does not carry `ARGUMENT_INVALID` under
`invalidAddendumTarget`, and an addendum to the commission of a delivered task `TRANSITION_REFUSED`
naming `dispatch_rework`, as the amendment of 2026-10-16, fourth, has it.

## The amendment of 2026-12-03: `recall` leaves, and the messages no call raises (REA-0010 S5, twelfth order)

From REA-0010 step 5 (platform-specs `f6ca9280`), with D13, D15 and D38: `recall` leaves the verb
surface with this step and returns as an intervention of a web surface in a later wave; the state
`recalled` stays in the store and no call of this wave reaches it. Section 3.1 drops
`dispatch_recall`, and `dispatch_send` no longer says that a sent task comes back to draft up to
its first take-up: from the send on its text stays as sent. `dispatch_update` names free fields in
place of metadata (D15) and no longer points to a recall. Section 5 no longer names the recall on an
open task in the refusal of an addendum outside the work, nor a refusal of a recall of its own; the
source citing DEC-0014 and REQ-0035 no longer lists the recall up to the first take-up. The copy
still names neither a self-acceptance (D13) nor `metadata` (D15, D38) as offered.

Twenty-seven messages leave the table, because no call of the thirty-five raises them: the three of
the recall (`contentFrozen`, `bracketOccupied`, `addendumBeforeTakeUp`); `roleOtherThanTheDeliverer`
(D13) and `invalidMetadata` (D15, D38); the role messages `roleCommissioner`, `roleExecutor`,
`roleHolder` and `roleCapacity`, since a call checks one permission and the one role refusal left is
`roleAuthor` for an addendum by another identity (D40); `childrenUnfinished` and
`childrenConfirmationStale` of the bracket root, whose code `CHILDREN_UNFINISHED` the instance raises
under `tasksUnfinished` and `tasksConfirmationStale`; `argumentMissingOptions`,
`argumentMissingAnswer` and `argumentMissingChange`, since no call refuses a missing combination --
an `update` without a change is answered, not refused -- so the message is removed rather than
reworded; `invalidWholeNumber`, `invalidParentNotARoot`, `invalidValueFilter`,
`invalidAnswerOneOfTwo` and `valueInvalid`; and the eight `route...` messages of the old routes.
No code leaves the catalogue and no remedy changes. `ROOT_UNSENT`, `ROOT_CLOSED`, `CHILDREN_PRESENT`,
`SELECTOR_UNDECLARED` and `SELECTOR_WITHDRAWN` are raised by no call either and keep their one
message each, since a code stays declared with a message until the contract changes its set.

## The amendment of 2026-12-03, second: the thirty-five calls and nothing more (REA-0010 S5, thirteenth order)

From REA-0010 step 5 (platform-specs `4971f0e4`) and its catalogue of thirty-five calls. The title
counts thirty-five calls in place of twenty-seven. The copy now describes every call of the
catalogue: section 3.3 adds `dispatch_read_definition`, `dispatch_start`, `dispatch_conclude`,
`dispatch_instance_withdraw`, `dispatch_reference_attach` and `dispatch_reference_detach`, which
the service had offered since the second and third orders of the step without a description here.
The copy says its texts are the texts of the bundles, and it now quotes them word for word: the
descriptions of `dispatch_send`, `dispatch_create`, `dispatch_update` and `dispatch_delete` had
drifted from `tool.properties` and are replaced by the bundle's text, unchanged.

The prose of the old kernel's bracket rule leaves: section 1 describes instances and their tasks,
numbered from `1`, in place of brackets with a root at `0`, and names no technical address, since
no call takes or answers one; section 2 names the confirmation of a closing of an instance in place
of one of a bracket root; section 5 names the unfinished tasks of an instance under
`CHILDREN_UNFINISHED` and states that `ROOT_UNSENT`, `ROOT_CLOSED`, `CHILDREN_PRESENT`,
`SELECTOR_UNDECLARED` and `SELECTOR_WITHDRAWN` are raised by no call. Their remedies and messages
stay in the tables word for word, as the bundles hold them, since a code stays declared until the
contract changes its set. Section 6 no longer says that the declaration names a role per call or
the sentence of a step: it names neither, and the permission each call checks is the catalogue's.
No code, no remedy, no message and no description of the service changes.

The two counter-probes beside this copy are rewritten for the same thirty-five calls in the same
order: `contract/DeclarationTranscript.java` no longer transcribes the router's definitions of the
old kernel but the catalogue of REA-0010, this copy's sections 4 to 6 and the decisions that fix
each argument, and names in a written list, with its reason, each code no call raises;
`contract/TargetSurface.java` names per call the arguments of the catalogue and its decisions,
`free_fields` (D15) and no `metadata` on `create`, `update` and `deliver`. Neither reads the
service.

## The amendment of 2026-12-03, third: the code table in force (REA-0010 D45)

From REA-0010 D45 (platform-specs `8d3f0928`). `shared-code-table.md` is replaced by the table of
C8.7 as `code-conventions/service-contract.md` holds it at that commit, word for word: the rule on
`attempted` with its closing sentence, the codes, the two rules below the table, and the members of
`data`. The rows `CONFLICT_TOKEN_STALE` (with `state`, `next` and `waiting_for` as the caller's own
`read` answers them), `ROLE_INSUFFICIENT`, `SCOPE_READ_ONLY`, `IDEMPOTENCY_KEY_REUSED`,
`SCOPE_LOCKED`, `ADDRESS_OCCUPIED` (in place of `ALREADY_EXISTS`), `PROCESS_RULE_VIOLATED` and
`ACTOR_DELEGATED` are the contract's as of that commit. Section 5 of this copy states the two
refusals as the service now answers them: a stale token with the object as the caller's read
answers it, and a call whose permission the caller lacks with the calls open to the caller on the
object it names.

## The amendment of 2026-12-03, fourth: the appendices of a task (REA-0010 D46)

From REA-0010 D46 (platform-specs `d83506e4`), which adds `appendix_attach` and `read_appendices`
to the catalogue. The title counts thirty-seven calls in place of thirty-five. A section 3.2b
describes the two calls, each with its description word for word as `tool.properties` holds it,
and the prose before them states what D46 fixes: an appendix in `open`, `active`, `on_hold` and
`delivered`, by the commissioner of the commission in force or the holder, no conflict token, an
optional idempotency key, the permission `dispatch.task.appendix-attach` for the one and
`dispatch.instance.read-text` for the other. Section 4 names the answer member `ordinal` of
`dispatch_appendix_attach`, the member `appendices` of `dispatch_read` of a task and the page of
`dispatch_read_appendices`, and the sentence on where text comes from names that read beside the
two reads of text. Section 5 adds two messages, `roleAppender` under `ROLE_INSUFFICIENT` for a
caller that is neither the commissioner nor the holder, and `invalidTitle` under `ARGUMENT_INVALID`
for a title outside 1 to 200 characters, since no message of the table states either condition; no
code changes. The descriptions, the two member names and the two messages are the service's
proposal, as D46 leaves their wording to it.

The counter-probes beside this copy name the two calls as well: `contract/DeclarationTranscript.java`
with their effect classes, answer shapes `APPENDED` and `APPENDICES`, refusals and arguments, and
`contract/TargetSurface.java` with their arguments. Neither reads the service.

## The amendment of 2026-12-04: the field type ref and the due date of a task (REA-0010 D47)

From REA-0010 S10, D44 and D47 (platform-specs `4803d682`), the first two of the three additions S10
names; the status `not_assessed` of a criterion is not part of this amendment, since the return of a
closing carries no criteria yet. No call joins the catalogue, and the title keeps thirty-seven calls.
Section 3.2 quotes the descriptions of `dispatch_read` and `dispatch_query` word for word as
`tool.properties` now holds them: the read of a task names its due date, and the listing names its
two new filters. Section 4 names the answer member `due_date` of the read of a task and of the entry
of a task in a listing, the filters `due_until` and `overdue`, and the form of a value of the field
type `ref`. Section 5 adds `fields.due_date` to the paths `invalidClear` names, and one message,
`invalidDate` under `ARGUMENT_INVALID`, for a due date or a `due_until` that is no calendar day; no
code changes. The descriptions, the member name and the message are the service's proposal, as D47
leaves their wording to it.

The counter-probes beside this copy name the arguments as well: `contract/DeclarationTranscript.java`
with `due_date` under `fields` of `create` and `update`, `due_until` and `overdue` at the top of
`query`, and `true` as the one value of `overdue`; `contract/TargetSurface.java` with the same
arguments. Neither reads the service.

## The amendment of 2026-12-11: the versions of the type of a selector (REA-0026 S4)

From REA-0026 step S4 with D6, D7, D17 and D27 to D29, as the order of 2026-12-11 carries them
word for word. `dispatch_define` and `dispatch_activate` join the catalogue, and the title counts
thirty-nine calls in place of thirty-seven. A section 3.4 describes the two calls, each with its
description word for word as `tool.properties` holds it, and the prose before it states what D28
and D29 fix: custom methods on the collection, the permission `dispatch.schema.manage`, the answer
of the read of a definition, the members of `define` and the mark `many`, and the two refusals of
`activate`. Section 3.3 quotes the description of `dispatch_read_definition` word for word as it
now reads: a version by its number or the one in force, each field with its mark `many`; and its
prose names the draft `define` writes beside the seed. Section 5 adds ten messages, no code: eight
under `ARGUMENT_INVALID` for the check of a version against the community part of the catalogue
(an unknown type, a choice without an enumeration, an enumeration on another type or one the
version does not declare, a contract naming an undeclared field, a name given twice, a name
outside the grammar of the store, a value of an enumeration of a length the store refuses),
`versionActivated` under `TRANSITION_REFUSED` for a version that is or was in force, and
`rolePerson` under `ROLE_INSUFFICIENT` for an identity the token does not name human. The
descriptions and the messages are the service's proposal, as D28 and D29 leave their wording to it.

The counter-probes beside this copy name the two calls as well: `contract/DeclarationTranscript.java`
with their effect class, answer shape, refusals and arguments, the members of the elements of
`define` among them, and `contract/TargetSurface.java` with their arguments. Neither reads the
service.

## The amendment of 2026-12-12: a filter by membership, and no sort by a list (REA-0026 S5)

From REA-0026 step S5 with D30 to D32, as the order of 2026-12-12 carries them word for word.
The filter `fields` of `query` keeps its form; for a field a version marks many it asks whether
the list in force contains the value, and `secret_ref` is a type a filter takes (D31). No code,
no argument and no permission changes (D30). Section 5 adds one message, no code:
`sortUndeclaredOfAList` under `SORT_UNDECLARED`, for a sort by a field a version of the selector
marks many, which names `sort` and the field as `fields.<name>` in `data.offenders` and no value
(D32). The message is the service's proposal, as D32 leaves its wording to it.

## The amendment of 2026-12-14: the seam at the definition (REA-0027 S2a)

From REA-0027 step S2 in its first part, S2a, with D7 and D22 (platform-specs `cf16c48`), as the
order of 2026-12-14 carries them word for word. An entry of `fields.schema` of `define` carries
the optional member `parent`, the position of its parent in the same list, and the read of a
definition answers it on a member (D22). The type of a field is no longer held by the form check:
the type check of the definition decides it, with the parent and the members a build adds (D7), so
`invalidFieldType` leaves the table and `invalidParentPosition` joins it, under `ARGUMENT_INVALID`,
for a parent that is no earlier position. The first refusal of the type check of the definition
is raised under its contract refusal code and worded by one of four messages of `define`, each
naming the entry by its path, `fields.schema[<i>]` or `fields.activities[<i>]`, in
`data.offenders`, never by a name: `definitionEntryMissing` under `ARGUMENT_MISSING`,
`definitionEntryUndeclared` under `ARGUMENT_UNKNOWN`, `definitionEntryMistyped` and
`definitionEntryUnenumerated` under `ARGUMENT_INVALID`. The description of `parent` and the
messages are the service's proposal, as D22 leaves their wording to it.

## The amendment of 2026-12-15: two permission refusals without the name of the call

From C8.7 and C14.4 of the service contract (platform-specs `code-conventions/service-contract.md`)
as the conformance kit measures them: a permission refusal answered with and without
`Kumbuka-Surface: assistant` differs in `data.attempted` alone. The messages `rolePermission`
under `ROLE_INSUFFICIENT` and `scopeReadOnly` under `SCOPE_READ_ONLY` no longer name the call,
which `data.attempted` names in the vocabulary of the surface; their wording is otherwise kept.
`SCOPE_READ_ONLY` now also answers a caller whose permissions of the service are read permissions
only and who makes a call that declares another (C8.7), with the same message.

## The amendment of 2026-12-15, second: a write at the address of a collection

From the row "write to an address without identifier" of C8.7 of the service contract
(platform-specs `code-conventions/service-contract.md`), as the shared code table of the
conformance kit kumbuka-guards 0.1.5 binds it for every service: `ADDRESS_TRUNCATED` 405 with
`data.accepts`. A `PATCH` or a `DELETE` sent to the address of a collection, which the address
of a task or an instance takes, is refused with it instead of `VERB_NOT_CARRIED`; a method no
address takes stays `VERB_NOT_CARRIED`. Every write declares the code. The message
`addressTruncated` and the remedy are the service's proposal.

## The amendment of 2026-12-22: a take-up a build refuses (REA-0029 D12)

From REA-0029 D12 part (2) (platform-specs, accepted), as the order of 2026-12-22 carries it: a
claim the replaceable part that admits a take-up refuses is refused `ROLE_INSUFFICIENT` with a
message of the service that says this caller may not take the task up and names no rule; the
reason the part gave never reaches the answer. A claim it hides is `NOT_FOUND` as an absent task.
Section 5 adds one message, no code: `roleTakeUp` under `ROLE_INSUFFICIENT`, `data` naming the
call alone. The message is the service's proposal, as D12 leaves its wording to it. No call, no
argument and no permission changes.

## The second amendment of 2026-12-22: a listing by a field a build does not admit (REA-0027 D26)

From REA-0027 D26 (platform-specs, accepted), step S4, as the order of 2026-12-22 carries it:
before a listing reads a row, the service asks the read filter once for every control field the
call names under `fields` or in `sort` whether this caller may list by it. A field it does not
admit is refused `ROLE_INSUFFICIENT` with the argument and without a value. Section 5 adds one
message, no code: `roleListing` under `ROLE_INSUFFICIENT`, `data.offenders` naming the field by
its path as the other refusals of `query` at the same place do (`fields.<name>`, for the sort
`sort` and `fields.<name>`). The declaration of `query` named `ROLE_INSUFFICIENT` before, as
every call's does, so no declaration changes. The message is the service's proposal. No call, no
argument and no permission changes.

## The amendment of 2026-12-24: the listing of the time types (REA-0026 S9)

From REA-0026 step S9 with D31 and DEC-0060/C9, C13, as the order of 2026-12-24 carries them:
`dispatch_query` of instances compares a value of the types `datetime`, `time` and `duration`
under `fields`, by the value a string in a form of a start names, and sorts by a single field of
these types. Section 3 names the three types among the types `sort` takes and says how `fields`
reads a value of them; section 5 names them in the three messages that list the types a listing
compares or sorts by, `filterFieldUnprojected`, `sortUndeclaredOfAListing` and
`sortUndeclaredOfAList`. No code, no call, no argument and no permission changes; the wording is
the service's proposal.

## The amendment of 2026-12-28: a call a build adds, refused with a reason (REA-0029 D19 (2))

From REA-0029 D19 (2) (platform-specs, decided 2026-12-28), step S4a-3, as the order of
2026-12-28 carries it: a call a build adds to an instance may be refused by the build with a
reason of its own, 1 to 500 characters without a control character. Section 5 adds one message,
no code: `roleAddedCall` under `ROLE_INSUFFICIENT`, naming the call and the reason, with the calls
open to the caller on the instance in `data.next`. The declaration of every added call named
`ROLE_INSUFFICIENT` before, so no declaration of a call changes. The message is the service's
proposal. No call, no argument and no permission changes.

# Where `canonical-forms.md` came from

`canonical-forms.md` is the shared table of canonical forms of REA-0026 D23
(DEC-0060/C6), copied verbatim as test data on 2026-12-11, with the reading of
the table that comes with it. It is the expectation of
`CanonicalFormTest` and of `CanonicalFormLibraryTest`, which read it row by row
through `CanonicalFormTable`; the conformance probe of each
service carries its own copy (REA-0026 D8), and none of them shares code.

Rows 27 to 37, the time types `datetime`, `time` and `duration`, were appended
as test data on 2026-12-24 from

    Kumbuka-ai/platform-specs @ 9333eceeb1c3b7c6cd8b306c3bd2865753bdb8c8

REA-0026 annex A5, rows 27 to 37, when the service began to take the three
types (REA-0026 S8, D30; DEC-0060/C6, C13). Every cell is copied as the annex
writes it, but the column many, which the annex writes `no` and `yes` and this
copy `nein` and `ja`, as its rows 1 to 26 do. Nothing else of the table changed.
