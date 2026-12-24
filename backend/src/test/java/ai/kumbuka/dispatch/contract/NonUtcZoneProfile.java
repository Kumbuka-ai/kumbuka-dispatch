/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.contract;

import io.quarkus.test.junit.QuarkusTestProfile;

import java.util.Map;
import java.util.TimeZone;

/**
 * The profile under which a probe runs with the JVM and every session of the
 * database in a zone other than UTC, {@link #ZONE}, fourteen hours ahead of
 * it (REA-0026 section 5, D29): the default zone of the JVM is set before the
 * application starts, so that the driver opens each session in it, and the
 * sessions are told the zone once more by the option of the connection. The
 * probe that uses it sets the default zone back to {@link #ORIGINAL} after
 * its last test.
 */
public class NonUtcZoneProfile implements QuarkusTestProfile {

    /** The zone the probe runs in, fourteen hours ahead of UTC. */
    public static final String ZONE = "Pacific/Kiritimati";

    /** The default zone of the JVM before the profile set its own. */
    public static final TimeZone ORIGINAL = TimeZone.getDefault();

    @Override
    public Map<String, String> getConfigOverrides() {
        TimeZone.setDefault(TimeZone.getTimeZone(ZONE));
        return Map.of("quarkus.datasource.jdbc.additional-jdbc-properties.options",
            "-c TimeZone=" + ZONE);
    }
}
