/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.adapter.payload;

import ai.kumbuka.dispatch.domain.Appendix;
import ai.kumbuka.dispatch.domain.AppendixService;
import ai.kumbuka.dispatch.domain.IdempotencyKey;
import ai.kumbuka.dispatch.domain.TaskAddress;
import ai.kumbuka.dispatch.surface.ArgumentPath;
import ai.kumbuka.dispatch.surface.Form;
import ai.kumbuka.dispatch.surface.ProcessVerb;
import ai.kumbuka.dispatch.surface.Refusal;
import ai.kumbuka.dispatch.surface.Surface;
import ai.kumbuka.dispatch.surface.SurfaceException;
import ai.kumbuka.dispatch.surface.VerbName;

import java.util.Map;

/**
 * The form check of {@code appendix_attach} (REA-0010 D46): its arguments
 * closed against the declaration and read into what the verb surface takes,
 * as {@link CallForm} reads the other writes (C1.2). A refusal names declared
 * arguments only, never a value the caller sent (DEC-0043 R18, R19).
 */
public final class AppendixCallForm {

    private static final String TITLE = "title";
    private static final String BODY = "body";

    private AppendixCallForm() {
    }

    /** The arguments of {@code appendix_attach}, read: the task, and what it appends. */
    public record AppendixAttach(TaskAddress address, AppendixService.Attach attach)
            implements CallForm.InScope {
        @Override
        public String scope() {
            return address.instance().scope();
        }
    }

    /**
     * Reads the arguments of {@code appendix_attach}, or refuses their form: a
     * title missing, or one without a character or with more than 200, counted
     * by code point as the store counts them; a body missing, or one without a
     * character; and the form of the idempotency key.
     */
    public static AppendixAttach appendixAttach(Surface surface, Map<String, Object> given) {
        ProcessVerb verb = ProcessVerb.APPENDIX_ATTACH;
        VerbName call = verb.verbName(surface);
        Map<String, Object> present = CallForm.closed(verb, call, given);
        TaskAddress address = CallForm.task(verb, call, present);
        IdempotencyKey key = IdempotencyKey.of(CallForm.idempotencyKey(verb, call, present));
        FieldsForm fields = FieldsForm.read(verb, call, present);
        String title = fields.text(TITLE);
        int characters = title.codePointCount(0, title.length());
        if (characters < 1 || characters > Appendix.MAX_TITLE) {
            throw new SurfaceException(Refusal.argumentInvalid(call,
                ArgumentPath.of(verb.declaredField(TITLE)), Form.TITLE));
        }
        return new AppendixAttach(address, new AppendixService.Attach(key, title,
            fields.filled(BODY)));
    }
}
