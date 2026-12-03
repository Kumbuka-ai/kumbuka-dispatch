/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.surface;

import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;

/**
 * A call of {@link WireCatalogue} made over REST as a caller makes it: its
 * method on its route, the arguments that name its target carried by the
 * path, a read's other arguments in the query, and a write's in the body.
 */
public final class WireRest {

    /** The arguments the path of a call carries, and so neither the query nor the body. */
    private static final List<String> IN_THE_PATH = List.of("scope", "selector", "address");

    private WireRest() {
    }

    /** The call with the arguments a complete call carries, at the place given. */
    public static Response call(WireCatalogue.Call call, WireCatalogue.Place place) {
        return call(given(), call, place, WireCatalogue.complete(call, place));
    }

    /** The call with the arguments given, on the request given, at the place given. */
    public static Response call(RequestSpecification request, WireCatalogue.Call call,
                                WireCatalogue.Place place, Map<String, Object> arguments) {
        Map<String, Object> rest = new LinkedHashMap<>(arguments);
        IN_THE_PATH.forEach(rest::remove);
        RequestSpecification made = request.accept(ContentType.JSON);
        if ("GET".equals(call.method())) {
            made = made.queryParams(rest);
        } else if (!rest.isEmpty()) {
            made = made.contentType(ContentType.JSON).body(rest);
        }
        return made.request(call.method(), call.route(place.path(call)));
    }
}
