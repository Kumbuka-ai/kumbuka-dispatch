/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.adapter.rest;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The route a request takes, read from its method and its path, as the edge
 * reads it to word a refusal against the call the request became.
 */
class CustomMethodTest {

    @Test
    void a_get_on_an_item_is_read_and_a_get_on_it_with_a_colon_verb_is_one_of_the_reads() {
        assertThat(CustomMethod.of("GET", "/api/probe/sprint/1.0"))
            .as("the plain GET on a task is read").contains(CustomMethod.READ);
        assertThat(CustomMethod.of("GET", "/api/probe/sprint/1"))
            .as("and on an instance").contains(CustomMethod.READ);
        assertThat(CustomMethod.of("GET", "/api/probe/sprint/1.0:read_text"))
            .contains(CustomMethod.READ_TEXT);
        assertThat(CustomMethod.of("GET", "/api/probe/sprint/1.0:read_own_text"))
            .contains(CustomMethod.READ_OWN_TEXT);
        assertThat(CustomMethod.of("GET", "/api/probe/sprint/1:read_free_fields"))
            .contains(CustomMethod.READ_FREE_FIELDS);
        assertThat(CustomMethod.of("GET", "/api/probe/sprint/1:read_trace"))
            .contains(CustomMethod.READ_TRACE);
        assertThat(CustomMethod.of("GET", "/api/probe/sprint/1.0:send"))
            .as("a transition by GET, which no route takes").isEmpty();
        assertThat(CustomMethod.of("POST", "/api/probe/sprint/1.0:read_text"))
            .as("a read by POST, which no route takes").isEmpty();
    }

    @Test
    void a_get_on_a_collection_is_query_and_read_definition_its_colon_verb() {
        assertThat(CustomMethod.of("GET", "/api/probe/sprint"))
            .as("the plain GET on a collection is query (D33)").contains(CustomMethod.QUERY);
        assertThat(CustomMethod.of("GET", "api/probe/sprint/"))
            .as("without the leading slash and with a trailing one alike")
            .contains(CustomMethod.QUERY);
        assertThat(CustomMethod.of("GET", "/api/probe/sprint:read_definition"))
            .as("read_definition is the GET on a collection in colon notation (D41)")
            .contains(CustomMethod.READ_DEFINITION);
        assertThat(CustomMethod.of("POST", "/api/probe/sprint"))
            .as("the plain POST on a collection is create").contains(CustomMethod.CREATE);
        assertThat(CustomMethod.of("PUT", "/api/probe/sprint"))
            .as("another method on a collection").isEmpty();
        assertThat(CustomMethod.of("GET", "/api/probe/sprint:definition"))
            .as("a colon verb the collection does not carry").isEmpty();
        assertThat(CustomMethod.of("POST", "/api/probe/sprint/1.0:annotate"))
            .as("a call beside the work, by POST on a task").contains(CustomMethod.ANNOTATE);
        assertThat(CustomMethod.of("GET", "/api/whoami")).as("a literal path").isEmpty();
        assertThat(CustomMethod.of("GET", "/mcp/probe/sprint")).as("a path outside the base")
            .isEmpty();
    }

    @Test
    void a_segment_is_split_at_its_last_colon() {
        assertThat(CustomMethod.split("sprint")).containsExactly("sprint", null);
        assertThat(CustomMethod.split("1.0:send")).containsExactly("1.0", "send");
        assertThat(CustomMethod.split("a:b:c")).containsExactly("a:b", "c");
    }

    @Test
    void the_depth_of_a_path_is_read_off_its_segments() {
        assertThat(CustomMethod.depthOf("/api/probe/sprint"))
            .contains(CustomMethod.Depth.COLLECTION);
        assertThat(CustomMethod.depthOf("/api/probe/sprint/1.0"))
            .contains(CustomMethod.Depth.ITEM);
        assertThat(CustomMethod.depthOf("/api/probe")).isEmpty();
        assertThat(CustomMethod.depthOf("/api/probe/sprint/1.0/more")).isEmpty();
    }
}
