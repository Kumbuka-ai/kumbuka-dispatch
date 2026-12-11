/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.repository.DefinitionRepository;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import org.jspecify.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * A test double of the type check: it records the values of every act it is
 * asked about, and answers the refusal a test arms it with, or the community
 * default's answer where none is armed.
 *
 * <p>An alternative without a priority, enabled only by the profile of
 * {@link ReplaceablePartsIT}, so every other test of the suite meets the
 * community default (REA-0026 D26).
 */
@Alternative
@ApplicationScoped
public class ReplacedTypeCheck implements ControlFieldTypeCheck {

    private final ControlFieldTypeCheck community = new CommunityControlFieldTypeCheck();
    private final List<Map<String, Object>> calls = new CopyOnWriteArrayList<>();
    private volatile @Nullable FieldRefusal armed;

    @Override
    public List<FieldRefusal> refusals(DefinitionRepository.Declared version,
                                       List<ContractField> contract, Map<String, Object> values) {
        calls.add(new LinkedHashMap<>(values));
        FieldRefusal refusal = armed;
        return refusal == null ? community.refusals(version, contract, values) : List.of(refusal);
    }

    /** The values of every act asked about since the last reset, in the order asked. */
    List<Map<String, Object>> calls() {
        return List.copyOf(calls);
    }

    /** Answers the refusal given to every later act; none answers as the community default. */
    void arm(@Nullable FieldRefusal refusal) {
        armed = refusal;
    }

    void reset() {
        calls.clear();
        armed = null;
    }
}
