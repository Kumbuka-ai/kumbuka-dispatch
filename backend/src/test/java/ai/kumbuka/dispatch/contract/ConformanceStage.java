/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.contract;

import ai.kumbuka.dispatch.surface.InstanceWire;
import ai.kumbuka.dispatch.surface.ReadWire;
import ai.kumbuka.dispatch.surface.SurfaceFixture;
import io.quarkus.test.security.TestIdentityAssociation;

import java.util.Map;

/**
 * What the conformance tests of the answers, the serialisation, the request
 * id, the identity of {@code NOT_FOUND} and the null that is an absence
 * stage on the store line, and the few calls they share.
 *
 * <p>Built on {@link ReadWire} and {@link InstanceWire}: a selector of its own
 * with an active seeded version is planted per test, since the selector
 * {@link SurfaceFixture#SELECTOR} is not seeded in the probing scope on the
 * store line. Every expectation stays with the test that uses this.
 */
final class ConformanceStage {

    /** The probing scope, by the name a caller uses. */
    static final String SCOPE = InstanceWire.SLUG;

    static final String ADDRESS = InstanceWire.ADDRESS;
    static final String RECEIPT = "receipt";
    static final String TITLE = "title";
    static final String CLAIM = "dispatch_claim";
    static final String READ = ReadWire.READ;

    private static final String SCHEME = "dispatch://";

    private ConformanceStage() {
    }

    /**
     * Registers the identities of {@link SurfaceFixture}, calls as its console
     * and plants a selector whose activity {@code review} a task takes;
     * answers the selector.
     */
    static String plant(TestIdentityAssociation identity, String prefix) {
        ReadWire.stage();
        SurfaceFixture.asConsole(identity);
        return ReadWire.plant(prefix);
    }

    /** Starts an instance of the selector with its title alone; answers the start's answer. */
    static Map<String, Object> started(String selector) {
        return ReadWire.started(selector, Map.of(TITLE, "an instance"));
    }

    /** A task of the instance, created and sent with the title given; answers the send's answer. */
    static Map<String, Object> sent(String selector, Map<String, Object> instance, String title) {
        return ReadWire.sent(selector, address(instance), Map.of(TITLE, title));
    }

    /** Claims a task as the current identity; answers the claim. */
    static Map<String, Object> claimed(String task) {
        return InstanceWire.answer(InstanceWire.mcp(CLAIM, Map.of(ADDRESS, task)));
    }

    /** The complete address an answer carries. */
    static String address(Map<String, Object> answer) {
        return String.valueOf(answer.get(ADDRESS));
    }

    /** The REST path of the collection of a selector in the probing scope. */
    static String collection(String selector) {
        return "/api/" + SCOPE + "/" + selector;
    }

    /** The complete address of a task that does not exist, under a selector of the probing scope. */
    static String nowhere(String selector) {
        return SCHEME + SCOPE + "/" + selector + "/999999.1";
    }

    /** The REST path of a complete address. */
    static String path(String address) {
        return InstanceWire.path(address);
    }
}
