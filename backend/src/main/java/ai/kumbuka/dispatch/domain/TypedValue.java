/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import org.hibernate.annotations.JdbcType;
import org.hibernate.type.descriptor.jdbc.LocalTimeJdbcType;
import org.hibernate.type.descriptor.jdbc.TimestampUtcAsOffsetDateTimeJdbcType;
import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;

/**
 * The value of a control field in its one typed column (D8): a boolean, a
 * number as a decimal, a date as a calendar day, a text of at most 4,096
 * characters, a choice as a value of the field's enumeration, a datetime as
 * an instant, a time as a time of day, or a duration as its whole
 * milliseconds. Exactly one of the eight is set; the store holds that by a
 * check. A value of the type ref is a text, the address as it was given (V9,
 * REA-0010 D47).
 *
 * <p>A datetime is bound to the driver and read from it as an offset date
 * and time in UTC, never through {@code java.sql.Timestamp}, whose Julian
 * calendar shifts the instants before 1582 and whose conversion follows the
 * zone of the JVM; a time is bound and read as a time of day of its own, never
 * through {@code java.sql.Time} (REA-0026 D29). Neither depends on the zone of
 * the JVM or of the session.
 *
 * <p>Embedded in the field value an act writes and in the projection of the
 * value in force, which repeats it so that a listing can filter by it (D18).
 *
 * @param booleanValue  the value of a boolean field; absent for every other type
 * @param numberValue   the value of a number field; absent for every other type
 * @param dateValue     the value of a date field; absent for every other type
 * @param textValue     the value of a text field or of a ref field; absent for
 *                      every other type
 * @param choiceId      the enumeration value a choice field names; absent for
 *                      every other type
 * @param datetimeValue the value of a datetime field, an instant to the
 *                      millisecond; absent for every other type
 * @param timeValue     the value of a time field, to the millisecond; absent
 *                      for every other type
 * @param durationValue the value of a duration field in whole milliseconds;
 *                      absent for every other type
 */
@Embeddable
public record TypedValue(
    @Column(name = "boolean_value", updatable = false) @Nullable Boolean booleanValue,
    @Column(name = "number_value", updatable = false) @Nullable BigDecimal numberValue,
    @Column(name = "date_value", updatable = false) @Nullable LocalDate dateValue,
    @Column(name = "text_value", updatable = false) @Nullable String textValue,
    @Column(name = "choice_value_id", updatable = false) @Nullable Long choiceId,
    @Column(name = "datetime_value", updatable = false)
    @JdbcType(TimestampUtcAsOffsetDateTimeJdbcType.class) @Nullable Instant datetimeValue,
    @Column(name = "time_value", updatable = false)
    @JdbcType(LocalTimeJdbcType.class) @Nullable LocalTime timeValue,
    @Column(name = "duration_value", updatable = false) @Nullable Long durationValue) {

    /** The longest text a text field takes (D8). */
    public static final int TEXT_BOUND = 4096;

    static TypedValue ofBoolean(boolean value) {
        return new TypedValue(value, null, null, null, null, null, null, null);
    }

    static TypedValue ofNumber(BigDecimal value) {
        return new TypedValue(null, value, null, null, null, null, null, null);
    }

    static TypedValue ofDate(LocalDate value) {
        return new TypedValue(null, null, value, null, null, null, null, null);
    }

    static TypedValue ofText(String value) {
        return new TypedValue(null, null, null, value, null, null, null, null);
    }

    static TypedValue ofChoice(long enumerationValueId) {
        return new TypedValue(null, null, null, null, enumerationValueId, null, null, null);
    }

    static TypedValue ofDatetime(Instant value) {
        return new TypedValue(null, null, null, null, null, value, null, null);
    }

    static TypedValue ofTime(LocalTime value) {
        return new TypedValue(null, null, null, null, null, null, value, null);
    }

    static TypedValue ofDuration(long milliseconds) {
        return new TypedValue(null, null, null, null, null, null, null, milliseconds);
    }
}
