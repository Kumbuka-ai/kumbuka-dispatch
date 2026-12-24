/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.repository.DefinitionRepository;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A type check written before the check of a definition was told the
 * selector and its scope (REA-0027 D29 (2)): it overrides {@code
 * definitionRefusals(Define)} and nothing of the newer form, and compiles
 * unchanged, as the enterprise build does on the next core pin. Asked in the
 * form the service asks, it answers what its own form answers, once.
 */
class OldFormTypeCheckTest {

    private static final DefinedSelector AT = new DefinedSelector(
        UUID.fromString("00000000-0000-0000-0000-0000000000bb"), "probe", "sprint");

    /** A check of the older form: the three methods the seam had before, and nothing else. */
    static final class OldFormTypeCheck implements ControlFieldTypeCheck {

        final List<DefinitionService.Define> asked = new ArrayList<>();

        @Override
        public List<FieldRefusal> refusals(DefinitionRepository.Declared version,
                                           List<ContractField> contract,
                                           Map<String, Object> values) {
            return List.of();
        }

        @Override
        public CheckedNode checked(DefinitionRepository.Declared version, ControlField field,
                                   Object value) {
            throw new UnsupportedOperationException("not asked here");
        }

        @Override
        public List<DefinitionRefusal> definitionRefusals(DefinitionService.Define version) {
            asked.add(version);
            return List.of(new DefinitionRefusal(FieldRefusal.Code.CONTRACT_FIELD_MISTYPED,
                DefinitionRefusal.Part.SCHEMA, 0));
        }
    }

    @Test
    void a_check_of_the_older_form_answers_the_newer_form_by_its_own() {
        OldFormTypeCheck check = new OldFormTypeCheck();
        DefinitionService.Define version = new DefinitionService.Define(false, false,
            List.of(), List.of(new DefinitionView.SchemaField("summary", "text", null, false,
                null)), List.of(), List.of(), List.of());

        List<DefinitionRefusal> answered = check.definitionRefusals(AT, version);

        assertThat(answered).as("its own answer")
            .containsExactly(new DefinitionRefusal(FieldRefusal.Code.CONTRACT_FIELD_MISTYPED,
                DefinitionRefusal.Part.SCHEMA, 0));
        assertThat(check.asked).as("asked once, with the version as handed in")
            .containsExactly(version);
    }
}
