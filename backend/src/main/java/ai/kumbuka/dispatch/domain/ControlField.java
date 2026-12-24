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
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * A control field the schema of a definition version declares, with its name
 * and its type: a row of {@code dispatch.control_field} of the store line
 * (DEC-0056/C2, C3).
 *
 * <p>Written once, by {@code define}, and never changed. A field of the type choice names the enumeration of its
 * version it takes its values from; every other type names none, which the
 * store holds by a check. A field marked many holds an ordered list of values
 * of its type rather than one value (V10, DEC-0060/C2).
 */
@Entity
@Immutable
@Table(name = "control_field", schema = "dispatch")
public class ControlField extends DefinitionRow {

    /** The type whose field takes its values from an enumeration (DEC-0056/C4). */
    public static final String CHOICE = "choice";

    /**
     * The types of the community part of the catalogue, the ones this build
     * carries (DEC-0060/C1, C11), the time types datetime, time and duration
     * among them (REA-0026 S8): a control field of any other type is no field
     * this build writes, and {@code define} refuses it.
     */
    public static final Set<String> COMMUNITY_TYPES = Set.of("boolean", "number", "date",
        "text", CHOICE, "ref", "secret_ref", "datetime", "time", "duration");

    /**
     * The types whose values the core projects for a listing to compare
     * (REA-0027 D5, D24, D25): an element of a list is projected only where
     * it has no parent and its declaration is of one of these, and a listing
     * filters and sorts by a field only where a declaration of it is. The
     * core decides by this set and by no list of the types it leaves out.
     *
     * <p>A set of its own, not the community catalogue, though since the
     * listing of the time types datetime, time and duration (REA-0026 S9,
     * D31) it names every type of it: a field of a type a build adds to the
     * catalogue is projected only where the build adds it here.
     */
    public static final Set<String> PROJECTED_TYPES = Set.of("boolean", "number", "date",
        "text", CHOICE, "ref", "secret_ref", "datetime", "time", "duration");

    /**
     * The grammar of the name of a control field and of an enumeration, as
     * the store's checks hold it (V3, {@code ck_control_field_name} and {@code
     * ck_enumeration_name}).
     */
    public static final Pattern NAME_FORM = Pattern.compile("[a-z][a-z0-9_]{0,62}");

    @Column(name = "definition_version_id", nullable = false)
    private Long definitionVersionId;

    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "type", nullable = false)
    private String type;

    /** Absent on every type but choice. */
    @Column(name = "enumeration_id")
    private @Nullable Long enumerationId;

    @Column(name = "many", nullable = false)
    private boolean many;

    /** Absent on every field but a member of another field of its version (V11). */
    @Column(name = "parent_field_id")
    private @Nullable Long parentFieldId;

    /** For the persistence provider only. */
    protected ControlField() {
        // The provider fills every column from the row it reads.
    }

    /**
     * A field of a version's schema as {@code define} writes it.
     *
     * @param enumeration the enumeration of a choice field; absent for every other type
     * @param parent      the field of the same version this one is a member of, written
     *                    before it; absent for a field without a parent
     */
    ControlField(UUID scopeId, DefinitionVersion version, DefinitionView.SchemaField field,
                 @Nullable Enumeration enumeration, @Nullable ControlField parent) {
        super(scopeId);
        this.definitionVersionId = version.id();
        this.name = field.name();
        this.type = field.type();
        this.enumerationId = enumeration == null ? null : enumeration.id();
        this.many = field.many();
        this.parentFieldId = parent == null ? null : parent.id();
    }

    public String name() {
        return name;
    }

    /** The type of the platform's catalogue, as the store names it. */
    public String type() {
        return type;
    }

    /** Whether the field holds an ordered list of values of its type rather than one value. */
    public boolean many() {
        return many;
    }

    /** The field of the same version this one is a member of; empty for a field without one. */
    public Optional<Long> parentFieldId() {
        return Optional.ofNullable(parentFieldId);
    }

    /** The enumeration a choice field takes its values from; empty for every other type. */
    public Optional<Long> enumerationId() {
        return Optional.ofNullable(enumerationId);
    }
}
