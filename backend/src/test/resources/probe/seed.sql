-- Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
-- SPDX-License-Identifier: AGPL-3.0-only
-- This file is part of Kumbuka and is licensed under the GNU Affero
-- General Public License v3.0 only. See the LICENSE file in the
-- repository root for the full licence text.

-- The last file of database.after: rows of both tenants in every tenant-bound
-- table of the schema dispatch (the store line, V1 to V11), so that the
-- database probes tell a policy apart from an empty table. Each tenant's seed
-- lies in a scope of its own that no probe lists: seed-dispatch for tenant A,
-- seed-other-dispatch for tenant B.
--
-- One block, run once per tenant: a declared selector with its definition
-- (acts, tag, enumeration, activity, outcome label, control fields, contract
-- field), one running instance with its start, a task that ran through send,
-- claim, ask, answer and deliver with every row those acts leave (commission,
-- criteria, texts, free fields, holding, receipt, lease, elicitation, delivery,
-- appendix, field values and lists, the instance's values in force, its return
-- and a reference, an idempotency key), and a second task in draft with its
-- workspace. The rows satisfy the store's constraints; they are data for the
-- policies to be measured on, not a history the service is asked to replay.
--
-- Written as the superuser, past every policy, after directory.sql and
-- declarations.sql.

DO $$
DECLARE
    seed record;
    sel bigint; ver bigint; act_def bigint; enum_id bigint; enum_val bigint;
    activity_id bigint; label_id bigint; field_choice bigint; field_list_id_cf bigint;
    inst bigint; worked bigint; drafted bigint;
    a_start bigint; a_send bigint; a_claim bigint; a_ask bigint; a_answer bigint; a_deliver bigint;
    comm bigint; crit bigint; hold_id bigint; deliv bigint; dcrit bigint;
    question bigint; opt bigint; answer_id bigint; fv bigint; fl bigint; dr bigint; dcr bigint;
BEGIN
    FOR seed IN SELECT * FROM (VALUES
            ('{tenant.a}'::uuid, 'd1500000-0000-4000-8000-0000000000a3'::uuid, '{subject.writer}'),
            ('{tenant.b}'::uuid, 'd1500000-0000-4000-8000-0000000000b3'::uuid, '{subject.other}'))
            AS s (tenant_id, scope_id, subject)
    LOOP
        -- The definition.
        INSERT INTO dispatch.selector (tenant_id, scope_id, name, next_number)
            VALUES (seed.tenant_id, seed.scope_id, 'sprint', 2) RETURNING id INTO sel;
        INSERT INTO dispatch.definition_version (tenant_id, scope_id, selector_id, version,
                verdict_required, outcome_required, state, seed, activated_at)
            VALUES (seed.tenant_id, seed.scope_id, sel, 1, false, false, 'active', true, now())
            RETURNING id INTO ver;
        INSERT INTO dispatch.definition_act (tenant_id, scope_id, definition_version_id, sequence,
                kind, actor_subject, path, at)
            VALUES (seed.tenant_id, seed.scope_id, ver, 1, 'define', seed.subject, 'interface', now()),
                   (seed.tenant_id, seed.scope_id, ver, 2, 'activate', seed.subject, 'interface', now());
        INSERT INTO dispatch.definition_tag (tenant_id, scope_id, definition_version_id, tag_id)
            VALUES (seed.tenant_id, seed.scope_id, ver, gen_random_uuid());
        INSERT INTO dispatch.enumeration (tenant_id, scope_id, definition_version_id, name)
            VALUES (seed.tenant_id, seed.scope_id, ver, 'priority') RETURNING id INTO enum_id;
        INSERT INTO dispatch.enumeration_value (tenant_id, scope_id, enumeration_id, value, ordinal)
            VALUES (seed.tenant_id, seed.scope_id, enum_id, 'high', 1) RETURNING id INTO enum_val;
        INSERT INTO dispatch.activity (tenant_id, scope_id, definition_version_id, name,
                verdict_required, outcome_required, criteria_required, input_kind, may_ask,
                starts_excluded)
            VALUES (seed.tenant_id, seed.scope_id, ver, 'default', false, false, false, 'text',
                true, false)
            RETURNING id INTO activity_id;
        INSERT INTO dispatch.outcome_label (tenant_id, scope_id, activity_id, label, ordinal)
            VALUES (seed.tenant_id, seed.scope_id, activity_id, 'done', 1) RETURNING id INTO label_id;
        INSERT INTO dispatch.control_field (tenant_id, scope_id, definition_version_id, name, type,
                enumeration_id, many)
            VALUES (seed.tenant_id, seed.scope_id, ver, 'priority', 'choice', enum_id, false)
            RETURNING id INTO field_choice;
        INSERT INTO dispatch.control_field (tenant_id, scope_id, definition_version_id, name, type,
                many)
            VALUES (seed.tenant_id, seed.scope_id, ver, 'notes', 'text', true)
            RETURNING id INTO field_list_id_cf;
        INSERT INTO dispatch.contract_field (tenant_id, scope_id, definition_version_id,
                activity_id, control_field_id, required)
            VALUES (seed.tenant_id, seed.scope_id, ver, activity_id, field_choice, false);

        -- The instance and its tasks.
        INSERT INTO dispatch.instance (tenant_id, scope_id, selector_id, number, next_sub,
                definition_version_id, state, title, created_at)
            VALUES (seed.tenant_id, seed.scope_id, sel, 1, 3, ver, 'running', 'seed', now())
            RETURNING id INTO inst;
        INSERT INTO dispatch.task (tenant_id, scope_id, instance_id, sub, title, activity_id,
                state, created_at, selector_id, instance_number)
            VALUES (seed.tenant_id, seed.scope_id, inst, 1, 'a worked task', activity_id,
                'delivered', now(), sel, 1)
            RETURNING id INTO worked;
        INSERT INTO dispatch.task (tenant_id, scope_id, instance_id, sub, state, created_at,
                selector_id, instance_number)
            VALUES (seed.tenant_id, seed.scope_id, inst, 2, 'draft', now(), sel, 1)
            RETURNING id INTO drafted;

        -- The acts.
        INSERT INTO dispatch.act (tenant_id, scope_id, instance_id, sequence, kind, actor_subject,
                path, at, to_state)
            VALUES (seed.tenant_id, seed.scope_id, inst, 1, 'start', seed.subject, 'interface',
                now(), 'running') RETURNING id INTO a_start;
        INSERT INTO dispatch.act (tenant_id, scope_id, instance_id, sequence, task_id, kind,
                actor_subject, path, at, to_state)
            VALUES (seed.tenant_id, seed.scope_id, inst, 2, worked, 'send', seed.subject,
                'interface', now(), 'open') RETURNING id INTO a_send;
        INSERT INTO dispatch.act (tenant_id, scope_id, instance_id, sequence, task_id, kind,
                actor_subject, path, at, to_state)
            VALUES (seed.tenant_id, seed.scope_id, inst, 3, worked, 'claim', seed.subject,
                'interface', now(), 'active') RETURNING id INTO a_claim;
        INSERT INTO dispatch.act (tenant_id, scope_id, instance_id, sequence, task_id, kind,
                actor_subject, path, at, to_state, human_required)
            VALUES (seed.tenant_id, seed.scope_id, inst, 4, worked, 'ask', seed.subject,
                'interface', now(), 'on_hold', false) RETURNING id INTO a_ask;
        INSERT INTO dispatch.act (tenant_id, scope_id, instance_id, sequence, task_id, kind,
                actor_subject, path, at, to_state, answer_outcome)
            VALUES (seed.tenant_id, seed.scope_id, inst, 5, worked, 'answer', seed.subject,
                'interface', now(), 'active', 'answered') RETURNING id INTO a_answer;
        INSERT INTO dispatch.act (tenant_id, scope_id, instance_id, sequence, task_id, kind,
                actor_subject, path, at, to_state)
            VALUES (seed.tenant_id, seed.scope_id, inst, 6, worked, 'deliver', seed.subject,
                'interface', now(), 'delivered') RETURNING id INTO a_deliver;

        -- The commission and its texts.
        INSERT INTO dispatch.commission (tenant_id, scope_id, act_id, title, activity_id,
                instance_id)
            VALUES (seed.tenant_id, seed.scope_id, a_send, 'a worked task', activity_id, inst)
            RETURNING id INTO comm;
        INSERT INTO dispatch.commission_criterion (tenant_id, scope_id, commission_id, identifier,
                ordinal)
            VALUES (seed.tenant_id, seed.scope_id, comm, 'seeded', 1) RETURNING id INTO crit;
        INSERT INTO dispatch.content (tenant_id, scope_id, act_id, kind, media_type, body)
            VALUES (seed.tenant_id, seed.scope_id, a_send, 'commission', 'text/markdown',
                'the seeded commission');
        INSERT INTO dispatch.content (tenant_id, scope_id, act_id, kind, commission_criterion_id,
                media_type, body)
            VALUES (seed.tenant_id, seed.scope_id, a_send, 'criterion', crit, 'text/markdown',
                'the seeded criterion');
        INSERT INTO dispatch.free_fields (tenant_id, scope_id, act_id, document)
            VALUES (seed.tenant_id, seed.scope_id, a_send, '{"seeded": true}'::jsonb);

        -- The hold of the task.
        INSERT INTO dispatch.holding (tenant_id, scope_id, task_id, claim_act_id)
            VALUES (seed.tenant_id, seed.scope_id, worked, a_claim) RETURNING id INTO hold_id;
        INSERT INTO dispatch.receipt (tenant_id, scope_id, holding_id, receipt_hash, issued_at)
            VALUES (seed.tenant_id, seed.scope_id, hold_id, md5(seed.scope_id::text), now());
        INSERT INTO dispatch.lease (tenant_id, scope_id, holding_id, act_id, expires_at)
            VALUES (seed.tenant_id, seed.scope_id, hold_id, a_claim, now() + interval '1 hour');

        -- The question and its answer.
        INSERT INTO dispatch.elicitation_question (tenant_id, scope_id, ask_act_id, identifier,
                ordinal, selection, free_text_admitted, required)
            VALUES (seed.tenant_id, seed.scope_id, a_ask, 'which', 1, 'one', false, true)
            RETURNING id INTO question;
        INSERT INTO dispatch.elicitation_option (tenant_id, scope_id, question_id, identifier,
                label, ordinal)
            VALUES (seed.tenant_id, seed.scope_id, question, 'this', 'this one', 1)
            RETURNING id INTO opt;
        INSERT INTO dispatch.elicitation_answer (tenant_id, scope_id, answer_act_id, question_id)
            VALUES (seed.tenant_id, seed.scope_id, a_answer, question) RETURNING id INTO answer_id;
        INSERT INTO dispatch.elicitation_answer_option (tenant_id, scope_id, answer_id,
                question_id, option_id)
            VALUES (seed.tenant_id, seed.scope_id, answer_id, question, opt);
        INSERT INTO dispatch.elicitation_content (tenant_id, scope_id, act_id, kind, question_id,
                media_type, body)
            VALUES (seed.tenant_id, seed.scope_id, a_ask, 'question', question, 'text/markdown',
                'which one?');
        INSERT INTO dispatch.elicitation_content (tenant_id, scope_id, act_id, kind, answer_id,
                media_type, body)
            VALUES (seed.tenant_id, seed.scope_id, a_answer, 'answer', answer_id, 'text/markdown',
                'this one');

        -- The delivery and what it wrote.
        INSERT INTO dispatch.delivery (tenant_id, scope_id, act_id, verdict, outcome_label_id)
            VALUES (seed.tenant_id, seed.scope_id, a_deliver, 'green', label_id)
            RETURNING id INTO deliv;
        INSERT INTO dispatch.delivery_criterion (tenant_id, scope_id, delivery_id,
                commission_criterion_id, status)
            VALUES (seed.tenant_id, seed.scope_id, deliv, crit, 'met') RETURNING id INTO dcrit;
        INSERT INTO dispatch.content (tenant_id, scope_id, act_id, kind, media_type, body)
            VALUES (seed.tenant_id, seed.scope_id, a_deliver, 'return', 'text/markdown',
                'the seeded return');
        INSERT INTO dispatch.content (tenant_id, scope_id, act_id, kind, delivery_criterion_id,
                media_type, body)
            VALUES (seed.tenant_id, seed.scope_id, a_deliver, 'criterion_evidence', dcrit,
                'text/markdown', 'the seeded evidence');
        INSERT INTO dispatch.appendix (tenant_id, scope_id, task_id, act_id, ordinal, title,
                media_type, body)
            VALUES (seed.tenant_id, seed.scope_id, worked, a_deliver, 1, 'seeded appendix',
                'text/markdown', 'the seeded appendix');
        INSERT INTO dispatch.field_value (tenant_id, scope_id, act_id, control_field_id,
                value_type, enumeration_id, choice_value_id)
            VALUES (seed.tenant_id, seed.scope_id, a_deliver, field_choice, 'choice', enum_id,
                enum_val)
            RETURNING id INTO fv;
        INSERT INTO dispatch.field_list (tenant_id, scope_id, act_id, control_field_id, value_type)
            VALUES (seed.tenant_id, seed.scope_id, a_deliver, field_list_id_cf, 'text')
            RETURNING id INTO fl;
        INSERT INTO dispatch.field_list_element (tenant_id, scope_id, field_list_id,
                control_field_id, ordinal, value_type, text_value)
            VALUES (seed.tenant_id, seed.scope_id, fl, field_list_id_cf, 0, 'text', 'a note');

        -- The instance's values in force, its return and a reference.
        INSERT INTO dispatch.instance_field_value (tenant_id, scope_id, instance_id,
                control_field_id, field_value_id, choice_value_id, selector_id, instance_number,
                field_name, choice_ordinal)
            VALUES (seed.tenant_id, seed.scope_id, inst, field_choice, fv, enum_val, sel, 1,
                'priority', 1);
        INSERT INTO dispatch.instance_field_member (tenant_id, scope_id, instance_id,
                control_field_id, field_list_id, ordinal, value_type, text_value, selector_id,
                instance_number, field_name)
            VALUES (seed.tenant_id, seed.scope_id, inst, field_list_id_cf, fl, 0, 'text',
                'a note', sel, 1, 'notes');
        INSERT INTO dispatch.instance_return (tenant_id, scope_id, act_id, verdict)
            VALUES (seed.tenant_id, seed.scope_id, a_start, 'green');
        INSERT INTO dispatch.external_reference (tenant_id, scope_id, instance_id, kind, value,
                set_by_act_id)
            VALUES (seed.tenant_id, seed.scope_id, inst, 'reference', 'https://example.invalid/seed',
                a_start);
        INSERT INTO dispatch.idempotency_key (tenant_id, scope_id, caller_subject,
                idempotency_key, task_id, created_at, argument_digest)
            VALUES (seed.tenant_id, seed.scope_id, seed.subject, 'seed', worked, now(), 'seed');

        -- The second task's workspace.
        INSERT INTO dispatch.draft (tenant_id, scope_id, task_id, title, activity_id, changed_at)
            VALUES (seed.tenant_id, seed.scope_id, drafted, 'a task in draft', activity_id, now())
            RETURNING id INTO dr;
        INSERT INTO dispatch.draft_criterion (tenant_id, scope_id, draft_id, identifier, ordinal)
            VALUES (seed.tenant_id, seed.scope_id, dr, 'drafted', 1) RETURNING id INTO dcr;
        INSERT INTO dispatch.draft_free_fields (tenant_id, scope_id, draft_id, document)
            VALUES (seed.tenant_id, seed.scope_id, dr, '{"drafted": true}'::jsonb);
        INSERT INTO dispatch.draft_text (tenant_id, scope_id, draft_id, kind, media_type, body)
            VALUES (seed.tenant_id, seed.scope_id, dr, 'commission', 'text/markdown',
                'the drafted commission');
        INSERT INTO dispatch.draft_text (tenant_id, scope_id, draft_id, kind, draft_criterion_id,
                media_type, body)
            VALUES (seed.tenant_id, seed.scope_id, dr, 'criterion', dcr, 'text/markdown',
                'the drafted criterion');
    END LOOP;
END
$$;
