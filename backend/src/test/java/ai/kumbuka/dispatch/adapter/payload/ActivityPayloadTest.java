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
 * An activity as the read of a definition writes it, with the mapper the
 * service sets up: without an added member byte for byte as before
 * (REA-0027 D30 (1)), and with some, the added members after the members of
 * the core, as they were answered. The expectations are literals.
 */
class ActivityPayloadTest {

    private static ObjectMapper wire() {
        ObjectMapper wire = new ObjectMapper();
        new SerialisationCustomizer().customize(wire);
        return wire;
    }

    @Test
    void an_activity_without_an_added_member_is_written_as_before() throws Exception {
        assertThat(wire().writeValueAsString(new ActivityPayload("review", true, false, true,
                List.of("accepted"), List.of(new ContractFieldPayload("summary", true)), "text",
                true, Map.of())))
            .isEqualTo("{\"name\":\"review\",\"verdict_required\":true,"
                + "\"outcome_required\":false,\"criteria_required\":true,"
                + "\"outcome_labels\":[\"accepted\"],"
                + "\"result_contract\":[{\"field\":\"summary\",\"required\":true}],"
                + "\"input_kind\":\"text\",\"may_ask\":true}");
    }

    @Test
    void the_added_members_follow_the_members_of_the_core_as_answered() throws Exception {
        Map<String, Object> added = new LinkedHashMap<>();
        added.put("contract", List.of(Map.of("field", "summary")));
        added.put("mode", "structured");
        assertThat(wire().writeValueAsString(new ActivityPayload("approve", false, false,
                false, List.of(), List.of(), "none", false, added)))
            .isEqualTo("{\"name\":\"approve\",\"verdict_required\":false,"
                + "\"outcome_required\":false,\"criteria_required\":false,\"outcome_labels\":[],"
                + "\"result_contract\":[],\"input_kind\":\"none\",\"may_ask\":false,"
                + "\"contract\":[{\"field\":\"summary\"}],\"mode\":\"structured\"}");
    }
}
