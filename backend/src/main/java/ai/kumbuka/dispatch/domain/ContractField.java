/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;
import org.jspecify.annotations.Nullable;

import java.util.Optional;
import java.util.UUID;

/**
 * A control field a contract names: a row of {@code dispatch.contract_field}
 * of the store line (DEC-0056/C7). With an activity, a field of that
 * activity's result contract; without one, a field of the start contract of
 * the version.
 *
 * <p>Written once, by {@code define}, and never changed.
 */
@Entity
@Immutable
@Table(name = "contract_field", schema = "dispatch")
public class ContractField extends DefinitionRow {

    @Column(name = "definition_version_id", nullable = false)
    private Long definitionVersionId;

    /** Absent on a field of the start contract. */
    @Column(name = "activity_id")
    private @Nullable Long activityId;

    @Column(name = "control_field_id", nullable = false)
    private Long controlFieldId;

    @Column(name = "required", nullable = false)
    private boolean required;

    /** For the persistence provider only. */
    protected ContractField() {
        // The provider fills every column from the row it reads.
    }

    /**
     * A field a contract of a version names.
     *
     * @param activity the activity whose result contract it is; absent for the
     *                 start contract
     */
    ContractField(UUID scopeId, DefinitionVersion version, @Nullable Activity activity,
                  ControlField field, boolean required) {
        super(scopeId);
        this.definitionVersionId = version.id();
        this.activityId = activity == null ? null : activity.id();
        this.controlFieldId = field.id();
        this.required = required;
    }

    /** The activity whose result contract names the field; empty for the start contract. */
    public Optional<Long> activityId() {
        return Optional.ofNullable(activityId);
    }

    /** The control field the contract names. */
    public Long controlFieldId() {
        return controlFieldId;
    }

    /** Whether a delivery or a start must carry the field. */
    public boolean required() {
        return required;
    }
}
