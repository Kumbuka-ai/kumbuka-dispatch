/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.contract;

import ai.kumbuka.dispatch.CounterProbe;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * The table of acts of the communication protocol, read from {@code
 * docs/communication-protocol.md} as the expectation of {@link
 * CommunicationProtocolIT}.
 *
 * <p>The document is written for the authors of agents and is the source of
 * the expectation: its table states, per act of the holder protocol, the
 * permission, whether the act carries the receipt and the conflict token, its
 * effect on the lease and on the holding, and the refusal a write of the holder
 * meets. Nothing here reads the service; the parser takes the rows as the
 * document writes them and refuses a table whose shape it does not know, so
 * a changed heading or a missing column throws rather than yielding no rows.
 */
@CounterProbe
final class ProtocolTable {

    /** The document, from the module directory the build runs in. */
    static final Path DOCUMENT = Path.of("..", "docs", "communication-protocol.md");

    /** The header line of the table of acts, as the document writes it. */
    static final String HEADER = "| Act | Permission | Receipt | Conflict token | Lease | Holding "
        + "| Lease lapsed | Receipt foreign or stale | Wrong state |";

    /** The mark of a cell that names no refusal. */
    static final String NONE = "—";

    private static final int COLUMNS = 9;

    private ProtocolTable() {
    }

    /**
     * One row of the table, each cell as the document writes it, code quotes
     * taken off.
     *
     * @param act        the act, as the call's verb
     * @param permission the permission it checks, without the prefix {@code dispatch.}
     * @param receipt    {@code yes}, {@code no} or {@code hands one out}
     * @param token      {@code yes} or {@code no}
     * @param lease      {@code begins}, {@code extends} or {@code ends}
     * @param holding    {@code opens}, {@code kept} or {@code ends}
     * @param lapsed     the code of a write after a lapse, or {@link #NONE}
     * @param foreign    the code of a write with a receipt not the youngest, or {@link #NONE}
     * @param wrongState the state named and the code of a write in it
     */
    record Row(String act, String permission, String receipt, String token, String lease,
               String holding, String lapsed, String foreign, WrongState wrongState) {
    }

    /**
     * The wrong state of a row: a state the act does not take, and the code a
     * write of the holder in it meets.
     */
    record WrongState(String state, String code) {
    }

    /** Every row of the table of acts, in the document's order. */
    static List<Row> rows() {
        return rows(read());
    }

    /** Every row of the table of acts in a text written as the document. */
    static List<Row> rows(String document) {
        List<String> lines = List.of(document.split("\n", -1));
        int header = lines.indexOf(HEADER);
        if (header < 0) {
            throw new IllegalStateException("the document carries no table of acts under the "
                + "header the protocol test reads.");
        }
        List<Row> rows = new ArrayList<>();
        for (int i = header + 2; i < lines.size() && lines.get(i).startsWith("|"); i++) {
            rows.add(row(lines.get(i)));
        }
        if (rows.isEmpty()) {
            throw new IllegalStateException("the table of acts has no row.");
        }
        return List.copyOf(rows);
    }

    private static Row row(String line) {
        String[] cells = line.split("\\|", -1);
        if (cells.length != COLUMNS + 2) {
            throw new IllegalStateException("a row of the table of acts has "
                + (cells.length - 2) + " cells, not " + COLUMNS + ": " + line);
        }
        String[] wrong = cell(cells[9]).split(":", 2);
        if (wrong.length != 2) {
            throw new IllegalStateException("a wrong state is written <state>: <code>: " + line);
        }
        return new Row(cell(cells[1]), cell(cells[2]), cell(cells[3]), cell(cells[4]),
            cell(cells[5]), cell(cells[6]), cell(cells[7]), cell(cells[8]),
            new WrongState(cell(wrong[0]), cell(wrong[1])));
    }

    private static String cell(String raw) {
        return raw.replace("`", "").trim();
    }

    private static String read() {
        try {
            return Files.readString(DOCUMENT, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("the protocol document is not readable at " + DOCUMENT,
                e);
        }
    }
}
