/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.adapter.payload;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * An entry of the schema as the read of a definition writes it, with the
 * mapper the service sets up: without an added member byte for byte as
 * before (REA-0027 D28 (2)), and with one, the added members after the
 * members of the core, as they were answered. The expectations are literals.
 */
class SchemaFieldPayloadTest {

    private static ObjectMapper wire() {
        ObjectMapper wire = new ObjectMapper();
        new SerialisationCustomizer().customize(wire);
        return wire;
    }

    @Test
    void an_entry_without_an_added_member_is_written_as_before() throws Exception {
        assertThat(wire().writeValueAsString(new SchemaFieldPayload("summary", "text", null,
                false, null, Map.of())))
            .isEqualTo("{\"name\":\"summary\",\"type\":\"text\",\"many\":false}");
        assertThat(wire().writeValueAsString(new SchemaFieldPayload("street", "text", null,
                true, 1, Map.of())))
            .isEqualTo("{\"name\":\"street\",\"type\":\"text\",\"many\":true,\"parent\":1}");
    }

    @Test
    void the_added_members_follow_the_members_of_the_core_as_answered() throws Exception {
        Map<String, Object> added = new LinkedHashMap<>();
        added.put("origin", "register/7");
        added.put("level", Map.of("n", 2));
        added.put("tags", List.of("a", "b"));
        assertThat(wire().writeValueAsString(new SchemaFieldPayload("level", "choice", "level",
                false, null, added)))
            .isEqualTo("{\"name\":\"level\",\"type\":\"choice\",\"enumeration\":\"level\","
                + "\"many\":false,\"origin\":\"register/7\",\"level\":{\"n\":2},"
                + "\"tags\":[\"a\",\"b\"]}");
    }
}
