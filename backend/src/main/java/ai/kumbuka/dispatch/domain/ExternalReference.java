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
import org.hibernate.annotations.DynamicUpdate;
import org.jspecify.annotations.Nullable;

import java.util.Locale;
import java.util.UUID;

/**
 * A reference of an instance or a task to something outside this service: a
 * row of {@code dispatch.external_reference} of the store line, a value stored
 * and never resolved (D4, D5, D12).
 *
 * <p>Set by an act and, where it ends, ended by an act: the act that ended it
 * stands in its column, which is set only while it is empty and never
 * cleared, so an ended reference stays with its act (D22). The trigger of an
 * instance is a reference of its own kind, set by the start and never ended.
 * A task carries two kinds: a tag, whose value is the platform's identifier of
 * the tag as text, set by {@code tag_attach} and ended by {@code tag_detach};
 * and its curation, whose value is the complete address of the task it was
 * curated into, set by {@code relate} and ended by {@code relate} to another
 * target or by {@code unrelate} (data model A.5).
 */
@Entity
@DynamicUpdate
@Table(name = "external_reference", schema = "dispatch")
public class ExternalReference extends RuntimeRow {

    /** The kinds of reference, as the store names them. */
    public enum Kind {
        /** What started the instance (D4): set by the start, never ended. */
        TRIGGER,
        /** A worklist item the instance serves (D12). */
        ITEM,
        /** Any other object outside the service the instance serves (D12). */
        REFERENCE,
        /** A tag of the platform a task carries, by the platform's identifier (D5). */
        TAG,
        /** The task a closed task was curated into, by its complete address. */
        CURATION;

        /** The kind as the store writes it. */
        public String wireName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** Absent on the reference of a task. */
    @Column(name = "instance_id", updatable = false)
    private @Nullable Long instanceId;

    /** Absent on the reference of an instance. */
    @Column(name = "task_id", updatable = false)
    private @Nullable Long taskId;

    @Column(name = "kind", nullable = false, updatable = false)
    private String kind;

    @Column(name = "value", nullable = false, updatable = false)
    private String value;

    @Column(name = "set_by_act_id", nullable = false, updatable = false)
    private Long setByActId;

    /** Absent while the reference holds. */
    @Column(name = "ended_by_act_id")
    private @Nullable Long endedByActId;

    /** For the persistence provider only. */
    protected ExternalReference() {
        // The provider fills every column from the row it reads.
    }

    ExternalReference(UUID scopeId, long instanceId, Kind kind, String value, long setByActId) {
        super(scopeId);
        this.instanceId = instanceId;
        this.kind = kind.wireName();
        this.value = value;
        this.setByActId = setByActId;
    }

    private ExternalReference(UUID scopeId, Kind kind, String value, long setByActId,
                              long taskId) {
        super(scopeId);
        this.taskId = taskId;
        this.kind = kind.wireName();
        this.value = value;
        this.setByActId = setByActId;
    }

    /** A reference of a task, a tag or its curation, set by the act given. */
    static ExternalReference ofTask(UUID scopeId, long taskId, Kind kind, String value,
                                    long setByActId) {
        return new ExternalReference(scopeId, kind, value, setByActId, taskId);
    }

    /** The value, as it was given. */
    public String value() {
        return value;
    }

    /** Ends the reference by the act given; the act stays in its column. */
    void endBy(long actId) {
        this.endedByActId = actId;
    }
}
