<!--
Copyright (c) 2026-2027 JBAConsult - Architekturberatung Johannes Bayer-Albert
SPDX-License-Identifier: AGPL-3.0-only
This file is part of Kumbuka and is licensed under the GNU Affero
General Public License v3.0 only. See the LICENSE file in the
repository root for the full licence text.
-->

# Changelog

What changes for an operator, a caller or a consumer of the library, per
release: one section `## X.Y.Z` per version, newest first, in plain language;
what is merged and not yet released stands under `## Unreleased`. Releases
before 0.11.0 are described on the
[releases page](https://github.com/Kumbuka-ai/kumbuka-dispatch/releases) only.

Before the tag, the pull request that prepares the release drafts the section
with `scripts/changelog/generate.sh --kind public` of Kumbuka-ai/workflows from
the titles of the merged pull requests and rewrites the draft for its readers.
The release workflow refuses a tag without its section, and the section becomes
the text of the GitHub release.

## Unreleased

## 0.24.1

Answers, refusals, the store line, its migrations and the configuration are
unchanged from 0.24.0.

### Operators

- **Acts with long lists are written in linear time.** A start, a delivery,
  an acceptance and an `added_call` write the elements of a list and the
  members of its projection without a flush after each row, and flush once
  per list. Before, the duration of such an act grew with the square of the
  number of elements, and an act with a long list could reach the time limit
  of its transaction. No answer, refusal, row or store changes.
- **Quarkus 3.33.5.1.** Raised from 3.33.4 within the same platform line; it
  brings brotli4j 1.24.0 and parsson 1.1.9 and so removes a critical
  vulnerability in brotli4j (GHSA-x524-jrqf-vwq6) and a high one in parsson
  (CVE-2026-9563).

## 0.24.0

### Callers

- **One more message of the refusal catalogue: `roleAddedCall`.** Under
  `ROLE_INSUFFICIENT`, raised by a call a build adds to an instance where the
  build refuses it with a reason of its own; the message names the call and
  the reason, and `data.next` the calls open to the caller on the instance.
  Nothing the call wrote stays written, no idempotency key either, so the
  same key is refused again rather than answered as a repeat. No new code:
  the declaration of every added call named `ROLE_INSUFFICIENT` before. The
  community edition adds no call and never raises it. The version of the
  declaration changes with the message; `shape_version` stays.
- **`read_trace` names the sources of an act `added_call`.** Where a build
  names sources for such an act, its entry carries them under the new member
  `value_sources`, in the build's order: per source `field`, `task` as the
  complete address of a task of the instance, left out where the reader does
  not see that task, and `detail`. The member is absent wherever the build
  names none, so the community edition never answers it, and the pages of the
  trace and their order stay as they were.

### Library consumers

- **A call a build adds can be refused with the build's reason.**
  `AddedCalls.Made.refuse(String)` throws the new refusal
  `DispatchException.addedCallRefused`, reason `ADDED_CALL_REFUSED`, with a
  reason of 1 to 500 characters without a control character; a text outside
  that form is an `IllegalArgumentException`, which the caller is told as
  `UNEXPECTED_FAILURE` without the text. The reason is written to no log line
  and no act.
- **A build names the sources of its acts in the trace.**
  `AddedCalls.sources(scopeId, instance, acts)`, a new default method that
  names none, is asked once per page of `read_trace` that shows an act
  `added_call`, with those acts, and answers by act a list of
  `domain.ValueSource` (a field in the name form of a control field, an
  optional sub-number of a task of the instance, a detail of 1 to 200
  characters without a control character, each held where the source is
  made). The tasks named go to `TaskVisibility` once for the page. A
  sub-number the instance has no task of fails the read as
  `UNEXPECTED_FAILURE`.

## 0.23.0

### Library consumers

- **A build declares members it adds to the answer of the read of a task
  alone.** `DefinitionMembers.taskAnswer()`, a new default method that
  answers none, names members the read of a task answers under `fields`
  (from `AddedMembersReader`, as before) and no call takes. The declaration
  of `dispatch_read` names them under `answer.fields` after the members of
  `task()` and `instance()`; they stand in no argument of a call and no input
  schema of a tool. A member placed elsewhere than under `fields`, one
  without a description, and one that repeats a name the answer of `read`
  carries itself or `task()` or `instance()` names refuses the start of the
  service. The community build adds none: its declaration, its declaration
  file and `shape_version` stay as they were.

## 0.22.0

### Upgrade and rollback

- **Store line V16** adds the column `act.values_in_force` (`BOOLEAN NOT
  NULL DEFAULT true`). The service writes it with every act, at the insert:
  false on an act `accept` whose part `ValuesInForceOnAccept` answered no,
  true on every other act. No table, check, index, policy, trigger or grant
  changes, and no existing row is rewritten: every act the store holds takes
  the default true. The column is on no wire and in no answer.
- **Rollback.** The image before this release names the column in no
  statement, so the acts it inserts take the default true, which is right for
  it, since its part asked at `accept` always answers yes. The image itself
  was not started against V16. The migration stays.

### Operators

- **The edition boundary is documented.** The README section "What this
  edition does not do" names the capabilities this edition does not have
  (records and references with version, protection classes and the read
  filter, the schemas of an activity, the outputs of a delivery per task and
  round, the write of a process engine into an instance bound to a run, the
  eligibility of a task and disjoint releases), how this edition behaves in
  their place, and the extension points a composing build replaces to add
  them. The extension point `AddedCalls` joins the table of extension points
  there, which now names all twelve. The architecture document lists the
  columns, checks, indexes and kinds of act the store carries for them and
  this edition never writes. No code and no store changes.
- **The time types are documented with their wire forms and bounds.** The
  table of types in the README has a row each for `datetime`, `time` and
  `duration`, with the form taken, the bounds and the form answered, and the
  communication protocol spells them out for an agent.

### Library consumers

- **An acceptance the part answers no to puts no list or record in force.**
  `accept` asks `ValuesInForceOnAccept` once, before it writes its act now,
  and records the answer on the act. The read of the lists in force (fields
  marked `many` or with members) counts a delivery only where its act
  `accept` carries the answer yes: a list or a record accepted where a
  replaced part answered no is no longer answered as in force, by the read of
  the instance or by an append of an `added_call`, and the list before it
  stays in force. With the community part, which answers yes, every answer is
  as before.
- **The read of a task offers its reader the deliveries of the task.**
  `AddedMembersReader.task(PlacedTask, TaskDeliveries)`, a new default method
  that delegates to `task(PlacedTask)`, is what the read of a task calls now.
  `TaskDeliveries` offers every delivery of the task in the order of its acts,
  with the surrogate of its act, whether an `accept` of the task refers to it,
  its verdict, its label and its values, the values as the read filter answers
  them for the facts of the call, built by the code that answers the delivery
  in force under `delivery`; and the activity of the commission in force by
  name and version, or none. Both are read only when the reader asks, in the
  transaction of the read. A reader that overrides `task(PlacedTask)` alone
  compiles and answers as before; the community reader asks nothing, and
  every answer of the read is as before. The read of an instance is
  unchanged.

## 0.21.0

### Upgrade and rollback

- **Store line V15** lets the store hold the time types `datetime`, `time`
  and `duration`. It adds the nullable columns `datetime_value`
  (`TIMESTAMPTZ`), `time_value` (`TIME(3)`) and `duration_value` (`BIGINT`,
  whole milliseconds) to `field_value`, `field_list_element`,
  `instance_field_value` and `instance_field_member`; drops and adds again,
  under their names, the type checks `ck_control_field_type`,
  `ck_field_value_value_type`, `ck_field_list_value_type`,
  `ck_field_list_element_value_type` and `ck_instance_field_member_value_type`
  with the three types after the ones they took, and the checks
  `ck_<table>_typed_value` and `ck_<table>_one_value` of `field_value`,
  `field_list_element` and `instance_field_member` with the three columns;
  adds on each of the four tables the bounds
  `ck_<table>_datetime_value_precision` (a whole millisecond),
  `ck_<table>_datetime_value_range` (from 0001-01-01T00:00:00Z and before
  10000-01-01T00:00:00Z), `ck_<table>_time_value_range` (from 00:00:00 to
  23:59:59.999) and `ck_<table>_duration_value_range` (not negative); grants
  the runtime role `UPDATE` of the three columns of `instance_field_value`;
  and adds the indexes `idx_instance_field_value_listing_datetime`, `_time`
  and `_duration` and `idx_instance_field_member_datetime`, `_time` and
  `_duration`, the latter partial on their type. No table, policy or trigger
  and no existing row changes; every row the store holds leaves the new
  columns empty and satisfies the widened and the new checks. The service
  takes the three types with this release and lists them (see Callers); the
  plans of a filter by membership and of a sort walk the indexes of V15.
- **Rollback.** The image before this release names none of the new columns
  in a statement, so the rows it inserts and updates satisfy the checks of
  V15 as they did those of V14; an insert and an update in its form under the
  runtime role are held by a test. The image itself was not started against
  V15. The migration stays.

### Callers

- **The time types `datetime`, `time` and `duration`.** `define` admits a
  field of each, single or marked `many`, and a type outside the catalogue is
  refused as before. A start, a delivery and every other act that writes field
  values checks a value of these types against the forms of DEC-0060/C13 and
  the bounds of DEC-0060/C7: a `datetime` as an RFC 3339 date and time with an
  offset, `T` and `Z` in either case, at most three digits of a fraction, from
  0001-01-01T00:00:00Z to 9999-12-31T23:59:59.999Z once in UTC; a `time` as
  `HH:MM:SS` with at most three digits of a fraction and no offset; a
  `duration` as `P[nD][T[nH][nM][n[.f]S]]` in upper case, a fraction on the
  seconds alone, no sign, up to 9223372036854775807 milliseconds. A value
  outside them, and one that is no string, is refused as `ARGUMENT_INVALID`
  naming the field and no value; no new code. `read` and every other answer
  give a `datetime` as `YYYY-MM-DDTHH:MM:SS.sssZ` in UTC, a `time` as
  `HH:MM:SS.sss` and a `duration` in its normal form (`PT1H30M` for `PT90M`,
  `PT0S` for zero); the form sent is not kept. The descriptions of the values
  of `start` and `deliver` and of the type of a field of `define` name the
  three types, and the version of the declaration changes with them.
- **`query` lists by the time types.** A filter under `fields` by a single
  `datetime`, `time` or `duration` compares the value, whatever admitted form
  it is sent in (`2026-12-20T10:18:00+01:00` and `2026-12-20T09:18:00.000Z`
  find the same instances, as do `PT90M` and `PT5400S`); a filter by a field
  marked `many` of these types answers the instances whose list in force holds
  the value. A string outside the forms or the bounds, and a number for a
  `duration`, is refused as `ARGUMENT_INVALID` naming the field and no value,
  as before; no new code. `sort` takes `fields.<name>` of a single field of a
  time type and orders by the value, then by the instance number, the
  instances without a value after them; a sort by a field marked `many` stays
  `SORT_UNDECLARED`. A cursor of such a sort carries the value without loss.
  The descriptions of `fields` and `sort` of `query` and the messages
  `filterFieldUnprojected`, `sortUndeclaredOfAListing` and
  `sortUndeclaredOfAList` name the time types among the types a listing
  compares and sorts by, and the version of the declaration changes with them.

### Library consumers

- **The canonical form of the time types.** `CanonicalForm.of` takes
  `datetime`, `time` and `duration` in the forms of DEC-0060/C13 and gives the
  forms of DEC-0060/C6: `YYYY-MM-DDTHH:MM:SS.sssZ` in UTC, `HH:MM:SS.sss`, and
  the whole milliseconds of a duration as a string. A value outside those
  forms is refused like a value of another type. Rows 27 to 37 of the shared
  table hold it.
- **The read of a definition answers the members a build stored at an
  activity.** `ControlFieldAdditionalStorage.activityMembers(version)`, a new
  default method beside `definitionMembers(version)`, answers, per entry of
  `fields.activities`, the members a build added to it, as it stored them; the
  default answers none, so a store that overrides `definitionMembers` alone
  compiles and reads as before. `read_definition` (REST and MCP) writes them on
  their activity after the members of the core, no member read;
  `DefinitionView.addedActivities()` carries them. An answer that is neither
  empty nor one map per activity fails the read as an unexpected failure.
  `define` and `activate` answer as before, and without a build every answer
  is byte for byte as before.

## 0.20.0

### Upgrade and rollback

- **Store line V14** adds the kind of act `added_call` to the check
  `ck_act_kind`, last, takes it into `ck_act_object` among the kinds that act
  on the instance alone, and adds the nullable column `act.call_name`, which
  an act `added_call` carries and no other act does (check
  `ck_act_call_name_kind`). An act `added_call` is an entry of the audit: the
  store refuses one whose call name is empty or of whitespace alone (check
  `ck_act_call_name_kind`), and one whose permission is empty or of whitespace
  alone, or that names no path (check `ck_act_added_call_audit`). No table, no
  grant, no index and no existing row changes; every act the store holds
  satisfies the widened and the new checks with the column empty.
- **Rollback.** The image before this release names neither the kind nor the
  column in a statement, so the acts it writes satisfy the checks of V14 as
  they did those of V13; an insert in its form under the runtime role is held
  by a test. The image itself was not started against V14. The community
  edition never writes the act.

### Callers

- **`read_definition` names two more kinds of act.** The system enumeration
  `act_kind` answers the kinds the store admits, now ending on
  `take_up_refused` and `added_call`. The community edition writes no act of
  either kind, so `read_trace` answers none.
- **`read_trace` names the call of an act `added_call`.** Such an act stands
  in the trace with the new member `call_name` and without `task`.
- **An unpaired surrogate keeps a call a build adds apart.** The digest an
  idempotency key of such a call is held against writes an unpaired surrogate
  of a text as its JSON escape, so two calls whose texts differ only there are
  no repeat of each other; the second is refused `IDEMPOTENCY_KEY_REUSED`.
  Every other text keeps its digest.

### Library consumers

- **The canonical form of the community types is public.** `CanonicalForm.of(type,
  many, value)` is a public function of the library, computing the canonical
  form of DEC-0060/C6 for the types of the community catalogue as before; it
  refuses any other type, and no path of the service calls it. A build
  computes the form of a type it adds from it, without a copy.
- **The read of a definition answers the members a build stored.**
  `ControlFieldAdditionalStorage.definitionMembers(version)` answers, per entry
  of `fields.schema`, the members a build added to it, as it stored them; the
  community default answers none. `read_definition` (REST and MCP) writes them
  on their entries after the members of the core, no member read;
  `DefinitionView.added()` carries them. An answer that is neither empty nor
  one map per entry fails the read as an unexpected failure. Without a build
  the answer is byte for byte as before.
- **The types a build's check carries are declared.**
  `DefinitionMembers.types()`, default none: the description of the type of an
  entry of `fields.schema`, in `GET /api/declaration` and the tool list, names
  the community catalogue and then these types. The community text is
  unchanged by it.
- **The check of a definition runs under the lock of the selector.**
  `ControlFieldTypeCheck.definitionRefusals(DefinedSelector, Define)` tells the
  check the scope (id and name) and the selector beside the version; `define`
  asks it under the lock of the selector's row, so it sees every version
  written before and two `define` of one selector cannot pass each other. It is
  a default method that answers `definitionRefusals(Define)`, so a check that
  overrides only that form compiles and answers unchanged.
  `DefinitionService.define` takes the scope's name as a new second argument.
  The order and the answers of the community refusals stay: a refusal of the
  check comes before `NOT_FOUND` of a selector the scope does not declare.
- **Permissions and forms of a build are declared.**
  `DefinitionMembers.permissions()` and `forms()` (`ValueForm`), default none:
  `GET /api/declaration` carries them after the calls as `permissions` and
  `value_forms`, and neither member where a build names none, so the community
  declaration and its version stay as they were. The start-up check refuses a
  permission that is blank or one of `DispatchPermission`
  (`SurfaceDeclaration.requireOwnPermissions`).
- **Calls a build adds to an instance.** The replaceable part `AddedCalls`
  declares calls (`AddedCall`: name, permission as a name, effect class
  `ITEM_TRANSITION`, arguments under `fields`, texts, the states of an
  instance it is offered in, its own refusals) and makes them
  (`AddedCalls.Made`, which writes through `AddedCallValues` once at most).
  The core carries each as its own: in `GET /api/declaration` and the tool
  list after the core's calls, as `POST /api/{scope}/{selector}/{id}:<name>`,
  and in `next` of an instance; it checks the form, the scope, the permission
  over the scope (the same `ScopePermission` as its own calls, never a scope
  claim alone) and the idempotency key before it hands the call over, in the
  transaction of the act. A call it cannot serve refuses the start. The
  community default `CommunityAddedCalls` adds none: its declaration (same
  version), tool list, routes and `next` are unchanged. `Actor` and
  `InstanceView` each gain a component (`named`, `added`); their former
  constructors stay. A refusal of a missing permission, of a core call or an
  added one, reads the object for its `next` only for a caller holding
  `dispatch.instance.read` over the scope and then names only the steps held
  over it, and an added call is never offered on a closed instance: one that
  names the state `CLOSED` refuses the start.
- **A port through which a call a part added writes values of an
  instance.** `AddedCallValues.write` checks every entry against the fields
  without a parent of the instance's version, none required, writes them
  whole or appends to a list marked many, under one act `added_call` with the
  declared name of the call and the permission name the caller hands in
  (`Provenance.Named`), puts them in force and hands them to
  `ControlFieldAdditionalStorage`; one refused entry writes nothing. New
  kind `Act.Kind.ADDED_CALL`, `Act.callName()`, and
  `TraceEntryView.Control.callName()`, a new last component of the record.
  No class of the community edition but the port's own names it.

## 0.19.0

### Upgrade and rollback

- **Store line V13** drops the two partial unique indexes of V11 that hold a
  choice and a ref once under a parent element,
  `uq_field_list_element_choice_parent` and `uq_field_list_element_ref_parent`,
  and creates them again under their names with `member_field_id` right after
  `parent_element_id` in the key; the predicates and the SHA-256 digest of a
  ref are unchanged. A record can now hold two members with the same ref (a
  `reporter` and an `owner` with one address) or with the same choice of one
  enumeration; until now the write ended as a database error. Under a list
  whose children carry the member of the list, as the service writes them, the
  rule stays: the same choice or ref twice is refused. No column, check, table, grant or trigger
  changes. The new key is the old one with one column more, so every row the
  store holds satisfies the new index. The community edition writes no record
  and is not affected.
- **Rollback.** The image before this release names neither index and runs on
  V13: a row the old indexes admitted, the new ones admit as well.

### Library consumers

- **A listing of instances is bound to the declarations the read filter was
  asked about.** `query` filters and sorts by a control field only through
  values and members written under the declarations of the name it read once
  and asked `ControlFieldReadFilter.listable` about; a version put in force
  after the question, which declares the name anew, decides neither the
  membership nor the order of the answer nor its `next_cursor`, and an
  instance whose value stands under such a declaration counts as one without
  a value in a sort. `InstanceRepository.FieldMatch` and
  `InstanceRepository.SortedBy` carry the surrogates of those declarations
  (`declarations`, a `Set<Long>`, refused empty). Answers on an unchanged
  schema are unchanged.

## 0.18.0

### Upgrade and rollback

- **Store line V12** adds the kind of act `take_up_refused` to the check
  `ck_act_kind`, last, after every kind of V11 in its order, and the
  nullable column `act.refusal_reason`, 1 to 500 characters, which an act
  `take_up_refused` carries and no other act does (checks
  `ck_act_refusal_reason` and `ck_act_refusal_reason_kind`). No table, no
  grant, no index and no existing row changes; every act the store holds
  satisfies the widened and the new checks with the column empty.
- **Rollback.** The image before this release names neither the kind nor the
  column and runs on V12. The community edition never writes the act. Where a
  build that replaces the admission of a take-up has written one, the image
  before reads it in the trace like any act, by its kind and its state, and
  counts its time in the conflict token of the task, which this release
  leaves out of it.

### Callers

- **One more message of the refusal catalogue.** `roleTakeUp` under
  `ROLE_INSUFFICIENT`, raised by `claim` where a build refuses the take-up to
  the caller; `data` names the call alone. The community edition never raises
  it. The version of the declaration changes with it.
- **One more message of the refusal catalogue: `roleListing`.** Under
  `ROLE_INSUFFICIENT`, raised by `query` of instances where a build does not
  let the caller list by a control field the call names under `fields` or in
  `sort`; `data.offenders` names the field by its path (`fields.<name>`, for
  the sort `sort` and `fields.<name>`) and no value. No new code: the
  declaration of `query` named `ROLE_INSUFFICIENT` before. The community
  edition never raises it, so every answer of `query`, every refusal and the
  order of its checks stay as they were. The version of the declaration
  changes with the message.
- **`curated_in` names only a task that is there.** The head of a task
  curated into a task the scope no longer holds (a draft curated into and
  deleted since) no longer names that address, as the head of a task curated
  into a task the caller does not see names none either.

### Library consumers

- **Two replaceable parts at a task.** `TaskVisibility` decides whether a
  caller sees a task: every call that answers a task at its address or acts
  on it asks it before any other check, a call that names a second task (the
  task a draft `concerns`, the target of `relate`) asks it for that one too,
  and `query` and `read_trace` ask it once per block of rows they read. A task
  it hides answers `NOT_FOUND` as an absent one, on REST and MCP, whatever a
  later check would have answered; a page fills from the rows that follow, and
  its cursor stands after the last task or act the page shows, so it names
  none the caller does not see. `TakeUpAdmission` decides whether a caller
  may take a task up: `claim` asks it after the checks of state and holder
  and before anything is written, never for an idempotent repeat. It answers a `TakeUpDecision`: admitted, hidden (`NOT_FOUND`) or
  refused (`ROLE_INSUFFICIENT` with the message `roleTakeUp`), the two last
  with a reason of at most 500 characters that no answer and no log line
  carries; either is recorded by the act `take_up_refused` with the caller
  and the reason, written after the claim's transaction by `TakeUpService`;
  where that act cannot be written, the claim fails as an unexpected failure.
  `TakeUpDecision.toString` names the outcome and whether a reason is there,
  never the reason. The community defaults `CommunityTaskVisibility` and
  `CommunityTakeUpAdmission` see every task and admit every take-up. A build
  replaces each by a CDI alternative with a priority. New public types with
  them: `TaskCaller`, `TaskAsked`, `TakeUp`, `TakeUpDecision`.
- **Breaking for a build that replaces the read filter: it is told the
  facts of the call, and asked a second question.**
  `ControlFieldReadFilter.answered` takes a `CallerFacts` in place of the
  `Actor`: the subject of the caller and the names of the rights it holds in
  the scope the call addresses, as an unmodifiable set of strings. Nothing
  else about it changes: the same calls, in the same order, one per value and
  one per whole list. The new method `listable(List<ControlField>
  declarations, CallerFacts caller)` answers whether the caller may list by a
  control field; `query` of instances asks it once for every field the call
  names under `fields` (with a value, with a list or an object, with a null,
  in the order of the existing checks) and then in `sort`, a name in both
  places once, with every declaration of the name (one per version that
  declares it as a field without a parent). It asks before the value or its
  type is checked, the cursor is read or a row of the instances is read, and
  every following page asks again; a name no version declares is not asked
  and keeps its refusal. A field it does not admit is refused
  `ROLE_INSUFFICIENT` with the message `roleListing`. A build that replaces
  the filter adapts the signature of `answered` and implements `listable`;
  the community default `CommunityControlFieldReadFilter` answers every value
  unchanged and admits every listing.
- **A replaceable source of the facts of a call.** `CallerFactsSource`
  answers the `CallerFacts` of a call, told the `Actor` and the scope the call
  addresses (its identity and its name). A call asks it at most once, and
  only where it asks the read filter; the core hands the facts on and reads
  no name out of them, and its own permission checks stay on the `Actor`. An
  answer that is absent or names another subject than the caller's fails the
  call as `UNEXPECTED_FAILURE`, with nothing of the answer in the reply or the
  log. The community default `CommunityCallerFactsSource` answers the subject
  and the wire names of the permissions the caller holds, alike in every
  scope. A build replaces it by a CDI alternative with a priority. New public
  types: `CallerFacts`, `CallerFactsSource`, `CommunityCallerFactsSource`;
  new reason `DispatchException.Reason.LISTING_REFUSED`.
- **`claim` is made outside a transaction.** `TakeUpService.claim` opens no
  transaction around the claim and refuses to run inside one
  (`@Transactional(NEVER)`); `VerbSurface.claim` carries no annotation, opens
  none either, and is refused inside one by that call. `HoldingService.claim`
  stays the claim's own transaction for a caller that holds one.
  `ReadService.taskText` and `ReadService.trace` take the calling `Actor` as
  their first argument.

## 0.17.1

The tag v0.17.0 published neither the image nor the library, because the
release workflow could not read the conformance kit from GitHub Packages.
0.17.1 is the first published release with the content of the section 0.17.0
below; whoever pins the library takes 0.17.1.

## 0.17.0

### Callers

- **A technical failure of the tenant resolver answers a tool error on
  MCP.** Where the resolver failed with anything but a refusal (for example
  because the database of the tenant directory was out of reach), the request
  filter let the failure out before the adapters. On MCP, `POST /mcp` was
  then answered with an HTTP 500 carrying the envelope of a REST refusal,
  `UNEXPECTED_FAILURE` with a reference under `data.reference` and without
  the call under `data.attempted`, instead of a JSON-RPC answer. Now the
  filter binds no tenant and lets the request run on; the next access to the
  tenant asks the resolver again, and a failure there is answered on MCP after
  C8.3: a JSON-RPC answer with a tool error `UNEXPECTED_FAILURE`, a fresh
  reference under `data.reference` and the call under `data.attempted`. REST
  answers such a failure as before: `UNEXPECTED_FAILURE` with 500, a fresh
  reference under `data.reference` and the call under `data.attempted`. On
  both surfaces the reference is in one log line at ERROR with the class names
  of the failure, never its message. A refusal of the resolver (a
  `WebApplicationException`, such as 401) is answered at the HTTP boundary as
  before, and no request runs under a stand-in tenant. Comes with the
  conformance kit `kumbuka-guards-service` 0.1.7 and its copy of
  `TenantRequestFilter`.
- **`ADDRESS_TRUNCATED` for a write at the address of a collection.** A
  `PATCH` or a `DELETE` sent to `/api/{scope}/{selector}`, which names no task
  and no instance, is refused with `ADDRESS_TRUNCATED` 405, the message
  `addressTruncated`, the calls the collection carries under `data.accepts`
  and the route's methods in `Allow`, instead of `VERB_NOT_CARRIED`; every
  write of the declaration names the code among its refusals, and the version
  of the declaration changes with it. A method no address takes, such as
  `PUT`, stays `VERB_NOT_CARRIED` (C8.7).
- **The message of the JSON-RPC parse error names what to send.** The parse
  error -32700 that `POST /mcp` answers for a body that is no JSON reads "the
  request has to be JSON text; send a JSON-RPC 2.0 envelope as JSON" instead
  of "the request is no JSON text; send a JSON-RPC 2.0 envelope as JSON"
  (C12.5); code, status and `id` are unchanged.
- **A replaceable part at `accept`.** `accept` asks the part
  `ValuesInForceOnAccept` once, after it has written its act and closed the
  task, with the scope, the task and the activity of its commission, whether
  the values of the accepted delivery go in force for the instance; a build
  replaces it by a CDI alternative with a priority. The task closes as
  accepted whatever the answer, and the values stay readable as those of the
  delivery. New public type with it: `AcceptedDelivery`, the record
  `putsInForce` takes, which carries the scope, the task and the activity of
  the commission; the activity is absent on a task placed without one. The
  community edition carries `CommunityValuesInForceOnAccept`, which answers
  yes for every activity, so its behaviour does not change: every acceptance
  puts the values of its delivery in force as before (REA-0029 D11).

### Operators

- **An empty tenant is named as empty.** A start whose `DISPATCH_TENANT_ID`
  is present but blank is refused with the line `start refused: TENANT_EMPTY`
  instead of `start refused: TENANT_NOT_SET`, which now stands for an absent
  key alone; a value that is no uuid stays `TENANT_NOT_A_UUID`. The exception
  that stops the start names the key `dispatch.tenant-id` and the variable,
  never the value.
- **The scope is checked at the start.** `DISPATCH_SCOPE_ID` absent, blank or
  no uuid still refuses the start, now checked by `ScopeConfigurationGuard`
  with the lines `start refused:
  SCOPE_NOT_SET` and `start refused: SCOPE_NOT_A_UUID` under the category
  `ai.kumbuka.dispatch.surface.PlatformLog` instead of
  `ai.kumbuka.dispatch.tenancy.TenancyLog`. The check runs when the
  application starts and no longer before every migration, which checks the
  tenant alone; no migration of the store line reads the scope.
- **One line per migration.** Before every migration the service logs at
  INFO `tenant binding applied: app.tenant_id=<tenant> before a migration`,
  so that the log of a deployment shows the tenant each migration ran under.

### Library consumers

- **The seam at the commission.** `DefinitionMembers` declares, beside the
  members a build adds to `define`, the members it adds to the creation of a
  task (`task()`, under `fields` of `create`) and to the start of an instance
  (`instance()`, under `fields` of `start` and of a `create` without a
  parent); both default to none. The declaration of these calls and of the
  answer of `read` names them; a member placed outside `fields`, or one that
  repeats a name the call or the answer of `read` declares, refuses the start
  of the service. Three replaceable parts, each replaced by a CDI alternative
  with a priority: `AddedMembersCheck` is asked for every `create` and
  `start` before anything is read or written, first `admitsKind`, refused as
  `IDENTITY_KIND_REFUSED`, then `refusals`, whose first `MemberRefusal` is the
  refusal of the call with the path `fields.<member>`; `AddedMembersStorage`
  is called in the transaction of the call after it has written, and a failure
  it raises rolls the whole call back; `AddedMembersReader` gives the read of
  a task and of an instance the added members it answers under `fields`. New
  public types with them: `AddedMembers`, `AddedMembersAct`, `MemberRefusal`,
  `PlacedTask` and `PlacedInstance`. The community edition adds no member and
  carries `CommunityAddedMembersCheck`, `CommunityAddedMembersStorage` and
  `CommunityAddedMembersReader`, so it refuses every added member as an
  unknown argument and answers as before (REA-0029 D10).
- **Every declared call checks its permission over the scope it addresses.**
  The methods of `DeclaredCalls` take the scope as their second parameter and
  ask, through `@PermissionsAllowed`, for a `ScopePermission`: the name of the
  permission and the scope by its name. A build that brings its own source of
  permissions answers that type; the interim source of the realm roles
  answers it alike for every scope.
- **`TenantContext` has `clearThread()`.** The request filter calls it after
  every response, so that the thread keeps no binding; an implementation of
  `TenantContext` a build brings has to carry it.
- **Smaller changes of public types.** The constructors of
  `DispatchException` take no message any more, and its message is the name
  of its reason; `VerbName.of(ProcessVerb, Surface)` is replaced by
  `ProcessVerb.verbName(Surface)`; `PlatformLog.Count` is
  `ai.kumbuka.dispatch.surface.Count`.
- **A new runtime dependency.** `io.github.erdtman:java-json-canonicalization`
  1.1 computes the canonical form of RFC 8785 over which `CanonicalJson`
  computes the version of the declaration (C5.3); the form of the version,
  `sha256:` and the hex digest, is unchanged.

## 0.16.0

### Upgrade and rollback

- **Store line V11** adds the structure of a record to the community store
  (REA-0027 D1 to D5): `control_field.parent_field_id`, a member's record,
  keyed onto a field of the same version declared before it, with the name
  of a field unique per parent instead of per version; on
  `field_list_element` the kind of an element (`node_kind`, `value` by
  default), its member (`member_field_id`) and the declaration whose type and
  enumeration it carries (`typed_field_id`, generated), with the type and
  enumeration keys of an element moved onto that column; a choice and a ref
  unique among the elements of one parent; the types `record` and
  `versioned_ref` in the type checks; an index on `field_list` for the read of
  a record in force. No table, no grant and no value is added or changed, and
  `instance_field_member` is unchanged. The community edition does not use any
  of it: its check keeps refusing `record` and `versioned_ref`, and it writes
  no parent and no member.
- **V11 stops where an element has a parent.** It narrows three predicates on
  `field_list_element.parent_element_id`, which no image writes, and checks
  first, across every tenant, that no element has one; otherwise it stops
  with the SQLSTATE `KD004` and writes nothing, and the new image does not
  start. The other changes admit every row the store holds: the replaced
  uniqueness of a field name admits more than before, and the moved keys
  equal the old ones on every existing row.
- **Rollback.** The image before this release names none of the new columns
  and runs on V11; the migration stays.

### Callers

- **The declaration names what carries rules.** `GET /api/declaration` carries
  `rule_carrying` at its top level, `["definition"]`: a process definition is
  the one kind of object of this service that carries rules for those who read
  it (C5.8). The version of the declaration changes with it.
- **`POST /mcp` with a body that is no JSON** is answered in the protocol: the
  JSON-RPC parse error -32700 in a 200, with `id` null and nothing of the body
  repeated, instead of the framework's bare 400 (C7.2).
- **The permission before the lock.** A write in a locked scope, or in a scope
  the caller may not write to, by a caller without the permission the call
  declares is refused for the permission, 403, and no longer `SCOPE_LOCKED` or
  `SCOPE_READ_ONLY` for the scope; a caller holding the permission still meets
  `SCOPE_LOCKED` 409 and `SCOPE_READ_ONLY` 403, on REST and MCP alike (C8.7).
- **`SCOPE_READ_ONLY` for a caller who may only read.** The realm role
  `dispatch-reader` stands for `dispatch.instance.read` and
  `dispatch.instance.read-free-fields`; a caller whose permissions of the
  service are read permissions only is refused every call that declares
  another with `SCOPE_READ_ONLY` 403 and the call alone under `data`, instead
  of `ROLE_INSUFFICIENT` with `next` (C8.7).
- **Permission refusals name no call in their message.** The messages of
  `ROLE_INSUFFICIENT` (`rolePermission`) and `SCOPE_READ_ONLY`
  (`scopeReadOnly`) begin with "This call" instead of the call's name, so a
  refusal answered under `Kumbuka-Surface: assistant` differs from the one
  without it in `data.attempted` alone (C14.4).
- **`define` refuses `record` and `versioned_ref` at the entry.** A field of
  either type, of any type outside the catalogue of the build, and a field with
  a parent are refused by the type check of the definition as
  `CONTRACT_FIELD_MISTYPED`, carried on the wire as `ARGUMENT_INVALID` with the
  message `definitionEntryMistyped` and the path of the entry,
  `fields.schema[<i>]`, in `data.offenders`; before, the form check refused the
  type as `ARGUMENT_INVALID` at `fields.schema[<i>].type` (`invalidFieldType`,
  which is gone). No refusal of `define` names a field or an activity by the
  name the caller sent (REA-0027 D7, D22).
- **`parent` on a field.** An entry of `fields.schema` of `define` may carry
  `parent`, the position of the field it is a member of in the same list, a
  whole number from 0 lower than its own position; any other value is refused
  as `ARGUMENT_INVALID` at its path (`invalidParentPosition`). A name repeats
  among the fields of different parents and stays unique among those of one
  parent; a contract names fields without a parent only. `read_definition`,
  and the answers of `define` and `activate`, answer `parent` on a member and
  on no other field. The community edition refuses every field with a parent,
  so it writes none.
- **The seam at the definition.** `define` asks the type check of the build
  once, before it writes anything, with the version as sent, and calls the
  additional store once after it has written the version, in its transaction;
  a build that replaces them sees both called. A build adds members to an entry
  of the declaration of `define` by its own bean of `DefinitionMembers`; the
  community edition adds none, and such a member stays an unknown member
  there.
- **`query` compares only the types the core projects.** A filter under a
  control field that every version of the selector declares with a type
  outside boolean, number, date, text, choice, ref and secret_ref is refused
  as `ARGUMENT_INVALID` naming the field, `fields.<name>`, in
  `data.offenders`, with the new message `filterFieldUnprojected`, whatever
  the value sent: a value, an object, a list or a null. A sort by such a field
  stays `SORT_UNDECLARED` and names the field, `fields.<name>`, beside `sort`
  in `data.offenders`. A listing filters and sorts by the fields of a
  selector without a parent only: a name declared only as a member of another
  field is refused as a name no version declares (`ARGUMENT_UNKNOWN`), and
  `data.accepts` lists no member. In the community edition no version declares
  such a field, so nothing changes there (REA-0027 D24).

## 0.15.0

### Callers

- **New calls `define` and `activate`** (`dispatch_define`,
  `dispatch_activate`, `POST …/{selector}:define` and `…:activate`, each
  answering 200 with the version as `read_definition` answers it). Both
  check the new permission `dispatch.schema.manage`, which the realm role
  `dispatch-console` carries. `define` writes a complete version of the type
  of a selector as a draft at the next number; `activate` puts a draft in
  force and takes the version in force before it out of force. `activate` is
  made by a person: a token that names its identity technical or internal,
  or names no kind in the claim `identity_kind`, is refused as
  `ROLE_INSUFFICIENT`. A version that is or was in force is refused as
  `TRANSITION_REFUSED`. An instance keeps the version it was started with.
  Versions no longer enter the store only as seeds.
- **The version in force is decided by its marks.** `start` and
  `read_definition` without `version` take the version that carries a mark
  of activation and no mark of leaving force. `read_definition` with
  `version` reads a version whether it is seeded or not, a draft included,
  and answers `many` on every entry of `schema`.
- **Two new types of a control field and lists.** A version may declare a
  field as `secret_ref`, the name of a secret (1 to 255 ASCII letters,
  digits, dots, underscores, slashes, colons and hyphens), checked for its
  form and never resolved; it holds the name and never the secret, which the
  service cannot check. A field marked `many` takes a JSON array of values of
  its type in `start` and `deliver`, written whole; `read` answers it as an
  array in its order, an empty list as `[]`, and a field never written stays
  absent. A list is refused on the existing codes by
  `fields.values.<field>`: `ARGUMENT_INVALID` for a single value, a null
  element, an element not of the type and a `choice` or `ref` given twice,
  `ARGUMENT_MISSING` for an empty list of a required field.
- **A list holds at most 1,000 elements.** A list of more than 1,000
  elements is refused in `start` and `deliver` before any element is
  checked, as `ARGUMENT_INVALID` with the message of a value not of its
  field's type, naming `fields.values.<field>` and carrying no value. A list
  of 1,000 elements is taken. The bound is part of the type check of this
  edition; a build that replaces the type check replaces the bound with it.
- **Numbers are exact.** Every JSON number is read from its literal as an
  exact decimal, never through a binary floating point value, and a decimal
  is answered as a JSON number in plain notation, never with an exponent,
  keeping its scale.
- **`query` filters by membership.** On instances, `fields.<name>` of a field
  marked `many` lists the instances whose list in force holds the value; a
  `secret_ref` is compared by equality and by membership. A list, an object
  or a null as the value of a list field is refused as `ARGUMENT_INVALID`
  naming `fields.<name>`, and a sort by a field marked `many` as
  `SORT_UNDECLARED` naming `sort` and `fields.<name>`. The permission
  `dispatch.instance.read` is checked before a filter or a sort is judged.
- **Thirty-nine calls.** `tools/list` lists thirty-nine tools, and the
  declaration at `GET /api/declaration` changes with the two new calls and
  their arguments, the new permission, the changed descriptions of
  `read_definition` and its `version` and of the `values` of `start` and
  `deliver`, and new refusal messages.

### Upgrade and rollback

- **Store line V10** adds `control_field.many` with the default `false`, the
  type `secret_ref` in three widened checks whose new set contains the old
  one, the tables `field_list`, `field_list_element` and
  `instance_field_member` with their indexes, policies and grants, and the
  nullable marks `definition_version.activated_at` and `left_force_at`,
  filled for every version of the tenant the migration binds; the versions
  of the other tenants are marked by the service under their tenant before
  it first decides which version is in force. Nothing is dropped, renamed or
  narrowed, and no existing value is migrated: existing values stay single
  values.
- **The service marks only versions that wait for their marks.** Under a
  tenant the migration did not bind, the service marks a version that is no
  draft and carries no mark of activation, and changes no version that
  carries one. A version put in force by `activate` stays in force when a
  version of the same tenant waits: the waiting version is marked as one
  that was in force where its selector holds a version in force, and enters
  force where it is the highest waiting version of a selector that holds
  none. Before, the marking took a lower draft put in force by `activate`
  out of force as soon as any version of the tenant waited. On a store as
  V10 leaves it the outcome is unchanged. No migration and no grant.
- **The window.** Put no version that declares a list field or a
  `secret_ref` into force before every image runs this release. The image
  before it writes and reads no list and no secret reference and is
  otherwise unaffected by V10; a return to it runs on V10.
- The exact reading of numbers changes no stored value: a value a caller
  sent as a binary floating point number before is stored as it was rounded
  then.

## 0.14.0

This release also carries the rebuild of the service on the store line
`db/store` (pull request #81), which replaced the old store line and took
`recall` off the surface again. That rebuild has no entry in this file; the
calls, answers and refusals it serves are described in
`docs/communication-protocol.md`, the cut-over in `migration/README.md`. The
two entries below were written on the old store line before the rebuild.

### Callers

- **`claim_next` left the surface.** `dispatch_claim_next` is no tool of
  `tools/list` any more, and a call of it is an unknown tool (-32602); `POST
  …/{selector}:claim_next` is a verb not carried (`VERB_NOT_CARRIED` 405).
  Take a task up by its address with `claim`. The service no longer answers
  `DRAW_EMPTY`, and the argument message `invalidApparatusUnbounded` is gone
  with the draw. The declaration changes with it, and so does its version.
- **Every call checks one named permission.** `send`, `recall`, `create`,
  `update`, `delete`, `relate` and `unrelate` check `dispatch.task.commission`;
  `claim`, `release`, `defer`, `renew`, `ask`, `hold`, `resume`, `deliver`,
  `fail` and `reject` check `dispatch.task.execute`; `answer`
  `dispatch.task.decide`; `rework` and `accept` `dispatch.task.confirm`;
  `withdraw` `dispatch.task.withdraw`; `tag_attach` and `tag_detach`
  `dispatch.task.tag`; `read` and `query` `dispatch.instance.read`;
  `read_text` `dispatch.instance.read-text`, or
  `dispatch.instance.read-text-as-holder` for the holder; `annotate` the
  permission the supplemented text was written under. The permissions come
  from the realm roles `dispatch-console` and `dispatch-executor` as before,
  so whoever was admitted is admitted and whoever was refused is refused. One
  code changes on the wire: a holder's call (`release`, `defer`, `renew`,
  `ask`, `hold`, `resume`, `deliver`, `fail`) by an identity holding only the
  console's role is refused as `ROLE_INSUFFICIENT` 403, where it was
  `CLAIM_HELD` 409.

## 0.13.0

### Callers

- **New call `recall`** (`dispatch_recall`, `POST …/{id}:recall` with
  `If-Match`). The commissioner takes an open task back to draft as long as
  no executor has ever taken it up, changes it with `update` and sends it
  again; the new text replaces the one sent, which is kept nowhere. From the
  first take-up on, a recall is refused (`TRANSITION_REFUSED`, message
  `contentFrozen`), and so is a recall of a bracket root under which any task
  stands, a draft included (`TRANSITION_REFUSED`, message `bracketOccupied`).
  `next` lists `recall` only where it succeeds.
- **An addendum only while the work runs.** `annotate` is accepted in
  `active` and `on_hold` and refused in `draft`, `open`, `delivered` and
  `closed`, for every part (`TRANSITION_REFUSED`). On an open task the
  message names `recall`, on a delivered one `rework`. Until now an addendum
  was accepted in every state after `draft`.
- **`claim_next` is retiring.** It works as before; its description now says
  so and points at `claim` with the task's address.
- The descriptions of `send`, `update`, `annotate` and `claim_next` change,
  and `recall` is new: the declaration changes with them. The router carries
  the declaration of the dispatch version it pins, so its surface takes these
  up when its pin moves to the release that carries them.
- **Tags on tasks.** New calls `tag_attach` and `tag_detach`
  (`dispatch_tag_attach`, `dispatch_tag_detach`, `POST …/{id}:tag_attach` and
  `…:tag_detach`, with `fields.tag`, the token). They attach and detach a tag
  of the task's scope, as the platform declares it in `platform.tag_access`,
  in every state of the task, a sent and a closed one included, for whoever
  holds the write right in the scope. They take no conflict token and change
  neither the task's state, text, conflict token nor change stamp. A tag the
  task carries already, or one it lacks on detach, is a success that changes
  nothing. An undeclared token is refused as `ARGUMENT_INVALID` on
  `fields.tag` (message `invalidTagUnknown`), a withdrawn one on attach as
  `ARGUMENT_INVALID` (message `invalidTagWithdrawn`); a withdrawn tag still
  detaches. The answer is the lean one with `fields.tags`.
- `read` and every row of `query` carry `fields.tags`: the tokens the task
  carries, ascending, withdrawn ones included, an empty list where it has
  none. `query` takes the filter `tag`, one token, combined with the other
  filters by AND; an undeclared token lists an empty page, a value that is no
  single token is refused (`ARGUMENT_INVALID`, message `invalidTagFilter`).
  The declaration names the fields of each answer under `answer.fields`; the
  description of `query` changes with the new filter.

### Upgrade and rollback

- The calls on tags and the filter `tag` read the platform's view
  `platform.tag_access`, which the service role needs `SELECT` on (the
  parallel commission in `kumbuka-server`). `read` and `query` ask it only for
  tasks that carry a tag, so before the platform publishes it everything but
  tagging works as before.
- Migration `V24` adds the table `dispatch.task_tag` (task, tag, who attached
  and when), its index, its tenant policy under FORCE row-level security and
  its grant. It changes no existing table, column, policy or grant. An image
  before it does not know the table; a draft it deletes takes its tags along
  through the cascade.

- Migration `V23` adds the nullable column `task.first_taken_at` without a
  default, and a trigger that refuses changing it once set. The first claim
  sets it; release, defer, a lapsed lease, rework and later claims leave it.
  It writes no row of the stock. For a task without it, "taken up" is derived
  from what the stock records: a counted lapse, a return, question, answer or
  remark, a standing deferral, or a stored state only a take-up reaches. A
  task taken up and released without a remark, with no lapse, by an image
  that does not set the column -- 0.12.0 and earlier, also after a rollback
  -- leaves no such trace and can be recalled. 0.12.0 does not know the
  column: its inserts leave it NULL and its updates leave it alone.

## 0.12.0

### Callers

- **One identity may hold both capacities.** A token carrying both
  `dispatch-console` and `dispatch-executor` is accepted; until now it was
  refused with `ROLE_INSUFFICIENT`. The identity takes whichever part a call
  asks for: it commissions, takes up, delivers and accepts. A token carrying
  neither role is refused as before.
- **Acceptance of one's own answer is stamped, not refused.** An identity
  holding both capacities may accept a task it delivered itself. Every
  acceptance stamps `self_accepted`: `true` where the identity that delivered
  accepts, `false` where another does. The stamp is in the answer of the
  acceptance, of `read` and of `query`, and never changes. Where it is unknown
  -- a task not closed as `accepted`, or one accepted before this release --
  the field is absent, as every member without a value is. There is no filter
  on it in `query`: a fifth filter would change the description of
  `dispatch_query`, which the router carries.
- **An identity holding the executing capacity alone never accepts**, its own
  answer or another's, and is refused alike on both surfaces
  (`ROLE_INSUFFICIENT`). Granting an agent that capacity alone is how
  four-eyes is configured.
- The declaration is unchanged, byte for byte: tool descriptions and message
  patterns stay as the router serves them. Two of them now say less than
  holds: the description of `dispatch_accept` names acceptance as the act of
  an identity other than the one that delivered, and the message
  `roleCapacity` still says "exactly one of them". The message
  `roleOtherThanTheDeliverer` is no longer reached. They change with the next
  release that the router takes up together with this one.

### Upgrade and rollback

- Migration `V22` adds the nullable column `task.self_accepted` without a
  default, a check that it stands only on a task closed as `accepted`, and a
  trigger that refuses changing it once stamped. It is additive and writes
  no row: every existing task holds NULL, unknown, and none is stamped
  `false`, because the earlier service did not record whose acceptance it
  was. 0.11.0 does not know the column: its inserts leave it NULL and its
  updates leave it alone, so the schema stays usable for it. Whether a 0.11.0 image starts on a database `V22` has
  migrated is Flyway's validation, and is not established by this release.

## 0.11.0

### Upgrade and rollback

- **No rollback to 0.9.0 – 0.10.0 once 0.11.0 has migrated a database.**
  Migration `V21` drops the trigger `task_stamp_updated_at` and the default
  of `task.updated_at`; the service now writes that column itself. Releases
  0.9.0 to 0.10.0 insert a task without `updated_at` and rely on that
  default, so they do not run against a schema migrated by 0.11.0. Upgrading
  from 0.9.x or 0.10.0 to 0.11.0 is a forward step only; a rollback after
  `V21` has run needs a database restored from before the migration.
- `V19` and `V20` add an index for the task listing sorted by creation
  (`V20` replaces the one `V19` added). Both are additive.
- **New migration `V16_1`, between `V16` and `V17`.** `V17` stops with
  `KD003` on an addendum that carries a return, a question, a message or a
  reason besides its own text. `V16_1` moves each such text into an addendum
  of its own beside it, titled `Antwort auf <selector>/<number>.<sub><letter>`,
  and empties those columns on the answered addendum. Where that answer
  already stands with the same text, only the columns are emptied; where it
  stands with a different text, `V16_1` stops with `KD003` and names the
  addendum. A database at `V16`
  takes it as the next migration. `migration/check-kd003.sql` lists the rows
  it will move, read only.
- **A database that already ran `V17`** (0.9.0 – 0.10.0, or a pre-release
  build) refuses to start with `Detected resolved migration not applied to
  database: 16.1`. Start 0.11.0 once with `QUARKUS_FLYWAY_OUT_OF_ORDER=true`:
  `V16_1` then runs once, against `exchange` only, and every later start
  validates without the setting. This is only for a database without stock
  to keep. A database with stock on which `V17` has already run is restored
  from the backup to schema 16 and then runs `V16_1` to `V21`.

### Callers: refusals and status codes

Refusals now come from one catalogue in which every code carries its HTTP
status, its message and its remedy. Several codes and statuses changed:

| Before | Now |
|---|---|
| missing conflict token: `ARGUMENT_MISSING` 400 | `CONFLICT_TOKEN_MISSING` 428 |
| `SELECTOR_UNKNOWN` | `SELECTOR_UNDECLARED` 422, and `SELECTOR_WITHDRAWN` 422 |
| `NOTHING_TO_TAKE` | `DRAW_EMPTY` 409 |
| `CALL_NOT_AT_THIS_ADDRESS`, unknown REST verb | `VERB_NOT_CARRIED` 405, with `Allow` and `data.accepts` |
| `RECEIPT_WRONG` 403 | `RECEIPT_WRONG` 409 |
| `NOT_THE_HOLDER` | `CLAIM_HELD`, a state refusal, or `LEASE_LAPSED`, each 409 |
| `CLAIM_DURATION_INVALID` | `ARGUMENT_INVALID` 400 |
| body not an object, address out of grammar | `PAYLOAD_MALFORMED` 400, `ADDRESS_MALFORMED` 400 |

- `ROLE_DOES_NOT_ALLOW` and `SCOPE_READ_ONLY` stay 403. A token without a
  capacity is refused as `ROLE_INSUFFICIENT`, with the same bytes whether or
  not the scope is visible to the caller.
- Every refusal past the route carries `attempted`. `PAYLOAD_MALFORMED`
  carries no `offenders`. A refusal of a listing names the argument
  (`page_size`, `after`, `sort`, `direction`, a filter by name and position),
  never the value that was sent.
- A stale conflict token is answered with the task as the caller's read
  would show it (address, fields, token, service).
- The framework's 404 is `NOT_FOUND` and its 405 is `VERB_NOT_CARRIED`, in
  the service's own refusal shape. `/api/declaration/` and `/api/whoami/`
  (trailing slash) are `ADDRESS_MALFORMED`.
- A form fault in a call on a scope the caller cannot see is
  `ARGUMENT_UNKNOWN`.

### Callers: conflict token and time

- The conflict token (`task.updated_at`) is written by the service from its
  own clock as `max(now, previous + 1 µs)`, only on a write that changes the
  task. A write that changes nothing keeps the token; a changed draft text
  now moves it, where before it stood still. Two writes no longer share a
  token, and a write no longer carries an earlier token than the one it
  replaces.
- Instants in answers are ISO-8601 in UTC to the microsecond. A member
  without a value is absent from an answer rather than written as `null`.

### Callers: lifecycle rules

- `create` under a root that has not been sent is refused with `ROOT_UNSENT`
  409; under a closed root with `ROOT_CLOSED` 409.
- `delete` of a draft root that still has tasks under it is refused with
  `CHILDREN_PRESENT` 409, naming the `children`.
- `annotate` on the commission of a delivered task is refused with
  `TRANSITION_REFUSED`, with `rework` in `next`.

### Callers: listing

- The task listing (`query` on REST, `dispatch_query` on MCP) pages by
  keyset: `page_size` (default 50, 1 to 200), `after`, `sort` (`id` or
  `created_at`), `direction` (`asc`/`desc`). The answer is
  `{ "tasks": [...], "next_cursor": "..." }`, with no `next_cursor` on the
  last page. `limit` and `cut` are gone; `limit` is refused as an unknown
  argument. New refusals: `PAGE_SIZE_REJECTED`, `SORT_UNDECLARED`,
  `CURSOR_FOREIGN`, `CURSOR_MALFORMED`.

### Callers: transport

- On REST the idempotency key travels only as the `Idempotency-Key` header;
  `idempotency_key` in the body or the query is refused as
  `ARGUMENT_UNKNOWN`. MCP keeps the argument. A router that forwards MCP
  calls over REST has to carry it as the header, as it carries
  `conflict_token` as `If-Match`.
- Every request carries a request id: `Kumbuka-Request-Id` is taken when it
  is a UUID, minted otherwise, returned on the answer and written to the log
  as `request_id`.

### MCP and declaration

- MCP answers `ping`. An unknown tool is JSON-RPC `-32602` with the declared
  tool names under `error.data.accepts`; an unknown method is `-32601`.
  `serverInfo.version` is the version of the build.
- The declaration is served at `GET /api/declaration` only, with argument
  placements `TOP`/`FIELDS`, defaults in their own JSON type, and a role only
  on restricted calls. Its version is the SHA-256 of its canonical text and
  travels as the `ETag`.
- **The declaration of each release is published beside the library jar**, as
  `ai.kumbuka:kumbuka-dispatch:<version>:json:declaration`
  (`kumbuka-dispatch-<version>-declaration.json` in GitHub Packages). It is
  byte for byte the body `GET /api/declaration` serves for that version, so a
  consumer can build against the declaration of the version it pins without
  starting the service.

### Operators

- Log lines follow one format and carry `request_id`. A refused start (an
  identity or tenancy configuration the service cannot run with) is logged
  at `WARN` in a line of its own before the service stops.
- An unexpected failure is logged with a reference and the class names of
  its cause chain; the caller receives the reference.

### Library consumers

- The public classes of the jar changed: the call router is gone, both
  adapters call the verb surface directly, refusals are two exception types
  (`DispatchException`, `SurfaceException`) and answers are records. Code
  built against 0.10.0 classes needs to be adapted.
- `null` is checked by the compiler on every main source: a value that may
  be absent is `Optional` or carries `org.jspecify.annotations.Nullable`.
