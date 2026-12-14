/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.repository.DefinitionRepository;
import ai.kumbuka.dispatch.repository.TaskRepository;

import java.util.List;
import java.util.UUID;

/**
 * The rows of a delivery and what an acceptance puts in force: the return
 * checked against the result contract of the activity of the task's
 * commission (DEC-0056 C7, C21; REA-0010 D9, D38), its rows written under the
 * act {@code deliver} (data model A.5 "Delivery and return"), and the values
 * of an accepted delivery carried into the projection through the place
 * {@code start} uses (D18).
 *
 * <p>A plain object of the domain, made by {@link DeliveryService} from what
 * it holds, so that it runs in that service's transaction and under its
 * tenant binding. It decides nothing about the state, the holder or the
 * token, which are decided before it is asked, and logs nothing (DEC-0051,
 * C4).
 */
final class DeliveryRows {

    private final TaskRepository tasks;
    private final InstanceService instances;
    private final ControlFieldTypeCheck typeCheck;
    private final ControlFieldAdditionalStorage storage;

    DeliveryRows(TaskRepository tasks, InstanceService instances,
                 ControlFieldTypeCheck typeCheck, ControlFieldAdditionalStorage storage) {
        this.tasks = tasks;
        this.instances = instances;
        this.typeCheck = typeCheck;
        this.storage = storage;
    }

    /**
     * A return checked against the contract of the task's activity, ready to
     * be written.
     *
     * @param returned the return as it was handed in
     * @param parts    its verdict and the label it names
     * @param reports  its reports, each resolved to its criterion
     * @param values   its values, each typed against its field
     * @param declared the version of the instance, with everything it declares
     */
    record Checked(DeliveryCall.Returned returned, ContractCheck.Return parts,
                   List<DeliveryCall.Reported> reports, List<CheckedField> values,
                   DefinitionRepository.Declared declared) {
    }

    /**
     * The return of a task, checked against the result contract of the
     * activity of its commission, or an empty one where it names none, in the
     * order of its parts: verdict, label and basis; the reports against the
     * commission in force; the values.
     *
     * @throws DispatchException a refusal of the return against the contract;
     *         the refusals of the reports are their check's
     */
    Checked check(UUID scopeId, Instance instance, Task task, DeliveryCall.Returned returned) {
        DefinitionRepository.Declared declared = instances.declared(scopeId, instance);
        Activity activity = task.activityId()
            .flatMap(id -> declared.activities().stream().filter(a -> a.id().equals(id))
                .findFirst())
            .orElse(null);
        ContractCheck.Return parts = ContractCheck.delivery(declared, activity,
            returned.verdict(), returned.outcome(), returned.translationBasis());
        List<DeliveryCall.Reported> reports = returned.criteria().against(
            commissioned(scopeId, task), activity != null && activity.criteriaRequired());
        List<CheckedField> values = ContractCheck.resultValues(typeCheck, declared, activity,
            returned.values());
        return new Checked(returned, parts, reports, values, declared);
    }

    /**
     * Writes the rows of a checked delivery under its act: the delivery with
     * its verdict and label, the return and the basis as content, per report a
     * row with its status and its evidence as content, per value a field
     * value or, for a field marked many or with members, a list with the
     * elements of its tree, and the
     * free fields; then hands the act with its values to the additional store
     * the build carries, in the same transaction (REA-0026 D26).
     */
    void write(UUID scopeId, Act act, Checked checked) {
        DeliveryCall.Returned returned = checked.returned();
        Delivery delivery = tasks.insert(new Delivery(scopeId, act.id(),
            checked.parts().verdict(), checked.parts().outcomeLabelId()));
        tasks.insert(new Content(scopeId, act.id(), Content.Kind.RETURN, returned.text()));
        if (returned.translationBasis() != null) {
            tasks.insert(new Content(scopeId, act.id(), Content.Kind.TRANSLATION_BASIS,
                returned.translationBasis()));
        }
        for (DeliveryCall.Reported report : checked.reports()) {
            DeliveryCriterion row = tasks.insert(new DeliveryCriterion(scopeId, delivery.id(),
                report.criterion().id(), report.status()));
            if (report.evidence() != null) {
                tasks.insert(Content.evidence(scopeId, act.id(), row.id(), report.evidence()));
            }
        }
        FieldTree tree = new FieldTree(checked.declared());
        for (CheckedField value : checked.values()) {
            if (tree.heldAsList(value.field())) {
                instances.writeList(scopeId, act, tree, value);
            } else {
                tasks.insert(new FieldValue(scopeId, act.id(), value.field(), value.value()));
            }
        }
        if (returned.freeFields() != null) {
            tasks.insert(new FreeFields(scopeId, act.id(), returned.freeFields()));
        }
        storage.store(act, checked.values());
    }

    /**
     * Puts every value of an accepted delivery in force for its instance, by
     * the accepting act, as {@code start} puts its values in force (D18),
     * and replaces the members of each field whose list it wrote (REA-0026 D4).
     */
    void putInForce(UUID scopeId, long instanceId, Act accepted, Act accepting) {
        for (FieldValue written : tasks.writtenBy(scopeId, accepted.id())) {
            instances.project(scopeId, instanceId, written, accepting);
        }
        instances.projectLists(scopeId, instanceId, accepted);
    }

    /** The criteria of the commission in force on a task, as a delivery reports on them. */
    private List<DeliveryCall.Commissioned> commissioned(UUID scopeId, Task task) {
        return tasks.commissionCriteria(scopeId, task.id()).stream()
            .map(row -> new DeliveryCall.Commissioned(row.id(), row.identifier(), row.ordinal()))
            .toList();
    }
}
