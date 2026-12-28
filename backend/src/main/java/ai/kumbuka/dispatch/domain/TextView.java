/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.List;

/**
 * One part of the texts of a task or an instance, as {@code read_text} and
 * {@code read_own_text} answer it (D39). The trace carries no text of a task
 * or of a caller: the one text in it is the {@code detail} of a source, formed
 * by the part of the edition (1 to 200 characters without a control
 * character), and only where the part names sources (REA-0029 D19 (3)).
 *
 * @param address the complete address of the object read
 * @param part    the part read
 * @param entries the texts of the part, in their order
 * @param addenda how many addenda supplement the texts read
 */
public record TextView(String address, TextPart part, List<Entry> entries, int addenda) {

    public TextView {
        entries = List.copyOf(entries);
    }

    /**
     * One text of a part.
     *
     * @param type      its type, or for an addendum the type of the text it supplements
     * @param suffix    the letter of an addendum, a, b and so on in the order of
     *                  the acts; absent on a text that is no addendum
     * @param text      the text
     * @param createdAt the time of the act that wrote it; in a draft the time
     *                  of its last change
     * @param criterion the identifier of the criterion the text belongs to;
     *                  absent on every text but one of a criterion
     * @param question  the identifier of the question the text belongs to;
     *                  absent on every text but one of a question or an answer
     * @param act       the kind of the act that wrote it, in the thread; absent
     *                  in every other part
     */
    public record Entry(String type, @Nullable String suffix, String text, Instant createdAt,
                        @Nullable String criterion, @Nullable String question,
                        @Nullable String act) {
    }
}
