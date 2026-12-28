---
type: contract-copy
title: "The dispatch service's verb surface: thirty-nine calls, two sizes of answer, refusals that explain themselves"
written: 2026-10-06
amended: 2026-12-28
sources:
  - "platform-specs aa42521, docs/architecture/targets/TAR-0004-the-dispatch-service-carries-commissioned-work-from-issue-to-acceptance.md, sections 3, 5, 6, 7"
  - "platform-specs aa42521, docs/concepts/concept-dispatch-store-kernel-and-surface.md, section 3"
  - "the platform's pagination frame for every primary object, ratified by the operator 2026-10-11 (the substance of ADR-0049, not yet written): page_size, after, sort, direction, next_cursor, and the refusals PAGE_SIZE_REJECTED, CURSOR_MALFORMED, CURSOR_FOREIGN, SORT_UNDECLARED"
  - "platform-specs PR #9, docs/architecture/decisions/DEC-0043, rules R17 to R21, ratified 2026-10-15; DEC-0042 as ratified the same day (accepts in place of an unknown name)"
  - "platform-specs PR #9, docs/concepts/concept-dispatch-store-kernel-and-surface.md, section 3.5: the first entry of next after a claim"
  - "platform-specs 0f3978e, code-conventions/service-contract.md: CLAIM_ABSENT, TRANSITION_REFUSED, ROLE_INSUFFICIENT, SCOPE_READ_ONLY as a row of the table, HEADER_INVALID, rules C14.4 and C14.5, the members of data"
  - "platform-specs ff0a4ba, code-conventions/service-contract.md, contract round 2: the names declaration and whoami reserved (C3.2), data.children as complete addresses, accepts as DEC-0042 now has it"
  - "the operator's addendum of 2026-10-16 to this service: CHILDREN_UNFINISHED and OPTION_UNOFFERED, codes of this service"
  - "platform-specs ff0a4ba, TAR-0004 sections 2 and 3 and concept section 2.5: the bracket rule (ROOT_UNSENT, ROOT_CLOSED, CHILDREN_PRESENT) and no addendum to the commission of a delivered task"
  - "platform-specs 37f4d6e, code-conventions/service-contract.md, contract round 3: attempted as a rule, the framework's 404 and 405 in the envelope (C3.3, C8.3), no transport location in offenders"
  - "platform-specs 4978ca9, TAR-0004 sections 2 and 3, DEC-0014, REQ-0035: an addendum only to a task whose work runs, take-up by claim naming the task and claim_next retiring"
  - "the commission of sprint/210 (tag system v1), 2026-11-10: tag_attach and tag_detach, the field tags, the filter tag, the platform contract platform.tag_access; the wording of the two calls and of the three refusal messages of a tag is the service's proposal"
  - "REA-0010 S2 as of 2026-11-12 (platform-specs, ratified): claim_next leaves the surface, with its description, its argument apparatus and the message of an unbounded pattern"
  - "REA-0010 D39 as the tracker recorded it on 2026-12-01 (platform-specs 9c7e683f): the five reads read, read_text, read_own_text, read_free_fields and read_trace, their arguments and answers, and the first entry of next after a claim"
  - "REA-0010 step 5 (platform-specs f6ca9280), with D13, D15 and D38: recall leaves the surface, and the messages no call raises leave the table"
  - "REA-0010 step 5 (platform-specs 4971f0e4), the catalogue of thirty-five calls: the copy describes them all and nothing more, the bracket rule of the old kernel leaves the prose, and the descriptions stand as the bundle holds them"
  - "REA-0010 D46 (platform-specs d83506e4), the appendices of a task: appendix_attach and read_appendices join the catalogue, thirty-seven calls; their descriptions, the answer member ordinal, the member appendices of the read of a task, and the messages roleAppender and invalidTitle are the service's proposal"
  - "REA-0010 S10 and D47 (platform-specs 4803d682), the field type ref and the due date of a task: due_date under fields of create and update and in the answers of read and query, the filters due_until and overdue of query, fields.due_date in clear; the descriptions and the message invalidDate are the service's proposal"
  - "REA-0026 S4 with D6, D7, D17 and D27 to D29 as the order of 2026-12-11 carries them: define and activate join the catalogue, thirty-nine calls, under the permission dispatch.schema.manage; read_definition answers many on every entry of its schema and reads the version in force by its marks; the descriptions, the messages invalidFieldType, invalidEnumerationMissing, invalidEnumerationOnType, invalidEnumerationUndeclared, invalidFieldUndeclared, invalidNameRepeated, invalidNameForm, invalidEnumerationValue, versionActivated and rolePerson are the service's proposal"
  - "REA-0027 step S2a with D7 and D22 (platform-specs cf16c48) as the order of 2026-12-14 carries them: define carries parent at an entry of its schema; the type of a field is the type check's, so invalidFieldType leaves the table and invalidParentPosition joins it; the refusals of the type check of the definition are worded by definitionEntryMissing, definitionEntryUndeclared, definitionEntryMistyped and definitionEntryUnenumerated, each naming the entry by its position; the description of parent and the messages are the service's proposal"
  - "REA-0027 step S2b with D24 (platform-specs b5a217e): query compares only the types the core projects; a filter under a field every version declares with another type is refused at the field with the message filterFieldUnprojected, and a member of a record is no field a listing names"
  - "code-conventions/service-contract.md C8.7 (platform-specs), the row of a write to an address without identifier, as the shared code table of the conformance kit kumbuka-guards 0.1.5 binds it for every service: ADDRESS_TRUNCATED 405 with accepts; the message addressTruncated and its remedy are the service's proposal"
  - "REA-0029 D12 (2) (platform-specs, accepted), the take-up a build refuses: claim is refused ROLE_INSUFFICIENT with a message of the service that names no rule; the message roleTakeUp is the service's proposal"
  - "REA-0027 D26 (platform-specs, accepted), step S4, a listing by a field the read filter does not admit: query is refused ROLE_INSUFFICIENT naming the field by its path and no value; the message roleListing is the service's proposal"
  - "REA-0026 step S9 with D31 and DEC-0060/C9, C13 as the order of 2026-12-24 carries them: query compares and sorts by the time types datetime, time and duration; the descriptions of fields and sort of query and the messages filterFieldUnprojected, sortUndeclaredOfAListing and sortUndeclaredOfAList name them, and their wording is the service's proposal"
  - "REA-0029 D19 (2) (platform-specs, decided 2026-12-28), step S4a-3, as the order of 2026-12-28 carries it: a call a build adds is refused with a reason the build gives, ROLE_INSUFFICIENT with next of the instance and a message naming the call and the reason; the message roleAddedCall is the service's proposal"
---
<!--
Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
SPDX-License-Identifier: AGPL-3.0-only
This file is part of Kumbuka and is licensed under the GNU Affero
General Public License v3.0 only. See the LICENSE file in the
repository root for the full licence text.
-->

# The dispatch service's verb surface

This document is the expectation the service's conformance tests read: the calls, what each one
says about itself, and the refusals. Every text in it is the service's text as its message bundles
hold it, under `src/main/resources/messages/`, and every text that tells a caller what to do is
worded positively (DEC-0043 R21). It is written by hand from TAR-0004 and from the concept
document named above, and never generated from the service's declaration. Where those two
documents fix a text, it stands here word for word and is marked so; where they leave the wording
to the service, the text below was written with this surface and is the service's
proposal until the concept apparatus ratifies it.

## 1. What the service holds

An **instance** is one run of the process a selector declares, numbered under that selector in its
scope and addressed as `dispatch://<scope>/<selector>/<number>`; it is bound to the version of its
definition in force when it started. A **task** is one commission and its answer within an
instance, addressed as `dispatch://<scope>/<selector>/<number>.<sub>`, its sub counted from `1` in
the order the tasks were created. No call takes or answers any other address of an instance or a
task. An instance runs until it is concluded or withdrawn, and a closed instance takes no further
task.

A task is in one of six states: `draft`, `open`, `active`, `on_hold` (with `question`,
`dependency` or `external`), `delivered`, `closed` (with `accepted`, `rejected`, `failed` or
`withdrawn`). No answer and no record marks an acceptance by the identity that delivered (REQ-0034
as amended 2026-11-17, REA-0010 D13): that identity accepts as any other with the permission does,
and the trail names who delivered and who accepted.

Commissioning and executing are capacities of an identity, not kinds of caller. An identity may
hold both and takes whichever part a call asks for; holding the executing capacity alone, it never
accepts.

## 2. One form for every call

What names the target stands at the top level: the address, or scope and selector where no task
exists yet. The transport artefacts stand at the top level too: conflict token, receipt, duration,
idempotency key and the confirmation for closing an instance with unfinished tasks. Everything a call writes stands under
`fields`. Both levels are closed: an argument a call does not declare is refused, the refusal lists the
arguments the level accepts under `data.accepts` and never the name that arrived, and nothing is
written. JSON `null` on an argument means the argument is absent, at both levels and on both
surfaces: an optional argument takes its fallback, a required one is refused as
`ARGUMENT_MISSING`, and a name the call does not declare is not refused when its value is `null`.
The description of every optional argument names its fallback and says that `null` has the same
effect as leaving the argument out.

On REST the same calls carry the same names without the `dispatch_` prefix; the path carries the
scope and selector or the address, the `If-Match` header the conflict token, and the body the rest.

## 3. The calls

### 3.1 Transitions

**`dispatch_send`**
> Sends your draft: its title, activity, role, criteria, texts and free fields become the
> commission of the task, kept as sent, and the task opens for an executor to take it up. Moves the
> task from draft to open. Send the conflict token of your last answer on the task; the draft names
> its activity before it is sent.

**`dispatch_claim`** (concept section 3.5, worded positively under DEC-0043 R21)
> Takes up one open task and makes you its holder. Moves the task from open to active
> (intermediate). Call as an executor, naming the task by its address.
>
> Returns a receipt and the end of your hold. Keep the receipt: every later call on this task needs
> it.
>
> The task's text comes from dispatch_read_own_text, or dispatch_read_text where you read every
> text, part "dispatch": read it next, before you start working.
>
> Your hold lasts 30 minutes, or the duration you state; extend it with dispatch_renew.

**`dispatch_release`**
> Gives a task you hold back: it is open again for any executor. Moves the task from active to open
> (intermediate). Call as its holder, with your receipt, when you lose control over the run.
>
> To give it back until a later instant use dispatch_defer; to close it as failed, dispatch_fail.

**`dispatch_defer`**
> Gives a task you hold back until an instant you name; from that instant on an executor can take it
> up. Moves the task from active to open (intermediate). Call as its holder, with your receipt, for
> a technical abort that a later attempt may overcome.
>
> dispatch_read and dispatch_query show the instant.

**`dispatch_renew`**
> Extends your hold on a task you are working on. The task stays active (intermediate). Call as its
> holder, with your receipt.
>
> The answer carries the new end of your hold.

**`dispatch_ask`**
> Pauses a task you hold and asks a bundle of one to eight questions, each with answer options,
> free text admitted, or both. Moves the task from active to on_hold (intermediate). Call as its
> holder, with your receipt and the conflict token of your last read. You keep the task, and your
> hold stays in place while the task waits for the answer; mark the bundle with human_required
> where a person answers it.

**`dispatch_answer`**
> Answers the bundle of questions the holder asked: answered, with an entry per question naming its
> options by their identifiers or giving text where the question admits it, or declined. Moves the
> task from on_hold to active (intermediate); the holder continues with a fresh 30-minute hold. Call
> with the conflict token of your last read.

**`dispatch_hold`**
> Pauses a task you hold while it waits on a dependency or on something external. Moves the task
> from active to on_hold (intermediate). Call as its holder, with your receipt. You keep the task,
> and your hold stays in place while the task is paused.
>
> Continue with dispatch_resume.

**`dispatch_resume`**
> Continues a task you paused with dispatch_hold. Moves the task from on_hold to active
> (intermediate). Call as its holder, with your receipt.
>
> A question you asked continues with the commissioner's dispatch_answer.

**`dispatch_deliver`**
> Delivers your answer on a task you hold: its text, and the verdict, the outcome label with its
> translation basis, the status of each criterion and the field values the activity of the task asks
> for, with free fields of your own. Moves the task from active to delivered (intermediate). Call as
> its holder, with your receipt and the conflict token of your last read. You keep the task while it
> is reviewed: dispatch_accept closes it, and dispatch_rework sends it back to you with a remark.

**`dispatch_rework`**
> Sends a delivered answer back to its holder with a remark saying what to change. Moves the task
> from delivered to active (intermediate); the holder continues with a fresh 30-minute hold under the
> receipt it holds, and delivers again. Call with the permission to confirm tasks and the conflict
> token of your last read.

**`dispatch_accept`**
> Accepts the delivered answer and closes the task. Moves the task from delivered to closed, outcome
> accepted (final); the hold on the task ends, and the field values of the answer come into force
> for its instance. Call with the permission to confirm tasks and the conflict token of your last
> read.

**`dispatch_reject`**
> Declines a commission you were offered, with a remark saying why. Moves the task from open to
> closed, outcome rejected (final). Call as an executor.

**`dispatch_fail`**
> Closes a task you hold as failed, with a remark saying why. Moves the task from active or on_hold
> to closed, outcome failed (final). Call as its holder, with your receipt. For a technical abort
> use dispatch_defer; to hand the task back, dispatch_release.

**`dispatch_withdraw`**
> Withdraws a commission you give up. Moves the task from open, active, on_hold or delivered to
> closed, outcome withdrawn (final); a task parked after its lapses leaves its hold this way. Call
> with the permission to withdraw tasks and the conflict token of your last read.

### 3.2 Calls that are not transitions

**`dispatch_create`**
> Creates a task as a draft, for you to complete and send. With parent, the address of a running
> instance, the task joins that instance at its next sub; left out, the call starts an instance of
> the selector, titled as the task, with its trigger and references, and the task becomes its
> first. The task takes the activity you name of the instance's version, or the version's only one
> when you leave it out. Answers the draft dispatch://<scope>/<selector>/<number>.<sub> with its
> conflict token.

**`dispatch_update`**
> Changes your draft: each field you give takes its value, each path in clear is emptied, and every
> other field stays as it is. Send the conflict token of your last answer on the task. The task
> stays a draft, and its conflict token moves on with every change.

**`dispatch_delete`**
> Deletes your draft outright, with its criteria, texts and free fields. Send the conflict token of
> your last answer on the task. Deleting applies to a draft. The answer carries the address the
> draft had, and that alone.

**`dispatch_read`**
> Reads the head of one task or one instance: its state and attributes, whether you or another
> executor holds a task, which texts it has, and the calls open to you with what each does, or what
> it waits for. A task adds its title, role, activity, due date, lapses, criteria, the open bundle
> of questions and its delivery; an instance its trigger, references and values in force.
>
> The texts come from dispatch_read_text, the free fields from dispatch_read_free_fields.

**`dispatch_read_text`**
> Reads one part of the texts of a task or an instance: "dispatch" (the commission), "return" (the
> answer in force), "thread" (questions, answers, remarks and earlier answers, in order), "addenda"
> or "input" (the input text of the instance). An instance carries "input" and "return". One part
> per call; the answer says how many addenda the texts read have.
>
> dispatch_read_own_text reads the same parts of a task for its holder and its commissioner.

**`dispatch_read_own_text`**
> Reads one part of the texts of a task you hold or commissioned, as dispatch_read_text does:
> "dispatch", "return", "thread", "addenda" or "input". Call as its holder while your hold stands,
> or as the identity that sent its commission, naming the task by its address. One part per call;
> the answer says how many addenda the texts read have.

**`dispatch_read_free_fields`**
> Reads the documents of free fields of one task or one instance, as they were given: of a task the
> commission's and the return's in force, of an instance the start's and the return's. A document
> the object carries stands under its name in fields; one it lacks is absent. One object per call.

**`dispatch_read_trace`**
> Reads the acts of one instance, a page at a time, in the order of their sequence: per act its
> kind, its task, its time, the state it led to, the act it refers to, who acted and on whose
> behalf, by what permission and path, and the control of its kind; a claim whose hold lapsed
> carries lapsed_at. Texts and free fields come from their reads.
>
> While next_cursor is in the answer, pass it as after, with the same other arguments, for the next
> page.

**`dispatch_query`**
> Lists the tasks of a selector or, with object instance, its instances, a page at a time, each as a
> call on it answers it: a task with its tags and due date, an instance with its title. Narrow tasks
> by state, apparatus, bracket, address, tag, activity, verdict, outcome, due_until and overdue;
> instances by state, reference with reference_kind, and fields. Comma-separated values are
> alternatives. Sort by id, created_at or, for instances, fields.<name>. Pass next_cursor as after
> for the next page.

**`dispatch_annotate`**
> Adds an addendum to a task whose work runs, active or on_hold: to the commission in force, to one
> of its criteria, or to your own answer to a question, where an answer given by its options alone
> takes the addendum on its question's text. Only the commissioner who sent the commission in force
> adds one. Send the conflict token of your last answer on the task; the task keeps its state. Read
> the addenda with dispatch_read_text, part "addenda".

**`dispatch_relate`**
> Records the task a closed task was curated into: another task you can see, in any scope and
> selector, named by its complete address. Call with the permission to commission tasks and the
> conflict token of your last answer on the task. A relate to a new target ends the one before, so a
> task carries one curation at most; the task stays closed, and dispatch_read shows the target as
> curated_in. Remove it with dispatch_unrelate.

**`dispatch_unrelate`**
> Ends the curation of a closed task, the record of the task it was curated into. Call with the
> permission to commission tasks and the conflict token of your last answer on the task. The ended
> curation stays on record with its act, and the task stays closed; a task that carries a curation
> takes the act, and any other is answered as it stands.

### 3.2a Calls on the tags of a task

The vocabulary of tags is the platform's: a tag is declared in a scope there and read through
`platform.tag_access`. The service holds which task carries which tag, as a reference of the task
of kind `tag` whose act stays in the trail. A tag is no field of the task: attaching and detaching
leave its state, its text and its conflict token as they are, in every state from the first send
on, and take no conflict token; a draft takes no tag. Both calls check `dispatch.task.tag` and
nothing else about the caller. The tag travels under `fields`, as `fields.tag`.

**`dispatch_tag_attach`**
> Attaches a tag of the task's scope to a task, in any state from its first send on; name the tag by
> its token, as the platform declares it in the scope. A tag the task carries already stays as it
> is. The task keeps its state, its texts and its conflict token, and its trace records the act;
> dispatch_read and dispatch_query list the tags a task carries.

**`dispatch_tag_detach`**
> Detaches a tag from a task, in any state from its first send on, a withdrawn tag included. A tag
> absent from the task leaves it as it is. The task keeps its state, its texts and its conflict
> token, and its trace records the act.

### 3.2b Calls on the appendices of a task

An appendix is a titled text the commissioner or the holder of a task appends to it while the work
runs: a record, a measurement, an interim result. It is appended in `open`, `active`, `on_hold`
and `delivered`, never changed and never deleted, and takes the next `ordinal` of its task, from
`1` without an upper bound; a draft takes none, and a closed task no further one. Appending leaves
the task's state and its conflict token as they are and takes no conflict token; it takes an
optional `idempotency_key`. `dispatch_appendix_attach` checks `dispatch.task.appendix-attach` and,
after it, that the caller sent the commission in force or holds the task; any other caller is
refused as `ROLE_INSUFFICIENT`. `dispatch_read_appendices` checks `dispatch.instance.read-text` and
is taken on every task from its first send on. The title and the body travel under `fields`.

**`dispatch_appendix_attach`**
> Appends an appendix to a task: a titled text in Markdown, such as a record, a measurement or an
> interim result, accepted with the task. Call as the identity that sent the commission in force or
> as the task's holder, while the task is open, active, on_hold or delivered. The answer carries the
> task and the appendix's ordinal, the next of the task. An appendix stays as written; a correction
> is a further one. The task keeps its state and its conflict token. Read them with
> dispatch_read_appendices.

**`dispatch_read_appendices`**
> Reads the appendices of one task, a page at a time, in the order of their ordinal: per appendix
> its ordinal, its title, its body with its media_type, the time it was appended and who appended
> it. Taken on every task from its first send on. While next_cursor is in the answer, pass it as
> after, with the same address, for the next page.

### 3.3 The definition and the acts on an instance

A version of a definition enters the store as a seed, or as a draft written by `dispatch_define`
(section 3.4); the version in force is the one its marks of activation name. The acts on an
instance are made on the instance's address; `dispatch_conclude` and `dispatch_instance_withdraw`
take its conflict token, and the act `dispatch_instance_withdraw` writes in the trail is
`withdraw`.

**`dispatch_read_definition`**
> Reads one version of the process a selector declares in a scope: its head with the outcome labels
> of an instance, its schema of control fields, each with the mark many, the enumerations of its
> choice fields with their values in order, its activities with what a delivery of each needs and
> the fields of its result contract, its start contract, and the enumerations of the platform's
> system fields in the same form. Name the version by its number, or leave it out to read the one
> in force.

**`dispatch_start`**
> Starts an instance of a selector in a scope, bound to the version of its definition in force:
> with its title, an input text, a trigger reference, the worklist items and other objects it
> serves, and under fields.values the field values its start contract names, each checked against
> the contract and the schema the read of the definition answers. Answers the new instance with its
> address dispatch://<scope>/<selector>/<number>, its conflict token and the calls open on it.

**`dispatch_conclude`**
> Closes a running instance as concluded, with its return: a text, and the verdict and the outcome
> label the version asks for, each label with its translation basis. Send the conflict token of
> your last answer on the instance. Where tasks of the instance are still open, the first call
> answers CHILDREN_UNFINISHED with the tasks and a confirmation; the same call with that
> confirmation withdraws them and closes the instance in one step.

**`dispatch_instance_withdraw`**
> Withdraws a running instance and closes it as withdrawn, with its return: a text, and the verdict
> and the outcome label the version asks for, each label with its translation basis. Send the
> conflict token of your last answer on the instance. Where tasks of the instance are still open,
> the first call answers CHILDREN_UNFINISHED with the tasks and a confirmation; the same call with
> that confirmation withdraws them and closes the instance in one step.

**`dispatch_reference_attach`**
> Sets a reference of a running instance to an object outside the service, by its kind and its
> value: a worklist item as kind item, any other object as kind reference. The service keeps the
> value as given. Setting a reference the instance already carries keeps the one it has and answers
> the instance.

**`dispatch_reference_detach`**
> Ends a reference of a running instance, by its kind and its value. The ended reference stays on
> record with the act that ended it. A reference ends once, and the trigger of an instance stays
> for good.

### 3.4 The versions of the type of a selector

A person writes a new version of the type of a selector the scope declares with `dispatch_define`
and puts it in force with `dispatch_activate` (REA-0026 D6, D28). Both are custom methods on the
collection of the selector, check `dispatch.schema.manage`, answer the version as
`dispatch_read_definition` answers it, and run under the lock of the selector, so that the two of
one selector are serialized. `dispatch_define` takes under `fields` the members the read answers
there, apart from `version`, `state` and `system_enumerations`, and a schema entry takes `many`,
false where it is left out; it carries no rule, no order of activities and no condition. A version
is written as a draft at the next number of its selector. `dispatch_activate` takes the number of a
draft as `version`, puts it in force and takes the version in force before it out of force; a
version that is or was in force is refused as `TRANSITION_REFUSED`, and a caller whose access
token does not name a human identity in its claim `identity_kind` as `ROLE_INSUFFICIENT`.

**`dispatch_define`**
> Writes a complete new version of the type of a selector the scope declares, as a draft at the
> next number of the selector: under fields the members the read of the definition answers there,
> apart from version, state and system_enumerations, which the service assigns. Each type is one of
> the catalogue this build carries. Put the draft in force with dispatch_activate. Answers the
> version as the read of the definition answers it.

**`dispatch_activate`**
> Puts a draft version of a selector in force and takes the version in force before it out of
> force; instances started before keep their version, every start after binds the new one. A person
> makes this call. A version enters force once: to go back, write a new version with
> dispatch_define and activate it. Answers the version as the read of the definition answers it.

## 4. Answers

A writing call answers lean: `address`, `fields` with the state and its attributes (`hold_reason`,
`outcome`, `not_before`) and, for the holder, `lease_expires_at`; `conflict_token`; `next`.
`dispatch_claim` adds `receipt`. `dispatch_read` answers the full head of a task (D39): in addition
`title`, `apparatus`, `activity`, `due_date` (the calendar day `YYYY-MM-DD` its create or an update
of its draft named, absent where none is set; D47), `holder` (`self`, `other` or `nobody`), `lapse_count`, `parked`,
`criteria` (the identifiers of the criteria), on a task on hold for a question `bundle`, the
control of the open bundle (`human_required`, and per question `id`, `selection`, `free_text`,
`required` and `options` with `id` and `label`), the delivery waiting for its judgement or accepted
as `delivery` (`verdict`, `outcome`, per criterion `criterion` and `status`, and the values by
field name), and `texts`, the texts that exist by type and suffix, never their content. Of an
instance it answers in addition `trigger`, `references` by `kind` and `value`, `values` in force
with `field`, `value`, `written_at` and, where an acceptance put it in force, `accepted_at`, once
closed the `outcome` of its return, and `texts` (`input`, `return`). No answer carries a uuid, an
actor or a mark of self-acceptance; free fields come from `dispatch_read_free_fields` alone, in the
same form under `fields` (`commission` and `return` of a task, `start` and `return` of an
instance). `dispatch_read_trace` answers `{ "objects": [...], "next_cursor": "..." }`, one act per
entry with `sequence`, `kind`, `task`, `at`, `to_state`, `refers_to`, `actor`, `owner`,
`permission`, `path` and the control of its kind, and takes `page_size`, `after`, `sort` and
`direction` as `dispatch_query` does; both sorts read the acts in the order of their sequence.
`dispatch_read` of a task adds `tags`, the tokens of the tags the task carries in character order,
withdrawn ones included, absent where it carries none, and `curated_in`, the complete address of
the task it was curated into, only where the caller sees that task's scope. `dispatch_query` answers
each task with the lean head a call on it answers, `tags` and `due_date`, and each instance with the lean head
and its `title`; an entry carries no text, no free field and no curation. `dispatch_tag_attach`
and `dispatch_tag_detach` answer lean. `dispatch_appendix_attach` answers lean and adds `ordinal`,
the place of the appendix among the appendices of the task; `dispatch_read` of a task adds
`appendices`, the number of its appendices, absent where it has none. `dispatch_read_appendices`
answers `{ "objects": [...], "next_cursor": "..." }`, one appendix per entry with `ordinal`,
`title`, `body`, `media_type`, `at` and `actor` as `dispatch_read_trace` names the actor of an
act, in the order of `ordinal`, and takes `page_size` and `after` as `dispatch_read_trace` does. `dispatch_query` narrowed by `tag` lists the tasks that
carry it; a token the scope does not declare lists none and is no refusal. Narrowed by `due_until`,
a calendar day `YYYY-MM-DD`, it lists the tasks due on or before that day; by `overdue`, whose one
value is `true`, the tasks not closed whose due date lies before the current day in UTC by the
service's clock (D47). A value of a control field of the type `ref` is the complete address of a
delivery, an item or a document (`dispatch://`, `worklist://`, `document://`), checked for its form
and never resolved; `fields` of a listing of instances compares it for equality, and no sort takes it.
A value of a control field of the type `datetime`, `time` or `duration` under `fields` is a string in
a form a start takes; `fields` compares the value it names, so two forms of one value find the same
instances, and a string in no such form is refused as `ARGUMENT_INVALID` naming the field.
`dispatch_query` answers `{ "objects": [...], "next_cursor": "..." }`, one page; `next_cursor` is
absent on the last page. It takes `page_size` (50 if omitted, a whole number from 1 to 200; any
other value is refused as `PAGE_SIZE_REJECTED`), `after` (the
`next_cursor` of the previous page), `sort` (`id` or `created_at`, `id` if omitted, and for
instances `fields.<name>` of a control field the versions of the selector declare with one type of
number, date, choice, boolean, datetime, time or duration) and `direction` (`asc` or `desc`, `asc` if omitted); each value is
described in the declaration, and `fields.<name>` travels as a pattern. `id` sorts by the address,
number and sub numerically; `created_at` and `fields.<name>` take the address as their second key,
a choice sorts by the order its enumeration declares, and the instances without a value for the
field follow the others in either direction. A cursor continues only the listing that handed it
out: the same scope, selector, object, filter, sort and direction. `dispatch_delete` answers the
address and nothing else. No answer names the identity of an actor.

The text of a task comes only from `dispatch_read_text` and `dispatch_read_own_text`, one part per
call, and the titles and bodies of the appendices of a task from `dispatch_read_appendices`. Two
answers besides them carry a text, and neither is a text of a task: an entry `added_call` of
`dispatch_read_trace` carries under `value_sources` the `detail` of each source, and the refusal
`ROLE_INSUFFICIENT` of a call a build adds carries the reason the part gives (`roleAddedCall`).
Both are texts the part of an edition forms in its code; that neither names a task, a content of a
tenant or a value of the caller is the part's duty, and the service checks their form alone. No
other call, no listing and no refusal carries a text of a task.

`next` lists the transitions open to the caller, each with one sentence. Right after a claim, its
first entry for the holder is (concept section 3.5, word for word, the name of the call the one the
holder's permission admits: `dispatch_read_text` with the permission to read every text,
`dispatch_read_own_text` else):

```
{ "call": "dispatch_read_own_text",
  "does": "Reads the commission: the task's text, the work this claim takes on. Call it next, before you start the work." }
```

and for whoever may confirm a delivered task, before `dispatch_rework` and `dispatch_accept`, it
is the read of the part "return", `dispatch_read_text` for the commissioner. Where nothing is open to the caller, `waiting_for` says what the task waits for; a
deferred task waits for "the instant in fields.not_before, and then an executor to take it up".
The step `dispatch_accept` is offered to whoever holds the permission to confirm tasks: "Accepts
the answer the holder delivered, and closes the task."; the holder's step `dispatch_deliver` says
what follows it: "Delivers your answer for review: it is accepted, or sent back to you with a
remark."

## 5. Refusals

```
{ "reason": "...", "message": "...", "data": { "attempted": "...", "state": "...", "next": [...] } }
```

Every refusal names the call as the caller made it, the reason and the way out; a refusal about a
task the caller may see carries its state in `data.state`. A refusal decided before the task is
read -- an argument, a scope, a selector -- names no state, so a caller learns no state of a
task it may not see. Every member of `data` means one thing on every service. A refusal of a
call's arguments names them in `data.offenders`: the paths of the arguments it concerns, one under
`fields` with its path (`fields.title`), and the position of one value of several counted from
zero (`apparatus[2]`, `fields.options[1]`). A refusal of a name the call does not declare carries
no `offenders`: it lists the arguments the level accepts under `data.accepts`, with their paths,
and a call this service does not have is answered with the calls there are under `data.accepts`
and no `attempted`. `CHILDREN_UNFINISHED` names the unfinished tasks of the instance a closing
names under `data.children`, each by its complete address, beside `data.confirmation`, the one
handed out now. `ROOT_UNSENT`, `ROOT_CLOSED`, `CHILDREN_PRESENT`, `SELECTOR_UNDECLARED` and
`SELECTOR_WITHDRAWN` are raised by no call of the thirty-nine: their rules left with the old kernel,
and a selector a scope does not hold is `NOT_FOUND`; each keeps its remedy and its one message below,
since a code stays declared until the contract changes its set. An addendum is added to a task whose work runs, `active` or `on_hold`:
on any other task it is `TRANSITION_REFUSED`; on a delivered one the message names the rework that
sends the answer back. `OPTION_UNOFFERED` names the field of the answer under `data.offenders` and points at the
read for the options. `CONFLICT_TOKEN_STALE` carries the object as it stands -- `data.address`,
`data.fields`, `data.conflict_token` and `data.service` (DEC-0041), and `data.state`, `data.next`
and `data.waiting_for` as the caller's own read answers them -- and `UNEXPECTED_FAILURE` its
reference in `data.reference`. `ROLE_INSUFFICIENT` on a call that names an object carries the calls
open to the caller on it in `data.next`, as its read names them; on a call that names none,
`attempted` alone. `VERB_NOT_CARRIED` lists the calls the address carries under
`data.accepts`; a method a route does not take is answered the same way, with the route's methods
in `Allow` and no `attempted`, and a route the service does not have is `NOT_FOUND`. A write the
address of a task or an instance takes, sent to the address of a collection, is
`ADDRESS_TRUNCATED`, answered as such a method is: the calls of the collection under
`data.accepts`, the route's methods in `Allow`, and no `attempted`. A body that
does not parse is `PAYLOAD_MALFORMED` with `attempted` alone: it has one possible offender and
names none. Every refusal that falls once the route stands carries `attempted`;
`HEADER_INVALID` and a path below a reserved name fall before it and carry no `data`.
`NOT_FOUND` carries no `data` and the same bytes whatever its cause. The codes and
their statuses are the platform's table (service contract C8.7) where it names the condition; a
call fenced by the conflict token that arrives without one is the kernel's to refuse, after the
scope is resolved, as `CONFLICT_TOKEN_MISSING`.

Neither the message nor a member of `data` repeats the caller's input or the tenant's vocabulary
(DEC-0043 R18): no value the caller sent, no name a call does not declare, no scope, selector or
address the caller named, no declared selector of a scope, no conflict token in the message,
no instant of a deferral. Where a statement needs one of these, the message points at the member
of `data` or the read that shows it. The message names the argument and the form it takes: each form an
argument takes is a message of its own, `invalid<Form>`. Each reason has one remedy, an instruction
worded as the act the caller takes, and so is the sentence of every step in `next`. The patterns
below are the bundle's templates: a placeholder is a call's name, an argument's path or name, a
declared bound, or a list of them, and nothing else (DEC-0043 R18).

| Reason | Remedy |
|---|---|
| `NOT_FOUND` | Check the scope and the address. |
| `TRANSITION_REFUSED` | Make one of the calls in data.next. |
| `ROLE_INSUFFICIENT` | Make one of the calls in data.next. |
| `RECEIPT_WRONG` | Pass the receipt from your latest claim. |
| `CHILDREN_UNFINISHED` | Repeat the call with data.confirmation, or finish the tasks in data.children first. |
| `OPTION_UNOFFERED` | Answer with one of the options the read of the task lists, or with free text where the question admits it. |
| `DEFERRAL_PENDING` | Take the task up after that instant, or take up another task now. |
| `ROOT_UNSENT` | Send the root first, then create the child under it. |
| `ROOT_CLOSED` | Create the task as a root of a bracket of its own, or under a root that is open. |
| `CHILDREN_PRESENT` | Send the root and close it as a bracket root; data.children lists the tasks under it. |
| `PAGE_SIZE_REJECTED` | Send page_size as a whole number within the bounds the message names. |
| `CURSOR_MALFORMED` | Call the query again from the first page. |
| `CURSOR_FOREIGN` | Repeat the call with the arguments that handed the cursor out. |
| `SORT_UNDECLARED` | Send sort as id or created_at. |
| `ARGUMENT_UNKNOWN` | Use the names in data.accepts. |
| `ARGUMENT_MISSING` | Repeat the call with the argument in data.offenders. |
| `ARGUMENT_INVALID` | Send the argument in data.offenders in the form the message describes. |
| `HEADER_INVALID` | Send Kumbuka-Surface once with the value assistant, or leave it out. |
| `CONFLICT_TOKEN_STALE` | Read the task again and repeat the call with data.conflict_token. |
| `SCOPE_KIND_UNSUPPORTED` | Name a project or a global scope. |
| `SCOPE_READ_ONLY` | Ask whoever administers the membership of this scope for the write right. |
| `SCOPE_LOCKED` | Wait for the lock to be lifted, or read instead. |
| `IDEMPOTENCY_KEY_REUSED` | Choose a new key. |
| `PAYLOAD_MALFORMED` | Send the body as one JSON object. |
| `ADDRESS_MALFORMED` | Write the address in the form the declaration names for it. |
| `ADDRESS_TRUNCATED` | Send the call to the address of the task or the instance it is for. |
| `VERB_NOT_CARRIED` | Send one of the calls in data.accepts, on the route the message names. |
| `CLAIM_ABSENT` | Claim the task where it is open, then repeat the call with the new receipt. |
| `CLAIM_HELD` | Wait until its holder gives the task back, or take up another task. |
| `SELECTOR_UNDECLARED` | Name a bracket kind the scope declares. |
| `SELECTOR_WITHDRAWN` | Name a bracket kind the scope still offers. |
| `CONFLICT_TOKEN_MISSING` | Read the task, then repeat the call with its conflict token. |
| `UNEXPECTED_FAILURE` | Report the reference. |

| Message | Reason | Pattern |
|---|---|---|
| `notFound` | `NOT_FOUND` | `nothing is addressed here. Check the address, and that you are a member of the scope it names.` |
| `stateDoesNotAllow` | `TRANSITION_REFUSED` | `{call} is not possible in the task's present state, which data.state shows. You can make: {#each calls}{it}{#if it_hasNext}, {/if}{/each}.` |
| `stateNothingOpen` | `TRANSITION_REFUSED` | `{call} is not possible in the task's present state, which data.state shows, and no call is open to you on it now; data.waiting_for says what it waits for.` |
| `stateClosed` | `TRANSITION_REFUSED` | `{call} is not possible on this task: it is closed and finished. Nothing further can be done with it.` |
| `addendumAfterDelivery` | `TRANSITION_REFUSED` | `{call} adds to a task while its work runs, active or on_hold, and this one is delivered: {rework} sends the answer back with a remark.` |
| `roleAuthor` | `ROLE_INSUFFICIENT` | `{call} is the call of the identity that wrote the text it supplements.` |
| `roleAppender` | `ROLE_INSUFFICIENT` | `{call} is the call of the identity that sent the commission in force, or of the task's holder.` |
| `rolePermission` | `ROLE_INSUFFICIENT` | `This call needs the permission the declaration names for it, and you do not hold it in this scope.` |
| `holderOther` | `CLAIM_HELD` | `{call} is the holder's call, and another executor holds this task.` |
| `holderNobody` | `CLAIM_ABSENT` | `{call} is the holder's call, and nobody holds this task.` |
| `holderLapsed` | `CLAIM_ABSENT` | `{call} is the holder's call, and your lease on this task ended.` |
| `textHolderOther` | `CLAIM_HELD` | `{call} reads the text of a task its executor holds, and another executor holds this one.` |
| `textHolderNobody` | `CLAIM_ABSENT` | `{call} reads the text of a task its executor holds, and nobody holds this one.` |
| `textHolderLapsed` | `CLAIM_ABSENT` | `{call} reads the text of a task its executor holds, and your lease on this one ended.` |
| `receiptWrong` | `RECEIPT_WRONG` | `{call} needs the receipt your claim handed out for this task: the receipt given is a different one.` |
| `rootUnsent` | `ROOT_UNSENT` | `{call} names a bracket root that is still a draft, and a child is created only under a root that was sent.` |
| `rootClosed` | `ROOT_CLOSED` | `{call} names a bracket root that is closed, and a closed root takes no further child.` |
| `childrenPresent` | `CHILDREN_PRESENT` | `{call} would delete a bracket root while tasks stand under it; data.children lists them, and nothing was deleted.` |
| `optionUnoffered` | `OPTION_UNOFFERED` | `{call} names an option the question does not offer; data.offenders names the field, and the read of the task lists the options.` |
| `freeTextUnoffered` | `OPTION_UNOFFERED` | `{call} answers in free text, and the question admits none; data.offenders names the field, and the read of the task lists the options.` |
| `deferralPending` | `DEFERRAL_PENDING` | `{call} is not possible yet: the task is deferred until an instant that has not come, and from that instant on an executor can take it up.` |
| `claimDurationInvalid` | `ARGUMENT_INVALID` | `duration is not valid for {call}: it is a positive ISO-8601 duration such as PT2H.` |
| `pageSizeRejected` | `PAGE_SIZE_REJECTED` | `page_size is not valid for {call}: it is a whole number from 1 to {max}.` |
| `cursorMalformed` | `CURSOR_MALFORMED` | `after is not a cursor {query} handed out: it is the next_cursor of the previous page.` |
| `cursorForeign` | `CURSOR_FOREIGN` | `{call} carries a cursor of another listing: it was handed out for other values of {#each differs}{it}{#if it_hasNext}, {/if}{/each}. A cursor continues only the listing that handed it out.` |
| `sortUndeclared` | `SORT_UNDECLARED` | `sort is not valid for {call}: it takes id or created_at.` |
| `argumentUnknown` | `ARGUMENT_UNKNOWN` | `{call} takes these arguments: {#each accepts}{it}{#if it_hasNext}, {/if}{/each}.` |
| `argumentUnknownUnderFields` | `ARGUMENT_UNKNOWN` | `{call} takes these arguments under fields: {#each accepts}{it}{#if it_hasNext}, {/if}{/each}.` |
| `callUnknown` | `VERB_NOT_CARRIED` | `This service takes these calls: {#each accepts}{it}{#if it_hasNext}, {/if}{/each}.` |
| `methodNotCarried` | `VERB_NOT_CARRIED` | `This route takes other methods: the Allow header names them, and data.accepts the calls at this address.` |
| `addressTruncated` | `ADDRESS_TRUNCATED` | `This address names a collection; the method writes to a task or an instance, whose address ends in its number.` |
| `argumentMissing` | `ARGUMENT_MISSING` | `{call} needs {path}.` |
| `conflictTokenMissing` | `CONFLICT_TOKEN_MISSING` | `{call} is fenced by the conflict token, and it arrived without one.` |
| `invalidFieldsObject` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: it carries the values this call writes, and is an object.` |
| `invalidString` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: it is a string.` |
| `invalidOneOf` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: it is one of the values the description of the argument lists.` |
| `invalidListOfStrings` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: it is a list of strings, even when it carries one value.` |
| `invalidObject` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: it is an object.` |
| `invalidBoolean` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: it is true or false.` |
| `invalidWholeNumberFromOne` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: it is a whole number from 1.` |
| `invalidParentElsewhere` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: it names another scope or bracket kind than the call does, and a child is created in its root's bracket.` |
| `invalidApparatusPattern` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: a pattern is 1 to 128 of A-Z, a-z, 0-9, '.', '_', '-' and '*', and '*' is the only wildcard, standing for any run of characters.` |
| `invalidStateFilter` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: it is one or more of draft, open, active, on_hold, delivered and closed, comma-separated.` |
| `invalidBracketFilter` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: it is one or more bracket numbers, comma-separated.` |
| `invalidAddressFilter` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: it is one or more complete task addresses, comma-separated.` |
| `invalidAddressFilterElsewhere` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: a listing filters the tasks of its own scope and bracket kind.` |
| `invalidLeaseEnd` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: a lease ends before the year 294276.` |
| `invalidInstant` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: an instant is written in ISO-8601 with its offset, such as 2026-10-07T09:00:00Z.` |
| `invalidInstantRange` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: an instant lies from 0001-01-01T00:00:00Z up to +294276-01-01T00:00:00Z.` |
| `invalidAddress` | `ADDRESS_MALFORMED` | `{path} is not valid for {call}: a task's address is written dispatch://<scope>/<selector>/<number>.<sub>.` |
| `invalidScope` | `ADDRESS_MALFORMED` | `{path} is not valid for {call}: a scope's name is a DNS label: lower case, digits and inner hyphens.` |
| `invalidSelector` | `ADDRESS_MALFORMED` | `{path} is not valid for {call}: a bracket kind's name is lower case, digits and inner hyphens.` |
| `invalidCurationTarget` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: it names another task than this one.` |
| `invalidAddendumTarget` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: it names a part the task carries a text of; the read of the task lists them under fields.texts.` |
| `invalidAddendaExhausted` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: that text already carries addenda a to z, and a further letter would reissue one that exists.` |
| `invalidOnce` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: it arrived twice: in the query or the body, and in the path or a header, and a call takes each argument once.` |
| `invalidIdempotencyKey` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: a key is 1 to 255 printable ASCII characters, from the space to the tilde.` |
| `invalidTagUnknown` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: it names a tag the scope of the task declares; the platform declares a tag before it is attached.` |
| `invalidTagWithdrawn` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: it names a tag the platform has withdrawn, and a withdrawn tag takes no further task; the tasks that carry it keep it.` |
| `invalidTagFilter` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: it is one tag token: lower case, digits, ':' and '-', a single value.` |
| `invalidBody` | `PAYLOAD_MALFORMED` | `{call} carries a body that is no JSON object: a body is a JSON object of the call's arguments.` |
| `headerInvalid` | `HEADER_INVALID` | `The header Kumbuka-Surface takes the one value assistant, once, or is left out.` |
| `scopeReserved` | `ADDRESS_MALFORMED` | `The names declaration and whoami are the REST surface's own paths and are no scope; a scope is named otherwise.` |
| `invalidInRequest` | `ADDRESS_MALFORMED` | `{path} is not valid for this request: a task's address is written dispatch://<scope>/<selector>/<number>.<sub>.` |
| `valueGivenTwice` | `ARGUMENT_INVALID` | `A value given is not valid for {call}: it arrived twice, in the query or the body and in the path or a header, and a call takes each argument once.` |
| `conflictTokenStale` | `CONFLICT_TOKEN_STALE` | `{call} carries a conflict token that is not the one the task holds: it was changed since you read it. Its current token is in data.conflict_token.` |
| `selectorUnknown` | `SELECTOR_UNDECLARED` | `selector names a bracket kind this scope does not declare.` |
| `selectorWithdrawn` | `SELECTOR_WITHDRAWN` | `selector names a bracket kind this scope has withdrawn.` |
| `scopeKindUnsupported` | `SCOPE_KIND_UNSUPPORTED` | `The scope named is of a kind this service carries no tasks in; it carries tasks in project and global scopes.` |
| `scopeReadOnly` | `SCOPE_READ_ONLY` | `This call writes, and you may read this scope without writing to it. Reading it is unaffected; the write right is granted with the membership.` |
| `scopeLocked` | `SCOPE_LOCKED` | `This scope is locked, so it refuses every write whatever your role. Reading it is unaffected. The lock is lifted where it was set.` |
| `idempotencyKeyReused` | `IDEMPOTENCY_KEY_REUSED` | `The idempotency key given was spent on a different call, or with different arguments, in this scope within the last 24 hours.` |
| `unexpectedFailure` | `UNEXPECTED_FAILURE` | `{call} failed unexpectedly. This is a defect, not a rule. Nothing was changed. Report the reference in data.reference.` |
| `unexpectedFailureOfRequest` | `UNEXPECTED_FAILURE` | `The request failed unexpectedly. This is a defect, not a rule. Nothing was changed. Report the reference in data.reference.` |
| `instanceClosed` | `TRANSITION_REFUSED` | `{call} is not possible on this instance: it is closed and finished. Nothing further can be done with it.` |
| `tasksUnfinished` | `CHILDREN_UNFINISHED` | `{call} would close an instance while tasks of it are unfinished; data.children lists them. Repeat the call with data.confirmation to withdraw them and close the instance.` |
| `tasksConfirmationStale` | `CHILDREN_UNFINISHED` | `{call} carries a confirmation that no longer holds: it was handed out for another set of unfinished tasks or for another call, and data.children lists the unfinished tasks now. Repeat the call with the one in data.confirmation.` |
| `instanceTokenStale` | `CONFLICT_TOKEN_STALE` | `{call} carries a conflict token that is not the one the instance holds: an act changed it since you read it. Its current token is in data.conflict_token.` |
| `contractFieldMissing` | `ARGUMENT_MISSING` | `{call} needs the field data.offenders names: the start contract of the version requires it.` |
| `contractFieldUndeclared` | `ARGUMENT_UNKNOWN` | `{call} carries under fields.values a field the start contract of the version does not name; data.accepts lists the fields it names.` |
| `contractFieldMistyped` | `ARGUMENT_INVALID` | `{call} carries a value of another type than its field's for the field data.offenders names; the read of the definition gives the type of each field.` |
| `contractValueUnenumerated` | `ARGUMENT_INVALID` | `{call} carries a value outside the enumeration of the field data.offenders names; the read of the definition lists its values.` |
| `returnPartMissing` | `ARGUMENT_MISSING` | `{call} needs the part of the return data.offenders names: the version requires it, or an outcome label requires its translation basis.` |
| `returnOutcomeUndeclared` | `ARGUMENT_INVALID` | `{call} names an outcome label the version does not declare; the read of the definition lists its labels under outcome_labels.` |
| `referenceAbsent` | `ARGUMENT_INVALID` | `{call} names a reference the instance does not carry, or carries no longer: a reference ends once.` |
| `invalidInstanceAddress` | `ADDRESS_MALFORMED` | `{path} is not valid for {call}: an instance's address is written dispatch://<scope>/<selector>/<number>.` |
| `invalidApparatus` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: a role is 1 to 128 of A-Z, a-z, 0-9, '.', '_' and '-', the first of them a letter or a digit.` |
| `invalidClear` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: clear lists the fields to empty, each one of fields.apparatus, fields.activity, fields.concerns, fields.criteria, fields.free_fields, fields.text and fields.due_date, once.` |
| `invalidClearAndValue` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: a field is given a value or cleared, and this one is both.` |
| `invalidOnlyWithoutParent` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: it belongs to the instance a create without parent starts, and a create with parent joins an instance that has it.` |
| `invalidQuestions` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: it is a list of {min} to {max} questions, each an object.` |
| `invalidOptions` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: a question with selection one or many offers a list of {min} to {max} options, each an object.` |
| `invalidIdentifier` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: an identifier is 1 to {max} of A-Z, a-z, 0-9, '.', '_' and '-', the first of them a letter or a digit.` |
| `invalidQuestionText` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: the text of a question has 1 to {max} characters.` |
| `invalidOptionLabel` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: the label of an option has 1 to {max} characters.` |
| `invalidSelectionNone` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: a question with selection none is answered in free text alone, so it carries no options, and free_text is allowed or left out.` |
| `invalidRepeated` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: an earlier entry of its list carries the same value; the identifiers of the questions of a bundle, and the identifiers and the labels of the options of a question, differ from each other.` |
| `invalidAnswers` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: it is a list of at most {max} answers, each an object.` |
| `invalidAnswerText` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: the text of an answer has at least one character.` |
| `invalidAnswersDeclined` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: a declined bundle carries no answers, not even an empty list; leave fields.answers out.` |
| `invalidQuestionUnasked` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: it names a question of the youngest bundle of the task by the identifier its ask gave it.` |
| `invalidAnswerRepeated` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: an earlier entry of its list carries the same value; an answer answers each question once and names each option once.` |
| `invalidAnswerOptions` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: an answer names exactly one option for a question with selection one, one or more for selection many, and none for a question answered in free text alone.` |
| `argumentMissingRequired` | `ARGUMENT_MISSING` | `{call} needs an entry under {path} for every question the bundle marks required, and the question its ask sent as {question} has none.` |
| `activityMissing` | `ARGUMENT_MISSING` | `{call} needs fields.activity: the version of the instance declares more than one activity, and the read of the definition lists them.` |
| `activityUndeclared` | `ARGUMENT_INVALID` | `{call} names under fields.activity an activity the version of the instance does not declare; the read of the definition lists its activities.` |
| `concernsUnrelated` | `ARGUMENT_INVALID` | `{call} names under fields.concerns a task that is no other task of the same instance.` |
| `draftIncomplete` | `TRANSITION_REFUSED` | `{call} sends a draft that names its activity, and this one names none: give it one with {update}, then send it.` |
| `returnBasisUnlabelled` | `ARGUMENT_INVALID` | `{call} carries a translation basis without an outcome label: a basis translates the result into its label, so it stands with one; data.offenders names it.` |
| `deliveryPartMissing` | `ARGUMENT_MISSING` | `{call} needs the part of the delivery data.offenders names: the activity of the task requires it, or an outcome label requires its translation basis.` |
| `deliveryOutcomeUndeclared` | `ARGUMENT_INVALID` | `{call} names an outcome label the activity of the task does not declare; the read of the definition lists the labels of each activity.` |
| `resultFieldMissing` | `ARGUMENT_MISSING` | `{call} needs the field data.offenders names: the result contract of the activity of the task requires it.` |
| `resultFieldUndeclared` | `ARGUMENT_UNKNOWN` | `{call} carries under fields.values a field the result contract of the activity of the task does not name; data.accepts lists the fields it names.` |
| `criterionUnreported` | `ARGUMENT_MISSING` | `{call} needs an entry under {path} for every criterion of the commission, as the activity of the task requires, and the criterion the commission holds at {criterion} has none.` |
| `invalidCriteria` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: it is a list of reports on criteria, each an object.` |
| `invalidCriterionUnknown` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: it names a criterion of the commission in force by the identifier the service gave it, c1, c2 and so on.` |
| `invalidCriterionRepeated` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: an earlier entry of its list names the same criterion; a delivery reports on each criterion once.` |
| `invalidTextEmpty` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: it is a text of at least one character.` |
| `invalidObjectAddress` | `ADDRESS_MALFORMED` | `{path} is not valid for {call}: a task's address is written dispatch://<scope>/<selector>/<number>.<sub>, an instance's dispatch://<scope>/<selector>/<number>.` |
| `invalidAddressOfATask` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: the call takes the address of an instance, dispatch://<scope>/<selector>/<number>, and this one names a task.` |
| `invalidAddressOfAnInstance` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: the call takes the address of a task, dispatch://<scope>/<selector>/<number>.<sub>, and this one names an instance.` |
| `invalidPartOfAnInstance` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: it names a part a task carries, and an instance carries the parts input and return alone.` |
| `invalidObjectFilter` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: it narrows the other object; object names the one the call lists, and the description of each filter names its object.` |
| `invalidReferencePair` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: reference and reference_kind are given together.` |
| `invalidFieldValue` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: it is a value of the type a version of the selector declares for the field, and of a choice a value of its enumeration; the read of the definition lists them.` |
| `filterFieldUnprojected` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: a listing compares the values of control fields of the types boolean, number, date, text, choice, ref, secret_ref, datetime, time and duration, and every version of the selector declares this field with another type, so no value narrows by it.` |
| `invalidPartMember` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: criterion goes with the part dispatch, and question with the part answer.` |
| `invalidTitle` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: a title has 1 to {max} characters.` |
| `invalidDate` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: a date is a calendar day written YYYY-MM-DD, from 0001-01-01 to 9999-12-31.` |
| `filterFieldUndeclared` | `ARGUMENT_UNKNOWN` | `{call} carries under fields a name no version of the selector declares as a control field; data.accepts lists the fields its versions declare.` |
| `sortUndeclaredOfAListing` | `SORT_UNDECLARED` | `sort is not valid for {call}: it takes id, created_at, or of instances fields.<name> of a control field the versions of the selector declare with one type of number, date, choice, boolean, datetime, time or duration.` |
| `sortUndeclaredOfAList` | `SORT_UNDECLARED` | `sort is not valid for {call}: a version of the selector marks the control field data.offenders names many, and a list has no value to sort by; sort by id, created_at, or a field of one value of the type number, date, choice, boolean, datetime, time or duration.` |
| `invalidParentPosition` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: the parent of a field is the position of another field of the schema, a whole number from 0 lower than the position of the field it stands at.` |
| `definitionEntryMissing` | `ARGUMENT_MISSING` | `{call} declares an entry, named by its position in data.offenders, that lacks what the type check of this build requires of it.` |
| `definitionEntryUndeclared` | `ARGUMENT_UNKNOWN` | `{call} declares an entry, named by its position in data.offenders, that carries a member the type check of this build does not take.` |
| `definitionEntryMistyped` | `ARGUMENT_INVALID` | `{call} declares an entry, named by its position in data.offenders, of a type this build does not carry, or a field under a parent, which this build does not carry either.` |
| `definitionEntryUnenumerated` | `ARGUMENT_INVALID` | `{call} declares an entry, named by its position in data.offenders, whose enumeration the type check of this build does not take.` |
| `invalidEnumerationMissing` | `ARGUMENT_INVALID` | `{path} is missing for {call}: a field of the type choice names the enumeration of the version it takes its values from.` |
| `invalidEnumerationOnType` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: an enumeration stands at a field of the type choice alone.` |
| `invalidEnumerationUndeclared` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: it names an enumeration the version declares under fields.enumerations.` |
| `invalidFieldUndeclared` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: a contract names a field the version declares under fields.schema.` |
| `invalidNameRepeated` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: an earlier entry of its list carries the same name, label or value; each is given once.` |
| `invalidNameForm` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: a name of a field or an enumeration is a lower-case letter, then up to 62 lower-case letters, digits and underscores.` |
| `invalidEnumerationValue` | `ARGUMENT_INVALID` | `{path} is not valid for {call}: a value of an enumeration has 1 to {max} characters.` |
| `versionActivated` | `TRANSITION_REFUSED` | `{call} puts a draft in force, and this version is or was in force, as data.state shows. To go back, write a new version with {define} and put it in force.` |
| `rolePerson` | `ROLE_INSUFFICIENT` | `{call} is made by a person: the access token of this call names its identity technical or internal, or names no kind of identity.` |
| `roleTakeUp` | `ROLE_INSUFFICIENT` | `{call} of this task is not permitted to the identity of this call.` |
| `roleListing` | `ROLE_INSUFFICIENT` | `{call} lists by the control field data.offenders names, and listing by it is not permitted to the identity of this call.` |
| `roleAddedCall` | `ROLE_INSUFFICIENT` | `{call} on this instance is not permitted to the identity of this call, for the reason the build gives: {reason}` |

## 6. The declaration

The service publishes its declaration on its REST surface at `GET /api/declaration` and nowhere
else, for any caller with a valid token and no role (ADR-0039, service contract C5.1, C5.2). Per
call it states the identity `dispatch_<verb>` and the REST name, the effect class by the router's
name (`ITEM_TRANSITION`, `COLLECTION_COMPOUND`, `CREATE`, `FIELD_WRITE`, `ITEM_DELETE`,
`ITEM_READ`, `ITEM_READ_CALL`, `COLLECTION_READ`, `COLLECTION_READ_CALL`), the
arguments with name, type, placement (`TOP` or `FIELDS`), requiredness, the default of an optional
one in its own JSON type (absent where it sets nothing), the closed set of values with a
description per value, the shape of the answer with its
members, the reasons a refusal of the call may name, and its description. The permission each call
checks is the catalogue's and is not a member of the declaration. Per reason it states the
templates of its messages and its remedy. Beside the calls it carries `shape_version`, the version
of the form of the declaration.
The whole carries `version`, `sha256:` and the hex digest of the declaration's canonical text --
every member but the version, object members ordered by name, no whitespace -- which the answer
also carries as its `ETag`.

