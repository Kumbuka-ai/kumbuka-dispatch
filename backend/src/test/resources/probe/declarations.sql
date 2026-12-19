-- Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
-- SPDX-License-Identifier: AGPL-3.0-only
-- This file is part of Kumbuka and is licensed under the GNU Affero
-- General Public License v3.0 only. See the LICENSE file in the
-- repository root for the full licence text.

-- The second file of database.after: the selector the probes commission under,
-- declared in the scopes they address, and the object the fixture names as
-- invisible to the writer.
--
-- A selector is usable only with an active seeded definition version, and
-- versions enter the store as seeds, never by a call; a deployment declares
-- them for the scopes that commission, as the integration tests plant them
-- (domain/DefinitionFixture): version 1, seeded and active, requiring neither
-- verdict nor outcome, with the one activity default taking a text. Declared
-- for the visible scope probe-dispatch, for the locked scope locked-dispatch
-- (so that a call there reaches the lock and not the vocabulary), and for
-- tenant B's other-dispatch.
--
-- The invisible object is the first task of instance 1 of tenant B's
-- other-dispatch, in draft, in the rows the service's create writes for it:
-- the instance with its start act, the task at sub 1, and its draft.
--
-- Written as the superuser, past every policy.

DO $$
DECLARE
    pair record;
    sel bigint;
    ver bigint;
BEGIN
    FOR pair IN SELECT * FROM (VALUES
            ('{tenant.a}'::uuid, 'd1500000-0000-4000-8000-0000000000a1'::uuid),
            ('{tenant.a}'::uuid, 'd1500000-0000-4000-8000-0000000000a2'::uuid),
            ('{tenant.b}'::uuid, 'd1500000-0000-4000-8000-0000000000b1'::uuid)) AS p (tenant_id, scope_id)
    LOOP
        INSERT INTO dispatch.selector (tenant_id, scope_id, name)
            VALUES (pair.tenant_id, pair.scope_id, 'sprint') RETURNING id INTO sel;
        INSERT INTO dispatch.definition_version (tenant_id, scope_id, selector_id, version,
                verdict_required, outcome_required, state, seed)
            VALUES (pair.tenant_id, pair.scope_id, sel, 1, false, false, 'active', true)
            RETURNING id INTO ver;
        INSERT INTO dispatch.activity (tenant_id, scope_id, definition_version_id, name,
                verdict_required, outcome_required, criteria_required, input_kind, may_ask,
                starts_excluded)
            VALUES (pair.tenant_id, pair.scope_id, ver, 'default', false, false, false,
                'text', true, false);
    END LOOP;
END
$$;

DO $$
DECLARE
    tenant constant uuid := '{tenant.b}';
    scope constant uuid := 'd1500000-0000-4000-8000-0000000000b1';
    sel bigint;
    ver bigint;
    act bigint;
    inst bigint;
    task bigint;
BEGIN
    SELECT s.id INTO sel FROM dispatch.selector s
        WHERE s.tenant_id = tenant AND s.scope_id = scope AND s.name = 'sprint';
    SELECT v.id INTO ver FROM dispatch.definition_version v
        WHERE v.tenant_id = tenant AND v.scope_id = scope AND v.selector_id = sel;
    SELECT a.id INTO act FROM dispatch.activity a
        WHERE a.tenant_id = tenant AND a.scope_id = scope AND a.definition_version_id = ver;
    UPDATE dispatch.selector s SET next_number = 2 WHERE s.id = sel;
    INSERT INTO dispatch.instance (tenant_id, scope_id, selector_id, number, next_sub,
            definition_version_id, state, title, created_at)
        VALUES (tenant, scope, sel, 1, 2, ver, 'running', 'an instance of tenant B', now())
        RETURNING id INTO inst;
    INSERT INTO dispatch.act (tenant_id, scope_id, instance_id, sequence, kind, actor_subject,
            path, at, to_state)
        VALUES (tenant, scope, inst, 1, 'start', '{subject.other}', 'interface', now(),
            'running');
    INSERT INTO dispatch.task (tenant_id, scope_id, instance_id, sub, state, created_at,
            selector_id, instance_number)
        VALUES (tenant, scope, inst, 1, 'draft', now(), sel, 1)
        RETURNING id INTO task;
    INSERT INTO dispatch.draft (tenant_id, scope_id, task_id, title, activity_id, changed_at)
        VALUES (tenant, scope, task, 'a task of tenant B', act, now());
END
$$;
