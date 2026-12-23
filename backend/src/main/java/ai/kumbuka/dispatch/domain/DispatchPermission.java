/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

/**
 * The permissions of this service's core: what a call of the core checks
 * about its caller, and the only thing it checks (DEC-0052). A call a
 * replaceable part added checks a permission whose name the part declares,
 * which is no member here (REA-0029 D15 (2)); {@link ScopePermission} carries
 * either over the scope a call addresses.
 *
 * <p>Each is named {@code dispatch.<object>.<act>} and says nothing of a role:
 * a role is the platform's way of granting a set of these, and which role
 * grants which is decided outside the service. The service reads the
 * permissions off the identity it is handed and stores none.
 *
 * <p>{@code instance.start}, {@code instance.conclude}, {@code
 * instance.withdraw} and {@code instance.refer} are checked by the acts on an
 * instance: its start, its two closings, and the setting and ending of its
 * references (REA-0010, catalogue "Acts on an instance"). {@code
 * instance.read}, {@code instance.read-free-fields}, {@code
 * instance.read-text} and {@code instance.read-text-own} are checked by the
 * reads (catalogue "Calls that are not transitions", D15, D39). {@code
 * task.appendix-attach} is checked by {@code appendix_attach}, the appendix
 * the commissioner or the holder of a task appends to it (D46). {@code
 * schema.manage} is checked by {@code define} and {@code activate}, which
 * write a version of the type of a selector and put it in force (REA-0026 D6,
 * D28, D29).
 */
public enum DispatchPermission {

    TASK_COMMISSION(Name.TASK_COMMISSION),
    TASK_EXECUTE(Name.TASK_EXECUTE),
    TASK_DECIDE(Name.TASK_DECIDE),
    TASK_CONFIRM(Name.TASK_CONFIRM),
    TASK_WITHDRAW(Name.TASK_WITHDRAW),
    TASK_TAG(Name.TASK_TAG),
    TASK_APPENDIX_ATTACH(Name.TASK_APPENDIX_ATTACH),
    INSTANCE_START(Name.INSTANCE_START),
    INSTANCE_CONCLUDE(Name.INSTANCE_CONCLUDE),
    INSTANCE_WITHDRAW(Name.INSTANCE_WITHDRAW),
    INSTANCE_REFER(Name.INSTANCE_REFER),
    INSTANCE_READ(Name.INSTANCE_READ),
    INSTANCE_READ_FREE_FIELDS(Name.INSTANCE_READ_FREE_FIELDS),
    INSTANCE_READ_TEXT(Name.INSTANCE_READ_TEXT),
    INSTANCE_READ_TEXT_OWN(Name.INSTANCE_READ_TEXT_OWN),
    SCHEMA_MANAGE(Name.SCHEMA_MANAGE);

    /**
     * The names as constants, for the annotations that check them: an
     * annotation takes a constant, and an enum constant's field is none.
     */
    public static final class Name {

        public static final String TASK_COMMISSION = "dispatch.task.commission";
        public static final String TASK_EXECUTE = "dispatch.task.execute";
        public static final String TASK_DECIDE = "dispatch.task.decide";
        public static final String TASK_CONFIRM = "dispatch.task.confirm";
        public static final String TASK_WITHDRAW = "dispatch.task.withdraw";
        public static final String TASK_TAG = "dispatch.task.tag";
        public static final String TASK_APPENDIX_ATTACH = "dispatch.task.appendix-attach";
        public static final String INSTANCE_START = "dispatch.instance.start";
        public static final String INSTANCE_CONCLUDE = "dispatch.instance.conclude";
        public static final String INSTANCE_WITHDRAW = "dispatch.instance.withdraw";
        public static final String INSTANCE_REFER = "dispatch.instance.refer";
        public static final String INSTANCE_READ = "dispatch.instance.read";
        public static final String INSTANCE_READ_FREE_FIELDS =
            "dispatch.instance.read-free-fields";
        public static final String INSTANCE_READ_TEXT = "dispatch.instance.read-text";
        public static final String INSTANCE_READ_TEXT_OWN = "dispatch.instance.read-text-own";
        public static final String SCHEMA_MANAGE = "dispatch.schema.manage";

        private Name() {
        }
    }

    private final String wireName;

    DispatchPermission(String wireName) {
        this.wireName = wireName;
    }

    /** The permission's name, as an identity carries it. */
    public String wireName() {
        return wireName;
    }

    /**
     * Whether this is a read permission, {@code dispatch.instance.read} or one
     * of the reads beside it: a caller holding these alone is refused a call
     * that declares another with {@code SCOPE_READ_ONLY} (C8.7).
     */
    public boolean reads() {
        return switch (this) {
            case INSTANCE_READ, INSTANCE_READ_FREE_FIELDS, INSTANCE_READ_TEXT,
                 INSTANCE_READ_TEXT_OWN -> true;
            default -> false;
        };
    }
}
