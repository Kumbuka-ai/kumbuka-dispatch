/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

/**
 * Where a task lives inside its scope: {@code sprint/149.2}.
 *
 * <p>A record rather than a string, because every one of these parts is
 * checked somewhere and a string would have to be re-parsed at each of them.
 * The display form is a rendering of this, never the identity. An addendum has
 * no address: it hangs on the text it supplements.
 *
 * @param selector the declared bracket name
 * @param number   the bracket's number in its circle
 * @param sub      0 for the bracket root, 1..n for its children
 */
public record ExchangeAddress(String selector, int number, int sub) {

    public ExchangeAddress {
        if (selector == null || selector.isBlank()) {
            throw new DispatchException(DispatchException.Reason.SELECTOR_NOT_DECLARED,
                "an address must name a selector");
        }
    }

    /**
     * The scheme this address belongs to.
     *
     * <p>Here rather than at the surface, because the complete form is built
     * in the domain, by {@link InstanceAddress}, and a constant used in one place and declared in another is a
     * constant that gets duplicated the first time somebody cannot find it.
     */
    public static final String SCHEME = "dispatch";

    /**
     * The short form, {@code <selector>/<number>.<sub>}, for use inside this
     * service only: never on the wire, where an address travels complete, and
     * never in a log line, since it holds the selector, a name the tenant
     * chose, and a log line carries no value a caller or tenant chose.
     */
    @Override
    public String toString() {
        return selector + "/" + number + "." + sub;
    }
}
