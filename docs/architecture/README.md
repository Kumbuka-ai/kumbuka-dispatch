<!--
Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
SPDX-License-Identifier: AGPL-3.0-only
This file is part of Kumbuka and is licensed under the GNU Affero
General Public License v3.0 only. See the LICENSE file in the
repository root for the full licence text.
-->

# Architecture of kumbuka-dispatch

This document describes the dispatch service as its code stands in this
repository. Every statement names its source: a path in this repository, in
parentheses, or a public document. Paths of Java classes are given below
`backend/src/main/java/ai/kumbuka/dispatch/` as `<package>/<Class>.java`;
paths of migrations below `backend/src/main/resources/db/store/`. The diagrams
are rendered from [workspace.dsl](workspace.dsl) and are never edited by hand.

## Purpose and state

The service holds commissioned work as durable, addressable objects: an
**instance** is one run of a process a selector declares, its **tasks** are
the commissions inside it, and every change of control is an **act** that is
appended and never changed (`domain/Act.java`, `domain/ActService.java`,
`V1__definition_and_runtime_control.sql`). The state a reader is told is
derived from the acts and the lease, not stored as the reader sees it
(`domain/EffectiveState.java`).

What is built at this commit:

- **39 calls**, each declared once with its name, permission, effect class and
  arguments (`surface/ProcessVerb.java`), served on REST and on MCP through
  one entry (`surface/VerbSurface.java`); a build that composes the service
  may add calls to an instance, which the core carries as its own
  (`surface/AddedCalls.java`; the community build adds none).
- **Process definitions** in versions: `define` writes a draft version,
  `activate` puts it in force and takes the previous one out of force
  (`domain/DefinitionService.java`, `V10__lists_secret_ref_and_activation.sql`).
- **The life of a task**: draft, open, active, on hold, delivered, closed,
  with holdings, receipts and leases (`domain/TaskService.java`,
  `domain/HoldingService.java`, `domain/TransitionService.java`), questions
  to a commissioner (`domain/Question.java`, `V5__elicitation.sql`), deliveries
  checked against the result contract of the activity
  (`domain/DeliveryService.java`, `domain/ContractCheck.java`), appendices
  (`domain/AppendixService.java`, `V8__appendix.sql`).
- **Control fields** of ten types, single or as a list, checked by a
  replaceable type check (`domain/CommunityControlFieldTypeCheck.java`); the
  store also holds the tree of a record (`V11__records_structure.sql`,
  `domain/FieldTree.java`), which the community type check refuses to define.
- **Twelve extension points**: interfaces with one default each, which a build
  that composes this service may replace with a CDI alternative
  (see [Interfaces](#interfaces)).

This is the community edition. Records, references with version, protection
classes, the schemas of an activity, the outputs of a delivery per task and
round, the write of a process engine into an instance bound to a run, the
eligibility of a task and disjoint releases are not in it; the README lists
each with the behaviour of this edition and the extension points a composing
build replaces
([What this edition does not do](../../README.md#what-this-edition-does-not-do)),
and the columns the store carries for them without using them are listed
[below](#columns-this-edition-carries-and-does-not-use).

The service holds no scope table of its own: scopes and tags are the
platform's, read through two views (`platform/ScopeDirectory.java`,
`repository/TagRepository.java`). Permissions come from four realm roles of
the access token, in one class that names itself an interim
(`surface/InterimRolePermissions.java`).

## Context

![Context](diagrams/context.svg)

| Neighbour | What it does with the service | Protocol | Source |
|---|---|---|---|
| Person | commissions, answers questions, accepts or reworks deliveries, keeps process definitions, through a console or a program | REST, JSON | `adapter/rest/ProcessResource.java` |
| Assistant or agent | takes up, performs and delivers tasks, and commissions its own, as tools `dispatch_<call>` | MCP (JSON-RPC 2.0), or REST with the header `Kumbuka-Surface: assistant` | `adapter/mcp/McpAdapter.java`, `adapter/rest/SurfaceHeaderFilter.java` |
| OIDC issuer | issues the bearer tokens of the tenant realm; the service checks issuer and audience and takes the subject as principal | OIDC | `backend/src/main/resources/application.properties` (`quarkus.oidc.*`) |
| kumbuka-server | publishes the views `platform.scope_access` and `platform.tag_access` in the database the service shares; the service holds `SELECT` on them and nothing else | SQL over JDBC | `repository/ScopeAccessRepository.java`, `repository/TagRepository.java`, `backend/src/test/resources/kumbuka-guards-probe.yaml` (`database.grants`) |

The service calls no other service over HTTP: no main class uses an HTTP
client (`backend/src/main/java`, searched for `RestClient` and
`java.net.http`). An agent that commissions or performs tasks follows
[the communication protocol](../communication-protocol.md).

## Container

![Containers](diagrams/container.svg)

| Container | What it is | Source |
|---|---|---|
| dispatch service | one Quarkus 3.33 application on Java 21, shipped as the container image `ghcr.io/kumbuka-ai/kumbuka-dispatch`, listening on port 8080, running as user 1000 | `backend/pom.xml`, `backend/Dockerfile`, `.github/workflows/release.yml` |
| dispatch schema | the PostgreSQL schema `dispatch`, migrated by the service at start under a migrating role of its own | `application.properties` (`quarkus.flyway.*`), `backend/src/main/resources/db/store/` |

Each release also publishes the application as the library
`ai.kumbuka:kumbuka-dispatch` with its declaration as the attached artefact
`json:declaration`, for builds that compose on top of the service
(`.github/workflows/release.yml`, `backend/pom.xml`, profile `declaration`).

The service connects at run time as the role `kumbuka_dispatch`, which the
first migration creates and which owns nothing; it migrates as a separate role
that `V1` refuses when it carries superuser or `BYPASSRLS`
(`V1__definition_and_runtime_control.sql`, `application.properties`).

## Components

![Components](diagrams/components.svg)

One component per package of `backend/src/main/java/ai/kumbuka/dispatch/`.
The arrows of the diagram are the imports between the packages at this commit.

| Package | What it holds | Depends on |
|---|---|---|
| `adapter.rest` | the REST resources under `/api`, the request id, the surface header, the reserved scope names and the mapping of refusals to HTTP | `adapter.payload`, `surface`, `domain`, `tenancy` |
| `adapter.mcp` | the MCP endpoint `POST /mcp`, JSON-RPC 2.0 without an MCP library, and the tool list | `adapter.payload`, `surface`, `domain`, `tenancy` |
| `adapter.payload` | one record per answer and refusal body, the form checks of request bodies, and the configuration of the JSON mapper | `surface`, `domain` |
| `surface` | the one entry both adapters call; the declaration of the calls, permissions, refusal catalogue, texts and start-up guards | `domain`, `platform`, `tenancy` |
| `domain` | the services, the entities, the replaceable checks and their community defaults | `repository`, `tenancy` |
| `repository` | the statements of the services against the store, the keyset of listings, and the reads of the platform views | `domain`, `tenancy` |
| `platform` | the scope directory and the intent of a call in a scope | `repository`, `domain`, `tenancy` |
| `tenancy` | the configured tenant, its binding to every transaction and migration, and the guard that refuses a start without it | nothing of this service |

Two packages execute statements against the store: `repository` those of
the services, and `tenancy` the binding of the tenant (sources under
[Data model](#data-model), "Who executes statements").

The direction is acyclic except for `domain` and `repository`, which import
each other: the repository maps the entities of the domain, and the domain
services call the repositories. `tenancy` imports no package of the service,
and `surface` imports no adapter (the imports in
`backend/src/main/java/ai/kumbuka/dispatch/`). The probe
`PackageDirectionProbe` of the conformance kit
[kumbuka-guards](https://github.com/Kumbuka-ai/kumbuka-guards), in the version
0.1.7 that `backend/pom.xml` pins (`kumbuka-guards.version`), runs on every
build and rejects three things: a cycle between packages of any length other
than the one of `domain` with `repository`, a dependency of `tenancy` on any
package of the service, and a dependency of `surface` on an adapter (the kit's
[CATALOGUE.md](https://github.com/Kumbuka-ai/kumbuka-guards/blob/v0.1.7/CATALOGUE.md),
row `layers.PackageDirectionProbe`). It does not check that the other arrows of
the diagram exist.

## Interfaces

**The calls.** All 39 calls are declared in `surface/ProcessVerb.java`, each
with the permission `dispatch.<object>.<act>` it checks
(`domain/DispatchPermission.java`). The service serves the complete,
machine-readable declaration at `GET /api/declaration`
(`adapter/rest/DeclarationResource.java`, `surface/SurfaceDeclaration.java`,
`shape_version` `"3"`); it is the reference of every argument, answer and
refusal, and this document does not copy it. A declaration that is incomplete
refuses the start (`surface/DeclarationGuard.java`).

**Calls a build adds to an instance.** A build may add calls to an instance
through the extension point `surface/AddedCalls.java` (REA-0029 D12 (3)).
The core reads them once as the service starts (`surface/AddedCallSet.java`)
and carries each as one of its own: in the declaration after the 39 calls,
with the address of the instance and an idempotency key before the part's
own arguments under `fields` (`surface/AddedCall.java`,
`surface/SurfaceDeclaration.java`); in the tool list; on REST as a custom
method on the address of an instance, `POST /api/{scope}/{selector}/{id}:<name>`
(`adapter/rest/ProcessResource.java`); and in `next` of an instance in the
states the part names, for a caller holding its permission
(`domain/AddedInstanceCall.java`, `surface/NextList.java`). The core checks
the form against the declaration (`adapter/payload/AddedCallForm.java`), the
scope, the permission the part declares as a name, over the scope, with the
same `ScopePermission` as its own calls, programmatically
(`adapter/payload/AddedCallGate.java`, `domain/Actor.java`), and the
idempotency key (`domain/AddedCallService.java`); only then, in the
transaction that writes the act and the key, does it hand the call to the
part (`surface/VerbSurface.java`, `added`), which writes values of the
instance through the port below and answers by returning or refuses with a
code of the table. `domain/DispatchPermission.java` names no permission of an
added call, and `surface/InterimRolePermissions.java` grants none to a role.
A call whose name, permission, effect class, states, description or
arguments the core cannot serve refuses the start
(`SurfaceDeclaration.requireServableAdded`).

**REST**, under `/api` (`adapter/rest/ProcessResource.java`): object paths
`/api/{scope}/{selector}` and `/api/{scope}/{selector}/{id}`, a call that is
not plain CRUD as a colon segment (`adapter/rest/CustomMethod.java`), the
conflict token in `If-Match` and the idempotency key in `Idempotency-Key`.
Two literal paths besides: `GET /api/declaration` and `GET /api/whoami`
(`adapter/rest/WhoamiResource.java`); their names are refused as scope names
(`adapter/rest/ReservedScopeFilter.java`). The full route table is in the
[README](../../README.md#the-calls), section "REST and MCP mapping".

**MCP**, `POST /mcp` (`adapter/mcp/McpAdapter.java`): JSON-RPC 2.0, protocol
version `2025-06-18`, the methods `initialize`, `ping`, `tools/list` and
`tools/call`, one tool `dispatch_<call>` per call, a call a build adds
included, generated from the declaration. The endpoint exists unless the build sets
`kumbuka.local-mcp.enabled=false` (`@IfBuildProperty` on `McpAdapter`).

**Refusals.** One envelope `{reason, message, data}` on both surfaces, from
one catalogue (`surface/RefusalCode.java`), mapped to HTTP in
`adapter/rest/RefusalMapper.java` and to a tool result with `isError` in
`adapter/mcp/McpAdapter.java`. A catalogue without a message or remedy for a
code refuses the start (`surface/RefusalCatalogueGuard.java`).

**Extension points.** Each interface has one default in this repository, a
plain `@ApplicationScoped` bean (the `Community*` classes in the table); a
build that composes the service replaces one with a CDI alternative with a
priority, as the interfaces state (for example `domain/ControlFieldTypeCheck.java`,
`domain/ValuesInForceOnAccept.java`). The replacement is exercised by the
tests: `backend/src/test/java/ai/kumbuka/dispatch/domain/ReplacedValuesInForce.java`
is such an alternative, and `domain/AcceptanceSeamIT.java` and
`domain/AcceptedListSeamIT.java` there run the service with it, and
`domain/AcceptedRecordSeamIT.java` with it and `domain/RecordTypeCheck.java`; `domain/ReplacedTaskVisibility.java` and
`domain/ReplacedTakeUpAdmission.java` are two more, enabled by
`domain/TaskSeamProfile.java` for `domain/TaskVisibilitySeamIT.java`,
`domain/ListingVisibilitySeamIT.java` and `domain/TakeUpSeamIT.java`;
`domain/ReplacedReadFilter.java` and `domain/ReplacedCallerFactsSource.java`
are enabled by `domain/ReadFilterSeamProfile.java` for
`domain/ReadFilterSeamIT.java`, and together with
`domain/ReplacedDeliveriesReader.java` by the profile of
`domain/DeliveriesFilterSeamIT.java`; `domain/ReplacedDeliveriesReader.java`
alone by the profile of `domain/DeliveriesSeamIT.java`; `surface/ReplacedAddedCalls.java`, which adds
one call that writes one value, by the profile of `surface/AddedCallSurfaceIT.java`.
Quarkus resolves the alternative when the application is
built ([Quarkus CDI reference](https://quarkus.io/guides/cdi-reference)).

| Interface | What it decides | Default here |
|---|---|---|
| `domain/ControlFieldTypeCheck.java` | whether a definition (asked under the lock of its selector, told the scope and the selector), a start, a delivery or the values a call a part added writes through `domain/AddedCallValues.java` are admissible for their control field types | `domain/CommunityControlFieldTypeCheck.java`: the ten types, lists of at most 1,000 elements, no field with a parent |
| `domain/ControlFieldReadFilter.java` | what a reader is answered for a control field value, and whether a caller may list by a control field: asked by `query` of instances once per field it names, before the value, the cursor or a row is read; a field refused answers `ROLE_INSUFFICIENT`. Both questions are told the facts of the call (`domain/CallerFacts.java`) | `domain/CommunityControlFieldReadFilter.java`: every value unchanged, every listing admitted |
| `domain/CallerFactsSource.java` | the facts of a call the read filter is told: the subject and the names of the rights in the scope addressed, asked at most once per call and only where the call asks the filter (`domain/CallerFactsOnce.java`) | `domain/CommunityCallerFactsSource.java`: the subject and the names of the caller's permissions |
| `domain/ControlFieldAdditionalStorage.java` | what is stored beside the rows of a `define`, start, delivery or `added_call`, in its transaction, and the members a build added to the entries of the schema and to the activities of a stored version, which `read_definition` answers on them | `domain/CommunityControlFieldAdditionalStorage.java`: nothing, no member |
| `surface/DefinitionMembers.java` | the members a build adds to `define`, `create` and `start` in the declaration, and to the answer of `read` alone (`taskAnswer()`, under `answer.fields`, taken by no call), the types its check carries beyond the community catalogue, and the permissions it checks without a call of its own and the forms it may answer in place of a value | `surface/CommunityDefinitionMembers.java`: none |
| `domain/AddedMembersCheck.java` | the check of the members added to `create` and `start` | `domain/CommunityAddedMembersCheck.java`: refuses every added member |
| `domain/AddedMembersStorage.java` | the store of the added members | `domain/CommunityAddedMembersStorage.java`: nothing |
| `domain/AddedMembersReader.java` | what the read of a task or instance answers for added members; the read of a task offers it the task's deliveries and the activity of its commission in force (`domain/TaskDeliveries.java`), read only when it asks, the values built by `deliveryHead` of `domain/ReadService.java` as for the delivery in force and so passed through the read filter | `domain/CommunityAddedMembersReader.java`: none, asks nothing |
| `domain/ValuesInForceOnAccept.java` | whether the values of an accepted delivery go in force for the instance: asked once per `accept` before its act is written, the answer recorded on the act (`act.values_in_force`), and a delivery whose act carries no counts in no list or record in force | `domain/CommunityValuesInForceOnAccept.java`: yes, for every activity |
| `domain/TaskVisibility.java` | whether a caller sees a task: asked before every other check of a call on a task, once per block of rows by `query` and `read_trace`, and once per page of `read_trace` for the tasks the sources of its acts `added_call` name; a task it hides answers `NOT_FOUND` as an absent one | `domain/CommunityTaskVisibility.java`: every task |
| `surface/AddedCalls.java` | the calls a build adds to an instance, each with its name, the name of its permission, its arguments, texts, effect class and the states it is offered in, and how such a call is made once the core checked it, a refusal with a reason of the build's among the answers (`AddedCalls.Made.refuse`); and the sources it names for the acts `added_call` of a page of `read_trace`, asked once per page that shows one | `surface/CommunityAddedCalls.java`: none, and no source |
| `domain/TakeUpAdmission.java` | whether a caller may take a task up: asked by `claim` after the checks of state and holder, before anything is written; a hidden or refused take-up is recorded by the act `take_up_refused` after the claim's transaction (`domain/TakeUpService.java`) | `domain/CommunityTakeUpAdmission.java`: every take-up |

**The port for added calls.** `domain/AddedCallValues.java` is a bean of the
core, not an extension point: a call a replaceable part adds to an instance
writes values of that instance through it (REA-0029 D12 (3), D15). Under the
lock of the instance it refuses a closed instance, checks every entry against
every field without a parent of the instance's version, none required, with
the type check of the build, writes one act `added_call` on the instance alone
with the declared name of the call (`act.call_name`) and the permission the
part declared as text, writes the values under it, puts them in force as the
start does and hands act and values to the additional store; one refused entry
refuses the write before anything is written. An entry writes its field whole,
or appends to the list in force of a field marked many, the whole new list
under the act. The port checks neither the caller's permission nor the form
of the call; the core checks both before it hands the call to the part
(`domain/AddedCallValuesIT.java`, `domain/AddedCallSeamIT.java`,
`domain/AddedCallRecordIT.java`, `surface/AddedCallSurfaceIT.java`).
In the main tree the port is named by its own class, by the handover through
which a part writes, `surface/AddedCalls.java`, and by `surface/VerbSurface.java`,
which hands the port to it, and by no other class; the writing of the act is
named by the port, `domain/ActService.java` and `domain/InstanceValueRows.java`
alone (`backend/src/test/java/ai/kumbuka/dispatch/architecture/AddedCallPortReachTest.java`).
`read_trace` shows the act with its `call_name` and no task, and with the
sources the part names for it under `value_sources` (next paragraph).

**A refusal with a reason, and the sources of an act.** A part may refuse a
call it added with a reason of its own (REA-0029 D19 (2)): `Made.refuse`
throws `DispatchException.addedCallRefused`, the one refusal that carries a
text, held there to 1 to 500 characters without a control character; a text
outside that form is an `IllegalArgumentException`, a defect of the part,
answered as an unexpected failure without the text. The call's transaction
rolls back, so no act, value or idempotency key stays written, and both edges
answer `ROLE_INSUFFICIENT` with the message `roleAddedCall`, which names the
call and the reason, and as `next` the calls open to the caller on the
instance, read as for a refusal of the permission
(`adapter/payload/CallRefusals.java`, `ofAddedCall`). The reason reaches no
log line and no act. The placeholder of the reason is the one text of a build
in a message; the guard profile declares it as a departure of
`MessagePlaceholderTypeProbe` (C12.3), a departure decided by REA-0029 D19,
and C12.3 stays unchanged. The reason is a text of the code of the part, which
uses in it no value of the request (no argument under `fields`), no task, no
grant, no subject and no content of a tenant. That is the part's duty: the
core checks the reason's form alone (1 to 500 code points without a control
character), not its origin. For the acts
`added_call` of one page of `read_trace`, `domain/ReadService.java` asks the
part once which sources it names (D19 (3); `domain/AddedInstanceCalls.java`,
answered by `surface/AddedCallSet.java`), each a `domain/ValueSource.java`
that holds its own form (a field in the name form, a sub-number from 1, a
detail of 1 to 200 characters without a control character). The tasks the
sources name go to `TaskVisibility` in one call for the page, beside the calls
for the blocks of acts; a task the reader does not see is left out of its
source, whose field and detail stay. A sub-number the instance has no task of
fails the read as an unexpected failure. The entry carries the sources under
`value_sources`, and no entry does where the part names none
(`surface/AddedCallReasonAndSourcesIT.java`).

The test `backend/src/test/java/ai/kumbuka/dispatch/architecture/EnterpriseCatalogueAbsenceTest.java`
rejects a string literal of the main Java tree that names the type `record`
or `versioned_ref`, a SQL literal of the store line that names either outside
the structure checks of a record it lists, and a text of the declaration that
names either as a type.

**Request id.** `Kumbuka-Request-Id` is taken where it is a UUID and minted
otherwise, put into the logging context under the key `request_id` for the
duration of the request, and returned (`adapter/rest/RequestIdFilter.java`).
Every log line prints that key, so every line of the request carries the id
(`backend/src/main/resources/application.properties`,
`quarkus.log.console.format`, `[%X{request_id}]`).

**The protocol for agents.** How an agent takes up, performs and answers a
task, and how it commissions one, is [docs/communication-protocol.md](../communication-protocol.md);
its table of acts is driven against the running service by
`backend/src/test/java/ai/kumbuka/dispatch/contract/CommunicationProtocolIT.java`.

The service emits no events and consumes none: `backend/pom.xml` carries no
messaging extension, and no main source or the POM names a queue or a broker
(`backend/src/main` and `backend/pom.xml`, searched for `kafka`, `amqp`,
`rabbit`, `jms`, `nats`, `pulsar`, `mqtt`, `reactive-messaging`, `@Incoming`,
`@Outgoing`, `Emitter`, `pg_notify`, `LISTEN` and `NOTIFY`).

## Data model

The store is the schema `dispatch`, written by the migration line `V1` to
`V16` in `backend/src/main/resources/db/store/` and by nothing else:
Hibernate only validates the mapping (`application.properties`,
`quarkus.hibernate-orm.database.generation=validate`). After `V16` it holds 40
tables in groups:

| Group | Tables | Created in |
|---|---|---|
| definition | `selector`, `definition_version`, `definition_act`, `definition_tag`, `activity`, `outcome_label` | `V1` |
| instance and task | `instance`, `task` | `V1` |
| trace | `act`, `idempotency_key` | `V1` |
| commission and return | `commission`, `commission_criterion`, `delivery`, `delivery_criterion`, `instance_return` | `V1` |
| holding | `holding`, `receipt`, `lease` | `V1` |
| questions | `elicitation_question`, `elicitation_option`, `elicitation_answer`, `elicitation_answer_option`, `elicitation_content` | `V5` |
| references | `external_reference` | `V1` |
| control fields | `enumeration`, `enumeration_value`, `control_field`, `contract_field`, `field_value`, `instance_field_value`, `field_list`, `field_list_element`, `instance_field_member` | `V3`, `V4`, `V10` |
| free fields and content | `free_fields`, `content` | `V2` |
| draft workspace | `draft`, `draft_criterion`, `draft_free_fields`, `draft_text` | `V2` |
| appendix | `appendix` | `V8` |

`V4` dropped `hold`, `deferral` and `question` and renamed two columns, and
`V5` dropped `answer` and `question_option` (`V4__assessment_and_stock.sql`,
`V5__elicitation.sql`). `V6`, `V7`, `V9`, `V10`, `V11`, `V12`, `V14`, `V15` and `V16` change
existing tables by `ALTER TABLE`; each states in its header what it changes
and why an image of the version before still runs against it, and `V11` names
three narrowed predicates and the precondition that stops it before any row
could meet them (`V11__records_structure.sql`). `V12` adds the kind of act
`take_up_refused` to `ck_act_kind` and the nullable column
`act.refusal_reason` of 1 to 500 characters, carried by that kind alone
(`V12__take_up_refused.sql`). `V13` drops the two partial unique indexes of
`V11` that hold a choice and a ref once under a parent and creates them again
under their names with `member_field_id` in the key, an exception to the
additive rule the operator admitted for this case, as the new index is wider
than the one it replaces
(`V13__member_keyed_parent_uniqueness.sql`). `V14` adds the kind of act
`added_call` to `ck_act_kind`, takes it into `ck_act_object` among the kinds
about the instance alone, and adds the nullable column `act.call_name`, the
declared name of the call, carried by that kind alone
(`ck_act_call_name_kind`, `V14__added_call.sql`). `V15` lets the store hold the
time types `datetime`, `time` and `duration`: the nullable columns
`datetime_value`, `time_value` and `duration_value` on `field_value`,
`field_list_element`, `instance_field_value` and `instance_field_member`, the
type checks widened by the three types, bounds to the millisecond, the years 1
to 9999 UTC, a time of day up to 23:59:59.999 and a duration that is not
negative, the column grant of the projection and six indexes
(`V15__time_types.sql`); since step S8 of REA-0026 the service takes the three
types, checks them and answers them, and since step S9 it lists them: a list
of a time type writes its members, a filter compares the value, and a sort by
a single field of a time type walks its listing index of `V15`. `V16` adds the
column `act.values_in_force` (`BOOLEAN NOT NULL DEFAULT true`): the act
`accept` records in it whether the part `domain/ValuesInForceOnAccept.java`
answered that the values of its delivery go in force, every other act carries
true, and the read of the lists in force counts a delivery only where its act
`accept` carries true (`V16__act_values_in_force.sql`,
`repository/InstanceRepository.java`, `listsInForce`). `V7`, `V9`, `V10`, `V11`,
`V12`, `V14`, `V15` and `V16` are each run in a test of their own on a database migrated to
the version before and filled with the rows the image before writes; `V13` on a
database at `V12` filled with records whose elements have parents, which the
community image does not write and a build that admits records does; `V8` is
tested on the current
schema with fresh rows only (see [Quality and tests](#quality-and-tests)).

**Tenancy in the store.** Every table carries `tenant_id`; row-level security
is enabled and forced on every table, with one policy that compares
`tenant_id` with `current_setting('app.tenant_id', true)` and so matches no row
when nothing bound a tenant (`V1__definition_and_runtime_control.sql` and the
policy of each later table). The ORM filters on the tenant as a second layer
(`application.properties`, `quarkus.hibernate-orm.multitenant=DISCRIMINATOR`;
`tenancy/HibernateTenantResolver.java`).

**Who executes statements.** `repository` holds the statements of the
services. `tenancy` executes one statement of its own in two places: it binds
the tenant with `set_config('app.tenant_id', ...)` on the transaction
(`tenancy/TenantDatabaseBinding.java`) and on the connection of each
migration (`tenancy/TenantMigrationCallback.java`). No other package uses the
entity manager, a data source or `java.sql` (`backend/src/main/java`,
searched for `EntityManager`, `DataSource` and `java.sql`); the native
statements outside `repository` are the two declared in
`backend/src/test/resources/kumbuka-guards.yaml` (`RawSqlArchitectureProbe`).

**Grants.** The runtime role holds `SELECT` and `INSERT` on the tables of the
schema, `DELETE` only on `task`, the four draft tables, `idempotency_key` and
`instance_field_member`, `UPDATE` only on named columns, and no `TRUNCATE`;
the grants are written out in each migration that adds a table
(`V1`..`V11`, `GRANT` statements).

### Columns this edition carries and does not use

The store line carries the structure of a record and of a reference with
version, two kinds of act and the value false of `act.values_in_force`, that
a build composing the service writes and this edition never does. Each stays empty, or holds only the value it takes
without them, for one of two reasons: the type check of this edition refuses
`record`, `versioned_ref` and every field with a parent at `define`
(`domain/CommunityControlFieldTypeCheck.java`), so no declaration with a parent
and no value of either type is ever written; or the default of an extension
point never writes the act or the value (`domain/CommunityTakeUpAdmission.java`,
`surface/CommunityAddedCalls.java`, `domain/CommunityValuesInForceOnAccept.java`).

| Table | Column, check, key or index | Created in | In this edition |
|---|---|---|---|
| `control_field` | `parent_field_id`, its key `fk_control_field_control_field_parent` onto a field of the same version and the check `ck_control_field_parent_before` (`parent_field_id < id`) | `V11` | always empty: no field with a parent is defined |
| `control_field` | `uq_control_field_version_parent_name`, a name once per parent, a missing parent folded to 0 | `V11` | holds as a name once per version, since every parent is empty |
| `control_field` | `ck_control_field_type` admits `record` and `versioned_ref` | `V11`, again in `V15` | no field of either type: `define` refuses both |
| `field_value` | `ck_field_value_value_type` admits `versioned_ref`, and `ck_field_value_typed_value` holds its value in `text_value` | `V11`, again in `V15` | no value of the type is written |
| `field_list` | `ck_field_list_value_type` admits `record` and `versioned_ref` | `V11`, again in `V15` | no list of either type is written |
| `field_list` | `idx_field_list_control_field_act`, the list of a field by its act, for the read of a record in force | `V11` | kept on every list; no record is written for it to find |
| `field_list_element` | `parent_element_id`, its key `fk_field_list_element_field_list_element_parent` onto an element of the same list and the key `uq_field_list_element_list_id` it points to | `V10` | always empty: every element stands at the top of its list |
| `field_list_element` | `uq_field_list_element_ordinal`, one place per ordinal among the elements of one parent, a missing parent folded to 0 | `V10` | holds as one place per ordinal in the list, since every parent is empty |
| `field_list_element` | `node_kind` (`value`, `record` or `list`, `value` by default) and the check `ck_field_list_element_node_kind` | `V11` | always `value` |
| `field_list_element` | `member_field_id` and the check `ck_field_list_element_parent_member` (a member exactly where there is a parent) | `V11` | always empty |
| `field_list_element` | `typed_field_id`, generated as the member where there is one and the field of the list otherwise, and the keys `fk_field_list_element_control_field_typed_type` and `fk_field_list_element_control_field_typed_enumeration` on it | `V11` | always equal to `control_field_id`, so the two keys hold as the keys on the field of the list did before `V11` |
| `field_list_element` | `ck_field_list_element_parent_before` (a parent before its child); `ck_field_list_element_one_value` and `ck_field_list_element_typed_value`, which let an element of kind `record` or `list` hold no value | `V11`, the last two again in `V15` | met by every row through its empty parent and its kind `value` |
| `field_list_element` | `ck_field_list_element_value_type` admits `record` and `versioned_ref` | `V11`, again in `V15` | no element of either type is written |
| `field_list_element` | `uq_field_list_element_choice_parent` and `uq_field_list_element_ref_parent`, a choice and a ref once under one parent and one member | `V11`, again in `V13` | match no row: both are partial on a parent that is present |
| `act` | the kind `take_up_refused` in `ck_act_kind`, the column `refusal_reason` and the checks `ck_act_refusal_reason` and `ck_act_refusal_reason_kind` | `V12` | never written: the default take-up admission admits every take-up |
| `act` | the kind `added_call` in `ck_act_kind` and in `ck_act_object`, the column `call_name` and the checks `ck_act_call_name_kind` and `ck_act_added_call_audit` | `V14` | never written: the default adds no call to an instance |
| `act` | `values_in_force` false | `V16` | never written: the default part asked at `accept` answers yes, so every act carries true |

`instance_field_member` takes neither `record` nor `versioned_ref`
(`V15__time_types.sql`, `ck_instance_field_member_value_type`), so it carries
nothing of this kind.

The store is explained table by table, with its invariants and assessments,
in [docs/data-model](../data-model/README.md).

## Configuration and operation

| Setting | Default | Meaning | Source |
|---|---|---|---|
| `DISPATCH_DB_JDBC_URL` | `jdbc:postgresql://localhost:5432/kumbuka` | the database of the service and the migrations | `application.properties` |
| `DISPATCH_DB_USERNAME`, `DISPATCH_DB_PASSWORD` | `kumbuka_dispatch`, a development placeholder | the runtime role | `application.properties` |
| `DISPATCH_MIGRATOR_USERNAME`, `DISPATCH_MIGRATOR_PASSWORD` | `postgres`, `postgres` | the migrating role; `V1` refuses a superuser | `application.properties`, `V1__definition_and_runtime_control.sql` |
| `DISPATCH_OIDC_ISSUER`, `DISPATCH_OIDC_CLIENT_ID`, `DISPATCH_OIDC_AUDIENCE` | localhost realm, `kumbuka-dispatch`, `kumbuka-dispatch` | the tenant realm and the audience a token must carry | `application.properties` |
| `DISPATCH_TENANT_ID` | none | the tenant of the deployment; the start is refused without it | `tenancy/TenancyConfigurationGuard.java` |
| `DISPATCH_SCOPE_ID` | none | the deployment's own scope; the start is refused without it | `surface/ScopeConfigurationGuard.java` |
| `kumbuka.local-mcp.enabled` (build property) | on | whether the build carries the MCP endpoint | `adapter/mcp/McpAdapter.java` |

**Start.** On start the service migrates its schema with the migrating role
and binds the tenant before every migration
(`tenancy/TenantMigrationCallback.java`). It refuses to start without a
tenant, without a scope, when the principal would not be the token's subject
or no audience is checked (`surface/IdentityConfigurationGuard.java`), and on
an incomplete declaration or refusal catalogue (`surface/DeclarationGuard.java`,
`surface/RefusalCatalogueGuard.java`).

**Health** is served at `/q/health` by the SmallRye Health extension, without
checks of the service's own (`application.properties`,
`quarkus.smallrye-health.root-path`; `backend/pom.xml`).

**Logs.** Every line has the form
`HH:mm:ss LEVEL [category] (thread) [request id] message` and carries no
exception; an unexpected failure is logged once under the reference its
refusal hands the caller (`application.properties`,
`quarkus.log.console.format`; `surface/UnexpectedFailures.java`,
`surface/PlatformLog.java`).

**Release.** A tag runs the suite and publishes, from that one build, the
image under the tag, the bare version and `latest`, the library with its
declaration to GitHub Packages, and a GitHub release
(`.github/workflows/release.yml`). The changes per release are in
[CHANGELOG.md](../../CHANGELOG.md).

## Quality and tests

| Level | What it proves | Where |
|---|---|---|
| Unit and module tests (Surefire, 84 classes `*Test`) | logic, forms, the declaration, the architecture rules, without a database | `backend/src/test/java/ai/kumbuka/dispatch/` |
| Integration tests (Failsafe, 180 classes `*IT`) | every call against a real PostgreSQL 16 and a real Keycloak started through Testcontainers, under the real role and grant shape | `backend/src/test/java/ai/kumbuka/dispatch/` (`tenancy/SubstrateDatabaseResource.java`, `realm/TwoRealmKeycloakResource.java`) |
| Conformance kit | the static, declaration and black-box probes of `ai.kumbuka:kumbuka-guards-service` 0.1.7, with every departure declared and reasoned | `backend/pom.xml`, `backend/src/test/resources/kumbuka-guards.yaml`, `backend/src/test/resources/kumbuka-guards-probe.yaml` |
| Compiler | NullAway as an error on every main source | `backend/pom.xml` (`maven-compiler-plugin`) |

What is proven against a real database, each observing its own red state:

- each of the two tenant layers keeps another tenant's act unread and
  unwritten with the other layer out of the way
  (`tenancy/ActTenancyIT.java`);
- `FORCE` binds the owner: removed, a foreign tenant's row appears under the
  owner (`tenancy/StoreLineIT.java`);
- the table privileges of the runtime role, that it owns nothing and that it
  holds nothing outside its schema but the two platform views are measured by
  the probes `ServiceRolePrivilegeProbe`, `ServiceRoleConformanceProbe` and
  `MigratorAttributeProbe` of the kit against `database.grants` in
  `kumbuka-guards-probe.yaml`; which columns it may update is held column by
  column against a written expectation (`boundary/ColumnPrivilegeIT.java`);
- a refused grant is answered as a failure, never as an empty page
  (`MissingGrantProbe` of the kit);
- each of the migrations `V7`, `V9`, `V10`, `V11`, `V12`, `V14`, `V15` and `V16` runs
  on a database migrated to the version before it and filled with the rows the
  image before it writes, and its effect on them is held
  (`tenancy/StoreLineV7IT.java`, `StoreLineV9IT.java`, `StoreLineV10IT.java`,
  `StoreLineV11IT.java`, `StoreLineV12IT.java`, `StoreLineV14IT.java`,
  `StoreLineV15IT.java`, `StoreLineV16IT.java`, each in its `@BeforeAll`
  through `tenancy/MigrationHarness.java`); `V13` runs the same way on a
  database at `V12` filled by hand with records whose elements have parents,
  rows a build that admits records writes and the community image does not
  (`tenancy/StoreLineV13IT.java`);
- `V8` is held on the current schema: `tenancy/StoreLineV8IT.java` runs as a
  `@QuarkusTest` on the migrated store, plants fresh rows of a new tenant and
  checks the constraints and grants of `appendix` against them; no test
  migrates to `V7`, fills it and then runs `V8`.

The probes of the kit and what each holds are listed in the kit's
[CATALOGUE.md](https://github.com/Kumbuka-ai/kumbuka-guards/blob/v0.1.7/CATALOGUE.md).
CI runs `mvn verify`, the image build and scan and the code-quality analysis
on every pull request against `main` and on every push to it
(`.github/workflows/ci.yml`), and the shared security
gates of the organisation (`.github/workflows/security.yml`).

## Open points and risks

- **Permissions from realm roles.** The four roles `dispatch-console`,
  `dispatch-executor`, `dispatch-reader` and `dispatch-text-reader` stand in for permissions the
  identity is meant to carry itself; the class says it goes when that source
  exists (`surface/InterimRolePermissions.java`). Until then every permission
  holds alike for every scope of the tenant. When does it go?
- **One tenant per deployment.** The tenant comes from configuration, not
  from the token (`tenancy/ConfiguredTenantResolver.java`). How a deployment
  serving several tenants resolves them is not answered in this repository.
- **The placeholder password.** `V1` creates `kumbuka_dispatch` with a fixed
  placeholder password so that a cold start needs no manual step
  (`V1__definition_and_runtime_control.sql`); a deployment has to replace it.
  Nothing in the service checks that it was replaced.
- **The default `now()` on `draft.changed_at`.** The service writes the column
  from its clock, but the column keeps a database default that a guard of the
  kit counts as a departure (`backend/src/test/resources/kumbuka-guards.yaml`,
  `ClockUsageProbe`). Is the default dropped, and in which migration?
- **The data model documentation lags the store.** Its model and diagrams
  carry `V4`, but for the columns of the time types `V15` adds to group 8
  and the column `V16` adds to `act`; the store line is at `V16`
  ([docs/data-model/README.md](../data-model/README.md), section State).
- **No old-data test of `V8`.** `V8` is the one migration from `V7` to `V16`
  that no test runs over the rows of the image before it
  (`backend/src/test/java/ai/kumbuka/dispatch/tenancy/StoreLineV8IT.java`).
  That it leaves the rows of `V7` as they were is therefore not observed.
  Is such a test written, and when?
