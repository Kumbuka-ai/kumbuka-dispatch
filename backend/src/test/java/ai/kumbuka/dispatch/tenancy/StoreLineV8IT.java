/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.tenancy;

import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What V8 of the store line holds of an appendix, under the service role and
 * the tenant it binds (REA-0010 D46, data model A.6): a title of 1 to 200
 * characters, a body of at least one, an ordinal from 1 and once per task,
 * one appendix per act; the kind {@code appendix_attach} among the kinds of
 * an act; and the grants SELECT and INSERT alone, so an appendix is never
 * changed and never deleted.
 *
 * <p>Raw JDBC on purpose: the service's own form check refuses a title out of
 * form before the store sees it, and this holds the store's line behind it.
 * Each refusal is named by the constraint the order writes; the red state is
 * the row in form that the same statement takes.
 */
@QuarkusTest
@QuarkusTestResource(value = SubstrateDatabaseResource.class, restrictToAnnotatedClass = true)
class StoreLineV8IT {

    private static final String INSERT = "INSERT INTO dispatch.appendix (tenant_id, scope_id, "
        + "task_id, act_id, ordinal, title, media_type, body) "
        + "VALUES (?, ?, ?, ?, ?, ?, 'text/markdown', ?)";
    private static final String A_BODY = "a body";
    private static final String A_TITLE = "a title";

    private UUID tenant;
    private UUID scope;
    private long task;
    private long act;
    private long secondAct;

    /** A task of a fresh tenant with two acts appendix_attach, and one appendix at ordinal 1. */
    @BeforeEach
    void plant() throws SQLException {
        tenant = UUID.randomUUID();
        try (Connection c = Db.asService()) {
            Db.bindTenant(c, tenant);
            task = Db.insertTask(c, tenant, "v8-probe");
            long instance;
            try (var st = c.prepareStatement(
                    "SELECT instance_id, scope_id FROM dispatch.task WHERE id = ?")) {
                st.setLong(1, task);
                try (ResultSet rs = st.executeQuery()) {
                    rs.next();
                    instance = rs.getLong(1);
                    scope = rs.getObject(2, UUID.class);
                }
            }
            act = appendAct(c, instance, 1);
            secondAct = appendAct(c, instance, 2);
            insert(c, act, 1, "the first", A_BODY);
            c.commit();
        }
    }

    @Test
    void the_store_refuses_an_appendix_out_of_form_by_the_constraint_of_the_order()
            throws SQLException {
        assertRefused(secondAct, 2, "t".repeat(201), A_BODY, "ck_appendix_title");
        assertRefused(secondAct, 2, "", A_BODY, "ck_appendix_title");
        assertRefused(secondAct, 2, A_TITLE, "", "ck_appendix_body");
        assertRefused(secondAct, 0, A_TITLE, A_BODY, "ck_appendix_ordinal");
        assertRefused(secondAct, 1, A_TITLE, A_BODY, "uq_appendix_task_ordinal");
        assertRefused(act, 2, A_TITLE, A_BODY, "uq_appendix_act");

        try (Connection c = Db.asService()) {
            Db.bindTenant(c, tenant);
            insert(c, secondAct, 2, "t".repeat(200), "b");
            assertThat(count(c)).as("RED STATE, observed: the row in form, a title of 200 "
                + "characters at the next ordinal, is taken by the same statement").isEqualTo(2);
            c.rollback();
        }
    }

    @Test
    void the_service_role_appends_and_reads_and_neither_changes_nor_deletes() throws SQLException {
        try (Connection c = Db.asService()) {
            Db.bindTenant(c, tenant);
            assertThat(count(c)).as("it reads the appendix it wrote").isEqualTo(1);
            for (String statement : new String[] {
                "UPDATE dispatch.appendix SET title = 'changed' WHERE task_id = " + task,
                "DELETE FROM dispatch.appendix WHERE task_id = " + task}) {
                try {
                    Db.exec(c, statement);
                    throw new AssertionError("the service role ran: " + statement);
                } catch (SQLException expected) {
                    assertThat(expected.getMessage()).as(statement)
                        .contains("permission denied");
                } finally {
                    c.rollback();
                }
            }
            Db.bindTenant(c, tenant);
            assertThat(count(c)).as("and the appendix stands as written").isEqualTo(1);
        }
    }

    @Test
    void an_act_appendix_attach_is_of_a_kind_the_store_admits() throws SQLException {
        try (Connection c = Db.asService()) {
            Db.bindTenant(c, tenant);
            try (var st = c.prepareStatement(
                    "SELECT kind, to_state FROM dispatch.act WHERE id = ?")) {
                st.setLong(1, act);
                try (ResultSet rs = st.executeQuery()) {
                    rs.next();
                    assertThat(rs.getString(1) + " " + rs.getString(2))
                        .isEqualTo("appendix_attach open");
                }
            }
            try {
                Db.exec(c, "INSERT INTO dispatch.act (tenant_id, scope_id, instance_id, "
                    + "sequence, task_id, kind, actor_subject, path, at, to_state) SELECT "
                    + "tenant_id, scope_id, instance_id, 9, id, 'appendix', 'probe', 'interface', "
                    + "now(), 'open' FROM dispatch.task WHERE id = " + task);
                throw new AssertionError("a kind the line does not name was admitted");
            } catch (SQLException expected) {
                assertThat(expected.getMessage())
                    .as("RED STATE, observed: a kind the line does not name is refused by the "
                        + "same check, so the act above stands by its kind")
                    .contains("ck_act_kind");
            } finally {
                c.rollback();
            }
        }
    }

    // -----------------------------------------------------------------------

    /** An act appendix_attach on the planted task, at the place in its instance given. */
    private long appendAct(Connection c, long instance, int sequence) throws SQLException {
        try (var st = c.prepareStatement("INSERT INTO dispatch.act (tenant_id, scope_id, "
                + "instance_id, sequence, task_id, kind, actor_subject, path, at, to_state) "
                + "VALUES (?, ?, ?, ?, ?, 'appendix_attach', 'probe', 'interface', now(), 'open') "
                + "RETURNING id")) {
            st.setObject(1, tenant);
            st.setObject(2, scope);
            st.setLong(3, instance);
            st.setInt(4, sequence);
            st.setLong(5, task);
            try (ResultSet rs = st.executeQuery()) {
                rs.next();
                return rs.getLong(1);
            }
        }
    }

    private void insert(Connection c, long anchor, long ordinal, String title, String body)
            throws SQLException {
        try (var st = c.prepareStatement(INSERT)) {
            st.setObject(1, tenant);
            st.setObject(2, scope);
            st.setLong(3, task);
            st.setLong(4, anchor);
            st.setLong(5, ordinal);
            st.setString(6, title);
            st.setString(7, body);
            st.executeUpdate();
        }
    }

    /** One appendix the store refuses, named by the constraint given; nothing stays. */
    private void assertRefused(long anchor, long ordinal, String title, String body,
                               String constraint) throws SQLException {
        try (Connection c = Db.asService()) {
            Db.bindTenant(c, tenant);
            try {
                insert(c, anchor, ordinal, title, body);
                throw new AssertionError("the store took an appendix " + constraint
                    + " refuses");
            } catch (SQLException expected) {
                assertThat(expected.getMessage()).as(constraint).contains(constraint);
            } finally {
                c.rollback();
            }
            Db.bindTenant(c, tenant);
            assertThat(count(c)).as("%s: nothing stays", constraint).isEqualTo(1);
        }
    }

    private long count(Connection c) throws SQLException {
        try (var st = c.prepareStatement(
                "SELECT count(*) FROM dispatch.appendix WHERE task_id = ?")) {
            st.setLong(1, task);
            try (ResultSet rs = st.executeQuery()) {
                rs.next();
                return rs.getLong(1);
            }
        }
    }
}
