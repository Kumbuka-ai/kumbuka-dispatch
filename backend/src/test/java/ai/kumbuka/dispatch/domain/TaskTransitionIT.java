/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.platform.PlatformFixture;
import ai.kumbuka.dispatch.surface.InstanceWire;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static ai.kumbuka.dispatch.domain.HoldingFixture.EXECUTOR;
import static ai.kumbuka.dispatch.domain.HoldingFixture.OTHER;
import static ai.kumbuka.dispatch.domain.HoldingFixture.WITHDRAWER;
import static ai.kumbuka.dispatch.domain.HoldingFixture.executing;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Interrupting and closing a task against a running database under the
 * service role (catalogue "Transitions of a task", data model A.5, "Lapses"
 * and A.11, D27): what {@code hold}, {@code resume}, {@code fail}, {@code
 * reject} and {@code withdraw} write, the hold a closing ends and the lapsed
 * holding it leaves, the cascade of a closing of an instance, and every
 * refusal, which writes nothing.
 *
 * <p>Every expectation is written here from the order: the rows are read by
 * SQL as the store holds them, never through the mapping under test; a lapse
 * is a lease end written into the past by the administrator, and a state no
 * call of this service writes yet -- delivered, a question, a park the copy
 * stored -- is set up by SQL as the store would hold it.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class TaskTransitionIT {

    private static final String REMARK = "zz-remark-6114";
    private static final String STALE = "2001-01-01T00:00:00Z";
    private static final String ENDED = "ended_by_act_id";
    private static final String STATE = "state";

    @Inject HoldingService holdings;
    @Inject TransitionService transitions;
    @Inject TaskService tasks;
    @Inject InstanceService instances;

    // -----------------------------------------------------------------------
    // hold
    // -----------------------------------------------------------------------

    @Test
    void hold_for_a_dependency_and_for_something_external_writes_one_act_and_no_lease() {
        for (String reason : List.of("dependency", "external")) {
            TaskAddress task = HoldingFixture.sent(instances, tasks, "hold-" + reason);
            TaskView claimed = HoldingFixture.claim(holdings, EXECUTOR, task);

            TaskView held = hold(task, claimed, reason);

            assertThat(InstanceWire.rows("SELECT hold_reason, to_state, permission FROM "
                    + "dispatch.act WHERE task_id = ? AND kind = 'hold'",
                    HoldingFixture.taskId(task)))
                .as("one act hold with its reason, under dispatch.task.execute")
                .containsExactly(Map.of("hold_reason", reason, "to_state", "on_hold",
                    "permission", "dispatch.task.execute"));
            assertThat(HoldingFixture.taskRow(task)).containsEntry(STATE, "on_hold")
                .containsEntry("hold_reason", reason);
            assertThat(HoldingFixture.holdingRows(task)).extracting(row -> row.get(ENDED))
                .as("the holding stays open").containsExactly((Object) null);
            assertThat(HoldingFixture.rows("lease", task))
                .as("no lease beside the claim's: a lease runs only while the task is active")
                .isEqualTo(1);
            assertThat(List.of(held.state(), String.valueOf(held.standing().holdReason())))
                .containsExactly("on_hold", reason);
        }
    }

    @Test
    void a_held_task_whose_last_lease_ended_reads_on_hold_with_its_holder() {
        TaskAddress task = HoldingFixture.sent(instances, tasks, "hold-no-lapse");
        TaskView claimed = HoldingFixture.claim(holdings, EXECUTOR, task);
        TaskView held = hold(task, claimed, "external");
        HoldingFixture.lapse(task);
        Map<String, Long> before = DefinitionFixture.rowCounts();

        TaskView read = holdings.standing(EXECUTOR, task, InstanceWire.SCOPE).orElseThrow();
        assertThat(List.of(read.state(), String.valueOf(read.standing().holdReason())))
            .as("no lapse reaches a task on hold").containsExactly("on_hold", "external");
        assertThat(read.open()).as("and its holder keeps its calls")
            .containsExactly(TaskCall.RESUME, TaskCall.FAIL);
        assertRefused(() -> transitions.fail(OTHER, task, InstanceWire.SCOPE,
                new TransitionService.Fail(claimed.standing().receipt(), held.conflictToken(),
                    REMARK), executing(OTHER)),
            DispatchException.Reason.CLAIM_HELD);
        Instant at = Instant.parse("2026-11-29T10:00:00Z");
        assertThat(EffectiveState.of("active", null, false,
                List.of(new EffectiveState.Line(false, at.minusSeconds(60))), at).state())
            .as("RED STATE, observed: a derivation that ignores the stored state lapses the "
                + "same holding and opens the task")
            .isEqualTo("open");
        assertThat(DefinitionFixture.rowCounts()).isEqualTo(before);
    }

    // -----------------------------------------------------------------------
    // resume
    // -----------------------------------------------------------------------

    @Test
    void resume_refers_to_the_youngest_hold_and_writes_a_lease_of_thirty_minutes_or_as_named() {
        TaskAddress task = HoldingFixture.sent(instances, tasks, "resume");
        TaskView claimed = HoldingFixture.claim(holdings, EXECUTOR, task);
        String receipt = claimed.standing().receipt();

        TaskView resumed = resume(task, receipt, hold(task, claimed, "dependency")
            .conflictToken(), null);
        assertThat(InstanceWire.rows("SELECT refers_to_act_id, to_state FROM dispatch.act "
                + "WHERE task_id = ? AND kind = 'resume'", HoldingFixture.taskId(task)))
            .as("the act resume refers to the act hold")
            .containsExactly(Map.of("refers_to_act_id", HoldingFixture.actOf(task, "hold"),
                "to_state", "active"));
        assertThat(leaseAfter(task, "resume")).as("thirty minutes after the act")
            .isEqualTo(Duration.ofMinutes(30));
        assertThat(HoldingFixture.taskRow(task)).containsEntry(STATE, "active")
            .containsEntry("hold_reason", null);
        assertThat(resumed.standing().leaseExpiresAt()).as("the answer carries the new end")
            .isEqualTo(youngestLeaseEnd(task));

        TaskView again = transitions.hold(EXECUTOR, task, InstanceWire.SCOPE,
            new TransitionService.Hold(receipt, resumed.conflictToken(), "external", null),
            executing(EXECUTOR));
        resume(task, receipt, again.conflictToken(), Duration.ofHours(2));
        assertThat(InstanceWire.single("SELECT refers_to_act_id FROM dispatch.act WHERE "
                + "task_id = ? AND kind = 'resume' ORDER BY id DESC LIMIT 1",
                HoldingFixture.taskId(task)))
            .as("the second resume refers to the youngest hold")
            .isEqualTo(InstanceWire.single("SELECT id FROM dispatch.act WHERE task_id = ? "
                + "AND kind = 'hold' ORDER BY id DESC LIMIT 1", HoldingFixture.taskId(task)));
        assertThat(leaseAfter(task, "resume")).as("as named").isEqualTo(Duration.ofHours(2));
        assertThat(List.of(HoldingFixture.rows("holding", task), HoldingFixture.rows("lease",
                task)))
            .as("one holding, the leases of the claim and of the two resumes")
            .containsExactly(1L, 3L);
    }

    @Test
    void resume_is_refused_on_a_question_a_parked_task_and_an_active_one_and_writes_nothing() {
        TaskAddress question = HoldingFixture.sent(instances, tasks, "resume-question");
        TaskView asked = HoldingFixture.claim(holdings, EXECUTOR, question);
        TaskView held = hold(question, asked, "dependency");
        PlatformFixture.run("UPDATE dispatch.task SET hold_reason = 'question' WHERE id = "
            + HoldingFixture.taskId(question));
        TaskAddress active = HoldingFixture.sent(instances, tasks, "resume-active");
        TaskView claimed = HoldingFixture.claim(holdings, EXECUTOR, active);
        TaskAddress parked = HoldingFixture.sent(instances, tasks, "resume-parked");
        String lastReceipt = park(parked);
        Map<String, Long> before = DefinitionFixture.rowCounts();

        assertRefused(() -> resume(question, asked.standing().receipt(),
            HoldingFixture.token(holdings, question), null),
            DispatchException.Reason.TRANSITION_NOT_PERMITTED);
        assertRefused(() -> resume(parked, lastReceipt, HoldingFixture.token(holdings, parked),
            null), DispatchException.Reason.TRANSITION_NOT_PERMITTED);
        assertRefused(() -> resume(active, claimed.standing().receipt(), claimed.conflictToken(),
            null), DispatchException.Reason.TRANSITION_NOT_PERMITTED);

        assertThat(DefinitionFixture.rowCounts()).as("no refusal wrote anything")
            .isEqualTo(before);
        assertThat(held.state()).as("RED STATE, observed: the same task was on hold for a "
            + "dependency, which a resume continues").isEqualTo("on_hold");
    }

    // -----------------------------------------------------------------------
    // fail
    // -----------------------------------------------------------------------

    @Test
    void fail_closes_an_active_and_a_held_task_as_failed_and_its_act_ends_the_holding() {
        TaskAddress active = HoldingFixture.sent(instances, tasks, "fail-active");
        TaskView claimed = HoldingFixture.claim(holdings, EXECUTOR, active);
        fail(active, claimed.standing().receipt(), claimed.conflictToken());

        TaskAddress onHold = HoldingFixture.sent(instances, tasks, "fail-on-hold");
        TaskView taken = HoldingFixture.claim(holdings, EXECUTOR, onHold);
        TaskView held = hold(onHold, taken, "external");
        fail(onHold, taken.standing().receipt(), held.conflictToken());

        for (TaskAddress task : List.of(active, onHold)) {
            long act = HoldingFixture.actOf(task, "fail");
            assertThat(HoldingFixture.closingRow(task)).as("closed as failed")
                .containsEntry(STATE, "closed").containsEntry("resolution", "failed")
                .containsEntry("hold_reason", null).containsEntry("parked", false);
            assertThat(HoldingFixture.holdingRows(task)).extracting(row -> row.get(ENDED))
                .as("the act fail ended the holding (D27)").containsExactly(act);
            assertThat(InstanceWire.rows("SELECT kind, body FROM dispatch.content "
                    + "WHERE act_id = ?", act))
                .as("the remark is the content of the act")
                .containsExactly(Map.of("kind", "remark", "body", REMARK));
        }
    }

    @Test
    void fail_on_a_parked_task_is_refused_as_without_a_hold_and_writes_nothing() {
        TaskAddress parked = HoldingFixture.sent(instances, tasks, "fail-parked");
        String lastReceipt = park(parked);
        String token = HoldingFixture.token(holdings, parked);
        Map<String, Long> before = DefinitionFixture.rowCounts();

        assertRefused(() -> fail(parked, lastReceipt, token),
            DispatchException.Reason.LEASE_LAPSED);
        assertRefused(() -> transitions.fail(OTHER, parked, InstanceWire.SCOPE,
                new TransitionService.Fail(lastReceipt, token, REMARK), executing(OTHER)),
            DispatchException.Reason.CLAIM_REQUIRED);
        assertThat(DefinitionFixture.rowCounts()).isEqualTo(before);
        assertThat(HoldingFixture.closingRow(parked)).as("the parked task stays as it was")
            .containsEntry(STATE, "active").containsEntry("resolution", null);
    }

    // -----------------------------------------------------------------------
    // reject
    // -----------------------------------------------------------------------

    @Test
    void reject_closes_an_open_a_lapsed_and_a_deferred_task_as_rejected() {
        TaskAddress open = HoldingFixture.sent(instances, tasks, "reject-open");
        reject(EXECUTOR, open, HoldingFixture.token(holdings, open));

        TaskAddress lapsed = HoldingFixture.sent(instances, tasks, "reject-lapsed");
        HoldingFixture.claim(holdings, OTHER, lapsed);
        HoldingFixture.lapse(lapsed);
        reject(EXECUTOR, lapsed, HoldingFixture.token(holdings, lapsed));

        TaskAddress deferred = HoldingFixture.sent(instances, tasks, "reject-deferred");
        TaskView claimed = HoldingFixture.claim(holdings, OTHER, deferred);
        TaskView put = holdings.defer(OTHER, deferred, InstanceWire.SCOPE,
            new HoldingService.Defer(claimed.standing().receipt(), claimed.conflictToken(),
                Instant.parse("2099-01-01T00:00:00Z"), null), executing(OTHER));
        assertThat(put.standing().deferralPending()).isTrue();
        reject(EXECUTOR, deferred, put.conflictToken());

        for (TaskAddress task : List.of(open, lapsed, deferred)) {
            assertThat(HoldingFixture.closingRow(task)).as("closed as rejected")
                .containsEntry(STATE, "closed").containsEntry("resolution", "rejected")
                .containsEntry("not_before", null);
            assertThat(InstanceWire.rows("SELECT c.body FROM dispatch.content c JOIN "
                    + "dispatch.act a ON a.id = c.act_id WHERE a.task_id = ? "
                    + "AND a.kind = 'reject'", HoldingFixture.taskId(task)))
                .containsExactly(Map.of("body", REMARK));
        }
        assertThat(HoldingFixture.holdingRows(lapsed)).extracting(row -> row.get(ENDED))
            .as("the lapsed holding keeps its empty ending act").containsExactly((Object) null);
    }

    @Test
    void reject_is_refused_on_an_active_task_a_draft_and_a_closed_one_and_writes_nothing() {
        TaskAddress active = HoldingFixture.sent(instances, tasks, "reject-active");
        TaskView claimed = HoldingFixture.claim(holdings, EXECUTOR, active);
        TaskView draft = HoldingFixture.drafted(instances, tasks, "reject-draft");
        TaskAddress closed = HoldingFixture.sent(instances, tasks, "reject-closed");
        reject(EXECUTOR, closed, HoldingFixture.token(holdings, closed));
        Map<String, Long> before = DefinitionFixture.rowCounts();

        assertRefused(() -> reject(EXECUTOR, active, claimed.conflictToken()),
            DispatchException.Reason.TRANSITION_NOT_PERMITTED);
        assertRefused(() -> reject(OTHER, active, claimed.conflictToken()),
            DispatchException.Reason.TRANSITION_NOT_PERMITTED);
        assertRefused(() -> reject(EXECUTOR, draft.address(), draft.conflictToken()),
            DispatchException.Reason.TRANSITION_NOT_PERMITTED);
        assertRefused(() -> reject(EXECUTOR, closed, HoldingFixture.token(holdings, closed)),
            DispatchException.Reason.TRANSITION_NOT_PERMITTED);
        assertThat(DefinitionFixture.rowCounts()).isEqualTo(before);
        assertThat(HoldingFixture.taskRow(active).get(STATE)).isEqualTo("active");
    }

    // -----------------------------------------------------------------------
    // withdraw
    // -----------------------------------------------------------------------

    @Test
    void withdraw_closes_an_open_active_held_and_delivered_task_and_ends_the_hold_that_stands() {
        TaskAddress open = HoldingFixture.sent(instances, tasks, "withdraw-open");
        TaskAddress active = HoldingFixture.sent(instances, tasks, "withdraw-active");
        HoldingFixture.claim(holdings, EXECUTOR, active);
        TaskAddress onHold = HoldingFixture.sent(instances, tasks, "withdraw-on-hold");
        hold(onHold, HoldingFixture.claim(holdings, EXECUTOR, onHold), "dependency");
        TaskAddress delivered = HoldingFixture.sent(instances, tasks, "withdraw-delivered");
        HoldingFixture.claim(holdings, EXECUTOR, delivered);
        PlatformFixture.run("UPDATE dispatch.task SET state = 'delivered' WHERE id = "
            + HoldingFixture.taskId(delivered));

        for (TaskAddress task : List.of(open, active, onHold, delivered)) {
            TaskView withdrawn = withdraw(task, HoldingFixture.token(holdings, task), REMARK);
            assertThat(withdrawn.resolution()).isEqualTo("withdrawn");
            assertThat(HoldingFixture.closingRow(task)).containsEntry(STATE, "closed")
                .containsEntry("resolution", "withdrawn").containsEntry("hold_reason", null);
            assertThat(InstanceWire.rows("SELECT refers_to_act_id, permission FROM dispatch.act "
                    + "WHERE task_id = ? AND kind = 'withdraw'", HoldingFixture.taskId(task)))
                .as("its act refers to no act, under dispatch.task.withdraw")
                .containsExactly(nullAnd("refers_to_act_id", "permission",
                    "dispatch.task.withdraw"));
        }
        assertThat(HoldingFixture.holdingRows(open)).as("an open task has no holding").isEmpty();
        for (TaskAddress task : List.of(active, onHold, delivered)) {
            assertThat(HoldingFixture.holdingRows(task)).extracting(row -> row.get(ENDED))
                .as("the hold that stood ended with the withdraw (D27)")
                .containsExactly(HoldingFixture.actOf(task, "withdraw"));
        }
    }

    @Test
    void only_withdraw_takes_a_parked_task_out_and_its_lapsed_holdings_keep_no_ending_act() {
        TaskAddress parked = HoldingFixture.sent(instances, tasks, "withdraw-parked");
        park(parked);
        assertThat(HoldingFixture.holdingRows(parked)).extracting(row -> row.get(ENDED))
            .as("RED STATE, observed: before the withdraw the youngest lapsed holding is an open "
                + "row, so a closing that ended the youngest open row would end it")
            .containsOnlyNulls().hasSize(3);

        withdraw(parked, HoldingFixture.token(holdings, parked), null);

        assertThat(HoldingFixture.closingRow(parked)).containsEntry(STATE, "closed")
            .containsEntry("resolution", "withdrawn").containsEntry("parked", false);
        assertThat(HoldingFixture.holdingRows(parked)).extracting(row -> row.get(ENDED))
            .as("a lapsed hold keeps no ending act").containsOnlyNulls().hasSize(3);
    }

    @Test
    void a_park_the_copy_stored_is_closed_by_withdraw_and_parked_is_false() {
        TaskAddress copied = HoldingFixture.sent(instances, tasks, "withdraw-copied");
        PlatformFixture.run("UPDATE dispatch.task SET state = 'on_hold', hold_reason = "
            + "'external', parked = true WHERE id = " + HoldingFixture.taskId(copied));
        assertThat(HoldingFixture.taskRow(copied).get("parked"))
            .as("RED STATE, observed: the store holds the task parked").isEqualTo(true);

        withdraw(copied, HoldingFixture.token(holdings, copied), null);

        assertThat(HoldingFixture.closingRow(copied)).containsEntry(STATE, "closed")
            .containsEntry("resolution", "withdrawn").containsEntry("hold_reason", null)
            .containsEntry("parked", false);
    }

    @Test
    void withdraw_is_refused_on_a_draft_and_a_closed_task_and_writes_nothing() {
        TaskView draft = HoldingFixture.drafted(instances, tasks, "withdraw-draft");
        TaskAddress closed = HoldingFixture.sent(instances, tasks, "withdraw-closed");
        withdraw(closed, HoldingFixture.token(holdings, closed), null);
        Map<String, Long> before = DefinitionFixture.rowCounts();

        assertRefused(() -> withdraw(draft.address(), draft.conflictToken(), null),
            DispatchException.Reason.TRANSITION_NOT_PERMITTED);
        assertRefused(() -> withdraw(closed, HoldingFixture.token(holdings, closed), null),
            DispatchException.Reason.TRANSITION_NOT_PERMITTED);
        assertThat(DefinitionFixture.rowCounts()).isEqualTo(before);
    }

    // -----------------------------------------------------------------------
    // The token, on each of the five
    // -----------------------------------------------------------------------

    @Test
    void a_stale_and_a_missing_token_are_refused_on_each_of_the_five_and_write_nothing() {
        TaskAddress active = HoldingFixture.sent(instances, tasks, "token-active");
        TaskView claimed = HoldingFixture.claim(holdings, EXECUTOR, active);
        String receipt = claimed.standing().receipt();
        TaskAddress onHold = HoldingFixture.sent(instances, tasks, "token-on-hold");
        TaskView taken = HoldingFixture.claim(holdings, EXECUTOR, onHold);
        hold(onHold, taken, "dependency");
        TaskAddress open = HoldingFixture.sent(instances, tasks, "token-open");
        Map<String, Long> before = DefinitionFixture.rowCounts();

        for (String token : new String[] {STALE, null}) {
            DispatchException.Reason reason = token == null
                ? DispatchException.Reason.CONFLICT_TOKEN_MISSING
                : DispatchException.Reason.CONFLICT_TOKEN_STALE;
            assertRefused(() -> transitions.hold(EXECUTOR, active, InstanceWire.SCOPE,
                new TransitionService.Hold(receipt, token, "external", null),
                executing(EXECUTOR)), reason);
            assertRefused(() -> resume(onHold, taken.standing().receipt(), token, null), reason);
            assertRefused(() -> fail(active, receipt, token), reason);
            assertRefused(() -> reject(EXECUTOR, open, token), reason);
            assertRefused(() -> withdraw(open, token, null), reason);
        }
        assertThat(DefinitionFixture.rowCounts()).as("no refusal wrote anything")
            .isEqualTo(before);
        assertThat(withdraw(open, HoldingFixture.token(holdings, open), null).state())
            .as("RED STATE, observed: under the current token the withdraw is taken")
            .isEqualTo("closed");
    }

    // -----------------------------------------------------------------------
    // The cascade of a closing of an instance
    // -----------------------------------------------------------------------

    @Test
    void the_cascade_of_conclude_and_instance_withdraw_ends_the_hold_by_the_cascaded_act() {
        TaskAddress active = HoldingFixture.sent(instances, tasks, "cascade-conclude");
        HoldingFixture.claim(holdings, EXECUTOR, active);
        TaskAddress onHold = HoldingFixture.sent(instances, tasks, "cascade-withdraw");
        hold(onHold, HoldingFixture.claim(holdings, EXECUTOR, onHold), "external");
        TaskAddress lapsed = HoldingFixture.sent(instances, tasks, "cascade-lapsed");
        HoldingFixture.claim(holdings, EXECUTOR, lapsed);
        HoldingFixture.lapse(lapsed);
        assertThat(HoldingFixture.holdingRows(active)).extracting(row -> row.get(ENDED))
            .as("RED STATE, observed: before the closing the hold is an open row, which a "
                + "cascade without the step leaves open")
            .containsExactly((Object) null);

        close(active, Instance.Resolution.CONCLUDED);
        close(onHold, Instance.Resolution.WITHDRAWN);
        close(lapsed, Instance.Resolution.CONCLUDED);

        for (TaskAddress task : List.of(active, onHold)) {
            long cascaded = HoldingFixture.actOf(task, "withdraw");
            assertThat(HoldingFixture.holdingRows(task)).extracting(row -> row.get(ENDED))
                .as("the cascaded withdraw ended the hold (D27)").containsExactly(cascaded);
            assertThat(InstanceWire.single("SELECT refers_to_act_id FROM dispatch.act "
                    + "WHERE id = ?", cascaded))
                .as("and refers to the closing act").isEqualTo(closingAct(task));
            assertThat(HoldingFixture.closingRow(task)).containsEntry(STATE, "closed")
                .containsEntry("resolution", "withdrawn");
        }
        assertThat(HoldingFixture.holdingRows(lapsed)).extracting(row -> row.get(ENDED))
            .as("a lapsed holding keeps its empty ending act").containsExactly((Object) null);
    }

    // -----------------------------------------------------------------------

    private TaskView hold(TaskAddress task, TaskView claimed, String reason) {
        return transitions.hold(EXECUTOR, task, InstanceWire.SCOPE,
            new TransitionService.Hold(claimed.standing().receipt(), claimed.conflictToken(),
                reason, null), executing(EXECUTOR));
    }

    private TaskView resume(TaskAddress task, String receipt, @Nullable String token,
                            @Nullable Duration duration) {
        return transitions.resume(EXECUTOR, task, InstanceWire.SCOPE,
            new TransitionService.Resume(receipt, token, duration), executing(EXECUTOR));
    }

    private TaskView fail(TaskAddress task, String receipt, @Nullable String token) {
        return transitions.fail(EXECUTOR, task, InstanceWire.SCOPE,
            new TransitionService.Fail(receipt, token, REMARK), executing(EXECUTOR));
    }

    private TaskView reject(Actor actor, TaskAddress task, @Nullable String token) {
        return transitions.reject(actor, task, InstanceWire.SCOPE,
            new TransitionService.Reject(token, REMARK), executing(actor));
    }

    private TaskView withdraw(TaskAddress task, @Nullable String token, @Nullable String remark) {
        return transitions.withdraw(WITHDRAWER, task, InstanceWire.SCOPE,
            new TransitionService.Withdraw(token, remark),
            HoldingFixture.provenance(WITHDRAWER, DispatchPermission.TASK_WITHDRAW));
    }

    /** Three claims, each lapsed: the task is parked. Answers the receipt of the third. */
    private String park(TaskAddress task) {
        String receipt = null;
        for (Actor executor : List.of(OTHER, OTHER, EXECUTOR)) {
            receipt = HoldingFixture.claim(holdings, executor, task).standing().receipt();
            HoldingFixture.lapse(task);
        }
        return receipt;
    }

    /** Closes the instance of a task, confirming its unfinished task as the refusal asks. */
    private void close(TaskAddress task, Instance.Resolution how) {
        String token = ((Timestamp) InstanceWire.rows("SELECT max(at) AS at FROM dispatch.act "
            + "WHERE instance_id = ? AND task_id IS NULL",
            InstanceWire.instanceId(task.instance().complete())).get(0).get("at"))
            .toInstant().toString();
        DispatchPermission permission = how == Instance.Resolution.CONCLUDED
            ? DispatchPermission.INSTANCE_CONCLUDE : DispatchPermission.INSTANCE_WITHDRAW;
        Actor closer = new Actor(InstanceWire.SUBJECT, permission);
        Provenance closing = HoldingFixture.provenance(closer, permission);
        String confirmation = null;
        try {
            instances.close(closer, task.instance(), InstanceWire.SCOPE, how,
                new InstanceService.Closing(token, null, "the return", null, null, null), closing);
        } catch (DispatchException refused) {
            confirmation = refused.confirmation().orElseThrow();
        }
        instances.close(closer, task.instance(), InstanceWire.SCOPE, how,
            new InstanceService.Closing(token, confirmation, "the return", null, null, null),
            closing);
    }

    /** The closing act of the instance of a task. */
    private static long closingAct(TaskAddress task) {
        return InstanceWire.single("SELECT id FROM dispatch.act WHERE instance_id = ? "
            + "AND task_id IS NULL AND to_state = 'closed'",
            InstanceWire.instanceId(task.instance().complete()));
    }

    /** How long after its act the youngest lease of the task's acts of a kind ends. */
    private static Duration leaseAfter(TaskAddress task, String kind) {
        Map<String, Object> row = InstanceWire.rows("SELECT a.at, l.expires_at FROM dispatch.lease l "
            + "JOIN dispatch.act a ON a.id = l.act_id WHERE a.task_id = ? AND a.kind = ? "
            + "ORDER BY l.id DESC LIMIT 1", HoldingFixture.taskId(task), kind).get(0);
        return Duration.between(((Timestamp) row.get("at")).toInstant(),
            ((Timestamp) row.get("expires_at")).toInstant());
    }

    /** The end of the youngest lease of the task, as the store holds it. */
    private static Instant youngestLeaseEnd(TaskAddress task) {
        return ((Timestamp) InstanceWire.rows("SELECT l.expires_at FROM dispatch.lease l JOIN "
            + "dispatch.holding h ON h.id = l.holding_id WHERE h.task_id = ? "
            + "ORDER BY l.id DESC LIMIT 1", HoldingFixture.taskId(task)).get(0)
            .get("expires_at")).toInstant();
    }

    private static Map<String, Object> nullAnd(String nullColumn, String column, Object value) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put(nullColumn, null);
        row.put(column, value);
        return row;
    }

    private static void assertRefused(Runnable call, DispatchException.Reason reason) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(DispatchException.class,
            refused -> assertThat(refused.reason()).isEqualTo(reason));
    }
}
