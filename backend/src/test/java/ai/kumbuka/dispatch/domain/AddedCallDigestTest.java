/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.adapter.payload.SerialisationCustomizer;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The digest an idempotency key of a call a part added is held against, for
 * texts that differ only in an unpaired surrogate.
 *
 * <p>The decoders of both surfaces read a body with the mapper the service
 * injects, as read in their code at the base of this change: REST as a tree it converts into a map ({@code
 * ProcessResource.body}, {@code json.readTree} and {@code convertValue}), MCP
 * as a map directly ({@code McpAdapter}, {@code json.readValue(body,
 * Object.class)}). The first test makes the same two reads with a mapper set
 * up by the service's customizer, outside the service: a mapper so set up
 * takes the JSON escape of a lone surrogate as the code unit it names. That
 * the two decoders take it, end to end, is {@code AddedCallSurfaceIT}'s,
 * whose first call carries such an escape and is answered. That two such
 * texts are two digests is held here, also against a text that holds the
 * replacement character a lossy encoding would put in their place; that a
 * repeat under one key is refused on both surfaces is {@code
 * AddedCallSurfaceIT}'s.
 */
class AddedCallDigestTest {

    private static final InstanceAddress ADDRESS = new InstanceAddress("probe", "sprint", 7);

    @Test
    void a_mapper_set_up_as_the_service_s_takes_the_escape_of_an_unpaired_surrogate() throws Exception {
        ObjectMapper wire = new ObjectMapper();
        new SerialisationCustomizer().customize(wire);
        String body = "{\"t\":\"\\ud800\"}";

        Object overMcp = wire.readValue(body, Object.class);
        Object overRest = wire.convertValue(wire.readTree(body), Map.class);

        for (Object read : new Object[] {overMcp, overRest}) {
            String text = String.valueOf(((Map<?, ?>) read).get("t"));
            assertThat(text).as("one code unit").hasSize(1);
            assertThat(Character.isHighSurrogate(text.charAt(0)))
                .as("the high surrogate U+D800, unpaired").isTrue();
            assertThat((int) text.charAt(0)).isEqualTo(0xD800);
        }
    }

    @Test
    void texts_that_differ_in_an_unpaired_surrogate_have_different_digests() {
        String first = AddedCallService.digest("set_summary", ADDRESS,
            Map.of("t", String.valueOf((char) 0xD800)));
        String second = AddedCallService.digest("set_summary", ADDRESS,
            Map.of("t", String.valueOf((char) 0xD801)));
        String replaced = AddedCallService.digest("set_summary", ADDRESS, Map.of("t", "?"));

        assertThat(first).as("U+D800 and U+D801 are two texts").isNotEqualTo(second);
        assertThat(first).as("and neither is the text of a question mark")
            .isNotEqualTo(replaced);
        assertThat(second).isNotEqualTo(replaced);
        String spelt = AddedCallService.digest("set_summary", ADDRESS,
            Map.of("t", "\\" + "ud800"));
        assertThat(first).as("nor the text that spells the escape with a backslash")
            .isNotEqualTo(spelt);
        assertThat(AddedCallService.digest("set_summary", ADDRESS,
                Map.of("t", String.valueOf((char) 0xD800))))
            .as("the same text is the same digest").isEqualTo(first);
    }

    @Test
    void a_text_of_paired_surrogates_keeps_its_digest() {
        String grinning = new String(Character.toChars(0x1F600));
        assertThat(AddedCallService.digest("set_summary", ADDRESS, Map.of("t", grinning)))
            .as("a pair is a character of its own, its digest that of its UTF-8 bytes, "
                + "written here as the digest of the text before the change")
            .isEqualTo(IdempotencyService.digestOf(java.util.List.of("added_call",
                "set_summary", ADDRESS.complete(), "{\"t\":\"" + grinning + "\",}")));
    }
}
