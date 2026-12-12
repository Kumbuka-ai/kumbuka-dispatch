/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.repository.DefinitionRepository;
import ai.kumbuka.dispatch.repository.InstanceRepository;
import ai.kumbuka.dispatch.tenancy.TenantBound;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import org.jspecify.annotations.Nullable;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * The definitions of the selectors of a scope: the read of a version with
 * everything it declares (DEC-0056/C6), and the path on which a person writes
 * a new version and puts it in force, {@code define} and {@code activate}
 * (REA-0026 D6, D27 to D29).
 *
 * <p>Which version of a selector is in force is decided by the marks of its
 * versions alone (D27): the one with a mark of activation and no mark of
 * leaving force. Before it first decides that under the tenant of a call, the
 * service marks the versions the migration that added the marks left
 * unmarked, by the fill of D17 with the predicates of D27 and D35, which
 * changes no version that carries a mark of activation, so a version {@code
 * activate} put in force stays in force; a selector that has no version in
 * force after it is refused as one without a version. A version is read by
 * its number whether or not it is seeded. A selector the
 * scope does not hold, a version the selector does not have and a selector
 * without a version in force are one refusal, {@code NOT_FOUND}, which says
 * nothing about which of the three it was.
 *
 * <p>{@code define} writes a complete version as a draft at the next number
 * of its selector, with no mark; {@code activate} puts a draft in force and
 * takes the version in force before it out of force, keeping the state of
 * both in step with their marks. Both run under the lock of the selector's
 * row, so that the two calls of one selector are serialized, and each
 * appends one act of its kind with the provenance it is handed. Neither declares a selector (ADR-0012). The form of what {@code
 * define} hands in is checked before it reaches this class; nothing here
 * checks the caller's permission, which the call checked before it was made.
 * {@code activate} admits a human identity alone (D7, D29).
 *
 * <p>Logs nothing (DEC-0051, C4).
 */
@ApplicationScoped
@TenantBound
public class DefinitionService {

    private final DefinitionRepository definitions;
    private final InstanceRepository instances;
    private final Clock clock;

    @Inject
    DefinitionService(DefinitionRepository definitions, InstanceRepository instances,
                      Clock clock) {
        this.definitions = definitions;
        this.instances = instances;
        this.clock = clock;
    }

    /**
     * What {@code define} hands in: a complete version of the type of a
     * selector, in the members the read of a definition answers, without what
     * the service assigns -- the number, the state and the enumerations of
     * the system fields (REA-0026 D28).
     *
     * @param verdictRequired whether a return of an instance needs a verdict
     * @param outcomeRequired whether a return of an instance needs an outcome label
     * @param outcomeLabels   the labels an outcome of an instance may carry, in their order
     * @param schema          the control fields, in their order
     * @param enumerations    the enumerations, each with its values in their order
     * @param activities      the activities, each with its labels and result contract
     * @param startContract   the fields a start may or must carry
     */
    public record Define(boolean verdictRequired, boolean outcomeRequired,
                         List<String> outcomeLabels, List<DefinitionView.SchemaField> schema,
                         List<DefinitionView.NamedValues> enumerations,
                         List<DefinitionView.ActivityEntry> activities,
                         List<DefinitionView.ContractEntry> startContract) {

        public Define {
            outcomeLabels = List.copyOf(outcomeLabels);
            schema = List.copyOf(schema);
            enumerations = List.copyOf(enumerations);
            activities = List.copyOf(activities);
            startContract = List.copyOf(startContract);
        }
    }

    /**
     * A version as its read answers it: the one named by its number, or the
     * one in force where none is named, after the fill of the marks of the
     * bound tenant (D17, D27, D35). The read by number decides nothing about the
     * version in force and runs no fill.
     *
     * @param scopeId  the scope the selector belongs to, as the directory resolved it
     * @param selector the selector, by its name
     * @param version  the number of the version; absent for the one in force
     * @throws DispatchException {@code NOT_FOUND} where the scope holds no such
     *                           version for the bound tenant
     */
    @Transactional
    public DefinitionView read(UUID scopeId, String selector, @Nullable Integer version) {
        if (version == null) {
            definitions.fillMarks();
        }
        return definitions.selected(scopeId, selector, version)
            .map(declared -> viewOf(selector, declared))
            .orElseThrow(DefinitionService::absent);
    }

    /**
     * {@code define}: writes a complete version of the type of a declared
     * selector as a draft, at the next number of the selector, and appends
     * its act of the kind {@code define} (REA-0026 D6, D28). The version takes
     * no mark, and the seed mark its default.
     *
     * @param content what the version declares, its form checked
     * @throws DispatchException {@code NOT_FOUND} where the scope declares no
     *                           such selector
     */
    @Transactional
    public DefinitionView define(UUID scopeId, String selector, Define content,
                                 Provenance provenance) {
        Selector declared = instances.lockSelector(scopeId, selector)
            .orElseThrow(DefinitionService::absent);
        int number = definitions.versionsOf(scopeId, declared.id()).stream()
            .mapToInt(DefinitionVersion::version)
            .max()
            .orElse(0) + 1;
        DefinitionVersion version = definitions.insert(DefinitionVersion.draft(scopeId,
            declared.id(), number, content.verdictRequired(), content.outcomeRequired()));

        Map<String, Enumeration> enumerations = new HashMap<>();
        for (DefinitionView.NamedValues named : content.enumerations()) {
            Enumeration enumeration = definitions.insert(new Enumeration(scopeId, version,
                named.name()));
            enumerations.put(named.name(), enumeration);
            for (int i = 0; i < named.values().size(); i++) {
                definitions.insert(new EnumerationValue(scopeId, enumeration,
                    named.values().get(i), i + 1));
            }
        }
        Map<String, ControlField> fields = new HashMap<>();
        for (DefinitionView.SchemaField field : content.schema()) {
            String enumeration = field.enumeration();
            fields.put(field.name(), definitions.insert(new ControlField(scopeId, version, field,
                enumeration == null ? null : enumerations.get(enumeration))));
        }
        for (int i = 0; i < content.outcomeLabels().size(); i++) {
            definitions.insert(OutcomeLabel.ofVersion(scopeId, version,
                content.outcomeLabels().get(i), i + 1));
        }
        for (DefinitionView.ActivityEntry entry : content.activities()) {
            Activity activity = definitions.insert(new Activity(scopeId, version, entry));
            for (int i = 0; i < entry.outcomeLabels().size(); i++) {
                definitions.insert(OutcomeLabel.ofActivity(scopeId, activity,
                    entry.outcomeLabels().get(i), i + 1));
            }
            contract(scopeId, version, activity, entry.resultContract(), fields);
        }
        contract(scopeId, version, null, content.startContract(), fields);

        definitions.insert(new DefinitionAct(scopeId, version, 1, DefinitionAct.Kind.DEFINE,
            provenance, now()));
        return viewOf(selector, bound(scopeId, version));
    }

    /**
     * {@code activate}: puts a draft of a selector in force and takes the
     * version in force before it out of force, at one instant, and appends its
     * act of the kind {@code activate} (REA-0026 D6, D27, D29). The version
     * leaving force is set to {@code retired} before the draft is set to
     * {@code active}, so that the unique index of the store on the active
     * version of a selector holds at every statement; a version whose state
     * still names it active while its marks hold it out of force is set to
     * {@code retired} with it.
     *
     * @param actor  the caller, whose identity is to be human
     * @param number the number of the version to put in force
     * @throws DispatchException {@code IDENTITY_KIND_REFUSED} where the token
     *                           does not name the caller a human identity;
     *                           {@code NOT_FOUND} where the scope declares no
     *                           such selector or the selector holds no such
     *                           version; {@code VERSION_ACTIVATED} where the
     *                           version is or was in force, or is no draft
     */
    @Transactional
    public DefinitionView activate(Actor actor, UUID scopeId, String selector, int number,
                                   Provenance provenance) {
        if (!actor.human()) {
            throw new DispatchException(DispatchException.Reason.IDENTITY_KIND_REFUSED,
                "a version is put in force by a person.");
        }
        Selector declared = instances.lockSelector(scopeId, selector)
            .orElseThrow(DefinitionService::absent);
        definitions.fillMarks();
        List<DefinitionVersion> versions = definitions.versionsOf(scopeId, declared.id());
        DefinitionVersion target = versions.stream()
            .filter(version -> version.version() == number)
            .findFirst()
            .orElseThrow(DefinitionService::absent);
        if (!target.activatable()) {
            throw DispatchException.ofVersion(DispatchException.Reason.VERSION_ACTIVATED,
                "a version enters force once, from a draft.", target.state());
        }

        Instant at = now();
        for (DefinitionVersion version : versions) {
            if (version == target) {
                continue;
            }
            if (version.inForce()) {
                version.leaveForce(at);
            } else if (version.active()) {
                version.retire();
            }
        }
        definitions.flush();
        target.activate(at);
        definitions.flush();
        definitions.insert(new DefinitionAct(scopeId, target,
            definitions.nextActSequence(scopeId, target.id()), DefinitionAct.Kind.ACTIVATE,
            provenance, at));
        return viewOf(selector, bound(scopeId, target));
    }

    /** The rows of one contract of a version, each naming a field the version declares. */
    private void contract(UUID scopeId, DefinitionVersion version, @Nullable Activity activity,
                          List<DefinitionView.ContractEntry> entries,
                          Map<String, ControlField> fields) {
        for (DefinitionView.ContractEntry entry : entries) {
            definitions.insert(new ContractField(scopeId, version, activity,
                Objects.requireNonNull(fields.get(entry.field()),
                    "a contract names a field of its own version"),
                entry.required()));
        }
    }

    /** A version just written, with everything it declares. */
    private DefinitionRepository.Declared bound(UUID scopeId, DefinitionVersion version) {
        return definitions.bound(scopeId, version.id())
            .orElseThrow(() -> new IllegalStateException("a version written is there"));
    }

    /** The instant of an act, at the precision the store keeps. */
    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private static DispatchException absent() {
        return new DispatchException(DispatchException.Reason.NOT_FOUND,
            "no version of that selector is there.");
    }

    /** The answer, built from the rows a version declares and from nothing else. */
    static DefinitionView viewOf(String selector, DefinitionRepository.Declared declared) {
        DefinitionVersion version = declared.version();

        Map<Long, List<String>> valuesOf = new LinkedHashMap<>();
        for (EnumerationValue value : declared.values()) {
            valuesOf.computeIfAbsent(value.enumerationId(), id -> new ArrayList<>())
                .add(value.value());
        }
        Map<Long, String> enumerationNames = new LinkedHashMap<>();
        List<DefinitionView.NamedValues> enumerations = new ArrayList<>();
        for (Enumeration enumeration : declared.enumerations()) {
            enumerationNames.put(enumeration.id(), enumeration.name());
            enumerations.add(new DefinitionView.NamedValues(enumeration.name(),
                valuesOf.getOrDefault(enumeration.id(), List.of())));
        }

        Map<Long, String> fieldNames = new LinkedHashMap<>();
        List<DefinitionView.SchemaField> schema = new ArrayList<>();
        for (ControlField field : declared.fields()) {
            fieldNames.put(field.id(), field.name());
            schema.add(new DefinitionView.SchemaField(field.name(), field.type(),
                field.enumerationId().map(enumerationNames::get).orElse(null), field.many()));
        }

        List<String> versionLabels = new ArrayList<>();
        Map<Long, List<String>> activityLabels = new LinkedHashMap<>();
        for (OutcomeLabel label : declared.labels()) {
            Optional<Long> activity = label.activityId();
            if (activity.isPresent()) {
                activityLabels.computeIfAbsent(activity.get(), id -> new ArrayList<>())
                    .add(label.label());
            } else {
                versionLabels.add(label.label());
            }
        }

        List<DefinitionView.ContractEntry> startContract = new ArrayList<>();
        Map<Long, List<DefinitionView.ContractEntry>> resultContracts = new LinkedHashMap<>();
        for (ContractField row : declared.contracts()) {
            // The store keys a contract row to a field of the same version.
            DefinitionView.ContractEntry entry = new DefinitionView.ContractEntry(
                Objects.requireNonNull(fieldNames.get(row.controlFieldId()),
                    "a contract names a field of its own version"), row.required());
            Optional<Long> activity = row.activityId();
            if (activity.isPresent()) {
                resultContracts.computeIfAbsent(activity.get(), id -> new ArrayList<>())
                    .add(entry);
            } else {
                startContract.add(entry);
            }
        }

        List<DefinitionView.ActivityEntry> activities = declared.activities().stream()
            .map(activity -> new DefinitionView.ActivityEntry(activity.name(),
                activity.verdictRequired(), activity.outcomeRequired(),
                activity.criteriaRequired(),
                activityLabels.getOrDefault(activity.id(), List.of()),
                resultContracts.getOrDefault(activity.id(), List.of()),
                activity.inputKind(), activity.mayAsk()))
            .toList();

        return new DefinitionView(version.id(), selector, version.version(), version.state(),
            version.verdictRequired(), version.outcomeRequired(), versionLabels, schema,
            enumerations, activities, startContract, systemEnumerations());
    }

    /** The enumerations of the platform's system fields, in the form of a customer's. */
    static List<DefinitionView.NamedValues> systemEnumerations() {
        return Arrays.stream(SystemEnumeration.values())
            .map(system -> new DefinitionView.NamedValues(system.wireName(), system.members()))
            .toList();
    }
}
