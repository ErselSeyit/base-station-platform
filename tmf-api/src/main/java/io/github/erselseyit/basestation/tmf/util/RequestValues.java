package io.github.erselseyit.basestation.tmf.util;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;

/**
 * Reads the values of a free-form JSON body.
 *
 * <p>A wrong value ends in an {@link IllegalArgumentException} that names the field.
 * The caller gets it as a 400.
 */
public final class RequestValues {

    private RequestValues() {
        throw new UnsupportedOperationException("Utility class - do not instantiate");
    }

    /** Numbers and flags are taken as they are written. */
    public static String text(String field, Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof String || value instanceof Number || value instanceof Boolean) {
            return value.toString();
        }
        throw new IllegalArgumentException(field + " must be text");
    }

    public static boolean flag(String field, Object value) {
        if (value instanceof Boolean flag) {
            return flag;
        }
        throw new IllegalArgumentException(field + " must be true or false");
    }

    public static Instant time(String field, Object value) {
        if (value == null) {
            return null;
        }
        try {
            return Instant.parse(value.toString());
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException(field + " must be a time such as 2026-01-31T12:00:00Z", e);
        }
    }

    public static List<String> texts(String field, Object value) {
        if (value instanceof Collection<?> values && values.stream().noneMatch(one -> one == null)) {
            return values.stream().map(one -> text(field, one)).toList();
        }
        throw new IllegalArgumentException(field + " must be a list of texts");
    }

    public static <E extends Enum<E>> E oneOf(Class<E> type, String field, Object value) {
        return Arrays.stream(type.getEnumConstants())
                .filter(known -> known.name().equals(value))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException(
                        field + " must be one of " + Arrays.toString(type.getEnumConstants())));
    }
}
