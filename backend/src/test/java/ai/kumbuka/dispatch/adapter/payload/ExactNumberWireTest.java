/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.adapter.payload;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * How the mapper this service sets up reads and writes a number (REA-0026 D9,
 * D23; DEC-0060/C12): every JSON number arrives as an exact decimal or an
 * integer, never as a {@code double}, on both ways a call is read -- the REST
 * body, read as a tree and converted to a map, and the JSON-RPC envelope of
 * the assistant surface, read as a map at once -- and a decimal is written as
 * a JSON number in plain notation with its scale.
 *
 * <p>The red state is a copy of the mapper without this service's settings,
 * which reads the same literal through a {@code double} and changes it. Every
 * expectation is a literal of this class.
 */
class ExactNumberWireTest {

    private static final TypeReference<Map<String, Object>> OBJECT = new TypeReference<>() {
    };

    private static final String THIRTY_DIGITS = "0.123456789012345678901234567890";
    private static final String WHOLE_THIRTY = "123456789012345678901234567890";

    /** The literals of the order, as a body carries them. */
    private static final String BODY = "{\"v\":[0.1,0.2," + WHOLE_THIRTY + "," + THIRTY_DIGITS
        + ",1.50,100,1e3,-0.0]}";

    @Test
    void a_json_number_arrives_as_an_exact_decimal_or_an_integer_over_rest_and_mcp()
            throws JsonProcessingException {
        ObjectMapper mapper = configured();
        for (List<?> read : List.of(overRest(mapper), overMcp(mapper))) {
            assertThat(read).as("no number is a binary floating point value")
                .allSatisfy(number -> assertThat(number)
                    .isInstanceOfAny(BigDecimal.class, BigInteger.class, Integer.class,
                        Long.class));
            assertThat(read.stream().map(String::valueOf))
                .as("each with the digits and the scale of its literal")
                .containsExactly("0.1", "0.2", WHOLE_THIRTY, THIRTY_DIGITS, "1.50", "100",
                    "1E+3", "0.0");
            assertThat(read.get(3)).as("the decimal of thirty digits is a BigDecimal")
                .isInstanceOf(BigDecimal.class);
            assertThat(read.get(2)).as("the whole number of thirty digits a BigInteger")
                .isInstanceOf(BigInteger.class);
        }
    }

    @Test
    void a_number_beyond_any_store_arrives_as_a_decimal_for_the_check_to_refuse()
            throws JsonProcessingException {
        ObjectMapper mapper = configured();
        String body = "{\"v\":[1e200000,-1e200000,1e-20000]}";
        List<?> overRest = (List<?>) mapper.convertValue(mapper.readTree(body), OBJECT).get("v");
        List<?> overMcp = (List<?>) mapper.readValue(body, OBJECT).get("v");
        for (List<?> read : List.of(overRest, overMcp)) {
            assertThat(read.stream().map(String::valueOf))
                .as("read as the decimals of their literals, not as an infinity or a zero")
                .containsExactly("1E+200000", "-1E+200000", "1E-20000");
        }
    }

    @Test
    void a_mapper_that_reads_through_a_double_changes_the_decimal_of_thirty_digits()
            throws JsonProcessingException {
        ObjectMapper plain = new ObjectMapper();
        Object read = overRest(plain).get(3);
        assertThat(read).as("RED STATE, observed: without the settings the number is a double")
            .isInstanceOf(Double.class);
        assertThat(new BigDecimal(String.valueOf(read)).toPlainString())
            .as("RED STATE, observed: and the value read is not the value sent")
            .isNotEqualTo(THIRTY_DIGITS);
        assertThat(overMcp(plain).get(3)).as("RED STATE, observed: on both ways")
            .isInstanceOf(Double.class);
    }

    @Test
    void a_decimal_is_written_as_a_json_number_in_plain_notation_with_its_scale()
            throws JsonProcessingException {
        ObjectMapper mapper = configured();
        assertThat(mapper.writeValueAsString(Map.of("v", List.of(new BigDecimal("0.1"),
                new BigDecimal("1.50"), new BigDecimal(THIRTY_DIGITS), new BigDecimal("1E+3"),
                new BigDecimal("0.0000001")))))
            .isEqualTo("{\"v\":[0.1,1.50," + THIRTY_DIGITS + ",1000,0.0000001]}");
        assertThat(new ObjectMapper().writeValueAsString(List.of(new BigDecimal("0.0000001"))))
            .as("RED STATE, observed: the default writer spells the same value with an "
                + "exponent")
            .isEqualTo("[1E-7]");
    }

    /** The mapper as this service sets it up. */
    private static ObjectMapper configured() {
        ObjectMapper mapper = new ObjectMapper();
        new SerialisationCustomizer().customize(mapper);
        return mapper;
    }

    /** The numbers of the body as a REST call reads them: a tree, converted to a map. */
    private static List<?> overRest(ObjectMapper mapper) throws JsonProcessingException {
        return (List<?>) mapper.convertValue(mapper.readTree(BODY), OBJECT).get("v");
    }

    /** The numbers of the body as the assistant surface reads its envelope: a map at once. */
    private static List<?> overMcp(ObjectMapper mapper) throws JsonProcessingException {
        return (List<?>) mapper.readValue(BODY, OBJECT).get("v");
    }
}
