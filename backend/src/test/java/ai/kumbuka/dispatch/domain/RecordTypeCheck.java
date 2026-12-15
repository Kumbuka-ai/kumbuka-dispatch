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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A type check that carries fields with members, for the build test of the
 * tree in the core (REA-0027 D7, D24, D25): it admits every version at {@code
 * define} and every value of an act, and hands over each value as the tree
 * its declaration gives it -- members by their declared names for a field or
 * member with members, a list for one marked many, a value otherwise. A tree
 * armed for a field is handed over in place of that, as it is, so that a test
 * can hand the core a tree that does not fit.
 *
 * <p>Test code only, and enabled by a test profile alone: an {@link
 * Alternative} without a priority (REA-0026 D26). It checks nothing an
 * enterprise check would; a value its declaration cannot type fails the test
 * loudly.
 */
@Alternative
@ApplicationScoped
public class RecordTypeCheck implements ControlFieldTypeCheck {

    private final Map<String, CheckedNode> armed = new ConcurrentHashMap<>();

    @Override
    public List<FieldRefusal> refusals(DefinitionRepository.Declared version,
                                       List<ContractField> contract, Map<String, Object> values) {
        return List.of();
    }

    @Override
    public CheckedNode checked(DefinitionRepository.Declared version, ControlField field,
                               Object value) {
        CheckedNode tree = armed.get(field.name());
        return tree != null ? tree : node(version, field, value);
    }

    @Override
    public List<DefinitionRefusal> definitionRefusals(DefinitionService.Define version) {
        return List.of();
    }

    /** Hands over the tree given for the field of that name at every later act. */
    void arm(String field, CheckedNode tree) {
        armed.put(field, tree);
    }

    /** Hands over every value as its declaration gives it again. */
    void reset() {
        armed.clear();
    }

    /** A value as the declaration of its field or member gives it. */
    private static CheckedNode node(DefinitionRepository.Declared version,
                                    ControlField declaration, Object value) {
        if (declaration.many()) {
            List<CheckedNode> items = new ArrayList<>();
            for (Object item : (List<?>) value) {
                items.add(one(version, declaration, item));
            }
            return new CheckedNode.Items(items);
        }
        return one(version, declaration, value);
    }

    private static CheckedNode one(DefinitionRepository.Declared version,
                                   ControlField declaration, Object value) {
        List<ControlField> declared = version.fields().stream()
            .filter(field -> field.parentFieldId().filter(declaration.id()::equals).isPresent())
            .toList();
        if (declared.isEmpty()) {
            return new CheckedNode.Value(ContractCheck.typed(version, declaration, value)
                .orElseThrow(() -> new AssertionError("a value the test sends is typed")));
        }
        Map<?, ?> sent = (Map<?, ?>) value;
        Map<String, CheckedNode> members = new LinkedHashMap<>();
        for (ControlField member : declared) {
            Object memberValue = sent.get(member.name());
            if (memberValue != null) {
                members.put(member.name(), node(version, member, memberValue));
            }
        }
        return new CheckedNode.Members(members);
    }
}
