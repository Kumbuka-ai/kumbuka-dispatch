/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import ai.kumbuka.dispatch.platform.PlatformFixture;
import ai.kumbuka.dispatch.tenancy.SubstrateDatabaseResource;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestIdentityAssociation;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code read_own_text} on both surfaces (REA-0010 D17, D39): whom its
 * admission lets read after its permission, and whom it refuses, and why.
 *
 * <p>Every expectation is written here from the order: the executor's realm
 * role holds {@code dispatch.instance.read-text-own} and the console's {@code
 * dispatch.instance.read-text}, neither the other; the read is admitted for
 * the identity holding the task while its lease runs and for the identity
 * that sent the commission in force; it is refused as {@code CLAIM_HELD} where
 * another holds the task, as {@code CLAIM_ABSENT} where nobody does, where the
 * caller's own lease lapsed -- with a message of its own -- and on a draft,
 * and as {@code ARGUMENT_INVALID} on {@code address} for the address of an
 * instance. A refusal of the admission says where the task stands and carries
 * no text of it. Each refusal stands beside its observed red state: the same
 * part of the same object is read by an identity that may read every text, so
 * the refusal is the admission's and not the object's. The identities are the
 * distinct subjects of {@link SurfaceFixture}, since the admission turns on
 * the subject. The texts a refusal must not carry are marked {@code zz-}.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class ReadOwnTextIT {

    private static final String OWN_TEXT_VERB = "read_own_text";
    private static final String PART = "part";
    private static final String DISPATCH = "dispatch";
    private static final String INPUT = "input";
    private static final String TEXT = "text";
    private static final String TITLE = "title";
    private static final String CLAIM_HELD = "CLAIM_HELD";
    private static final String CLAIM_ABSENT = "CLAIM_ABSENT";
    private static final String ROLE_INSUFFICIENT = "ROLE_INSUFFICIENT";

    private static final String COMMISSION = "zz-commission-7302";
    private static final String INPUT_TEXT = "zz-input-7302";

    @Inject TestIdentityAssociation identity;

    private String selector;
    private String instance;

    @BeforeEach
    void stage() {
        PlatformFixture.grantDirectoryAccess();
        SurfaceFixture.stage();
        SurfaceFixture.asConsole(identity);
        selector = ReadWire.plant("read-own-text");
        instance = address(ReadWire.started(selector,
            Map.of(TITLE, "an instance", INPUT, INPUT_TEXT)));
    }

    // -----------------------------------------------------------------------
    // Admitted
    // -----------------------------------------------------------------------

    @Test
    void the_holder_reads_the_commission_while_its_lease_runs_on_both_surfaces() {
        String task = sent();
        SurfaceFixture.asExecutor(identity);
        claim(task);

        assertCommission(InstanceWire.answer(own(task)));
        Response overRest = ReadWire.rest(task, OWN_TEXT_VERB, Map.of(PART, DISPATCH));
        assertThat(overRest.statusCode()).as(overRest.asString()).isEqualTo(200);
        assertThat(overRest.jsonPath().getList("texts.text", String.class))
            .containsExactly(COMMISSION);
    }

    @Test
    void the_identity_that_sent_the_commission_reads_it_without_holding_the_task() {
        SurfaceFixture.asBoth(identity);
        String task = address(ReadWire.sent(selector, instance, commission()));
        long id = TaskWire.taskId(task);
        assertThat(InstanceWire.rows("SELECT actor_subject FROM dispatch.act "
                + "WHERE task_id = ? AND kind = 'send'", id))
            .as("the identity holding both roles sent the commission")
            .containsExactly(Map.of("actor_subject", SurfaceFixture.BOTH));
        assertThat(InstanceWire.single("SELECT count(*) FROM dispatch.holding WHERE task_id = ?",
            id)).as("and nobody holds the task").isZero();

        assertCommission(InstanceWire.answer(own(task)));
    }

    // -----------------------------------------------------------------------
    // Refused, each beside its red state
    // -----------------------------------------------------------------------

    @Test
    void another_executor_is_refused_as_claim_held_while_the_holder_holds_the_task() {
        String task = sent();
        SurfaceFixture.asExecutor(identity);
        claim(task);

        SurfaceFixture.asOtherExecutor(identity);
        refused(own(task), CLAIM_HELD);
        Response overRest = ReadWire.rest(task, OWN_TEXT_VERB, Map.of(PART, DISPATCH));
        assertThat(overRest.statusCode()).isEqualTo(409);
        assertThat(overRest.jsonPath().getString(InstanceWire.REASON)).isEqualTo(CLAIM_HELD);
        assertThat(overRest.asString()).as("the refusal carries no text of the task")
            .doesNotContain(COMMISSION);

        readByTheConsole(task);
    }

    @Test
    void an_executor_is_refused_as_claim_absent_while_nobody_holds_the_task() {
        String task = sent();
        SurfaceFixture.asExecutor(identity);

        refused(own(task), CLAIM_ABSENT);

        readByTheConsole(task);
    }

    @Test
    void the_holder_whose_lease_lapsed_is_refused_as_claim_absent_with_a_message_of_its_own() {
        String task = sent();
        String unheld = sent();
        SurfaceFixture.asExecutor(identity);
        claim(task);
        assertCommission(InstanceWire.answer(own(task)));

        PlatformFixture.run("UPDATE dispatch.lease SET expires_at = now() - interval '1 minute' "
            + "WHERE holding_id IN (SELECT id FROM dispatch.holding WHERE task_id = "
            + TaskWire.taskId(task) + ")");

        String lapsed = refused(own(task), CLAIM_ABSENT);
        String nobody = refused(own(unheld), CLAIM_ABSENT);
        assertThat(lapsed).as("the caller's own lapse is told apart from nobody holding a task")
            .isNotEqualTo(nobody);

        readByTheConsole(task);
    }

    @Test
    void a_draft_is_refused_as_claim_absent_even_to_the_identity_that_created_it() {
        SurfaceFixture.asBoth(identity);
        String task = address(ReadWire.drafted(selector, instance, commission()));

        refused(own(task), CLAIM_ABSENT);

        readByTheConsole(task);
    }

    @Test
    void the_address_of_an_instance_is_refused_on_address_on_both_surfaces() {
        SurfaceFixture.asExecutor(identity);

        Response overMcp = ReadWire.text(ReadWire.READ_OWN_TEXT, instance, INPUT);
        Map<String, Object> refusal = InstanceWire.refusal(overMcp);
        assertThat(refusal.get(InstanceWire.REASON)).isEqualTo("ARGUMENT_INVALID");
        assertThat(InstanceWire.data(refusal).get("offenders"))
            .isEqualTo(List.of(InstanceWire.ADDRESS));
        assertThat(overMcp.asString()).as("the refusal carries no text of the instance")
            .doesNotContain(INPUT_TEXT);
        Response overRest = ReadWire.rest(instance, OWN_TEXT_VERB, Map.of(PART, INPUT));
        assertThat(overRest.statusCode()).isEqualTo(400);
        assertThat(overRest.jsonPath().getList("data.offenders", String.class))
            .containsExactly(InstanceWire.ADDRESS);
        assertThat(overRest.asString()).doesNotContain(INPUT_TEXT);

        SurfaceFixture.asConsole(identity);
        assertThat(ReadWire.texts(InstanceWire.answer(ReadWire.text(ReadWire.READ_TEXT, instance,
                INPUT)))).extracting(text -> text.get(TEXT))
            .as("RED STATE, observed: read_text by the console reads the same part of the "
                + "same instance, so the refusal is the one of read_own_text")
            .containsExactly(INPUT_TEXT);
    }

    @Test
    void each_read_of_a_text_wants_its_own_permission_before_the_admission() {
        String task = sent();
        SurfaceFixture.asExecutor(identity);
        claim(task);

        Response byTheHolder = ReadWire.text(ReadWire.READ_TEXT, task, DISPATCH);
        assertThat(InstanceWire.refusal(byTheHolder).get(InstanceWire.REASON))
            .as("the holder holds no read-text").isEqualTo(ROLE_INSUFFICIENT);
        assertThat(byTheHolder.asString()).doesNotContain(COMMISSION);
        SurfaceFixture.asConsole(identity);
        Response byTheConsole = own(task);
        assertThat(InstanceWire.refusal(byTheConsole).get(InstanceWire.REASON))
            .as("the console holds no read-text-own").isEqualTo(ROLE_INSUFFICIENT);
        assertThat(byTheConsole.asString()).doesNotContain(COMMISSION);

        readByTheConsole(task);
        SurfaceFixture.asExecutor(identity);
        assertCommission(InstanceWire.answer(own(task)));
    }

    // -----------------------------------------------------------------------

    /** A task of the instance, created and sent by the console; answers its address. */
    private String sent() {
        SurfaceFixture.asConsole(identity);
        return address(ReadWire.sent(selector, instance, commission()));
    }

    private static Map<String, Object> commission() {
        return Map.of(TITLE, "a task", TEXT, COMMISSION);
    }

    /** The task claimed by the current identity. */
    private static void claim(String task) {
        InstanceWire.answer(InstanceWire.mcp("dispatch_claim",
            Map.of(InstanceWire.ADDRESS, task)));
    }

    /** {@code read_own_text} of the dispatch of a task, as the current identity. */
    private static Response own(String task) {
        return ReadWire.text(ReadWire.READ_OWN_TEXT, task, DISPATCH);
    }

    /** An answer of the dispatch part that carries the commission alone. */
    private static void assertCommission(Map<String, Object> answer) {
        assertThat(answer).containsEntry(PART, DISPATCH);
        assertThat(ReadWire.texts(answer))
            .extracting(text -> List.of(text.get("type"), text.get(TEXT)))
            .containsExactly(List.of(DISPATCH, COMMISSION));
    }

    /**
     * A refusal of the admission with the code given: it says where the task
     * stands and carries no text of it; answers its message.
     */
    private static String refused(Response answer, String code) {
        Map<String, Object> refusal = InstanceWire.refusal(answer);
        assertThat(refusal.get(InstanceWire.REASON)).isEqualTo(code);
        assertThat(InstanceWire.data(refusal)).as("the task as it stands")
            .containsKeys(InstanceWire.STATE, InstanceWire.NEXT);
        assertThat(answer.asString()).as("the refusal carries no text of the task")
            .doesNotContain(COMMISSION).doesNotContain(INPUT_TEXT);
        return String.valueOf(refusal.get("message"));
    }

    /**
     * The observed red state of a refusal: the console, which may read every
     * text, reads the same part of the same task.
     */
    private void readByTheConsole(String task) {
        SurfaceFixture.asConsole(identity);
        assertThat(ReadWire.texts(InstanceWire.answer(ReadWire.text(ReadWire.READ_TEXT, task,
                DISPATCH)))).extracting(text -> text.get(TEXT))
            .as("RED STATE, observed: an identity that may read every text reads the same part "
                + "of the same task, so the refusal is the admission's")
            .containsExactly(COMMISSION);
    }

    private static String address(Map<String, Object> answer) {
        return String.valueOf(answer.get(InstanceWire.ADDRESS));
    }
}
