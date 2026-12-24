/*
 * Copyright (c) 2026 JBAConsult - Architekturberatung Johannes Bayer-Albert
 * SPDX-License-Identifier: AGPL-3.0-only
 * This file is part of Kumbuka and is licensed under the GNU Affero
 * General Public License v3.0 only. See the LICENSE file in the
 * repository root for the full licence text.
 */
package ai.kumbuka.dispatch.domain;

import ai.kumbuka.dispatch.repository.DefinitionRepository;
import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The checks of what a call hands in against the version of its instance:
 * the field values of a start against the start contract and the schema
 * (DEC-0056/C7), the field values of a call a part added against every field
 * without a parent of the version (REA-0029 D15 (3)), the return of a closing against what the version requires
 * of it, and the return of a delivery with its field values against the
 * result contract of the activity of the task's commission (DEC-0056 C7, C21;
 * TAR-0004 2.4; REA-0010 D9, D38).
 *
 * <p>One check of the values serves the start, the delivery and the call a
 * part added, and one of the return the closing and the delivery: the values
 * are checked against the fields of the contract they are given for, the
 * start contract, a result contract, or for a call a part added every field
 * without a parent of the version, none required; the return is checked for its
 * verdict, its outcome label and its translation basis against the
 * requirements and the labels of the version for an instance, of the
 * activity for a task. A task whose commission names no activity, as the
 * copy of the stock may place one, is checked against an empty result
 * contract: nothing is required, and no field and no label is declared.
 *
 * <p>The values are checked in two steps. A field the contract does not name
 * is refused here, first; the values of the fields the contract names are
 * then checked by the type check the build carries ({@link
 * ControlFieldTypeCheck}; DEC-0060/C11, REA-0026 D26), whose first refusal is
 * raised as the refusal of the act. The check then hands over the tree of
 * each value it admitted ({@link ControlFieldTypeCheck#checked}), which the
 * service writes; a value of a type the store does not hold is a defect of
 * the check that admitted it, never a row.
 *
 * <p>Each check refuses with a typed refusal that names its rule by its
 * reason and the field by its path, and never the value (DEC-0056/C21). A
 * field the contract of a start or a delivery does not name is not repeated
 * either, since its name is the caller's: the refusal names the fields the
 * contract names instead. An entry of a call a part added whose field the
 * version does not declare is refused at its own path ({@link
 * #refuseUndeclared}; REA-0029 D15 (3)). The checks read the declaration of the version and nothing else; they write
 * nothing, and are made before anything is written.
 */
final class ContractCheck {

    /** Where the field values of a start and of a delivery travel, as the declaration names it. */
    static final String VALUES = "fields.values.";

    static final String VERDICT = "fields.verdict";
    static final String OUTCOME = "fields.outcome";
    static final String TRANSLATION_BASIS = "fields.translation_basis";

    /**
     * A value of the type ref: the complete address of an object of the
     * platform, of the scheme dispatch, worklist or document, and a rest of at
     * least one character without whitespace. The form alone is checked; the
     * address is never resolved (TAR-0004 2.2, REA-0010 D47).
     */
    private static final Pattern REF = Pattern.compile("(dispatch|worklist|document)://\\S+");

    /**
     * A value of the type secret_ref: the name of a secret, 1 to 255
     * characters of ASCII letters, digits, dot, underscore, slash, colon and
     * hyphen (DEC-0060/C8). The name is never resolved and a prefix means
     * nothing to the service.
     */
    private static final Pattern SECRET_REF = Pattern.compile("[A-Za-z0-9._/:-]{1,255}");

    /**
     * A value of the type datetime as DEC-0060/C13 writes it, an RFC 3339
     * date-time: four digits of the year, two of month, day, hour, minute and
     * second, the separator {@code T} in either case, at most three digits of
     * a fraction of the second, and the offset {@code Z} in either case or a
     * sign with two digits of hours and two of minutes. Checked before any
     * conversion; the ranges of its fields, then the bounds of DEC-0060/C7 on
     * the instant in UTC, are checked after it (REA-0026 D28).
     */
    private static final Pattern DATETIME = Pattern.compile("(\\d{4})-(\\d{2})-(\\d{2})[Tt]"
        + "(\\d{2}):(\\d{2}):(\\d{2})(?:\\.(\\d{1,3}))?(?:[Zz]|([+-])(\\d{2}):(\\d{2}))");

    /**
     * A value of the type time as DEC-0060/C13 writes it: two digits of hour,
     * minute and second and at most three digits of a fraction, without a
     * date and without an offset (REA-0026 D28).
     */
    private static final Pattern TIME = Pattern.compile(
        "(\\d{2}):(\\d{2}):(\\d{2})(?:\\.(\\d{1,3}))?");

    /**
     * A value of the type duration as DEC-0060/C13 writes it, {@code
     * P[nD][T[nH][nM][n[.f]S]]}: the designators in upper case and in this
     * order, whole numbers of days, hours and minutes, at most three digits of
     * a fraction on the seconds alone, leading zeros admitted, no sign, no
     * year, no month and no week. Written flat, with the {@code T} as a group
     * of its own, so that the pattern stays simple: a duration without a
     * component, a {@code T} without a component after it and an hour, a
     * minute or a second without a {@code T} before it match the pattern and
     * are refused beside it (REA-0026 D28).
     */
    private static final Pattern DURATION = Pattern.compile(
        "P(?:(\\d+)D)?(T)?(?:(\\d+)H)?(?:(\\d+)M)?(?:(\\d+)(?:\\.(\\d{1,3}))?S)?");

    /** The first and the last instant a datetime takes, in UTC (DEC-0060/C7). */
    private static final Instant FIRST_INSTANT = Instant.parse("0001-01-01T00:00:00Z");
    private static final Instant LAST_INSTANT = Instant.parse("9999-12-31T23:59:59.999Z");

    /** The longest duration, in milliseconds (DEC-0060/C7). */
    private static final BigInteger LONGEST = BigInteger.valueOf(Long.MAX_VALUE);

    /**
     * The most digits a component of a duration is summed with, leading
     * zeros aside: a whole number of twenty digits is beyond {@link #LONGEST}
     * whatever its unit, so a longer component is refused before it is read.
     */
    private static final int COMPONENT_DIGITS = 19;

    /**
     * The most digits before the decimal point and after it that the store's
     * {@code NUMERIC} holds: a number beyond either is one the store cannot
     * hold (REA-0026 D21).
     */
    private static final int NUMERIC_INTEGER_DIGITS = 131_072;
    private static final int NUMERIC_FRACTION_DIGITS = 16_383;

    private ContractCheck() {
    }

    /** A return, checked: its verdict and the label it names, each where given. */
    record Return(@Nullable String verdict, @Nullable Long outcomeLabelId) {
    }

    /**
     * What a return is checked against: whether a verdict and an outcome label
     * are required, and the labels it may name.
     */
    private record Asked(boolean verdictRequired, boolean outcomeRequired,
                         List<OutcomeLabel> labels) {
    }

    /**
     * The field values of a start, each checked against the start contract
     * and the schema of the version, in the order of the contract.
     *
     * @param typeCheck the type check the build carries
     * @param given     the values as the call handed them in, by field name; a
     *                  value of {@code null} is a value not sent (C7.4)
     * @throws DispatchException {@code CONTRACT_FIELD_UNDECLARED} for a field
     *         the contract does not name, then the first refusal of the type
     *         check: {@code CONTRACT_FIELD_MISSING}, {@code
     *         CONTRACT_FIELD_MISTYPED} or {@code CONTRACT_VALUE_UNENUMERATED}
     */
    static List<CheckedField> startValues(ControlFieldTypeCheck typeCheck,
                                          DefinitionRepository.Declared declared,
                                          Map<String, Object> given) {
        return values(typeCheck, declared, declared.contracts().stream()
            .filter(row -> row.activityId().isEmpty())
            .toList(), given);
    }

    /**
     * The field values of a delivery, each checked against the result
     * contract of the activity and the schema of the version, in the order of
     * the contract, as the values of a start are against the start contract.
     *
     * @param activity the activity of the task's commission; absent where it
     *                 names none, which checks against an empty contract
     * @throws DispatchException as {@link #startValues} does
     */
    static List<CheckedField> resultValues(ControlFieldTypeCheck typeCheck,
                                           DefinitionRepository.Declared declared,
                                           @Nullable Activity activity,
                                           Map<String, Object> given) {
        List<ContractField> rows = activity == null ? List.of() : declared.contracts().stream()
            .filter(row -> row.activityId().filter(activity.id()::equals).isPresent())
            .toList();
        return values(typeCheck, declared, rows, given);
    }

    /**
     * The field values a call a part added writes to an instance, each
     * checked against every field without a parent of the version the
     * instance is bound to, none of them required, in the order of the
     * declaration (REA-0029 D15 (3); DEC-0056/C8), as the values of a start
     * are against the start contract.
     *
     * @param given the values by field name, each a whole value: for a list the
     *              whole new list; their names are held to declared fields by
     *              {@link #refuseUndeclared} before
     * @throws DispatchException as {@link #startValues} does, against rows of
     *         which none is required
     */
    static List<CheckedField> instanceValues(ControlFieldTypeCheck typeCheck, UUID scopeId,
                                             DefinitionRepository.Declared declared,
                                             Map<String, Object> given) {
        return values(typeCheck, declared, topFields(declared).values().stream()
            .map(field -> new ContractField(scopeId, declared.version(), null, field, false))
            .toList(), given);
    }

    /**
     * Refuses the first of the names of the entries of a call a part added
     * that the version does not declare without a parent, at the path of that
     * entry (REA-0029 D15 (3)): with the code a start is refused with for a
     * field its contract does not name, but naming the entry, not the fields
     * the version declares. The start and the delivery keep their refusal.
     *
     * @param names the field names of the entries, in the order of the entries
     * @throws DispatchException {@code CONTRACT_FIELD_UNDECLARED}
     */
    static void refuseUndeclared(DefinitionRepository.Declared declared,
                                 Collection<String> names) {
        Set<String> declaredNames = topFields(declared).keySet();
        for (String name : names) {
            if (!declaredNames.contains(name)) {
                throw new DispatchException(DispatchException.Reason.CONTRACT_FIELD_UNDECLARED,
                    List.of(VALUES + name));
            }
        }
    }

    /** The fields without a parent of a version, by name, in the order of the declaration. */
    static Map<String, ControlField> topFields(DefinitionRepository.Declared declared) {
        Map<String, ControlField> top = new LinkedHashMap<>();
        declared.fields().stream()
            .filter(field -> field.parentFieldId().isEmpty())
            .forEach(field -> top.put(field.name(), field));
        return top;
    }

    /** The values given, checked against the rows of one contract, in the order of its rows. */
    private static List<CheckedField> values(ControlFieldTypeCheck typeCheck,
                                             DefinitionRepository.Declared declared,
                                             List<ContractField> rows, Map<String, Object> given) {
        Map<Long, ControlField> fields = fieldsOf(declared);
        Map<String, ControlField> contract = new LinkedHashMap<>();
        for (ContractField row : rows) {
            ControlField field = fieldOf(fields, row);
            contract.put(field.name(), field);
        }

        Map<String, Object> present = new LinkedHashMap<>();
        given.forEach((name, value) -> {
            if (value != null) {
                present.put(name, value);
            }
        });
        if (!contract.keySet().containsAll(present.keySet())) {
            throw new DispatchException(DispatchException.Reason.CONTRACT_FIELD_UNDECLARED,
                contract.keySet().stream().map(name -> VALUES + name).toList());
        }

        List<FieldRefusal> refusals = typeCheck.refusals(declared, rows,
            Collections.unmodifiableMap(present));
        if (!refusals.isEmpty()) {
            throw raised(contract.keySet(), refusals.get(0));
        }

        List<CheckedField> checked = new ArrayList<>();
        contract.forEach((name, field) -> {
            Object value = present.get(name);
            if (value != null) {
                checked.add(new CheckedField(field, typeCheck.checked(declared, field, value)));
            }
        });
        return List.copyOf(checked);
    }

    /**
     * The refusal of the act for the first refusal of the type check: its
     * code and the path of its field; never a value.
     */
    private static DispatchException raised(Set<String> contract, FieldRefusal refusal) {
        if (!contract.contains(refusal.field())) {
            throw new IllegalStateException("a refusal of the type check names a field of the "
                + "contract");
        }
        DispatchException.Reason reason = switch (refusal.code()) {
            case CONTRACT_FIELD_UNDECLARED -> DispatchException.Reason.CONTRACT_FIELD_UNDECLARED;
            case CONTRACT_FIELD_MISSING -> DispatchException.Reason.CONTRACT_FIELD_MISSING;
            case CONTRACT_FIELD_MISTYPED -> DispatchException.Reason.CONTRACT_FIELD_MISTYPED;
            case CONTRACT_VALUE_UNENUMERATED ->
                DispatchException.Reason.CONTRACT_VALUE_UNENUMERATED;
        };
        return new DispatchException(reason, List.of(refusal.path()));
    }

    /** The fields of a version, by their key. */
    static Map<Long, ControlField> fieldsOf(DefinitionRepository.Declared declared) {
        Map<Long, ControlField> fields = new LinkedHashMap<>();
        declared.fields().forEach(field -> fields.put(field.id(), field));
        return fields;
    }

    /** The field a contract row names: the store keys it to a field of the same version. */
    static ControlField fieldOf(Map<Long, ControlField> fields, ContractField row) {
        return Objects.requireNonNull(fields.get(row.controlFieldId()),
            "a contract names a field of its own version");
    }

    /**
     * One value in the type of its field, as the store holds it; empty where
     * the value is not of that type, where a choice names no value of its
     * field's enumeration, and for a type the build does not carry (REA-0026
     * D21, DEC-0060/C11).
     */
    static Optional<TypedValue> typed(DefinitionRepository.Declared declared, ControlField field,
                                      Object value) {
        return switch (field.type()) {
            case "boolean" -> value instanceof Boolean flag
                ? Optional.of(TypedValue.ofBoolean(flag)) : Optional.empty();
            case "number" -> number(value).map(TypedValue::ofNumber);
            case "date" -> date(value).map(TypedValue::ofDate);
            case "text" -> value instanceof String text && bounded(text)
                ? Optional.of(TypedValue.ofText(text)) : Optional.empty();
            case "choice" -> value instanceof String choice
                ? choice(declared, field, choice) : Optional.empty();
            case "ref" -> value instanceof String ref && bounded(ref) && REF.matcher(ref).matches()
                ? Optional.of(TypedValue.ofText(ref)) : Optional.empty();
            case "secret_ref" -> value instanceof String name && SECRET_REF.matcher(name).matches()
                ? Optional.of(TypedValue.ofText(name)) : Optional.empty();
            case "datetime" -> datetime(value).map(TypedValue::ofDatetime);
            case "time" -> time(value).map(TypedValue::ofTime);
            case "duration" -> duration(value).map(TypedValue::ofDuration);
            default -> Optional.empty();
        };
    }

    /**
     * Whether a text holds at most {@link TypedValue#TEXT_BOUND} characters,
     * counted as Unicode code points, as the store's {@code char_length}
     * counts them (REA-0026 D21).
     */
    private static boolean bounded(String text) {
        return text.codePointCount(0, text.length()) <= TypedValue.TEXT_BOUND;
    }

    /**
     * A number as an exact decimal, as the wire's mapper reads every JSON
     * number from its literal (REA-0026 D9): never through a binary floating
     * point value, which is refused like any other value not of the type, and
     * only one the store's {@code NUMERIC} can hold.
     */
    private static Optional<BigDecimal> number(Object value) {
        BigDecimal decimal;
        if (value instanceof BigDecimal exact) {
            decimal = exact;
        } else if (value instanceof BigInteger whole) {
            decimal = new BigDecimal(whole);
        } else if (value instanceof Integer || value instanceof Long) {
            decimal = BigDecimal.valueOf(((Number) value).longValue());
        } else {
            return Optional.empty();
        }
        if (decimal.signum() == 0 && decimal.scale() < 0) {
            decimal = decimal.setScale(0);
        }
        return decimal.precision() - (long) decimal.scale() <= NUMERIC_INTEGER_DIGITS
                && decimal.scale() <= NUMERIC_FRACTION_DIGITS
            ? Optional.of(decimal) : Optional.empty();
    }

    /** A calendar day, written {@code yyyy-MM-dd}. */
    private static Optional<LocalDate> date(Object value) {
        if (!(value instanceof String text)) {
            return Optional.empty();
        }
        try {
            return Optional.of(LocalDate.parse(text));
        } catch (DateTimeParseException notADay) {
            return Optional.empty();
        }
    }

    /**
     * A datetime as the instant it names: a string of the form of {@link
     * #DATETIME}, then a month of the year, a day of the month, an hour up to
     * 23, a minute and a second up to 59 and an offset of up to 23 hours and
     * 59 minutes, then converted to UTC and only then held to the years 1 to
     * 9999 (DEC-0060/C7, C13; REA-0026 D28). Empty for anything else, a JSON
     * value that is no string among it; the offset is not kept.
     */
    static Optional<Instant> datetime(Object value) {
        if (!(value instanceof String text)) {
            return Optional.empty();
        }
        Matcher form = DATETIME.matcher(text);
        if (!form.matches()) {
            return Optional.empty();
        }
        int year = Integer.parseInt(form.group(1));
        int month = Integer.parseInt(form.group(2));
        int day = Integer.parseInt(form.group(3));
        int hour = Integer.parseInt(form.group(4));
        int minute = Integer.parseInt(form.group(5));
        int second = Integer.parseInt(form.group(6));
        if (month < 1 || month > 12 || day < 1 || day > YearMonth.of(year, month).lengthOfMonth()
                || hour > 23 || minute > 59 || second > 59) {
            return Optional.empty();
        }
        long offset = 0;
        if (form.group(8) != null) {
            int offsetHours = Integer.parseInt(form.group(9));
            int offsetMinutes = Integer.parseInt(form.group(10));
            if (offsetHours > 23 || offsetMinutes > 59) {
                return Optional.empty();
            }
            offset = (offsetHours * 3_600L + offsetMinutes * 60L)
                * ("-".equals(form.group(8)) ? -1 : 1);
        }
        long local = LocalDateTime.of(year, month, day, hour, minute, second)
            .toEpochSecond(ZoneOffset.UTC);
        Instant instant = Instant.ofEpochSecond(local - offset,
            millisecondsOf(form.group(7)) * 1_000_000L);
        return instant.isBefore(FIRST_INSTANT) || instant.isAfter(LAST_INSTANT)
            ? Optional.empty() : Optional.of(instant);
    }

    /**
     * A time of day: a string of the form of {@link #TIME} with an hour up to
     * 23 and a minute and a second up to 59 (DEC-0060/C7, C13; REA-0026 D28).
     * Empty for anything else, a JSON value that is no string among it.
     */
    static Optional<LocalTime> time(Object value) {
        if (!(value instanceof String text)) {
            return Optional.empty();
        }
        Matcher form = TIME.matcher(text);
        if (!form.matches()) {
            return Optional.empty();
        }
        int hour = Integer.parseInt(form.group(1));
        int minute = Integer.parseInt(form.group(2));
        int second = Integer.parseInt(form.group(3));
        if (hour > 23 || minute > 59 || second > 59) {
            return Optional.empty();
        }
        return Optional.of(LocalTime.of(hour, minute, second,
            millisecondsOf(form.group(4)) * 1_000_000));
    }

    /**
     * A duration as its whole milliseconds: a string of the form of {@link
     * #DURATION} with at least one component and at least one after a {@code
     * T}, a day of 24 hours, summed exactly and held to at most {@link
     * #LONGEST} (DEC-0060/C7, C13; REA-0026 D28). Empty for anything else, a
     * JSON value that is no string among it.
     */
    static Optional<Long> duration(Object value) {
        if (!(value instanceof String text)) {
            return Optional.empty();
        }
        Matcher form = DURATION.matcher(text);
        if (!form.matches()) {
            return Optional.empty();
        }
        boolean timed = form.group(3) != null || form.group(4) != null || form.group(5) != null;
        boolean marked = form.group(2) != null;
        if (timed != marked || (!timed && form.group(1) == null)) {
            return Optional.empty();
        }
        BigInteger total = BigInteger.valueOf(millisecondsOf(form.group(6)));
        String[] components = {form.group(1), form.group(3), form.group(4), form.group(5)};
        long[] units = {86_400_000L, 3_600_000L, 60_000L, 1_000L};
        for (int component = 0; component < components.length; component++) {
            Optional<BigInteger> part = milliseconds(components[component], units[component]);
            if (part.isEmpty()) {
                return Optional.empty();
            }
            total = total.add(part.get());
        }
        return total.compareTo(LONGEST) > 0 ? Optional.empty()
            : Optional.of(total.longValueExact());
    }

    /**
     * The milliseconds of one component of a duration, its whole number
     * times its unit: zero where the component is absent, empty where it has
     * more than {@link #COMPONENT_DIGITS} digits beside its leading zeros.
     */
    private static Optional<BigInteger> milliseconds(@Nullable String digits, long unit) {
        if (digits == null) {
            return Optional.of(BigInteger.ZERO);
        }
        String significant = digits.replaceFirst("^0+", "");
        if (significant.length() > COMPONENT_DIGITS) {
            return Optional.empty();
        }
        return Optional.of(significant.isEmpty() ? BigInteger.ZERO
            : new BigInteger(significant).multiply(BigInteger.valueOf(unit)));
    }

    /** The milliseconds a fraction of a second of one to three digits names; 0 where absent. */
    private static int millisecondsOf(@Nullable String fraction) {
        if (fraction == null) {
            return 0;
        }
        return Integer.parseInt((fraction + "00").substring(0, 3));
    }

    /** The value of its field's enumeration a choice names; empty where it names none. */
    private static Optional<TypedValue> choice(DefinitionRepository.Declared declared,
                                               ControlField field, String choice) {
        long enumeration = field.enumerationId().orElseThrow(() ->
            new IllegalStateException("a choice field names an enumeration of its version"));
        return declared.values().stream()
            .filter(v -> v.enumerationId() == enumeration && v.value().equals(choice))
            .findFirst()
            .map(v -> TypedValue.ofChoice(v.id()));
    }

    /**
     * The return of a closing, checked against the version of its instance: a
     * verdict where the version requires one, an outcome label where it
     * requires one, a label only of the version's labels, a label only with
     * its translation basis, and a basis only with a label.
     *
     * @throws DispatchException {@code RETURN_PART_MISSING} naming the part,
     *         {@code RETURN_BASIS_UNLABELLED} or {@code RETURN_OUTCOME_UNDECLARED}
     */
    static Return closing(DefinitionRepository.Declared declared, @Nullable String verdict,
                          @Nullable String outcome, @Nullable String translationBasis) {
        DefinitionVersion version = declared.version();
        return returned(new Asked(version.verdictRequired(), version.outcomeRequired(),
                declared.labels().stream().filter(l -> l.activityId().isEmpty()).toList()),
            verdict, outcome, translationBasis);
    }

    /**
     * The return of a delivery, checked against the activity of the task's
     * commission as the return of a closing is against its version: the
     * verdict and the label it requires, a label only of the activity's own
     * labels -- a label of the version or of another activity is as foreign
     * as one never declared (I4, D21) -- and the basis with the label and only
     * with it.
     *
     * @param activity the activity of the task's commission; absent where it
     *                 names none, which requires nothing and declares no label
     * @throws DispatchException as {@link #closing} does
     */
    static Return delivery(DefinitionRepository.Declared declared, @Nullable Activity activity,
                           @Nullable String verdict, @Nullable String outcome,
                           @Nullable String translationBasis) {
        Asked asked = activity == null ? new Asked(false, false, List.of())
            : new Asked(activity.verdictRequired(), activity.outcomeRequired(),
                declared.labels().stream()
                    .filter(l -> l.activityId().filter(activity.id()::equals).isPresent())
                    .toList());
        return returned(asked, verdict, outcome, translationBasis);
    }

    /** A return against what it is asked for, in the order of its parts. */
    private static Return returned(Asked asked, @Nullable String verdict,
                                   @Nullable String outcome, @Nullable String translationBasis) {
        if (verdict == null && asked.verdictRequired()) {
            throw missing(VERDICT);
        }
        if (outcome == null) {
            if (asked.outcomeRequired()) {
                throw missing(OUTCOME);
            }
            if (translationBasis != null) {
                throw new DispatchException(DispatchException.Reason.RETURN_BASIS_UNLABELLED,
                    List.of(TRANSLATION_BASIS));
            }
            return new Return(verdict, null);
        }
        Long label = asked.labels().stream()
            .filter(l -> l.label().equals(outcome))
            .findFirst()
            .map(OutcomeLabel::id)
            .orElseThrow(() -> new DispatchException(
                DispatchException.Reason.RETURN_OUTCOME_UNDECLARED,
                List.of(OUTCOME)));
        if (translationBasis == null) {
            throw missing(TRANSLATION_BASIS);
        }
        return new Return(verdict, label);
    }

    private static DispatchException missing(String part) {
        return new DispatchException(DispatchException.Reason.RETURN_PART_MISSING, List.of(part));
    }
}
