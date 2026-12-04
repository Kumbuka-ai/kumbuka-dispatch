/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import ai.kumbuka.dispatch.platform.PlatformFixture;
import io.quarkus.test.security.TestIdentityAssociation;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * What the surface tests of the calls on the wire stage and observe in the
 * store: a planted version with a running instance, a draft and an open task
 * in it, made on the wire as a caller makes them; and a fingerprint of every
 * row of the schema, read as the store holds it.
 *
 * <p>The fingerprint is the content of each table and not its count: a call
 * that changes a row without adding one, as a refused transition might, still
 * changes it. Two equal fingerprints around a call say it wrote nothing.
 */
public final class WireStore {

    private WireStore() {
    }

    /**
     * What a test stages once: the planted selector, a running instance of
     * it, a draft and an open task in that instance, by their complete
     * addresses, and the draft's answer, which carries its conflict token.
     */
    public record Staged(WireCatalogue.Place place, String draft, Map<String, Object> drafted) {

        /** The selector of the planted version. */
        public String selector() {
            return place.selector();
        }

        /** The running instance. */
        public String instance() {
            return place.instance();
        }

        /** The open task. */
        public String open() {
            return place.task();
        }
    }

    /**
     * Plants a version of one activity under a selector of its own, starts an
     * instance of it and creates in it a draft and an open task, as the
     * probing member holding both realm roles; the identity stays so.
     */
    public static Staged stage(TestIdentityAssociation identity, String prefix) {
        PlatformFixture.grantDirectoryAccess();
        asBoth(identity);
        String selector = TaskWire.plant(prefix, "review").selector();
        String instance = TaskWire.started(selector);
        String open = sent(selector, instance, "the open task");
        Map<String, Object> drafted = TaskWire.drafted(selector, instance, "the draft");
        return new Staged(new WireCatalogue.Place(InstanceWire.SLUG, selector, open, instance),
            String.valueOf(drafted.get(InstanceWire.ADDRESS)), drafted);
    }

    /** Calls as the probing member holding both realm roles: every permission of the catalogue. */
    public static void asBoth(TestIdentityAssociation identity) {
        InstanceWire.as(identity, InstanceWire.CONSOLE, InstanceWire.EXECUTOR);
    }

    /** A task created with the title given in the instance given and sent; answers its address. */
    public static String sent(String selector, String instance, String title) {
        return String.valueOf(InstanceWire.answer(InstanceWire.mcp(TaskWire.SEND,
            TaskWire.on(TaskWire.drafted(selector, instance, title), Map.of())))
            .get(InstanceWire.ADDRESS));
    }

    /**
     * The content of every table of the schema, by table, as a digest of its
     * rows in their text form; the history of the migrations is left out.
     */
    public static Map<String, Object> fingerprint() {
        List<String> digests = InstanceWire.rows("SELECT table_name FROM "
                + "information_schema.tables WHERE table_schema = 'dispatch' "
                + "AND table_type = 'BASE TABLE' AND table_name <> 'flyway_schema_history'")
            .stream()
            .map(table -> String.valueOf(table.get("table_name")))
            .map(name -> "SELECT '" + name + "' AS name, count(*) || ':' || "
                + "coalesce(md5(string_agg(t::text, '|' ORDER BY t::text)), '-') AS digest "
                + "FROM dispatch." + name + " t")
            .toList();
        Map<String, Object> tables = new TreeMap<>();
        for (Map<String, Object> row : InstanceWire.rows(String.join(" UNION ALL ", digests))) {
            tables.put(String.valueOf(row.get("name")), row.get("digest"));
        }
        return tables;
    }
}
