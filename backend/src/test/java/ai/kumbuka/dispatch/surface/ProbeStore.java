/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A fingerprint of every row of every table of the schema {@code dispatch},
 * read as the container's superuser across every tenant: the digest of each
 * table's rows by table name. Two equal fingerprints around a request say it
 * wrote nothing, whatever table it might have written.
 *
 * <p>The tables are read from the catalogue of the database rather than
 * named here, so that a table the store line adds is in the fingerprint
 * without anybody remembering to add it.
 */
public final class ProbeStore {

    private ProbeStore() {
    }

    /** The digest of each table of the schema, by its name. */
    public static Map<String, String> fingerprint() {
        Map<String, String> digests = new LinkedHashMap<>();
        List<Map<String, Object>> tables = InstanceWire.rows("SELECT table_name "
            + "FROM information_schema.tables WHERE table_schema = 'dispatch' "
            + "AND table_type = 'BASE TABLE' ORDER BY table_name");
        for (Map<String, Object> table : tables) {
            String name = String.valueOf(table.get("table_name"));
            Object digest = InstanceWire.rows("SELECT coalesce(md5(string_agg(t::text, '|' "
                + "ORDER BY t::text)), '-') AS digest FROM dispatch.\"" + name + "\" t")
                .get(0).get("digest");
            digests.put(name, String.valueOf(digest));
        }
        return digests;
    }
}
