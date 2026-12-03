/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.adapter.payload;

import ai.kumbuka.dispatch.domain.DispatchException;
import ai.kumbuka.dispatch.fixture.LogLines;
import ai.kumbuka.dispatch.surface.PlatformLog;
import ai.kumbuka.dispatch.surface.ProcessVerb;
import ai.kumbuka.dispatch.surface.Surface;
import ai.kumbuka.dispatch.surface.VerbName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.logging.LogRecord;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The one log line of an unexpected failure carries the platform's words only
 * (C8.3, C13.2, C13.3, DEC-0051).
 *
 * <p>The line names the call, the reference and the class names of the
 * exception chain. It carries no exception object, no exception message and no
 * address the call carried: an address is written by the caller, its scope and
 * selector included, and C13.3 keeps even the canonical address of a completed
 * write out of the log.
 *
 * <p>The line is written under the category of {@code PlatformLog}, the one
 * logger of the packages that serve a caller (DEC-0051, C4);
 * {@code UnexpectedFailures} mints the reference and hands it there.
 *
 * <p>The failure is the one the adapters' edge meets: a refusal of the kernel
 * whose reason no call words, handed to {@link CallRefusals#of}, the path both
 * adapters take after they caught it. Its message names a complete address the
 * call carried and a marker, and it has a cause whose message carries the same
 * address, as a failing statement's would. The edge words the refusal from the
 * message bundles of the running service, which a plain test does not build:
 * the line is written before the refusal is worded, and the capture keeps it
 * whatever the wording then throws. The words the caller is answered with are
 * held by {@code UnexpectedFailureIT} on the wire.
 */
class UnexpectedFailureLogTest {

    private static final String SCOPE = "zzscope7319";
    private static final String MARKER = "zzmessage4417";
    private static final String ADDRESS = "dispatch://" + SCOPE + "/zzselector7319/4.2";

    @Test
    void the_line_carries_neither_the_address_nor_the_message_nor_the_exception() {
        DispatchException failure = new DispatchException(
            DispatchException.Reason.SESSION_NOT_BOUND, MARKER + " at " + ADDRESS);
        failure.initCause(new IllegalStateException("the statement on " + ADDRESS + " broke"));

        List<LogRecord> lines = LogLines.of(PlatformLog.class, () -> CallRefusals.of(failure,
            VerbName.of(ProcessVerb.READ, Surface.MCP), Surface.MCP));

        assertThat(lines).singleElement().satisfies(line -> {
            String text = LogLines.text(line);
            assertThat(text).as("the address the call carried, its scope included, is no "
                    + "word of the platform")
                .doesNotContain(SCOPE).doesNotContain("zzselector7319");
            assertThat(text).as("the exception's message is the failing code's")
                .doesNotContain(MARKER).doesNotContain("broke");
            assertThat(text).as("the class names of the chain, outermost first, and the call "
                    + "say what failed")
                .contains(DispatchException.class.getName() + " <- "
                    + IllegalStateException.class.getName())
                .contains("dispatch_read");
            assertThat(line.getThrown()).as("no exception object").isNull();
            Object[] arguments = line.getParameters();
            assertThat(arguments == null ? List.of() : List.of(arguments))
                .as("no argument of the line is the failure")
                .noneMatch(Throwable.class::isInstance);
        });
    }
}
