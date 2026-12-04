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

import java.util.UUID;

/**
 * An appendix of a task: a row of {@code dispatch.appendix} of the store line,
 * anchored to its act {@code appendix_attach} (REA-0010 D46, data model A.6).
 *
 * <p>A titled text the commissioner or the holder of a task appended while
 * the work ran, at the place its ordinal gives it among the appendices of the
 * task. Insert-only: an appendix is never changed and never deleted, and a
 * correction is a new appendix. Its time and its author are those of its act,
 * which the row does not repeat (data model M8).
 */
@Entity
@Immutable
@Table(name = "appendix", schema = "dispatch")
public class Appendix extends RuntimeRow {

    /** The most characters the title of an appendix has (D46). */
    public static final int MAX_TITLE = 200;

    /** The media type of the body of every appendix a call hands in: Markdown. */
    static final String MARKDOWN = "text/markdown";

    @Column(name = "task_id", nullable = false, updatable = false)
    private Long taskId;

    @Column(name = "act_id", nullable = false, updatable = false)
    private Long actId;

    /** Its place among the appendices of its task, from 1. */
    @Column(name = "ordinal", nullable = false, updatable = false)
    private Long ordinal;

    @Column(name = "title", nullable = false, updatable = false)
    private String title;

    @Column(name = "media_type", nullable = false, updatable = false)
    private String mediaType;

    @Column(name = "body", nullable = false, updatable = false)
    private String body;

    /** For the persistence provider only. */
    protected Appendix() {
        // The provider fills every column from the row it reads.
    }

    /**
     * An appendix in Markdown, written by its act at the ordinal the writer
     * determined under the lock of the task's row.
     */
    Appendix(UUID scopeId, long taskId, long actId, long ordinal, String title, String body) {
        super(scopeId);
        this.taskId = taskId;
        this.actId = actId;
        this.ordinal = ordinal;
        this.title = title;
        this.mediaType = MARKDOWN;
        this.body = body;
    }

    public long taskId() {
        return taskId;
    }

    /** The act {@code appendix_attach} that wrote it. */
    public long actId() {
        return actId;
    }

    public long ordinal() {
        return ordinal;
    }

    public String title() {
        return title;
    }

    public String mediaType() {
        return mediaType;
    }

    public String body() {
        return body;
    }
}
